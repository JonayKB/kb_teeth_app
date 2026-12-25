package main

import (
	"database/sql"
	"math"
	"time"
)

const dayFmt = "2006-01-02"

type user struct {
	ID         int64  `json:"id"`
	Name       string `json:"name"`
	Code       string `json:"code"`
	Goal       int    `json:"goal"`
	TZ         string `json:"tz"`
	ShareTimes bool   `json:"shareTimes"`
	Jokers     bool   `json:"jokers"`
	CreatedAt  int64  `json:"-"`
}

// Como en la app, el día acaba a las 4:00: lavarse a las 0:30 cuenta para el día anterior.
const dayCutoff = 4 * time.Hour

func (u *user) loc() *time.Location {
	if l, err := time.LoadLocation(u.TZ); err == nil {
		return l
	}
	return time.UTC
}

// Día (lógico) al que pertenece un momento: hasta las 4:00 sigue siendo el día anterior.
func (u *user) dayOf(t time.Time) string { return dayIn(t, u.loc()) }

func dayIn(t time.Time, loc *time.Location) string { return t.In(loc).Add(-dayCutoff).Format(dayFmt) }

func (u *user) today(now time.Time) string { return u.dayOf(now) }

func (s *server) loadUser(id int64) (*user, error) {
	u := &user{}
	var share, jokers int
	err := s.db.QueryRow(`SELECT id, name, code, goal, tz, share_times, jokers, created_at FROM users WHERE id = ?`, id).
		Scan(&u.ID, &u.Name, &u.Code, &u.Goal, &u.TZ, &share, &jokers, &u.CreatedAt)
	u.ShareTimes = share == 1
	u.Jokers = jokers == 1
	return u, err
}

// --- Puntos ---
//
// Por lavado (hasta el objetivo del día): 10, da igual si fue con la etiqueta NFC, el QR o el botón;
// +2 si se terminó el temporizador. Se escala por 2/objetivo para que quien se lava
// 1 o 3 veces al día compita en igualdad con quien se lava 2. Día completo: +5. Enjuague: +2 (uno al día).

type brushEv struct {
	Timer bool
}

type dayStat struct {
	Brushes []brushEv
	Rinse   bool
}

func complete(d dayStat, goal int) bool { return len(d.Brushes) >= goal }

func dayPoints(d dayStat, goal int) float64 {
	if goal < 1 {
		goal = 1
	}
	pts := 0.0
	for i, b := range d.Brushes {
		if i >= goal {
			break
		}
		p := 10.0
		if b.Timer {
			p += 2
		}
		pts += p * 2 / float64(goal)
	}
	if complete(d, goal) {
		pts += 5
	}
	if d.Rinse {
		pts += 2
	}
	return pts
}

func sumPoints(days map[string]dayStat, goal int, from, to string) (points int, completeDays int) {
	total := 0.0
	for day, d := range days {
		if day < from || day > to {
			continue
		}
		total += dayPoints(d, goal)
		if complete(d, goal) {
			completeDays++
		}
	}
	return int(math.Round(total)), completeDays
}

func addDays(day string, n int) string {
	t, err := time.Parse(dayFmt, day)
	if err != nil {
		return day
	}
	return t.AddDate(0, 0, n).Format(dayFmt)
}

// Días completos seguidos hasta hoy. Si hoy aún no está completo, cuenta hasta ayer (el día no ha acabado).
//
// Con [jokers], igual que en la app: un día sin completar por semana (de lunes a domingo) no corta la
// racha (no suma), siempre que el día anterior a él esté completo.
func streak(days map[string]dayStat, goal int, today string, jokers bool) int {
	day := today
	if !complete(days[day], goal) {
		day = addDays(day, -1)
	}
	n := 0
	jokerWeek := ""
	for {
		if complete(days[day], goal) {
			n++
		} else {
			week := weekOf(day)
			if !jokers || week == jokerWeek || !complete(days[addDays(day, -1)], goal) {
				break
			}
			jokerWeek = week
		}
		day = addDays(day, -1)
	}
	return n
}

// Lunes de la semana de [day]: el comodín se renueva cada lunes.
func weekOf(day string) string {
	t, err := time.Parse(dayFmt, day)
	if err != nil {
		return day
	}
	return t.AddDate(0, 0, -((int(t.Weekday())+6)%7)).Format(dayFmt)
}

// Racha de grupo: días seguidos en que todos los miembros completaron el día. Cada miembro cuenta
// desde el día en que entró; hoy solo cuenta si ya lo han completado todos.
type memberDays struct {
	Goal   int
	Joined string
	Days   map[string]dayStat
}

func groupStreak(members []memberDays, today, created string) int {
	allDone := func(day string) bool {
		any := false
		for _, m := range members {
			if day < m.Joined {
				continue
			}
			any = true
			if !complete(m.Days[day], m.Goal) {
				return false
			}
		}
		return any
	}
	day := today
	if !allDone(day) {
		day = addDays(day, -1)
	}
	n := 0
	for day >= created && allDone(day) {
		n++
		day = addDays(day, -1)
	}
	return n
}

// Liga del mes según el porcentaje de días completos (no los puntos, para que sea justa
// aunque se empiece a mitad de mes).
func league(completeDays, elapsedDays int) string {
	if elapsedDays <= 0 {
		return "bronze"
	}
	r := float64(completeDays) / float64(elapsedDays)
	switch {
	case r >= 0.95:
		return "diamond"
	case r >= 0.8:
		return "gold"
	case r >= 0.5:
		return "silver"
	default:
		return "bronze"
	}
}

// Días (con lavados y enjuagues) de un usuario desde [from].
func (s *server) loadDays(userID int64, from string) (map[string]dayStat, error) {
	rows, err := s.db.Query(
		`SELECT type, day, method, timer FROM events WHERE user_id = ? AND day >= ? ORDER BY at`, userID, from)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	days := map[string]dayStat{}
	for rows.Next() {
		var typ, day, method string
		var timer int
		if err := rows.Scan(&typ, &day, &method, &timer); err != nil {
			return nil, err
		}
		d := days[day]
		if typ == "rinse" {
			d.Rinse = true
		} else {
			d.Brushes = append(d.Brushes, brushEv{Timer: timer == 1})
		}
		days[day] = d
	}
	return days, rows.Err()
}

func (s *server) lastBrush(userID int64) int64 {
	var at sql.NullInt64
	_ = s.db.QueryRow(`SELECT MAX(at) FROM events WHERE user_id = ? AND type = 'brush'`, userID).Scan(&at)
	return at.Int64
}
