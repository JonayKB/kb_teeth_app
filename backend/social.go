package main

import (
	"database/sql"
	"net/http"
	"sort"
	"strings"
	"time"
)

const (
	maxPast        = historyDays * 24 * time.Hour // al entrar se sube todo el historial (copia de seguridad)
	maxFuture      = 10 * time.Minute
	minBrushGap    = 30 * time.Minute // la espera mínima que permite la app entre lavados
	maxBrushPerDay = 3
	maxGroupSize   = 20
	challengeDays  = 7
	historyDays    = 400
	feedPast       = 14 * 24 * time.Hour
)

var streakMilestones = []int{7, 14, 30, 60, 100, 200, 365}

// --- Cuenta ---

func (s *server) handleMe(w http.ResponseWriter, _ *http.Request, u *user) { reply(w, u) }

func (s *server) handleUpdateMe(w http.ResponseWriter, r *http.Request, u *user) {
	var req struct {
		Name       *string `json:"name"`
		Goal       *int    `json:"goal"`
		TZ         *string `json:"tz"`
		ShareTimes *bool   `json:"shareTimes"`
		Jokers     *bool   `json:"jokers"`
	}
	if err := decode(r, &req); err != nil {
		fail(w, http.StatusBadRequest, "petición no válida")
		return
	}
	if req.Name != nil {
		if n := trimName(*req.Name); n != "" {
			u.Name = n
		}
	}
	if req.Goal != nil && *req.Goal >= 1 && *req.Goal <= 3 {
		u.Goal = *req.Goal
	}
	tzChanged := false
	if req.TZ != nil && *req.TZ != u.TZ {
		if _, err := time.LoadLocation(*req.TZ); err == nil {
			u.TZ = *req.TZ
			tzChanged = true
		}
	}
	if req.ShareTimes != nil {
		u.ShareTimes = *req.ShareTimes
	}
	if req.Jokers != nil {
		u.Jokers = *req.Jokers
	}
	_, err := s.db.Exec(`UPDATE users SET name = ?, goal = ?, tz = ?, share_times = ?, jokers = ? WHERE id = ?`,
		u.Name, u.Goal, u.TZ, b2i(u.ShareTimes), b2i(u.Jokers), u.ID)
	if err != nil {
		fail(w, http.StatusInternalServerError, "no se pudo guardar")
		return
	}
	if tzChanged {
		_ = redoDays(s.db, u.ID)
	}
	reply(w, u)
}

func (s *server) handleDeleteMe(w http.ResponseWriter, _ *http.Request, u *user) {
	if _, err := s.db.Exec(`DELETE FROM users WHERE id = ?`, u.ID); err != nil {
		fail(w, http.StatusInternalServerError, "no se pudo borrar")
		return
	}
	_, _ = s.db.Exec(`DELETE FROM groups WHERE id NOT IN (SELECT group_id FROM group_members)`)
	reply(w, map[string]bool{"ok": true})
}

// --- Eventos (lavados y enjuagues) ---

type eventIn struct {
	ID     string `json:"id"`
	Type   string `json:"type"`
	At     int64  `json:"at"`
	Method string `json:"method"`
	Timer  bool   `json:"timer"`
	// Desfase horario (segundos) del móvil al hacerlo. Si falta, se usa la zona del usuario.
	Offset *int `json:"offset"`
}

// Día al que pertenece un evento: en el huso horario donde se hizo, si se conoce.
func (u *user) eventDay(e eventIn) string {
	at := time.UnixMilli(e.At)
	if e.Offset != nil && *e.Offset >= -18*3600 && *e.Offset <= 18*3600 {
		return dayIn(at, time.FixedZone("", *e.Offset))
	}
	return u.dayOf(at)
}

