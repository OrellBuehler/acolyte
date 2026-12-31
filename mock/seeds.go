package main

import (
	"fmt"
	"slices"
	"strings"
	"time"
)

const hour, dayLong = time.Hour, 24 * time.Hour

func (w *World) ago(d time.Duration, do func()) {
	now := w.last
	w.last = now.Add(-d)
	do()
	w.last = now
}

func (w *World) seedTools() {
	if cats := w.unownedOf("show", 9); len(cats) > 0 {
		cat := cats[len(cats)-1]
		w.ago(12*dayLong, func() { w.neverAdd(cat.Kind, cat.Tmdb, cat.Name, "Not for us") })
	}
	w.add("cleanup", M{"name": "Watched movies", "kind": "movie", "library_folder_id": 1, "conditions": M{"finished_by": nil, "last_watched_days": 400, "added_unwatched_days": nil,
		"asked_by": A{}}, "grace_days": 14, "never_add": false, "plex_label": false, "state": "on", "previewed_at": w.at(-6 * dayLong)})
	w.add("outside", M{"name": "Festival favourites", "kind": "trakt_list", "title_kind": "movie", "ref": "noor/festival-favourites", "library_folder_id": 1, "pick_rules_id": 1,
		"keep_up_to_date": true, "search_on_add": false, "make_requests": false, "release_gate": "released", "seasons": "all", "new_seasons": "all", "enabled": true,
		"sync_every_hours": 12, "last_synced_at": w.at(-4 * hour), "last_result": "12 titles read, 0 added", "last_error": "", "job_id": 0})
	w.add("groups", M{"name": "Movies", "priority": 1, "strategy": "most_free", "min_free_space": 50_000_000_000, "enabled": true, "library_folder_ids": A{1, 4}})
	w.add("traits", M{"name": "Harbor cut", "match": "any", "terms": A{"HARBOR", "HARBOUR"}})
	w.lists["alerts"] = []M{merge(newAlert("webhook", "House chat"), M{"id": 1, "url": "https://chat.demo/hooks/holyarrs", "moments": A{"ask_waiting", "ask_ready", "download_failed", "health"},
		"last_sent_at": w.at(-3 * hour)})}
	bridge := w.add("bridges", M{"kind": "prowlarr", "url": "http://prowlarr.demo:9696", "callback_url": "", "last_check": w.at(-20 * time.Minute), "last_error": "", "sites": 1, "sources": 1,
		"local": true, "keys": M{"sonarr": "demo-sonarr", "radarr": "demo-radarr", "lidarr": "demo-lidarr"}})
	w.lists["sources"][2]["_bridge"] = bridge["id"]
	w.add("keys", M{"_user": 1, "label": "Home dashboard", "hint": "…7Qm2", "created_at": w.at(-90 * dayLong), "last_used_at": w.at(-11 * time.Minute), "scopes": A{"read"}, "mcp_groups": A{}})
	w.add("keys", M{"_user": 2, "label": "Kitchen display", "hint": "…c9Lw", "created_at": w.at(-40 * dayLong), "last_used_at": w.at(-6 * hour), "scopes": A{"read"}, "mcp_groups": A{}})
	w.add("keys", M{"_user": 1, "label": "Demo assistant", "hint": "…f0Xa", "created_at": w.at(-21 * dayLong), "last_used_at": w.at(-2 * hour), "scopes": A{"mcp"}, "mcp_groups": A{"see", "add"}})
	for _, s := range []struct {
		user   int
		device string
		ago    time.Duration
	}{{1, "Firefox on Linux", 26 * hour}, {2, "Acolyte on iPhone", 40 * time.Minute}, {2, "Safari on Mac", 5 * dayLong}, {3, "Chrome on Windows", 5 * hour},
		{4, "Acolyte on Android", 26 * hour}, {5, "Safari on iPad", 70 * hour}} {
		w.lists["sessions"] = append(w.lists["sessions"], M{"_user": s.user, "id": fmt.Sprintf("demo-session-%d", len(w.lists["sessions"])+1), "device": s.device,
			"created_at": w.at(-s.ago - 9*dayLong), "last_used_at": w.at(-s.ago), "expires_at": w.at(month - s.ago), "current": false})
	}
	w.add("app-tokens", M{"_user": 1, "device": "Living room Apple TV", "hint": "…t9Lk", "created_at": w.at(-40 * dayLong), "last_used_at": w.at(-9 * hour), "expires_at": w.at(81 * dayLong)})
	w.add("app-tokens", M{"_user": 3, "device": "Bedroom Android TV", "hint": "…m2Rv", "created_at": w.at(-15 * dayLong), "last_used_at": w.at(-2 * dayLong), "expires_at": w.at(88 * dayLong)})
	w.newInvite(M{"role": "member", "perms": A{"ask"}, "note": "For the neighbours", "days": 7, "max_uses": 3, "max_rating": ""}, "Noor Haldane")
	used := w.newInvite(M{"role": "member", "perms": A{"ask"}, "note": "For Iris", "days": 7, "max_uses": 1, "max_rating": ""}, "Noor Haldane")
	merge(used, M{"created_at": w.at(-60 * dayLong), "expires_at": w.at(-53 * dayLong), "used_at": w.at(-58 * dayLong), "used_by": "iris", "uses": 1, "joined": A{"iris"}})
	merge(w.doc("/auth/settings"), M{"plex": M{"on": true, "join": "list", "allow": "lena.demo\nnoor.demo", "url": "", "server_id": "demo-plex-1"},
		"jellyfin": M{"on": true, "join": "nobody", "allow": "", "url": "http://jellyfin.demo:8096", "server_id": ""}, "plex_owner": M{"linked": true, "name": "noor.demo", "can_import": true}})
	w.linkAccount(w.user(1), "plex", "noor.demo")
	w.askApproval(1, "ask_for_title", bySlug["paper-moons"])
	if cats := w.unownedOf("movie", 3); len(cats) == 3 {
		w.lists["approvals"][0]["tmdb_id"], w.lists["approvals"][0]["name"], w.lists["approvals"][0]["year"] = cats[2].Tmdb, cats[2].Name, cats[2].Year
	}
	w.seedOddFiles()
	w.seedReleases()
}

