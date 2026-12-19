package main

import (
	"database/sql"
	"fmt"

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
`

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
	return db, nil
}
