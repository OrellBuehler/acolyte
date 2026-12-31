package main

import (
	"fmt"
	"sort"
	"strings"
	"time"
)

func public(m M) M {
	out := M{}
	for k, v := range m {
		if !strings.HasPrefix(k, "_") {
			out[k] = v
		}
	}
	return out
}

func (w *World) rows(name string) A {
	out := A{}
	for _, m := range w.lists[name] {
		out = append(out, public(m))
	}
	return out
}

func page(c *Ctx, all A, fallback int) (A, int, int) {
	offset, limit := min(max(0, c.qInt("offset", 0)), len(all)), c.qInt("limit", fallback)
	return all[offset:min(len(all), offset+max(0, limit))], limit, offset
}

func (c *Ctx) apply(m M, keys ...string) M {
	for _, key := range keys {
		if v, ok := c.body[key]; ok && v != nil {
			m[key] = v
		}
	}
	return m
}

func inList(name string, fn func(c *Ctx, m M) any) Handler {
	return func(c *Ctx) any {
		m := c.w.find(name, "id", c.path("id"))
		if m == nil {
			return notFound()
		}
		return fn(c, m)
	}
}

func dropping(name string) Handler {
	return inList(name, func(c *Ctx, m M) any {
		c.w.remove(name, "id", m["id"])
		return nil
	})
}

func (w *World) handsOff() bool { return truth(w.doc("/settings/hands-off")["on"]) }

func (w *World) folderView(f M) M {
	out := public(f)
	out["free_space"], out["health_checked_at"], out["storage_group"] = 2_140_000_000_000, w.at(-3*time.Minute), ""
	for _, g := range w.lists["groups"] {
		if contains(ints(g["library_folder_ids"]), integer(f["id"])) && truth(w.doc("/storage-groups")["on"]) {
			out["storage_group"] = g["name"]
		}
	}
	return out
}

func (w *World) newFolder(path, kind, label string) M {
	return w.add("folders", M{"path": path, "kind": kind, "label": label, "default_pick_rules_id": nil, "health": "ok", "health_reason": "", "copies_expected": false,
		"new_title_tags": A{}, "only_tagged_sources": false, "new_title_audio": A{}, "look_only": false, "flat": false})
}

func (w *World) held() []M { return w.holding }

func (w *World) unhold(id any) {
	kept := []M{}
	for _, h := range w.holding {
		if h["id"] != id {
			kept = append(kept, h)
		}
	}
	w.holding = kept
}

func (c *Ctx) restore(ids []int, how string) M {
	w := c.w
	results, back := A{}, A{}
	for _, id := range ids {
		var h M
		for _, x := range w.holding {
			if x["id"] == id {
				h = x
			}
		}
		if h == nil {
			results = append(results, M{"id": id, "path": "", "result": "gone", "taken": false, "can_swap": false})
			continue
		}
		row := M{"id": id, "path": h["path"], "result": "restored", "taken": false, "can_swap": false}
		results = append(results, row)
		if t, ok := h["_title"].(*Title); ok && w.owned(t.kind, t.ref()) == nil {
			w.titles = append(w.titles, t)
			back = append(back, t.id)
			for _, x := range w.holding {
				if x["title_id"] == t.id {
					x["title_deleted"] = false
				}
			}
		}
		s, f := w.slot(integer(h["_slot"])), h["_file"].(*File)
		switch {
		case s == nil:
			row["result"] = "no_title"
			continue
		case s.file == nil || how == "swap":
			if s.file != nil {
				w.hold(s.title, s, false)
			}
			s.setFile(f)
			s.keep = true
		case how == "both":
			v := w.newVersion(s.title, "Restored copy", s.version.rules, s.version.folder)
			extra := &Slot{id: w.next(), item: s.item, title: s.title, version: v, season: s.season, ep: s.ep, keep: true, air: s.air, album: s.album, track: s.track}
			extra.setFile(f)
			s.title.slots = append(s.title.slots, extra)
		default:
			row["result"], row["taken"], row["can_swap"] = "taken", true, true
			continue
		}
		w.unhold(id)
		w.event(c.auth.user, "held_removed", s.title.name()+": restored a file", s.title, s, nil, M{"path": h["path"]})
		w.changedTitle(s.title)
	}
	return M{"results": results, "titles_back": back}
}

func (w *World) releasesIn(state string) []*Release {
	out := []*Release{}
	for _, r := range w.releases {
		if r.state == state && r.title != nil {
			out = append(out, r)
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].id < out[j].id })
	return out
}

func (w *World) heldReleases() []*Release { return w.releasesIn("held") }

func (c *Ctx) releaseRows(state string) any {
	all := A{}
	for _, r := range c.w.releasesIn(state) {
		view := c.w.releaseView(r)
		view["title_id"], view["title_name"], view["turned_down_for"], view["hold_until"] = r.title.id, r.title.name(), r.turnedFor, ""
		view["created_at"], view["version"], view["album"] = iso(r.published), "", ""
		if !r.holdUntil.IsZero() {
			view["hold_until"] = iso(r.holdUntil)
		}
		if len(r.slots) > 0 {
			view["version"] = r.slots[0].version.label
			if a := r.slots[0].album; a != nil {
				view["album"] = a.Name
			}
		}
		all = append(all, view)
	}
	rows, limit, offset := page(c, all, 50)
	return M{"releases": rows, "total": len(all), "limit": limit, "offset": offset}
}

func (c *Ctx) letGo(state string, only int) any {
	n := 0
	for _, r := range c.w.releasesIn(state) {
		if only == 0 || r.id == only {
			r.state, r.outcome, r.turnedFor, r.holdUntil, r.passed = "", "", "", time.Time{}, true
			n++
		}
	}
	if n == 0 && only > 0 {
		return notFound()
	}
	if n > 0 {
		c.w.event(c.auth.user, map[string]string{"held": "held_removed", "turned_down": "turned_down_removed"}[state], fmt.Sprintf("%d Releases may be chosen again", n), nil, nil, nil,
			M{"removed": n})
	}
	return M{"removed": n}
}

