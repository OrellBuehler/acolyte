package main

import (
	"fmt"
	"slices"
	"strings"
	"time"
)

type moveItem struct {
	group, key, name, from, needs, old string
	folder, title, person, rules       M
	exists                             func() bool
	missing                            bool
	do                                 func() (titleID int, undo func())
}

type moveRun struct {
	record  M
	items   []*moveItem
	lines   []M
	undo    []func()
	done    int
	undoing bool
}

type oldApp struct {
	port    int
	version string
	name    string
}

var oldApps = map[string]oldApp{
	"radarr": {7878, "5.28.0", "Radarr"}, "sonarr": {8989, "4.0.16", "Sonarr"}, "lidarr": {8686, "2.14.5", "Lidarr"},
	"prowlarr": {9696, "2.1.5", "Prowlarr"}, "bazarr": {6767, "1.5.3", "Bazarr"}, "seerr": {5055, "3.0.1", "Seerr"},
	"overseerr": {5055, "1.34.0", "Overseerr"}, "qbittorrent": {8080, "5.1.2", "qBittorrent"}, "sabnzbd": {8080, "4.5.3", "SABnzbd"},
}

var moveLabels = map[string]string{"folders": "Library folders", "pick_rules": "Quality sets", "titles": "Titles", "sources": "Sources",
	"downloaders": "Downloaders", "naming": "File names", "subtitles": "Subtitles", "people": "People", "wishlist": "Requests", "alerts": "Alerts",
	"never_add": "Never add", "outside_lists": "Outside lists"}

var moveOrder = []string{"folders", "pick_rules", "naming", "sources", "downloaders", "outside_lists", "never_add", "titles", "subtitles", "people", "wishlist", "alerts"}

func (w *World) unownedOf(kind string, most int) []*CatalogTitle {
	out := []*CatalogTitle{}
	for _, cat := range catalog {
		if cat.ID == 0 && cat.Kind == kind && !cat.Upcoming && len(out) < most {
			out = append(out, cat)
		}
	}
	return out
}

func (w *World) dropTitle(t *Title) {
	w.titles = slices.DeleteFunc(w.titles, func(x *Title) bool { return x == t })
	w.changedTitle(t)
}

func (w *World) bring(cat *CatalogTitle) *Title {
	folder := w.firstFolder(cat.Kind)
	t := w.addTitle(cat, 1, folder, 0)
	for _, s := range t.slots {
		if s.state == "missing" {
			s.setFile(w.fileFor(s, qualityOf(1080, hash(cat.Tmdb)), w.last, ""))
			s.file.origin = "scan"
		}
	}
	return t
}

func (w *World) listed(group, name, key, list, needs string, make func() M) *moveItem {
	return &moveItem{group: group, key: key, name: name, needs: needs,
		exists: func() bool { return w.find(list, "name", name) != nil },
		do: func() (int, func()) {
			m := w.add(list, merge(make(), M{"name": name}))
			return 0, func() { w.remove(list, "id", m["id"]) }
		}}
}

