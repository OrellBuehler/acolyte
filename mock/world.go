package main

import (
	"fmt"
	"sync"
	"time"
)

type World struct {
	mu                      sync.Mutex
	id                      string
	born, used, last        time.Time
	started, checked        time.Time
	seq                     int
	users                   []M
	passwords               map[int]string
	changed                 map[int]bool
	views                   map[int]M
	docs                    map[string]M
	lists                   map[string][]M
	titles                  []*Title
	downloads               []*Download
	releases                map[int]*Release
	scopes                  map[string][]*Release
	asks                    []*Ask
	messages, events        []M
	imports, holding        []M
	jobs                    []*Job
	checks                  map[int]*Title
	follows                 map[int]map[string]time.Time
	pictures                map[int]*file
	watched                 map[int]map[string]bool
	rowCounts               map[string]M
	plans                   []*plan
	moves                   map[int]*moveRun
	listeners               map[chan liveEvent]bool
	liveID                  int
	setupOpen, setupSkipped bool
	empty                   bool
	paused                  bool
	boot                    string
}

type plan struct {
	at time.Time
	do func()
}

type person struct {
	id              int
	name, display   string
	role            string
	perms           []string
	rating          string
	twoFactor       bool
	seen            time.Duration
	provider, state string
}

var allPerms = []string{"ask", "ask_four_k", "auto_approve", "auto_approve_shows", "auto_approve_four_k", "approve", "manage_library",
	"settings", "save_files"}

var family = []person{
	{id: 2, name: "lena", display: "Lena Moreau", role: "admin", seen: 40 * time.Minute, provider: "plex",
		perms: []string{"ask", "ask_four_k", "auto_approve", "auto_approve_shows", "approve", "manage_library", "save_files"}},
	{id: 3, name: "marek", display: "Marek Novak", role: "member", perms: []string{"ask", "save_files"}, seen: 5 * time.Hour, provider: "jellyfin"},
	{id: 4, name: "iris", display: "Iris Lund", role: "member", perms: []string{"ask", "ask_four_k"}, seen: 26 * time.Hour, twoFactor: true},
	{id: 5, name: "pip", display: "Pip Reyes", role: "member", perms: []string{"ask"}, rating: "PG", seen: 70 * time.Hour},
}

func newWorld(id string, cfg Config, empty bool, now time.Time) *World {
	w := &World{id: id, born: now, used: now, last: now, started: now, seq: 1000, passwords: map[int]string{}, changed: map[int]bool{}, views: map[int]M{},
		docs: map[string]M{}, lists: map[string][]M{}, releases: map[int]*Release{}, scopes: map[string][]*Release{}, checks: map[int]*Title{},
		follows: map[int]map[string]time.Time{}, pictures: map[int]*file{}, watched: map[int]map[string]bool{}, rowCounts: map[string]M{}, moves: map[int]*moveRun{},
		listeners: map[chan liveEvent]bool{}, empty: empty, boot: token(6)}
	w.seedPeople(cfg)
	w.seedSettings()
	if !empty {
		w.seedTitles()
		w.seedMusic()
		w.seedDownloads()
		w.seedAsks()
		w.seedTools()
		w.seedHistory()
	}
	return w
}

func (w *World) next() int {
	w.seq++
	return w.seq
}

func (w *World) at(d time.Duration) string { return iso(w.last.Add(d)) }

func (w *World) later(d time.Duration, do func()) {
	w.plans = append(w.plans, &plan{w.last.Add(d), do})
}

func (w *World) user(id int) M {
	for _, u := range w.users {
		if u["id"] == id {
			return u
		}
	}
	return nil
}

func (w *World) who(id int) M {
	u := w.user(id)
	if u == nil {
		return M{"id": id, "name": "gone", "display_name": "Someone who left"}
	}
	return M{"id": id, "name": u["name"], "display_name": u["display_name"]}
}

func (w *World) addUser(p person, password string) M {
	u := M{"id": p.id, "name": p.name, "display_name": p.display, "role": p.role, "state": "active", "perms": anys(p.perms),
		"two_factor": p.twoFactor, "password": true, "links": A{}, "sso_links": A{}, "created_at": w.at(-time.Duration(400-p.id*30) * 24 * time.Hour),
		"avatar": nil, "last_seen_at": w.at(-p.seen), "max_rating": p.rating, "rating_country": "US", "off_reason": "", "language": "",
		"opens_on": "home"}
	if !w.empty {
		u["avatar"] = fmt.Sprintf("/api/v1/users/%d/avatar", p.id)
	}
	if p.provider != "" {
		u["links"] = A{M{"provider": p.provider, "name": p.name + ".demo"}}
	}
	w.users = append(w.users, u)
	w.passwords[p.id] = password
	w.views[p.id] = M{}
	return u
}

func (w *World) seedPeople(cfg Config) {
	owner := person{id: 1, name: cfg.User, display: "Noor Haldane", role: "owner", perms: allPerms}
	w.addUser(owner, cfg.Password)
	if w.empty {
		return
	}
	w.views[1] = M{"welcome_seen": "1", "welcome.seen": "1"}
	for _, p := range family {
		w.addUser(p, cfg.Password)
		w.views[p.id] = M{"welcome_seen": "1", "welcome.seen": "1"}
	}
	w.follow(1, "show", "920003", -9*24*time.Hour)
	w.follow(1, "show", "920101", -6*24*time.Hour)
	w.follow(1, "movie", "910025", -3*24*time.Hour)
	w.follow(3, "show", "920003", -20*24*time.Hour)
}

func (w *World) follow(user int, kind, ref string, ago time.Duration) {
	if w.follows[user] == nil {
		w.follows[user] = map[string]time.Time{}
	}
	w.follows[user][kind+":"+ref] = w.last.Add(ago)
}

func (w *World) unfollow(user int, kind, ref string) { delete(w.follows[user], kind+":"+ref) }

func (w *World) isFollowing(user int, kind, ref string) bool {
	_, ok := w.follows[user][kind+":"+ref]
	return ok
}

func (w *World) doc(path string) M {
	d := w.docs[path]
	if d == nil {
		if _, ok := defaults[path]; ok {
			d = defaultDoc(path, w.last)
		} else {
			d = M{}
		}
		w.docs[path] = d
	}
	return d
}

func (w *World) partOn(part string) bool {
	switch part {
	case "core":
		return true
	case "media", "title":
		return w.partOn("movies") || w.partOn("shows") || w.partOn("music")
	}
	for _, p := range list(w.doc("/parts")["parts"]) {
		if m := obj(p); m["part"] == part {
			return truth(m["on"])
		}
	}
	return true
}

func (w *World) partName(part string) string {
	for _, p := range list(w.doc("/parts")["parts"]) {
		if m := obj(p); m["part"] == part {
			return str(m["name"])
		}
	}
	return part
}

func (w *World) find(name string, key string, value any) M {
	for _, m := range w.lists[name] {
		if fmt.Sprint(m[key]) == fmt.Sprint(value) {
			return m
		}
	}
	return nil
}

func (w *World) add(name string, m M) M {
	if m["id"] == nil {
		m["id"] = w.next()
	}
	w.lists[name] = append(w.lists[name], m)
	return m
}

func (w *World) remove(name string, key string, value any) M {
	for i, m := range w.lists[name] {
		if fmt.Sprint(m[key]) == fmt.Sprint(value) {
			w.lists[name] = append(append([]M{}, w.lists[name][:i]...), w.lists[name][i+1:]...)
			return m
		}
	}
	return nil
}
