package main

import (
	"fmt"
	"sort"
	"strings"
	"time"
)

type asker struct {
	user      int
	at        time.Time
	watchlist bool
}

type Ask struct {
	id                     int
	kind, ref              string
	seasons                []int
	episodes               A
	future                 bool
	quality                string
	albums                 []string
	by                     int
	others                 []asker
	at, decided, available time.Time
	decider                int
	note, state, problem   string
	title, folder          int
	auto                   bool
}

func (a *Ask) people() []int {
	out := []int{a.by}
	for _, o := range a.others {
		out = append(out, o.user)
	}
	return out
}

func (a *Ask) about(t *Title) bool { return a.kind == t.kind && a.ref == t.ref() }

func (a *Ask) hasAlbum(mbid string) bool { return len(a.albums) == 0 || contains(a.albums, mbid) }

func (a *Ask) mine(user int) bool { return contains(a.people(), user) }

func (a *Ask) open() bool { return a.state == "asked" || a.state == "approved" }

func (w *World) whos(ids []int) A {
	out := A{}
	for _, id := range ids {
		out = append(out, w.who(id))
	}
	return out
}

func (c *Ctx) maySee(a *Ask) bool {
	return a.mine(c.auth.user) || c.allowed("approve") || c.allowed("manage_library")
}

func (w *World) askFor(kind, ref string) *Ask {
	var closed *Ask
	for i := len(w.asks) - 1; i >= 0; i-- {
		if a := w.asks[i]; a.kind == kind && a.ref == ref {
			if a.open() {
				return a
			}
			if closed == nil {
				closed = a
			}
		}
	}
	return closed
}

func askWords(c *Ctx, state string) string {
	switch state {
	case "asked":
		return c.L("Requested", "Angefragt")
	case "approved":
		return c.L("Approved", "Genehmigt")
	case "available":
		return c.L("Available", "Verfügbar")
	}
	return c.L("Declined", "Abgelehnt")
}

func (c *Ctx) titleAsk(a *Ask) M {
	return M{"id": a.id, "state": a.state, "state_label": askWords(c, a.state), "mine": a.mine(c.auth.user), "people": len(a.people()), "seasons": anys(a.seasons),
		"albums": a.albumRows()}
}

func (a *Ask) owned(w *World) M {
	out := M{"id": a.id, "state": a.state, "state_label": a.state, "asked_by": w.who(a.by), "asked_at": iso(a.at), "people": w.whos(a.people()),
		"decided_at": iso(a.decided), "note": a.note, "four_k": a.quality == "4k", "season_words": a.seasonWords(), "album_words": ""}
	if a.decider > 0 {
		out["decided_by"] = w.who(a.decider)
	}
	return out
}

func (a *Ask) seasonWords() string {
	if len(a.seasons) == 0 {
		return ""
	}
	parts := []string{}
	for _, n := range a.seasons {
		parts = append(parts, fmt.Sprint(n))
	}
	if len(parts) == 1 {
		return "Season " + parts[0]
	}
	return "Seasons " + strings.Join(parts, ", ")
}

func (a *Ask) albumRows() A {
	out := A{}
	for _, mbid := range a.albums {
		if al := albumBy[mbid]; al != nil {
			out = append(out, M{"mbid": mbid, "name": al.Name, "year": integer(al.Date[:4]), "edition": "", "songs": A{}, "songs_done": false})
		}
	}
	return out
}

func (a *Ask) covers(s *Slot) bool {
	switch {
	case s.season > 0:
		return len(a.seasons) == 0 || contains(a.seasons, s.season)
	case s.album != nil:
		return a.hasAlbum(s.album.MBID)
	}
	return a.quality != "4k" || s.version.rules == 2
}

