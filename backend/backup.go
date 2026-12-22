package main

import (
	"database/sql"
	"io"
	"net/http"
	"strings"
)

// --- Copia de seguridad ---
//
// Con la cuenta de Google, el historial y los ajustes siguen en otro móvil: la app sube todos sus
// lavados y enjuagues como eventos (GET /v1/events los devuelve para juntarlos con los del móvil) y
// guarda aquí su copia de ajustes, el mismo JSON que exporta a un fichero.

const maxBackup = 200 << 10 // por debajo del límite de 256 KiB de cualquier petición

func (s *server) handleListEvents(w http.ResponseWriter, _ *http.Request, u *user) {
	rows, err := s.db.Query(`SELECT id, type, at, method, timer, tz_offset FROM events WHERE user_id = ? ORDER BY at`, u.ID)
	if err != nil {
		fail(w, http.StatusInternalServerError, "error")
		return
	}
	defer rows.Close()
	type ev struct {
		ID     string `json:"id"`
		Type   string `json:"type"`
		At     int64  `json:"at"`
		Method string `json:"method"`
		Timer  bool   `json:"timer"`
		Offset *int64 `json:"offset"`
	}
	out := []ev{}
	for rows.Next() {
		var e ev
		var timer int
		var offset sql.NullInt64
		if err := rows.Scan(&e.ID, &e.Type, &e.At, &e.Method, &timer, &offset); err != nil {
			fail(w, http.StatusInternalServerError, "error")
			return
		}
		e.Timer = timer == 1
		if offset.Valid {
			e.Offset = &offset.Int64
		}
		out = append(out, e)
	}
	reply(w, map[string]any{"events": out})
}

func (s *server) handleGetBackup(w http.ResponseWriter, _ *http.Request, u *user) {
	var data string
	var at int64
	if err := s.db.QueryRow(`SELECT data, updated_at FROM backups WHERE user_id = ?`, u.ID).Scan(&data, &at); err != nil {
		reply(w, map[string]any{"data": nil, "updatedAt": 0})
		return
	}
	reply(w, map[string]any{"data": data, "updatedAt": at})
}

func (s *server) handlePutBackup(w http.ResponseWriter, r *http.Request, u *user) {
	b, err := io.ReadAll(io.LimitReader(r.Body, maxBackup+1))
	if err != nil || len(b) > maxBackup || !strings.HasPrefix(strings.TrimSpace(string(b)), "{") {
		fail(w, http.StatusBadRequest, "copia no válida")
		return
	}
	now := s.now().UnixMilli()
	_, err = s.db.Exec(`INSERT INTO backups (user_id, data, updated_at) VALUES (?, ?, ?)
		ON CONFLICT (user_id) DO UPDATE SET data = excluded.data, updated_at = excluded.updated_at`, u.ID, string(b), now)
	if err != nil {
		fail(w, http.StatusInternalServerError, "no se pudo guardar")
		return
	}
	reply(w, map[string]any{"updatedAt": now})
}
