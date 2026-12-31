package main

import (
	"bytes"
	"encoding/json"
	"flag"
	"fmt"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"os"
	"sort"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

var (
	skew     atomic.Int64
	patterns = http.NewServeMux()
	answered = map[string][]any{}
)

func TestMain(m *testing.M) {
	rethrow = true
	clock = func() time.Time { return time.Now().Add(time.Duration(skew.Load())) }
	for key := range routes {
		patterns.HandleFunc(key, func(http.ResponseWriter, *http.Request) {})
	}
	code := m.Run()
	if path := os.Getenv("MOCK_ANSWERS"); path != "" && code == 0 {
		raw, err := json.Marshal(answered)
		must(err)
		must(os.WriteFile(path, raw, 0o644))
	}
	os.Exit(code)
}

func wait(d time.Duration) { skew.Add(int64(d)) }

func testServer() *Server {
	return newServer(Config{User: "review", Password: "holyarrs-demo", APIKey: "test-key", Art: "../scripts/screenshots/art", Quiet: true, MaxWorlds: 200, Idle: 12 * time.Hour})
}

type client struct {
	t                         *testing.T
	s                         *Server
	prefix, cookie, csrf, key string
}

func (c *client) send(method, path, contentType string, body []byte) (int, []byte, http.Header) {
	c.t.Helper()
	r := httptest.NewRequest(method, c.prefix+apiPrefix+path, bytes.NewReader(body))
	if body != nil {
		r.Header.Set("Content-Type", contentType)
	}
	if c.cookie != "" {
		r.AddCookie(&http.Cookie{Name: sessionCookie, Value: c.cookie})
		r.Header.Set("X-CSRF-Token", c.csrf)
	}
	if c.key != "" {
		r.Header.Set("X-Api-Key", c.key)
	}
	rec := httptest.NewRecorder()
	c.s.ServeHTTP(rec, r)
	for _, cookie := range rec.Result().Cookies() {
		if cookie.Name == sessionCookie {
			c.cookie = cookie.Value
		}
	}
	return rec.Code, rec.Body.Bytes(), rec.Header()
}

func (c *client) try(method, path string, body any) (int, M) {
	c.t.Helper()
	var raw []byte
	if body != nil {
		raw, _ = json.Marshal(body)
	}
	status, data, header := c.send(method, path, "application/json", raw)
	var v any
	if strings.HasPrefix(header.Get("Content-Type"), "application/json") {
		if err := json.Unmarshal(data, &v); err != nil {
			c.t.Errorf("%s %s: not JSON: %v", method, path, err)
		}
	}
	if status < 300 {
		c.record(method, path, v)
	}
	return status, obj(v)
}

func (c *client) record(method, path string, v any) {
	plain, _, _ := strings.Cut(path, "?")
	_, pattern := patterns.Handler(httptest.NewRequest(method, apiPrefix+plain, nil))
	if len(answered[pattern]) < 40 {
		answered[pattern] = append(answered[pattern], v)
	}
}

func (c *client) ok(method, path string, body any) M {
	c.t.Helper()
	status, v := c.try(method, path, body)
	if status >= 300 {
		c.t.Errorf("%s %s: %d %v", method, path, status, v["error"])
	}
	return v
}

func fill(path string, args []any) string {
	if len(args) == 0 {
		return path
	}
	return fmt.Sprintf(path, args...)
}

func (c *client) get(path string, args ...any) M {
	c.t.Helper()
	return c.ok("GET", fill(path, args), nil)
}

func (c *client) post(body any, path string, args ...any) M {
	c.t.Helper()
	return c.ok("POST", fill(path, args), body)
}

func (c *client) put(body any, path string, args ...any) M {
	c.t.Helper()
	return c.ok("PUT", fill(path, args), body)
}

func (c *client) del(path string, args ...any) M {
	c.t.Helper()
	return c.ok("DELETE", fill(path, args), nil)
}

func (c *client) refused(status int, method, path string, body any) M {
	c.t.Helper()
	got, v := c.try(method, path, body)
	if got != status {
		c.t.Errorf("%s %s: answered %d, not %d: %v", method, path, got, status, v)
	}
	return v
}

func (c *client) first(path, key string, args ...any) M {
	c.t.Helper()
	rows := list(c.get(path, args...)[key])
	if len(rows) == 0 {
		c.t.Fatalf("GET %s: %s is empty", fill(path, args), key)
	}
	return obj(rows[0])
}

func signedInAs(t *testing.T, s *Server, name string) *client {
	t.Helper()
	c := &client{t: t, s: s}
	a := c.post(M{"name": name, "password": "holyarrs-demo"}, "/auth/login")
	if truth(a["two_factor"]) {
		a = c.post(M{"ticket": a["ticket"], "code": demoCode}, "/auth/login/two-factor")
	}
	c.csrf = str(a["csrf"])
	return c
}

func owner(t *testing.T) *client { return signedInAs(t, testServer(), "review") }

func check(t *testing.T, ok bool, format string, args ...any) {
	t.Helper()
	if !ok {
		t.Errorf(format, args...)
	}
}

func TestSignIn(t *testing.T) {
	s := testServer()
	c := &client{t: t, s: s}
	c.get("/auth/state")
	c.refused(401, "GET", "/auth/me", nil)
	c.refused(401, "POST", "/auth/login", M{"name": "review", "password": "nope"})
	c = signedInAs(t, s, "review")
	me := c.get("/auth/me")
	check(t, me["role"] == "owner" && len(list(me["held"])) == 0, "owner with nothing held back: %v", me)
	other := signedInAs(t, s, "review")
	other.put(M{"display_name": "Someone Else"}, "/my/profile")
	check(t, c.get("/my/profile")["display_name"] == "Noor Haldane", "two sign-ins share a world")
	signedInAs(t, s, "iris").get("/auth/me")
	member := signedInAs(t, s, "marek")
	member.refused(403, "GET", "/settings/files", nil)
	member.refused(403, "GET", "/users", nil)
	noCSRF := &client{t: t, s: s, cookie: c.cookie}
	noCSRF.refused(403, "PUT", "/my/profile", M{"display_name": "x"})
	media := &client{t: t, s: s}
	media.post(M{"name": "marek", "password": "holyarrs-demo"}, "/auth/media-server/jellyfin")
	key := &client{t: t, s: s, key: "test-key"}
	check(t, key.get("/auth/me")["via"] == "api_key", "the API key does not work")

	plex := &client{t: t, s: s}
	pin := plex.post(nil, "/auth/plex/start")["id"]
	check(t, truth(plex.post(M{"id": pin}, "/auth/plex/finish")["waiting"]), "Plex answers at once")
	wait(4 * time.Second)
	plex.post(M{"id": pin}, "/auth/plex/finish")
	plex.get("/auth/me")

	reset := &client{t: t, s: s}
	reset.post(M{}, "/auth/owner-reset/code")
	reset.post(M{"code": demoCode}, "/auth/owner-reset/check")
	reset.post(M{"code": demoCode, "name": "review", "password": "another-one"}, "/auth/owner-reset/finish")
	reset.post(M{"name": "review", "password": "another-one"}, "/auth/login")

	c.post(nil, "/auth/logout")
	c.refused(401, "GET", "/auth/me", nil)
}

func TestFirstRunSetup(t *testing.T) {
	c := &client{t: t, s: testServer(), prefix: "/new-server"}
	check(t, truth(c.get("/auth/state")["needs_setup"]), "no setup under /new-server")
	c.get("/auth/setup/discover")
	c.csrf = str(c.post(M{"name": "ana", "password": "long-enough", "display_name": "Ana"}, "/auth/setup")["csrf"])
	c.post(M{"url": "http://jellyfin.demo:8096", "name": "ana", "password": "x"}, "/auth/setup/link/jellyfin")
	check(t, truth(c.get("/auth/me")["setup_open"]), "the setup is not open")
	c.post(nil, "/auth/setup/done?skipped=1")
	c.get("/home")
	check(t, len(list(c.get("/titles?grid=1")["titles"])) == 0, "a new server has titles")
	for _, key := range appEndpoints(t) {
		if path, ok := strings.CutPrefix(key, "GET "+apiPrefix); ok && !strings.Contains(path, "{") && !needsQuery[path] {
			if status, v := c.try("GET", path, nil); status != 200 {
				t.Errorf("empty server: GET %s: %d %v", path, status, v["error"])
			}
		}
	}
	c.post(M{"path": "/media/movies", "kind": "movie"}, "/library-folders")
}

var needsQuery = map[string]bool{"/explore/genre": true, "/explore/browse/category": true, "/explore/new/service": true, "/auth/setup/discover": true, "/auth/plex/servers": true}

func TestEveryPlainRead(t *testing.T) {
	c := owner(t)
	for _, key := range appEndpoints(t) {
		path, ok := strings.CutPrefix(key, "GET "+apiPrefix)
		if ok && !strings.Contains(path, "{") && !needsQuery[path] {
			c.get(path)
		}
	}
}

func TestExplore(t *testing.T) {
	c := owner(t)
	for _, kind := range []string{"all", "movies", "shows"} {
		for _, path := range []string{"/explore/genre-row?type=", "/explore/strip?type=", "/explore/browse?type=", "/explore/new/services?type=", "/explore/new?page=1&type=", "/explore/top?type="} {
			c.get(path + kind)
		}
	}
	c.get("/explore/genre?type=movies&genre=18")
	browse := c.get("/explore/browse?type=movies")
	section := obj(list(browse["sections"])[0])
	c.get("/explore/browse/section?type=movies&section=%v", section["id"])
	theme := themes[0]
	c.get("/explore/browse/category?type=movies&id=%s", theme.id)
	c.get("/explore/service-top?type=movies&region=CH")
	c.get("/explore/new/service?type=movies&id=901")
	c.post(M{"event": "open", "categories": A{"drama"}}, "/explore/strip/counts")
	c.del("/explore/strip/counts")
	c.post(M{"row_type": "trending", "event": "open"}, "/explore/counts")
	c.get("/search/suggest?q=harbor")
	check(t, len(list(c.get("/search?q=drama")["titles"])) > 0, "search finds nothing")
	c.get("/people/search?q=a")
	person := c.first("/people/popular", "people")
	c.get("/people/%v", person["id"])
	c.get("/people/%v?role=cast&sort=year&page=1&page_size=5", person["id"])
	shelf := c.first("/people/shelves", "shelves")
	c.get("/people/shelves/%v", shelf["id"])
	c.get("/collections/7101")
	c.put(M{"keep_complete": true}, "/collections/7101/keep")
	plan := c.post(M{"title_ids": A{2}, "delete_files": true}, "/collections/7101/remove/preview")
	c.post(M{"title_ids": A{2}, "delete_files": true, "review_token": plan["review_token"], "acknowledge_protection": true}, "/collections/7101/remove")
	c.get("/collections/missing?ids=7101,7102")
	c.get("/library/search?q=glass")
	c.get("/titles/lookup?term=paper")
	c.get("/shows/lookup?term=glass")
	c.get("/artists/lookup?term=neon")
	c.post(M{"kind": "movie", "tmdb_id": "910004", "name": "x"}, "/hidden")
	c.del("/hidden/%v", c.first("/hidden", "hidden")["id"])
	c.get("/watch-services?region=CH")
	c.get("/trash/profiles?app=radarr")
	c.get("/calendar?from=%s&to=%s", day(clock().AddDate(0, 0, -14)), day(clock().AddDate(0, 0, 14)))
	for _, ref := range []string{"movie/910001", "movie/910121", "show/920001", "show/920101"} {
		kind, id, _ := strings.Cut(ref, "/")
		c.get("/metadata/" + ref)
		c.get("/metadata/" + ref + "/anime")
		c.get("/metadata/" + ref + "/more-from")
		c.get("/metadata/" + ref + "/reviews")
		c.get("/extras/" + kind + "/" + id)
		c.get("/wiki/" + kind + "/" + id)
		c.get("/trailer/" + kind + "/" + id)
		c.get("/metadata/" + ref + "/follow")
		c.put(nil, "/metadata/"+ref+"/follow")
		c.del("/metadata/" + ref + "/follow")
	}
	c.get("/metadata/show/920001/seasons/1")
	for _, path := range []string{"/artwork/tmdb/w500/poster-harbor-lights.jpg", "/artwork/poster-harbor-lights.jpg"} {
		status, picture, header := c.send("GET", path, "", nil)
		check(t, status == 200 && len(picture) > 1000 && strings.HasPrefix(header.Get("Content-Type"), "image/"), "no poster: %d %s", status, header.Get("Content-Type"))
		c.record("GET", path, nil)
	}
}

func TestMusic(t *testing.T) {
	c := owner(t)
	artist, owned := artists[5], artists[0]
	for _, part := range []string{"", "?part=about", "?part=albums", "?part=similar", "?part=songs"} {
		c.get("/music/artists/" + artist.MBID + part)
	}
	album := artist.Albums[0]
	c.get("/music/albums/%s", album.MBID)
	c.get("/music/albums/%s?part=similar", album.MBID)
	c.get("/music/genre/" + slug(genreList[0]))
	c.get("/explore/music?region=CH")
	c.get("/explore/new/music?region=CH")
	c.put(M{"name": album.Name, "artist": artist.Name, "release_date": album.Date}, "/metadata/album/%s/follow", album.MBID)
	check(t, len(list(c.get("/my/follows")["follows"])) >= 4, "the album is not followed")
	c.del("/metadata/album/%s/follow", album.MBID)
	added := obj(c.post(M{"id": "mbid:" + artist.MBID, "follow": true, "library_folder_id": 3, "pick_rules_id": 3, "keep_up_to_date": true, "albums": "all", "new_albums": "all",
		"album_types": A{"album", "ep"}, "secondary_types": A{"studio"}, "release_statuses": A{"official"}}, "/artists")["title"])
	c.put(M{"new_albums": "none"}, "/titles/%v/artist", integer(added["id"]))
	var id int
	for _, v := range list(c.get("/titles?grid=1&kind=music")["titles"]) {
		if m := obj(v); m["name"] == owned.Name {
			id = integer(m["id"])
		}
	}
	one := c.first("/titles/%d/albums", "albums", id)
	c.get("/albums/%v", integer(one["id"]))
	c.get("/albums/%v/tracks", integer(one["id"]))
	c.put(M{"keep_up_to_date": false}, "/albums/%v", integer(one["id"]))
	c.put(M{"album_choice": "all", "new_albums": "all"}, "/settings/music")
	c.post(M{"monitor": true, "title_ids": A{id}}, "/settings/music/apply")
	for _, v := range list(c.get("/music/browse-tiles")["sections"]) {
		c.get(str(obj(list(obj(v)["tiles"])[0])["href"]))
	}
}

func TestLibrary(t *testing.T) {
	c := owner(t)
	for _, id := range []int{1, 12, 13} {
		for _, path := range []string{"", "/keep", "/seasons", "/follow", "/people", "/search-outcome", "/episode-groups", "/releases", "/subtitles", "/leftovers",
			"/rename", "/held-better", "/trailer"} {
			c.get("/titles/%d%s", id, path)
		}
		c.get("/media-servers/watch-links?title=%d", id)
		if slot := slotWithFile(c, id); id != 12 {
			c.get("/titles/%d/points?slot=%d", id, slot.id)
		}
	}
	c.put(M{"keep": true}, "/titles/1/keep")
	c.put(nil, "/titles/1/follow")
	c.del("/titles/1/follow")
	c.put(M{"tags": A{"family"}, "custom_name": "Harbor"}, "/titles/1")
	c.put(M{"keep_up_to_date": false}, "/titles/13/seasons/1")
	episode := c.first("/titles/13/episodes?season=2&files=1", "episodes")
	c.put(M{"keep_up_to_date": true}, "/episodes/%v", integer(episode["id"]))
	c.post(nil, "/titles/13/seasons/4/pack-next")
	c.put(M{"watched": true}, "/titles/1/watched")
	vid := integer(c.post(M{"label": "Travel", "pick_rules_id": 1}, "/titles/2/versions")["id"])
	c.put(M{"label": "On the road"}, "/titles/2/versions/%d", vid)
	c.del("/titles/2/versions/%d?held=1", vid)
	c.post(M{"title_ids": A{1, 2}}, "/titles/refresh")
	c.post(nil, "/titles/1/refresh")
	c.post(nil, "/titles/1/rescan")
	c.post(nil, "/titles/1/trailer")
	c.post(M{"library_folder_id": 4, "apply": false}, "/titles/1/move")
	c.post(M{"library_folder_id": 4, "apply": true}, "/titles/1/move")
	c.post(M{"ids": A{16}, "delete_files": true, "never_add": false, "apply": false}, "/titles/delete")
	c.post(M{"ids": A{16}, "delete_files": true, "never_add": true, "apply": true}, "/titles/delete")
	c.post(M{"delete_files": true, "never_add": false, "apply": false}, "/titles/20/delete")
	c.post(M{"delete_files": true, "never_add": false, "apply": true, "acknowledge_protection": true}, "/titles/18/delete")
	c.post(M{"ids": A{27}}, "/titles/relink/suggest")
	c.get("/titles/27/versions/%d/relink", mainVersion(c, 27))
	c.post(M{"folder": "Ironwood"}, "/titles/27/versions/%d/relink", mainVersion(c, 27))
	c.post(M{"links": A{M{"title_id": 27, "version_id": mainVersion(c, 27), "folder": "Ironwood"}}}, "/titles/relink")
	c.post(M{"relative_path": "Hollow Mile (2022)/Hollow Mile.mkv"}, "/titles/23/versions/%d/adopt", mainVersion(c, 23))
	fid := fileOf(c, 20)
	c.put(M{"protected": true, "edition": "Director's Cut"}, "/titles/20/files/%d/choices", fid)
	c.post(M{"label": "Second copy"}, "/titles/20/files/%d/keep-and-add", fid)
	status, _, header := c.send("GET", fmt.Sprintf("/titles/20/files/%d/save", fid), "", nil)
	check(t, status == 200 && header.Get("Content-Type") == "video/mp4", "saving a file: %d", status)
	c.record("GET", fmt.Sprintf("/titles/20/files/%d/save", fid), nil)

	left := list(c.get("/titles/13/leftovers")["leftovers"])
	extra, twice := integer(obj(left[0])["file_id"]), integer(obj(left[1])["file_id"])
	c.put(M{"dismissed": true}, "/titles/13/leftovers/%d", extra)
	c.post(M{"items": A{M{"file_id": twice, "episode_ids": A{130203}}}, "replace": true}, "/titles/13/leftovers/match")
	c.post(M{"file_ids": A{twice}}, "/titles/13/leftovers/unmatch")
	c.post(M{"label": "Extras"}, "/titles/13/leftovers/%d/version", extra)
	left = list(c.get("/titles/13/leftovers")["leftovers"])
	if len(left) > 0 {
		c.del("/titles/13/leftovers/%d", integer(obj(left[0])["file_id"]))
	}
	plan := c.get("/titles/17/rename")
	check(t, len(list(plan["steps"])) == 1, "nothing to rename for title 17: %v", plan)
	c.post(M{"plan_hash": plan["plan_hash"], "file_ids": A{obj(list(plan["steps"])[0])["file_id"]}}, "/titles/17/rename")
	all := c.post(M{"title_ids": A{19, 21}}, "/rename/preview")
	c.get("/rename")
	job := integer(c.post(M{"plan_hash": all["plan_hash"], "title_ids": A{19, 21}}, "/rename")["job_id"])
	wait(10 * time.Second)
	check(t, c.get("/jobs/%d", job)["State"] == "done", "the rename job does not end")

	movie := obj(c.post(M{"id": "tmdb:910121", "library_folder_id": 1, "pick_rules_id": 1, "keep_up_to_date": true, "release_gate": "released", "search_on_add": true, "more_versions": A{},
		"follow": true}, "/titles")["title"])
	check(t, integer(movie["id"]) > 0, "the movie is not added: %v", movie)
	c.post(M{"id": "tmdb:920121", "library_folder_id": 2, "pick_rules_id": 1, "keep_up_to_date": true, "search_on_add": true, "seasons": "all", "new_seasons": "all", "episode_order": "aired",
		"details_source": "tmdb", "more_versions": A{}, "follow": false}, "/shows")
}

func mainVersion(c *client, title int) int { return worldOf(c).title(title).main().id }

func worldOf(c *client) *World { return c.s.auths[c.cookie].world }

func slotWithFile(c *client, title int) *Slot {
	for _, s := range worldOf(c).title(title).slots {
		if s.file != nil {
			return s
		}
	}
	return nil
}

func fileOf(c *client, title int) int { return slotWithFile(c, title).file.id }

func TestMatchesAndVersions(t *testing.T) {
	c := owner(t)
	main := obj(list(c.get("/titles/4")["versions"])[0])
	c.del("/titles/4/versions/%v", integer(main["id"]))
	rest := list(c.get("/titles/4")["versions"])
	check(t, len(rest) == 1 && obj(rest[0])["id"] == main["hands_main_to"] && truth(obj(rest[0])["main"]), "no copy took over as the main version: %v", rest)
	season := c.put(M{"other_names": A{M{"name": "Low Water"}, M{"name": "The Long Tide", "first": 11}}}, "/titles/13/seasons/2")
	check(t, len(list(season["other_names"])) == 2, "the season keeps no other names")
	c.refused(400, "PUT", "/titles/13/seasons/2", M{})
	c.refused(404, "POST", "/titles/3/match", M{"id": "tmdb:1"})
	check(t, c.refused(409, "POST", "/titles/3/match", M{"id": "tmdb:910001"})["title_id"] != nil, "a taken match does not name the title")
	free := map[string]M{}
	for kind, path := range map[string]string{"movie": "/titles/lookup?term=a", "show": "/shows/lookup?term=a"} {
		for _, v := range list(c.get(path)[kind+"s"]) {
			if integer(obj(v)["title_id"]) == 0 {
				free[kind] = obj(v)
			}
		}
	}
	size := c.get("/titles/3")["size_bytes"]
	movie := obj(c.post(M{"id": "imdb:" + str(obj(free["movie"]["ids"])["imdb"])}, "/titles/3/match")["title"])
	check(t, movie["name"] == free["movie"]["name"] && movie["size_bytes"] == size, "the movie was not matched again: %v", movie["name"])
	show := obj(c.post(M{"id": "tvdb:" + str(obj(free["show"]["ids"])["tvdb"])}, "/titles/14/match")["title"])
	check(t, show["name"] == free["show"]["name"] && len(list(obj(show["show"])["seasons"])) > 0, "the show was not matched again: %v", show["name"])
	c.get("/titles/14/episodes?season=1&files=1")
	c.get("/titles/14/leftovers")
}

func TestSearchAndDownload(t *testing.T) {
	c := owner(t)
	held := c.first("/held", "releases")
	c.del("/held/%v", held["id"])
	c.del("/held")
	c.del("/turned-down/%v", c.first("/turned-down", "releases")["id"])
	c.del("/turned-down")
	releases := c.get("/titles/24/releases")
	c.post(M{"choose": false}, "/titles/24/search")
	wait(8 * time.Second)
	var chosen, refused int
	for _, v := range list(c.get("/titles/24/releases")["releases"]) {
		m := obj(v)
		c.get("/release-files/%v", integer(m["id"]))
		if truth(m["passed"]) && chosen == 0 {
			chosen = integer(m["id"])
		} else if refused == 0 {
			refused = integer(m["id"])
		}
	}
	check(t, chosen > 0, "no release to choose: %v", releases)
	c.post(M{"block_group": false}, "/releases/%d/turn-down", refused)
	c.post(M{"force": true}, "/releases/%d/choose", chosen)
	find := func() M {
		for _, v := range list(c.get("/downloads/view")["downloads"]) {
			if m := obj(v); integer(m["title_id"]) == 24 {
				return m
			}
		}
		return M{}
	}
	d := integer(find()["id"])
	if d == 0 {
		t.Fatalf("the release is not downloading: %v", find())
	}
	wait(12 * time.Second)
	check(t, num(find()["progress"]) > 0, "a chosen release does not start: %v", find())
	for _, action := range []string{"pause", "resume", "recheck", "reannounce"} {
		c.try("POST", fmt.Sprintf("/downloads/%d/%s", d, action), nil)
		c.record("POST", fmt.Sprintf("/downloads/%d/%s", d, action), M{"ok": true})
	}
	for _, part := range []string{"detail", "files", "swarm", "usenet"} {
		c.try("GET", fmt.Sprintf("/downloads/%d/%s", d, part), nil)
	}
	wait(10 * time.Minute)
	title := obj(c.get("/titles/24"))
	check(t, title != nil, "the title is gone")
	done := false
	for _, v := range list(c.get("/events?title=24")["events"]) {
		done = done || contains([]string{"import_done", "file_replaced"}, str(obj(v)["Kind"])) && strings.HasPrefix(str(obj(v)["At"]), day(clock()))
	}
	check(t, done, "the download was never imported")

	r := c.post(M{"tmdb": 910001, "name": "Harbor.Lights.2019.1080p.WEB-DL-DEMO", "pick_rules_id": 1, "year": 2019}, "/releases/check")
	wait(8 * time.Second)
	id := integer(list(r["job_ids"])[0])
	found := obj(list(c.get("/releases/check/%d", id)["releases"])[0])
	check(t, integer(c.get("/releases/check/%d/files/%v", id, integer(found["id"]))["total"]) > 0, "a checked release has no files")
	c.refused(404, "GET", fmt.Sprintf("/releases/check/%d/files/1", id), nil)
	c.post(M{"release_id": found["id"], "title_id": 1, "force": true}, "/releases/check/%d/pick", id)
	for _, path := range []string{"/search/missing", "/search/better"} {
		c.post(M{"kind": "movie"}, path)
	}
	c.post(nil, "/search/feed-check")
}

func TestDownloadControls(t *testing.T) {
	c := owner(t)
	view := c.get("/downloads/view?limit=50&outside_limit=50")
	byName := map[string]M{}
	var own, outside []M
	for _, v := range list(view["downloads"]) {
		m := obj(v)
		byName[str(m["name"])] = m
		if !truth(m["outside"]) {
			own = append(own, m)
		} else {
			outside = append(outside, m)
		}
	}
	check(t, len(own) > 5 && len(outside) > 0, "own %d, outside %d", len(own), len(outside))
	pending := map[string]M{}
	for _, action := range []string{"pause", "resume", "recheck", "reannounce", "mark-failed", "import", "cancel-removal"} {
		pending[action] = nil
	}
	for _, m := range own {
		id := integer(m["id"])
		for _, part := range []string{"detail", "files", "swarm", "usenet"} {
			c.try("GET", fmt.Sprintf("/downloads/%d/%s", id, part), nil)
		}
	}
	torrent := 0
	for _, m := range own {
		if m["protocol"] == "torrent" && torrent == 0 {
			torrent = integer(m["id"])
		}
	}
	c.put(M{"files": A{0}, "priority": "high"}, "/downloads/%d/files", torrent)
	c.put(M{"edition": "Extended"}, "/downloads/%d/edition", torrent)
	for action := range pending {
		for _, m := range own {
			if status, _ := c.try("POST", fmt.Sprintf("/downloads/%d/%s", integer(m["id"]), action), nil); status < 300 {
				break
			}
		}
	}
	for _, m := range outside {
		base := fmt.Sprintf("/downloaders/%v/items/%v", integer(m["downloader_id"]), m["hash"])
		for _, part := range []string{"detail", "files", "swarm", "usenet"} {
			c.try("GET", base+"/"+part, nil)
		}
		for _, action := range []string{"pause", "resume", "top", "up", "down", "bottom", "recheck", "reannounce", "retry"} {
			c.try("POST", base+"/"+action, nil)
		}
		c.try("POST", base+"/priority", M{"priority": "high"})
		c.try("PUT", base+"/files", M{"files": A{0}, "priority": "skip"})
	}
	for _, v := range list(c.get("/needs-decision")["items"]) {
		c.post(M{"action": "import"}, "/needs-decision/%v/decide", integer(obj(v)["slot_id"]))
	}
	c.post(M{"delete_files": true, "turn_down": true, "search_again": true}, "/downloads/%d/remove", torrent)
	m := outside[0]
	c.post(M{"delete_files": true}, "/downloaders/%v/items/%v/remove", integer(m["downloader_id"]), m["hash"])
	hashes := A{}
	for _, m := range outside {
		if m["protocol"] == "torrent" && integer(m["downloader_id"]) == 1 && m["hash"] != outside[0]["hash"] {
			hashes = append(hashes, m["hash"])
		}
	}
	item := fmt.Sprintf("/downloaders/1/items/%v", hashes[0])
	c.post(M{"urls": A{"udp://tracker.demo:80"}}, item+"/trackers")
	c.put(M{"ref": "udp://tracker.demo:80", "tier": 2}, item+"/trackers")
	c.post(M{"refs": A{"udp://tracker.demo:80"}}, item+"/trackers/remove")
	c.post(M{"action": "pause", "hashes": hashes}, "/downloaders/1/bulk")
	c.post(M{"hashes": hashes, "ratio": 2, "seeding_minutes": -1, "inactive_minutes": -1, "action": "stop"}, "/downloaders/1/share-limits")
	c.post(M{"hashes": hashes, "folder": "/downloads/other"}, "/downloaders/1/location")
	c.post(M{"hashes": hashes, "down": 1_000_000, "up": 0}, "/downloaders/1/speed-limits")
	c.put(M{"down": 5_000_000, "up": 500_000}, "/downloaders/1/speed-limit")
	check(t, truth(c.post(M{"on": true}, "/downloaders/1/slow-mode")["slow_mode"]), "the slow mode is off")
	c.upload("/downloaders/1/torrents", "torrents", "Lake.Footage.torrent", []byte("d4:infod4:name12:Lake.Footageee"))
	c.post(nil, "/downloads/refresh")
	c.post(nil, "/downloads/pause-all")
	c.post(nil, "/downloads/resume-all")
	c.post(nil, "/downloads/matches/run")
	if rows := list(c.get("/downloads/matches")["matches"]); len(rows) > 0 {
		c.post(M{"candidate": "910121"}, "/downloads/matches/%v/pick", integer(obj(rows[0])["id"]))
	}
	c.post(M{"view": "downloads"}, "/live/interest")
}

func TestRequests(t *testing.T) {
	s := testServer()
	c := signedInAs(t, s, "review")
	rows := list(c.get("/asks?state=asked")["asks"])
	check(t, len(rows) == 4, "%d open requests", len(rows))
	for i, v := range rows {
		id := integer(obj(v)["id"])
		c.get("/asks/%d", id)
		c.get("/asks/%d/parts", id)
		if i == 0 {
			c.post(M{"note": "Enjoy"}, "/asks/%d/approve", id)
		} else if i == 1 {
			c.post(M{"note": "Not now"}, "/asks/%d/turn-down", id)
		} else if i == 2 {
			c.del("/asks/%d", id)
		}
	}
	c.post(M{"id": "tmdb:910121", "kind": "movie", "follow": true}, "/asks")
	c.get("/asked-by?title_id=1")
	c.post(M{"filter": "turned_down"}, "/asks/remove")
	c.post(nil, "/messages/read")
	report := c.first("/reports", "reports")
	c.post(M{"reply": "Fixed"}, "/reports/%v/fix", report["id"])
	c.post(nil, "/reports/%v/reopen", report["id"])
	c.post(M{"title_id": 1, "kind": "sound", "note": "Too quiet"}, "/reports")
	c.put(M{"movies_per_week": 3, "shows_per_week": nil, "music_per_week": nil, "folders": M{"movie": 1, "show": 0, "music": 0}}, "/ask-limits/3")
	c.put(M{"movies_per_week": 5}, "/settings/asks")
	c.post(nil, "/settings/asks/streaming-cleanup")
	member := signedInAs(t, s, "marek")
	member.get("/asks?mine=1")
	member.post(M{"id": "tmdb:910121", "kind": "movie"}, "/asks")
	member.refused(403, "POST", "/downloads/pause-all", nil)
	kid := signedInAs(t, s, "pip")
	kid.get("/home")
	kid.get("/explore/tail?type=all&page=1")
}

func TestLibraryTools(t *testing.T) {
	c := owner(t)
	rule := M{"name": "Old ones", "kind": "movie", "library_folder_id": nil, "conditions": M{"added_unwatched_days": 100, "asked_by": A{}}, "grace_days": 7, "never_add": false, "plex_label": false, "state": "on"}
	c.post(rule, "/library/cleanup-rules/preview")
	id := integer(c.post(rule, "/library/cleanup-rules")["id"])
	c.put(rule, "/library/cleanup-rules/%d", id)
	c.get("/library/cleanup-rules/%d/preview", id)
	c.del("/library/cleanup-rules/%d", id)
	c.get("/library/watched-cleanup?days=30&people=")
	held := list(c.get("/holding")["files"])
	check(t, len(held) >= 2, "the holding folder is empty")
	c.post(M{"ids": A{obj(held[0])["id"]}, "how": "swap"}, "/holding/restore")
	c.post(M{"ids": A{obj(held[1])["id"]}}, "/holding/delete")
	c.post(nil, "/holding/clean")
	copies := list(c.get("/library/copies?sort=name&limit=5")["copies"])
	one := obj(copies[0])
	pick := M{"selections": A{M{"file_id": one["file_id"], "version_id": one["version_id"]}}}
	c.post(merge(pick, M{"review_token": c.post(pick, "/library/copies/search/preview")["review_token"]}), "/library/copies/search")
	c.get("/library/stats?kind=movie&fact=resolution&bucket=1080p&after=0")
	c.post(M{"file_ids": A{one["file_id"]}}, "/library/stats/check")
	folder := integer(c.post(M{"path": "/media/kids", "kind": "movie", "label": "Kids"}, "/library-folders")["id"])
	c.put(M{"label": "Kids' movies"}, "/library-folders/%d", folder)
	c.put(M{"path": "/media/kids-movies"}, "/library-folders/%d/path", folder)
	c.post(nil, "/library-folders/%d/check", folder)
	disk := c.get("/library-folders/1/disk-check")
	lost, old := list(disk["gone"]), list(disk["still_missing"])
	check(t, len(lost) == 1 && len(old) == 1, "the disk check finds %d new and %d old missing files", len(lost), len(old))
	c.post(M{"missing": A{obj(lost[0])["file_id"]}, "present": A{}, "look_again": A{obj(old[0])["file_id"]}, "remove": A{}, "mounted": true}, "/library-folders/1/disk-check")
	disk = c.get("/library-folders/1/disk-check")
	check(t, len(list(disk["gone"])) == 0 && len(list(disk["still_missing"])) == 1, "the disk check changed nothing")
	c.post(M{}, "/library-folders/1/scan")
	wait(10 * time.Second)
	c.post(M{}, "/library-folders/1/scan")
	c.post(M{"folders": A{M{"folder": "Aurora Protocol (2025)", "id": "tmdb:910121"}}, "follow": false}, "/library-folders/1/adopt")
	tidy := c.get("/library-folders/1/tidy")
	c.post(M{"hash": tidy["hash"]}, "/library-folders/1/tidy")
	wait(10 * time.Second)
	c.post(nil, "/library-folders/1/tidy/undo")
	c.del("/library-folders/%d", folder)
	c.put(M{"extra_folders": A{"/downloads/extra"}, "watch_folders": A{}}, "/settings/import-folders")
	c.put(M{"on": true, "types": A{"srt", "nfo"}}, "/settings/side-files")
	c.put(M{"on": true}, "/settings/hands-off")
	c.put(M{"on": false}, "/settings/hands-off")
	c.post(M{"path": "/downloads"}, "/manual-import/folders")
	files := list(c.post(M{"path": "/downloads/by-hand"}, "/manual-import/scan")["files"])
	check(t, len(files) > 1, "nothing to import by hand")
	guess := obj(obj(files[0])["guess"])
	c.post(M{"items": A{M{"path": obj(files[0])["path"], "title_id": guess["title_id"], "slot_id": guess["slot_id"], "mode": "move", "replace": true}}}, "/manual-import")
	c.put(M{"rename_on_import": true, "file_pattern": "{title} ({year}) {quality}"}, "/settings/naming")
	c.post(M{"file_pattern": "{title}"}, "/settings/naming/example")
	c.put(M{"holding_days": 14}, "/settings/files")
	draft := M{"name": "Family", "kind": "trakt_list", "title_kind": "movie", "ref": "noor/family", "library_folder_id": 1, "pick_rules_id": 1, "keep_up_to_date": true, "search_on_add": false,
		"make_requests": false, "seasons": "all", "new_seasons": "all", "enabled": true, "sync_every_hours": 12}
	outside := integer(c.post(draft, "/outside-lists")["id"])
	c.put(draft, "/outside-lists/%d", outside)
	c.post(nil, "/outside-lists/%d/sync", outside)
	wait(10 * time.Second)
	check(t, strings.Contains(fmt.Sprint(c.get("/outside-lists")), "1 added"), "the list adds nothing")
	c.del("/outside-lists/%d", outside)
	for _, key := range []string{"trakt-key", "mdblist-key"} {
		c.put(M{"key": "abcdef"}, "/settings/"+key)
	}
	c.put(M{"token": "abcdef"}, "/settings/trakt-token")
	c.put(M{"secret": "abcdef"}, "/settings/trakt-secret")
	c.post(nil, "/settings/trakt-signin")
	wait(6 * time.Second)
	c.post(nil, "/settings/trakt-signin/check")
	c.del("/settings/trakt-signin")
	never := integer(c.post(M{"kind": "movie", "tmdb_id": "910004", "name": "Paper Moons"}, "/never-add")["id"])
	c.del("/never-add/%d", never)
	c.put(M{"artwork_gb": 5}, "/storage/limits")
	c.post(M{"part": "artwork", "days": 0}, "/storage/clear")
	c.post(nil, "/storage/compact")
	c.put(M{"on": true}, "/storage-groups")
	c.get("/storage-groups/place?kind=movie")
	group := integer(c.post(M{"name": "Shows", "strategy": "most_free", "library_folder_ids": A{2}}, "/storage-groups")["id"])
	c.put(M{"name": "TV"}, "/storage-groups/%d", group)
	c.del("/storage-groups/%d", group)
	c.get("/events?kind=import_done&limit=5")
}

func TestSettings(t *testing.T) {
	c := owner(t)
	rules := c.first("/pick-rules", "pick_rules")
	detail := c.get("/pick-rules/%v", rules["id"])
	made := integer(c.post(M{"name": "Mine", "kinds": A{"movie"}, "body": detail["body"]}, "/pick-rules")["id"])
	c.put(M{"name": "Mine too", "kinds": A{"movie"}, "body": detail["body"]}, "/pick-rules/%d", made)
	profile := c.first("/trash/profiles?app=radarr", "profiles")
	c.post(M{"app": "radarr", "profile_id": profile["id"]}, "/pick-rules/%d/trash", made)
	c.del("/pick-rules/%d", made)
	trait := integer(c.post(M{"name": "Lantern", "match": "any", "terms": A{"LANTERN"}}, "/own-traits")["id"])
	c.put(M{"name": "Lanterns", "match": "any", "terms": A{"LANTERN"}}, "/own-traits/%d", trait)
	c.del("/own-traits/%d", trait)
	c.post(M{"name": "Harbor.Lights.2019.1080p.BluRay.x264-DEMO", "size": 9_000_000_000, "pick_rules_id": 1}, "/releases/name-check")

	client := integer(c.post(M{"name": "Spare", "kind": "transmission", "url": "http://transmission.demo:9091", "username": "demo", "secret": "x"}, "/downloaders")["id"])
	for _, path := range []string{"", "/test", "/pause", "/resume"} {
		if path == "" {
			c.put(M{"name": "Spare client"}, "/downloaders/%d", client)
		} else {
			c.post(nil, "/downloaders/%d%s", client, path)
		}
	}
	c.get("/downloaders/%d/categories", client)
	c.post(M{"category": "movies", "name": "movies"}, "/downloaders/%d/category", client)
	attempt := c.first("/downloaders/1/attempts", "attempts")
	c.post(nil, "/downloaders/1/attempts/%v/abandon", integer(attempt["id"]))
	c.post(M{"name": "Offline", "url": "http://offline.demo"}, "/downloaders/%d/test", client)
	c.del("/downloaders/%d", client)
	c.put(M{"stalled_after_hours": 6}, "/settings/downloaders")
	c.post(M{"kind": "qbittorrent", "url": "http://qbittorrent.demo", "password": "x"}, "/migrate/key-lookup")

	source := integer(c.post(M{"name": "New Index", "format": "torznab", "protocol": "torrent", "url": "http://new.demo/api", "api_key": "x", "kinds": A{"movie"}, "tags": A{}, "min_seeders": 1, "priority": 25,
		"use_for": M{"feed": true, "auto_search": true, "hand_search": true}}, "/sources")["id"])
	c.put(M{"name": "Newer Index", "url": "http://new.demo/api"}, "/sources/%d", source)
	for _, action := range []string{"test", "try", "pause", "resume"} {
		c.post(nil, "/sources/%d/%s", source, action)
	}
	c.get("/sources/%d/stats?days=30", source)
	hall := integer(c.post(M{"name": "Lantern Hall", "format": "site", "site": "lanternhall", "site_user": "ana", "site_login": "passkey", "protocol": "torrent", "url": "https://lanternhall.demo", "api_key": "x",
		"kinds": A{"movie"}, "use_for": M{"feed": true}}, "/sources")["id"])
	step := obj(c.post(M{}, "/sources/%d/test", hall)["sign_in"])["step"]
	check(t, truth(c.post(M{"sign_in": M{"step": step, "code": "000000"}}, "/sources/%d/test", hall)["ok"]), "the site does not sign in")
	c.del("/sources/%d", hall)
	c.del("/sources/%d", source)
	c.post(M{"query": "harbor", "kind": "movie"}, "/sources/check")
	bridge := M{"kind": "prowlarr", "url": "http://prowlarr.demo:9696", "key": "x"}
	c.post(bridge, "/bridges/test")
	b := integer(c.post(bridge, "/bridges")["id"])
	if b == 0 {
		b = integer(c.first("/bridges", "bridges")["id"])
	}
	c.post(nil, "/bridges/%d/check", b)
	c.del("/bridges/%d?keep_sources=true", b)

	for path, body := range map[string]M{"/settings/search": {"feed_check_minutes": 30}, "/settings/title-defaults": {"movie": M{"pick_rules_id": 1}}, "/settings/release-gate": {"release_gate": "released"},
		"/settings/shows": {"new_seasons": "all"}, "/settings/proxy": {"type": "none"}, "/settings/ui": {"autoplay_trailers": false}, "/settings/alerts": {"pack_alerts": "one"},
		"/settings/health": {"every_minutes": 15}, "/settings/watch-history": {"enabled": true}, "/settings/plex-labels": {"enabled": true}, "/settings/default-tracks": {"enabled": true},
		"/settings/url-base": {"url_base": ""}, "/settings/ai": {"enabled": true}, "/settings/old-app-api": {"enabled": true}, "/settings/subtitles": {"batch": 50},
		"/settings/subtitles/translator": {"kind": "libretranslate", "url": "http://translate.demo", "model": ""}, "/backups/settings": {"preset": "daily"}, "/app/update/mode": {"mode": "notify"},
		"/schedules/backup": {"every_s": 86400}, "/settings/metadata": {"mode": "own", "keys": M{"tmdb_token": "abc"}}} {
		if path == "/schedules/backup" {
			path = "/schedules/" + str(c.first("/schedules", "schedules")["kind"])
		}
		c.put(body, path)
	}
	c.post(M{"key": "tmdb_token", "value": "abc"}, "/settings/metadata/test")
	c.post(nil, "/settings/subtitles/translator/test")
	c.post(nil, "/settings/plex-labels/run")
	c.post(nil, "/settings/old-app-api/keys/movies")
	c.del("/settings/old-app-api/keys/movies")
	c.post(nil, "/schedules/%v/run", c.first("/schedules", "schedules")["kind"])
	server := integer(c.post(M{"name": "Cabin", "kind": "emby", "url": "http://emby.demo:8096", "token": "x"}, "/media-servers")["id"])
	c.put(M{"name": "Cabin Emby"}, "/media-servers/%d", server)
	c.post(nil, "/media-servers/%d/test", server)
	c.get("/media-servers/%d/libraries", server)
	c.put(M{"keys": A{"1"}}, "/media-servers/%d/owned", server)
	c.del("/media-servers/%d", server)
	site := integer(c.post(M{"name": "Spare site", "kind": "subdl", "url": "https://subs.demo", "priority": 3}, "/subtitle-sites")["ID"])
	c.put(M{"name": "Spare", "enabled": false}, "/subtitle-sites/%d", site)
	c.post(nil, "/subtitle-sites/%d/test", site)
	c.del("/subtitle-sites/%d", site)
	alert := integer(c.post(M{"name": "Mail", "kind": "email", "smtp_host": "smtp.demo", "moments": A{"health"}}, "/alerts")["id"])
	c.put(M{"name": "Mails"}, "/alerts/%d", alert)
	c.post(nil, "/alerts/%d/test", alert)
	c.del("/alerts/%d", alert)
	backup := str(c.post(nil, "/backups")["name"])
	status, zip, _ := c.send("GET", "/backups/"+backup, "", nil)
	check(t, status == 200 && bytes.HasPrefix(zip, []byte("PK")), "the backup is not a zip file")
	c.record("GET", "/backups/"+backup, nil)
	c.upload("/backups/restore", "file", "backup.zip", zip)
	c.del("/backups/%s", backup)
	for _, path := range []string{"/system/key-kit"} {
		status, _, _ := c.send("POST", path, "application/json", []byte("{}"))
		check(t, status == 200, "%s: %d", path, status)
		c.record("POST", path, nil)
	}
	c.post(nil, "/health/checks/run")
	c.get("/logs?level=warning&q=&limit=20")
	c.post(nil, "/links/downloader/1/restart")
	for _, action := range []string{"pause", "resume", "restart"} {
		c.post(nil, "/stages/%s/%s", strings.TrimPrefix(stageKey(c), "stage:"), action)
	}
	confirm := func(path string) {
		first := c.post(M{}, path)
		c.post(M{"confirm": first["confirm"]}, path)
	}
	confirm("/parts/music/off")
	c.refused(409, "GET", "/titles/"+fmt.Sprint(musicTitle(c))+"/albums", nil)
	c.post(nil, "/parts/music/on")
	confirm("/parts/music/restart")
	c.post(nil, "/app/update/check")
	c.try("POST", "/app/update/install", nil)
	c.try("POST", "/app/update/go-back", nil)
	confirm("/app/restart")
	confirm("/app/safe-mode")
	confirm("/app/shutdown")
}

func musicTitle(c *client) int {
	for _, t := range worldOf(c).titles {
		if t.kind == "artist" {
			return t.id
		}
	}
	return 0
}

func stageKey(c *client) string {
	for _, v := range list(c.get("/health/states")["states"]) {
		if key := str(obj(v)["key"]); strings.HasPrefix(key, "stage:") {
			return key
		}
	}
	return ""
}

func (c *client) upload(path, field, name string, data []byte) {
	c.t.Helper()
	var b bytes.Buffer
	w := multipart.NewWriter(&b)
	part, _ := w.CreateFormFile(field, name)
	part.Write(data)
	w.Close()
	method := "POST"
	if strings.HasPrefix(path, "/account/") {
		method = "PUT"
	}
	status, raw, _ := c.send(method, path, w.FormDataContentType(), b.Bytes())
	if status >= 300 {
		c.t.Errorf("%s %s: %d %s", method, path, status, raw)
		return
	}
	var v any
	json.Unmarshal(raw, &v)
	c.record(method, path, v)
}

func TestSubtitles(t *testing.T) {
	c := owner(t)
	sheet := c.get("/titles/1/subtitles")
	file := obj(list(sheet["files"])[0])
	fid := integer(file["file_id"])
	c.put(M{"languages": A{M{"language": "en", "hearing_impaired": "normal", "forced": false}, M{"language": "fr", "hearing_impaired": "hi", "forced": false},
		M{"language": "it", "hearing_impaired": "normal", "forced": false}}}, "/titles/1/subtitle-wish")
	choice := M{}
	for _, v := range list(c.post(nil, "/files/%d/subtitles/choices", fid)["outcomes"]) {
		if m := obj(v); obj(m["want"])["language"] == "fr" {
			choice = obj(list(m["choices"])[0])
		}
	}
	c.post(M{"site": choice["site"], "key": choice["key"]}, "/files/%d/subtitles/choose", fid)
	row := func(language string) M {
		for _, v := range list(obj(list(c.get("/titles/1/subtitles")["files"])[0])["subtitles"]) {
			if m := obj(v); m["language"] == language {
				return m
			}
		}
		return M{}
	}
	fr := integer(row("fr")["ID"])
	check(t, row("fr")["state"] == "present", "the chosen subtitle is not there: %v", row("fr"))
	c.post(M{"offset_ms": 500}, "/subtitles/%d/sync", fr)
	c.post(nil, "/subtitles/%d/sync/undo", fr)
	c.post(nil, "/subtitles/%d/clean", fr)
	c.post(M{"reason": "wrong film"}, "/subtitles/%d/turn-down", fr)
	c.post(nil, "/titles/1/subtitles/clean?found=true")
	c.refused(409, "POST", fmt.Sprintf("/files/%d/subtitles/translate", fid), M{"language": "it", "source": "built_in"})
	c.put(M{"kind": "libretranslate", "url": "http://translate.demo", "model": "", "built_in_auto": false}, "/settings/subtitles/translator")
	c.post(M{"language": "it", "source": "built_in", "from": "en"}, "/files/%d/subtitles/translate", fid)
	wait(6 * time.Second)
	c.get("/home")
	check(t, row("it")["made"] == "translated", "nothing was translated: %v", row("it"))
	missing := c.get("/subtitles/missing?limit=100&offset=0")
	check(t, integer(missing["total"]) > 3, "no missing subtitles: %v", missing["total"])
	c.post(M{"file_id": obj(list(missing["missing"])[0])["file_id"]}, "/subtitles/search")
	jobs := c.post(M{}, "/subtitles/missing/search")
	check(t, integer(jobs["queued"]) > 0, "no subtitle search was queued")
	wait(20 * time.Second)
	names := c.get("/subtitles/missing?titles_only=1")
	check(t, len(list(names["titles"])) > 0 && names["missing"] == nil, "titles_only answers more than the titles")
	check(t, c.get("/subtitles/missing?kind=episode&titles=0")["titles"] == nil, "titles=0 answers the titles")
	after := c.get("/subtitles/missing?limit=100&offset=0")
	check(t, integer(after["total"]) < integer(missing["total"]), "the subtitle search finds nothing")
	c.post(nil, "/subtitles/clean?found=true")
	c.put(M{"inherit": true}, "/titles/1/subtitle-wish")
}

func TestAccount(t *testing.T) {
	s := testServer()
	c := signedInAs(t, s, "review")
	c.put(M{"display_name": "Noor"}, "/my/profile")
	c.put(M{"language": "de"}, "/my/language")
	c.put(M{"opens_on": "library"}, "/my/opens-on")
	c.put(M{"email": "noor@example.com", "discord_id": "", "new_episodes": false}, "/my/alerts")
	c.put(M{"library.view.movies": "list"}, "/my/views")
	c.get("/users/2/avatar")
	png, err := os.ReadFile("../store/icon.png")
	if err != nil {
		png = []byte("\x89PNG\r\n\x1a\n0000000000000000")
	}
	c.upload("/account/avatar", "file", "me.png", png)
	c.del("/account/avatar")
	c.get("/auth/sessions")
	c.refused(400, "POST", "/auth/password", M{"current": "wrong", "new": "long-enough"})
	c.post(M{"current": "holyarrs-demo", "new": "long-enough"}, "/auth/password")
	c.post(nil, "/auth/two-factor/setup")
	c.post(M{"code": demoCode}, "/auth/two-factor/enable")
	c.post(M{"code": demoCode}, "/auth/two-factor/backup-codes")
	c.post(M{"code": demoCode}, "/auth/two-factor/disable")
	again := &client{t: t, s: s}
	again.csrf = str(again.post(M{"name": "review", "password": "long-enough"}, "/auth/login")["csrf"])
	check(t, again.get("/my/profile")["display_name"] == "Noor", "a changed password does not lead back to the same data")
	rows := list(c.get("/auth/sessions")["sessions"])
	check(t, len(rows) == 2, "%d sessions", len(rows))
	for _, v := range rows {
		if m := obj(v); !truth(m["current"]) {
			c.del("/auth/sessions/%v", m["id"])
		}
	}
	again.refused(401, "GET", "/auth/me", nil)
	c.del("/auth/sessions")

	made := c.post(M{"device": "Living room TV"}, "/auth/app-tokens")
	tv := &client{t: t, s: s, key: str(made["token"])}
	tv.get("/home")
	check(t, tv.get("/auth/me")["via"] == "api_key", "the TV does not see its own sign-in")
	tv.refused(403, "GET", "/ai/approvals", nil)
	tv.refused(403, "GET", "/settings/files", nil)
	c.del("/auth/app-tokens/%v", integer(made["id"]))
	tv.refused(401, "GET", "/home", nil)

	c.post(M{}, "/auth/plex/my-link/start")
	pin := c.post(M{}, "/auth/plex/my-link/start")["id"]
	c.post(M{"id": pin}, "/auth/plex/my-link/finish")
	wait(4 * time.Second)
	c.post(M{"id": pin}, "/auth/plex/my-link/finish")
	c.del("/auth/plex/my-link")
	c.post(M{"name": "noor", "password": "x"}, "/auth/media-link/2")
	c.del("/auth/media-link/jellyfin")
	c.post(M{"password": "long-enough"}, "/auth/reauth")
	key := c.post(M{"label": "Script", "scopes": A{"all"}}, "/auth/keys")
	script := &client{t: t, s: s, key: str(key["key"])}
	script.get("/home")
	c.put(M{"mcp_groups": A{"see"}}, "/auth/keys/%v", integer(key["id"]))
	check(t, len(list(c.get("/auth/keys")["keys"])) > len(list(c.get("/auth/keys?mine=1")["keys"])), "the owner sees only their own keys")
	member := signedInAs(t, s, "marek")
	own := member.post(M{"label": "Widget", "scopes": A{"read"}}, "/auth/keys")
	check(t, len(list(member.get("/auth/keys")["keys"])) == 1, "a member sees keys of others")
	member.del("/auth/keys/%v", integer(own["id"]))
	c.del("/auth/keys/%v", integer(key["id"]))
	script.refused(401, "GET", "/home", nil)
	c.get("/auth/ai-connect?client_id=demo&redirect_uri=http%3A%2F%2Flocalhost%2Fdone&state=1")
	c.post(M{"query": "client_id=demo&redirect_uri=http%3A%2F%2Flocalhost%2Fdone&state=1"}, "/auth/ai-connect")
	c.post(M{"allow": true}, "/ai/approvals/%v", c.first("/ai/approvals", "approvals")["token"])

	wait(proofLasts)
	v := c.refused(403, "POST", "/auth/keys", M{"label": "x"})
	check(t, v["code"] == "reauth", "no password prompt before a risky change")
	c.post(M{"password": "long-enough"}, "/auth/reauth")
	c.post(M{"kind": "oidc", "issuer": "https://sso.demo"}, "/auth/sso/test")
	c.put(M{"password": "long-enough", "on": true, "issuer": "https://sso.demo", "client_id": "acolyte", "client_secret": "x", "public_client": false, "redirect_url": "", "allow_join": false,
		"confirm_everyone": false, "groups_claim": "", "group_roles": ""}, "/auth/sso")
	c.get("/auth/sso")
	c.put(M{"min_password_length": 6, "plex": M{"on": true, "join": "list", "allow": "a"}}, "/auth/settings")
	pin = c.post(nil, "/auth/plex/link/start")["id"]
	c.post(M{"id": pin}, "/auth/plex/link/finish")
	wait(4 * time.Second)
	c.post(M{"id": pin}, "/auth/plex/link/finish")
	c.get("/auth/plex/servers")
	c.del("/auth/plex/link")
	c.post(M{"url": "http://jellyfin.demo:8096"}, "/auth/media-server/jellyfin/test")
}

func TestPeople(t *testing.T) {
	s := testServer()
	c := signedInAs(t, s, "review")
	c.put(M{"perms": A{"ask", "auto_approve"}}, "/users/new-people")
	check(t, integer(c.post(nil, "/users/new-people/apply")["changed"]) > 0, "nobody was changed")
	c.put(M{"role": "admin", "perms": A{"ask", "approve"}}, "/users/3")
	c.put(M{"account": "j2", "server": 2}, "/users/3/media-link")
	c.del("/users/3/media-link/jellyfin")
	c.post(M{"password": "brand-new-one"}, "/users/3/password")
	c.post(nil, "/users/4/two-factor/reset")
	c.get("/users/2/app-tokens")
	c.del("/users/3/app-tokens/%v", integer(c.first("/users/3/app-tokens", "app_tokens")["id"]))
	c.del("/users/2/sessions/%v", c.first("/users/2/sessions", "sessions")["id"])
	c.post(nil, "/users/2/sessions/end-all")
	for _, w := range s.allWorlds() {
		w.user(4)["sso_links"] = A{M{"kind": "oidc", "issuer": "https://sso.demo", "name": "iris", "created_at": iso(clock())}}
		w.user(1)["sso_links"] = A{M{"kind": "oidc", "issuer": "https://sso.demo", "name": "noor", "created_at": iso(clock())}}
	}
	c.get("/auth/sso/links")
	c.get("/users")
	c.post(M{"kind": "oidc", "issuer": "https://sso.demo"}, "/users/4/sso/unlink")
	c.post(M{"kind": "oidc", "issuer": "https://sso.demo"}, "/auth/sso/unlink")
	people := list(c.post(M{"name": "a", "password": "b"}, "/auth/import/jellyfin/preview")["people"])
	made := c.post(M{"people": A{M{"id": obj(people[1])["id"]}, M{"id": obj(people[2])["id"], "kid": true}}}, "/auth/import/jellyfin")
	check(t, len(list(made["made"])) == 2, "people were not imported: %v", made)
	c.del("/users/5")
	c.refused(403, "DELETE", "/users/1", nil)

	invite := c.post(M{"role": "member", "perms": A{"ask"}, "note": "Hello", "days": 7, "max_uses": 4, "max_rating": "", "rating_country": ""}, "/users/invites")
	token := strings.TrimPrefix(str(invite["path"]), "/invite/")
	guest := &client{t: t, s: s}
	guest.get("/auth/invites/%s", token)
	guest.csrf = str(guest.post(M{"name": "Neighbour", "password": "long-enough"}, "/auth/invites/%s", token)["csrf"])
	guest.get("/home")
	guest = &client{t: t, s: s}
	guest.post(M{"name": "sam", "password": "x"}, "/auth/invites/%s/media-server/jellyfin", token)
	guest = &client{t: t, s: s}
	pin := guest.post(nil, "/auth/invites/%s/plex/start", token)["id"]
	guest.post(M{"id": pin}, "/auth/invites/%s/plex/finish", token)
	wait(4 * time.Second)
	guest.post(M{"id": pin}, "/auth/invites/%s/plex/finish", token)
	c.del("/users/invites/%v", invite["id"])
	guest.refused(404, "GET", "/auth/invites/"+token, nil)
}

func TestMove(t *testing.T) {
	c := owner(t)
	source := M{"kind": "radarr", "url": "http://radarr.demo:7878", "key": "abc", "allow_local_network": true}
	c.post(source, "/migrate/probe")
	c.refused(502, "POST", "/migrate/probe", M{"kind": "radarr", "url": "http://offline.demo", "key": "abc"})
	c.post(M{}, "/migrate/find")
	c.post(source, "/migrate/read")
	seerr := M{"kind": "seerr", "url": "http://seerr.demo:5055", "key": "abc"}
	c.post(merge(M{"add": A{"http://sonarr.demo:8989"}}, seerr), "/migrate/linked")
	read := c.post(seerr, "/migrate/read")
	first, second := 0, integer(obj(read["snapshot"])["id"])
	for _, v := range list(read["linked"]) {
		if m := obj(obj(v)["snapshot"]); m["kind"] == "radarr" {
			first = integer(m["id"])
		}
	}
	c.get("/migrate/snapshots/%d", first)
	brought := list(c.post(M{"snapshots": A{first}}, "/migrate/downloaders")["downloaders"])
	check(t, len(brought) == 1, "no downloader was brought")
	c.get("/migrate/saved-keys")
	check1 := func(path string, body M) M {
		id := c.post(body, path)["check_id"]
		c.get("/migrate/checks/%v", id)
		wait(8 * time.Second)
		return c.get("/migrate/checks/%v", id)
	}
	body := M{"snapshots": A{first, second}, "path_rules": A{}, "skip": A{}}
	plan := check1("/migrate/plan", body)
	check(t, plan["state"] == "done" && len(list(plan["suggested_path_rules"])) >= 1, "no plan: %v", plan)
	body["path_rules"] = plan["suggested_path_rules"]
	body["people"] = M{"person:seerr:noor": "owner", "person:seerr:lena": "merge"}
	dry := check1("/migrate/dry-run", body)
	counts := obj(obj(dry["report"])["counts"])
	check(t, integer(counts["create"]) > 5 && integer(counts["not_found"]) == 1, "the test run: %v", counts)
	before := len(list(c.get("/titles?grid=1")["titles"]))
	move := c.post(merge(M{"plan_hash": dry["plan_hash"]}, body), "/migrate/moves")
	id := integer(obj(move["move"])["id"])
	wait(3 * time.Second)
	running := c.get("/migrate/moves/%d", id)
	check(t, num(running["progress"]) > 0 && num(running["progress"]) < 1, "no progress: %v", running["progress"])
	wait(time.Minute)
	check(t, obj(c.get("/migrate/moves/%d", id)["move"])["state"] == "done", "the move does not end")
	after := len(list(c.get("/titles?grid=1")["titles"]))
	check(t, after > before, "no title came over")
	status, text, _ := c.send("GET", fmt.Sprintf("/migrate/moves/%d/report", id), "", nil)
	check(t, status == 200 && bytes.Contains(text, []byte("simulated")), "the report: %d %s", status, text)
	c.record("GET", fmt.Sprintf("/migrate/moves/%d/report", id), nil)
	c.post(nil, "/migrate/moves/%d/undo", id)
	wait(time.Minute)
	c.get("/migrate/moves")
	check(t, len(list(c.get("/titles?grid=1")["titles"])) == before, "the undo leaves titles behind")
	c.del("/migrate/moves/%d", id)
	c.del("/migrate/snapshots/%d", first)
}

func TestZEveryEndpointAnswered(t *testing.T) {
	if f := flag.Lookup("test.run"); f != nil && f.Value.String() != "" {
		t.Skip("only part of the tests ran")
	}
	missing := []string{}
	for _, key := range appEndpoints(t) {
		if len(answered[key]) == 0 {
			missing = append(missing, key)
		}
	}
	sort.Strings(missing)
	if len(missing) > 0 {
		t.Errorf("%d endpoints never answered with success:\n%s", len(missing), strings.Join(missing, "\n"))
	}
}
