package main

import (
	"fmt"
	"net/url"
	"sort"
	"strings"
	"time"
)

func (c *Ctx) row(d *Download) M {
	w := c.w
	client := w.client(d.client)
	r := M{"id": d.id, "state": d.state, "label": d.name, "text": d.text, "progress": d.got, "speed": d.speedNow, "up_speed": d.upNow, "seeds": d.seeds,
		"peers": d.peers, "seeds_total": d.seeds * 4, "peers_total": d.peers * 3, "eta": d.eta(), "active": d.active(), "seeding": d.state == "seeding",
		"phase": d.phase, "name": d.name, "title_id": 0, "title": "", "year": 0, "version": "", "downloader": str(client["name"]),
		"path": d.folder + "/" + d.name, "downloader_kind": str(client["kind"]), "protocol": d.protocol, "size": d.size, "started_at": iso(d.started),
		"finished_at": iso(d.finished), "updated_at": iso(w.last), "slot_state": "", "can_act": true, "client_locked": false, "hide_only": false,
		"downloader_gone": client == nil, "can_import": d.phase == "needs_a_decision" || d.phase == "import_refused", "refused_why": d.refused,
		"import_folder": "", "cleanup_wait": A{}, "replaced": d.replaced, "kind": d.kind, "episodes": A{}, "covers": "", "album": "",
		"client_item": d.outside, "files_stay": d.state == "seeding", "outside": d.outside, "linked": d.linked, "downloader_id": d.client, "hash": d.hash,
		"category": d.category, "tags": anys(d.tags), "automatic": d.automatic, "group": "", "requested_by": d.requestedBy, "source_name": "", "source_id": 0,
		"posted_at": "", "client_hint": d.hint, "queue_pos": 0, "tracker": d.tracker, "tracker_problem": d.trackerProblem,
		"live_key": fmt.Sprintf("%d:%s", d.client, d.hash), "limit_down": d.limitDown, "limit_up": d.limitUp, "placed": "", "members": A{}}
	if d.outside {
		r["id"] = 0
	}
	if d.phase == "needs_a_decision" || d.phase == "import_refused" {
		r["import_folder"] = d.folder + "/" + d.name
	}
	if d.protocol == "torrent" {
		r["ratio"], r["availability"] = d.ratio(), d.availability
	}
	if d.limits != nil {
		r["limits"] = d.limits
	}
	if d.rel != nil {
		r["group"], r["source_name"], r["source_id"], r["posted_at"] = d.rel.group, d.rel.sourceName, d.rel.source, iso(d.rel.published)
	}
	if d.phase == "waiting" {
		r["queue_pos"] = w.queuePos(d)
	}
	if t := d.title; t != nil {
		r["title_id"], r["title"], r["year"] = t.id, t.name(), t.year()
		if s := d.first(); s != nil {
			r["slot_state"], r["version"] = s.state, s.version.label
			if s.album != nil {
				r["album"] = s.album.Name
			}
			if d.phase == "done" {
				r["placed"] = w.folderPath(t.folder) + "/" + w.dirOf(t)
			}
		}
		eps, here := A{}, 0
		for _, s := range d.slots {
			if s.season > 0 {
				eps = append(eps, c.episodeLine(s))
			}
			if s.dl == d || s.have() {
				here++
			}
		}
		r["episodes"] = eps
		if len(eps) > 1 {
			r["pack"] = M{"from": d.slots[0].ep, "to": d.slots[len(d.slots)-1].ep, "taken": here, "total": len(d.slots)}
			r["covers"] = fmt.Sprintf("S%02d", d.slots[0].season)
		}
	}
	return r
}

func (c *Ctx) episodeLine(s *Slot) M {
	if s.track != nil {
		return M{"slot_id": s.id, "season": 0, "episode": s.track.number, "label": s.label(), "name": s.track.name, "state": s.state, "track": true}
	}
	return M{"slot_id": s.id, "season": s.season, "episode": s.ep, "label": s.label(), "name": episodeName(s.title.cat, s.season, s.ep, c.german()),
		"state": s.state, "track": false}
}

func (d *Download) active() bool {
	return contains([]string{"waiting", "downloading", "stalled", "paused", "waiting_to_import", "importing"}, d.phase)
}

func (w *World) queue(client int) []*Download {
	out := []*Download{}
	for _, d := range w.downloads {
		if d.client == client && d.phase == "waiting" {
			out = append(out, d)
		}
	}
	return out
}

