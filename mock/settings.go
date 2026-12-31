package main

import (
	"archive/zip"
	"bytes"
	"encoding/json"
	"fmt"
	"regexp"
	"sort"
	"strings"
	"time"
)

func offline(url any) bool { return strings.Contains(str(url), "offline") }

func same(path string) {
	on("GET "+path, func(c *Ctx) any { return c.w.doc(path) })
	on("PUT "+path, func(c *Ctx) any { return merge(c.w.doc(path), c.body) })
}

func (w *World) ruleDoc(id int) M {
	if r := w.find("rules", "id", id); r != nil {
		return r
	}
	return w.lists["rules"][0]
}

func (w *World) ruleUse(id int) M {
	use := M{"versions": 0, "library_folders": 0, "outside_lists": 0, "wishlist": 0, "title_defaults": 0}
	for _, t := range w.titles {
		for _, v := range t.versions {
			if v.rules == id {
				use["versions"] = use["versions"].(int) + 1
			}
		}
	}
	for key, name := range map[string]string{"library_folders": "folders", "outside_lists": "outside"} {
		for _, m := range w.lists[name] {
			if integer(m["default_pick_rules_id"]) == id || integer(m["pick_rules_id"]) == id {
				use[key] = use[key].(int) + 1
			}
		}
	}
	return use
}

func (w *World) ruleRow(r M) M {
	return M{"id": r["id"], "name": r["name"], "kinds": r["kinds"], "preset": r["preset"], "in_use": w.ruleUse(integer(r["id"]))["versions"], "allowed": r["allowed"], "stops_at": r["stops_at"],
		"steps_edited": truth(r["steps_edited"])}
}

func (w *World) ruleDetail(r M) M {
	return M{"id": r["id"], "name": r["name"], "kinds": r["kinds"], "preset": r["preset"], "revision": r["revision"], "body": r["body"], "in_use": w.ruleUse(integer(r["id"]))}
}

func readRule(r M) M {
	allowed := A{}
	for _, s := range list(obj(r["body"])["steps"]) {
		if m := obj(s); truth(m["allowed"]) {
			allowed = append(allowed, m["quality"])
		}
	}
	r["allowed"], r["stops_at"] = allowed, str(obj(r["body"])["good_enough_at"])
	return r
}

func (c *Ctx) saveRule(r M) any {
	name := strings.TrimSpace(str(c.body["name"]))
	if name == "" {
		return fail{400, M{"error": "a name is needed", "field": "name"}}
	}
	for _, other := range c.w.lists["rules"] {
		if other["id"] != r["id"] && strings.EqualFold(str(other["name"]), name) {
			return fail{409, M{"error": "this name is taken", "field": "name"}}
		}
	}
	r["name"], r["kinds"], r["body"] = name, c.body["kinds"], c.body["body"]
	r["revision"] = integer(r["revision"]) + 1
	return readRule(r)
}

func (c *Ctx) traitView(t M) M {
	return merge(M{"source": "", "specs": A{}, "app": "", "key": fmt.Sprintf("own:%v", t["id"])}, t)
}

var (
	nameYear    = regexp.MustCompile(`\b(19|20)\d\d\b`)
	nameEpisode = regexp.MustCompile(`(?i)\bS(\d{1,2})(?:E(\d{1,3}))?\b`)
	nameRes     = regexp.MustCompile(`(?i)\b(2160|1080|720|480)p\b`)
)

func readName(name string) (string, int, int, int, string, Quality) {
	clean := strings.NewReplacer(".", " ", "_", " ").Replace(name)
	q := Quality{res: 1080, source: "web_dl", codec: "h264", hdr: []string{}, audio: "DDP", channels: "5.1"}
	cut, year, season, episode, group := len(clean), 0, 0, 0, ""
	if m := nameYear.FindStringIndex(clean); m != nil && m[0] > 0 {
		cut, year = m[0], integer(clean[m[0]:m[1]])
	}
	if m := nameEpisode.FindStringSubmatchIndex(clean); m != nil {
		cut, season = min(cut, m[0]), integer(clean[m[2]:m[3]])
		if m[4] > 0 {
			episode = integer(clean[m[4]:m[5]])
		}
	}
	if m := nameRes.FindStringSubmatchIndex(clean); m != nil {
		cut, q.res = min(cut, m[0]), integer(clean[m[2]:m[3]])
	}
	low := strings.ToLower(clean)
	for word, source := range map[string]string{"bluray": "bluray", "webrip": "web_rip", "hdtv": "tv", " ts ": "telesync", "cam": "cam"} {
		if strings.Contains(low, word) {
			q.source = source
		}
	}
	if strings.Contains(low, "remux") {
		q.source = "remux"
	}
	if strings.Contains(low, "265") || strings.Contains(low, "hevc") {
		q.codec = "h265"
	}
	if strings.Contains(low, "hdr") {
		q.hdr = append(q.hdr, "hdr10")
	}
	if strings.Contains(low, " dv ") {
		q.hdr = append([]string{"dv"}, q.hdr...)
	}
	if strings.Contains(low, "atmos") {
		q.audio, q.channels = "TrueHD Atmos", "7.1"
	}
	if i := strings.LastIndex(name, "-"); i > 0 && !strings.ContainsAny(name[i:], " .") {
		group = name[i+1:]
	}
	return strings.TrimSpace(clean[:cut]), year, season, episode, group, q
}

func (c *Ctx) nameCheck() any {
	name := strings.TrimSpace(str(c.body["name"]))
	if name == "" {
		return fail{400, M{"error": "a name is needed", "field": "name"}}
	}
	title, year, season, episode, group, q := readName(name)
	read := q.read()
	read["group"] = group
	parsed := M{"title": M{"value": title}, "year": nil, "group": nil, "edition": A{}, "flags": A{}, "show": nil}
	if year > 0 {
		parsed["year"] = M{"value": year}
	}
	if group != "" {
		parsed["group"] = M{"value": group}
	}
	if season > 0 {
		episodes := A{}
		if episode > 0 {
			episodes = append(episodes, episode)
		}
		parsed["show"] = M{"seasons": A{season}, "episodes": episodes, "air_date": "", "absolute": A{}, "special": false}
	}
	size := int64(num(c.body["size"]))
	if size == 0 {
		size = 6_000_000_000
	}
	copies := A{}
	var found any
	plain := func(s string) string {
		return strings.ToLower(strings.NewReplacer("'", "", "&", "and", ",", "", ":", "").Replace(s))
	}
	for _, t := range c.w.titles {
		if plain(t.name()) != plain(title) || t.kind == "artist" {
			continue
		}
		found = M{"id": t.id, "name": t.name(), "kind": t.kind, "year": t.year(), "sure": year == 0 || year == t.year() || t.kind == "show", "detail": ""}
		for _, v := range t.versions {
			r := &Release{title: t, name: name, group: group, size: size, q: q, protocol: "torrent"}
			c.w.judge(r, v)
			has, words := false, ""
			for _, s := range t.slots {
				if s.version == v && s.season == season && (episode == 0 || s.ep == episode) {
					has, words = has || s.file != nil, s.label()
				}
			}
			outcome := "chosen"
			switch {
			case r.outcome != "":
				outcome = r.outcome
			case has:
				outcome = "passed_over"
			}
			rule := c.w.ruleDoc(v.rules)
			copies = append(copies, M{"version": v.label, "pick_rules": rule["name"], "episodes": words, "album": "", "outcome": outcome, "passed": r.passed, "points": r.points, "step": stepOf(q),
				"good_enough": stepOf(q) == rule["stops_at"], "has_file": has, "reasons": anys(r.reasons)})
		}
	}
	if found == nil {
		rule := c.w.ruleDoc(max(1, integer(c.body["pick_rules_id"])))
		r := &Release{name: name, group: group, size: size, q: q}
		c.w.judge(r, &Version{rules: integer(rule["id"])})
		outcome := "chosen"
		if r.outcome != "" {
			outcome = r.outcome
		}
		copies = append(copies, M{"version": "", "pick_rules": rule["name"], "episodes": "", "album": "", "outcome": outcome, "passed": r.passed, "points": r.points, "step": stepOf(q),
			"good_enough": stepOf(q) == rule["stops_at"], "has_file": false, "reasons": anys(r.reasons)})
	}
	return M{"name": name, "parsed": parsed, "read": read, "title": found, "copies": copies, "note": ""}
}

