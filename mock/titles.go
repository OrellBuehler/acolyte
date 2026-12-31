package main

import (
	"fmt"
	"sort"
	"strings"
	"time"
)

var episodeNames = [][2]string{
	{"Slack Water", "Stauwasser"}, {"The Draft in Room Four", "Zugluft in Zimmer vier"}, {"Second Opinion", "Zweite Meinung"},
	{"First Light, Last Light", "Erstes Licht, letztes Licht"}, {"Double Shift", "Doppelschicht"}, {"Last Train Out", "Der letzte Zug"},
	{"The Empty Chair", "Der leere Stuhl"}, {"Black Ice", "Glatteis"}, {"Conflict of Interest", "Interessenkonflikt"},
	{"Long Exposure", "Langzeitbelichtung"}, {"Trailhead", "Wegbeginn"}, {"The Edge of the Sheet", "Der Rand der Karte"},
	{"Condensation", "Kondenswasser"}, {"Dead Reckoning", "Koppelnavigation"}, {"Confession Booth", "Beichtstuhl"}, {"Neap", "Nipptide"},
	{"The Longest Glide", "Der längste Gleitflug"}, {"Dropped Stitch", "Gefallene Masche"}, {"Skeleton Crew", "Notbesetzung"},
	{"Cold Reading", "Kaltlesung"}, {"Closing Arguments", "Schlussplädoyer"}, {"Salt Flats at Dusk", "Salzebene in der Dämmerung"},
	{"Redshift", "Rotverschiebung"}, {"Contact Sheet", "Kontaktabzug"}, {"Regent", "Die Regentin"}, {"Terra Incognita", "Terra incognita"},
	{"Meltwater", "Schmelzwasser"}, {"Greenhouse Effect", "Treibhauseffekt"}, {"Low Tide", "Ebbe"}, {"Terminus", "Endstation"},
	{"Fog Signal", "Nebelhorn"}, {"Vespers", "Vesper"}, {"Purl Harbor", "Links gestrickt"}, {"Parallax", "Parallaxe"},
	{"A Letter Late", "Ein Brief zu spät"}, {"The Gate", "Das Tor"}, {"Borrowed Boat", "Das geliehene Boot"},
}

var episodePlots = [][2]string{
	{"A letter arrives a day late.", "Ein Brief kommt einen Tag zu spät."},
	{"Nobody admits who left the gate open, and by the evening the whole street has picked a side.",
		"Niemand gibt zu, das Tor offen gelassen zu haben, und am Abend hat die ganze Strasse Partei ergriffen."},
	{"An old promise comes due on the worst possible morning. What starts as a favour turns into a long drive, a borrowed boat and a conversation that has waited eleven years.",
		"Ein altes Versprechen wird am denkbar schlechtesten Morgen fällig. Aus einem Gefallen werden eine lange Fahrt, ein geliehenes Boot und ein Gespräch, das elf Jahre gewartet hat."},
	{"The power goes out and everyone tells a different story about the summer before.",
		"Der Strom fällt aus, und alle erzählen eine andere Geschichte vom Sommer davor."},
	{"Two strangers share a table and find out they have been writing to each other.",
		"Zwei Fremde teilen sich einen Tisch und merken, dass sie sich seit Jahren schreiben."},
}

func episodeName(cat *CatalogTitle, season, ep int, german bool) string {
	n := episodeNames[(hash(cat.Slug)+season*11+ep)%len(episodeNames)]
	if german {
		return n[1]
	}
	return n[0]
}

func episodePlot(cat *CatalogTitle, season, ep int, c *Ctx) string {
	p := pick(episodePlots, hash(cat.Slug)+season+ep)
	return c.L(p[0], p[1])
}

func (t *Title) nextMain(v *Version) *Version {
	for _, x := range t.versions {
		if v.main && x != v {
			return x
		}
	}
	return nil
}

func (w *World) versionView(t *Title, v *Version) M {
	next := 0
	if x := t.nextMain(v); x != nil {
		next = x.id
	}
	return M{"id": v.id, "label": v.label, "main": v.main, "pick_rules_id": v.rules, "pick_rules_name": w.ruleName(v.rules), "library_folder_id": v.folder,
		"folder_path": w.folderPath(v.folder), "keep_up_to_date": v.keep, "edition": v.edition, "audio_languages": anys(v.audio), "new_episodes": v.newEpisodes,
		"downloader_id": v.downloader, "category": v.category, "look_only": false, "hands_main_to": next}
}

func (c *Ctx) downloadView(d *Download) M {
	label := map[string]string{"waiting": "Queued", "downloading": "Downloading", "paused": "Paused", "stalled": "Stalled", "waiting_to_import": "Importing",
		"importing": "Importing", "needs_a_decision": "Needs a decision"}[d.phase]
	return M{"id": d.id, "state": d.state, "label": label, "text": d.text, "progress": d.got, "speed": d.speedNow, "eta": d.eta(), "active": d.active()}
}

func (c *Ctx) slotView(s *Slot) M {
	out := M{"id": s.id, "version": s.version.label, "version_id": s.version.id, "state": s.state, "state_label": s.words(), "reason": s.reason,
		"length_off": "", "active_download_id": 0, "file": nil, "download": nil}
	if s.file != nil {
		out["file"] = s.file.view()
	}
	if s.dl != nil && s.dl.phase != "done" {
		out["active_download_id"], out["download"] = s.dl.id, c.downloadView(s.dl)
	}
	return out
}

func (t *Title) seasonNumbers() []int {
	seen := map[int]bool{}
	for _, s := range t.slots {
		if s.season > 0 {
			seen[s.season] = true
		}
	}
	out := []int{}
	for n := range seen {
		out = append(out, n)
	}
	sort.Ints(out)
	return out
}

func (c *Ctx) seasonView(t *Title, number int) M {
	var n counts
	episodes, aired := map[int]bool{}, map[int]bool{}
	by := M{}
	next := time.Time{}
	for _, s := range t.slots {
		if s.season != number {
			continue
		}
		episodes[s.item] = true
		if !s.air.After(c.w.last) {
			aired[s.item] = true
		} else if next.IsZero() || s.air.Before(next) {
			next = s.air
		}
		if s.version == t.main() {
			n.add(s)
		}
		key := fmt.Sprint(s.version.id)
		if by[key] == nil {
			var v counts
			for _, x := range t.slots {
				if x.season == number && x.version == s.version {
					v.add(x)
				}
			}
			by[key] = M{"in_library": v.have, "missing": v.missing, "better_wanted": v.better, "downloading": v.down, "failed": v.failed,
				"file_missing": v.gone, "file_missing_kept": v.goneKept}
		}
	}
	out := M{"number": number, "name": c.L(fmt.Sprintf("Season %d", number), fmt.Sprintf("Staffel %d", number)), "keep_up_to_date": t.seasons[number],
		"episodes": len(episodes), "aired": len(aired), "in_library": n.have, "missing": n.missing, "not_out_yet": n.notOut, "better_wanted": n.better,
		"kept": n.kept, "dropped": false, "downloading": n.down, "failed": n.failed, "next_air_date": iso(next), "next_air_day": "", "by_version": by,
		"file_missing": n.gone, "file_missing_kept": n.goneKept, "other_names": append(A{}, t.seasonNames[number]...)}
	if !next.IsZero() {
		out["next_air_day"] = day(next)
	}
	return out
}

func (c *Ctx) showView(t *Title) M {
	if t.kind != "show" {
		return nil
	}
	var n counts
	seasons := A{}
	next, last := time.Time{}, time.Time{}
	for _, number := range t.seasonNumbers() {
		seasons = append(seasons, c.seasonView(t, number))
	}
	total := 0
	for _, s := range t.slots {
		if s.version != t.main() {
			continue
		}
		total++
		n.add(s)
		if s.air.After(c.w.last) && (next.IsZero() || s.air.Before(next)) {
			next = s.air
		}
		if s.air.After(last) {
			last = s.air
		}
	}
	status := "ended"
	if !next.IsZero() || c.w.last.Sub(last) < 300*24*time.Hour {
		status = "continuing"
	}
	issues := A{}
	for _, s := range t.slots {
		if (s.state == "failed" || s.state == "needs_a_decision") && len(issues) < 3 {
			issues = append(issues, M{"state": s.state, "reason": s.reason})
		}
	}
	return M{"details_source": t.source, "episode_order": t.order, "new_seasons": t.newSeasons, "season_choice": t.seasonChoice, "season_folders": t.seasonFolders,
		"naming_season_folders": true, "season_folder_name": "Season 1", "pack_window": t.packWindow, "status": status, "network": network(t.cat),
		"seasons": seasons, "episodes": total, "missing": n.missing, "not_out_yet": n.notOut, "in_library": n.have, "better_wanted": n.better,
		"downloading": n.down, "failed": n.failed, "file_missing": n.gone, "next_air_date": iso(next), "last_air_date": iso(last), "season_count": len(seasons), "issues": issues}
}

func network(cat *CatalogTitle) string {
	return pick([]string{"Harbor Stream", "Northlight", "Channel Nine"}, hash("net", cat.Slug))
}