func (w *World) queuePos(d *Download) int {
	for i, x := range w.queue(d.client) {
		if x == d {
			return len(w.queue(d.client)) - i
		}
	}
	return 0
}

func (c *Ctx) clients() M {
	out := A{}
	for _, m := range c.w.lists["downloaders"] {
		id := integer(m["id"])
		down, up, paused := c.w.clientLimit(id)
		var speed, upSpeed, left int64
		for _, d := range c.w.downloads {
			if d.client == id {
				speed += d.speedNow
				upSpeed += d.upNow
				if d.active() {
					left += d.left()
				}
			}
		}
		seconds := int64(0)
		if speed > 0 {
			seconds = left / speed
		}
		out = append(out, M{"id": id, "name": m["name"], "kind": m["kind"], "protocol": m["protocol"], "controls": true, "torrent_controls": m["protocol"] == "torrent",
			"error": "", "status": M{"paused": paused, "speed": speed, "up_speed": upSpeed, "speed_limit": down, "up_limit": up, "free_space": 2_140_000_000_000,
				"connection": "connected", "slow_mode": truth(m["_slow"]), "time_left": seconds}})
	}
	return M{"clients": out}
}

func (c *Ctx) downloadsView() M {
	rows, outside := A{}, 0
	var speed, up int64
	filter := c.qInt("client", 0)
	for i := len(c.w.downloads) - 1; i >= 0; i-- {
		d := c.w.downloads[i]
		speed += d.speedNow
		up += d.upNow
		if filter > 0 && d.client != filter {
			continue
		}
		if d.outside {
			outside++
			if !c.allowed("manage_library") || !truth(c.w.doc("/settings/downloaders")["downloads_sab_outside"]) && d.protocol == "usenet" {
				continue
			}
		} else if !c.allowed("manage_library") && (d.title == nil || c.w.askFor(d.title.kind, d.title.ref()) == nil) {
			continue
		}
		rows = append(rows, c.row(d))
	}
	clients := A{}
	for _, m := range c.w.lists["downloaders"] {
		clients = append(clients, M{"id": m["id"], "name": m["name"], "health": "ok", "stale": false, "seen_at": iso(c.w.last)})
	}
	return M{"downloads": rows, "totals": M{"speed": speed, "up_speed": up}, "clients": clients, "outside_total": outside, "next_cursor": "", "outside_rest": M{}, "boot": c.w.boot}
}

func okay(count int) M { return M{"ok": true, "count": count} }

func (w *World) act(d *Download, action string, deleteFiles bool, actor int) {
	switch action {
	case "pause":
		d.paused = true
		if d.active() {
			d.phase, d.state, d.speedNow = "paused", "paused", 0
			w.event(actor, "download_paused", w.about(d)+": paused", d.title, d.first(), d, M{"release": d.name, "progress": d.got})
		} else {
			d.upNow = 0
		}
	case "resume", "start", "force":
		d.paused, d.force = false, action == "force"
		if d.phase == "paused" || d.phase == "stalled" {
			d.phase, d.state, d.text = "waiting", "queued", ""
			if d.seeds == 0 && d.protocol == "torrent" {
				d.seeds, d.peers, d.availability = 3, 2, 3.2
			}
		}
	case "recheck":
		if d.phase == "downloading" || d.phase == "paused" || d.phase == "stalled" {
			d.phase, d.state, d.hint, d.next = "downloading", "downloading", "checking", w.last.Add(3*time.Second)
			got := d.got
			w.later(3*time.Second, func() {
				if d.hint == "checking" && got < 1 {
					d.hint, d.got = "", got
				}
			})
		}
	case "reannounce":
		d.trackerProblem = ""
		if d.phase == "stalled" {
			d.phase, d.state, d.text, d.seeds, d.peers, d.availability = "waiting", "queued", "", 6, 3, 6.1
			w.setSlots(d, "chosen", "")
		}
	case "retry":
		d.phase, d.state, d.text, d.got, d.failAt, d.finished = "waiting", "queued", "", 0, 0, time.Time{}
	case "remove", "hide":
		w.dropDownload(d, deleteFiles)
		w.event(actor, "download_removed", w.about(d)+": removed", d.title, d.first(), d, M{"release": d.name, "delete_files": deleteFiles})
		return
	case "top", "up", "down", "bottom":
		w.move(d, action)
	}
	w.changedDownload(d)
}