var sharedProfiles = []struct {
	id, app, name, about string
	min, good, upgrade   int
	traits               []string
}{
	{"demo-web", "radarr", "HD WEB (sample)", "Streaming copies in 1080p, small files first.", 0, 1500, 1, []string{"hevc", "web_source"}},
	{"demo-remux", "radarr", "Remux and WEB 4K (sample)", "The best picture there is, needs a lot of space.", 0, 10000, 1, []string{"hdr10", "dv", "atmos"}},
	{"demo-show", "sonarr", "WEB 1080p for shows (sample)", "Streaming copies for shows.", 0, 1200, 1, []string{"hevc", "web_source"}},
}

func (c *Ctx) applyShared(r M) any {
	for _, p := range sharedProfiles {
		if p.id != c.body["profile_id"] {
			continue
		}
		body, scored := obj(r["body"]), A{}
		traits := list(body["traits"])
		for i, key := range p.traits {
			traits = append(traits, M{"trait": key, "points": 100 * (i + 1)})
			scored = append(scored, M{"key": key, "name": strings.ToUpper(strings.ReplaceAll(key, "_", " ")), "points": 100 * (i + 1)})
		}
		body["traits"], body["good_enough_points"] = traits, p.good
		r["revision"] = integer(r["revision"]) + 1
		return M{"pick_rules": c.w.ruleDetail(r), "added": len(p.traits), "updated": 0, "scored": scored, "skipped": A{M{"name": "Sample trait", "kinds": A{"language"}, "reason": "not needed here"}}}
	}
	return bad(404, "no such profile")
}

func downloaderHealth(m M) M {
	switch {
	case truth(m["_paused"]):
		return M{"state": "paused", "label": "Paused", "text": "", "cause": ""}
	case offline(m["url"]):
		return M{"state": "not_answering", "label": "Not answering", "text": "The address does not answer", "cause": "refused"}
	}
	return M{"state": "working", "label": "Working", "text": "", "cause": ""}
}

func (c *Ctx) downloaderView(m M) M {
	n := 0
	for _, d := range c.w.downloads {
		if d.client == integer(m["id"]) && d.active() && !d.outside {
			n++
		}
	}
	return merge(public(m), M{"health": downloaderHealth(m), "checked_at": c.w.at(-40 * time.Second), "active_downloads": n})
}

func (c *Ctx) saveDownloader(m M) M {
	c.apply(m, "name", "kind", "url", "username", "category", "category_movies", "category_shows", "category_music", "priority", "path_map", "allow_local_network", "writable", "clear_finished", "tags",
		"after_seeding", "category_after_import", "category_after_replace", "own_only")
	if s := str(c.body["secret"]); s != "" {
		m["secret"] = "••••"
	}
	if truth(c.body["clear_secret"]) {
		m["secret"] = ""
	}
	m["protocol"] = "torrent"
	if m["kind"] == "sabnzbd" || m["kind"] == "nzbget" {
		m["protocol"] = "usenet"
	}
	return c.downloaderView(m)
}

func newDownloader(kind, name, url string) M {
	return M{"name": name, "kind": kind, "protocol": "torrent", "url": url, "username": "demo", "secret": "••••", "writable": true, "writable_locked": false, "category": "holyarrs",
		"category_movies": "movies", "category_shows": "shows", "category_music": "music", "priority": 1, "path_map": A{}, "allow_local_network": true, "clear_finished": false,
		"after_seeding": M{"remove": false, "ratio": nil, "minutes": nil, "delete_files": false}, "category_after_import": "", "category_after_replace": "", "own_only": false, "tags": A{},
		"_down": 0, "_up": 0, "_slow": false, "_paused": false}
}

var clientVersions = map[string]string{"qbittorrent": "v5.1.2 (simulated)", "sabnzbd": "4.5.3 (simulated)", "nzbget": "25.2 (simulated)", "deluge": "2.2.0 (simulated)",
	"transmission": "4.0.6 (simulated)", "rtorrent": "0.15.5 (simulated)", "aria2": "1.37.0 (simulated)"}

func sourceHealth(m M) M {
	switch {
	case m["state"] == "disabled" || m["state"] == "paused":
		return M{"state": "disabled", "text": "Paused by you", "until": "", "reason": "", "block": "", "cause": ""}
	case offline(m["url"]):
		return M{"state": "unreachable", "text": "The address does not answer", "until": "", "reason": "down", "block": "", "cause": "refused"}
	}
	return M{"state": "working", "text": "", "until": "", "reason": "", "block": "", "cause": ""}
}

func (c *Ctx) sourceView(m M) M {
	seed := hash(m["name"])
	return merge(public(m), M{"health": sourceHealth(m), "summary": M{"last_success": c.w.at(-4 * time.Minute), "last_failure": nil, "calls_24h": 180 + seed%90, "failures_24h": seed % 3,
		"avg_ms_24h": 240 + seed%400, "last_result": c.w.at(-4 * time.Minute), "last_grab": c.w.at(-3 * time.Hour), "grabs_30d": 14 + seed%30}})
}

func (c *Ctx) saveSource(m M) M {
	c.apply(m, "name", "format", "site", "site_user", "site_login", "site_agent", "protocol", "url", "use_for", "only_if_empty", "kinds", "min_seeders", "priority", "limits", "allow_local_network", "proxy", "tags",
		"multi_languages", "no_language_languages", "downloader_id")
	if key := str(c.body["api_key"]); key != "" {
		m["api_key"] = masked(key)
	}
	if secret := str(c.body["site_secret"]); secret != "" {
		m["site_secret"] = masked(secret)
	}
	delete(m, "_signed_in")
	return c.sourceView(m)
}

func newSource(name, protocol, format, url string) M {
	seeders := any(1)
	if protocol == "usenet" {
		seeders = nil
	}
	return M{"name": name, "protocol": protocol, "format": format, "site": "", "site_user": "", "site_login": "", "site_agent": "", "site_secret": "", "only_if_empty": false, "url": url, "api_key": "…demo",
		"use_for": M{"feed": true, "auto_search": true, "hand_search": true}, "kinds": A{"movie", "tv", "music"}, "categories": M{"movie": A{2000}, "tv": A{5000}, "music": A{3000}}, "min_seeders": seeders,
		"limits": M{"searches_per_window": 100, "grabs_per_window": 25, "window_seconds": 3600, "gap_ms": 500, "timeout_ms": 30000, "seed_goal": nil}, "priority": 25, "state": "enabled",
		"allow_local_network": false, "proxy": "", "proxy_password": "", "proxy_allow_local_network": false, "tags": A{}, "multi_languages": A{}, "no_language_languages": A{}, "downloader_id": 0}
}

var builtInSites = A{
	M{"id": "harborshelf", "name": "Harbor Shelf", "url": "https://harborshelf.demo", "private": false, "sign_in": "", "kinds": A{"movie", "tv"}, "gap_ms": 2000, "per_hour": 100, "timeout_ms": 30000},
	M{"id": "kestrelclub", "name": "Kestrel Club", "url": "https://kestrelclub.demo", "private": true, "sign_in": "key", "key_name": "API key", "key_where": "Your profile, under Security",
		"kinds": A{"movie", "tv"}, "gap_ms": 2500, "per_hour": 100, "timeout_ms": 30000},
	M{"id": "lanternhall", "name": "Lantern Hall", "url": "https://lanternhall.demo", "private": true, "sign_in": "password", "user": "User name", "kinds": A{"movie", "tv", "music"}, "gap_ms": 3000,
		"per_hour": 60, "timeout_ms": 30000},
}

func signsIn(site any) bool {
	for _, s := range builtInSites {
		if obj(s)["id"] == site {
			return obj(s)["sign_in"] == "password"
		}
	}
	return false
}

func (c *Ctx) sourceSignIn(m M) M {
	if signsIn(m["site"]) && !truth(m["_signed_in"]) {
		if str(obj(c.body["sign_in"])["code"]) != "000000" {
			return M{"ok": false, "ms": 210, "text": "The site asks for a two-step code (000000 in this simulation)", "health": sourceHealth(M{"url": m["url"]}), "cause": "", "items": 0,
				"sign_in": M{"step": token(6), "picture": "", "code": true}}
		}
		m["_signed_in"] = true
	}
	return c.sourceTest(m)
}

