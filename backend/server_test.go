package main

import (
	"bytes"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"testing"
	"time"
)

func days(spec map[string]int) map[string]dayStat {
	out := map[string]dayStat{}
	for d, n := range spec {
		var st dayStat
		for i := 0; i < n; i++ {
			st.Brushes = append(st.Brushes, brushEv{Verified: true})
		}
		out[d] = st
	}
	return out
}

func TestStreak(t *testing.T) {
	d := days(map[string]int{"2026-12-15": 2, "2026-12-16": 2, "2026-12-17": 2, "2026-12-18": 1})
	if got := streak(d, 2, "2026-12-18"); got != 3 {
		t.Fatalf("hoy sin completar cuenta hasta ayer: %d", got)
	}
	d["2026-12-18"] = dayStat{Brushes: []brushEv{{}, {}}}
	if got := streak(d, 2, "2026-12-18"); got != 4 {
		t.Fatalf("hoy completo suma: %d", got)
	}
	if got := streak(d, 2, "2026-12-20"); got != 0 {
		t.Fatalf("un día sin lavarse corta la racha: %d", got)
	}
}

func TestPointsAreFairAcrossGoals(t *testing.T) {
	two := dayStat{Brushes: []brushEv{{Verified: true}, {Verified: true}}}
	three := dayStat{Brushes: []brushEv{{Verified: true}, {Verified: true}, {Verified: true}}}
	if dayPoints(two, 2) != dayPoints(three, 3) {
		t.Fatalf("un día completo vale lo mismo con 2 que con 3 lavados: %v %v", dayPoints(two, 2), dayPoints(three, 3))
	}
	button := dayStat{Brushes: []brushEv{{}, {}}}
	if dayPoints(button, 2) >= dayPoints(two, 2) {
		t.Fatal("lo comprobado con etiqueta vale más que el botón")
	}
	extra := dayStat{Brushes: []brushEv{{Verified: true}, {Verified: true}, {Verified: true}}}
	if dayPoints(extra, 2) != dayPoints(two, 2) {
		t.Fatal("los lavados por encima del objetivo no suman")
	}
}

func TestGroupStreak(t *testing.T) {
	a := memberDays{Goal: 2, Joined: "2026-12-10", Days: days(map[string]int{"2026-12-16": 2, "2026-12-17": 2, "2026-12-18": 2})}
	b := memberDays{Goal: 1, Joined: "2026-12-17", Days: days(map[string]int{"2026-12-17": 1})}
	if got := groupStreak([]memberDays{a, b}, "2026-12-18", "2026-12-10"); got != 2 {
		t.Fatalf("b aún no ha terminado hoy y entró el 17: %d", got)
	}
}

func TestLeague(t *testing.T) {
	if league(17, 20) != "gold" || league(20, 20) != "diamond" || league(5, 20) != "bronze" {
		t.Fatal("ligas mal calculadas")
	}
}

// --- API de punta a punta con cuentas de pruebas ---

type client struct {
	t     *testing.T
	url   string
	token string
}

func (c *client) do(method, path string, body any, out any) int {
	var buf bytes.Buffer
	if body != nil {
		_ = json.NewEncoder(&buf).Encode(body)
	}
	req, _ := http.NewRequest(method, c.url+path, &buf)
	if c.token != "" {
		req.Header.Set("Authorization", "Bearer "+c.token)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		c.t.Fatal(err)
	}
	defer resp.Body.Close()
	if out != nil {
		_ = json.NewDecoder(resp.Body).Decode(out)
	}
	return resp.StatusCode
}

func login(t *testing.T, url, sub, name string) (*client, user) {
	c := &client{t: t, url: url}
	var res struct {
		Token string `json:"token"`
		User  user   `json:"user"`
	}
	if code := c.do("POST", "/v1/auth/google", map[string]string{"idToken": "dev:" + sub + ":" + name}, &res); code != 200 {
		t.Fatalf("login %d", code)
	}
	c.token = res.Token
	return c, res.User
}