func (c *Ctx) copyRow(s *Slot) M {
	audio, tracks := A{}, 2
	for _, l := range s.file.languages {
		audio = append(audio, l)
	}
	return M{"file_id": s.file.id, "version_id": s.version.id, "title_id": s.title.id, "title": s.title.name(), "year": s.title.year(), "version": s.version.label,
		"edition": s.file.edition, "relative_path": s.file.path, "protected": s.file.protected, "codec": s.file.q.codec, "inspection_status": "ok", "container": extOf(s.file.path),
		"audio_languages": audio, "audio_tracks": tracks, "audio_unknown": false, "added_at": iso(s.file.added)}
}

func (w *World) movieSlots() []*Slot {
	out := []*Slot{}
	for _, t := range w.titles {
		if t.kind == "movie" {
			for _, s := range t.slots {
				if s.have() {
					out = append(out, s)
				}
			}
		}
	}
	return out
}

func (c *Ctx) copies() any {
	all, codecs := []*Slot{}, map[string]int{}
	for _, s := range c.w.movieSlots() {
		if q := c.q("q"); q != "" && !matches(s.title.name(), q) {
			continue
		}
		codecs[s.file.q.codec]++
		if want := c.q("codec"); want == "" || want == "all" || want == s.file.q.codec {
			all = append(all, s)
		}
	}
	sort.SliceStable(all, func(i, j int) bool {
		switch c.q("sort") {
		case "codec":
			return all[i].file.q.codec < all[j].file.q.codec
		case "added":
			return all[i].file.added.After(all[j].file.added)
		}
		return all[i].title.name() < all[j].title.name()
	})
	rows := A{}
	for _, s := range all {
		rows = append(rows, c.copyRow(s))
	}
	shown, limit, offset := page(c, rows, 50)
	return M{"copies": shown, "total": len(rows), "limit": limit, "offset": offset, "codecs": codecs}
}

func (c *Ctx) chosenCopies() []*Slot {
	out := []*Slot{}
	for _, x := range list(c.body["selections"]) {
		if s := c.w.fileSlot(integer(obj(x)["file_id"])); s != nil {
			out = append(out, s)
		}
	}
	return out
}

func statKind(kind string) string {
	return map[string]string{"movie": "movies", "show": "shows", "artist": "music"}[kind]
}

func (c *Ctx) stats() any {
	if c.q("bucket") != "" || c.q("fact") != "" {
		rows := A{}
		after, next := c.qInt("after", 0), 0
		for _, t := range c.w.titles {
			for _, s := range t.slots {
				if s.have() && statKind(t.kind) == c.q("kind") && factOf(s.file, c.q("fact")) == c.q("bucket") && s.file.id > after {
					if len(rows) == 100 {
						next = integer(obj(rows[99])["id"])
						break
					}
					rows = append(rows, M{"id": s.file.id, "title_id": t.id, "title": t.name(), "path": c.w.folderPath(s.version.folder) + "/" + s.file.path, "size": s.file.size})
				}
			}
		}
		return M{"files": rows, "next": next, "kinds": A{}}
	}
	kinds := A{}
	for _, kind := range []string{"movie", "show", "artist"} {
		names := []string{"resolution", "video_codec", "hdr", "audio_codec", "audio_channels", "container"}
		if kind == "artist" {
			names = []string{"audio_codec", "audio_channels", "container"}
		}
		buckets, facts := map[string]map[string]M{}, M{}
		titles, files, bytes := 0, 0, int64(0)
		for _, name := range names {
			buckets[name] = map[string]M{}
		}
		for _, t := range c.w.titles {
			if t.kind != kind {
				continue
			}
			titles++
			seen := map[string]bool{}
			for _, s := range t.slots {
				if !s.have() {
					continue
				}
				files++
				bytes += s.file.size
				for _, name := range names {
					value := factOf(s.file, name)
					b := buckets[name][value]
					if b == nil {
						b = M{"value": value, "titles": 0, "files": 0, "bytes": int64(0)}
						buckets[name][value] = b
					}
					b["files"], b["bytes"] = b["files"].(int)+1, b["bytes"].(int64)+s.file.size
					if !seen[name+value] {
						seen[name+value] = true
						b["titles"] = b["titles"].(int) + 1
					}
				}
			}
		}
		for _, name := range names {
			rows := A{}
			for _, value := range sortedKeys(buckets[name]) {
				rows = append(rows, buckets[name][value])
			}
			sort.SliceStable(rows, func(i, j int) bool { return obj(rows[i])["files"].(int) > obj(rows[j])["files"].(int) })
			facts[name] = rows
		}
		kinds = append(kinds, M{"kind": statKind(kind), "titles": titles, "files": files, "bytes": bytes, "facts": facts})
	}
	return M{"kinds": kinds, "files": A{}, "next": 0}
}

func factOf(f *File, fact string) string {
	switch fact {
	case "container":
		return extOf(f.path)
	case "hdr":
		if len(f.q.hdr) == 0 {
			return "SDR"
		}
		return map[string]string{"dv": "Dolby Vision", "hdr10": "HDR10"}[f.q.hdr[0]]
	}
	return str(f.q.media()[fact])
}

func (c *Ctx) watchPeople() A {
	out := A{}
	for i, key := range []string{"plex:lena", "jellyfin:marek"} {
		p := family[i]
		out = append(out, M{"key": key, "name": p.display, "server": []string{"Harbor Plex", "Living Room Jellyfin"}[i]})
	}
	return out
}

func (w *World) watchedBy(user int, t *Title) bool {
	if t.kind == "movie" {
		return w.watched[user]["movie:"+t.ref()]
	}
	return w.watched[user][fmt.Sprintf("show:%s:1:1", t.ref())]
}