func (c *Ctx) artistView(t *Title) M {
	if t.artist == nil {
		return nil
	}
	var n counts
	included := 0
	next, last := "", ""
	for _, a := range t.albums {
		if a.included {
			included++
		}
		date := a.Date
		if date > day(c.w.last) {
			if next == "" || date < next {
				next = date
			}
		} else if date > last {
			last = date
		}
	}
	for _, s := range t.slots {
		if s.keep {
			n.add(s)
		}
	}
	out := M{"mbid": t.artist.MBID, "type": t.artist.Kind, "disambiguation": "", "status": "active", "album_choice": "all", "new_albums": "all",
		"album_types": A{"album", "ep"}, "secondary_types": A{"studio"}, "release_statuses": A{"official"}, "albums": len(t.albums), "included": included,
		"tracks": n.total, "in_library": n.have, "missing": n.missing, "not_out_yet": n.notOut, "better_wanted": n.better, "downloading": n.down,
		"failed": n.failed, "next_release": next, "last_release": last, "bio": t.artist.Bio}
	return merge(out, t.artistChoices)
}

func (t *Title) overview(c *Ctx) string {
	if t.cat != nil {
		return t.cat.overview(c)
	}
	return t.artist.Bio
}

func (t *Title) genres(c *Ctx) A {
	if t.cat != nil {
		return t.cat.genres(c)
	}
	return A{t.artist.Genre}
}

func (t *Title) ids() M {
	if t.cat != nil {
		return t.cat.ids()
	}
	return M{"mbid": t.artist.MBID}
}

func (t *Title) rating() string {
	if t.cat != nil {
		return t.cat.Rating
	}
	return ""
}

func (c *Ctx) base(t *Title) M {
	w := c.w
	return M{"id": t.id, "kind": t.kind, "name": t.name(), "year": t.year(), "overview": t.overview(c), "other_names": A{}, "ids": t.ids(),
		"keep_up_to_date": t.keep, "library_folder_id": t.folder, "folder_path": w.folderPath(t.folder) + "/" + w.dirOf(t), "pick_rules_id": t.rules,
		"pick_rules_name": w.ruleName(t.rules), "artwork": A{t.poster()}, "backdrop": t.backdrop(), "genres": t.genres(c), "runtime_minutes": t.runtime(),
		"rating": t.rating(), "added_at": iso(t.added), "size_bytes": t.size()}
}

func (c *Ctx) owned(t *Title) M {
	w := c.w
	out := c.base(t)
	provider := t.name()
	if t.cat != nil {
		provider = t.cat.Name
	}
	versions, slots, asks, files := A{}, A{}, A{}, A{}
	for _, v := range t.versions {
		versions = append(versions, w.versionView(t, v))
	}
	for _, s := range t.slots {
		if t.kind == "movie" {
			slots = append(slots, c.slotView(s))
		} else if s.file != nil {
			files = append(files, M{"Quality": s.file.q.view(), "MediaInfo": s.file.q.media()})
		}
	}
	for _, a := range w.asks {
		if a.about(t) && c.maySee(a) {
			asks = append(asks, a.owned(w))
		}
	}
	stage := "ready"
	if t.cat != nil && t.cat.Upcoming {
		stage = "announced"
	}
	open, reason, opens := true, "", ""
	if stage == "announced" && t.gate == "released" {
		open, reason, opens = false, "Waits for the home release", w.at(40*24*time.Hour)
	}
	no := ""
	if len(w.lists["downloaders"]) == 0 {
		no = "none"
	}
	merge(out, M{"provider_name": provider, "custom_name": t.custom != "", "original_language": "en", "tags": anys(t.tags), "release_gate": t.gate,
		"gate_delay_days": t.gateDelay, "gate_opens_at": opens, "refreshed_at": iso(t.refreshed), "stage": stage, "gate_open": open, "gate_reason": reason,
		"no_downloader": no, "logo": t.logo(), "versions": versions, "slots": slots, "asks": asks, "show_files": files})
	if show := c.showView(t); show != nil {
		if g := t.group; g != "" {
			show["episode_group"] = M{"id": g, "name": "Story order", "type": 5}
		}
		out["show"] = show
	}
	if artist := c.artistView(t); artist != nil {
		out["artist"] = artist
	}
	return out
}

func (c *Ctx) gridTitle(t *Title, brief bool) M {
	out := c.base(t)
	versions, slots, asks := A{}, A{}, A{}
	seen := map[int]bool{}
	resolutions, files := A{}, 0
	for _, v := range t.versions {
		versions = append(versions, M{"id": v.id, "label": v.label, "main": v.main, "library_folder_id": v.folder})
	}
	for _, s := range t.slots {
		if s.file != nil {
			files++
			if s.file.q.res > 0 && !seen[s.file.q.res] {
				seen[s.file.q.res] = true
				resolutions = append(resolutions, s.file.q.res)
			}
			if out["copy"] == nil {
				out["copy"] = M{"file_id": s.file.id, "version_id": s.version.id, "codec": s.file.q.codec, "container": "mkv", "audio_languages": anys(s.file.languages),
					"protected": s.file.protected}
			}
		}
		if t.kind != "movie" {
			continue
		}
		slot := M{"id": s.id, "version_id": s.version.id, "state": s.state, "state_label": s.words(), "reason": s.reason, "length_off": ""}
		if s.dl != nil && s.dl.phase != "done" {
			d := c.downloadView(s.dl)
			slot["download"] = M{"id": d["id"], "active": d["active"], "progress": d["progress"], "state": d["state"], "label": d["label"]}
		}
		if s.file != nil {
			slot["file"] = M{"ID": s.file.id, "State": s.file.state(), "Quality": s.file.q.view()}
		}
		slots = append(slots, slot)
	}
	for _, a := range c.w.asks {
		if a.about(t) && c.maySee(a) {
			asks = append(asks, M{"title_id": t.id, "state": a.state, "asked_by": c.w.who(a.by), "people": c.w.whos(a.people())})
		}
	}
	extra := 0
	if t.kind == "movie" {
		extra = max(0, files-1)
	}
	score, votes := 0.0, 0
	if t.cat != nil {
		score, votes = t.cat.Score, votesOf(t.cat)
		dates := c.w.dates(t.cat)
		merge(out, M{"cinema_date": dates.cinema, "digital_date": dates.digital, "physical_date": dates.physical})
	}
	merge(out, M{"score": score, "votes": votes, "last_activity": iso(t.lastActivity()), "versions": versions, "slots": slots, "asks": asks,
		"resolutions": resolutions, "extra_copies": extra, "file_versions": len(versions)})
	if show := c.showView(t); show != nil {
		grid := M{}
		for _, key := range []string{"issues", "status", "network", "episodes", "missing", "not_out_yet", "in_library", "better_wanted", "downloading", "failed",
			"next_air_date", "season_count", "last_air_date"} {
			grid[key] = show[key]
		}
		seasons := A{}
		for _, s := range list(show["seasons"]) {
			m := obj(s)
			seasons = append(seasons, M{"number": m["number"], "keep_up_to_date": m["keep_up_to_date"], "aired": m["aired"], "dropped": false})
		}
		grid["seasons"] = seasons
		out["show"] = grid
	}
	if artist := c.artistView(t); artist != nil {
		out["artist"] = artist
	}
	return out
}

func votesOf(cat *CatalogTitle) int { return 400 + hash("votes", cat.Slug)%5200 }

func (c *Ctx) episodeView(t *Title, item int, files, points bool) M {
	var out M
	slots := A{}
	for _, s := range t.slots {
		if s.item != item || item == 0 {
			continue
		}
		if out == nil {
			absolute := s.ep
			for i := 0; i < s.season-1 && i < len(t.cat.Episodes); i++ {
				absolute += t.cat.Episodes[i]
			}
			out = M{"id": item, "season": s.season, "episode": s.ep, "absolute": absolute, "name": episodeName(t.cat, s.season, s.ep, c.german()),
				"air_date": iso(s.air), "air_day": day(s.air), "runtime": t.cat.Runtime, "runtime_minutes": t.cat.Runtime, "still": t.cat.backdrop(),
				"keep_up_to_date": s.keep, "outside_order": false, "tmdb_season": s.season, "tmdb_episode": s.ep}
		}
		slot := M{"id": s.id, "version": s.version.label, "version_id": s.version.id, "state": s.state, "state_label": s.words(), "reason": s.reason, "file_id": 0,
			"good_enough": false}
		if s.file != nil {
			slot["file_id"], slot["good_enough"] = s.file.id, s.state == "in_library"
			if files {
				slot["file"] = s.file.view()
			}
			if points {
				slot["points"], slot["good_enough_points"] = c.w.points(s.file.q), 0
			}
		}
		slots = append(slots, slot)
	}
	if out != nil {
		out["slots"] = slots
	}
	return out
}

func (c *Ctx) episodes(t *Title, season int, files, points bool) A {
	out := A{}
	for _, s := range t.slots {
		if s.version == t.main() && s.season > 0 && (season < 0 || s.season == season) {
			out = append(out, c.episodeView(t, s.item, files, points))
		}
	}
	return out
}