func (c *Ctx) askView(a *Ask) M {
	w := c.w
	name, year, poster := "", 0, ""
	if cat := byTmdb[a.ref]; cat != nil {
		name, year, poster = cat.Name, cat.Year, cat.poster()
	} else if artist := artistBy[a.ref]; artist != nil {
		name, poster = artist.Name, artist.image()
	}
	rows := A{M{"id": a.by, "name": w.who(a.by)["name"], "display_name": w.who(a.by)["display_name"], "asked_at": iso(a.at), "from_watchlist": false}}
	for _, o := range a.others {
		rows = append(rows, M{"id": o.user, "name": w.who(o.user)["name"], "display_name": w.who(o.user)["display_name"], "asked_at": iso(o.at), "from_watchlist": o.watchlist})
	}
	qualityName := ""
	if a.quality == "4k" {
		qualityName = "4K"
	}
	out := M{"id": a.id, "kind": a.kind, "tmdb_id": a.ref, "ref": "", "seasons": anys(a.seasons), "season_words": a.seasonWords(), "episodes": a.episodes,
		"future_only": a.future, "four_k": a.quality == "4k", "quality": a.quality, "quality_name": qualityName, "albums": a.albumRows(), "artist_id": "",
		"album_words": "", "name": name, "year": year, "poster": poster, "state": a.state, "state_label": askWords(c, a.state), "title_id": a.title,
		"library_folder_id": a.folder, "asked_by": w.who(a.by), "asked_at": iso(a.at), "people": rows, "decided_at": iso(a.decided), "also_declined": A{},
		"note": a.note, "auto_approved": a.auto, "available_at": iso(a.available), "problem": a.problem, "adding": false, "mine": a.mine(c.auth.user), "via_plugin": ""}
	if a.kind == "artist" {
		out["tmdb_id"], out["ref"], out["artist_id"] = "", "mbid:"+a.ref, a.ref
		if len(a.albums) > 0 {
			out["album_words"] = fmt.Sprintf("%d albums", len(a.albums))
		}
	}
	if a.decider > 0 {
		out["decided_by"] = w.who(a.decider)
	}
	if a.state == "approved" && a.problem == "" {
		step, download := w.progress(a)
		out["step"] = step
		if download != nil {
			out["download"] = download
		}
	}
	return out
}

func (w *World) progress(a *Ask) (M, M) {
	step := func(kind, text string) M { return M{"kind": kind, "text": text, "searched_at": "", "next_search": ""} }
	t := w.title(a.title)
	if t == nil {
		return step("searching", ""), nil
	}
	seen := map[*Download]bool{}
	states := map[string]int{}
	total := 0
	for _, s := range t.slots {
		if !a.covers(s) {
			continue
		}
		total++
		states[s.state]++
		if s.dl != nil && s.dl.active() {
			seen[s.dl] = true
		}
	}
	if len(seen) > 0 {
		var size, left, speed int64
		phase := "waiting"
		for d := range seen {
			size += d.size
			left += d.left()
			speed += d.speedNow
			if d.phase != "waiting" {
				phase = d.phase
			}
		}
		eta := int64(0)
		if speed > 0 {
			eta = left / speed
		}
		download := M{"phase": phase, "downloads": len(seen), "size": size, "size_left": left, "size_done": size - left, "progress": float64(size-left) / float64(max(size, 1)), "eta": eta}
		if phase == "importing" || phase == "waiting_to_import" {
			return step("importing", ""), download
		}
		return step("downloading", ""), download
	}
	switch {
	case states["needs_a_decision"] > 0:
		return step("waiting_on_admin", ""), nil
	case states["searching"] > 0:
		return step("searching", ""), nil
	case states["not_out_yet"] == total && total > 0:
		return step("not_out", ""), nil
	}
	return M{"kind": "waiting", "text": "", "searched_at": w.at(-50 * time.Minute), "next_search": w.at(5 * time.Hour)}, nil
}

func (w *World) settleAsks(t *Title) {
	if t == nil {
		return
	}
	for _, a := range w.asks {
		if a.state != "approved" || !a.about(t) {
			continue
		}
		have, open := 0, 0
		for _, s := range t.slots {
			if !a.covers(s) || s.state == "not_out_yet" {
				continue
			}
			if s.have() {
				have++
			} else {
				open++
			}
		}
		if have > 0 && open == 0 {
			a.state, a.available, a.title = "available", w.last, t.id
			for _, user := range a.people() {
				w.message(user, "available", t.name()+" is ready to watch", a, 0)
			}
			w.changedAsk(a)
		}
	}
}

func (w *World) changedAsk(a *Ask) {
	w.tell("ask", M{"id": a.id, "state": a.state, "title_id": a.title})
}

func (w *World) message(user int, kind, text string, a *Ask, report int) {
	m := M{"id": w.next(), "created_at": iso(w.last), "kind": kind, "text": text, "ask_id": 0, "title_id": 0, "read_at": "", "report_id": report, "_user": user}
	if a != nil {
		m["ask_id"], m["title_id"] = a.id, a.title
	}
	w.messages = append(w.messages, m)
	w.tell("message", M{"id": m["id"], "user_id": user})
}