func (c *Ctx) cleanupPreview(rule M) M {
	w := c.w
	conditions := obj(rule["conditions"])
	matched, skipped := A{}, A{}
	var bytes int64
	total := 0
	for _, t := range w.titles {
		if t.kind != rule["kind"] || (integer(rule["library_folder_id"]) > 0 && integer(rule["library_folder_id"]) != t.folder) {
			continue
		}
		total++
		why := A{}
		if f := obj(conditions["finished_by"]); len(list(f["people"])) > 0 && (w.watchedBy(1, t) || w.watchedBy(3, t)) {
			why = append(why, "finished_by")
		}
		if n := integer(conditions["last_watched_days"]); n > 0 && (w.watchedBy(1, t) || w.watchedBy(3, t)) && w.last.Sub(t.added) > time.Duration(n)*24*time.Hour {
			why = append(why, "last_watched")
		}
		if n := integer(conditions["added_unwatched_days"]); n > 0 && !w.watchedBy(1, t) && !w.watchedBy(3, t) && w.last.Sub(t.added) > time.Duration(n)*24*time.Hour {
			why = append(why, "added_unwatched")
		}
		if name := strings.TrimSpace(str(conditions["in_collection"])); name != "" {
			if !contains(t.tags, strings.ToLower(name)) {
				continue
			}
			why = append(why, "in_collection")
		}
		if people := ints(conditions["asked_by"]); len(people) > 0 && len(why) > 0 {
			asked := false
			for _, a := range w.asks {
				asked = asked || a.about(t) && contains(people, a.by)
			}
			if !asked {
				why = A{}
			}
		}
		if len(why) == 0 || t.size() == 0 {
			continue
		}
		row := M{"title_id": t.id, "kind": t.kind, "name": t.name(), "year": t.year(), "bytes": t.size(), "why": why, "skip": ""}
		if t.pinned || (t.slots[0].file != nil && t.slots[0].file.protected) {
			row["skip"], row["why"] = "keep", A{}
			skipped = append(skipped, row)
			continue
		}
		bytes += t.size()
		matched = append(matched, row)
	}
	return M{"matches": matched, "skipped": skipped, "bytes": bytes, "folder_titles": total, "too_wide": len(matched)*2 > total && total > 0, "watch_history": truth(w.doc("/settings/watch-history")["enabled"])}
}

func (c *Ctx) applyRule(rule M) {
	if rule["state"] != "on" {
		return
	}
	for _, m := range list(c.cleanupPreview(rule)["matches"]) {
		if t := c.w.title(integer(obj(m)["title_id"])); t != nil && t.leaves.IsZero() {
			t.leaves = c.w.last.Add(time.Duration(max(1, integer(rule["grace_days"]))) * 24 * time.Hour)
		}
	}
}

func (c *Ctx) candidates(f M) A {
	out := A{}
	if f["kind"] == "music" {
		for _, a := range artists {
			if c.w.owned("artist", a.MBID) != nil {
				continue
			}
			al := a.Albums[0]
			out = append(out, M{"folder": a.Name, "parsed_name": a.Name, "parsed_year": 0, "match": M{"id": "mbid:" + a.MBID, "tmdb_id": "", "name": a.Name, "year": 0, "score": 0.97, "poster": a.image()},
				"others": A{}, "loose": false, "status": "matched", "why": "", "title_id": 0, "version": "", "files": A{}, "episodes": 0, "unknown": 0, "tracks": len(al.Tracks),
				"albums": A{M{"folder": al.Name, "parsed_name": al.Name, "match": M{"id": "mbid:" + al.MBID, "tmdb_id": "", "name": al.Name, "year": integer(al.Date[:4]), "score": 0.97, "poster": al.image()},
					"matched": len(al.Tracks), "unknown": 0, "status": "matched"}}})
		}
		return out[:min(3, len(out))]
	}
	status := []string{"matched", "matched", "unsure", "matched", "unmatched"}
	for i, cat := range catalog {
		if cat.Kind != f["kind"] || cat.Upcoming || c.w.owned(cat.Kind, cat.Tmdb) != nil || len(out) == 5 {
			continue
		}
		match := func(cat *CatalogTitle, score float64) M {
			return M{"id": "tmdb:" + cat.Tmdb, "tmdb_id": cat.Tmdb, "name": cat.Name, "year": cat.Year, "score": score, "poster": cat.poster()}
		}
		state := status[len(out)]
		row := M{"folder": fmt.Sprintf("%s (%d)", cleanName(cat.Name), cat.Year), "parsed_name": cat.Name, "parsed_year": cat.Year, "match": match(cat, 0.98), "others": A{}, "loose": false,
			"status": state, "why": "", "title_id": 0, "version": "", "files": A{}, "episodes": 0, "unknown": 0, "albums": A{}, "tracks": 0}
		if state == "unsure" {
			row["match"], row["others"], row["why"] = match(cat, 0.61), A{match(catalog[(i+3)%len(catalog)], 0.55)}, "Two titles fit the folder name"
		}
		if state == "unmatched" {
			row["match"], row["why"] = nil, "No title fits the folder name"
		}
		size := int64(4_100_000_000)
		if cat.Kind == "show" {
			files := A{}
			for ep := 1; ep <= cat.Episodes[0]; ep++ {
				files = append(files, M{"path": fmt.Sprintf("Season 1/%s - S01E%02d 1080p WEB.mkv", cleanName(cat.Name), ep), "size": size / 3, "episodes": A{fmt.Sprintf("S01E%02d", ep)}, "why": ""})
			}
			row["files"], row["episodes"] = files, cat.Episodes[0]
		} else {
			row["files"] = A{M{"path": cleanName(cat.Name) + " 1080p WEB.mkv", "size": size, "episodes": A{}, "why": ""}}
		}
		out = append(out, row)
	}
	return out
}

func (c *Ctx) adopt(f M, choices A, follow bool) A {
	w := c.w
	out := A{}
	for _, x := range choices {
		b := obj(x)
		row := M{"folder": b["folder"], "title_id": 0, "file": "", "error": "", "episodes": 0}
		out = append(out, row)
		id := str(b["id"])
		if id == "" {
			id = "tmdb:" + str(b["tmdb_id"])
		}
		var t *Title
		if cat := byTmdb[strings.TrimPrefix(id, "tmdb:")]; cat != nil {
			if w.owned(cat.Kind, cat.Tmdb) != nil {
				row["error"] = cat.Name + " is in the Library already"
				continue
			}
			t = w.addTitle(cat, 1, integer(f["id"]), 0)
		} else {
			for _, a := range artists {
				if "mbid:"+a.MBID == id && w.owned("artist", a.MBID) == nil {
					t = w.addArtistTitle(a, 3, integer(f["id"]), func(*CatalogAlbum) bool { return true }, 0)
				}
			}
		}
		if t == nil {
			row["error"] = "no such title"
			continue
		}
		if choice := str(b["seasons"]); choice != "" && t.kind == "show" {
			t.chooseSeasons(choice, nil, w.last)
		}
		n := 0
		for _, s := range t.slots {
			if s.state == "missing" && s.season <= 1 {
				q := qualityOf(1080, 0)
				if s.track != nil {
					q = Quality{source: "web_dl", format: "flac", bitDeep: 16, bitrate: 960, channels: "2.0", hdr: []string{}}
				}
				s.setFile(w.fileFor(s, q, w.last, ""))
				n++
			}
		}
		t.keep = follow
		row["title_id"], row["episodes"] = t.id, n
		w.event(c.auth.user, "title_added", t.name()+": added from a folder", t, nil, nil, M{"why_added": M{"import": true, "by": c.me["name"]}})
		w.changedTitle(t)
	}
	return out
}