func (w *World) move(d *Download, action string) {
	at := -1
	places := []int{}
	for i, x := range w.downloads {
		if x.client == d.client && x.active() && x.phase != "importing" {
			if x == d {
				at = len(places)
			}
			places = append(places, i)
		}
	}
	if at < 0 {
		return
	}
	to := map[string]int{"top": len(places) - 1, "up": min(at+1, len(places)-1), "down": max(at-1, 0), "bottom": 0}[action]
	for at != to {
		next := at + 1
		if to < at {
			next = at - 1
		}
		w.downloads[places[at]], w.downloads[places[next]] = w.downloads[places[next]], w.downloads[places[at]]
		at = next
	}
}

func own(fn func(c *Ctx, d *Download) any) Handler {
	return func(c *Ctx) any {
		d := c.w.download(c.id("id"))
		if h := c.path("hash"); h != "" {
			d = c.w.item(c.id("id"), h)
		}
		if d == nil {
			return notFound()
		}
		return fn(c, d)
	}
}

func acting(action string) Handler {
	return own(func(c *Ctx, d *Download) any {
		c.w.act(d, action, truth(c.body["delete_files"]), c.auth.user)
		return okay(1)
	})
}

func (c *Ctx) detail(d *Download) any {
	log := A{}
	for _, e := range c.w.events {
		if e["DownloadID"] == d.id {
			log = append(log, M{"at": e["At"], "kind": e["Kind"], "summary": e["Summary"]})
		}
	}
	if len(log) == 0 {
		log = append(log, M{"at": iso(d.started), "kind": "download_queued", "summary": "Added in the downloader"})
	}
	out := M{"downloader": str(c.w.client(d.client)["name"]), "requested_by": d.requestedBy, "torrent_error": "", "log": log}
	if d.protocol == "torrent" {
		seeding := 0
		if !d.finished.IsZero() {
			seeding = int(c.w.last.Sub(d.finished).Seconds())
		}
		out["torrent"] = M{"size": d.size, "downloaded": d.size - d.left(), "uploaded": d.up, "wasted": d.size / 4000, "speed": d.speedNow, "up_speed": d.upNow,
			"eta": d.eta(), "ratio": d.ratio(), "seeds": d.seeds, "seeds_total": d.seeds * 4, "peers": d.peers, "peers_total": d.peers * 3,
			"added_at": iso(d.started), "done_at": iso(d.finished), "save_path": d.folder, "private": false, "seeding_time": seeding,
			"time_active": int(c.w.last.Sub(d.started).Seconds()), "last_activity": iso(c.w.last)}
	}
	return out
}

func (w *World) filesOf(d *Download) []M {
	if d.files == nil {
		if d.rel != nil {
			for i, f := range d.rel.files {
				d.files = append(d.files, M{"index": i, "name": f["path"], "size": f["size"], "priority": 1})
			}
		} else {
			d.files = []M{{"index": 0, "name": d.name + "/" + d.name + ".iso", "size": d.size - 2_000, "priority": 1},
				{"index": 1, "name": d.name + "/SHA256SUMS", "size": 2_000, "priority": 1}}
		}
	}
	for _, f := range d.files {
		f["progress"] = d.got
		if integer(f["priority"]) == 0 {
			f["progress"] = 0.0
		}
	}
	return d.files
}

func (w *World) trackersOf(d *Download) []M {
	if d.trackers == nil {
		host := d.tracker
		if host == "" {
			host = "tracker.example"
		}
		d.trackers = []M{
			{"url": "** [DHT] **", "tier": -1, "status": "working", "message": "", "seeds": d.seeds, "peers": d.peers, "next_check": 0, "fixed": true, "ref": "dht"},
			{"url": "https://" + host + "/announce", "tier": 0, "status": "working", "message": "", "seeds": d.seeds * 4, "peers": d.peers * 3, "next_check": 900,
				"fixed": false, "ref": "t0"},
		}
		if d.trackerProblem != "" {
			d.trackers[1]["status"], d.trackers[1]["message"] = "not_working", "The simulated tracker does not answer"
		}
	}
	return d.trackers
}

func (c *Ctx) swarm(d *Download) any {
	peers := A{}
	for i := 0; i < min(d.seeds+d.peers, 14); i++ {
		h := hash(d.hash, i)
		peers = append(peers, M{"address": fmt.Sprintf("192.0.2.%d:%d", 1+h%250, 20000+h%30000), "client": pick([]string{"qBittorrent/5.1", "Transmission 4.1", "Deluge 2.2"}, h),
			"progress": min(1, 0.4+float64(h%70)/100), "speed": d.speedNow / int64(i+2), "up_speed": d.upNow / int64(i+2), "country": pick([]string{"CH", "DE", "NO", "FR", "CA"}, h/3)})
	}
	return M{"trackers": anys(c.w.trackersOf(d)), "peers": peers}
}