func (w *World) approve(a *Ask, by int, b M) {
	a.state, a.decider, a.decided, a.problem = "approved", by, w.last, ""
	if v := str(b["note"]); v != "" {
		a.note = v
	}
	if v := str(b["quality"]); v != "" {
		a.quality = v
	}
	if b["seasons"] != nil {
		a.seasons = ints(b["seasons"])
	}
	if b["albums"] != nil {
		a.albums = strs(b["albums"])
	}
	rules, folder := integer(b["pick_rules_id"]), integer(b["library_folder_id"])
	t := w.owned(a.kind, a.ref)
	fresh := t == nil
	switch {
	case a.kind == "artist" && fresh:
		if rules == 0 {
			rules = 3
		}
		if folder == 0 {
			folder = w.firstFolder("music")
		}
		t = w.addArtistTitle(artistBy[a.ref], rules, folder, func(al *CatalogAlbum) bool { return a.hasAlbum(al.MBID) }, 0)
	case a.kind == "artist":
		for _, al := range t.albums {
			if a.hasAlbum(al.MBID) {
				al.included = true
				al.setKeep(true)
			}
		}
	default:
		if rules == 0 {
			rules = 1
			if a.quality == "4k" {
				rules = 2
			}
		}
		if folder == 0 {
			folder = w.firstFolder(a.kind)
		}
		if fresh {
			t = w.addTitle(byTmdb[a.ref], rules, folder, 0)
			w.waitForRelease(t)
			if a.kind == "show" && len(a.seasons) > 0 {
				t.chooseSeasons("pick", a.seasons, w.last)
			}
		} else {
			for _, n := range a.seasons {
				t.keepSeason(n, true)
			}
			if a.quality == "4k" && t.rules != 2 {
				w.addVersion(t, M{"label": "4K", "pick_rules_id": 2, "library_folder_id": folder})
			}
		}
	}
	a.title, a.folder = t.id, t.folder
	if fresh {
		w.event(by, "title_added", t.name()+": added to the Library", t, nil, nil, M{"why_added": M{"ask": a.id}})
	}
	w.changedTitle(t)
	for _, sc := range w.wantedScopes(t) {
		w.search(sc, 0, true)
	}
	w.settleAsks(t)
}

func (c *Ctx) decision(a *Ask) M { return M{"ask": c.askView(a), "notice": ""} }

func (w *World) ask(id int) *Ask {
	for _, a := range w.asks {
		if a.id == id {
			return a
		}
	}
	return nil
}

func withAsk(fn func(c *Ctx, a *Ask) any) Handler {
	return func(c *Ctx) any {
		a := c.w.ask(c.id("id"))
		if a == nil || !c.maySee(a) {
			return notFound()
		}
		return fn(c, a)
	}
}

func (w *World) limitOf(user int, kind string) M {
	key := map[string]string{"movie": "movies_per_week", "show": "shows_per_week", "artist": "music_per_week"}[kind]
	week := integer(w.doc("/settings/asks")[key])
	if own := w.find("limits", "user_id", user); own != nil && own[key] != nil {
		week = integer(own[key])
	}
	used := 0
	first := time.Time{}
	for _, a := range w.asks {
		if a.by == user && a.kind == kind && w.last.Sub(a.at) < 7*24*time.Hour {
			used++
			if first.IsZero() || a.at.Before(first) {
				first = a.at
			}
		}
	}
	free := w.freeOfLimits(user) || week == 0
	out := M{"per_week": week, "used": used, "left": max(0, week-used), "retry_at": "", "no_limit": free}
	if !free && used >= week {
		out["retry_at"] = iso(first.Add(7 * 24 * time.Hour))
	}
	return out
}

func (w *World) freeOfLimits(user int) bool {
	u := w.user(user)
	return u == nil || u["role"] == "owner" || u["role"] == "admin" || contains(strs(u["perms"]), "approve")
}