func (w *World) points(q Quality) int {
	r := &Release{q: q, size: 1 << 40}
	w.judge(r, &Version{rules: 1})
	return r.points
}

func withTitle(fn func(c *Ctx, t *Title) any) Handler {
	return func(c *Ctx) any {
		t := c.w.title(c.id("id"))
		if t == nil {
			return notFound()
		}
		return fn(c, t)
	}
}

func withFile(fn func(c *Ctx, t *Title, s *Slot) any) Handler {
	return withTitle(func(c *Ctx, t *Title) any {
		s := c.w.fileSlot(c.id("fid"))
		if s == nil || s.title != t {
			return notFound()
		}
		return fn(c, t, s)
	})
}

func withVersion(fn func(c *Ctx, t *Title, v *Version) any) Handler {
	return withTitle(func(c *Ctx, t *Title) any {
		v := t.version(c.id("vid"))
		if v == nil {
			return notFound()
		}
		return fn(c, t, v)
	})
}

func (w *World) changeTitle(t *Title, b M) {
	if v, ok := b["keep_up_to_date"].(bool); ok {
		t.keep = v
	}
	if b["pick_rules_id"] != nil {
		t.rules = integer(b["pick_rules_id"])
		t.main().rules = t.rules
	}
	for key, field := range map[string]*string{"release_gate": &t.gate, "episode_order": &t.order, "episode_group_id": &t.group, "new_seasons": &t.newSeasons,
		"details_source": &t.source, "custom_name": &t.custom, "season_folders": &t.seasonFolders} {
		if v, ok := b[key].(string); ok {
			*field = v
		}
	}
	if b["gate_delay_days"] != nil {
		t.gateDelay = integer(b["gate_delay_days"])
	}
	if b["pack_window"] != nil {
		t.packWindow = integer(b["pack_window"])
	}
	if b["tags"] != nil {
		t.tags = strs(b["tags"])
	}
	if v, ok := b["season_choice"].(string); ok && v != "" {
		t.chooseSeasons(v, nil, w.last)
	}
	w.changedTitle(t)
}

func (t *Title) chooseSeasons(choice string, picked []int, now time.Time) {
	t.seasonChoice = choice
	numbers := t.seasonNumbers()
	for i, n := range numbers {
		on := false
		switch choice {
		case "all", "":
			on = true
		case "first":
			on = i == 0
		case "last", "latest", "newest":
			on = i == len(numbers)-1
		case "future", "new", "none":
		default:
			on = contains(picked, n)
		}
		t.keepSeason(n, on)
	}
	if choice == "future" || choice == "new" {
		for _, s := range t.slots {
			if s.air.After(now) {
				s.keep, t.seasons[s.season] = true, true
			}
		}
	}
}

func (t *Title) keepSeason(number int, on bool) {
	t.seasons[number] = on
	for _, s := range t.slots {
		if s.season == number {
			s.keep = on
		}
	}
}

func (c *Ctx) searchTitle(t *Title, b M, pickOne bool) []int {
	jobs := []int{}
	slot, item, season, version, album := integer(b["slot_id"]), integer(b["item_id"]), integer(b["season"]), integer(b["version_id"]), integer(b["album_id"])
	if slot+item+season+album > 0 || t.kind == "movie" {
		if version == 0 && slot == 0 && t.kind == "movie" {
			for _, v := range t.versions {
				if sc := c.w.scopeOf(t, 0, 0, 0, v.id, 0); len(sc.slots) > 0 {
					jobs = append(jobs, c.w.search(sc, c.auth.user, pickOne))
				}
			}
			return jobs
		}
		sc := c.w.scopeOf(t, slot, item, season, version, album)
		if len(sc.slots) > 0 {
			jobs = append(jobs, c.w.search(sc, c.auth.user, pickOne))
		}
		return jobs
	}
	for _, sc := range c.w.wantedScopes(t) {
		jobs = append(jobs, c.w.search(sc, c.auth.user, pickOne))
	}
	return jobs
}

type removal struct {
	slots                     []*Slot
	scope                     string
	season                    int
	whole, deleteFiles, never bool
	acknowledged              bool
	version                   *Version
	turnOff                   bool
}

func (w *World) removalOf(t *Title, b M) *removal {
	r := &removal{scope: "title", deleteFiles: truth(b["delete_files"]), never: truth(b["never_add"]), acknowledged: truth(b["acknowledge_protection"]), turnOff: true}
	match := func(s *Slot) bool { return true }
	episodes, tracks := ints(b["episode_ids"]), ints(b["track_ids"])
	switch {
	case len(episodes) > 0:
		r.scope = "episodes"
		match = func(s *Slot) bool { return contains(episodes, s.item) }
	case len(tracks) > 0:
		r.scope = "tracks"
		match = func(s *Slot) bool { return s.track != nil && contains(tracks, s.item) }
	case b["album_id"] != nil:
		r.scope = "album"
		match = func(s *Slot) bool { return s.album != nil && s.album.id == integer(b["album_id"]) }
	case b["season"] != nil:
		r.scope, r.season = "season", integer(b["season"])
		match = func(s *Slot) bool { return s.season == r.season }
	case b["file_id"] != nil:
		r.scope, r.turnOff = "file", false
		match = func(s *Slot) bool { return s.file != nil && s.file.id == integer(b["file_id"]) }
	case b["version_id"] != nil:
		r.scope, r.version = "version", t.version(integer(b["version_id"]))
		match = func(s *Slot) bool { return s.version == r.version }
	default:
		r.whole = true
	}
	for _, s := range t.slots {
		if match(s) {
			r.slots = append(r.slots, s)
		}
	}
	return r
}

func (w *World) removePlan(t *Title, r *removal, applied bool) M {
	held, kept, protected, episodes := A{}, A{}, A{}, A{}
	active := 0
	for _, s := range r.slots {
		if s.season > 0 && r.scope == "episodes" {
			episodes = append(episodes, s.label())
		}
		if s.dl != nil && s.dl.active() {
			active++
		}
		if s.file == nil || s.file.missing {
			continue
		}
		row := M{"file_id": s.file.id, "path": w.folderPath(s.version.folder) + "/" + s.file.path, "why": "", "reason": "", "deleted": false}
		switch {
		case s.file.protected && !r.acknowledged:
			row["why"], row["reason"] = "this copy is protected", "protected"
			protected, kept = append(protected, row), append(kept, row)
		case !r.deleteFiles:
			row["why"], row["reason"] = "you keep the files", "keep_files"
			kept = append(kept, row)
		default:
			row["deleted"] = applied
			held = append(held, row)
		}
	}
	settings := w.doc("/settings/files")
	return M{"title_id": t.id, "name": t.name(), "scope": r.scope, "season": r.season, "episodes": episodes, "applied": applied, "held": held, "kept": kept,
		"holding_days": settings["holding_days"], "delete_at_once": settings["delete_at_once"], "active_downloads": active, "protected": protected, "skipped": false}
}

func (w *World) applyRemoval(t *Title, r *removal, actor int) M {
	plan := w.removePlan(t, r, true)
	for _, s := range r.slots {
		if s.dl != nil && s.dl.phase != "done" {
			w.dropDownload(s.dl, true)
		}
		if s.file != nil && r.deleteFiles && (!s.file.protected || r.acknowledged) {
			if !truth(plan["delete_at_once"]) {
				w.hold(t, s, false)
			}
			s.file, s.state, s.reason = nil, "missing", ""
		}
		if r.turnOff && !r.whole {
			s.keep = false
		}
	}
	switch {
	case r.whole:
		for i, x := range w.titles {
			if x == t {
				w.titles = append(append([]*Title{}, w.titles[:i]...), w.titles[i+1:]...)
				break
			}
		}
		for _, h := range w.holding {
			if h["title_id"] == t.id {
				h["title_deleted"], h["_title"] = true, t
			}
		}
		if r.never {
			w.neverAdd(t.kind, t.ref(), t.name(), "Removed from the Library")
		}
	case r.scope == "season":
		t.seasons[r.season] = false
	case r.scope == "album":
		for _, s := range r.slots {
			s.album.included = false
		}
	case r.version != nil:
		w.dropVersion(t, r.version)
	}
	w.event(actor, "title_removed", t.name()+": removed", t, nil, nil, M{"scope": r.scope})
	w.changedTitle(t)
	return plan
}

func (w *World) dropVersion(t *Title, v *Version) {
	if next := t.nextMain(v); next != nil {
		next.main = true
	} else if v.main {
		return
	}
	slots, versions := []*Slot{}, []*Version{}
	for _, s := range t.slots {
		if s.version != v {
			slots = append(slots, s)
		} else if s.dl != nil && s.dl.phase != "done" {
			w.dropDownload(s.dl, true)
		}
	}
	for _, x := range t.versions {
		if x != v {
			versions = append(versions, x)
		}
	}
	t.slots, t.versions = slots, versions
}