func (w *World) moveItems(kind string) []*moveItem {
	items := []*moveItem{}
	add := func(i *moveItem) {
		i.from = fmt.Sprintf("%s %s[%d]", kind, i.group, len(items))
		items = append(items, i)
	}
	folder := func(old, folderKind string) {
		add(&moveItem{group: "folders", key: "folder:" + old, name: old, old: old, folder: M{"kind": folderKind}})
	}
	rules := func(name, preset string) {
		add(&moveItem{group: "pick_rules", key: "rules:" + kind + ":" + name, name: name,
			rules: M{"app": kind, "profile": strings.TrimPrefix(name, oldApps[kind].name+" "), "preset": preset, "name": name, "body": M{},
				"traits": A{M{"name": "HDR", "points": 200}, M{"name": "Repack", "points": 5}}, "skipped": A{}, "notes": A{}},
			exists: func() bool { return w.find("rules", "name", name) != nil },
			do: func() (int, func()) {
				r := clone(w.lists["rules"][0]).(M)
				r["id"], r["name"] = w.next(), name
				delete(r, "default")
				w.lists["rules"] = append(w.lists["rules"], r)
				return 0, func() { w.remove("rules", "id", r["id"]) }
			}})
	}
	titles := func(old, kindOf string, most int) {
		cats := w.unownedOf(kindOf, most)
		for _, cat := range catalog {
			if cat.ID != 0 && cat.Kind == kindOf {
				cats = append(cats, cat)
				break
			}
		}
		for i, cat := range cats {
			add(&moveItem{group: "titles", key: "title:" + kind + ":" + cat.Tmdb, name: fmt.Sprintf("%s (%d)", cat.Name, cat.Year), old: old,
				title:   M{"kind": kindOf, "library": "", "folder": old + "/" + cleanName(cat.Name)},
				missing: kind == "radarr" && i == most-1,
				exists:  func() bool { return w.owned(kindOf, cat.Tmdb) != nil },
				do: func() (int, func()) {
					t := w.bring(cat)
					return t.id, func() { w.dropTitle(t) }
				}})
		}
	}
	client := func(name, k string) {
		add(w.listed("downloaders", name, "downloader:"+name, "downloaders", "", func() M { return newDownloader(k, name, "http://"+k+".demo") }))
	}
	source := func(name, protocol, needs string) {
		add(w.listed("sources", name, "source:"+name, "sources", needs, func() M { return newSource(name, protocol, "torznab", "https://"+slug(name)+".example") }))
	}
	switch kind {
	case "radarr":
		folder("/old/movies", "movie")
		rules("Radarr HD-1080p", "1080p")
		source("Lantern Tracker", "torrent", "key")
		client("Old qBittorrent", "qbittorrent")
		titles("/old/movies", "movie", 5)
	case "sonarr":
		folder("/old/tv", "show")
		rules("Sonarr WEB-1080p", "1080p")
		source("Lantern Tracker", "torrent", "key")
		client("Old qBittorrent", "qbittorrent")
		titles("/old/tv", "show", 3)
	case "lidarr":
		folder("/old/music", "music")
		client("Old qBittorrent", "qbittorrent")
		for _, a := range artists[4:min(len(artists), 6)] {
			add(&moveItem{group: "titles", key: "title:lidarr:" + a.MBID, name: a.Name, old: "/old/music",
				title:  M{"kind": "artist", "library": "", "folder": "/old/music/" + cleanName(a.Name)},
				exists: func() bool { return w.owned("artist", a.MBID) != nil },
				do: func() (int, func()) {
					t := w.addArtistTitle(a, 3, w.firstFolder("music"), func(*CatalogAlbum) bool { return true }, 0)
					return t.id, func() { w.dropTitle(t) }
				}})
		}
	case "prowlarr":
		source("Lantern Tracker", "torrent", "")
		source("Paperboat Indexer", "usenet", "")
	case "bazarr":
		add(&moveItem{group: "subtitles", key: "subtitles:languages", name: "English, German", exists: func() bool {
			return len(list(w.doc("/settings/subtitles")["languages"])) >= 2
		}, do: func() (int, func()) {
			d := w.doc("/settings/subtitles")
			before := d["languages"]
			d["languages"] = A{wantSubtitle("en"), wantSubtitle("de")}
			return 0, func() { d["languages"] = before }
		}})
		add(w.listed("subtitles", "Podnapisi", "subtitles:podnapisi", "sites", "", func() M {
			return newSubtitleSite("podnapisi", "Podnapisi", "https://podnapisi.example", 3)
		}))
	case "seerr", "overseerr":
		for i, p := range []person{{name: "noor", role: "admin"}, {name: "lena", role: "admin"}, {name: "tomas", role: "member"}, {name: "ada", role: "member"}} {
			add(&moveItem{group: "people", key: "person:" + kind + ":" + p.name, name: strings.ToUpper(p.name[:1]) + p.name[1:],
				person: M{"app": kind, "email": p.name + "@example.com", "role": p.role, "was_admin": p.role == "admin", "was_owner": i == 0, "choice": "",
					"sign_in": "plex"},
				do: func() (int, func()) {
					u := w.addUser(person{id: w.next(), name: p.name, display: strings.ToUpper(p.name[:1]) + p.name[1:], role: "member", perms: []string{"ask"}}, "")
					u["password"], u["avatar"], u["created_at"], u["last_seen_at"] = false, nil, iso(w.last), ""
					w.linkAccount(u, "plex", p.name+".demo")
					return 0, func() { w.users = slices.DeleteFunc(w.users, func(x M) bool { return x["id"] == u["id"] }) }
				}})
		}
		for _, cat := range w.unownedOf("movie", 7)[5:] {
			add(&moveItem{group: "wishlist", key: "wish:" + cat.Tmdb, name: cat.Name, exists: func() bool { return w.askFor("movie", cat.Tmdb) != nil },
				do: func() (int, func()) {
					a := &Ask{id: w.next(), kind: "movie", ref: cat.Tmdb, episodes: A{}, by: 3, state: "asked", at: w.last}
					w.asks = append(w.asks, a)
					w.changedAsk(a)
					return 0, func() { w.asks = slices.DeleteFunc(w.asks, func(x *Ask) bool { return x == a }) }
				}})
		}
	case "qbittorrent":
		client("Old qBittorrent", "qbittorrent")
	case "sabnzbd":
		client("Old SABnzbd", "sabnzbd")
	}
	return items
}