func newAsk(c *Ctx) any {
	b := c.body
	id, kind := str(b["id"]), str(b["kind"])
	if kind == "" {
		kind = "movie"
	}
	ref := id[strings.LastIndex(id, ":")+1:]
	name := ""
	if cat := byTmdb[ref]; cat != nil && kind != "artist" {
		kind, name = cat.Kind, cat.Name
		if !c.kidOK(cat.Rating) {
			return bad(403, "this title is above your age rating")
		}
	} else if artist := artistBy[ref]; artist != nil {
		kind, name = "artist", artist.Name
	} else {
		return bad(404, "no such title")
	}
	quality := str(b["quality"])
	if quality == "4k" && !c.allowed("ask_four_k") {
		return bad(403, "you may not ask for 4K")
	}
	if truth(b["follow"]) {
		c.w.follow(c.auth.user, kind, ref, 0)
	}
	for _, a := range c.w.asks {
		if a.kind != kind || a.ref != ref || !a.open() || a.quality != quality || (kind != "movie" && !sameParts(a, b)) {
			continue
		}
		if a.mine(c.auth.user) {
			return M{"ask": c.askView(a), "joined": false, "already": true}
		}
		a.others = append(a.others, asker{user: c.auth.user, at: c.w.last})
		c.w.changedAsk(a)
		return M{"ask": c.askView(a), "joined": true, "already": false}
	}
	if limit := c.w.limitOf(c.auth.user, kind); !truth(limit["no_limit"]) && integer(limit["left"]) == 0 {
		return fail{429, M{"error": "you have used all your requests for this week", "code": "ask_limit", "retry_at": limit["retry_at"]}}
	}
	a := &Ask{id: c.w.next(), kind: kind, ref: ref, seasons: ints(b["seasons"]), episodes: list(b["episodes"]), future: truth(b["future_only"]), quality: quality,
		albums: strs(b["albums"]), by: c.auth.user, at: c.w.last, state: "asked"}
	for i, album := range a.albums {
		a.albums[i] = strings.TrimPrefix(album, "mbid:")
	}
	c.w.asks = append(c.w.asks, a)
	c.w.event(c.auth.user, "ask_made", str(c.me["display_name"])+" asked for "+name, c.w.owned(kind, ref), nil, nil, nil)
	settings := c.w.doc("/settings/asks")
	switch need := map[string]string{"movie": "auto_approve", "artist": "auto_approve", "show": "auto_approve_shows"}[kind]; {
	case c.me["role"] == "owner" && truth(settings[map[string]string{"movie": "owner_auto_approve", "artist": "owner_auto_approve", "show": "owner_auto_approve_shows"}[kind]]),
		c.me["role"] != "owner" && c.allowed(need) && (quality != "4k" || c.allowed("auto_approve_four_k")):
		a.auto = true
		c.w.approve(a, c.auth.user, M{})
	}
	c.w.changedAsk(a)
	return created{M{"ask": c.askView(a), "joined": false, "already": false}}
}

func sameParts(a *Ask, b M) bool {
	seasons, albums := ints(b["seasons"]), strs(b["albums"])
	if len(seasons) != len(a.seasons) || len(albums) != len(a.albums) {
		return false
	}
	for _, n := range seasons {
		if !contains(a.seasons, n) {
			return false
		}
	}
	for _, m := range albums {
		if !contains(a.albums, strings.TrimPrefix(m, "mbid:")) {
			return false
		}
	}
	return true
}

func (a *Ask) bucket() string {
	switch {
	case a.state == "asked":
		return "pending"
	case a.state == "turned_down":
		return "turned_down"
	case a.state == "available":
		return "done"
	case a.problem != "" || a.title == 0:
		return "failed"
	}
	return "processing"
}

func (c *Ctx) stories() []M {
	out := []M{}
	for _, m := range c.w.messages {
		if m["_user"] == c.auth.user {
			out = append(out, m)
		}
	}
	return out
}

func (w *World) report(id int) M { return w.find("reports", "id", id) }

func (c *Ctx) reportView(m M) M {
	out := clone(m).(M)
	out["mine"] = obj(m["made_by"])["id"] == c.auth.user
	out["kind_label"] = map[string]string{"picture": c.L("Picture problem", "Bildproblem"), "sound": c.L("Sound problem", "Tonproblem"),
		"subtitles": c.L("Subtitle problem", "Untertitelproblem"), "wont_play": c.L("Won't play", "Spielt nicht ab"), "other": c.L("Something else", "Etwas anderes")}[str(m["kind"])]
	out["state_label"] = map[string]string{"open": c.L("Open", "Offen"), "fixed": c.L("Fixed", "Behoben")}[str(m["state"])]
	return out
}