func TestAPI(t *testing.T) {
	db, err := openDB(filepath.Join(t.TempDir(), "t.db"))
	if err != nil {
		t.Fatal(err)
	}
	now := time.Date(2026, 12, 19, 21, 0, 0, 0, time.UTC)
	s := &server{db: db, google: newGoogleVerifier(nil), devAuth: true, now: func() time.Time { return now }}
	ts := httptest.NewServer(s.routes())
	defer ts.Close()

	ana, anaU := login(t, ts.URL, "1", "Ana")
	luis, luisU := login(t, ts.URL, "2", "Luis")
	ana.do("PUT", "/v1/me", map[string]any{"tz": "UTC", "goal": 2}, nil)
	luis.do("PUT", "/v1/me", map[string]any{"tz": "UTC", "goal": 2}, nil)

	if code := ana.do("POST", "/v1/friends", map[string]string{"code": luisU.Code}, nil); code != 200 {
		t.Fatalf("añadir amigo %d", code)
	}
	if code := ana.do("POST", "/v1/friends", map[string]string{"code": anaU.Code}, nil); code != 400 {
		t.Fatalf("no puedes ser tu propio amigo: %d", code)
	}

	ms := func(h int) int64 { return time.Date(2026, 12, 19, h, 0, 0, 0, time.UTC).UnixMilli() }
	var acc struct{ Accepted []string }
	ana.do("POST", "/v1/events", map[string]any{"events": []map[string]any{
		{"id": "a1", "type": "brush", "at": ms(8), "method": "nfc", "timer": true},
		{"id": "a2", "type": "brush", "at": ms(8) + 60_000, "method": "nfc"}, // demasiado cerca: no cuenta
		{"id": "a3", "type": "brush", "at": ms(20), "method": "nfc", "timer": true},
		{"id": "a4", "type": "rinse", "at": ms(20) + 60_000},
	}}, &acc)
	if len(acc.Accepted) != 4 {
		t.Fatalf("todos se dan por procesados: %v", acc.Accepted)
	}

	var board struct{ Entries []boardEntry }
	luis.do("GET", "/v1/board?period=week", nil, &board)
	if len(board.Entries) != 2 || board.Entries[0].Name != "Ana" || board.Entries[0].Today != 2 {
		t.Fatalf("clasificación: %+v", board.Entries)
	}
	if board.Entries[0].Nudgeable || board.Entries[0].Streak != 1 {
		t.Fatalf("Ana ya completó el día: %+v", board.Entries[0])
	}

	if code := ana.do("POST", "/v1/nudges", map[string]int64{"friendId": luisU.ID}, nil); code != 200 {
		t.Fatalf("empujón %d", code)
	}
	if code := ana.do("POST", "/v1/nudges", map[string]int64{"friendId": luisU.ID}, nil); code != 429 {
		t.Fatalf("un empujón al día: %d", code)
	}
	var inbox struct {
		Nudges []struct{ From string }
	}
	luis.do("GET", "/v1/inbox", nil, &inbox)
	if len(inbox.Nudges) != 1 || inbox.Nudges[0].From != "Ana" {
		t.Fatalf("bandeja: %+v", inbox)
	}

	var ch struct{ ID int64 }
	ana.do("POST", "/v1/challenges", map[string]int64{"friendId": luisU.ID}, &ch)
	if code := luis.do("POST", fmt.Sprintf("/v1/challenges/%d/accept", ch.ID), nil, nil); code != 200 {
		t.Fatalf("aceptar reto %d", code)
	}

	var g struct{ ID int64 }
	ana.do("POST", "/v1/groups", map[string]string{"name": "Casa"}, &g)
	var groups struct{ Groups []groupOut }
	ana.do("GET", "/v1/groups", nil, &groups)
	luis.do("POST", "/v1/groups/join", map[string]string{"code": groups.Groups[0].Code}, nil)
	luis.do("GET", "/v1/groups", nil, &groups)
	if len(groups.Groups) != 1 || len(groups.Groups[0].Members) != 2 {
		t.Fatalf("grupo: %+v", groups)
	}

	var feed struct{ Items []struct{ Kind, Name string } }
	luis.do("GET", "/v1/feed", nil, &feed)
	if len(feed.Items) != 1 || feed.Items[0].Kind != "day_complete" || feed.Items[0].Name != "Ana" {
		t.Fatalf("feed: %+v", feed.Items)
	}

	if code := ana.do("DELETE", "/v1/me", nil, nil); code != 200 {
		t.Fatalf("borrar cuenta %d", code)
	}
	if code := ana.do("GET", "/v1/me", nil, nil); code != 401 {
		t.Fatalf("la sesión muere con la cuenta: %d", code)
	}
}