func (c *Ctx) usenet(d *Download) any {
	articles := int(d.size / 750_000)
	tried := int(float64(articles) * d.got)
	missing := 0
	stages := A{M{"stage": "Download", "lines": A{fmt.Sprintf("Downloaded %.1f GB", float64(d.size-d.left())/1e9)}}}
	if d.phase == "failed" {
		missing = articles / 9
		stages = append(stages, M{"stage": "Repair", "lines": A{"Repair failed, not enough repair blocks"}})
	}
	if d.phase == "done" || d.hint == "unpacking" || d.hint == "finishing" {
		stages = append(stages, M{"stage": "Repair", "lines": A{"All files correct"}}, M{"stage": "Unpack", "lines": A{"Unpacked 1 file"}})
	}
	return M{"stages": stages, "job_servers": A{M{"name": "news.simulated.example", "amount": fmt.Sprintf("%.1f GB", float64(d.size-d.left())/1e9)}},
		"servers": M{"servers": A{M{"name": "news.simulated.example", "total": d.size - d.left(), "articles_tried": tried, "articles_found": tried - missing}}}}
}

func (w *World) outsideDownload(client M, name string, size int64) *Download {
	protocol := str(client["protocol"])
	d := &Download{id: w.next(), name: name, protocol: protocol, client: integer(client["id"]), size: size, rate: max(size/110, 900_000), phase: "waiting",
		state: "queued", started: w.last, prio: "normal", folder: "/downloads", tags: []string{}, outside: true, availability: 12}
	d.hash = fmt.Sprintf("%040x", hash(name, d.id))
	if protocol == "torrent" {
		d.seeds, d.peers, d.tracker = 41, 7, "tracker.example"
	}
	w.downloads = append(w.downloads, d)
	return d
}

func addTorrents(c *Ctx) any {
	client := c.w.client(c.id("id"))
	if client == nil {
		return notFound()
	}
	links, names, form := []string{}, []string{}, map[string]string{}
	if parts := c.parts(); len(parts) > 0 {
		for _, part := range parts {
			if part.name != "" {
				names = append(names, strings.TrimSuffix(strings.TrimSuffix(part.name, ".torrent"), ".nzb"))
			} else {
				form[part.field] = string(part.data)
			}
		}
		links = strings.Fields(form["links"])
	} else {
		links = strs(c.body["links"])
		form["category"], form["paused"] = str(c.body["category"]), fmt.Sprint(truth(c.body["paused"]))
	}
	badLinks, dupes := A{}, 0
	for _, link := range links {
		u, err := url.Parse(link)
		switch {
		case err != nil || (u.Scheme != "magnet" && u.Scheme != "http" && u.Scheme != "https"):
			badLinks = append(badLinks, link)
		case u.Query().Get("dn") != "":
			names = append(names, u.Query().Get("dn"))
		default:
			name := u.Path[strings.LastIndex(u.Path, "/")+1:]
			if name == "" {
				name = "Simulated item " + token(3)
			}
			names = append(names, strings.TrimSuffix(name, ".torrent"))
		}
	}
	added := 0
	for _, name := range names {
		dup := false
		for _, d := range c.w.downloads {
			dup = dup || d.name == name
		}
		if dup {
			dupes++
			continue
		}
		d := c.w.outsideDownload(client, name, 700_000_000+int64(hash(name)%3000)*1_000_000)
		d.category = form["category"]
		if form["save_path"] != "" {
			d.folder = form["save_path"]
		}
		if form["paused"] == "true" {
			d.paused, d.phase, d.state = true, "paused", "paused"
		}
		added++
	}
	return M{"added": added, "failed": 0, "pending": 0, "duplicates": dupes, "bad": badLinks, "dropped": 0}
}

func bulk(c *Ctx) any {
	n := 0
	for _, h := range strs(c.body["hashes"]) {
		if d := c.w.item(c.id("id"), h); d != nil {
			c.w.act(d, str(c.body["action"]), truth(c.body["delete_files"]), c.auth.user)
			n++
		}
	}
	return okay(n)
}