func (w *World) countsOf(items []*moveItem) M {
	names := map[string]string{"titles": "titles", "sources": "indexers", "downloaders": "download_clients", "people": "users", "wishlist": "requests"}
	counts := M{}
	bump := func(key string) { counts[key] = integer(counts[key]) + 1 }
	for _, i := range items {
		if key := names[i.group]; key != "" {
			bump(key)
		}
		if i.group == "subtitles" {
			bump(map[bool]string{true: "subtitle_languages", false: "subtitle_sites"}[strings.HasSuffix(i.key, ":languages")])
		}
		if i.needs != "" {
			bump("needs_reentry")
		}
	}
	return counts
}

func reentry(items []*moveItem) A {
	out := A{}
	for _, i := range items {
		if i.needs != "" {
			out = append(out, i.name)
		}
	}
	return out
}

func (c *Ctx) snapshot(kind, address string) M {
	items, replaced := c.w.moveItems(kind), A{}
	for _, m := range slices.Clone(c.w.lists["snapshots"]) {
		if m["kind"] == kind && m["address"] == address {
			replaced = append(replaced, m["id"])
			c.w.remove("snapshots", "id", m["id"])
		}
	}
	if c.w.find("saved-keys", "address", address) == nil {
		c.w.add("saved-keys", M{"kind": kind, "address": address, "allow_local_network": true})
	}
	snap := c.w.add("snapshots", M{"created_at": iso(c.w.last), "owner_id": c.auth.user, "kind": kind, "via": "api", "address": address,
		"app_version": oldApps[kind].version, "counts": c.w.countsOf(items), "size": 48_000 + 9_000*len(items)})
	return M{"snapshot": snap, "replaced": replaced, "needs_reentry": reentry(items), "notes": A{}}
}

func (c *Ctx) reach() *fail {
	kind, address := str(c.body["kind"]), str(c.body["url"])
	refused := func(status int, text string) *fail { f := bad(status, text); return &f }
	switch {
	case oldApps[kind].port == 0:
		return refused(400, "that is not a known app")
	case address == "":
		return refused(400, "type the address")
	case offline(address):
		return refused(502, "the app does not answer")
	case !truth(c.body["use_saved_key"]) && str(c.body["key"]) == "" && str(c.body["password"]) == "":
		return refused(422, "the app refused the key")
	}
	return nil
}

func (c *Ctx) linkedApps() A {
	kind, out := str(c.body["kind"]), A{}
	names := []string{"radarr", "sonarr"}
	if kind == "prowlarr" {
		names = append(names, "lidarr")
	} else if kind != "seerr" && kind != "overseerr" {
		names = nil
	}
	for _, name := range names {
		app := oldApps[name]
		out = append(out, M{"kind": name, "name": app.name, "address": fmt.Sprintf("http://%s.demo:%d", name, app.port), "four_k": false,
			"has_key": kind != "prowlarr", "reachable": true, "version": app.version})
	}
	return out
}

func (w *World) chosenSnapshots(b M) ([]*moveItem, []string, bool) {
	items, apps := []*moveItem{}, []string{}
	seen := map[string]bool{}
	for _, id := range ints(b["snapshots"]) {
		m := w.find("snapshots", "id", id)
		if m == nil {
			return nil, nil, false
		}
		apps = append(apps, str(m["kind"]))
		for _, i := range w.moveItems(str(m["kind"])) {
			if !seen[i.key] {
				seen[i.key] = true
				items = append(items, i)
			}
		}
	}
	return items, apps, true
}

func rulesOf(b M) map[string]string {
	out := map[string]string{}
	for _, v := range list(b["path_rules"]) {
		out[str(obj(v)["from"])] = strings.TrimSuffix(str(obj(v)["to"]), "/")
	}
	return out
}