func (w *World) addVersion(t *Title, b M) *Version {
	rules, folder := integer(b["pick_rules_id"]), integer(b["library_folder_id"])
	if rules == 0 {
		rules = t.rules
	}
	if folder == 0 {
		folder = t.folder
	}
	v := w.newVersion(t, str(b["label"]), rules, folder)
	w.changeVersion(v, b)
	w.copySlots(t, v)
	return v
}

func (w *World) copySlots(t *Title, v *Version) {
	for _, s := range append([]*Slot{}, t.slots...) {
		if s.version != t.main() {
			continue
		}
		state := "missing"
		if s.state == "not_out_yet" {
			state = "not_out_yet"
		}
		t.slots = append(t.slots, &Slot{id: w.next(), item: s.item, title: t, version: v, season: s.season, ep: s.ep, album: s.album, track: s.track,
			keep: s.keep, state: state, air: s.air})
	}
}

func matchOf(kind, id string) (*CatalogTitle, *Artist) {
	source, ref, _ := strings.Cut(id, ":")
	switch source {
	case "mbid":
		if kind == "artist" {
			return nil, artistBy[ref]
		}
		return nil, nil
	case "imdb":
		ref = strings.TrimPrefix(ref, "tt9")
	case "tvdb":
		ref = strings.TrimPrefix(ref, "9")
	}
	if cat := byTmdb[ref]; cat != nil && cat.Kind == kind {
		return cat, nil
	}
	return nil, nil
}

func (w *World) rematch(t *Title, cat *CatalogTitle, artist *Artist) {
	old := t.slots
	t.cat, t.artist, t.custom, t.group, t.refreshed, t.lastSearch, t.trailerSaved, t.seasonNames = cat, artist, "", "", w.last, time.Time{}, "", nil
	for key := range w.scopes {
		if strings.HasPrefix(key, fmt.Sprintf("%d/", t.id)) {
			delete(w.scopes, key)
		}
	}
	if t.kind == "movie" {
		return
	}
	t.slots = nil
	if artist != nil {
		t.albums = nil
		w.addAlbums(t, studioAlbum)
	} else {
		t.seasons = map[int]bool{}
		w.addEpisodes(t, t.main())
	}
	for _, v := range t.versions {
		if !v.main {
			w.copySlots(t, v)
		}
	}
	place := func(s *Slot) string {
		if s.track != nil {
			return fmt.Sprintf("%d %s %d", s.version.id, s.album.Name, s.track.number)
		}
		return fmt.Sprintf("%d %d", s.version.id, s.item)
	}
	spots := map[string]*Slot{}
	for _, s := range t.slots {
		spots[place(s)] = s
	}
	for _, s := range old {
		if s.file == nil {
			continue
		}
		if to := spots[place(s)]; to != nil && to.state != "not_out_yet" {
			to.file, to.state, to.reason, to.keep = s.file, s.state, s.reason, s.keep
			continue
		}
		t.leftovers = append(t.leftovers, M{"file_id": s.file.id, "relative_path": s.file.path, "size": s.file.size, "resolution": s.file.q.res, "reason": "unmatched", "dropped_season": 0,
			"guess": nil, "dismissed": false})
	}
}

func (w *World) changeVersion(v *Version, b M) {
	if x, ok := b["keep_up_to_date"].(bool); ok {
		v.keep = x
	}
	if b["pick_rules_id"] != nil && integer(b["pick_rules_id"]) > 0 {
		v.rules = integer(b["pick_rules_id"])
	}
	if b["audio_languages"] != nil {
		v.audio = strs(b["audio_languages"])
	}
	for key, field := range map[string]*string{"label": &v.label, "edition": &v.edition, "new_episodes": &v.newEpisodes, "category": &v.category} {
		if x, ok := b[key].(string); ok && x != "" {
			*field = x
		}
	}
	if b["downloader_id"] != nil {
		v.downloader = integer(b["downloader_id"])
	}
}

func (w *World) releaseView(r *Release) M {
	read := r.q.read()
	read["group"] = r.group
	out := M{"id": r.id, "name": r.name, "size": r.size, "seeders": nil, "protocol": r.protocol, "state": r.state, "source_id": r.source, "source_name": r.sourceName,
		"info_url": "", "files": len(r.files), "slot_ids": A{}, "published_at": iso(r.published), "outcome": r.outcome, "passed": r.passed, "rank": r.rank,
		"points": r.points, "needs_force": !r.passed, "gate_skipped": false, "reasons": anys(r.reasons), "read": read, "episode": "", "step": stepOf(r.q)}
	if r.seeders >= 0 {
		out["seeders"] = r.seeders
	}
	ids := A{}
	for _, s := range r.slots {
		ids = append(ids, s.id)
	}
	out["slot_ids"] = ids
	if len(r.slots) == 1 {
		out["episode"] = r.slots[0].label()
	}
	return out
}

func (c *Ctx) releasePage(t *Title, sc *scope) M {
	all := c.w.releasesFor(sc)
	rows, sources, seen := A{}, A{}, map[int]bool{}
	best := true
	for _, r := range all {
		if !seen[r.source] {
			seen[r.source] = true
			sources = append(sources, M{"id": r.source, "name": r.sourceName})
		}
		if want := c.qInt("source_id", 0); want > 0 && r.source != want {
			continue
		}
		view := c.w.releaseView(r)
		if r.passed && r.outcome == "" && r.state == "" {
			view["outcome"] = "passed_over"
			if best {
				view["outcome"], best = "chosen", false
			}
		}
		rows = append(rows, view)
	}
	total := len(rows)
	offset, limit := min(c.qInt("offset", 0), total), c.qInt("limit", 100)
	rows = rows[offset:min(total, offset+limit)]
	running := A{}
	for _, j := range c.w.jobs {
		if j.kind == "search" && j.ended.IsZero() {
			running = append(running, j.id)
		}
	}
	at := t.lastSearch
	if at.IsZero() {
		at = c.w.last.Add(-7 * time.Hour)
	}
	return M{"releases": rows, "total": total, "limit": limit, "offset": offset, "running_job_ids": running, "rules_changed": false,
		"last_search": M{"at": iso(at), "failed": false, "found": len(all), "dropped": 0, "dropped_sources": A{}}, "sources": sources}
}

func (c *Ctx) chooseRelease(r *Release, slotIDs []int, force bool) any {
	if !r.passed && !force {
		return fail{409, M{"error": "this Release does not pass the Quality set; choose it anyway?", "code": "needs_force"}}
	}
	slots := r.slots
	if len(slotIDs) > 0 {
		slots = nil
		for _, id := range slotIDs {
			if s := c.w.slot(id); s != nil {
				slots = append(slots, s)
			}
		}
	}
	d := c.w.choose(r, slots, c.auth.user, true)
	if d == nil {
		return fail{409, M{"error": "no downloader takes this Release"}}
	}
	ids := A{}
	for _, s := range d.slots {
		ids = append(ids, s.id)
	}
	return M{"release_id": r.id, "slot_ids": ids, "forced": force, "warnings": A{}, "not_sent": "", "sending": true}
}

func extOf(path string) string { return path[strings.LastIndex(path, ".")+1:] }

func (w *World) renameSteps(t *Title) []M {
	out := []M{}
	for _, s := range t.slots {
		if s.file == nil || s.file.missing {
			continue
		}
		to := w.pathFor(s, s.file.q, extOf(s.file.path))
		subs := A{}
		for _, sub := range s.file.subs {
			if sub["place"] == "beside" && to != s.file.path {
				from := str(sub["relative_path"])
				subs = append(subs, M{"from": from, "to": strings.TrimSuffix(to, "."+extOf(to)) + "." + str(sub["language"]) + ".srt", "skip": ""})
			}
		}
		out = append(out, M{"file_id": s.file.id, "title_id": t.id, "title_name": t.name(), "from": s.file.path, "to": to, "skip": "", "origin": s.file.origin,
			"subtitles": subs, "folder_from": "", "folder_to": ""})
	}
	return out
}

func planHash(steps []M) string {
	return fmt.Sprintf("%08x%08x", hash(steps), hash("plan", len(steps)))
}

func (w *World) applyRename(steps []M, pickIDs []int, actor int) int {
	return w.job("rename", 3*time.Second, actor, func() M {
		n := 0
		for _, step := range steps {
			s := w.fileSlot(integer(step["file_id"]))
			if s == nil || step["from"] == step["to"] || (len(pickIDs) > 0 && !contains(pickIDs, s.file.id)) {
				continue
			}
			s.file.path = str(step["to"])
			for _, sub := range list(step["subtitles"]) {
				for _, have := range s.file.subs {
					if have["relative_path"] == obj(sub)["from"] {
						have["relative_path"] = obj(sub)["to"]
					}
				}
			}
			w.event(actor, "renamed", s.title.name()+": renamed a file", s.title, s, nil, M{"from": step["from"], "to": step["to"]})
			w.changedTitle(s.title)
			n++
		}
		return M{"renamed": n}
	})
}