func (c *Ctx) sourceTest(m M) M {
	if offline(m["url"]) {
		return M{"ok": false, "ms": 0, "text": "The address does not answer", "health": sourceHealth(m), "cause": "refused", "items": 0}
	}
	return M{"ok": true, "ms": 180 + hash(m["name"])%300, "text": "Answered with 100 simulated items", "health": sourceHealth(M{"url": m["url"]}), "cause": "", "items": 100}
}

func newServerLink(name, kind, url string) M {
	return M{"name": name, "kind": kind, "url": url, "token": "••••", "enabled": true, "on_import": true, "on_rename": true, "on_delete": true, "path_from": "", "path_to": "",
		"extra_path_mappings": A{}, "allow_local_network": true, "web_url": "", "plain_password": false, "last_ok_at": "", "last_error": ""}
}

func (c *Ctx) serverView(m M) M {
	out := public(m)
	if offline(m["url"]) {
		out["last_error"] = "The address does not answer"
	} else {
		out["last_ok_at"] = c.w.at(-6 * time.Minute)
	}
	return out
}

func newSubtitleSite(kind, name, url string, priority int) M {
	return M{"name": name, "kind": kind, "url": url, "state": "enabled", "pause_reason": nil, "paused_until": nil, "failures": 0, "limits": M{"gap_ms": 1000, "per_window": 40, "window_seconds": 10,
		"downloads_per_day": 100}, "downloads_today": 7, "downloads_reset_at": nil, "allow_local_network": false, "priority": priority, "machine_made": false, "has_account": true}
}

func siteView(m M) M {
	out := public(m)
	out["ID"] = m["id"]
	delete(out, "id")
	return out
}

func (c *Ctx) saveSite(m M) M {
	c.apply(m, "name", "kind", "url", "limits", "allow_local_network", "priority", "machine_made")
	if on, ok := c.body["enabled"].(bool); ok {
		m["state"] = map[bool]string{true: "enabled", false: "disabled"}[on]
	}
	if str(c.body["api_key"]) != "" || str(c.body["username"]) != "" {
		m["has_account"] = true
	}
	return siteView(m)
}

var alertFields = []string{"name", "kind", "enabled", "moments", "url", "smtp_host", "smtp_port", "smtp_security", "smtp_from", "smtp_user", "staff_to", "allow_local_network", "chat_id", "thread_id",
	"server_url", "topic"}

func newAlert(kind, name string) M {
	return M{"name": name, "kind": kind, "enabled": true, "moments": A{}, "url": "", "smtp_host": "", "smtp_port": 0, "smtp_security": "", "smtp_from": "", "smtp_user": "", "smtp_pass": "", "staff_to": "",
		"secret": "", "webhook_auth": "", "bot_token": "", "chat_id": "", "thread_id": "", "server_url": "", "topic": "", "user_key": "", "app_token": "", "allow_local_network": false, "last_sent_at": "",
		"last_error": ""}
}

func (c *Ctx) saveAlert(m M) M {
	c.apply(m, alertFields...)
	for _, key := range []string{"smtp_pass", "secret", "webhook_auth", "bot_token", "user_key", "app_token"} {
		if str(c.body[key]) != "" {
			m[key] = "••••"
		}
	}
	if truth(c.body["clear_app_token"]) {
		m["app_token"] = ""
	}
	return public(m)
}

func (w *World) stage(key string) M {
	for _, s := range list(w.doc("/health/states")["states"]) {
		if m := obj(s); m["key"] == key {
			return m
		}
	}
	return nil
}

func (w *World) part(name string) M {
	for _, p := range list(w.doc("/parts")["parts"]) {
		if m := obj(p); m["part"] == name {
			return m
		}
	}
	return nil
}

func (c *Ctx) states() M {
	d := c.w.doc("/health/states")
	rows := append(A{}, list(d["states"])...)
	link := func(kind string, m M, broken bool) {
		state, reason := "running", ""
		if broken {
			state, reason = "failed", "The address does not answer"
		}
		rows = append(rows, M{"key": fmt.Sprintf("%s:%v", kind, m["id"]), "kind": "link", "name": m["name"], "state": state, "reason": reason, "since": iso(c.w.born), "stuck": false, "restarts": 0,
			"every_s": 0, "last_pass": "", "next_pass": "", "part": ""})
	}
	for kind, name := range map[string]string{"downloader": "downloaders", "source": "sources", "media_server": "servers", "subtitle_site": "sites"} {
		for _, m := range c.w.lists[name] {
			link(kind, m, offline(m["url"]))
		}
	}
	sort.SliceStable(rows, func(i, j int) bool { return str(obj(rows[i])["key"]) < str(obj(rows[j])["key"]) })
	return M{"safe_mode": truth(c.w.doc("/parts")["safe_mode"]), "states": rows}
}

func (c *Ctx) used(text string) {
	c.w.event(c.auth.user, "control_used", text, nil, nil, nil, nil)
	c.w.tell("health", M{"changed": true})
}

func (c *Ctx) confirmed(word, text string) any {
	if str(c.body["confirm"]) == word {
		return nil
	}
	return M{"confirm": word, "expires_in_s": 60, "text": text, "still_running": 0}
}

func done(text string) M {
	return M{"confirm": "", "expires_in_s": 0, "text": text, "still_running": 0}
}

func (c *Ctx) checks() M {
	rows, worst := A{}, "ok"
	id := 0
	add := func(key, kind, subject, state, message string) {
		id++
		if state == "error" || (state == "warning" && worst == "ok") {
			worst = state
		}
		rows = append(rows, M{"id": id, "key": key, "kind": kind, "subject": subject, "state": state, "confirmed": state, "message": message, "since": iso(c.w.born.Add(-70 * time.Hour)),
			"checked_at": iso(c.w.checked)})
	}
	for _, m := range c.w.lists["sources"] {
		if offline(m["url"]) {
			add(fmt.Sprintf("source:%v", m["id"]), "source", str(m["name"]), "error", "The address does not answer")
		} else {
			add(fmt.Sprintf("source:%v", m["id"]), "source", str(m["name"]), "ok", "")
		}
	}
	for _, m := range c.w.lists["downloaders"] {
		if offline(m["url"]) {
			add(fmt.Sprintf("downloader:%v", m["id"]), "downloader", str(m["name"]), "error", "The address does not answer")
		} else {
			add(fmt.Sprintf("downloader:%v", m["id"]), "downloader", str(m["name"]), "ok", "")
		}
	}
	for _, m := range c.w.lists["folders"] {
		add(fmt.Sprintf("library_folder:%v", m["id"]), "library_folder", str(m["path"]), "ok", "")
	}
	stuck := 0
	for _, d := range c.w.downloads {
		if d.phase == "stalled" {
			stuck++
		}
	}
	add("backups", "backups", "Backups", "ok", "")
	if stuck > 0 {
		add("waiting_downloads", "waiting_downloads", "Downloads", "warning", fmt.Sprintf("%d download is stalled", stuck))
	} else {
		add("waiting_downloads", "waiting_downloads", "Downloads", "ok", "")
	}
	add("config_disk", "config_disk", "Config folder", "ok", "")
	add("trailers", "trailers", "Trailer reader", "ok", "")
	add("update", "update", "HolyArrs "+version, "ok", "")
	return M{"checks": rows, "worst": worst, "sync": A{}}
}