func (w *World) personChoice(i *moveItem, b M) (string, string) {
	choice := str(obj(b["people"])[i.key])
	name := strings.TrimPrefix(i.key[strings.LastIndex(i.key, ":"):], ":")
	taken := slices.ContainsFunc(w.users, func(u M) bool { return strings.EqualFold(str(u["name"]), name) })
	if taken && choice == "" {
		return choice, "same_name"
	}
	return choice, ""
}

func (w *World) movePlan(b M, items []*moveItem, apps []string) (M, M) {
	to := rulesOf(b)
	groups, old, suggest, missing := A{}, A{}, A{}, M{}
	for _, name := range moveOrder {
		rows := A{}
		for _, i := range items {
			if i.group != name {
				continue
			}
			row := M{"key": i.key, "name": i.name, "from": i.from, "detail": "", "why": "", "needs": i.needs, "person": nil, "folder": nil, "title": nil, "rules": nil}
			if i.folder != nil {
				kind := str(i.folder["kind"])
				here := w.folderPath(w.firstFolder(kind))
				count := 0
				for _, x := range items {
					if x.group == "titles" && x.old == i.old {
						count++
					}
				}
				left := contains(strs(b["leave_folders"]), i.old)
				row["folder"] = M{"old_path": i.old, "path": to[i.old], "kind": kind, "label": "", "left": left, "unseen": to[i.old] == "" && !left,
					"checked": count, "found": count, "missing": false, "read_only": false, "suggest": here}
				old = append(old, i.old)
				if to[i.old] == "" && !left && here != "" {
					suggest = append(suggest, M{"from": i.old, "to": here})
				}
			}
			if i.person != nil {
				choice, _ := w.personChoice(i, b)
				row["person"] = merge(clone(i.person).(M), M{"choice": choice})
			}
			if i.title != nil {
				row["title"] = merge(clone(i.title).(M), M{"library": to[i.old]})
			}
			if i.rules != nil {
				rules := clone(i.rules).(M)
				if truth(b["no_formats"]) {
					rules["traits"] = A{}
				}
				row["rules"] = rules
			}
			rows = append(rows, row)
		}
		if len(rows) > 0 {
			groups = append(groups, M{"name": name, "label": moveLabels[name], "skipped": contains(strs(b["skip"]), name), "items": rows})
		}
	}
	plan := M{"snapshots": b["snapshots"], "apps": anys(apps), "groups": groups, "not_moved": notMoved(apps), "needs_input": reentry(items), "notes": A{}, "old_paths": old}
	return plan, M{"suggested_path_rules": suggest, "missing_paths": missing}
}

func notMoved(apps []string) A {
	out := A{}
	for _, app := range apps {
		out = append(out, M{"group": "other", "from": app + " settings", "what": oldApps[app].name + " screen settings", "why": "HolyArrs has its own"})
	}
	return out
}

func (w *World) moveLine(i *moveItem, b M, past bool) M {
	line := M{"group": i.group, "key": i.key, "name": i.name, "result": "create", "detail": "", "needs": i.needs, "choose": "", "attention": "", "folder": "",
		"title_id": 0, "here": ""}
	to := rulesOf(b)
	switch {
	case contains(strs(b["skip"]), i.group):
		line["result"] = "skipped"
	case i.missing:
		line["result"], line["detail"], line["folder"] = "not_found", "The old app lists it, but its folder is not there.", i.old
	case i.folder != nil:
		line["folder"] = to[i.old]
		switch path := to[i.old]; {
		case path == "":
			line["result"] = "skipped"
		case w.find("folders", "path", path) != nil:
			line["result"] = "adopt"
		}
	case i.person != nil:
		choice, why := w.personChoice(i, b)
		line["choose"] = why
		if why != "" || choice == "skip" {
			line["result"] = "skipped"
		} else if choice == "owner" || choice == "merge" {
			line["result"] = "matched"
		}
	case i.exists != nil && i.exists():
		line["result"] = "already"
	case i.old != "" && to[i.old] == "":
		line["result"], line["attention"], line["folder"] = "not_found", "unreachable", i.old
	}
	if past {
		if done := (map[string]string{"create": "created", "adopt": "adopted"})[str(line["result"])]; done != "" {
			line["result"] = done
		}
	}
	return line
}