func (w *World) makeReport(t *Title, b M, by int) M {
	m := M{"created_at": iso(w.last), "title_id": t.id, "title_name": t.name(), "title_kind": t.kind, "year": t.year(), "poster": t.poster(), "album_id": 0,
		"album_name": "", "season": nil, "item_id": 0, "episode": 0, "track": 0, "item_name": "", "version_id": t.main().id, "version": "", "file_id": 0, "where": "",
		"kind": str(b["kind"]), "note": str(b["note"]), "state": "open", "made_by": w.who(by), "closed_by": nil, "closed_at": "", "reply": "", "mine": false}
	if b["season"] != nil {
		m["season"], m["where"] = integer(b["season"]), fmt.Sprintf("S%02d", integer(b["season"]))
	}
	for _, s := range t.slots {
		if item := integer(b["item_id"]); item > 0 && s.item == item {
			m["item_id"], m["episode"], m["season"], m["where"] = item, s.ep, s.season, s.label()
			if t.cat != nil {
				m["item_name"] = episodeName(t.cat, s.season, s.ep, false)
			}
			if s.file != nil {
				m["file_id"] = s.file.id
			}
			break
		}
	}
	if al := w.album(integer(b["album_id"])); al != nil {
		m["album_id"], m["album_name"], m["where"] = al.id, al.Name, al.Name
	}
	w.add("reports", m)
	w.event(by, "report_made", str(w.who(by)["display_name"])+" reported a problem with "+t.name(), t, nil, nil, M{"note": m["note"]})
	return m
}

func (w *World) openReports() int {
	n := 0
	for _, m := range w.lists["reports"] {
		if m["state"] == "open" {
			n++
		}
	}
	return n
}

func partsOf(c *Ctx, a *Ask) M {
	seasons, albums := M{}, M{}
	if cat := byTmdb[a.ref]; cat != nil {
		for i, count := range cat.Episodes {
			rows := A{}
			for ep := 1; ep <= count; ep++ {
				rows = append(rows, M{"number": ep, "name": episodeName(cat, i+1, ep, c.german()), "air_day": day(c.w.airs(cat, i+1, ep))})
			}
			seasons[fmt.Sprint(i+1)] = rows
		}
	}
	if artist := artistBy[a.ref]; artist != nil {
		for _, al := range artist.Albums {
			rows := A{}
			for _, tr := range al.Tracks {
				rows = append(rows, M{"disc": 1, "number": tr.number, "name": tr.name, "length_ms": tr.ms, "recording_id": uuidOf(al.MBID + tr.name)})
			}
			albums[al.MBID] = rows
		}
	}
	return M{"seasons": seasons, "albums": albums}
}