func (w *World) addedTitle(c *Ctx, t *Title, follow, search bool) {
	if follow {
		w.follow(c.auth.user, t.kind, t.ref(), 0)
	}
	w.event(c.auth.user, "title_added", t.name()+": added to the Library", t, nil, nil, M{"why_added": M{"import": false, "by": c.me["name"]}})
	w.changedTitle(t)
	if search {
		for _, sc := range w.wantedScopes(t) {
			w.search(sc, 0, true)
		}
	}
	for _, a := range w.asks {
		if a.about(t) {
			a.title = t.id
		}
	}
}

func addCatalog(kind string) Handler {
	return func(c *Ctx) any {
		b := c.body
		cat := byTmdb[strings.TrimPrefix(str(b["id"]), "tmdb:")]
		if cat == nil || cat.Kind != kind {
			return bad(404, "no such "+kind)
		}
		if t := c.w.owned(kind, cat.Tmdb); t != nil {
			return fail{409, M{"error": t.name() + " is in the Library already", "title_id": t.id}}
		}
		folder, rules := integer(b["library_folder_id"]), integer(b["pick_rules_id"])
		if folder == 0 {
			folder = c.w.firstFolder(kind)
		}
		if rules == 0 {
			rules = 1
		}
		t := c.w.addTitle(cat, rules, folder, 0)
		t.keep = truth(b["keep_up_to_date"])
		if v := str(b["release_gate"]); v != "" {
			t.gate = v
		}
		if kind == "show" {
			t.newSeasons, t.order, t.source = str(b["new_seasons"]), str(b["episode_order"]), str(b["details_source"])
			t.chooseSeasons(str(b["seasons"]), ints(b["season_numbers"]), c.w.last)
		}
		c.w.waitForRelease(t)
		for _, v := range list(b["more_versions"]) {
			c.w.addVersion(t, obj(v))
		}
		c.w.addedTitle(c, t, truth(b["follow"]), truth(b["search_on_add"]))
		return created{M{"title": c.owned(t)}}
	}
}

func (w *World) waitForRelease(t *Title) {
	if t.cat != nil && t.cat.Upcoming && t.kind == "movie" {
		for _, s := range t.slots {
			s.state, s.reason = "not_out_yet", "Waits for the home release"
		}
	}
}

func (w *World) neverAdd(kind, ref, name, reason string) M {
	if kind == "artist" {
		kind = "music"
	}
	key := "tmdb"
	if kind == "music" {
		key = "mbid"
	}
	for _, m := range w.lists["never"] {
		if obj(m["ids"])[key] == ref {
			return m
		}
	}
	return w.add("never", M{"kind": kind, "ids": M{key: ref}, "name": name, "reason": reason, "created_at": iso(w.last)})
}

func (w *World) isNever(ref string) bool {
	for _, m := range w.lists["never"] {
		ids := obj(m["ids"])
		if ids["tmdb"] == ref || ids["mbid"] == ref {
			return true
		}
	}
	return false
}

func (t *Title) leftover(id int) M {
	for _, m := range t.leftovers {
		if m["file_id"] == id {
			return m
		}
	}
	return nil
}

func (t *Title) dropLeftover(id int) {
	kept := []M{}
	for _, m := range t.leftovers {
		if m["file_id"] != id {
			kept = append(kept, m)
		}
	}
	t.leftovers = kept
}

func jobs(ids []int) M { return M{"job_ids": anys(ids), "imports_again": 0} }