func countLines(lines []M) M {
	counts := M{}
	for _, l := range lines {
		counts[str(l["result"])] = integer(counts[str(l["result"])]) + 1
	}
	return counts
}

func (w *World) moveReport(id int, dry, undo bool, apps []string, lines []M, items []*moveItem) M {
	next := A{}
	if !dry && !undo {
		next = A{"Check the new titles in the Library.", "Turn the old apps off once everything is here."}
	}
	return M{"move": id, "dry": dry, "undo": undo, "apps": anys(apps), "at": iso(w.last), "lines": anys(lines), "counts": countLines(lines), "not_moved": notMoved(apps),
		"needs_input": reentry(items), "notes": A{}, "next": next, "checking": 0}
}

func (c *Ctx) startCheck(kind string) any {
	if _, _, ok := c.w.chosenSnapshots(c.body); !ok {
		return bad(404, "one of the reads is gone")
	}
	m := c.w.add("checks", M{"id": token(8), "kind": kind, "_at": c.w.last, "_body": c.body})
	if len(c.w.lists["checks"]) > 20 {
		c.w.lists["checks"] = c.w.lists["checks"][1:]
	}
	return accepted{c.checkView(m)}
}

func (c *Ctx) checkView(m M) any {
	b := obj(m["_body"])
	items, apps, ok := c.w.chosenSnapshots(b)
	if !ok {
		return bad(404, "one of the reads is gone")
	}
	passed := c.w.last.Sub(m["_at"].(time.Time))
	view := M{"check_id": m["id"], "kind": m["kind"], "state": "running", "step": "reading", "done": 0, "total": len(items), "now": "", "counts": M{}, "plan": nil,
		"suggested_path_rules": A{}, "missing_paths": M{}, "seen_folders": A{}, "here_folders": A{}, "plan_hash": "", "report": nil}
	if done := int(passed / (120 * time.Millisecond)); done < len(items) {
		view["done"], view["now"] = done, items[done].name
		if done > 2 {
			view["step"] = "titles"
		}
		return view
	}
	view["state"], view["done"], view["step"] = "done", len(items), ""
	here := A{}
	for _, f := range c.w.lists["folders"] {
		here = append(here, f["path"])
	}
	view["seen_folders"], view["here_folders"] = here, here
	view["plan_hash"] = fmt.Sprintf("%x", hash(fmt.Sprint(b["snapshots"], b["path_rules"], b["skip"], b["people"], b["names"], b["no_formats"], b["leave_folders"]), len(c.w.titles)))
	if m["kind"] == "plan" {
		plan, more := c.w.movePlan(b, items, apps)
		view["plan"] = plan
		return merge(view, more)
	}
	lines := []M{}
	for _, i := range items {
		lines = append(lines, c.w.moveLine(i, b, false))
	}
	view["report"] = c.w.moveReport(0, true, false, apps, lines, items)
	return view
}

func (c *Ctx) startMove() any {
	b := c.body
	items, apps, ok := c.w.chosenSnapshots(b)
	if !ok {
		return bad(404, "one of the reads is gone")
	}
	if truth(c.w.doc("/parts")["safe_mode"]) {
		return bad(409, "HolyArrs started in safe mode")
	}
	for _, run := range c.w.moves {
		if run.record["state"] == "running" || run.undoing {
			return bad(409, "another move is still running")
		}
	}
	names := str(b["names"])
	if names == "" {
		names = "keep"
	}
	id, actor := c.w.next(), c.auth.user
	run := &moveRun{items: items}
	run.record = M{"id": id, "created_at": iso(c.w.last), "snapshots": b["snapshots"], "state": "running", "job_id": id, "report": nil, "finished_at": "", "undone_at": "",
		"undo_state": "", "undo_job_id": 0, "choices": M{"path_rules": list(b["path_rules"]), "skip": anys(strs(b["skip"])), "people": obj(b["people"]),
			"no_formats": truth(b["no_formats"]), "leave_folders": anys(strs(b["leave_folders"])), "names": names}}
	c.w.moves[id] = run
	for n, i := range items {
		c.w.later(time.Duration(n+1)*600*time.Millisecond, func() {
			line := c.w.moveLine(i, b, true)
			result := str(line["result"])
			switch {
			case i.folder != nil && result == "created":
				f := c.w.newFolder(str(line["folder"]), str(i.folder["kind"]), "")
				run.undo = append(run.undo, func() { c.w.remove("folders", "id", f["id"]) })
			case result == "created" && i.do != nil:
				titleID, undo := i.do()
				line["title_id"] = titleID
				run.undo = append(run.undo, undo)
			}
			run.lines, run.done = append(run.lines, line), run.done+1
			if run.done == len(items) {
				run.record["state"], run.record["finished_at"] = "done", iso(c.w.last)
				run.record["report"] = c.w.moveReport(id, false, false, apps, run.lines, items)
				c.w.event(actor, "move_done", "Moved from "+strings.Join(apps, ", "), nil, nil, nil, nil)
			}
		})
	}
	return accepted{M{"move": run.record, "job_id": id, "undo_job_id": 0}}
}

