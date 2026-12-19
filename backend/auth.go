package main

import (
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"math/big"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"
)

// No hay registro: se entra con la cuenta de Google del móvil. La app manda el ID token que da
// Credential Manager, se comprueba con las claves públicas de Google y se devuelve una sesión propia.

type googleClaims struct {
	Iss       string `json:"iss"`
	Aud       string `json:"aud"`
	Sub       string `json:"sub"`
	Exp       int64  `json:"exp"`
	Name      string `json:"name"`
	GivenName string `json:"given_name"`
}

type googleVerifier struct {
	clients []string
	mu      sync.Mutex
	keys    map[string]*rsa.PublicKey
	expires time.Time
}

func newGoogleVerifier(clients []string) *googleVerifier {
	return &googleVerifier{clients: clients}
}

func (g *googleVerifier) key(kid string) (*rsa.PublicKey, error) {
	g.mu.Lock()
	defer g.mu.Unlock()
	if k, ok := g.keys[kid]; ok && time.Now().Before(g.expires) {
		return k, nil
	}
	resp, err := http.Get("https://www.googleapis.com/oauth2/v3/certs")
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	var set struct {
		Keys []struct{ Kid, N, E string } `json:"keys"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&set); err != nil {
		return nil, err
	}
	g.keys = map[string]*rsa.PublicKey{}
	for _, k := range set.Keys {
		n, err1 := base64.RawURLEncoding.DecodeString(k.N)
		e, err2 := base64.RawURLEncoding.DecodeString(k.E)
		if err1 != nil || err2 != nil {
			continue
		}
		g.keys[k.Kid] = &rsa.PublicKey{N: new(big.Int).SetBytes(n), E: int(new(big.Int).SetBytes(e).Int64())}
	}
	g.expires = time.Now().Add(time.Hour)
	if k, ok := g.keys[kid]; ok {
		return k, nil
	}
	return nil, errors.New("clave desconocida")
}

func (g *googleVerifier) verify(token string) (*googleClaims, error) {
	parts := strings.Split(token, ".")
	if len(parts) != 3 {
		return nil, errors.New("token mal formado")
	}
	var header struct{ Alg, Kid string }
	if err := decodePart(parts[0], &header); err != nil || header.Alg != "RS256" {
		return nil, errors.New("cabecera no válida")
	}
	key, err := g.key(header.Kid)
	if err != nil {
		return nil, err
	}
	sig, err := base64.RawURLEncoding.DecodeString(parts[2])
	if err != nil {
		return nil, err
	}
	sum := sha256.Sum256([]byte(parts[0] + "." + parts[1]))
	if err := rsa.VerifyPKCS1v15(key, crypto.SHA256, sum[:], sig); err != nil {
		return nil, errors.New("firma no válida")
	}
	var c googleClaims
	if err := decodePart(parts[1], &c); err != nil {
		return nil, err
	}
	if c.Iss != "accounts.google.com" && c.Iss != "https://accounts.google.com" {
		return nil, errors.New("emisor no válido")
	}
	if time.Now().Unix() > c.Exp {
		return nil, errors.New("token caducado")
	}
	okAud := false
	for _, a := range g.clients {
		if a != "" && a == c.Aud {
			okAud = true
		}
	}
	if !okAud || c.Sub == "" {
		return nil, errors.New("token de otra app")
	}
	return &c, nil
}

func decodePart(p string, v any) error {
	b, err := base64.RawURLEncoding.DecodeString(p)
	if err != nil {
		return err
	}
	return json.Unmarshal(b, v)
}

func randomToken() string {
	b := make([]byte, 32)
	_, _ = rand.Read(b)
	return base64.RawURLEncoding.EncodeToString(b)
}

func hashToken(t string) string {
	s := sha256.Sum256([]byte(t))
	return hex.EncodeToString(s[:])
}

// Código para invitar: 8 letras y números sin los que se confunden (0/O, 1/I/L).
func inviteCode() string {
	const alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
	b := make([]byte, 8)
	_, _ = rand.Read(b)
	for i := range b {
		b[i] = alphabet[int(b[i])%len(alphabet)]
	}
	return string(b)
}

func (s *server) handleAuth(w http.ResponseWriter, r *http.Request) {
	var req struct {
		IDToken string `json:"idToken"`
	}
	if err := decode(r, &req); err != nil || req.IDToken == "" {
		fail(w, http.StatusBadRequest, "falta el token")
		return
	}
	var claims *googleClaims
	if s.devAuth && strings.HasPrefix(req.IDToken, "dev:") {
		p := strings.SplitN(req.IDToken, ":", 3)
		if len(p) != 3 {
			fail(w, http.StatusBadRequest, "token de pruebas mal formado")
			return
		}
		claims = &googleClaims{Sub: p[1], GivenName: p[2]}
	} else {
		c, err := s.google.verify(req.IDToken)
		if err != nil {
			fail(w, http.StatusUnauthorized, "no se pudo comprobar la cuenta de Google")
			return
		}
		claims = c
	}

	name := firstNonEmpty(claims.GivenName, claims.Name, "Sin nombre")
	now := s.now().UnixMilli()
	var id int64
	err := s.db.QueryRow(`SELECT id FROM users WHERE google_sub = ?`, claims.Sub).Scan(&id)
	if err != nil {
		res, err := s.db.Exec(`INSERT INTO users (google_sub, name, code, created_at) VALUES (?, ?, ?, ?)`,
			claims.Sub, trimName(name), inviteCode(), now)
		if err != nil {
			fail(w, http.StatusInternalServerError, "no se pudo crear la cuenta")
			return
		}
		id, _ = res.LastInsertId()
	}
	token := randomToken()
	if _, err := s.db.Exec(`INSERT INTO sessions (token_hash, user_id, created_at) VALUES (?, ?, ?)`,
		hashToken(token), id, now); err != nil {
		fail(w, http.StatusInternalServerError, "no se pudo iniciar sesión")
		return
	}
	u, _ := s.loadUser(id)
	reply(w, map[string]any{"token": token, "user": u})
}

func (s *server) userFromRequest(r *http.Request) (*user, error) {
	t, ok := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
	if !ok || t == "" {
		return nil, errors.New("sin sesión")
	}
	var id int64
	if err := s.db.QueryRow(`SELECT user_id FROM sessions WHERE token_hash = ?`, hashToken(t)).Scan(&id); err != nil {
		return nil, err
	}
	return s.loadUser(id)
}

func (s *server) handleLogout(w http.ResponseWriter, r *http.Request, _ *user) {
	t, _ := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
	_, _ = s.db.Exec(`DELETE FROM sessions WHERE token_hash = ?`, hashToken(t))
	reply(w, map[string]bool{"ok": true})
}

func firstNonEmpty(v ...string) string {
	for _, s := range v {
		if strings.TrimSpace(s) != "" {
			return s
		}
	}
	return ""
}

func trimName(n string) string {
	n = strings.TrimSpace(n)
	r := []rune(n)
	if len(r) > 24 {
		r = r[:24]
	}
	return string(r)
}

func pathID(r *http.Request, name string) (int64, error) {
	return strconv.ParseInt(r.PathValue(name), 10, 64)
}