func init() {
	on("GET /titles", func(c *Ctx) any {
		rows, q, kind := A{}, strings.ToLower(c.q("q")), c.q("kind")
		for _, t := range c.w.titles {
			if (kind == "" || t.kind == kind || (kind == "music" && t.kind == "artist")) && (q == "" || strings.Contains(strings.ToLower(t.name()), q)) && c.kidOK(t.rating()) {
				rows = append(rows, c.gridTitle(t, c.q("brief") != ""))
			}
		}
		return M{"titles": rows}
	})
	on("GET /titles/owned", func(c *Ctx) any {
		items := A{}
		for _, t := range c.w.titles {
			state, percent := c.stateOf(t)
			row := M{"kind": t.kind, "tmdb": "", "mbid": "", "id": t.id, "state": state, "percent": percent, "genres": t.genres(c)}
			if t.cat != nil {
				row["tmdb"] = t.ref()
			} else {
				row["mbid"] = t.ref()
			}
			items = append(items, row)
		}
		return M{"items": items}
	})
	on("GET /titles/{id}", withTitle(func(c *Ctx, t *Title) any { return c.owned(t) }))
	on("PUT /titles/{id}", withTitle(func(c *Ctx, t *Title) any {
		before := t.name()
		c.w.changeTitle(t, c.body)
		return M{"title": c.owned(t), "rename_suggested": before != t.name() || c.body["season_folders"] != nil}
	}))
	on("POST /titles", addCatalog("movie"))
	on("POST /shows", addCatalog("show"))
	on("GET /titles/{id}/episodes", withTitle(func(c *Ctx, t *Title) any {
		if t.kind != "show" {
			return notFound()
		}
		return M{"episode_order": t.order, "episodes": c.episodes(t, c.qInt("season", -1), c.q("files") != "", c.q("points") != "")}
	}))
	on("GET /titles/{id}/seasons", withTitle(func(c *Ctx, t *Title) any {
		out := A{}
		for _, n := range t.seasonNumbers() {
			v := c.seasonView(t, n)
			out = append(out, M{"number": n, "aired": v["aired"], "in_library": v["in_library"], "keep_up_to_date": v["keep_up_to_date"]})
		}
		return M{"seasons": out}
	}))
	on("PUT /titles/{id}/seasons/{number}", withTitle(func(c *Ctx, t *Title) any {
		if !contains(t.seasonNumbers(), c.id("number")) {
			return notFound()
		}
		names, named := c.body["other_names"].([]any)
		if c.body["keep_up_to_date"] == nil && !named {
			return bad(400, "send keep_up_to_date or other_names")
		}
		if len(names) > 3 {
			return bad(400, "a season takes up to 3 other names")
		}
		if c.body["keep_up_to_date"] != nil {
			t.keepSeason(c.id("number"), truth(c.body["keep_up_to_date"]))
		}
		if named {
			if t.seasonNames == nil {
				t.seasonNames = map[int]A{}
			}
			t.seasonNames[c.id("number")] = names
		}
		c.w.changedTitle(t)
		return c.seasonView(t, c.id("number"))
	}))
	on("PUT /episodes/{id}", func(c *Ctx) any {
		for _, t := range c.w.titles {
			for _, s := range t.slots {
				if s.season > 0 && s.item == c.id("id") {
					for _, x := range t.slots {
						if x.item == s.item {
							x.keep = truth(c.body["keep_up_to_date"])
						}
					}
					c.w.changedTitle(t)
					return c.episodeView(t, s.item, true, false)
				}
			}
		}
		return notFound()
	})
	on("GET /titles/{id}/episode-groups", withTitle(func(c *Ctx, t *Title) any {
		total := 0
		for _, n := range t.cat.Episodes {
			total += n
		}
		return M{"chosen": t.group, "groups": A{M{"id": "g" + t.ref(), "name": "Story order", "type": 5, "seasons": len(t.cat.Episodes), "episodes": total},
			M{"id": "d" + t.ref(), "name": "Disc order", "type": 3, "seasons": len(t.cat.Episodes), "episodes": total}}}
	}))
	on("POST /titles/{id}/seasons/{number}/pack-next", withTitle(func(c *Ctx, t *Title) any {
		for _, s := range t.slots {
			if s.season == c.id("number") && s.dl != nil {
				return M{"download_id": s.dl.id, "added": t.packWindow}
			}
		}
		return bad(409, "no season pack is downloading")
	}))
	on("POST /titles/{id}/search", withTitle(func(c *Ctx, t *Title) any { return jobs(c.searchTitle(t, c.body, !truth(c.body["choose"]))) }))
	on("POST /titles/{id}/refresh", withTitle(func(c *Ctx, t *Title) any {
		return jobs([]int{c.w.refresh(t, c.auth.user)})
	}))
	on("POST /titles/refresh", func(c *Ctx) any {
		ids := []int{}
		for _, id := range ints(c.body["title_ids"]) {
			if t := c.w.title(id); t != nil {
				ids = append(ids, c.w.refresh(t, c.auth.user))
			}
		}
		return jobs(ids)
	})
	on("POST /titles/{id}/match", withTitle(func(c *Ctx, t *Title) any {
		cat, artist := matchOf(t.kind, str(c.body["id"]))
		if cat == nil && artist == nil {
			return bad(404, "nothing has that id")
		}
		if cat == t.cat && artist == t.artist {
			return bad(409, "the title is matched to it already")
		}
		ref := ""
		if cat != nil {
			ref = cat.Tmdb
		} else {
			ref = artist.MBID
		}
		if other := c.w.owned(t.kind, ref); other != nil {
			return fail{409, M{"error": other.name() + " is in the Library already", "title_id": other.id}}
		}
		for _, s := range t.slots {
			if s.dl != nil && s.dl.active() {
				return bad(409, "a download is under way")
			}
		}
		before := t.name()
		c.w.rematch(t, cat, artist)
		c.w.event(c.auth.user, "title_corrected", before+": matched to "+t.name(), t, nil, nil, nil)
		c.w.changedTitle(t)
		return M{"title": c.owned(t), "rename_suggested": true}
	}))
	on("POST /titles/{id}/move", withTitle(func(c *Ctx, t *Title) any {
		folder := integer(c.body["library_folder_id"])
		if c.w.folder(folder) == nil {
			return bad(400, "no such Library folder")
		}
		return M{"job_id": c.w.job("move_title", 4*time.Second, c.auth.user, func() M {
			if truth(c.body["apply"]) {
				t.folder, t.main().folder = folder, folder
				c.w.changedTitle(t)
			}
			return M{"moved": truth(c.body["apply"])}
		})}
	}))
	on("POST /titles/{id}/delete", withTitle(func(c *Ctx, t *Title) any {
		r := c.w.removalOf(t, c.body)
		if truth(c.body["apply"]) {
			return c.w.applyRemoval(t, r, c.auth.user)
		}
		return c.w.removePlan(t, r, false)
	}))
	on("POST /titles/delete", func(c *Ctx) any {
		plans, protected, failed := A{}, A{}, A{}
		files, subtitles, active, applied := 0, 0, 0, 0
		var bytes int64
		kept := M{}
		for _, id := range ints(c.body["ids"]) {
			t := c.w.title(id)
			if t == nil {
				failed = append(failed, M{"title_id": id, "name": "", "error": "not found"})
				continue
			}
			r := c.w.removalOf(t, M{"delete_files": c.body["delete_files"], "never_add": c.body["never_add"]})
			plan := c.w.removePlan(t, r, false)
			for _, s := range r.slots {
				if s.file != nil && !s.file.missing && r.deleteFiles && !s.file.protected {
					files++
					bytes += s.file.size
					subtitles += len(s.file.subs)
				}
			}
			for _, k := range list(plan["kept"]) {
				reason := str(obj(k)["reason"])
				kept[reason] = integer(kept[reason]) + 1
			}
			if len(list(plan["protected"])) > 0 {
				protected = append(protected, t.name())
			}
			active += integer(plan["active_downloads"])
			if truth(c.body["apply"]) {
				plan = c.w.applyRemoval(t, r, c.auth.user)
				applied++
			}
			plans = append(plans, plan)
		}
		settings := c.w.doc("/settings/files")
		return M{"plans": plans, "files": files, "subtitles": subtitles, "bytes": bytes, "kept": kept, "protected": protected, "active_downloads": active,
			"holding_days": settings["holding_days"], "delete_at_once": settings["delete_at_once"], "hands_off": c.w.handsOff(), "applied": applied, "failed": failed}
	})
	on("GET /titles/{id}/keep", withTitle(func(c *Ctx, t *Title) any { return M{"keep": t.pinned, "leaves_at": iso(t.leaves)} }))
	on("PUT /titles/{id}/keep", withTitle(func(c *Ctx, t *Title) any {
		if t.pinned = truth(c.body["keep"]); t.pinned {
			t.leaves = time.Time{}
		}
		return M{"keep": t.pinned, "leaves_at": iso(t.leaves)}
	}))
	on("PUT /titles/{id}/watched", withTitle(func(c *Ctx, t *Title) any {
		seen := c.w.watched[c.auth.user]
		if seen == nil {
			seen = map[string]bool{}
			c.w.watched[c.auth.user] = seen
		}
		mark := func(key string) {
			if truth(c.body["watched"]) {
				seen[key] = true
			} else {
				delete(seen, key)
			}
		}
		if t.kind == "movie" {
			mark("movie:" + t.ref())
		}
		for _, s := range t.slots {
			if s.season > 0 && (c.body["season"] == nil || integer(c.body["season"]) == s.season) && (c.body["episode"] == nil || integer(c.body["episode"]) == s.ep) {
				mark(fmt.Sprintf("show:%s:%d:%d", t.ref(), s.season, s.ep))
			}
		}
		return M{"saved": true}
	}))
	on("GET /my/watched", func(c *Ctx) any {
		movies, shows := A{}, M{}
		for key := range c.w.watched[c.auth.user] {
			part := strings.Split(key, ":")
			t := c.w.owned(part[0], part[1])
			if t == nil {
				continue
			}
			if part[0] == "movie" {
				movies = append(movies, t.id)
				continue
			}
			seasons, _ := shows[fmt.Sprint(t.id)].(M)
			if seasons == nil {
				seasons = M{}
				shows[fmt.Sprint(t.id)] = seasons
			}
			seasons[part[2]] = integer(seasons[part[2]]) + 1
		}
		return M{"enabled": truth(c.w.doc("/settings/watch-history")["enabled"]), "linked": true, "movies": movies, "shows": shows}
	})
	on("GET /library/watched-by-anyone", func(c *Ctx) any {
		ids, seen := A{}, map[int]bool{}
		for _, keys := range c.w.watched {
			for key := range keys {
				part := strings.Split(key, ":")
				if t := c.w.owned(part[0], part[1]); t != nil && !seen[t.id] {
					seen[t.id] = true
					ids = append(ids, t.id)
				}
			}
		}
		return M{"enabled": truth(c.w.doc("/settings/watch-history")["enabled"]), "titles": ids}
	})

	on("POST /titles/{id}/versions", withTitle(func(c *Ctx, t *Title) any {
		for _, v := range t.versions {
			if strings.EqualFold(v.label, str(c.body["label"])) {
				return bad(409, "there is a version with this name already")
			}
		}
		v := c.w.addVersion(t, c.body)
		c.w.changedTitle(t)
		for _, sc := range c.w.wantedScopes(t) {
			if len(sc.slots) > 0 && sc.slots[0].version == v {
				c.w.search(sc, 0, true)
			}
		}
		return created{c.w.versionView(t, v)}
	}))
	on("PUT /titles/{id}/versions/{vid}", withVersion(func(c *Ctx, t *Title, v *Version) any {
		c.w.changeVersion(v, c.body)
		c.w.changedTitle(t)
		return c.w.versionView(t, v)
	}))
	on("DELETE /titles/{id}/versions/{vid}", withVersion(func(c *Ctx, t *Title, v *Version) any {
		if v.main && t.nextMain(v) == nil {
			return bad(409, "the only version cannot be removed")
		}
		for _, s := range t.slots {
			if s.version == v && s.file != nil && c.q("held") != "" {
				c.w.hold(t, s, false)
			}
		}
		c.w.dropVersion(t, v)
		c.w.changedTitle(t)
		return nil
	}))
	on("POST /titles/{id}/versions/{vid}/adopt", withVersion(func(c *Ctx, t *Title, v *Version) any {
		for _, s := range t.slots {
			if s.version == v && s.file == nil {
				f := c.w.fileFor(s, qualityOf(1080, t.id), c.w.last, "")
				f.path, f.origin = str(c.body["relative_path"]), "found"
				s.setFile(f)
				c.w.changedTitle(t)
				return f.view()
			}
		}
		return bad(409, "this version has a file already")
	}))
	on("GET /titles/{id}/versions/{vid}/relink", withVersion(func(c *Ctx, t *Title, v *Version) any {
		missing := t.missingFiles(v)
		return M{"folders": A{M{"folder": c.w.folderPath(v.folder) + "/" + c.w.dirOf(t) + " (moved)", "found": missing}}, "missing": missing}
	}))
	on("POST /titles/{id}/versions/{vid}/relink", withVersion(func(c *Ctx, t *Title, v *Version) any {
		n := t.missingFiles(v)
		t.bringBack(v)
		c.w.changedTitle(t)
		return M{"folders": 1, "unreachable": 0, "missing": 0, "back": n, "found": n}
	}))
	on("POST /titles/relink/suggest", func(c *Ctx) any {
		copies, fine := A{}, 0
		for _, id := range ints(c.body["ids"]) {
			t := c.w.title(id)
			if t == nil {
				continue
			}
			for _, v := range t.versions {
				n := t.missingFiles(v)
				if n == 0 {
					fine++
					continue
				}
				folder := c.w.folderPath(v.folder) + "/" + c.w.dirOf(t)
				copies = append(copies, M{"title_id": t.id, "name": t.name(), "kind": t.kind, "version_id": v.id, "label": v.label, "folder": folder, "missing": n,
					"folders": A{M{"folder": folder + " (moved)", "found": n}}, "pick": folder + " (moved)", "why": ""})
			}
		}
		return M{"copies": copies, "fine": fine}
	})
	on("POST /titles/relink", func(c *Ctx) any {
		out := A{}
		for _, l := range list(c.body["links"]) {
			link := obj(l)
			t := c.w.title(integer(link["title_id"]))
			if t == nil || t.version(integer(link["version_id"])) == nil {
				continue
			}
			v := t.version(integer(link["version_id"]))
			n := t.missingFiles(v)
			t.bringBack(v)
			c.w.changedTitle(t)
			out = append(out, M{"title_id": t.id, "version_id": v.id, "folder": link["folder"], "name": t.name(), "found": n, "error": ""})
		}
		return M{"results": out}
	})
	on("PUT /titles/{id}/files/{fid}/choices", withFile(func(c *Ctx, t *Title, s *Slot) any {
		if v, ok := c.body["protected"].(bool); ok {
			s.file.protected = v
		}
		if v, ok := c.body["edition"].(string); ok {
			s.file.edition, s.version.edition = v, v
		}
		c.w.changedTitle(t)
		return s.file.view()
	}))
	on("POST /titles/{id}/files/{fid}/keep-and-add", withFile(func(c *Ctx, t *Title, s *Slot) any {
		s.file.protected = true
		v := c.w.addVersion(t, c.body)
		c.w.changedTitle(t)
		for _, sc := range c.w.wantedScopes(t) {
			if len(sc.slots) > 0 && sc.slots[0].version == v {
				c.w.search(sc, 0, true)
			}
		}
		return created{c.w.versionView(t, v)}
	}))
	on("GET /titles/{id}/files/{fid}/save", withFile(func(c *Ctx, t *Title, s *Slot) any {
		name := s.file.path[strings.LastIndex(s.file.path, "/")+1:]
		return c.sample(name)
	}))
	on("GET /titles/{id}/points", withTitle(func(c *Ctx, t *Title) any {
		s := c.w.slot(c.qInt("slot", 0))
		if s == nil || s.title != t || s.file == nil {
			return notFound()
		}
		traits, names := A{}, M{}
		add := func(on bool, key, name string, points int) {
			if on {
				traits, names[key] = append(traits, M{"trait": key, "points": points}), name
			}
		}
		add(s.file.q.codec == "h265", "hevc", "HEVC", 10)
		add(s.file.q.source == "web_dl", "web", "WEB-DL", 5)
		add(len(s.file.q.hdr) > 0, "hdr", "HDR", 20)
		return M{"step": stepOf(s.file.q), "good_enough_at": c.w.ruleDoc(s.version.rules)["stops_at"], "step_reached": s.state != "better_wanted",
			"points": c.w.points(s.file.q), "good_enough_points": nil, "good_enough": s.state != "better_wanted", "meets_version": true, "meets_language": true, "traits": traits, "names": names}
	}))

	on("GET /titles/{id}/releases", withTitle(func(c *Ctx, t *Title) any {
		return c.releasePage(t, c.w.scopeOf(t, 0, c.qInt("item_id", 0), c.qInt("season", 0), 0, c.qInt("album_id", 0)))
	}))
	on("GET /release-files/{id}", func(c *Ctx) any {
		r := c.w.releases[c.id("id")]
		if r == nil {
			return notFound()
		}
		return M{"files": anys(r.files), "total": len(r.files), "reason": ""}
	})
	on("POST /releases/{id}/choose", func(c *Ctx) any {
		r := c.w.releases[c.id("id")]
		if r == nil {
			return notFound()
		}
		ids := ints(c.body["slot_ids"])
		if id := integer(c.body["slot_id"]); id > 0 {
			ids = append(ids, id)
		}
		return c.chooseRelease(r, ids, truth(c.body["force"]))
	})
	on("POST /releases/{id}/turn-down", func(c *Ctx) any {
		r := c.w.releases[c.id("id")]
		if r == nil {
			return notFound()
		}
		r.state, r.turnedFor, r.passed, r.outcome = "turned_down", "by hand", false, "turned_down"
		if r.title != nil {
			c.w.event(c.auth.user, "release_turned_down", "Turned down "+r.name, r.title, nil, nil, M{"release": r.name, "release_id": r.id, "reason": "by hand"})
		}
		return c.w.releaseView(r)
	})
	on("POST /releases/check", func(c *Ctx) any {
		cat := byTmdb[fmt.Sprint(integer(c.body["tmdb"]))]
		if cat == nil {
			return notFound()
		}
		rules := integer(c.body["pick_rules_id"])
		id := c.w.job("release_check", 4*time.Second, c.auth.user, func() M { return M{} })
		t := &Title{id: -id, kind: "movie", cat: cat}
		v := &Version{id: -id, main: true, rules: rules}
		t.versions, t.slots = []*Version{v}, []*Slot{{id: -id, title: t, version: v, keep: true, state: "missing"}}
		c.w.checks[id] = t
		return jobs([]int{id})
	})
	on("GET /releases/check/{id}", func(c *Ctx) any {
		t := c.w.checks[c.id("id")]
		if t == nil {
			return notFound()
		}
		page := c.releasePage(t, c.w.scopeOf(t, t.slots[0].id, 0, 0, 0, 0))
		for _, j := range c.w.jobs {
			if j.id == c.id("id") && j.ended.IsZero() {
				page["releases"], page["total"], page["running_job_ids"] = A{}, 0, A{j.id}
			}
		}
		return page
	})
	on("GET /releases/check/{id}/files/{rid}", func(c *Ctx) any {
		if c.w.checks[c.id("id")] == nil {
			return notFound()
		}
		for _, j := range c.w.jobs {
			if j.id == c.id("id") && j.ended.IsZero() {
				return bad(410, "the check is still running")
			}
		}
		r := c.w.releases[c.id("rid")]
		if r == nil {
			return notFound()
		}
		return M{"files": anys(r.files), "total": len(r.files), "reason": ""}
	})
	on("POST /releases/check/{id}/pick", func(c *Ctx) any {
		r, t := c.w.releases[integer(c.body["release_id"])], c.w.title(integer(c.body["title_id"]))
		if r == nil || t == nil {
			return notFound()
		}
		r.title, r.slots = t, t.slots[:1]
		return c.chooseRelease(r, nil, truth(c.body["force"]))
	})
	on("GET /titles/{id}/held-better", withTitle(func(c *Ctx, t *Title) any {
		out := A{}
		for _, r := range c.w.heldReleases() {
			if r.title != t || len(r.slots) == 0 || r.slots[0].file == nil {
				continue
			}
			s := r.slots[0]
			read := s.file.q.read()
			read["group"] = s.file.group
			out = append(out, M{"release": c.w.releaseView(r), "slot_id": s.id, "slot_ids": A{s.id}, "version": s.version.label, "episode": s.label(),
				"files": A{M{"size": s.file.size, "step": stepOf(s.file.q), "points": c.w.points(s.file.q), "read": read}}})
		}
		return M{"held": out}
	}))
	on("GET /titles/{id}/search-outcome", withTitle(func(c *Ctx, t *Title) any {
		at := t.lastSearch
		if at.IsZero() {
			at = c.w.last.Add(-7 * time.Hour)
		}
		return M{"empty": false, "at": iso(at), "sources": A{}, "note": "", "refused": false}
	}))
	on("GET /titles/{id}/trailer", withTitle(func(c *Ctx, t *Title) any { return t.trailerView() }))
	on("POST /titles/{id}/trailer", withTitle(func(c *Ctx, t *Title) any {
		t.trailerSaved = "saving"
		c.w.later(5*time.Second, func() { t.trailerSaved = "saved"; c.w.changedTitle(t) })
		return t.trailerView()
	}))
	on("GET /titles/{id}/people", withTitle(func(c *Ctx, t *Title) any {
		out := A{}
		if t.cat != nil {
			for _, m := range t.cat.Cast {
				out = append(out, M{"person": M{"id": personID(m.Person), "name": people[m.Person], "profile": profile(m.Person)}, "roles": A{"actor"}, "characters": A{m.Character}})
			}
		}
		return M{"people": out}
	}))
	for _, method := range []string{"GET", "PUT", "DELETE"} {
		on(method+" /titles/{id}/follow", withTitle(func(c *Ctx, t *Title) any {
			c.setFollow(method, t.kind, t.ref())
			return M{"title_id": t.id, "following": c.w.isFollowing(c.auth.user, t.kind, t.ref())}
		}))
		for _, kind := range []string{"movie", "show"} {
			on(method+" /metadata/"+kind+"/{tmdb_id}/follow", func(c *Ctx) any {
				ref := c.path("tmdb_id")
				c.setFollow(method, kind, ref)
				id := 0
				if t := c.w.owned(kind, ref); t != nil {
					id = t.id
				}
				return M{"tmdb_id": ref, "following": c.w.isFollowing(c.auth.user, kind, ref), "title_id": id}
			})
		}
	}

	on("GET /titles/{id}/rename", withTitle(func(c *Ctx, t *Title) any {
		steps := c.w.renameSteps(t)
		return M{"plan_hash": planHash(steps), "steps": anys(steps)}
	}))
	on("POST /titles/{id}/rename", withTitle(func(c *Ctx, t *Title) any {
		return M{"job_id": c.w.applyRename(c.w.renameSteps(t), ints(c.body["file_ids"]), c.auth.user)}
	}))
	all := func(w *World, ids []int) []M {
		steps := []M{}
		for _, t := range w.titles {
			if len(ids) > 0 && !contains(ids, t.id) {
				continue
			}
			for _, step := range w.renameSteps(t) {
				if step["from"] != step["to"] {
					steps = append(steps, step)
				}
			}
		}
		return steps
	}
	on("GET /rename", func(c *Ctx) any {
		steps := all(c.w, nil)
		return M{"steps": anys(steps), "plan_hash": planHash(steps)}
	})
	on("POST /rename/preview", func(c *Ctx) any {
		steps := all(c.w, ints(c.body["title_ids"]))
		return M{"steps": anys(steps), "plan_hash": planHash(steps)}
	})
	on("POST /rename", func(c *Ctx) any {
		return M{"job_id": c.w.applyRename(all(c.w, ints(c.body["title_ids"])), nil, c.auth.user)}
	})
	on("POST /titles/{id}/rescan", withTitle(func(c *Ctx, t *Title) any {
		return M{"job_id": c.w.job("rescan_title", 3*time.Second, c.auth.user, func() M {
			for _, v := range t.versions {
				t.bringBack(v)
			}
			return M{"leftovers": len(t.leftovers)}
		})}
	}))
	on("GET /titles/{id}/leftovers", withTitle(func(c *Ctx, t *Title) any { return M{"leftovers": anys(t.leftovers), "pressings": A{}} }))
	on("POST /titles/{id}/leftovers/match", withTitle(func(c *Ctx, t *Title) any {
		results := A{}
		for _, i := range list(c.body["items"]) {
			item := obj(i)
			m := t.leftover(integer(item["file_id"]))
			if m == nil {
				results = append(results, M{"file_id": item["file_id"], "linked": false, "refused": "the file is gone"})
				continue
			}
			linked, refused := false, "no such episode"
			episodes := ints(item["episode_ids"])
			for _, s := range t.slots {
				if s.version != t.main() || !(t.kind == "movie" || contains(episodes, s.item)) {
					continue
				}
				if s.file != nil && !truth(c.body["replace"]) {
					refused = "it has a file already"
					continue
				}
				if s.file != nil {
					c.w.hold(t, s, true)
				}
				f := c.w.fileFor(s, qualityOf(integer(m["resolution"]), t.id), c.w.last, "")
				f.id, f.path, f.size, f.origin = integer(m["file_id"]), str(m["relative_path"]), int64(num(m["size"])), "found"
				s.setFile(f)
				linked, refused = true, ""
			}
			if linked {
				t.dropLeftover(integer(m["file_id"]))
				t.matched = append(t.matched, m)
			}
			results = append(results, M{"file_id": m["file_id"], "linked": linked, "refused": refused})
		}
		c.w.changedTitle(t)
		return M{"results": results}
	}))
	on("POST /titles/{id}/leftovers/unmatch", withTitle(func(c *Ctx, t *Title) any {
		n := 0
		for _, id := range ints(c.body["file_ids"]) {
			for _, m := range t.matched {
				if m["file_id"] != id {
					continue
				}
				for _, s := range t.slots {
					if s.file != nil && s.file.id == id {
						s.file, s.state = nil, "missing"
					}
				}
				t.leftovers = append(t.leftovers, m)
				n++
			}
		}
		c.w.changedTitle(t)
		return M{"unmatched": n}
	}))
	on("PUT /titles/{id}/leftovers/{fid}", withTitle(func(c *Ctx, t *Title) any {
		m := t.leftover(c.id("fid"))
		if m == nil {
			return notFound()
		}
		m["dismissed"] = truth(c.body["dismissed"])
		return M{"file_id": m["file_id"], "dismissed": m["dismissed"]}
	}))
	on("DELETE /titles/{id}/leftovers/{fid}", withTitle(func(c *Ctx, t *Title) any {
		m := t.leftover(c.id("fid"))
		if m == nil {
			return notFound()
		}
		t.dropLeftover(c.id("fid"))
		plan := c.w.removePlan(t, &removal{scope: "file"}, true)
		plan["held"] = A{M{"file_id": m["file_id"], "path": m["relative_path"], "why": "", "reason": "", "deleted": true}}
		return plan
	}))
	on("POST /titles/{id}/leftovers/{fid}/version", withTitle(func(c *Ctx, t *Title) any {
		m := t.leftover(c.id("fid"))
		if m == nil {
			return notFound()
		}
		v := c.w.addVersion(t, M{"label": c.body["label"]})
		for _, s := range t.slots {
			guess := obj(m["guess"])
			if s.version == v && (t.kind == "movie" || (s.season == integer(guess["season"]) && contains(ints(guess["episodes"]), s.ep))) {
				f := c.w.fileFor(s, qualityOf(integer(m["resolution"]), t.id), c.w.last, "")
				f.path, f.size = str(m["relative_path"]), int64(num(m["size"]))
				s.setFile(f)
			}
		}
		t.dropLeftover(c.id("fid"))
		c.w.changedTitle(t)
		return created{M{"version_id": v.id, "label": v.label, "edition": ""}}
	}))
	on("GET /jobs/{id}", func(c *Ctx) any {
		for _, j := range c.w.jobs {
			if j.id == c.id("id") {
				return j.view()
			}
		}
		return notFound()
	})
	on("GET /jobs", func(c *Ctx) any {
		out := A{}
		for i := len(c.w.jobs) - 1; i >= 0 && len(out) < c.qInt("limit", 50); i-- {
			out = append(out, c.w.jobs[i].view())
		}
		return M{"jobs": out}
	})
	on("GET /jobs/active", func(c *Ctx) any {
		out := A{}
		for _, j := range c.w.jobs {
			if j.ended.IsZero() {
				out = append(out, M{"id": j.id, "kind": j.kind, "label": jobWords(j.kind), "state": j.state, "progress": j.progress, "note": j.note,
					"queued_at": iso(j.at), "started_at": iso(j.started), "by_person": j.by > 0})
			}
		}
		return M{"jobs": out}
	})
	on("POST /search/missing", func(c *Ctx) any { return jobs(c.searchWanted(str(c.body["kind"]), false)) })
	on("POST /search/better", func(c *Ctx) any { return jobs(c.searchWanted(str(c.body["kind"]), true)) })
	on("POST /search/feed-check", func(c *Ctx) any {
		return jobs([]int{c.w.job("feed_check", 3*time.Second, c.auth.user, func() M {
			c.w.event(c.auth.user, "feed_checked", "Checked the feeds of all Sources", nil, nil, nil, M{"found": 40, "taken": 0})
			return M{"found": 40}
		})})
	})
}