func (c *Ctx) undoMove(run *moveRun) any {
	if run.record["state"] != "done" || run.undoing {
		return bad(409, "this move cannot be undone now")
	}
	run.undoing, run.done = true, 0
	job := c.w.next()
	run.record["undo_state"], run.record["undo_job_id"] = "running", job
	for n := range run.lines {
		c.w.later(time.Duration(n+1)*300*time.Millisecond, func() {
			run.done++
			if run.done < len(run.lines) {
				return
			}
			for i := len(run.undo) - 1; i >= 0; i-- {
				run.undo[i]()
			}
			lines := []M{}
			for _, l := range run.lines {
				line := merge(M{}, l)
				line["result"] = map[bool]string{true: "removed", false: "skipped"}[l["result"] == "created"]
				lines = append(lines, line)
			}
			run.undoing, run.undo = false, nil
			merge(run.record, M{"state": "undone", "undo_state": "done", "undone_at": iso(c.w.last)})
			run.record["report"] = c.w.moveReport(integer(run.record["id"]), false, true, strs(obj(run.record["report"])["apps"]), lines, run.items)
		})
	}
	return accepted{M{"move": run.record, "job_id": 0, "undo_job_id": job}}
}

func withMove(fn func(c *Ctx, run *moveRun) any) Handler {
	return func(c *Ctx) any {
		run := c.w.moves[c.id("id")]
		if run == nil {
			return notFound()
		}
		return fn(c, run)
	}
}

func reportText(run *moveRun) string {
	r := obj(run.record["report"])
	var b strings.Builder
	fmt.Fprintf(&b, "# Import report\n\nThis is a simulated server: nothing was read from a real app.\n\n")
	for _, name := range moveOrder {
		head := false
		for _, v := range list(r["lines"]) {
			if l := obj(v); l["group"] == name {
				if !head {
					fmt.Fprintf(&b, "## %s\n\n", moveLabels[name])
					head = true
				}
				fmt.Fprintf(&b, "- %s: %s\n", l["name"], strings.ReplaceAll(str(l["result"]), "_", " "))
			}
		}
		if head {
			b.WriteString("\n")
		}
	}
	return b.String()
}