var loosePath = "/downloads/by-hand"

func (c *Ctx) byHand() []M {
	w := c.w
	files := []M{}
	add := func(name string, size int64, kind, quality, note string, guess M) {
		path := loosePath + "/" + name
		if contains(strs(w.doc("/mock/by-hand")["gone"]), path) {
			return
		}
		base := M{"title_id": 0, "title_name": "", "title_kind": "", "year": 0, "version_id": 0, "season": nil, "episode": nil, "slot_id": 0, "has_file": false, "confidence": 0.0, "album_id": 0,
			"album_name": "", "album_year": 0, "disc": 0, "track": 0, "track_name": "", "reason": ""}
		files = append(files, M{"path": path, "name": name, "size": size, "kind": kind, "quality": quality, "guess": merge(base, guess), "note": note, "in_library": false})
	}
	if t := w.title(23); t != nil {
		s := t.slots[0]
		add("Hollow.Mile.2022.1080p.BluRay.x264-DRIFT.mkv", 9_400_000_000, "video", "1080p BluRay", "", M{"title_id": t.id, "title_name": t.name(), "title_kind": "movie", "year": t.year(),
			"version_id": s.version.id, "slot_id": s.id, "has_file": s.file != nil, "confidence": 0.97})
	}
	if t := w.title(12); t != nil {
		for _, s := range t.slots {
			if s.season == 1 && (s.ep == 5 || s.ep == 6) && s.version.main {
				add(fmt.Sprintf("Night.Shift.Diaries.S01E%02d.1080p.WEB-DL.mkv", s.ep), 1_900_000_000, "video", "1080p WEB", "", M{"title_id": t.id, "title_name": t.name(), "title_kind": "show",
					"year": t.year(), "version_id": s.version.id, "season": 1, "episode": s.ep, "slot_id": s.id, "has_file": s.file != nil, "confidence": 0.94})
			}
		}
	}
	add("home-video-lake-2024.mp4", 640_000_000, "video", "1080p", "No title fits the file name", M{"reason": "unmatched"})
	return files
}

func (c *Ctx) importByHand() any {
	w := c.w
	results, placed := A{}, 0
	gone := strs(w.doc("/mock/by-hand")["gone"])
	for _, x := range list(c.body["items"]) {
		b := obj(x)
		row := M{"path": b["path"], "outcome": "refused", "placed_by": "", "title_id": integer(b["title_id"]), "error": ""}
		results = append(results, row)
		s := w.slot(integer(b["slot_id"]))
		if t := w.title(integer(b["title_id"])); s == nil && t != nil {
			for _, x := range t.slots {
				if x.version == t.main() && x.season == integer(b["season"]) && x.ep == integer(b["episode"]) {
					s = x
				}
			}
		}
		if s == nil {
			row["error"] = "Choose the title this file belongs to"
			continue
		}
		if s.file != nil && !truth(b["replace"]) {
			row["error"] = "There is a file already"
			continue
		}
		if s.file != nil {
			w.hold(s.title, s, true)
		}
		s.setFile(w.fileFor(s, qualityOf(1080, 1), w.last, ""))
		s.file.origin = "by_hand"
		placed++
		row["outcome"], row["title_id"], row["placed_by"] = "placed", s.title.id, map[bool]string{true: "copy", false: "hardlink"}[b["mode"] == "copy"]
		if b["mode"] == "move" {
			row["placed_by"] = "rename"
			gone = append(gone, str(b["path"]))
		}
		w.event(c.auth.user, "import_done", s.title.name()+": imported by hand", s.title, s, nil, M{"source": b["path"]})
		w.changedTitle(s.title)
		w.settleAsks(s.title)
	}
	w.doc("/mock/by-hand")["gone"] = anys(gone)
	return M{"placed": placed, "results": results}
}

var tree = map[string][]string{"/": {"downloads", "media"}, "/downloads": {"by-hand", "complete", "incomplete"}, "/media": {"movies", "movies-4k", "music", "shows"}}

func (c *Ctx) syncList(l M) int {
	l["last_result"] = "running"
	id := c.w.job("sync_outside_list", 4*time.Second, c.auth.user, func() M {
		w := c.w
		l["last_synced_at"], l["last_error"], l["job_id"] = iso(w.last), "", 0
		added := 0
		for _, cat := range catalog {
			if added == 1 || cat.Kind != l["title_kind"] || cat.Upcoming || w.owned(cat.Kind, cat.Tmdb) != nil || w.isNever(cat.Tmdb) || w.askFor(cat.Kind, cat.Tmdb) != nil {
				continue
			}
			t := w.addTitle(cat, max(1, integer(l["pick_rules_id"])), integer(l["library_folder_id"]), 0)
			t.keep = truth(l["keep_up_to_date"])
			w.event(0, "title_added", t.name()+": added from "+str(l["name"]), t, nil, nil, M{"why_added": M{"list": l["name"]}})
			w.changedTitle(t)
			if truth(l["search_on_add"]) {
				for _, sc := range w.wantedScopes(t) {
					w.search(sc, 0, true)
				}
			}
			added++
		}
		l["last_result"] = fmt.Sprintf("12 titles read, %d added", added)
		return M{"added": added}
	})
	l["job_id"] = id
	return id
}

func masked(key string) string {
	if key == "" {
		return ""
	}
	return "…" + key[max(0, len(key)-4):]
}