func (c *Ctx) logLines() []M {
	lines := []struct {
		ago         time.Duration
		level, text string
	}{
		{20 * time.Second, "info", "downloads: read 2 Downloaders"},
		{4 * time.Minute, "info", "sources: feed check read 200 items from 3 Sources"},
		{9 * time.Minute, "warning", "downloads: Copper.Canyon.2023.1080p.WEB-DL has no one sharing it"},
		{26 * time.Minute, "info", "jobs: refresh_shows done in 2.1 s"},
		{52 * time.Minute, "error", "downloads: The.Weight.of.Rain.2022.1080p.BluRay: repair failed, too many articles are missing"},
		{70 * time.Minute, "info", "imports: placed Harbor Lights by hardlink"},
		{2 * time.Hour, "info", "health: 14 checks, 1 not ok"},
		{3 * time.Hour, "info", "backup: made a scheduled backup"},
		{5 * time.Hour, "warning", "subtitles: OpenSubtitles.com asked to slow down"},
		{9 * time.Hour, "info", "holyarrs " + version + " (simulated): config /config, listening on 0.0.0.0:6262"},
	}
	out := []M{}
	for i := 0; i < 6; i++ {
		for _, l := range lines {
			at := iso(c.w.last.Add(-l.ago - time.Duration(i)*11*time.Hour))
			level := c.q("level")
			if (level == "" || level == l.level) && matchesOrEmpty(l.text, c.q("q")) && (c.q("from") == "" || at >= c.q("from")) && (c.q("to") == "" || at[:min(len(at), len(c.q("to")))] <= c.q("to")) {
				out = append(out, M{"at": at, "level": l.level, "text": l.text})
			}
		}
	}
	return out
}

func matchesOrEmpty(text, words string) bool { return words == "" || matches(text, words) }

func zipped(name, text string) []byte {
	var b bytes.Buffer
	z := zip.NewWriter(&b)
	f, err := z.Create(name)
	must(err)
	f.Write([]byte(text))
	must(z.Close())
	return b.Bytes()
}

func (c *Ctx) schedule(kind string) M {
	for _, s := range list(c.w.doc("/schedules")["schedules"]) {
		if m := obj(s); m["kind"] == kind {
			return m
		}
	}
	return nil
}

func (c *Ctx) install() M { return c.w.doc("/app/update/install") }

func (w *World) seedSettings() {
	for _, r := range list(w.doc("/pick-rules")["pick_rules"]) {
		id := integer(obj(r)["id"])
		w.lists["rules"] = append(w.lists["rules"], readRule(merge(M{}, w.doc(fmt.Sprintf("/pick-rules/%d", id)))))
		w.lists["rules"][len(w.lists["rules"])-1]["id"] = id
	}
	w.checked = w.last.Add(-2 * time.Minute)
	backup := func(ago time.Duration, kind string) M {
		at := w.last.Add(-ago)
		return M{"name": fmt.Sprintf("holyarrs-backup-%s-%s.zip", kind, at.Format("20060102T150405Z")), "kind": kind, "created_at": iso(at), "size": 4_180_000 + hash(kind, ago)%90_000, "detail": "",
			"from_version": "", "to_version": ""}
	}
	if w.empty {
		return
	}
	w.newFolder("/media/movies", "movie", "Movies")["id"] = 1
	w.newFolder("/media/shows", "show", "TV shows")["id"] = 2
	w.newFolder("/media/music", "music", "Music")["id"] = 3
	w.newFolder("/media/movies-4k", "movie", "Movies in 4K")["id"] = 4
	w.lists["folders"][3]["default_pick_rules_id"] = 2
	torrents := newDownloader("qbittorrent", "Harbor qBittorrent", "http://qbittorrent.demo:8080")
	news := newDownloader("sabnzbd", "Harbor SABnzbd", "http://sabnzbd.demo:8080")
	torrents["id"], news["id"], news["protocol"], news["username"] = 1, 2, "usenet", ""
	w.lists["downloaders"] = []M{torrents, news}
	w.lists["sources"] = []M{newSource("Harbor Index", "torrent", "torznab", "http://index.demo/api"), newSource("Lantern Usenet", "usenet", "newznab", "https://lantern.demo/api"),
		newSource("Kestrel Tracker", "torrent", "torznab", "https://kestrel.demo/api")}
	for i, s := range w.lists["sources"] {
		s["id"] = i + 1
	}
	w.lists["servers"] = []M{newServerLink("Harbor Plex", "plex", "http://plex.demo:32400"), newServerLink("Living Room Jellyfin", "jellyfin", "http://jellyfin.demo:8096")}
	w.lists["sites"] = []M{newSubtitleSite("opensubtitles", "OpenSubtitles.com", "https://api.opensubtitles.com/api/v1", 1), newSubtitleSite("subdl", "subdl", "https://api.subdl.com/api/v1", 2)}
	for _, name := range []string{"servers", "sites"} {
		for i, s := range w.lists[name] {
			s["id"] = i + 1
		}
	}
	merge(w.doc("/backups"), M{"backups": A{backup(3*time.Hour, "scheduled"), backup(27*time.Hour, "scheduled"), backup(9*24*time.Hour, "manual")}})
	merge(w.doc("/settings/watch-history"), M{"enabled": true})
	merge(w.doc("/settings/subtitles"), M{"languages": A{wantSubtitle("en"), wantSubtitle("de")}})
	merge(w.doc("/settings/asks"), M{"streaming_region": "CH", "streaming_services": A{901}, "plex_friends": true, "plex_watchlists": true, "library_folder_id": 1, "pick_rules_id": 1,
		"show_library_folder_id": 2, "show_pick_rules_id": 1, "music_library_folder_id": 3, "music_pick_rules_id": 3, "four_k_library_folder_id": 4, "four_k_pick_rules_id": 2,
		"show_four_k_library_folder_id": 2, "show_four_k_pick_rules_id": 2})
	defaults := w.doc("/settings/title-defaults")
	merge(obj(defaults["movie"]), M{"library_folder_id": 1, "pick_rules_id": 1})
	merge(obj(defaults["show"]), M{"library_folder_id": 2, "pick_rules_id": 1, "search_on_add": true})
	storage := w.doc("/storage")
	for i, p := range list(storage["parts"]) {
		m := obj(p)
		m["bytes"], m["items"] = []int64{46_000_000, 12_400_000, 1_930_000_000, 88_000_000, 12_540_000, 214_000_000}[i%6], 40+i*137
	}
	storage["reclaimable"], storage["disk_free"] = 31_000_000, 62_130_663_424
	merge(w.doc("/app/update"), M{"problem": "", "newer": false, "latest": version})
}