func init() {
	on("GET /migrate/snapshots", func(c *Ctx) any {
		rows := c.w.rows("snapshots")
		slices.Reverse(rows)
		return M{"snapshots": rows}
	})
	on("GET /migrate/snapshots/{id}", inList("snapshots", func(c *Ctx, m M) any {
		rows := A{}
		for _, i := range c.w.moveItems(str(m["kind"])) {
			rows = append(rows, M{"group": i.group, "name": i.name})
		}
		return M{"snapshot": m, "data": M{"simulated": true, "items": rows}}
	}))
	on("DELETE /migrate/snapshots/{id}", dropping("snapshots"))
	on("GET /migrate/saved-keys", func(c *Ctx) any {
		rows := A{}
		for _, m := range c.w.lists["saved-keys"] {
			rows = append(rows, M{"kind": m["kind"], "address": m["address"], "allow_local_network": m["allow_local_network"]})
		}
		return M{"saved": rows}
	})
	on("POST /migrate/probe", func(c *Ctx) any {
		kind := str(c.body["kind"])
		if problem := c.reach(); problem != nil {
			return *problem
		}
		return M{"app": M{"kind": kind, "via": "api", "version": oldApps[kind].version, "schema": 0, "notes": A{}}}
	})
	on("POST /migrate/find", func(c *Ctx) any {
		found, searched := A{}, A{"192.0.2.0/28"}
		if host := str(c.body["host"]); host != "" {
			searched = A{host}
		}
		if !offline(c.body["host"]) {
			for _, kind := range []string{"radarr", "sonarr", "prowlarr", "seerr", "qbittorrent"} {
				found = append(found, M{"kind": kind, "address": fmt.Sprintf("http://%s.demo:%d", kind, oldApps[kind].port), "version": oldApps[kind].version})
			}
		}
		return M{"found": found, "searched": searched}
	})
	on("POST /migrate/linked", func(c *Ctx) any {
		if problem := c.reach(); problem != nil {
			return *problem
		}
		reads := A{}
		for _, address := range strs(c.body["add"]) {
			for _, v := range c.linkedApps() {
				if m := obj(v); m["address"] == address {
					reads = append(reads, merge(M{"kind": m["kind"]}, c.snapshot(str(m["kind"]), address)))
				}
			}
		}
		return M{"apps": c.linkedApps(), "read": reads, "failed": A{}}
	})
	on("POST /migrate/read", func(c *Ctx) any {
		if problem := c.reach(); problem != nil {
			return *problem
		}
		out := c.snapshot(str(c.body["kind"]), str(c.body["url"]))
		out["counts"] = obj(out["snapshot"])["counts"]
		linked := A{}
		if kind := str(c.body["kind"]); kind == "seerr" || kind == "overseerr" {
			for _, v := range c.linkedApps() {
				m := obj(v)
				linked = append(linked, merge(M{"kind": m["kind"]}, c.snapshot(str(m["kind"]), str(m["address"]))))
			}
		}
		return merge(out, M{"linked": linked, "unread": A{}, "skipped": A{}})
	})
	on("POST /migrate/plan", func(c *Ctx) any { return c.startCheck("plan") })
	on("POST /migrate/dry-run", func(c *Ctx) any { return c.startCheck("dry_run") })
	on("GET /migrate/checks/{id}", func(c *Ctx) any {
		m := c.w.find("checks", "id", c.path("id"))
		if m == nil {
			return bad(410, "this check is no longer kept; start it again")
		}
		return c.checkView(m)
	})
	on("GET /migrate/moves", func(c *Ctx) any {
		rows := []M{}
		for _, run := range c.w.moves {
			rows = append(rows, run.record)
		}
		slices.SortFunc(rows, func(a, b M) int { return integer(b["id"]) - integer(a["id"]) })
		return M{"moves": anys(rows)}
	})
	on("POST /migrate/moves", func(c *Ctx) any { return c.startMove() }).risky()
	on("GET /migrate/moves/{id}", withMove(func(c *Ctx, run *moveRun) any {
		total, word := len(run.items), "imported"
		if run.undoing {
			word = "undone"
		}
		done := run.done
		if run.record["state"] != "running" && !run.undoing {
			done = total
		}
		return M{"move": run.record, "progress": float64(done) / float64(max(1, total)), "progress_note": fmt.Sprintf("%d of %d %s", done, total, word)}
	}))
	on("DELETE /migrate/moves/{id}", withMove(func(c *Ctx, run *moveRun) any {
		if run.record["state"] == "running" || run.undoing {
			return bad(409, "this move is still running")
		}
		delete(c.w.moves, c.id("id"))
		return nil
	}))
	on("GET /migrate/moves/{id}/report", withMove(func(c *Ctx, run *moveRun) any {
		if run.record["report"] == nil {
			return bad(409, "this move is still running")
		}
		return file{mime: "text/markdown; charset=utf-8", name: "import-report.md", data: []byte(reportText(run))}
	}))
	on("POST /migrate/moves/{id}/undo", withMove(func(c *Ctx, run *moveRun) any { return c.undoMove(run) })).risky()
	on("POST /migrate/downloaders", func(c *Ctx) any {
		out, seen := A{}, map[string]bool{}
		for _, id := range ints(c.body["snapshots"]) {
			m := c.w.find("snapshots", "id", id)
			if m == nil {
				continue
			}
			for _, i := range c.w.moveItems(str(m["kind"])) {
				if i.group != "downloaders" || seen[i.name] {
					continue
				}
				seen[i.name] = true
				result := "already"
				if !i.exists() {
					i.do()
					result = "created"
				}
				d := c.w.find("downloaders", "name", i.name)
				out = append(out, M{"id": d["id"], "app": m["kind"], "name": i.name, "result": result, "detail": "", "kind": d["kind"], "needs": ""})
			}
		}
		return M{"downloaders": out}
	})
}