func (c *Ctx) searchWanted(kind string, better bool) []int {
	ids := []int{}
	for _, t := range c.w.titles {
		if kind != "" && kind != t.kind && !(kind == "music" && t.kind == "artist") {
			continue
		}
		for _, sc := range c.w.wantedScopes(t) {
			if (sc.slots[0].state == "better_wanted") == better && len(ids) < 40 {
				ids = append(ids, c.w.search(sc, c.auth.user, true))
			}
		}
	}
	return ids
}

func jobWords(kind string) string {
	words := strings.ReplaceAll(kind, "_", " ")
	return strings.ToUpper(words[:1]) + words[1:]
}

func (j *Job) view() M {
	out := M{"ID": j.id, "State": j.state, "Progress": j.progress, "ProgressNote": j.note, "Kind": j.kind, "StartedAt": nil, "EndedAt": nil, "Result": nil, "Error": nil}
	if !j.started.IsZero() {
		out["StartedAt"] = iso(j.started)
	}
	if !j.ended.IsZero() {
		out["EndedAt"], out["Result"] = iso(j.ended), j.result
	}
	if j.errCode != "" {
		out["Error"] = M{"code": j.errCode, "message": j.errMessage}
	}
	return out
}

func (w *World) refresh(t *Title, by int) int {
	return w.job("refresh_title", 2*time.Second, by, func() M {
		t.refreshed = w.last
		w.event(by, "title_refreshed", t.name()+": details refreshed", t, nil, nil, nil)
		w.changedTitle(t)
		return M{}
	})
}