func (c *Ctx) eachHash(fn func(d *Download)) any {
	n := 0
	for _, h := range strs(c.body["hashes"]) {
		if d := c.w.item(c.id("id"), h); d != nil {
			fn(d)
			c.w.changedDownload(d)
			n++
		}
	}
	return okay(n)
}

func (c *Ctx) decisions() M {
	items := A{}
	for _, d := range c.w.downloads {
		if d.phase != "needs_a_decision" {
			continue
		}
		pack, ids := A{}, A{}
		for _, s := range d.slots {
			pack = append(pack, c.episodeLine(s))
			ids = append(ids, s.id)
		}
		s := d.first()
		item := M{"slot_id": s.id, "title_id": d.title.id, "title": d.title.name(), "year": d.title.year(), "version": s.version.label, "versions": len(d.title.versions),
			"why": "conflict", "reason": d.decide, "release_id": d.rel.id, "release_name": d.rel.name, "has_copy": s.file != nil,
			"incoming": M{"name": d.rel.name, "size": d.size, "read": d.rel.q.read(), "runtime": d.title.runtime() * 60}, "since": iso(d.finished), "retry_at": "",
			"kind": d.title.kind, "album": "", "download_id": d.id, "pack_slot_ids": ids, "pack": pack, "import_file": d.folder + "/" + d.name + "/" + d.name + ".mkv",
			"import_folder": d.folder + "/" + d.name, "reading": false}
		if s.season > 0 {
			item["episode"], item["import_file"] = c.episodeLine(s), ""
		}
		if s.file != nil {
			item["copy"] = M{"name": s.file.path, "size": s.file.size, "read": s.file.q.read(), "runtime": d.title.runtime() * 60}
		}
		items = append(items, item)
	}
	return M{"items": items, "count": len(items)}
}

func decide(c *Ctx) any {
	s := c.w.slot(c.id("id"))
	if s == nil || s.dl == nil || s.dl.phase != "needs_a_decision" {
		return notFound()
	}
	d := s.dl
	action, jobs, stopped := str(c.body["action"]), A{}, 0
	switch action {
	case "import":
		d.decide, d.phase, d.state, d.next = "", "importing", "completed", c.w.last.Add(3*time.Second)
		c.w.setSlots(d, "importing", "")
	case "search", "turn_down":
		rel := d.rel
		c.w.dropDownload(d, true)
		rel.state, rel.turnedFor = "turned_down", d.decide
		c.w.event(c.auth.user, "release_turned_down", "Turned down "+rel.name, d.title, s, nil, M{"release": rel.name, "release_id": rel.id, "reason": "by hand"})
		if action == "search" {
			jobs = append(jobs, c.w.search(c.w.scopeOf(d.title, s.id, 0, 0, s.version.id, 0), c.auth.user, true))
		}
	case "stop":
		for _, x := range d.slots {
			x.keep = false
			stopped++
		}
		c.w.dropDownload(d, false)
	}
	return M{"action": action, "job_ids": jobs, "stopped": stopped}
}