func init() {
	on("GET /asks", func(c *Ctx) any {
		count := M{"pending": 0, "processing": 0, "done": 0, "failed": 0, "turned_down": 0}
		rows := []*Ask{}
		for _, a := range c.w.asks {
			if !c.maySee(a) || (c.q("mine") != "" && c.q("mine") != "0" && c.q("mine") != "false" && !a.mine(c.auth.user)) {
				continue
			}
			if kind := c.q("kind"); kind != "" && kind != a.kind && !(kind == "music" && a.kind == "artist") {
				continue
			}
			count[a.bucket()] = count[a.bucket()].(int) + 1
			if state := c.q("state"); state != "" && state != a.state && state != a.bucket() {
				continue
			}
			rows = append(rows, a)
		}
		sort.SliceStable(rows, func(i, j int) bool { return rows[i].at.After(rows[j].at) })
		offset := min(c.qInt("offset", 0), len(rows))
		out := A{}
		for _, a := range rows[offset:min(len(rows), offset+c.qInt("limit", 200))] {
			out = append(out, c.askView(a))
		}
		return M{"asks": out, "counts": count, "total": len(rows)}
	})
	on("GET /asks/limit", func(c *Ctx) any {
		settings := c.w.doc("/settings/asks")
		lines := func(kind string) A {
			out := A{}
			for _, l := range list(obj(settings["qualities"])[kind]) {
				line := obj(l)
				if truth(line["hidden"]) || (truth(line["extra"]) && !c.allowed("ask_four_k")) {
					continue
				}
				out = append(out, M{"id": line["id"], "name": line["label"], "extra": line["extra"], "pick_rules_id": line["pick_rules_id"]})
			}
			return out
		}
		return M{"no_limit": c.w.freeOfLimits(c.auth.user), "movies": c.w.limitOf(c.auth.user, "movie"), "shows": c.w.limitOf(c.auth.user, "show"),
			"music": c.w.limitOf(c.auth.user, "artist"), "pick_many": settings["pick_many"], "four_k": M{"movie": c.allowed("ask_four_k"), "show": c.allowed("ask_four_k")},
			"qualities": M{"movie": lines("movie"), "show": lines("show")}}
	})
	on("GET /asks/{id}", withAsk(func(c *Ctx, a *Ask) any { return c.askView(a) }))
	on("GET /asks/{id}/parts", withAsk(func(c *Ctx, a *Ask) any { return partsOf(c, a) }))
	on("POST /asks", newAsk)
	on("POST /asks/{id}/approve", withAsk(func(c *Ctx, a *Ask) any {
		c.w.approve(a, c.auth.user, c.body)
		for _, also := range list(c.body["also_copies"]) {
			copy := obj(also)
			if t := c.w.title(a.title); t != nil {
				c.w.addVersion(t, M{"label": strings.ToUpper(str(copy["quality"])), "pick_rules_id": copy["pick_rules_id"], "library_folder_id": copy["library_folder_id"]})
			}
		}
		for _, user := range a.people() {
			c.w.message(user, "approved", str(c.askView(a)["name"])+" was approved", a, 0)
		}
		c.w.event(c.auth.user, "ask_approved", "Approved "+str(c.askView(a)["name"]), c.w.title(a.title), nil, nil, nil)
		c.w.changedAsk(a)
		return c.decision(a)
	}))
	on("POST /asks/{id}/turn-down", withAsk(func(c *Ctx, a *Ask) any {
		a.state, a.decider, a.decided, a.note = "turned_down", c.auth.user, c.w.last, str(c.body["note"])
		for _, user := range a.people() {
			c.w.message(user, "turned_down", str(c.askView(a)["name"])+" was declined", a, 0)
		}
		c.w.event(c.auth.user, "ask_turned_down", "Declined "+str(c.askView(a)["name"]), nil, nil, nil, M{"note": a.note})
		c.w.changedAsk(a)
		return c.decision(a)
	}))
	on("POST /asks/remove", func(c *Ctx) any {
		ids, filter, only := ints(c.body["ids"]), str(c.body["filter"]), str(c.body["only"])
		kept, n := []*Ask{}, 0
		for _, a := range c.w.asks {
			gone := c.maySee(a) && (contains(ids, a.id) || (filter != "" && (filter == a.bucket() || filter == a.state)))
			if gone && only != "" && only != a.bucket() && only != a.state {
				gone = false
			}
			if gone {
				n++
				c.w.tell("ask_removed", M{"id": a.id})
			} else {
				kept = append(kept, a)
			}
		}
		c.w.asks = kept
		for _, id := range ints(c.body["failed_downloads"]) {
			if d := c.w.download(id); d != nil {
				c.w.dropDownload(d, true)
				n++
			}
		}
		return M{"removed": n}
	})
	on("DELETE /asks/{id}", withAsk(func(c *Ctx, a *Ask) any {
		if a.by != c.auth.user && !c.allowed("approve") {
			for i, o := range a.others {
				if o.user == c.auth.user {
					a.others = append(a.others[:i], a.others[i+1:]...)
				}
			}
			return nil
		}
		for i, x := range c.w.asks {
			if x == a {
				c.w.asks = append(append([]*Ask{}, c.w.asks[:i]...), c.w.asks[i+1:]...)
				break
			}
		}
		c.w.tell("ask_removed", M{"id": a.id})
		return nil
	}))
	on("GET /messages", func(c *Ctx) any {
		rows, unread := A{}, 0
		mine := c.stories()
		for i := len(mine) - 1; i >= 0; i-- {
			if mine[i]["read_at"] == "" {
				unread++
			}
			rows = append(rows, mine[i])
		}
		waiting, reports := 0, 0
		if c.allowed("approve") {
			for _, a := range c.w.asks {
				if a.state == "asked" {
					waiting++
				}
			}
			reports = c.w.openReports()
		}
		return M{"messages": rows, "unread": unread, "waiting": waiting, "reports_open": reports}
	})
	on("POST /messages/read", func(c *Ctx) any {
		for _, m := range c.stories() {
			m["read_at"] = iso(c.w.last)
		}
		return nil
	})
	on("GET /asked-by", func(c *Ctx) any {
		titles := M{}
		for _, a := range c.w.asks {
			if a.title == 0 || !c.maySee(a) || (c.q("title_id") != "" && c.qInt("title_id", 0) != a.title) {
				continue
			}
			rows := A{}
			for _, user := range a.people() {
				rows = append(rows, M{"id": user, "name": c.w.who(user)["display_name"], "asked_at": iso(a.at), "me": user == c.auth.user})
			}
			titles[fmt.Sprint(a.title)] = M{"askers": rows}
		}
		return M{"titles": titles}
	})
	on("GET /reports", func(c *Ctx) any {
		rows := A{}
		all := c.w.lists["reports"]
		for i := len(all) - 1; i >= 0; i-- {
			view := c.reportView(all[i])
			if (c.allowed("manage_library") || truth(view["mine"])) && (c.q("state") == "" || c.q("state") == view["state"]) {
				rows = append(rows, view)
			}
		}
		return M{"reports": rows, "open": c.w.openReports()}
	})
	on("POST /reports", func(c *Ctx) any {
		t := c.w.title(integer(c.body["title_id"]))
		if t == nil {
			return notFound()
		}
		return created{M{"report": c.reportView(c.w.makeReport(t, c.body, c.auth.user))}}
	})
	on("POST /reports/{id}/fix", func(c *Ctx) any {
		m := c.w.report(c.id("id"))
		if m == nil {
			return notFound()
		}
		m["state"], m["reply"], m["closed_at"], m["closed_by"] = "fixed", str(c.body["reply"]), iso(c.w.last), c.w.who(c.auth.user)
		c.w.message(integer(obj(m["made_by"])["id"]), "report_fixed", "Fixed: "+str(m["title_name"]), nil, integer(m["id"]))
		c.w.event(c.auth.user, "report_fixed", "Fixed a problem with "+str(m["title_name"]), c.w.title(integer(m["title_id"])), nil, nil, M{"reply": m["reply"]})
		return M{"report": c.reportView(m)}
	})
	on("POST /reports/{id}/reopen", func(c *Ctx) any {
		m := c.w.report(c.id("id"))
		if m == nil {
			return notFound()
		}
		m["state"], m["reply"], m["closed_at"], m["closed_by"] = "open", "", "", nil
		c.w.event(c.auth.user, "report_reopened", "Reopened a problem with "+str(m["title_name"]), c.w.title(integer(m["title_id"])), nil, nil, nil)
		return M{"report": c.reportView(m)}
	})
	limits := func(c *Ctx, u M) M {
		own := c.w.find("limits", "user_id", u["id"])
		if own == nil {
			own = M{"folders": M{"movie": 0, "show": 0, "music": 0}}
		}
		return M{"user_id": u["id"], "name": u["display_name"], "role": u["role"], "movies_per_week": own["movies_per_week"], "shows_per_week": own["shows_per_week"],
			"music_per_week": own["music_per_week"], "no_limit": c.w.freeOfLimits(integer(u["id"])), "folders": own["folders"]}
	}
	on("GET /ask-limits", func(c *Ctx) any {
		rows := A{}
		for _, u := range c.w.users {
			rows = append(rows, limits(c, u))
		}
		return M{"limits": rows}
	})
	on("PUT /ask-limits/{id}", func(c *Ctx) any {
		u := c.w.user(c.id("id"))
		if u == nil {
			return notFound()
		}
		c.w.remove("limits", "user_id", u["id"])
		c.w.add("limits", M{"user_id": u["id"], "movies_per_week": c.body["movies_per_week"], "shows_per_week": c.body["shows_per_week"],
			"music_per_week": c.body["music_per_week"], "folders": merge(M{"movie": 0, "show": 0, "music": 0}, obj(c.body["folders"]))})
		return limits(c, u)
	})
	on("GET /settings/asks/plex-friends", func(c *Ctx) any {
		return M{"on": truth(c.w.doc("/settings/asks")["plex_friends"]), "owner_linked": true, "people": A{
			M{"user_id": 2, "name": "Lena Moreau", "plex_name": "lena.demo", "kid": false, "checked_at": c.w.at(-20 * time.Minute), "error": "", "asked": 2}}}
	})
	check := func(c *Ctx) M {
		found := A{}
		for _, id := range []int{17, 21} {
			if t := c.w.title(id); t != nil {
				found = append(found, M{"id": t.id, "kind": t.kind, "name": t.name(), "year": t.year(), "tmdb_id": t.ref(), "bytes": t.size(), "files": 1, "service": "Harbor Stream"})
			}
		}
		at := c.w.last.Add(-3 * time.Hour)
		if v, ok := c.w.doc("/mock/streaming")["at"].(string); ok {
			return M{"running": false, "checked": len(c.w.titles), "total": len(c.w.titles), "failed": 0, "region": "CH", "found": found, "started_at": v, "finished_at": v}
		}
		return M{"running": false, "checked": len(c.w.titles), "total": len(c.w.titles), "failed": 0, "region": "CH", "found": found, "started_at": iso(at), "finished_at": iso(at.Add(time.Minute))}
	}
	on("GET /settings/asks/streaming-cleanup", func(c *Ctx) any { return check(c) })
	on("POST /settings/asks/streaming-cleanup", func(c *Ctx) any {
		c.w.doc("/mock/streaming")["at"] = iso(c.w.last)
		return check(c)
	})
	on("GET /watch-services", func(c *Ctx) any {
		rows := A{}
		for _, s := range services {
			rows = append(rows, M{"id": s.id, "name": s.name, "logo": ""})
		}
		region := c.q("region")
		if region == "" {
			region = "CH"
		}
		return M{"region": region, "services": rows}
	})
}