func init() {
	for _, path := range []string{"files", "search", "asks", "music", "shows", "title-defaults", "release-gate", "proxy", "ui", "alerts", "health", "watch-history", "plex-labels", "default-tracks",
		"side-files", "subtitles", "downloaders"} {
		same("/settings/" + path)
	}
	on("GET /settings/url-base", func(c *Ctx) any { return c.w.doc("/settings/url-base") })
	on("PUT /settings/url-base", func(c *Ctx) any {
		d := c.w.doc("/settings/url-base")
		d["saved"] = strings.TrimSuffix(str(c.body["url_base"]), "/")
		d["restart_needed"] = d["saved"] != d["in_use"]
		return d
	})
	on("POST /settings/plex-labels/run", func(c *Ctx) any {
		c.w.job("plex_labels", 3*time.Second, c.auth.user, nil)
		return M{"started": true}
	})
	on("POST /settings/music/apply", func(c *Ctx) any {
		n := 0
		picked := ints(c.body["title_ids"])
		for _, t := range c.w.titles {
			if t.kind == "artist" && (len(picked) == 0 || contains(picked, t.id)) {
				n++
			}
		}
		return M{"artists": n}
	})
	on("GET /settings/metadata", func(c *Ctx) any { return c.w.doc("/settings/metadata") })
	on("PUT /settings/metadata", func(c *Ctx) any {
		d := c.w.doc("/settings/metadata")
		if mode := str(c.body["mode"]); mode != "" {
			d["mode"] = mode
		}
		for key, v := range obj(c.body["keys"]) {
			if v != nil {
				obj(d["keys"])[key] = str(v) != ""
			}
		}
		return d
	})
	on("POST /settings/metadata/test", func(c *Ctx) any {
		if len(str(c.body["value"])) < 8 {
			return M{"ok": false, "code": "refused", "message": "The source refused this key"}
		}
		return M{"ok": true, "code": "", "message": ""}
	})
	on("GET /metadata/health", func(c *Ctx) any {
		return M{"up": true, "message": "", "tmdb_own_key": truth(obj(c.w.doc("/settings/metadata")["keys"])["tmdb_token"])}
	})
	on("GET /settings/ai", func(c *Ctx) any { return c.ai() })
	on("PUT /settings/ai", func(c *Ctx) any {
		c.w.doc("/mock/ai")["off"] = !truth(c.body["enabled"])
		return c.ai()
	}).risky()
	oldApps := func(c *Ctx) M {
		d := c.w.doc("/settings/old-app-api")
		sides := A{}
		for _, s := range list(d["sides"]) {
			m := merge(M{}, obj(s))
			m["url"] = c.baseURL() + str(m["path"])
			if k := c.w.find("old-keys", "side", m["side"]); k != nil {
				m["key"] = merge(M{"owner_active": true}, public(k))
			}
			sides = append(sides, m)
		}
		return M{"enabled": d["enabled"], "delete_files": d["delete_files"], "sides": sides, "versions": d["versions"], "pushed": d["pushed"]}
	}
	on("GET /settings/old-app-api", func(c *Ctx) any { return oldApps(c) })
	on("PUT /settings/old-app-api", func(c *Ctx) any {
		c.apply(c.w.doc("/settings/old-app-api"), "enabled", "delete_files")
		return oldApps(c)
	})
	on("POST /settings/old-app-api/keys/{side}", func(c *Ctx) any {
		side, key := c.path("side"), "demo"+token(12)
		c.w.remove("old-keys", "side", side)
		c.w.add("old-keys", M{"side": side, "hint": masked(key), "owner": c.me["name"], "created_at": iso(c.w.last), "last_used_at": nil})
		return created{M{"side": side, "key": key, "path": "/" + side, "note": "This key is shown once. It opens nothing: this server is a simulation."}}
	}).risky()
	on("DELETE /settings/old-app-api/keys/{side}", func(c *Ctx) any {
		c.w.remove("old-keys", "side", c.path("side"))
		return nil
	})

	rule := func(fn func(c *Ctx, r M) any) Handler { return inList("rules", fn) }
	on("GET /pick-rules", func(c *Ctx) any {
		rows := A{}
		for _, r := range c.w.lists["rules"] {
			rows = append(rows, c.w.ruleRow(r))
		}
		return M{"pick_rules": rows}
	})
	on("GET /pick-rules/{id}", rule(func(c *Ctx, r M) any { return c.w.ruleDetail(r) }))
	on("POST /pick-rules", func(c *Ctx) any {
		r := M{"id": 0, "preset": false, "revision": 0}
		if bad, ok := c.saveRule(r).(fail); ok {
			return bad
		}
		delete(r, "id")
		return created{c.w.ruleDetail(c.w.add("rules", r))}
	})
	on("PUT /pick-rules/{id}", rule(func(c *Ctx, r M) any {
		if bad, ok := c.saveRule(r).(fail); ok {
			return bad
		}
		return c.w.ruleDetail(r)
	}))
	on("DELETE /pick-rules/{id}", rule(func(c *Ctx, r M) any {
		use := c.w.ruleUse(integer(r["id"]))
		for _, n := range use {
			if n.(int) > 0 {
				return fail{409, M{"error": "these Pick rules are in use", "in_use": use}}
			}
		}
		c.w.remove("rules", "id", r["id"])
		return nil
	}))
	on("POST /pick-rules/{id}/trash", rule(func(c *Ctx, r M) any { return c.applyShared(r) }))
	on("GET /trash/profiles", func(c *Ctx) any {
		rows := A{}
		for _, p := range sharedProfiles {
			if app := c.q("app"); app == "" || app == p.app {
				rows = append(rows, M{"id": p.id, "app": p.app, "name": p.name, "description": p.about, "url": "", "min_points": p.min, "good_enough_points": p.good, "upgrade_min_points": p.upgrade})
			}
		}
		return M{"profiles": rows}
	})
	on("GET /own-traits", func(c *Ctx) any {
		rows := A{}
		for _, t := range c.w.lists["traits"] {
			rows = append(rows, c.traitView(t))
		}
		return M{"own_traits": rows}
	})
	on("POST /own-traits", func(c *Ctx) any {
		return created{c.traitView(c.w.add("traits", c.apply(M{}, "name", "match", "terms", "specs")))}
	})
	on("PUT /own-traits/{id}", inList("traits", func(c *Ctx, t M) any { return c.traitView(c.apply(t, "name", "match", "terms", "specs")) }))
	on("DELETE /own-traits/{id}", inList("traits", func(c *Ctx, t M) any {
		c.w.remove("traits", "id", t["id"])
		return M{"pick_rules_changed": 0}
	}))
	on("POST /releases/name-check", func(c *Ctx) any { return c.nameCheck() })

	client := func(fn func(c *Ctx, m M) any) Handler { return inList("downloaders", fn) }
	on("GET /downloaders", func(c *Ctx) any {
		rows := A{}
		for _, m := range c.w.lists["downloaders"] {
			rows = append(rows, c.downloaderView(m))
		}
		return M{"downloaders": rows}
	})
	on("POST /downloaders", func(c *Ctx) any {
		m := newDownloader("", "", "")
		m["secret"], m["username"] = "", ""
		return created{c.saveDownloader(c.w.add("downloaders", m))}
	})
	on("PUT /downloaders/{id}", client(func(c *Ctx, m M) any { return c.saveDownloader(m) }))
	on("DELETE /downloaders/{id}", client(func(c *Ctx, m M) any {
		for _, d := range append([]*Download{}, c.w.downloads...) {
			if d.client == integer(m["id"]) {
				c.w.dropDownload(d, false)
			}
		}
		c.w.remove("downloaders", "id", m["id"])
		return nil
	}))
	on("POST /downloaders/{id}/test", client(func(c *Ctx, m M) any {
		if offline(m["url"]) {
			return M{"ok": false, "ms": 0, "text": "The address does not answer", "health": downloaderHealth(m), "cause": "refused", "version": "", "category": "", "can_make": false, "make_off": false}
		}
		return M{"ok": true, "ms": 38, "text": "", "health": downloaderHealth(M{}), "cause": "", "version": clientVersions[str(m["kind"])], "category": "", "can_make": false, "make_off": false}
	}))
	pausing := func(on bool) Handler {
		return client(func(c *Ctx, m M) any {
			m["_paused"] = on
			c.w.tell("downloads", M{"changed": true})
			return c.downloaderView(m)
		})
	}
	on("POST /downloaders/{id}/pause", pausing(true))
	on("POST /downloaders/{id}/resume", pausing(false))
	on("GET /downloaders/{id}/categories", client(func(c *Ctx, m M) any {
		names := A{"holyarrs", "movies", "shows", "music", "iso"}
		for _, n := range list(m["_categories"]) {
			names = append(names, n)
		}
		return M{"listed": true, "categories": names, "picks": M{"movie": "movies", "show": "shows", "artist": "music"}}
	}))
	on("POST /downloaders/{id}/category", client(func(c *Ctx, m M) any {
		m["_categories"] = append(list(m["_categories"]), str(c.body["name"]))
		return routes["GET /api/v1/downloaders/{id}/categories"].fn(c)
	}))
	on("GET /downloaders/{id}/attempts", client(func(c *Ctx, m M) any {
		rows := A{}
		for _, a := range c.w.lists["attempts"] {
			if a["downloader_id"] == m["id"] {
				rows = append(rows, a)
			}
		}
		return M{"attempts": rows}
	}))
	on("POST /downloaders/{id}/attempts/{attemptID}/abandon", client(func(c *Ctx, m M) any {
		a := c.w.find("attempts", "id", c.path("attemptID"))
		if a == nil {
			return notFound()
		}
		a["state"], a["updated_at"] = "abandoned", iso(c.w.last)
		return a
	}))
	on("POST /migrate/key-lookup", func(c *Ctx) any {
		if str(c.body["password"]) == "" {
			return M{"key": "", "need_login": true, "problem": ""}
		}
		return M{"key": "demo-key-0000", "need_login": false, "problem": ""}
	})

	source := func(fn func(c *Ctx, m M) any) Handler { return inList("sources", fn) }
	on("GET /sources", func(c *Ctx) any {
		rows := A{}
		for _, m := range c.w.lists["sources"] {
			rows = append(rows, c.sourceView(m))
		}
		return M{"sources": rows}
	})
	on("GET /sources/sites", func(c *Ctx) any {
		facts := M{}
		for _, s := range builtInSites {
			facts[str(obj(s)["id"])] = M{"about": "An invented site of the simulated server.", "languages": A{}}
		}
		return M{"sites": builtInSites, "facts": facts}
	})
	on("POST /sources", func(c *Ctx) any {
		return created{c.saveSource(c.w.add("sources", newSource("", "torrent", "torznab", "")))}
	})
	on("PUT /sources/{id}", source(func(c *Ctx, m M) any { return c.saveSource(m) }))
	on("DELETE /sources/{id}", dropping("sources"))
	on("POST /sources/{id}/test", source(func(c *Ctx, m M) any { return c.sourceSignIn(m) }))
	on("POST /sources/{id}/try", source(func(c *Ctx, m M) any { return c.sourceTest(m) }))
	on("POST /sources/{id}/pause", source(func(c *Ctx, m M) any { m["state"] = "paused"; return c.sourceView(m) }))
	on("POST /sources/{id}/resume", source(func(c *Ctx, m M) any { m["state"] = "enabled"; return c.sourceView(m) }))
	on("POST /sources/check", func(c *Ctx) any {
		rows := A{}
		for _, m := range c.w.lists["sources"] {
			test := c.sourceTest(m)
			paused := m["state"] == "paused"
			row := M{"id": m["id"], "name": m["name"], "answered": truth(test["ok"]) && !paused, "paused": paused, "count": hash(m["name"], c.body["query"])%80 + 3, "ms": test["ms"], "error": "",
				"health": sourceHealth(m)}
			if !truth(row["answered"]) {
				row["count"] = 0
				if !paused {
					row["error"] = test["text"]
				}
			}
			rows = append(rows, row)
		}
		return M{"query": str(c.body["query"]), "kind": str(c.body["kind"]), "sources": rows}
	})
	on("GET /sources/{id}/stats", source(func(c *Ctx, m M) any {
		days, recent := A{}, A{}
		for i := c.qInt("days", 30) - 1; i >= 0; i-- {
			seed := hash(m["name"], i)
			days = append(days, M{"day": day(c.w.last.AddDate(0, 0, -i)), "calls": 120 + seed%90, "failures": seed % 4 / 3, "grabs": seed % 5, "avg_ms": 220 + seed%260})
		}
		for i := 0; i < 20; i++ {
			seed := hash(m["name"], "call", i)
			failed := seed%17 == 0
			row := M{"at": c.w.at(-time.Duration(4+i*13) * time.Minute), "op": []string{"feed", "search", "feed", "grab"}[seed%4], "ok": !failed, "ms": 180 + seed%500, "error_kind": ""}
			if failed {
				row["error_kind"] = "timeout"
			}
			recent = append(recent, row)
		}
		return M{"source": c.sourceView(m), "days": days, "recent": recent}
	}))
	bridgeView := func(m M) M { return public(m) }
	on("GET /bridges", func(c *Ctx) any { return M{"bridges": c.w.rows("bridges"), "home_ip": ""} })
	on("POST /bridges", func(c *Ctx) any {
		m := M{"kind": c.body["kind"], "url": str(c.body["url"]), "callback_url": str(c.body["callback_url"]), "last_check": iso(c.w.last), "last_error": "", "sites": 3, "sources": 1, "local": false,
			"keys": M{"sonarr": "demo-sonarr", "radarr": "demo-radarr", "lidarr": "demo-lidarr"}}
		s := newSource("Bridge sample", "torrent", "torznab", str(c.body["url"])+"/1/api")
		s["_bridge"] = c.w.add("bridges", m)["id"]
		c.w.add("sources", s)
		return created{bridgeView(m)}
	})
	on("POST /bridges/test", func(c *Ctx) any {
		if offline(c.body["url"]) {
			return M{"ok": false, "text": "The address does not answer", "sites": A{}, "keys": M{}}
		}
		return M{"ok": true, "text": "Connected", "sites": A{"Harbor Index", "Lantern Usenet", "Kestrel Tracker"}, "keys": M{"sonarr": "demo-sonarr", "radarr": "demo-radarr", "lidarr": "demo-lidarr"}}
	})
	on("POST /bridges/{id}/check", inList("bridges", func(c *Ctx, m M) any {
		m["last_check"] = iso(c.w.last)
		return M{"result": M{"sites": 3, "added": 0, "updated": 1, "removed": 0, "skipped": 2}, "bridge": bridgeView(m)}
	}))
	on("DELETE /bridges/{id}", inList("bridges", func(c *Ctx, m M) any {
		n, kept := 0, truth(c.q("keep_sources") == "true" || c.q("keep_sources") == "1")
		for _, s := range append([]M{}, c.w.lists["sources"]...) {
			if s["_bridge"] == m["id"] {
				n++
				if !kept {
					c.w.remove("sources", "id", s["id"])
				}
			}
		}
		c.w.remove("bridges", "id", m["id"])
		return M{"sources": n, "kept": kept}
	}))

	server := func(fn func(c *Ctx, m M) any) Handler { return inList("servers", fn) }
	serverFields := []string{"name", "kind", "url", "enabled", "on_import", "on_rename", "on_delete", "path_from", "path_to", "extra_path_mappings", "allow_local_network",
		"plain_password", "web_url"}
	on("GET /media-servers", func(c *Ctx) any {
		rows := A{}
		for _, m := range c.w.lists["servers"] {
			rows = append(rows, c.serverView(m))
		}
		return M{"media_servers": rows}
	})
	on("POST /media-servers", func(c *Ctx) any {
		return created{c.serverView(c.apply(c.w.add("servers", newServerLink("", "", "")), serverFields...))}
	})
	on("PUT /media-servers/{id}", server(func(c *Ctx, m M) any { return c.serverView(c.apply(m, serverFields...)) }))
	on("DELETE /media-servers/{id}", dropping("servers"))
	on("POST /media-servers/{id}/test", server(func(c *Ctx, m M) any {
		if offline(m["url"]) {
			return bad(502, "The address does not answer")
		}
		return M{"ok": true, "found": str(m["name"]) + " (simulated)"}
	}))
	libraries := func(c *Ctx, m M) A {
		rows, owned := A{}, strs(m["_owned"])
		for i, name := range []string{"Movies", "TV shows", "Movies in 4K"} {
			key := fmt.Sprint(i + 1)
			rows = append(rows, M{"key": key, "title": name, "kind": []string{"movie", "show", "movie"}[i], "on": true, "owned": contains(owned, key), "paths": A{"/media/" + strings.ToLower(strings.ReplaceAll(name, " ", "-"))}})
		}
		return rows
	}
	on("GET /media-servers/{id}/libraries", server(func(c *Ctx, m M) any {
		movies, shows := 0, 0
		for _, key := range strs(m["_owned"]) {
			if key == "2" {
				shows = 11
			} else {
				movies += 17
			}
		}
		read := ""
		if movies+shows > 0 {
			read = c.w.at(-2 * time.Minute)
		}
		return M{"libraries": libraries(c, m), "owned": M{"movies": movies, "shows": shows, "read_at": read}}
	}))
	on("PUT /media-servers/{id}/owned", server(func(c *Ctx, m M) any {
		m["_owned"] = list(c.body["keys"])
		return M{"keys": m["_owned"], "reading": false}
	}))
	on("GET /auth/plex/servers", func(c *Ctx) any {
		if !truth(obj(c.w.doc("/auth/settings")["plex_owner"])["linked"]) {
			return bad(409, "sign in with Plex first")
		}
		return M{"servers": A{M{"id": "demo-plex-1", "name": "Harbor Plex", "address": "192.0.2.10", "port": 32400, "local": true, "url": "http://192.0.2.10:32400", "secure_url": "https://plex.demo:32400",
			"relay": false}}}
	})
	on("GET /media-servers/watch-links", func(c *Ctx) any {
		t := c.w.title(c.qInt("title", 0))
		rows := A{}
		if t != nil && t.size() > 0 {
			for _, m := range c.w.lists["servers"] {
				rows = append(rows, M{"kind": m["kind"], "server": m["name"], "url": c.baseURL() + "/demo/watch"})
			}
		}
		return M{"links": rows}
	})

	on("GET /settings/subtitles/translator", func(c *Ctx) any { return c.w.doc("/settings/subtitles/translator") })
	on("PUT /settings/subtitles/translator", func(c *Ctx) any {
		d := c.apply(c.w.doc("/settings/subtitles/translator"), "kind", "url", "model", "built_in_auto")
		if str(c.body["key"]) != "" {
			d["has_key"] = true
		}
		if truth(c.body["clear_key"]) {
			d["has_key"] = false
		}
		return d
	})
	on("POST /settings/subtitles/translator/test", func(c *Ctx) any {
		d := c.w.doc("/settings/subtitles/translator")
		if offline(d["url"]) || str(d["url"]) == "" {
			return M{"ok": false, "message": "The address does not answer", "models": A{}}
		}
		return M{"ok": true, "message": "Guten Abend. Der Hafen ist ruhig.", "models": A{"demo-small", "demo-large"}}
	})
	site := func(fn func(c *Ctx, m M) any) Handler { return inList("sites", fn) }
	on("GET /subtitle-sites", func(c *Ctx) any {
		rows := A{}
		for _, m := range c.w.lists["sites"] {
			rows = append(rows, siteView(m))
		}
		return M{"sites": rows}
	})
	on("GET /subtitle-sites/kinds", func(c *Ctx) any { return c.w.doc("/subtitle-sites/kinds") })
	on("POST /subtitle-sites", func(c *Ctx) any {
		m := newSubtitleSite("", "", "", len(c.w.lists["sites"])+1)
		m["has_account"], m["downloads_today"] = false, 0
		return created{c.saveSite(c.w.add("sites", m))}
	})
	on("PUT /subtitle-sites/{id}", site(func(c *Ctx, m M) any { return c.saveSite(m) }))
	on("DELETE /subtitle-sites/{id}", dropping("sites"))
	on("POST /subtitle-sites/{id}/test", site(func(c *Ctx, m M) any {
		if offline(m["url"]) {
			return M{"ok": false, "message": "The address does not answer", "found": 0}
		}
		return M{"ok": true, "message": "Answered (simulated)", "found": 12}
	}))

	on("GET /alerts", func(c *Ctx) any { return M{"alerts": c.w.rows("alerts"), "moments": anys(alertMoments)} })
	on("POST /alerts", func(c *Ctx) any { return created{c.saveAlert(c.w.add("alerts", newAlert("", "")))} })
	on("PUT /alerts/{id}", inList("alerts", func(c *Ctx, m M) any { return c.saveAlert(m) }))
	on("DELETE /alerts/{id}", dropping("alerts"))
	on("POST /alerts/{id}/test", inList("alerts", func(c *Ctx, m M) any {
		if offline(m["url"]) || offline(m["smtp_host"]) || offline(m["server_url"]) {
			m["last_error"] = "The address does not answer"
			return bad(502, "The address does not answer")
		}
		m["last_sent_at"], m["last_error"] = iso(c.w.last), ""
		return M{"sent": true}
	}))

	on("GET /backups", func(c *Ctx) any { return c.w.doc("/backups") })
	on("POST /backups", func(c *Ctx) any {
		b := M{"name": "holyarrs-backup-manual-" + c.w.last.UTC().Format("20060102T150405Z") + ".zip", "kind": "manual", "created_at": iso(c.w.last), "size": 4_210_000, "detail": "", "from_version": "",
			"to_version": ""}
		d := c.w.doc("/backups")
		d["backups"] = append(A{b}, list(d["backups"])...)
		return created{b}
	})
	on("PUT /backups/settings", func(c *Ctx) any {
		c.apply(c.w.doc("/backups"), "preset")
		return M{"preset": c.w.doc("/backups")["preset"]}
	})
	on("GET /backups/{name}", func(c *Ctx) any {
		return file{mime: "application/zip", name: c.path("name"), data: zipped("README.txt", "This is a sample backup from a simulated HolyArrs server. It holds no data.\n")}
	}).risky()
	on("DELETE /backups/{name}", func(c *Ctx) any {
		d, kept := c.w.doc("/backups"), A{}
		for _, b := range list(d["backups"]) {
			if obj(b)["name"] != c.path("name") {
				kept = append(kept, b)
			}
		}
		if len(kept) == len(list(d["backups"])) {
			return notFound()
		}
		d["backups"] = kept
		return nil
	})
	on("POST /backups/restore", func(c *Ctx) any {
		if len(c.parts()) == 0 {
			return bad(400, "send a backup file")
		}
		return M{"staged": true, "restarting": true, "note": "This server is a simulation: nothing was replaced."}
	}).risky()
	on("POST /system/key-kit", func(c *Ctx) any {
		return file{mime: "application/octet-stream", name: "holyarrs-key-kit.key", data: []byte("simulated key kit, opens nothing\n")}
	}).risky()

	on("GET /logs", func(c *Ctx) any {
		rows, limit, offset := page(c, anys(c.logLines()), 100)
		return M{"lines": rows, "total": len(c.logLines()), "limit": limit, "offset": offset}
	})
	on("GET /logs/download", func(c *Ctx) any {
		var b strings.Builder
		lines := c.logLines()
		for i := len(lines) - 1; i >= 0; i-- {
			fmt.Fprintf(&b, "%s %-7s %s\n", lines[i]["at"], lines[i]["level"], lines[i]["text"])
		}
		return file{mime: "text/plain; charset=utf-8", name: "holyarrs-log.txt", data: []byte(b.String())}
	})
	on("GET /support/bundle", func(c *Ctx) any {
		about, _ := json.MarshalIndent(M{"version": version, "simulated": true}, "", "  ")
		return file{mime: "application/zip", name: "holyarrs-support.zip", data: zipped("about.json", string(about))}
	})

	on("GET /health", func(c *Ctx) any {
		clients := 0
		for range c.w.listeners {
			clients++
		}
		downs, sources := A{}, A{}
		for _, m := range c.w.lists["downloaders"] {
			downs = append(downs, M{"name": m["name"], "state": downloaderHealth(m)["state"]})
		}
		for _, m := range c.w.lists["sources"] {
			sources = append(sources, M{"name": m["name"], "state": sourceHealth(m)["state"]})
		}
		return M{"ok": true, "version": version, "schema": 240, "uptime_s": int(c.w.last.Sub(c.w.started).Seconds()), "live_clients": clients, "url_base": "", "downloaders": downs, "sources": sources}
	})
	on("GET /health/checks", func(c *Ctx) any { return c.checks() })
	on("POST /health/checks/run", func(c *Ctx) any {
		c.w.checked = c.w.last
		return c.checks()
	})
	on("GET /health/states", func(c *Ctx) any { return c.states() })
	on("GET /health/disks", func(c *Ctx) any {
		rows := A{M{"path": "/config", "kind": "config", "label": "Config folder", "free_bytes": 62_130_663_424, "total_bytes": 250_000_000_000}}
		for _, f := range c.w.lists["folders"] {
			rows = append(rows, M{"path": f["path"], "kind": f["kind"], "label": f["label"], "free_bytes": 2_140_000_000_000, "total_bytes": 8_000_000_000_000})
		}
		return M{"disks": rows}
	})
	on("GET /parts", func(c *Ctx) any { return c.w.doc("/parts") })
	setPart := func(c *Ctx, on bool) bool {
		p := c.w.part(c.path("part"))
		if p == nil {
			return false
		}
		state := map[bool]string{true: "running", false: "off"}[on]
		p["on"], p["state"] = on, state
		if s := c.w.stage("part:" + c.path("part")); s != nil {
			s["state"], s["since"] = state, iso(c.w.last)
		}
		return true
	}
	on("POST /parts/{part}/on", func(c *Ctx) any {
		if !setPart(c, true) {
			return notFound()
		}
		c.used("Turned " + c.w.partName(c.path("part")) + " on")
		return done("")
	})
	on("POST /parts/{part}/off", func(c *Ctx) any {
		name := c.w.partName(c.path("part"))
		if ask := c.confirmed("off-"+c.path("part"), "Turn "+name+" off? Its pages answer nothing until you turn it on again."); ask != nil {
			return ask
		}
		if !setPart(c, false) {
			return notFound()
		}
		c.used("Turned " + name + " off")
		return done("")
	})
	on("POST /parts/{part}/restart", func(c *Ctx) any {
		name := c.w.partName(c.path("part"))
		if ask := c.confirmed("restart-"+c.path("part"), "Restart "+name+"? Running jobs of this part start again."); ask != nil {
			return ask
		}
		if !setPart(c, true) {
			return notFound()
		}
		c.used("Restarted " + name)
		return done("")
	})
	for action, state := range map[string]string{"pause": "off", "resume": "running", "restart": "running"} {
		on("POST /stages/{name}/"+action, func(c *Ctx) any {
			s := c.w.stage("stage:" + c.path("name"))
			if s == nil {
				return notFound()
			}
			s["state"], s["since"] = state, iso(c.w.last)
			for _, l := range list(c.w.doc("/schedules")["loops"]) {
				if m := obj(l); m["key"] == s["key"] {
					m["state"] = state
				}
			}
			c.used(strings.ToUpper(action[:1]) + action[1:] + ": " + str(s["name"]))
			return done("")
		})
	}
	on("POST /links/{kind}/{id}/restart", func(c *Ctx) any {
		m := c.w.find(map[string]string{"downloader": "downloaders", "source": "sources", "media_server": "servers", "subtitle_site": "sites"}[c.path("kind")], "id", c.path("id"))
		if m == nil {
			return notFound()
		}
		if offline(m["url"]) {
			return M{"ok": false, "text": "The address does not answer", "message": "", "error": "The address does not answer", "found": ""}
		}
		return M{"ok": true, "text": "Connected", "message": "", "error": "", "found": ""}
	})

	on("GET /schedules", func(c *Ctx) any {
		d := c.w.doc("/schedules")
		d["safe_mode"] = truth(c.w.doc("/parts")["safe_mode"])
		return d
	})
	on("PUT /schedules/{kind}", func(c *Ctx) any {
		s := c.schedule(c.path("kind"))
		if s == nil {
			return notFound()
		}
		c.apply(s, "every_s", "enabled")
		s["next_run"] = c.w.at(time.Duration(integer(s["every_s"])) * time.Second)
		return s
	})
	on("POST /schedules/{kind}/run", func(c *Ctx) any {
		s := c.schedule(c.path("kind"))
		if s == nil {
			return notFound()
		}
		if s["state"] == "running" {
			return M{"job_id": 0, "already": true}
		}
		s["state"], s["last_run"] = "running", iso(c.w.last)
		return M{"already": false, "job_id": c.w.job(c.path("kind"), 4*time.Second, c.auth.user, func() M {
			s["state"], s["last_job"], s["last_job_ended"], s["last_job_error"], s["last_job_s"] = "waiting", "done", iso(c.w.last), "", 4.0
			s["next_run"] = c.w.at(time.Duration(integer(s["every_s"])) * time.Second)
			c.w.tell("job", M{"kind": s["kind"], "state": "done"})
			return M{}
		})}
	})

	on("GET /app/about", func(c *Ctx) any {
		return M{"version": version, "go": "simulated", "os": "linux/amd64", "docker": true, "sqlite": "3.53.4", "migration": 240, "config_dir": "/config", "start_dir": "/",
			"uptime_s": int(c.w.last.Sub(c.w.started).Seconds()), "started_at": iso(c.w.started)}
	})
	on("GET /app/storage", func(c *Ctx) any {
		d, folders := c.w.doc("/app/storage"), A{}
		for _, f := range c.w.lists["folders"] {
			folders = append(folders, M{"name": f["label"], "path": f["path"], "bytes": 0, "free_bytes": 2_140_000_000_000, "kind": f["kind"]})
		}
		return M{"app": d["app"], "library_folders": folders, "save_path": "/downloads/complete"}
	})
	again := func(c *Ctx, safe bool) {
		c.w.started, c.w.boot = c.w.last, token(6)
		c.w.doc("/parts")["safe_mode"] = safe
		d := c.w.doc("/settings/url-base")
		d["restart_needed"] = false
	}
	on("POST /app/restart", func(c *Ctx) any {
		if ask := c.confirmed("restart", "Restart HolyArrs? Everyone is cut off for a few seconds."); ask != nil {
			return ask
		}
		again(c, false)
		c.used("Restarted HolyArrs")
		return done("HolyArrs is restarting")
	})
	on("POST /app/safe-mode", func(c *Ctx) any {
		if ask := c.confirmed("safe-mode", "Restart in safe mode? Downloads, schedules and links stay off until the next restart."); ask != nil {
			return ask
		}
		again(c, true)
		c.used("Restarted HolyArrs in safe mode")
		return done("HolyArrs is restarting in safe mode")
	})
	on("POST /app/shutdown", func(c *Ctx) any {
		if ask := c.confirmed("shutdown", "Shut HolyArrs down? Someone has to start it again on the server."); ask != nil {
			return ask
		}
		c.used("Shut HolyArrs down")
		return done("This server is a simulation, so it keeps running")
	})
	on("GET /app/update", func(c *Ctx) any { return c.w.doc("/app/update") })
	on("POST /app/update/check", func(c *Ctx) any {
		return merge(c.w.doc("/app/update"), M{"checked_at": iso(c.w.last), "newer": true, "latest": "9.9.9", "problem": "",
			"notes": "A sample update from the simulated server.\nInstalling it changes nothing."})
	})
	on("GET /app/update/install", func(c *Ctx) any { return c.install() })
	on("PUT /app/update/mode", func(c *Ctx) any { return c.apply(c.install(), "mode", "check_on") })
	on("POST /app/update/install", func(c *Ctx) any {
		d := c.install()
		phase := func(name, text string) func() {
			return func() {
				d["progress"], d["installing"] = M{"phase": name, "version": "9.9.9", "message": text, "at": iso(c.w.last)}, name != "idle"
				if name == "downloading" {
					merge(obj(d["progress"]), M{"got": 21_000_000, "size": 58_000_000})
				}
				c.w.tell("update", d["progress"])
			}
		}
		phase("downloading", "")()
		c.w.later(3*time.Second, phase("checking", ""))
		c.w.later(4*time.Second, phase("copying", ""))
		c.w.later(6*time.Second, phase("restarting", ""))
		c.w.later(9*time.Second, func() {
			phase("idle", "")()
			merge(c.w.doc("/app/update"), M{"newer": false, "latest": version, "notes": ""})
		})
		return d
	}).risky()
	on("POST /app/update/go-back", func(c *Ctx) any { return c.install() })
	on("GET /settings/status", func(c *Ctx) any {
		items, unset := A{}, M{}
		for _, m := range c.w.lists["sources"] {
			if offline(m["url"]) {
				items = append(items, M{"group": "copies", "page": "/settings/sources", "text": str(m["name"]) + " does not answer", "severity": "error"})
			}
		}
		for _, m := range c.w.lists["downloaders"] {
			if offline(m["url"]) {
				items = append(items, M{"group": "copies", "page": "/settings/downloaders", "text": str(m["name"]) + " does not answer", "severity": "error"})
			}
		}
		copies := A{}
		for page, name := range map[string]string{"/settings/sources": "sources", "/settings/downloaders": "downloaders"} {
			if len(c.w.lists[name]) == 0 {
				copies = append(copies, page)
			}
		}
		if len(copies) > 0 {
			unset["copies"] = copies
		}
		if len(c.w.lists["folders"]) == 0 {
			unset["library"] = A{"/settings/library-folders"}
		}
		return M{"items": items, "unset": unset, "known": A{"/settings/backups", "/settings/this-app", "/settings/parts", "/settings/sources", "/settings/downloaders", "/settings/tmdb",
			"/settings/title-defaults", "/settings/sign-in", "/settings/users", "/settings/library-folders"}, "metadata_up": true, "no_hardlink": M{}}
	})
}

var alertMoments = []string{"ask_waiting", "ask_approved", "ask_turned_down", "ask_ready", "new_episodes", "new_albums", "report_made", "report_fixed", "grab", "downloaded", "download_failed", "import",
	"rename", "add", "delete", "artwork", "health", "needs_decision", "subtitle", "plugin_message", "daily_summary"}

func (c *Ctx) ai() M {
	return M{"enabled": !truth(c.w.doc("/mock/ai")["off"]), "path": "/api/v1/mcp", "versions": A{"2025-11-25"}}
}