func init() {
	on("GET /downloads/view", func(c *Ctx) any { return c.downloadsView() })
	on("GET /downloads/clients", func(c *Ctx) any { return c.clients() })
	pauseAll := func(paused bool) Handler {
		return func(c *Ctx) any {
			for _, m := range c.w.lists["downloaders"] {
				m["_paused"] = paused
			}
			for _, d := range c.w.downloads {
				if d.phase != "downloading" && d.phase != "paused" && d.phase != "waiting" {
					continue
				}
				if paused {
					c.w.act(d, "pause", false, c.auth.user)
				} else {
					c.w.act(d, "resume", false, c.auth.user)
				}
			}
			return c.clients()
		}
	}
	on("POST /downloads/pause-all", pauseAll(true))
	on("POST /downloads/resume-all", pauseAll(false))
	on("POST /downloads/refresh", func(c *Ctx) any { return okay(len(c.w.downloads)) })
	on("GET /imports", func(c *Ctx) any {
		out := A{}
		for i := len(c.w.imports) - 1; i >= 0 && len(out) < c.qInt("limit", 100); i-- {
			out = append(out, c.w.imports[i])
		}
		return M{"imports": out}
	})
	for _, action := range []string{"pause", "resume", "recheck", "reannounce"} {
		on("POST /downloads/{id}/"+action, acting(action))
	}
	for _, action := range []string{"pause", "resume", "recheck", "reannounce", "top", "up", "down", "bottom", "retry", "remove"} {
		on("POST /downloaders/{id}/items/{hash}/"+action, acting(action))
	}
	on("POST /downloads/{id}/remove", own(func(c *Ctx, d *Download) any {
		rel, slots := d.rel, d.slots
		c.w.act(d, "remove", truth(c.body["delete_files"]), c.auth.user)
		if rel != nil && truth(c.body["turn_down"]) {
			rel.state, rel.turnedFor = "turned_down", "Removed by hand"
		}
		if rel != nil && truth(c.body["search_again"]) && len(slots) > 0 {
			c.w.search(c.w.scopeOf(rel.title, slots[0].id, 0, 0, slots[0].version.id, 0), c.auth.user, true)
		}
		return M{"id": d.id, "state": "removed", "client_note": "", "left": c.body["in_client"] == "leave"}
	}))
	on("POST /downloads/{id}/cancel-removal", own(func(c *Ctx, d *Download) any { return M{"cancelled": true} }))
	on("POST /downloads/{id}/mark-failed", own(func(c *Ctx, d *Download) any {
		c.w.failDownload(d, "marked failed by hand")
		if s := d.first(); s != nil {
			c.w.search(c.w.scopeOf(d.title, s.id, 0, 0, s.version.id, 0), c.auth.user, true)
		}
		return M{"id": d.id, "state": d.state, "label": d.name, "text": d.text, "progress": d.got, "speed": 0, "eta": 0, "active": false}
	}))
	on("POST /downloads/{id}/import", own(func(c *Ctx, d *Download) any {
		d.decide, d.refused, d.phase, d.state, d.next = "", "", "importing", "completed", c.w.last.Add(3*time.Second)
		c.w.setSlots(d, "importing", "")
		return okay(1)
	}))
	on("PUT /downloads/{id}/edition", own(func(c *Ctx, d *Download) any {
		d.decide, d.phase, d.next = "", "importing", c.w.last.Add(3*time.Second)
		return M{"download_id": d.id, "edition": str(c.body["edition"]), "confirmed": truth(c.body["confirm"])}
	}))
	for _, base := range []string{"/downloads/{id}", "/downloaders/{id}/items/{hash}"} {
		on("GET "+base+"/detail", own(func(c *Ctx, d *Download) any { return c.detail(d) }))
		on("GET "+base+"/files", own(func(c *Ctx, d *Download) any { return M{"files": anys(c.w.filesOf(d))} }))
		on("PUT "+base+"/files", own(func(c *Ctx, d *Download) any {
			for _, i := range ints(c.body["indexes"]) {
				if files := c.w.filesOf(d); i >= 0 && i < len(files) {
					files[i]["priority"] = integer(c.body["priority"])
				}
			}
			return okay(len(ints(c.body["indexes"])))
		}))
		on("GET "+base+"/swarm", own(func(c *Ctx, d *Download) any { return c.swarm(d) }))
		on("GET "+base+"/usenet", own(func(c *Ctx, d *Download) any { return c.usenet(d) }))
	}
	on("POST /downloaders/{id}/items/{hash}/priority", own(func(c *Ctx, d *Download) any {
		d.prio = str(c.body["priority"])
		if d.prio == "high" || d.prio == "force" {
			c.w.move(d, "top")
		}
		return okay(1)
	}))
	on("POST /downloaders/{id}/items/{hash}/trackers", own(func(c *Ctx, d *Download) any {
		urls := strs(c.body["urls"])
		for _, u := range urls {
			c.w.trackersOf(d)
			d.trackers = append(d.trackers, M{"url": u, "tier": len(d.trackers) - 1, "status": "updating", "message": "", "seeds": 0, "peers": 0, "next_check": 30,
				"fixed": false, "ref": "t" + token(4)})
		}
		return okay(len(urls))
	}))
	on("PUT /downloaders/{id}/items/{hash}/trackers", own(func(c *Ctx, d *Download) any {
		for _, t := range c.w.trackersOf(d) {
			if t["ref"] == c.body["ref"] {
				merge(t, M{"url": c.body["url"], "tier": c.body["tier"]})
			}
		}
		return okay(1)
	}))
	on("POST /downloaders/{id}/items/{hash}/trackers/remove", own(func(c *Ctx, d *Download) any {
		kept, refs := []M{}, strs(c.body["refs"])
		for _, t := range c.w.trackersOf(d) {
			if !contains(refs, str(t["ref"])) {
				kept = append(kept, t)
			}
		}
		d.trackers = kept
		return okay(len(refs))
	}))
	on("POST /downloaders/{id}/bulk", bulk)
	on("POST /downloaders/{id}/share-limits", func(c *Ctx) any {
		return c.eachHash(func(d *Download) {
			d.limits = M{"ratio": c.body["ratio"], "seeding_minutes": c.body["seeding_minutes"], "inactive_minutes": c.body["inactive_minutes"], "action": c.body["action"]}
		})
	})
	on("POST /downloaders/{id}/location", func(c *Ctx) any {
		return c.eachHash(func(d *Download) {
			d.folder = str(c.body["folder"])
			if v, ok := c.body["category"].(string); ok {
				d.category = v
			}
		})
	})
	on("POST /downloaders/{id}/speed-limits", func(c *Ctx) any {
		return c.eachHash(func(d *Download) { d.limitDown, d.limitUp = int64(num(c.body["down"])), int64(num(c.body["up"])) })
	})
	on("PUT /downloaders/{id}/speed-limit", func(c *Ctx) any {
		m := c.w.client(c.id("id"))
		if m == nil {
			return notFound()
		}
		m["_down"], m["_up"] = c.body["down"], c.body["up"]
		return okay(1)
	})
	on("POST /downloaders/{id}/slow-mode", func(c *Ctx) any {
		m := c.w.client(c.id("id"))
		if m == nil {
			return notFound()
		}
		m["_slow"] = truth(c.body["on"])
		return M{"ok": true, "slow_mode": m["_slow"]}
	})
	on("POST /downloaders/{id}/torrents", addTorrents)
	on("GET /needs-decision", func(c *Ctx) any { return c.decisions() })
	on("POST /needs-decision/{id}/decide", decide)
	on("GET /downloads/matches", func(c *Ctx) any {
		waiting := A{}
		for _, m := range c.w.lists["matches"] {
			if m["state"] == "waiting" {
				waiting = append(waiting, m)
			}
		}
		return M{"matches": waiting, "pending": len(waiting)}
	})
	on("POST /downloads/matches/run", func(c *Ctx) any { return M{"ok": true, "checked": len(c.w.lists["matches"])} })
	on("POST /downloads/matches/{id}/pick", func(c *Ctx) any {
		m := c.w.find("matches", "id", c.id("id"))
		if m == nil {
			return notFound()
		}
		switch {
		case truth(c.body["not_media"]):
			m["state"] = "not_media"
		case truth(c.body["skip"]):
			m["state"] = "skipped"
		default:
			m["state"] = "matched"
			if cat := byTmdb[str(c.body["candidate"])]; cat != nil {
				if d := c.w.item(integer(m["downloader_id"]), str(m["hash"])); d != nil {
					d.linked, d.kind = true, cat.Kind
					if t := c.w.owned(cat.Kind, cat.Tmdb); t != nil {
						d.title = t
					}
				}
			}
		}
		return m
	})
}