func (t *Title) missingFiles(v *Version) int {
	n := 0
	for _, s := range t.slots {
		if s.version == v && s.file != nil && s.file.missing {
			n++
		}
	}
	return n
}

func (t *Title) bringBack(v *Version) {
	for _, s := range t.slots {
		if s.version == v && s.file != nil && s.file.missing {
			s.file.missing = false
			s.state, s.reason = "in_library", ""
		}
	}
}

func (t *Title) trailerView() M {
	state, height := t.trailerSaved, 0
	if state == "" {
		state = "missing"
	}
	if state == "saved" {
		height = 1080
	}
	return M{"state": state, "height": height, "can": t.cat != nil}
}

func (c *Ctx) setFollow(method, kind, ref string) {
	switch method {
	case "PUT":
		c.w.follow(c.auth.user, kind, ref, 0)
	case "DELETE":
		c.w.unfollow(c.auth.user, kind, ref)
	}
}

func (c *Ctx) stateOf(t *Title) (string, float64) {
	have, total, downloading, percent := 0, 0, false, 0.0
	for _, s := range t.slots {
		if s.state == "not_out_yet" || !s.keep && s.file == nil {
			continue
		}
		total++
		if s.have() {
			have++
		}
		if s.dl != nil && s.dl.active() {
			downloading, percent = true, max(percent, s.dl.got*100)
		}
	}
	switch {
	case downloading:
		return "downloading", percent
	case have > 0 && have == total:
		return "in_library", 100
	case have > 0:
		return "partial", float64(have) * 100 / float64(total)
	}
	return "requested", 0
}