func (w *World) seedAsks() {
	add := func(slug string, by int, hours int, state string, change func(a *Ask)) *Ask {
		cat := bySlug[slug]
		a := &Ask{id: w.next(), kind: cat.Kind, ref: cat.Tmdb, by: by, at: w.last.Add(-time.Duration(hours) * time.Hour), state: state, episodes: A{}}
		if t := w.owned(cat.Kind, cat.Tmdb); t != nil {
			a.title, a.folder = t.id, t.folder
		}
		if state != "asked" {
			a.decider, a.decided = 1, a.at.Add(40*time.Minute)
		}
		if state == "available" {
			a.available = a.at.Add(5 * time.Hour)
		}
		if change != nil {
			change(a)
		}
		w.asks = append(w.asks, a)
		return a
	}
	add("ember-tide", 3, 2, "asked", func(a *Ask) { a.others = []asker{{user: 4, at: w.last.Add(-time.Hour)}} })
	add("starling-court", 2, 5, "asked", func(a *Ask) { a.seasons = []int{1, 2} })
	add("quiet-machines", 4, 9, "asked", func(a *Ask) { a.quality = "4k" })
	w.asks = append(w.asks, &Ask{id: w.next(), kind: "artist", ref: artists[5].MBID, by: 3, at: w.last.Add(-20 * time.Hour), state: "asked", episodes: A{},
		albums: []string{artists[5].Albums[0].MBID}})
	add("salt-and-ember", 3, 26, "approved", nil)
	add("tidewater", 2, 70, "approved", func(a *Ask) { a.seasons = []int{4} })
	add("the-quiet-hours", 4, 30, "approved", func(a *Ask) { a.problem = "The Library folder was not reachable when it was added." })
	add("harbor-lights", 3, 120, "available", nil)
	add("deep-field", 4, 160, "available", nil)
	add("pip-and-the-paper-boat", 5, 200, "available", nil)
	add("velvet-static", 5, 60, "turned_down", func(a *Ask) { a.note = "Not one for you yet, sorry!" })
	for _, a := range w.asks {
		if a.state == "available" && a.by != 1 {
			w.message(a.by, "available", byTmdb[a.ref].Name+" is ready to watch", a, 0)
		}
	}
	mine := add("the-cartographers", 1, 300, "available", nil)
	w.message(1, "available", "The Cartographers is ready to watch", mine, 0)
	w.makeReport(w.title(12), M{"kind": "sound", "note": "The sound is out of step from the middle on.", "season": 1.0, "item_id": 120103.0}, 3)
	fixed := w.makeReport(w.title(2), M{"kind": "subtitles", "note": "German subtitles are missing."}, 4)
	fixed["state"], fixed["reply"], fixed["closed_at"], fixed["closed_by"] = "fixed", "Found some, try again.", w.at(-20*time.Hour), w.who(1)
}