func (s *server) handleEvents(w http.ResponseWriter, r *http.Request, u *user) {
	var req struct {
		Events []eventIn `json:"events"`
	}
	if err := decode(r, &req); err != nil || len(req.Events) > 500 {
		fail(w, http.StatusBadRequest, "petición no válida")
		return
	}
	now := s.now()
	sort.Slice(req.Events, func(i, j int) bool { return req.Events[i].At < req.Events[j].At })
	// Se devuelven todos los procesados (también los descartados) para que la app los quite de su cola.
	done := make([]string, 0, len(req.Events))
	touched := map[string]bool{}
	for _, e := range req.Events {
		if e.ID == "" || len(e.ID) > 64 {
			continue
		}
		done = append(done, e.ID)
		if s.acceptEvent(u, e, now) && e.Type == "brush" {
			touched[u.eventDay(e)] = true
		}
	}
	if touched[u.today(now)] {
		s.afterBrush(u, now)
	}
	reply(w, map[string]any{"accepted": done})
}

func (s *server) acceptEvent(u *user, e eventIn, now time.Time) bool {
	at := time.UnixMilli(e.At)
	if e.Type != "brush" && e.Type != "rinse" {
		return false
	}
	if at.Before(now.Add(-maxPast)) || at.After(now.Add(maxFuture)) {
		return false
	}
	method := strings.ToLower(e.Method)
	switch method {
	case "nfc", "qr", "button":
	default:
		method = "button"
	}
	day := u.eventDay(e)
	if e.Type == "brush" {
		var sameDay, near int
		_ = s.db.QueryRow(`SELECT COUNT(*) FROM events WHERE user_id = ? AND type = 'brush' AND day = ?`, u.ID, day).Scan(&sameDay)
		gap := minBrushGap.Milliseconds()
		_ = s.db.QueryRow(`SELECT COUNT(*) FROM events WHERE user_id = ? AND type = 'brush' AND at > ? AND at < ?`,
			u.ID, e.At-gap, e.At+gap).Scan(&near)
		if sameDay >= maxBrushPerDay || near > 0 {
			return false
		}
	}
	var offset any
	if e.Offset != nil {
		offset = *e.Offset
	}
	res, err := s.db.Exec(`INSERT OR IGNORE INTO events (user_id, id, type, at, day, method, timer, tz_offset) VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
		u.ID, e.ID, e.Type, e.At, day, method, b2i(e.Timer), offset)
	if err != nil {
		return false
	}
	n, _ := res.RowsAffected()
	return n == 1
}

// Tras un lavado de hoy: apunta en el feed el día completo y los hitos de racha.
func (s *server) afterBrush(u *user, now time.Time) {
	today := u.today(now)
	days, err := s.loadDays(u.ID, addDays(today, -historyDays))
	if err != nil || !complete(days[today], u.Goal) {
		return
	}
	s.addFeed(u.ID, "day_complete", 0, today, now)
	st := streak(days, u.Goal, today, u.Jokers)
	for _, m := range streakMilestones {
		if st == m {
			s.addFeed(u.ID, "streak", int64(m), today, now)
		}
	}
}

func (s *server) addFeed(userID int64, kind string, value int64, day string, now time.Time) {
	_, _ = s.db.Exec(`INSERT OR IGNORE INTO feed (user_id, kind, value, day, at) VALUES (?, ?, ?, ?, ?)`,
		userID, kind, value, day, now.UnixMilli())
}

// --- Amigos ---

type person struct {
	ID   int64  `json:"id"`
	Name string `json:"name"`
}

func (s *server) friendIDs(userID int64) []int64 {
	rows, err := s.db.Query(`SELECT b FROM friends WHERE a = ?`, userID)
	if err != nil {
		return nil
	}
	defer rows.Close()
	var ids []int64
	for rows.Next() {
		var id int64
		if rows.Scan(&id) == nil {
			ids = append(ids, id)
		}
	}
	return ids
}

func (s *server) areFriends(a, b int64) bool {
	var n int
	_ = s.db.QueryRow(`SELECT COUNT(*) FROM friends WHERE a = ? AND b = ?`, a, b).Scan(&n)
	return n > 0
}

func (s *server) handleFriends(w http.ResponseWriter, _ *http.Request, u *user) {
	rows, err := s.db.Query(`SELECT u.id, u.name FROM friends f JOIN users u ON u.id = f.b WHERE f.a = ? ORDER BY u.name`, u.ID)
	if err != nil {
		fail(w, http.StatusInternalServerError, "error")
		return
	}
	defer rows.Close()
	list := []person{}
	for rows.Next() {
		var p person
		if rows.Scan(&p.ID, &p.Name) == nil {
			list = append(list, p)
		}
	}
	reply(w, map[string]any{"code": u.Code, "friends": list})
}

func (s *server) handleAddFriend(w http.ResponseWriter, r *http.Request, u *user) {
	var req struct {
		Code string `json:"code"`
	}
	if err := decode(r, &req); err != nil {
		fail(w, http.StatusBadRequest, "petición no válida")
		return
	}
	code := normalizeCode(req.Code)
	var p person
	if err := s.db.QueryRow(`SELECT id, name FROM users WHERE code = ?`, code).Scan(&p.ID, &p.Name); err != nil {
		fail(w, http.StatusNotFound, "No hay nadie con ese código")
		return
	}
	if p.ID == u.ID {
		fail(w, http.StatusBadRequest, "Ese es tu propio código")
		return
	}
	now := s.now().UnixMilli()
	_, _ = s.db.Exec(`INSERT OR IGNORE INTO friends (a, b, created_at) VALUES (?, ?, ?), (?, ?, ?)`, u.ID, p.ID, now, p.ID, u.ID, now)
	reply(w, p)
}

func (s *server) handleRemoveFriend(w http.ResponseWriter, r *http.Request, u *user) {
	id, err := pathID(r, "id")
	if err != nil {
		fail(w, http.StatusBadRequest, "id no válido")
		return
	}
	_, _ = s.db.Exec(`DELETE FROM friends WHERE (a = ? AND b = ?) OR (a = ? AND b = ?)`, u.ID, id, id, u.ID)
	_, _ = s.db.Exec(`DELETE FROM challenges WHERE status IN ('pending', 'active') AND
		((from_id = ? AND to_id = ?) OR (from_id = ? AND to_id = ?))`, u.ID, id, id, u.ID)
	reply(w, map[string]bool{"ok": true})
}

func normalizeCode(c string) string {
	return strings.ToUpper(strings.ReplaceAll(strings.TrimSpace(c), " ", ""))
}

// --- Clasificación ---

type boardEntry struct {
	ID           int64  `json:"id"`
	Name         string `json:"name"`
	Me           bool   `json:"me"`
	Points       int    `json:"points"`
	CompleteDays int    `json:"completeDays"`
	Streak       int    `json:"streak"`
	Today        int    `json:"today"`
	Goal         int    `json:"goal"`
	League       string `json:"league"`
	LastBrushAt  int64  `json:"lastBrushAt,omitempty"`
	Nudgeable    bool   `json:"nudgeable"`
}

func (s *server) handleBoard(w http.ResponseWriter, r *http.Request, u *user) {
	now := s.now()
	// Hasta las 4:00 sigue siendo el día anterior (también para saber en qué semana o mes estamos).
	local := now.In(u.loc()).Add(-dayCutoff)
	today := local.Format(dayFmt)
	monthStart := time.Date(local.Year(), local.Month(), 1, 0, 0, 0, 0, local.Location()).Format(dayFmt)
	from := monthStart
	if r.URL.Query().Get("period") != "month" {
		wd := (int(local.Weekday()) + 6) % 7 // lunes = 0
		from = addDays(today, -wd)
	}
	ids := append([]int64{u.ID}, s.friendIDs(u.ID)...)
	nudged := map[int64]bool{}
	if rows, err := s.db.Query(`SELECT to_id FROM nudges WHERE from_id = ? AND day = ?`, u.ID, today); err == nil {
		for rows.Next() {
			var id int64
			if rows.Scan(&id) == nil {
				nudged[id] = true
			}
		}
		rows.Close()
	}

	entries := []boardEntry{}
	for _, id := range ids {
		p, err := s.loadUser(id)
		if err != nil {
			continue
		}
		pToday := p.today(now)
		days, err := s.loadDays(id, addDays(pToday, -historyDays))
		if err != nil {
			continue
		}
		e := boardEntry{ID: id, Name: p.Name, Me: id == u.ID, Goal: p.Goal, Today: len(days[pToday].Brushes)}
		e.Points, e.CompleteDays = sumPoints(days, p.Goal, from, pToday)
		e.Streak = streak(days, p.Goal, pToday, p.Jokers)
		// La liga cuenta desde el día 1, o desde que empezó a usarla si fue después: lo que pase
		// antes entre crear la cuenta y el primer lavado subido (al entrar se suben 2 semanas).
		start := time.UnixMilli(p.CreatedAt).In(p.loc()).Format(dayFmt)
		for d := range days {
			if d < start {
				start = d
			}
		}
		leagueFrom := max(monthStart, start)
		_, monthDone := sumPoints(days, p.Goal, leagueFrom, pToday)
		elapsed := daysBetween(leagueFrom, pToday) + 1
		// Hoy solo cuenta si ya está completo: si no, el día aún no ha acabado.
		if !complete(days[pToday], p.Goal) {
			elapsed--
		}
		e.League = league(monthDone, elapsed)
		if e.Me || p.ShareTimes {
			e.LastBrushAt = s.lastBrush(id)
		}
		e.Nudgeable = !e.Me && !complete(days[pToday], p.Goal) && !nudged[id]
		entries = append(entries, e)
	}
	sort.SliceStable(entries, func(i, j int) bool {
		if entries[i].Points != entries[j].Points {
			return entries[i].Points > entries[j].Points
		}
		return entries[i].Streak > entries[j].Streak
	})
	reply(w, map[string]any{"from": from, "to": today, "entries": entries})
}

func daysBetween(a, b string) int {
	ta, err1 := time.Parse(dayFmt, a)
	tb, err2 := time.Parse(dayFmt, b)
	if err1 != nil || err2 != nil {
		return 0
	}
	return int(tb.Sub(ta).Hours() / 24)
}

// --- Grupos (racha compartida) ---

type groupMember struct {
	ID    int64  `json:"id"`
	Name  string `json:"name"`
	Me    bool   `json:"me"`
	Today int    `json:"today"`
	Goal  int    `json:"goal"`
	Done  bool   `json:"done"`
}

type groupOut struct {
	ID      int64         `json:"id"`
	Name    string        `json:"name"`
	Code    string        `json:"code"`
	Streak  int           `json:"streak"`
	Members []groupMember `json:"members"`
}

func (s *server) handleGroups(w http.ResponseWriter, _ *http.Request, u *user) {
	rows, err := s.db.Query(`SELECT g.id, g.name, g.code, g.created_at FROM groups g
		JOIN group_members m ON m.group_id = g.id WHERE m.user_id = ? ORDER BY g.name`, u.ID)
	if err != nil {
		fail(w, http.StatusInternalServerError, "error")
		return
	}
	type row struct {
		g       groupOut
		created int64
	}
	var list []row
	for rows.Next() {
		var x row
		if rows.Scan(&x.g.ID, &x.g.Name, &x.g.Code, &x.created) == nil {
			list = append(list, x)
		}
	}
	rows.Close()

	now := s.now()
	out := []groupOut{}
	for _, x := range list {
		g := x.g
		g.Members = []groupMember{}
		mrows, err := s.db.Query(`SELECT user_id, joined_day FROM group_members WHERE group_id = ?`, g.ID)
		if err != nil {
			continue
		}
		type mm struct {
			id     int64
			joined string
		}
		var ms []mm
		for mrows.Next() {
			var m mm
			if mrows.Scan(&m.id, &m.joined) == nil {
				ms = append(ms, m)
			}
		}
		mrows.Close()
		var md []memberDays
		for _, m := range ms {
			p, err := s.loadUser(m.id)
			if err != nil {
				continue
			}
			pToday := p.today(now)
			days, _ := s.loadDays(m.id, addDays(pToday, -historyDays))
			md = append(md, memberDays{Goal: p.Goal, Joined: m.joined, Days: days})
			g.Members = append(g.Members, groupMember{
				ID: p.ID, Name: p.Name, Me: p.ID == u.ID, Today: len(days[pToday].Brushes),
				Goal: p.Goal, Done: complete(days[pToday], p.Goal),
			})
		}
		created := time.UnixMilli(x.created).In(u.loc()).Format(dayFmt)
		g.Streak = groupStreak(md, u.today(now), created)
		out = append(out, g)
	}
	reply(w, map[string]any{"groups": out})
}

func (s *server) handleCreateGroup(w http.ResponseWriter, r *http.Request, u *user) {
	var req struct {
		Name string `json:"name"`
	}
	if err := decode(r, &req); err != nil || trimName(req.Name) == "" {
		fail(w, http.StatusBadRequest, "Ponle un nombre al grupo")
		return
	}
	now := s.now()
	res, err := s.db.Exec(`INSERT INTO groups (name, code, created_at) VALUES (?, ?, ?)`, trimName(req.Name), inviteCode(), now.UnixMilli())
	if err != nil {
		fail(w, http.StatusInternalServerError, "no se pudo crear")
		return
	}
	id, _ := res.LastInsertId()
	_, _ = s.db.Exec(`INSERT INTO group_members (group_id, user_id, joined_day) VALUES (?, ?, ?)`, id, u.ID, u.today(now))
	reply(w, map[string]int64{"id": id})
}

func (s *server) handleJoinGroup(w http.ResponseWriter, r *http.Request, u *user) {
	var req struct {
		Code string `json:"code"`
	}
	if err := decode(r, &req); err != nil {
		fail(w, http.StatusBadRequest, "petición no válida")
		return
	}
	var id int64
	if err := s.db.QueryRow(`SELECT id FROM groups WHERE code = ?`, normalizeCode(req.Code)).Scan(&id); err != nil {
		fail(w, http.StatusNotFound, "No hay ningún grupo con ese código")
		return
	}
	var n int
	_ = s.db.QueryRow(`SELECT COUNT(*) FROM group_members WHERE group_id = ?`, id).Scan(&n)
	if n >= maxGroupSize {
		fail(w, http.StatusConflict, "El grupo está lleno")
		return
	}
	_, _ = s.db.Exec(`INSERT OR IGNORE INTO group_members (group_id, user_id, joined_day) VALUES (?, ?, ?)`, id, u.ID, u.today(s.now()))
	reply(w, map[string]int64{"id": id})
}

func (s *server) handleLeaveGroup(w http.ResponseWriter, r *http.Request, u *user) {
	id, err := pathID(r, "id")
	if err != nil {
		fail(w, http.StatusBadRequest, "id no válido")
		return
	}
	_, _ = s.db.Exec(`DELETE FROM group_members WHERE group_id = ? AND user_id = ?`, id, u.ID)
	_, _ = s.db.Exec(`DELETE FROM groups WHERE id = ? AND id NOT IN (SELECT group_id FROM group_members)`, id)
	reply(w, map[string]bool{"ok": true})
}

// --- Retos 1 contra 1 (7 días: gana quien complete más días; si empatan, más puntos) ---

type challengeOut struct {
	ID          int64  `json:"id"`
	Opponent    person `json:"opponent"`
	Status      string `json:"status"` // pending, active, done
	Incoming    bool   `json:"incoming"`
	StartDay    string `json:"startDay,omitempty"`
	EndDay      string `json:"endDay,omitempty"`
	DaysLeft    int    `json:"daysLeft"`
	MyDays      int    `json:"myDays"`
	TheirDays   int    `json:"theirDays"`
	MyPoints    int    `json:"myPoints"`
	TheirPoints int    `json:"theirPoints"`
	Result      string `json:"result,omitempty"` // won, lost, draw
}

func (s *server) handleChallenges(w http.ResponseWriter, _ *http.Request, u *user) {
	now := s.now()
	today := u.today(now)
	rows, err := s.db.Query(`SELECT id, from_id, to_id, status, start_day FROM challenges
		WHERE (from_id = ? OR to_id = ?) AND (status IN ('pending', 'active') OR start_day >= ?)
		ORDER BY created_at DESC`, u.ID, u.ID, addDays(today, -30))
	if err != nil {
		fail(w, http.StatusInternalServerError, "error")
		return
	}
	type row struct {
		id, from, to  int64
		status, start string
	}
	var list []row
	for rows.Next() {
		var x row
		if rows.Scan(&x.id, &x.from, &x.to, &x.status, &x.start) == nil {
			list = append(list, x)
		}
	}
	rows.Close()

	out := []challengeOut{}
	for _, x := range list {
		other := x.to
		if other == u.ID {
			other = x.from
		}
		op, err := s.loadUser(other)
		if err != nil {
			continue
		}
		c := challengeOut{ID: x.id, Opponent: person{op.ID, op.Name}, Status: x.status, Incoming: x.to == u.ID}
		if x.status == "active" || x.status == "done" {
			c.StartDay, c.EndDay = x.start, addDays(x.start, challengeDays-1)
			mine, _ := s.loadDays(u.ID, c.StartDay)
			theirs, _ := s.loadDays(other, c.StartDay)
			c.MyPoints, c.MyDays = sumPoints(mine, u.Goal, c.StartDay, c.EndDay)
			c.TheirPoints, c.TheirDays = sumPoints(theirs, op.Goal, c.StartDay, c.EndDay)
			c.DaysLeft = max(0, daysBetween(today, c.EndDay)+1)
			if x.status == "active" && today > c.EndDay {
				c.Status = "done"
				_, _ = s.db.Exec(`UPDATE challenges SET status = 'done' WHERE id = ?`, x.id)
			}
			if c.Status == "done" {
				c.Result = challengeResult(c)
				switch c.Result {
				case "won":
					s.addFeed(u.ID, "challenge_won", x.id, c.EndDay, now)
				case "lost":
					s.addFeed(other, "challenge_won", x.id, c.EndDay, now)
				}
			}
		}
		out = append(out, c)
	}
	reply(w, map[string]any{"challenges": out})
}

func challengeResult(c challengeOut) string {
	switch {
	case c.MyDays > c.TheirDays, c.MyDays == c.TheirDays && c.MyPoints > c.TheirPoints:
		return "won"
	case c.MyDays < c.TheirDays, c.MyDays == c.TheirDays && c.MyPoints < c.TheirPoints:
		return "lost"
	default:
		return "draw"
	}
}

func (s *server) handleCreateChallenge(w http.ResponseWriter, r *http.Request, u *user) {
	var req struct {
		FriendID int64 `json:"friendId"`
	}
	if err := decode(r, &req); err != nil || !s.areFriends(u.ID, req.FriendID) {
		fail(w, http.StatusBadRequest, "Solo puedes retar a tus amigos")
		return
	}
	var n int
	_ = s.db.QueryRow(`SELECT COUNT(*) FROM challenges WHERE status IN ('pending', 'active') AND
		((from_id = ? AND to_id = ?) OR (from_id = ? AND to_id = ?))`, u.ID, req.FriendID, req.FriendID, u.ID).Scan(&n)
	if n > 0 {
		fail(w, http.StatusConflict, "Ya tenéis un reto en marcha")
		return
	}
	res, err := s.db.Exec(`INSERT INTO challenges (from_id, to_id, status, created_at) VALUES (?, ?, 'pending', ?)`,
		u.ID, req.FriendID, s.now().UnixMilli())
	if err != nil {
		fail(w, http.StatusInternalServerError, "no se pudo crear")
		return
	}
	id, _ := res.LastInsertId()
	reply(w, map[string]int64{"id": id})
}

func (s *server) handleAnswerChallenge(w http.ResponseWriter, r *http.Request, u *user) {
	id, err := pathID(r, "id")
	if err != nil {
		fail(w, http.StatusBadRequest, "id no válido")
		return
	}
	var res sql.Result
	switch r.PathValue("answer") {
	case "accept":
		// Empieza mañana para los dos: así nadie sale con ventaja por lo que ya hizo hoy.
		res, err = s.db.Exec(`UPDATE challenges SET status = 'active', start_day = ? WHERE id = ? AND to_id = ? AND status = 'pending'`,
			addDays(u.today(s.now()), 1), id, u.ID)
	case "decline":
		res, err = s.db.Exec(`DELETE FROM challenges WHERE id = ? AND (to_id = ? OR from_id = ?) AND status = 'pending'`, id, u.ID, u.ID)
	default:
		fail(w, http.StatusNotFound, "respuesta no válida")
		return
	}
	if err != nil {
		fail(w, http.StatusInternalServerError, "error")
		return
	}
	if n, _ := res.RowsAffected(); n == 0 {
		fail(w, http.StatusNotFound, "Ese reto ya no está pendiente")
		return
	}
	reply(w, map[string]bool{"ok": true})
}

// --- Empujones ---

func (s *server) handleNudge(w http.ResponseWriter, r *http.Request, u *user) {
	var req struct {
		FriendID int64 `json:"friendId"`
	}
	if err := decode(r, &req); err != nil || !s.areFriends(u.ID, req.FriendID) {
		fail(w, http.StatusBadRequest, "Solo puedes avisar a tus amigos")
		return
	}
	now := s.now()
	f, err := s.loadUser(req.FriendID)
	if err != nil {
		fail(w, http.StatusNotFound, "no existe")
		return
	}
	days, _ := s.loadDays(f.ID, f.today(now))
	if complete(days[f.today(now)], f.Goal) {
		fail(w, http.StatusConflict, "Ya ha completado el día")
		return
	}
	res, _ := s.db.Exec(`INSERT OR IGNORE INTO nudges (from_id, to_id, day, at) VALUES (?, ?, ?, ?)`,
		u.ID, f.ID, u.today(now), now.UnixMilli())
	if n, _ := res.RowsAffected(); n == 0 {
		fail(w, http.StatusTooManyRequests, "Ya le has avisado hoy")
		return
	}
	reply(w, map[string]bool{"ok": true})
}

// Lo que la app enseña como notificación: empujones sin ver y retos que esperan respuesta.
func (s *server) handleInbox(w http.ResponseWriter, _ *http.Request, u *user) {
	type nudge struct {
		ID   int64  `json:"id"`
		From string `json:"from"`
		At   int64  `json:"at"`
	}
	nudges := []nudge{}
	rows, err := s.db.Query(`SELECT n.id, u.name, n.at FROM nudges n JOIN users u ON u.id = n.from_id
		WHERE n.to_id = ? AND n.seen = 0 AND n.at > ? ORDER BY n.at`, u.ID, s.now().Add(-12*time.Hour).UnixMilli())
	if err == nil {
		for rows.Next() {
			var n nudge
			if rows.Scan(&n.ID, &n.From, &n.At) == nil {
				nudges = append(nudges, n)
			}
		}
		rows.Close()
	}
	_, _ = s.db.Exec(`UPDATE nudges SET seen = 1 WHERE to_id = ?`, u.ID)

	type invite struct {
		ID   int64  `json:"id"`
		From string `json:"from"`
	}
	invites := []invite{}
	rows, err = s.db.Query(`SELECT c.id, u.name FROM challenges c JOIN users u ON u.id = c.from_id
		WHERE c.to_id = ? AND c.status = 'pending'`, u.ID)
	if err == nil {
		for rows.Next() {
			var i invite
			if rows.Scan(&i.ID, &i.From) == nil {
				invites = append(invites, i)
			}
		}
		rows.Close()
	}
	reply(w, map[string]any{"nudges": nudges, "invites": invites})
}

// --- Feed (tuyo y de tus amigos, últimas 2 semanas) ---

func (s *server) handleFeed(w http.ResponseWriter, _ *http.Request, u *user) {
	type item struct {
		ID     int64  `json:"id"`
		UserID int64  `json:"userId"`
		Name   string `json:"name"`
		Me     bool   `json:"me"`
		Kind   string `json:"kind"`
		Value  int64  `json:"value"`
		At     int64  `json:"at"`
	}
	rows, err := s.db.Query(`SELECT f.id, f.user_id, u.name, f.kind, f.value, f.at FROM feed f JOIN users u ON u.id = f.user_id
		WHERE (f.user_id = ? OR f.user_id IN (SELECT b FROM friends WHERE a = ?)) AND f.at > ?
		ORDER BY f.at DESC LIMIT 80`, u.ID, u.ID, s.now().Add(-feedPast).UnixMilli())
	if err != nil {
		fail(w, http.StatusInternalServerError, "error")
		return
	}
	defer rows.Close()
	items := []item{}
	for rows.Next() {
		var it item
		if rows.Scan(&it.ID, &it.UserID, &it.Name, &it.Kind, &it.Value, &it.At) == nil {
			it.Me = it.UserID == u.ID
			items = append(items, it)
		}
	}
	reply(w, map[string]any{"items": items})
}

func b2i(b bool) int {
	if b {
		return 1
	}
	return 0
}