func (w *World) seedOddFiles() {
	for id, age := range map[int]time.Duration{21: 2 * dayLong, 19: 4 * dayLong, 3: 6 * dayLong, 24: 8 * dayLong} {
		t := w.title(id)
		t.added = w.last.Add(-age - 3*hour)
		if t.slots[0].file != nil {
			t.slots[0].file.added = w.last.Add(-age)
		}
	}
	for id, name := range map[int]string{17: "a.hundred.small.suns.1080p.web.mkv", 19: "Kestrel Run/kestrel_run_final.mkv", 21: "Pip and the Paper Boat/pip.paper.boat.1080p.mkv"} {
		if f := w.title(id).slots[0].file; f != nil {
			f.path = name
			for _, sub := range f.subs {
				if sub["place"] == "beside" {
					sub["relative_path"] = strings.TrimSuffix(name, ".mkv") + "." + str(sub["language"]) + ".srt"
				}
			}
		}
	}
	gone := w.title(25)
	old := gone.slots[0]
	w.ago(3*dayLong, func() {
		w.hold(gone, &Slot{version: old.version, title: gone, file: w.fileFor(old, qualityOf(480, 3), w.last.Add(-90*dayLong), "")}, true)
	})
	w.ago(6*dayLong, func() {
		s := w.title(16).slots[0]
		w.hold(w.title(16), &Slot{version: s.version, title: s.title, file: w.fileFor(s, qualityOf(720, 5), w.last.Add(-200*dayLong), "")}, false)
	})
	for i, id := range []int{1, 2} {
		w.lists["attempts"] = append(w.lists["attempts"], M{"id": w.next(), "downloader_id": id, "release_id": w.next(), "slot_id": w.title(6 + i).slots[0].id, "state": "unknown",
			"release_name": releaseName(w.title(6+i), w.title(6 + i).slots[0], qualityOf(1080, i), i),
			"created_at":   w.at(-time.Duration(3+i) * hour), "updated_at": w.at(-time.Duration(3+i) * hour)})
	}
}

func (w *World) seedReleases() {
	mark := func(id int, state string, change func(r *Release)) {
		t := w.title(id)
		n := 0
		for _, r := range w.releasesFor(w.scopeOf(t, 0, 0, 0, 0, 0)) {
			if n < 2 && r.passed && r.state == "" {
				r.state = state
				change(r)
				n++
			}
		}
	}
	mark(24, "held", func(r *Release) { r.holdUntil = w.last.Add(9 * dayLong) })
	mark(2, "turned_down", func(r *Release) { r.turnedFor = "The sound is out of step" })
}