func (c *Ctx) trakt() M {
	d := c.w.doc("/settings/trakt-signin")
	return M{"client_id": truth(d["client_id"]), "client_secret": truth(d["client_secret"]), "signed_in": truth(d["signed_in"]), "username": str(d["username"]),
		"person_id": integer(d["person_id"]), "expires_at": str(d["expires_at"]), "waiting": truth(d["waiting"]), "problem": ""}
}

func (c *Ctx) storage() M {
	d := c.w.doc("/storage")
	var total int64
	for _, p := range list(d["parts"]) {
		total += int64(num(obj(p)["bytes"]))
	}
	d["total"] = total
	return d
}

func (c *Ctx) groups() M {
	return M{"on": truth(c.w.doc("/storage-groups")["on"]), "storage_groups": c.w.rows("groups")}
}

func (c *Ctx) events() any {
	all := A{}
	episode := ""
	wanted := strings.Split(c.q("kind"), ",")
	title, item := c.qInt("title", 0), c.qInt("episode", 0)
	slots := map[int]bool{}
	if item > 0 {
		for _, t := range c.w.titles {
			for _, s := range t.slots {
				if s.item == item {
					slots[s.id], episode = true, s.label()
				}
			}
		}
	}
	source := ""
	if s := c.w.find("sources", "id", c.qInt("source", 0)); s != nil {
		source = str(s["name"])
	}
	for i := len(c.w.events) - 1; i >= 0; i-- {
		e := c.w.events[i]
		slot, _ := e["SlotID"].(int)
		at := str(e["At"])
		switch {
		case c.q("kind") != "" && !contains(wanted, str(e["Kind"])):
		case title > 0 && e["TitleID"] != title:
		case item > 0 && !slots[slot]:
		case c.q("from") != "" && at[:10] < c.q("from")[:min(10, len(c.q("from")))]:
		case c.q("to") != "" && at[:10] > c.q("to")[:min(10, len(c.q("to")))]:
		case source != "" && obj(e["Data"])["source"] != source:
		default:
			all = append(all, e)
		}
	}
	rows, limit, offset := page(c, all, 50)
	return M{"events": rows, "total": len(all), "limit": limit, "offset": offset, "episode": episode}
}

