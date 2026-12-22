// API social de KB Teeth: amigos, clasificación, rachas de grupo, retos, empujones y feed.
// La app sigue funcionando sin ella; solo sube resúmenes de lavados y enjuagues.
package main

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"log"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"
	_ "time/tzdata" // Zonas horarias dentro del binario (la imagen está vacía).
)

type server struct {
	db     *sql.DB
	google *googleVerifier
	// Solo para pruebas locales: acepta "dev:<sub>:<nombre>" como token de Google.
	devAuth bool
	now     func() time.Time
}

func main() {
	addr := env("ADDR", ":8080")
	dbPath := env("DB_PATH", "kbteeth.db")
	clients := strings.Split(os.Getenv("GOOGLE_CLIENT_ID"), ",")
	devAuth := os.Getenv("DEV_AUTH") == "1"
	if os.Getenv("GOOGLE_CLIENT_ID") == "" && !devAuth {
		log.Fatal("falta GOOGLE_CLIENT_ID")
	}

	db, err := openDB(dbPath)
	if err != nil {
		log.Fatal(err)
	}
	s := &server{db: db, google: newGoogleVerifier(clients), devAuth: devAuth, now: time.Now}

	srv := &http.Server{
		Addr:              addr,
		Handler:           s.routes(),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      15 * time.Second,
	}
	go func() {
		log.Printf("escuchando en %s", addr)
		if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			log.Fatal(err)
		}
	}()
	stop := make(chan os.Signal, 1)
	signal.Notify(stop, syscall.SIGINT, syscall.SIGTERM)
	<-stop
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	_ = srv.Shutdown(ctx)
	_ = db.Close()
}

func (s *server) routes() http.Handler {
	m := http.NewServeMux()
	m.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) { w.Write([]byte("ok")) })
	m.HandleFunc("POST /v1/auth/google", s.handleAuth)

	auth := func(h func(http.ResponseWriter, *http.Request, *user)) http.HandlerFunc {
		return func(w http.ResponseWriter, r *http.Request) {
			u, err := s.userFromRequest(r)
			if err != nil {
				fail(w, http.StatusUnauthorized, "bad_session")
				return
			}
			h(w, r, u)
		}
	}
	m.HandleFunc("GET /v1/me", auth(s.handleMe))
	m.HandleFunc("PUT /v1/me", auth(s.handleUpdateMe))
	m.HandleFunc("DELETE /v1/me", auth(s.handleDeleteMe))
	m.HandleFunc("POST /v1/logout", auth(s.handleLogout))
	m.HandleFunc("POST /v1/events", auth(s.handleEvents))
	m.HandleFunc("GET /v1/events", auth(s.handleListEvents))
	m.HandleFunc("GET /v1/backup", auth(s.handleGetBackup))
	m.HandleFunc("PUT /v1/backup", auth(s.handlePutBackup))
	m.HandleFunc("GET /v1/board", auth(s.handleBoard))
	m.HandleFunc("GET /v1/friends", auth(s.handleFriends))
	m.HandleFunc("POST /v1/friends", auth(s.handleAddFriend))
	m.HandleFunc("DELETE /v1/friends/{id}", auth(s.handleRemoveFriend))
	m.HandleFunc("GET /v1/groups", auth(s.handleGroups))
	m.HandleFunc("POST /v1/groups", auth(s.handleCreateGroup))
	m.HandleFunc("POST /v1/groups/join", auth(s.handleJoinGroup))
	m.HandleFunc("DELETE /v1/groups/{id}", auth(s.handleLeaveGroup))
	m.HandleFunc("GET /v1/challenges", auth(s.handleChallenges))
	m.HandleFunc("POST /v1/challenges", auth(s.handleCreateChallenge))
	m.HandleFunc("POST /v1/challenges/{id}/{answer}", auth(s.handleAnswerChallenge))
	m.HandleFunc("POST /v1/nudges", auth(s.handleNudge))
	m.HandleFunc("GET /v1/inbox", auth(s.handleInbox))
	m.HandleFunc("GET /v1/feed", auth(s.handleFeed))
	return limitBody(m)
}

func limitBody(h http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		r.Body = http.MaxBytesReader(w, r.Body, 256<<10)
		h.ServeHTTP(w, r)
	})
}

func env(key, def string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return def
}

func reply(w http.ResponseWriter, v any) {
	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(v)
}

// fail responde con un error. "code" es fijo y la app enseña con él su propio texto, en el idioma del
// móvil; "error" es el texto en español, para las versiones de la app anteriores a los códigos.
func fail(w http.ResponseWriter, status int, code string) {
	msg, ok := errorText[code]
	if !ok {
		msg = errorText["internal"]
	}
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(map[string]string{"error": msg, "code": code})
}

func decode(r *http.Request, v any) error {
	return json.NewDecoder(r.Body).Decode(v)
}