func (w *World) seedHistory() {
	seeded := w.events
	w.events = nil
	for _, t := range w.titles {
		w.ago(w.last.Sub(t.added), func() {
			w.event(1, "title_added", t.name()+": added to the Library", t, nil, nil, M{"why_added": M{"by": "hand"}})
		})
		n := 0
		for i := len(t.slots) - 1; i >= 0 && n < 3; i-- {
			s := t.slots[i]
			if !s.have() {
				continue
			}
			n++
			w.ago(w.last.Sub(s.file.added), func() {
				w.event(0, "import_done", fmt.Sprintf("%s: %s is in the Library", t.name(), qualityWords(s.file.q)), t, s, nil,
					M{"release": s.file.release, "source": pick([]string{"Harbor Index", "Lantern Usenet", "Kestrel Tracker"}, t.id), "path": s.file.path, "size": s.file.size})
			})
		}
	}
	simple := []struct {
		ago   time.Duration
		actor int
		kind  string
		text  string
		title int
		data  M
	}{
		{2 * hour, 0, "health_broken", "Kestrel Tracker does not answer", 0, M{"message": "Kestrel Tracker does not answer", "subject": "Kestrel Tracker", "state": "broken"}},
		{100 * time.Minute, 0, "health_recovered", "Kestrel Tracker answers again", 0, M{"message": "Kestrel Tracker answers again", "subject": "Kestrel Tracker", "state": "ok"}},
		{20 * time.Minute, 0, "feed_checked", "Checked the feeds of 3 Sources", 0, M{"sources": 3, "found": 100}},
		{3 * hour, 0, "search_done", "Night Shift Diaries: 14 Releases found, none good enough", 12, M{"found": 14}},
		{3 * dayLong, 0, "file_replaced", "Gold Plated Alibi: a better copy replaced the old one", 25, nil},
		{5 * hour, 0, "media_server_told", "Told Harbor Plex about Harbor Lights", 1, M{"server": "Harbor Plex"}},
		{7 * hour, 0, "subtitle_fetched", "German subtitle saved for Harbor Lights", 1, M{"language": "de", "site": "OpenSubtitles.com", "score": 94}},
		{30 * hour, 1, "settings_changed", "Quality settings changed", 0, nil},
		{31 * hour, 1, "api_key_created", "API key Home dashboard made", 0, nil},
		{2 * dayLong, 2, "signed_in", "Lena Moreau signed in", 0, nil},
		{2*dayLong + hour, 0, "library_scanned", "Movies checked: 20 titles, 1 file missing", 0, M{"titles": 20, "missing": 1}},
		{4 * dayLong, 1, "renamed", "Orbit Nine: 1 file renamed", 4, M{"files": 1}},
		{9 * dayLong, 0, "holding_cleaned", "2 old files left the holding folder", 0, M{"files": 2}},
		{12 * dayLong, 0, "gate_opened", "Wild Meridian: released, searching now", 20, nil},
	}
	for _, e := range simple {
		w.ago(e.ago, func() { w.event(e.actor, e.kind, e.text, w.title(e.title), nil, nil, e.data) })
	}
	w.events = append(w.events, seeded...)
	slices.SortStableFunc(w.events, func(a, b M) int { return strings.Compare(str(a["At"]), str(b["At"])) })
	for i, e := range w.events {
		e["ID"] = i + 1
	}
	for i, kind := range []string{"library_scan", "feed_check", "refresh_title", "sync_outside_list", "search_subtitles", "backup"} {
		at := w.last.Add(-time.Duration(i*47+12) * time.Minute)
		w.jobs = append([]*Job{{id: w.next(), kind: kind, state: "done", progress: 1, at: at, started: at, ended: at.Add(9 * time.Second), result: M{}}}, w.jobs...)
	}
	for row, n := range map[string][3]int{"trending": {184, 31, 6}, "popular_movies": {151, 24, 4}, "for_you": {143, 38, 9}, "because_you_watched": {96, 22, 5}, "new_on_services": {88, 12, 2},
		"genre": {74, 9, 1}} {
		w.count(row, "shown", n[0])
		w.count(row, "open", n[1])
		w.count(row, "ask", n[2])
	}
}