func init() {
	folder := func(fn func(c *Ctx, f M) any) Handler { return inList("folders", fn) }
	on("GET /library-folders", func(c *Ctx) any {
		rows := A{}
		for _, f := range c.w.lists["folders"] {
			rows = append(rows, c.w.folderView(f))
		}
		return M{"library_folders": rows}
	})
	fields := []string{"label", "default_pick_rules_id", "copies_expected", "new_title_tags", "only_tagged_sources", "new_title_audio", "look_only", "flat"}
	on("POST /library-folders", func(c *Ctx) any {
		path := str(c.body["path"])
		if !strings.HasPrefix(path, "/") {
			return bad(400, "the path must start with /")
		}
		if c.w.find("folders", "path", path) != nil {
			return bad(409, "this folder is a Library folder already")
		}
		return created{c.w.folderView(c.apply(c.w.newFolder(path, str(c.body["kind"]), ""), fields...))}
	})
	on("PUT /library-folders/{id}", folder(func(c *Ctx, f M) any { return c.w.folderView(c.apply(f, fields...)) }))
	on("DELETE /library-folders/{id}", folder(func(c *Ctx, f M) any {
		for _, t := range c.w.titles {
			if t.folder == integer(f["id"]) {
				return bad(409, "titles still live in this folder")
			}
		}
		c.w.remove("folders", "id", f["id"])
		return nil
	}))
	on("PUT /library-folders/{id}/path", folder(func(c *Ctx, f M) any { return c.w.folderView(c.apply(f, "path")) }))
	on("POST /library-folders/{id}/check", folder(func(c *Ctx, f M) any { return c.w.folderView(f) }))
	on("GET /library-folders/{id}/disk-check", folder(func(c *Ctx, f M) any {
		gone, still, checked, noFiles := A{}, A{}, 0, 0
		for _, t := range c.w.titles {
			if t.folder != integer(f["id"]) {
				continue
			}
			if t.size() == 0 {
				noFiles++
			}
			for _, s := range t.slots {
				if s.file == nil {
					continue
				}
				checked++
				row := M{"file_id": s.file.id, "title": t.name(), "path": s.file.path}
				if s.file.missing {
					still = append(still, row)
				} else if s.file.lost {
					gone = append(gone, row)
				}
			}
		}
		return M{"folder_id": f["id"], "reason": "", "empty": false, "mostly_gone": false, "checked": checked, "unread": 0, "gone": gone, "back": A{}, "titles": A{}, "still_missing": still,
			"still_missing_total": len(still), "still_left": 0, "still_mostly_gone": false,
			"gone_total": len(gone), "back_total": 0, "titles_total": 0, "no_files": noFiles}
	}))
	on("POST /library-folders/{id}/disk-check", folder(func(c *Ctx, f M) any {
		missing, present, again := 0, 0, 0
		for _, id := range ints(c.body["missing"]) {
			if s := c.w.fileSlot(id); s != nil && !s.file.missing {
				s.file.missing, s.state, s.reason = true, "file_missing", "The file is not where it was."
				missing++
				c.w.changedTitle(s.title)
			}
		}
		for _, id := range ints(c.body["look_again"]) {
			if s := c.w.fileSlot(id); s != nil && s.file.missing {
				s.file, s.state, s.reason = nil, "missing", ""
				again++
				c.w.changedTitle(s.title)
			}
		}
		for _, id := range ints(c.body["present"]) {
			if s := c.w.fileSlot(id); s != nil {
				s.file.missing, s.state = false, "in_library"
				present++
			}
		}
		return M{"missing": missing, "present": present, "look_again": again, "removed": 0, "skipped": 0, "not_removed": A{}}
	}))
	on("POST /library-folders/{id}/scan", folder(func(c *Ctx, f M) any {
		id := c.w.job("scan_folder", 4*time.Second, c.auth.user, func() M {
			rows := c.candidates(f)
			counts := M{}
			for _, r := range rows {
				state := str(obj(r)["status"])
				counts[state] = integer(counts[state]) + 1
			}
			for _, t := range c.w.titles {
				if t.folder == integer(f["id"]) {
					counts["in_library"] = integer(counts["in_library"]) + 1
				}
			}
			return M{"plan": M{"kind": f["kind"], "library_folder_id": f["id"], "path": f["path"], "folders": rows, "counts": counts, "limit": 500, "more": false, "next": "", "total": len(rows),
				"offset": 0, "warning": "", "partial": false, "loose_movies": 0, "flat": f["flat"], "loose_top": 0, "suggest_flat": false}}
		})
		return M{"job_id": id, "dry_run": true}
	}))
	on("POST /library-folders/{id}/adopt", folder(func(c *Ctx, f M) any {
		choices, follow := list(c.body["folders"]), truth(c.body["follow"])
		return M{"job_id": c.w.job("adopt_folders", 4*time.Second, c.auth.user, func() M { return M{"results": c.adopt(f, choices, follow)} })}
	}))
	tidyPlan := func(c *Ctx, f M) M {
		d := c.w.doc(fmt.Sprintf("/mock/tidy/%v", f["id"]))
		moves := A{}
		if !truth(d["done"]) && f["kind"] == "movie" {
			for _, slug := range []string{"harbor-lights", "sundial"} {
				if t := c.w.owned("movie", bySlug[slug].Tmdb); t != nil && t.slots[0].have() && t.folder == integer(f["id"]) {
					name := cleanName(t.name()) + ".mkv"
					moves = append(moves, M{"from": name, "to": t.slots[0].file.path, "name": t.name(), "year": t.year(), "files": A{M{"from": name, "to": t.slots[0].file.path}}, "problem": "",
						"why": "The movie file lies next to its folder", "path": f["path"]})
				}
			}
		}
		undo := 0
		if truth(d["done"]) {
			undo = integer(d["moved"])
		}
		return M{"library_folder_id": f["id"], "moves": moves, "blocked": A{}, "unmatched": A{}, "hash": fmt.Sprint("tidy-", len(moves)), "undo_files": undo}
	}
	on("GET /library-folders/{id}/tidy", folder(func(c *Ctx, f M) any { return tidyPlan(c, f) }))
	on("POST /library-folders/{id}/tidy", folder(func(c *Ctx, f M) any {
		plan := tidyPlan(c, f)
		if str(c.body["hash"]) != plan["hash"] {
			return fail{409, M{"error": "the folder changed, look again", "code": "plan_changed"}}
		}
		n := len(list(plan["moves"]))
		merge(c.w.doc(fmt.Sprintf("/mock/tidy/%v", f["id"])), M{"done": true, "moved": n})
		return M{"moved": n, "failed": A{}}
	}))
	on("POST /library-folders/{id}/tidy/undo", folder(func(c *Ctx, f M) any {
		d := c.w.doc(fmt.Sprintf("/mock/tidy/%v", f["id"]))
		n := integer(d["moved"])
		merge(d, M{"done": false, "moved": 0})
		return M{"moved": n, "failed": A{}}
	}))
	on("GET /settings/import-folders", func(c *Ctx) any {
		d, folders := c.w.doc("/settings/import-folders"), A{}
		for _, f := range c.w.lists["folders"] {
			folders = append(folders, f["path"])
		}
		return M{"library_folders": folders, "downloader_folders": A{"/downloads/complete"}, "extra_folders": list(d["extra_folders"]), "watch_folders": list(d["watch_folders"])}
	})
	on("PUT /settings/import-folders", func(c *Ctx) any {
		c.apply(c.w.doc("/settings/import-folders"), "extra_folders", "watch_folders")
		return routes["GET /api/v1/settings/import-folders"].fn(c)
	})
	on("PUT /settings/hands-off", func(c *Ctx) any {
		c.w.doc("/settings/hands-off")["on"] = truth(c.body["on"])
		return M{"on": truth(c.body["on"])}
	})
	on("GET /tags", func(c *Ctx) any {
		counts := map[string]int{}
		for _, t := range c.w.titles {
			for _, tag := range t.tags {
				counts[tag]++
			}
		}
		rows := A{}
		for _, tag := range sortedKeys(counts) {
			rows = append(rows, M{"label": tag, "titles": counts[tag]})
		}
		return M{"tags": rows}
	})
	on("POST /manual-import/folders", func(c *Ctx) any {
		path := "/" + strings.Trim(str(c.body["path"]), "/")
		names, parent := tree[path], path[:strings.LastIndex(path, "/")]
		if path == "/" {
			parent = ""
		} else if parent == "" {
			parent = "/"
		}
		rows, files := A{}, 0
		for _, n := range names {
			rows = append(rows, M{"name": n, "path": strings.TrimSuffix(path, "/") + "/" + n})
		}
		if path == loosePath {
			files = len(c.byHand())
		}
		return M{"path": path, "parent": parent, "folders": rows, "files": files, "more": false}
	})
	on("POST /manual-import/scan", func(c *Ctx) any {
		path := "/" + strings.Trim(str(c.body["path"]), "/")
		files := []M{}
		if strings.HasPrefix(loosePath, strings.TrimSuffix(path, "/")) {
			files = c.byHand()
		}
		return M{"path": path, "files": anys(files), "more": false}
	})
	on("POST /manual-import", func(c *Ctx) any { return c.importByHand() })

	on("GET /holding", func(c *Ctx) any {
		rows := A{}
		for i := len(c.w.holding) - 1; i >= 0; i-- {
			if id := c.qInt("title_id", 0); id == 0 || c.w.holding[i]["title_id"] == id {
				rows = append(rows, public(c.w.holding[i]))
			}
		}
		if c.q("count") != "" {
			return M{"count": len(rows), "files": A{}}
		}
		return M{"files": rows, "count": len(rows)}
	})
	on("POST /holding/restore", func(c *Ctx) any { return c.restore(ints(c.body["ids"]), str(c.body["how"])) })
	on("POST /holding/delete", func(c *Ctx) any {
		rows := A{}
		for _, id := range ints(c.body["ids"]) {
			c.w.unhold(id)
			rows = append(rows, M{"id": id, "path": "", "result": "deleted", "taken": false, "can_swap": false})
		}
		return M{"results": rows, "titles_back": A{}}
	})
	on("POST /holding/clean", func(c *Ctx) any {
		return M{"job_id": c.w.job("clean_holding", 2*time.Second, c.auth.user, func() M {
			n := len(c.w.holding)
			c.w.holding = nil
			c.w.event(c.auth.user, "holding_cleaned", fmt.Sprintf("Deleted %d files that were waiting", n), nil, nil, nil, M{"files": n})
			return M{"deleted": n}
		})}
	})
	on("GET /held", func(c *Ctx) any { return c.releaseRows("held") })
	on("DELETE /held/{id}", func(c *Ctx) any { return c.letGo("held", c.id("id")) })
	on("DELETE /held", func(c *Ctx) any { return c.letGo("held", 0) })
	on("GET /turned-down", func(c *Ctx) any { return c.releaseRows("turned_down") })
	on("DELETE /turned-down/{id}", func(c *Ctx) any { return c.letGo("turned_down", c.id("id")) })
	on("DELETE /turned-down", func(c *Ctx) any { return c.letGo("turned_down", 0) })

	on("GET /library/copies", func(c *Ctx) any { return c.copies() })
	on("POST /library/copies/search/preview", func(c *Ctx) any {
		rows := A{}
		for _, s := range c.chosenCopies() {
			rows = append(rows, c.copyRow(s))
		}
		return M{"copies": rows, "slot_count": len(rows), "review_token": fmt.Sprintf("copies-%d", len(rows))}
	})
	on("POST /library/copies/search", func(c *Ctx) any {
		ids := []int{}
		for _, s := range c.chosenCopies() {
			ids = append(ids, c.w.search(c.w.scopeOf(s.title, s.id, 0, 0, 0, 0), c.auth.user, true))
		}
		return jobs(ids)
	})
	on("GET /library/stats", func(c *Ctx) any { return c.stats() })
	on("POST /library/stats/check", func(c *Ctx) any {
		rows := A{}
		for _, id := range ints(c.body["file_ids"]) {
			if s := c.w.fileSlot(id); s != nil {
				rows = append(rows, M{"id": id, "title": s.title.name(), "path": s.file.path, "result": "read", "facts": A{}, "reason": ""})
			}
		}
		return M{"files": rows}
	})
	on("GET /library/stats/watched", func(c *Ctx) any {
		rows := A{}
		for i, user := range []int{1, 3} {
			movies, shows, episodes := 0, map[string]bool{}, 0
			for key := range c.w.watched[user] {
				p := strings.Split(key, ":")
				if p[0] == "movie" {
					movies++
				} else {
					episodes++
					shows[p[1]] = true
				}
			}
			rows = append(rows, M{"server": []string{"Harbor Plex", "Living Room Jellyfin"}[i], "server_kind": []string{"plex", "jellyfin"}[i], "name": c.w.who(user)["name"], "linked": true,
				"user_name": c.w.who(user)["display_name"], "movies": movies, "shows": len(shows), "episodes": episodes, "plays": movies + episodes + 7, "last_watched_at": c.w.at(-time.Duration(9+i*20) * time.Hour)})
		}
		return M{"enabled": truth(c.w.doc("/settings/watch-history")["enabled"]), "read_at": c.w.at(-22 * time.Minute), "people": rows}
	})
	on("GET /library/watched-cleanup", func(c *Ctx) any {
		people, found := A{}, A{}
		picked := strings.Split(c.q("people"), ",")
		for _, p := range c.watchPeople() {
			m := obj(p)
			people = append(people, merge(M{"chosen": c.q("people") == "" || contains(picked, str(m["key"]))}, m))
		}
		for _, t := range c.w.titles {
			if t.kind != "artist" && t.size() > 0 && !t.pinned && (c.w.watchedBy(1, t) || c.w.watchedBy(3, t)) {
				found = append(found, M{"id": t.id, "kind": t.kind, "name": t.name(), "year": t.year(), "bytes": t.size(), "last_watched_at": c.w.at(-time.Duration(40+t.id) * 24 * time.Hour)})
			}
		}
		return M{"enabled": truth(c.w.doc("/settings/watch-history")["enabled"]), "days": c.qInt("days", 30), "people": people, "found": found}
	})
	ruleView := func(r M) M { return public(r) }
	on("GET /library/cleanup-rules", func(c *Ctx) any {
		return M{"rules": c.w.rows("cleanup"), "watch_history": truth(c.w.doc("/settings/watch-history")["enabled"]), "people": c.watchPeople()}
	})
	ruleFields := []string{"name", "kind", "applies_to", "conditions", "grace_days", "never_add", "plex_label", "state"}
	on("POST /library/cleanup-rules", func(c *Ctx) any {
		r := c.w.add("cleanup", c.apply(M{"library_folder_id": c.body["library_folder_id"], "previewed_at": iso(c.w.last)}, ruleFields...))
		c.applyRule(r)
		return created{ruleView(r)}
	})
	on("PUT /library/cleanup-rules/{id}", inList("cleanup", func(c *Ctx, r M) any {
		c.apply(r, ruleFields...)
		r["library_folder_id"] = c.body["library_folder_id"]
		c.applyRule(r)
		return ruleView(r)
	}))
	on("DELETE /library/cleanup-rules/{id}", dropping("cleanup"))
	on("POST /library/cleanup-rules/preview", func(c *Ctx) any { return c.cleanupPreview(c.body) })
	on("GET /library/cleanup-rules/{id}/preview", inList("cleanup", func(c *Ctx, r M) any {
		r["previewed_at"] = iso(c.w.last)
		return c.cleanupPreview(r)
	}))
	on("GET /library/leaving-soon", func(c *Ctx) any {
		rows := A{}
		for _, t := range c.w.titles {
			if !t.leaves.IsZero() && !t.pinned {
				rows = append(rows, M{"id": t.id, "kind": t.kind, "name": t.name(), "year": t.year(), "bytes": t.size(), "why": A{"added_unwatched"}, "leaves_at": iso(t.leaves)})
			}
		}
		return M{"titles": rows}
	})

	on("GET /never-add", func(c *Ctx) any { return M{"never_add": c.w.rows("never")} })
	on("POST /never-add", func(c *Ctx) any {
		return created{c.w.neverAdd(str(c.body["kind"]), str(c.body["tmdb_id"]), str(c.body["name"]), str(c.body["reason"]))}
	})
	on("DELETE /never-add/{id}", dropping("never"))

	listFields := []string{"name", "kind", "title_kind", "ref", "library_folder_id", "pick_rules_id", "keep_up_to_date", "search_on_add", "make_requests", "seasons", "new_seasons", "enabled",
		"sync_every_hours"}
	on("GET /outside-lists", func(c *Ctx) any { return M{"outside_lists": c.w.rows("outside")} })
	on("POST /outside-lists", func(c *Ctx) any {
		return created{c.w.add("outside", c.apply(M{"release_gate": "released", "last_synced_at": "", "last_result": "", "last_error": "", "job_id": 0}, listFields...))}
	})
	on("PUT /outside-lists/{id}", inList("outside", func(c *Ctx, l M) any { return c.apply(l, listFields...) }))
	on("DELETE /outside-lists/{id}", dropping("outside"))
	on("POST /outside-lists/{id}/sync", inList("outside", func(c *Ctx, l M) any { return M{"job_id": c.syncList(l)} }))
	for _, name := range []string{"trakt-key", "mdblist-key"} {
		path := "/settings/" + name
		on("GET "+path, func(c *Ctx) any { return M{"key": str(c.w.doc(path)["key"])} })
		on("PUT "+path, func(c *Ctx) any {
			c.w.doc(path)["key"] = masked(str(c.body["key"]))
			if path == "/settings/trakt-key" {
				c.w.doc("/settings/trakt-signin")["client_id"] = str(c.body["key"]) != ""
			}
			return M{"key": c.w.doc(path)["key"]}
		})
	}
	on("GET /settings/trakt-token", func(c *Ctx) any { return M{"token": str(c.w.doc("/settings/trakt-token")["token"])} })
	on("PUT /settings/trakt-token", func(c *Ctx) any {
		c.w.doc("/settings/trakt-token")["token"] = masked(str(c.body["token"]))
		return M{"token": c.w.doc("/settings/trakt-token")["token"]}
	})
	on("PUT /settings/trakt-secret", func(c *Ctx) any {
		c.w.doc("/settings/trakt-signin")["client_secret"] = str(c.body["secret"]) != ""
		return c.trakt()
	})
	on("GET /settings/trakt-signin", func(c *Ctx) any { return c.trakt() })
	on("POST /settings/trakt-signin", func(c *Ctx) any {
		merge(c.w.doc("/settings/trakt-signin"), M{"waiting": true, "asked": 0})
		return M{"user_code": "DEMO2345", "verification_url": c.baseURL() + "/demo/trakt", "expires_in": 600, "interval": 5}
	})
	on("POST /settings/trakt-signin/check", func(c *Ctx) any {
		d := c.w.doc("/settings/trakt-signin")
		d["asked"] = integer(d["asked"]) + 1
		if integer(d["asked"]) < 2 {
			return M{"state": "waiting", "status": c.trakt()}
		}
		merge(d, M{"waiting": false, "signed_in": true, "username": "harbor-demo", "person_id": c.auth.user, "expires_at": c.w.at(90 * 24 * time.Hour)})
		return M{"state": "signed_in", "status": c.trakt()}
	})
	on("DELETE /settings/trakt-signin", func(c *Ctx) any {
		merge(c.w.doc("/settings/trakt-signin"), M{"waiting": false, "signed_in": false, "username": "", "person_id": 0, "expires_at": ""})
		return c.trakt()
	})

	on("GET /storage", func(c *Ctx) any { return c.storage() })
	on("PUT /storage/limits", func(c *Ctx) any {
		c.apply(c.w.doc("/storage"), "artwork_gb", "metadata_mb", "history_routine_days", "history_other_days")
		return c.storage()
	})
	on("POST /storage/clear", func(c *Ctx) any {
		cleared := 0
		for _, p := range list(c.w.doc("/storage")["parts"]) {
			if m := obj(p); m["id"] == c.body["part"] && truth(m["clearable"]) {
				cleared = integer(m["items"])
				m["bytes"], m["items"] = 0, 0
				if m["detail"] != nil {
					m["detail"] = A{}
				}
			}
		}
		c.w.doc("/storage")["reclaimable"] = 48_000_000
		return M{"cleared": cleared}
	})
	on("POST /storage/compact", func(c *Ctx) any {
		c.w.doc("/storage")["reclaimable"] = 0
		return M{"ok": true}
	})
	on("GET /storage-groups", func(c *Ctx) any { return c.groups() })
	on("PUT /storage-groups", func(c *Ctx) any {
		if v, ok := c.body["on"].(bool); ok {
			c.w.doc("/storage-groups")["on"] = v
		}
		for i, id := range ints(c.body["order"]) {
			if g := c.w.find("groups", "id", id); g != nil {
				g["priority"] = i + 1
			}
		}
		sort.SliceStable(c.w.lists["groups"], func(i, j int) bool {
			return integer(c.w.lists["groups"][i]["priority"]) < integer(c.w.lists["groups"][j]["priority"])
		})
		return c.groups()
	})
	groupFields := []string{"name", "strategy", "min_free_space", "enabled", "library_folder_ids"}
	on("POST /storage-groups", func(c *Ctx) any {
		return created{c.w.add("groups", c.apply(M{"name": "", "priority": len(c.w.lists["groups"]) + 1, "strategy": "most_free", "min_free_space": 0, "enabled": true, "library_folder_ids": A{}}, groupFields...))}
	})
	on("PUT /storage-groups/{id}", inList("groups", func(c *Ctx, g M) any { return c.apply(g, groupFields...) }))
	on("DELETE /storage-groups/{id}", dropping("groups"))
	on("GET /storage-groups/place", func(c *Ctx) any {
		choices := A{}
		var first any
		for _, f := range c.w.lists["folders"] {
			if f["kind"] == c.q("kind") {
				if first == nil {
					first = M{"id": f["id"], "path": f["path"], "label": f["label"]}
				}
				choices = append(choices, M{"id": f["id"], "path": f["path"], "label": f["label"], "free_space": 2_140_000_000_000})
			}
		}
		grouped, name := false, ""
		if truth(c.w.doc("/storage-groups")["on"]) && len(c.w.lists["groups"]) > 0 {
			grouped, name = true, str(c.w.lists["groups"][0]["name"])
		}
		return M{"grouped": grouped, "library_folder": first, "group": name, "choices": choices, "passed": A{}, "error": ""}
	})
	on("GET /events", func(c *Ctx) any { return c.events() })
}
