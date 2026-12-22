package main

import (
	"database/sql"
	"fmt"
	"time"

	_ "modernc.org/sqlite"
)

const schema = `
CREATE TABLE IF NOT EXISTS users (
	id          INTEGER PRIMARY KEY,
	google_sub  TEXT NOT NULL UNIQUE,
	name        TEXT NOT NULL,
	code        TEXT NOT NULL UNIQUE,
	goal        INTEGER NOT NULL DEFAULT 2,
	tz          TEXT NOT NULL DEFAULT 'Europe/Madrid',
	share_times INTEGER NOT NULL DEFAULT 0,
	created_at  INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS sessions (
	token_hash TEXT PRIMARY KEY,
	user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS events (
	user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	id      TEXT NOT NULL,
	type    TEXT NOT NULL,
	at      INTEGER NOT NULL,
	day     TEXT NOT NULL,
	method  TEXT NOT NULL,
	timer   INTEGER NOT NULL DEFAULT 0,
	PRIMARY KEY (user_id, id)
);
CREATE INDEX IF NOT EXISTS events_day ON events(user_id, day);
CREATE TABLE IF NOT EXISTS friends (
	a          INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	b          INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	created_at INTEGER NOT NULL,
	PRIMARY KEY (a, b)
);
CREATE TABLE IF NOT EXISTS groups (
	id         INTEGER PRIMARY KEY,
	name       TEXT NOT NULL,
	code       TEXT NOT NULL UNIQUE,
	created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS group_members (
	group_id  INTEGER NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
	user_id   INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	joined_day TEXT NOT NULL,
	PRIMARY KEY (group_id, user_id)
);
CREATE TABLE IF NOT EXISTS challenges (
	id         INTEGER PRIMARY KEY,
	from_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	to_id      INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	status     TEXT NOT NULL,
	start_day  TEXT NOT NULL DEFAULT '',
	created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS nudges (
	id      INTEGER PRIMARY KEY,
	from_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	to_id   INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	day     TEXT NOT NULL,
	at      INTEGER NOT NULL,
	seen    INTEGER NOT NULL DEFAULT 0,
	UNIQUE (from_id, to_id, day)
);
CREATE TABLE IF NOT EXISTS feed (
	id      INTEGER PRIMARY KEY,
	user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	kind    TEXT NOT NULL,
	value   INTEGER NOT NULL DEFAULT 0,
	day     TEXT NOT NULL,
	at      INTEGER NOT NULL,
	UNIQUE (user_id, kind, value, day)
);
CREATE INDEX IF NOT EXISTS feed_at ON feed(at);
CREATE TABLE IF NOT EXISTS backups (
	user_id    INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
	data       TEXT NOT NULL,
	updated_at INTEGER NOT NULL
);
`

// Cambios sobre bases ya creadas, en orden; PRAGMA user_version dice cuántos se han aplicado.
var migrations = []func(*sql.DB) error{
	// 1: comodín de racha y días que acaban a las 4:00, como en la app.
	func(db *sql.DB) error {
		if _, err := db.Exec(`ALTER TABLE users ADD COLUMN jokers INTEGER NOT NULL DEFAULT 1`); err != nil {
			return err
		}
		return redoDays(db, 0)
	},
	// 2: desfase horario con el que se hizo cada evento (la app lo manda desde ahora).
	func(db *sql.DB) error {
		_, err := db.Exec(`ALTER TABLE events ADD COLUMN tz_offset INTEGER`)
		return err
	},
}

// Vuelve a calcular el día de cada evento con la zona horaria del usuario (o de todos, con 0). Los
// que llegaron con su desfase horario no cambian: cuentan en el día en que se hicieron allí donde
// estaba el usuario.
func redoDays(db *sql.DB, userID int64) error {
	var hasOffset int
	_ = db.QueryRow(`SELECT COUNT(*) FROM pragma_table_info('events') WHERE name = 'tz_offset'`).Scan(&hasOffset)
	cond := ""
	if hasOffset == 1 {
		cond = " AND e.tz_offset IS NULL"
	}
	rows, err := db.Query(`SELECT e.user_id, e.id, e.at, u.tz FROM events e JOIN users u ON u.id = e.user_id
		WHERE (? = 0 OR e.user_id = ?)`+cond, userID, userID)
	if err != nil {
		return err
	}
	type fix struct {
		user int64
		id   string
		day  string
	}
	var fixes []fix
	locs := map[string]*time.Location{}
	for rows.Next() {
		var f fix
		var at int64
		var tz string
		if err := rows.Scan(&f.user, &f.id, &at, &tz); err != nil {
			rows.Close()
			return err
		}
		loc, ok := locs[tz]
		if !ok {
			if loc, err = time.LoadLocation(tz); err != nil {
				loc = time.UTC
			}
			locs[tz] = loc
		}
		f.day = dayIn(time.UnixMilli(at), loc)
		fixes = append(fixes, f)
	}
	rows.Close()
	if err := rows.Err(); err != nil {
		return err
	}
	for _, f := range fixes {
		if _, err := db.Exec(`UPDATE events SET day = ? WHERE user_id = ? AND id = ?`, f.day, f.user, f.id); err != nil {
			return err
		}
	}
	return nil
}

func migrate(db *sql.DB) error {
	var v int
	if err := db.QueryRow(`PRAGMA user_version`).Scan(&v); err != nil {
		return err
	}
	for ; v < len(migrations); v++ {
		if err := migrations[v](db); err != nil {
			return fmt.Errorf("migración %d: %w", v+1, err)
		}
		if _, err := db.Exec(fmt.Sprintf(`PRAGMA user_version = %d`, v+1)); err != nil {
			return err
		}
	}
	return nil
}

func openDB(path string) (*sql.DB, error) {
	dsn := fmt.Sprintf("file:%s?_pragma=foreign_keys(1)&_pragma=journal_mode(WAL)&_pragma=busy_timeout(5000)", path)
	db, err := sql.Open("sqlite", dsn)
	if err != nil {
		return nil, err
	}
	// SQLite admite un solo escritor: una conexión evita los "database is locked".
	db.SetMaxOpenConns(1)
	if _, err := db.Exec(schema); err != nil {
		return nil, fmt.Errorf("esquema: %w", err)
	}
	if err := migrate(db); err != nil {
		return nil, err
	}
	return db, nil
}
