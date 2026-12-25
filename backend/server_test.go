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
			st.Brushes = append(st.Brushes, brushEv{})
		}
		out[d] = st
	}
	return out
}

func TestStreak(t *testing.T) {
	d := days(map[string]int{"2026-12-15": 2, "2026-12-16": 2, "2026-12-17": 2, "2026-12-18": 1})
	if got := streak(d, 2, "2026-12-18", false); got != 3 {
		t.Fatalf("hoy sin completar cuenta hasta ayer: %d", got)
	}
	d["2026-12-18"] = dayStat{Brushes: []brushEv{{}, {}}}
	if got := streak(d, 2, "2026-12-18", false); got != 4 {
		t.Fatalf("hoy completo suma: %d", got)
	}
	if got := streak(d, 2, "2026-12-20", false); got != 0 {
		t.Fatalf("un día sin lavarse corta la racha: %d", got)
	}
}

func TestPointsAreFairAcrossGoals(t *testing.T) {
	two := dayStat{Brushes: []brushEv{{}, {}}}
	three := dayStat{Brushes: []brushEv{{}, {}, {}}}
	if dayPoints(two, 2) != dayPoints(three, 3) {
		t.Fatalf("un día completo vale lo mismo con 2 que con 3 lavados: %v %v", dayPoints(two, 2), dayPoints(three, 3))
	}
	timer := dayStat{Brushes: []brushEv{{Timer: true}, {Timer: true}}}
	if dayPoints(timer, 2) <= dayPoints(two, 2) {
		t.Fatal("terminar el temporizador suma")
	}
	extra := dayStat{Brushes: []brushEv{{}, {}, {}}}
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
	var bad struct{ Code, Error string }
	if code := ana.do("POST", "/v1/friends", map[string]string{"code": anaU.Code}, &bad); code != 400 {
		t.Fatalf("no puedes ser tu propio amigo: %d", code)
	}
	// La app traduce el error por su código; el texto en español sigue para las versiones antiguas.
	if bad.Code != "own_code" || bad.Error != "Ese es tu propio código" {
		t.Fatalf("error sin código: %+v", bad)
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

func TestStreakJoker(t *testing.T) {
	// El viernes 18 queda tapado por el comodín de su semana (como en la app) y el domingo 13, por el de
	// la anterior, aunque haya menos de 7 días entre los dos.
	d := days(map[string]int{"2026-12-12": 2, "2026-12-14": 2, "2026-12-15": 2, "2026-12-16": 2, "2026-12-17": 2,
		"2026-12-19": 2, "2026-12-20": 2, "2026-12-21": 1})
	if got := streak(d, 2, "2026-12-21", true); got != 7 {
		t.Fatalf("con comodín: %d", got)
	}
	if got := streak(d, 2, "2026-12-21", false); got != 2 {
		t.Fatalf("sin comodín: %d", got)
	}
	// Dos fallos en la misma semana (martes 15 y viernes 18): el comodín solo tapa el último.
	d = days(map[string]int{"2026-12-14": 2, "2026-12-16": 2, "2026-12-17": 2, "2026-12-19": 2, "2026-12-20": 2})
	if got := streak(d, 2, "2026-12-20", true); got != 4 {
		t.Fatalf("un comodín por semana: %d", got)
	}
	// Domingo 13 y lunes 14 son de semanas distintas, pero dos días seguidos sí cortan la racha.
	d = days(map[string]int{"2026-12-12": 2, "2026-12-15": 2, "2026-12-16": 2})
	if got := streak(d, 2, "2026-12-16", true); got != 2 {
		t.Fatalf("dos días seguidos: %d", got)
	}
}

// Lavarse a las 0:30 cuenta para el día anterior; la racha sale igual que en la app, también con
// lavados de hace más de 2 semanas, y la copia de ajustes se recupera desde otro móvil.
func TestLateNightAndBackup(t *testing.T) {
	db, err := openDB(filepath.Join(t.TempDir(), "t.db"))
	if err != nil {
		t.Fatal(err)
	}
	canary, _ := time.LoadLocation("Atlantic/Canary")
	now := time.Date(2026, 12, 22, 0, 3, 0, 0, canary)
	s := &server{db: db, google: newGoogleVerifier(nil), devAuth: true, now: func() time.Time { return now }}
	ts := httptest.NewServer(s.routes())
	defer ts.Close()

	c, _ := login(t, ts.URL, "1", "Jonay")
	c.do("PUT", "/v1/me", map[string]any{"tz": "Atlantic/Canary", "goal": 2, "jokers": true}, nil)
	at := func(d, h, m int) int64 { return time.Date(2026, 12, d, h, m, 0, 0, canary).UnixMilli() }
	evs := []map[string]any{}
	for i, t := range []int64{
		at(1, 9, 0), at(1, 22, 0), // hace 3 semanas
		at(15, 10, 34), at(15, 22, 59), at(16, 7, 2), at(16, 23, 58), at(17, 14, 40), at(18, 0, 37),
		at(19, 11, 49), at(19, 23, 54), at(20, 19, 13), at(21, 0, 29), at(21, 18, 9),
	} {
		evs = append(evs, map[string]any{"id": fmt.Sprintf("b%d", i), "type": "brush", "at": t, "method": "nfc"})
	}
	c.do("POST", "/v1/events", map[string]any{"events": evs}, nil)

	var board struct{ Entries []boardEntry }
	c.do("GET", "/v1/board?period=week", nil, &board)
	if e := board.Entries[0]; e.Streak != 5 || e.Today != 1 {
		t.Fatalf("racha 5 y hoy (aún el 21) 1/2: %+v", e)
	}

	var list struct{ Events []eventIn }
	c.do("GET", "/v1/events", nil, &list)
	if len(list.Events) != len(evs) {
		t.Fatalf("se guarda todo el historial: %d", len(list.Events))
	}

	other, _ := login(t, ts.URL, "1", "Jonay")
	req, _ := http.NewRequest("PUT", ts.URL+"/v1/backup", bytes.NewBufferString(`{"app":"kbteeth","format":1}`))
	req.Header.Set("Authorization", "Bearer "+c.token)
	if resp, err := http.DefaultClient.Do(req); err != nil || resp.StatusCode != 200 {
		t.Fatalf("subir copia: %v %v", err, resp)
	}
	var b struct{ Data string }
	other.do("GET", "/v1/backup", nil, &b)
	if b.Data != `{"app":"kbteeth","format":1}` {
		t.Fatalf("copia desde otro móvil: %q", b.Data)
	}
}

// Un lavado guarda el huso horario donde se hizo: al viajar no cambia de día ni rompe la racha.
func TestTravel(t *testing.T) {
	db, err := openDB(filepath.Join(t.TempDir(), "t.db"))
	if err != nil {
		t.Fatal(err)
	}
	madrid, _ := time.LoadLocation("Europe/Madrid")
	ny, _ := time.LoadLocation("America/New_York")
	now := time.Date(2026, 12, 21, 21, 0, 0, 0, ny)
	s := &server{db: db, google: newGoogleVerifier(nil), devAuth: true, now: func() time.Time { return now }}
	ts := httptest.NewServer(s.routes())
	defer ts.Close()
	c, _ := login(t, ts.URL, "1", "Ana")
	c.do("PUT", "/v1/me", map[string]any{"tz": "Europe/Madrid", "goal": 2}, nil)
	off := 3600
	// El 20 en Madrid: 8:00 y 23:00. En Nueva York el de las 8:00 serían las 2:00 (día 19).
	evs := []map[string]any{
		{"id": "b1", "type": "brush", "at": time.Date(2026, 12, 20, 8, 0, 0, 0, madrid).UnixMilli(), "offset": off},
		{"id": "b2", "type": "brush", "at": time.Date(2026, 12, 20, 23, 0, 0, 0, madrid).UnixMilli(), "offset": off},
	}
	c.do("POST", "/v1/events", map[string]any{"events": evs}, nil)
	// Ya en Nueva York, se lava dos veces el 21.
	c.do("PUT", "/v1/me", map[string]any{"tz": "America/New_York"}, nil)
	c.do("POST", "/v1/events", map[string]any{"events": []map[string]any{
		{"id": "b3", "type": "brush", "at": time.Date(2026, 12, 21, 8, 0, 0, 0, ny).UnixMilli(), "offset": -5 * 3600},
		{"id": "b4", "type": "brush", "at": time.Date(2026, 12, 21, 20, 0, 0, 0, ny).UnixMilli(), "offset": -5 * 3600},
	}}, nil)
	var board struct{ Entries []boardEntry }
	c.do("GET", "/v1/board?period=week", nil, &board)
	if e := board.Entries[0]; e.Streak != 2 || e.Today != 2 {
		t.Fatalf("el 20 sigue completo tras el viaje: %+v", e)
	}
	var list struct{ Events []eventIn }
	c.do("GET", "/v1/events", nil, &list)
	if list.Events[0].Offset == nil || *list.Events[0].Offset != off {
		t.Fatalf("se devuelve el desfase: %+v", list.Events[0])
	}
}