func (w *World) seedDownloads() {
	hours := func(n float64) time.Time { return w.last.Add(-time.Duration(n * float64(time.Hour))) }
	start := func(t *Title, season, item int, album int, match func(r *Release) bool) *Download {
		sc := w.scopeOf(t, 0, item, season, 0, album)
		for _, r := range w.releasesFor(sc) {
			if match(r) {
				d := w.choose(r, sc.slots, 0, false)
				d.started = hours(0.7)
				return d
			}
		}
		panic("no release to seed for " + t.name())
	}
	quality := func(res int, source, protocol string) func(r *Release) bool {
		return func(r *Release) bool { return r.q.res == res && r.q.source == source && r.protocol == protocol }
	}
	begin := func(d *Download, got float64, rate int64) {
		d.got, d.rate, d.phase, d.state = got, rate, "downloading", "downloading"
		w.setSlots(d, "downloading", "")
	}
	empty := func(t *Title, season int, from int) {
		for _, s := range t.slots {
			if s.season == season && s.ep >= from && s.file != nil {
				s.file, s.state = nil, "missing"
			}
		}
	}
	movie := func(id int) *Title { t := w.title(id); empty(t, 0, 0); return t }

	seeding := func(id int, ago float64, ratio float64) {
		t := w.title(id)
		s := t.slots[0]
		for _, r := range w.releasesFor(w.scopeOf(t, s.id, 0, 0, 0, 0)) {
			if r.protocol == "torrent" && r.q.res == s.file.q.res && r.passed {
				old := s.file
				s.file = nil
				d := w.choose(r, []*Slot{s}, 0, false)
				s.setFile(old)
				old.release, old.added, old.size = d.name, hours(ago), d.size
				d.phase, d.state, d.got, d.started, d.finished = "done", "seeding", 1, hours(ago+0.4), hours(ago)
				d.up = int64(float64(d.size) * ratio)
				w.imports = append(w.imports, M{"ID": w.next(), "DownloadID": d.id, "Kind": "download", "State": "done",
					"Plan":   A{M{"source_file": d.folder + "/" + d.name + ".mkv", "target_path": w.folderPath(1) + "/" + old.path}},
					"Result": A{M{"source_file": d.folder + "/" + d.name + ".mkv", "outcome": "placed", "placed_by": "hardlink", "error": ""}}})
				return
			}
		}
		panic("no torrent to seed for " + t.name())
	}
	seeding(1, 9, 1.4)
	seeding(4, 26, 0.9)

	tide := w.title(13)
	empty(tide, 4, 5)
	for _, s := range tide.slots {
		if s.season == 4 && s.ep == 5 && s.state == "missing" {
			begin(start(tide, 0, s.item, 0, quality(1080, "web_dl", "torrent")), 0.62, 2_300_000)
		}
	}
	lines := w.title(15)
	empty(lines, 2, 1)
	begin(start(lines, 2, 0, 0, quality(1080, "bluray", "torrent")), 0.78, 6_400_000)
	begin(start(movie(6), 0, 0, 0, quality(1080, "bluray", "usenet")), 0.31, 8_100_000)
	orchard := start(movie(7), 0, 0, 0, quality(1080, "bluray", "torrent"))
	begin(orchard, 0.97, 900_000)
	start(movie(5), 0, 0, 0, quality(1080, "web_dl", "torrent"))
	stuck := start(movie(8), 0, 0, 0, quality(1080, "web_dl", "torrent"))
	begin(stuck, 0.23, 1_000_000)
	stuck.phase, stuck.state, stuck.text, stuck.seeds, stuck.peers, stuck.availability = "stalled", "stalled", "No one is sharing it right now", 0, 0, 0.62
	stuck.trackerProblem = "announce"
	w.setSlots(stuck, "stalled", stuck.text)
	broken := start(movie(18), 0, 0, 0, quality(1080, "bluray", "usenet"))
	begin(broken, 0.88, 1_000_000)
	w.failDownload(broken, "Repair failed, too many articles are missing on the server")
	held := movie(22)
	held.slots[0].setFile(w.fileFor(held.slots[0], qualityOf(720, 22), hours(900), ""))
	choice := start(held, 0, 0, 0, quality(1080, "web_dl", "usenet"))
	choice.got, choice.finished = 1, hours(2)
	choice.decide = "edition is Extended in the file name, the Release says Theatrical"
	w.importDownload(choice)
	rest := start(movie(23), 0, 0, 0, quality(1080, "bluray", "torrent"))
	begin(rest, 0.14, 3_000_000)
	w.act(rest, "pause", false, 1)
	neon := w.owned("artist", artists[1].MBID)
	for _, a := range neon.albums {
		if a.Name == "Chrome Weather" {
			begin(start(neon, 0, 0, a.id, func(r *Release) bool { return r.q.format == "flac" && r.protocol == "torrent" }), 0.35, 420_000)
		}
	}
	image := w.outsideDownload(w.lists["downloaders"][0], "harbor-linux-26.04-desktop-amd64", 5_800_000_000)
	image.got, image.rate, image.phase, image.state, image.started, image.folder = 0.44, 1_200_000, "downloading", "downloading", hours(1), "/downloads/iso"
	loose := w.outsideDownload(w.lists["downloaders"][0], "Aurora.Protocol.2025.1080p.WEB-DL.DDP5.1.H.264-NOVA9", 7_300_000_000)
	loose.got, loose.phase, loose.state, loose.started, loose.finished, loose.up = 1, "done", "seeding", hours(50), hours(49), 3_900_000_000
	w.add("matches", M{"downloader_id": 1, "hash": loose.hash, "name": loose.name, "state": "waiting", "candidates": A{
		M{"id": "910121", "kind": "movie", "name": "Aurora Protocol", "year": bySlug["aurora-protocol"].Year, "poster": bySlug["aurora-protocol"].poster(), "score": 92}}})
	sort.SliceStable(w.downloads, func(i, j int) bool { return w.downloads[i].started.Before(w.downloads[j].started) })
}
