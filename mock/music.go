package main

import (
	"bytes"
	"fmt"
	"image"
	"image/color"
	"image/jpeg"
	"math"
	"strings"
	"time"
)

type Artist struct {
	MBID, Name, Kind, Country, Genre, Bio string
	Since                                 int
	Listeners                             int
	Albums                                []*CatalogAlbum
}

type CatalogAlbum struct {
	MBID, Name, Kind, Date string
	Secondary              []string
	Artist                 *Artist
	Tracks                 []*Track
}

type Track struct {
	number, ms int
	name       string
}

type Album struct {
	*CatalogAlbum
	name, date string
	id         int
	title      *Title
	included   bool
	keep       bool
	pressing   int
}

var (
	artists   []*Artist
	artistBy  = map[string]*Artist{}
	albumBy   = map[string]*CatalogAlbum{}
	genreList = []string{"Indie Folk", "Synth Pop", "Jazz", "Ambient", "Rock", "Soul"}
)

func uuidOf(text string) string {
	a, b, c, d := hash("a", text), hash("b", text), hash("c", text), hash("d", text)
	return fmt.Sprintf("%08x-%04x-4%03x-8%03x-%08x%04x", a, b&0xffff, b>>16&0xfff, c&0xfff, d, c>>12&0xffff)
}

func init() {
	type albumSeed struct {
		name, kind string
		ago        int
		secondary  string
	}
	seeds := []struct {
		name, kind, country, genre string
		since, listeners           int
		bio                        string
		albums                     []albumSeed
	}{
		{"The Paper Lanterns", "Group", "CH", "Indie Folk", 2011, 2_340_000,
			"The Paper Lanterns are a four-piece from a lakeside town who record in a disused boathouse and tour by train whenever they can.",
			[]albumSeed{{"Boathouse Songs", "album", 2900, ""}, {"Winter Timetable", "album", 1720, ""}, {"Lake Effect", "ep", 1100, ""},
				{"Small Hours Atlas", "album", 420, ""}, {"Live at the Ferry Hall", "album", 210, "live"}, {"A Longer Shore", "album", -38, ""}}},
		{"Neon Harbor", "Group", "NO", "Synth Pop", 2015, 5_120_000,
			"Neon Harbor write bright synth pop about ships that never arrive. The duo met while repairing the same broken keyboard.",
			[]albumSeed{{"Signal Lights", "album", 2300, ""}, {"Night Ferry", "album", 1300, ""}, {"Night Ferry (Remixes)", "album", 1100, "remix"},
				{"Chrome Weather", "album", 300, ""}, {"Afterglow", "single", 12, ""}}},
		{"Odette Vance Trio", "Group", "FR", "Jazz", 1998, 640_000,
			"Pianist Odette Vance has led her trio for more than two decades, with one rule: nobody rehearses the last tune.",
			[]albumSeed{{"Blue Staircase", "album", 6900, ""}, {"Rooms Without Corners", "album", 4100, ""}, {"The Last Tune", "album", 900, ""}}},
		{"Halden Quarry", "Group", "GB", "Rock", 2006, 1_870_000,
			"Halden Quarry are named after the pit behind the drummer's house, where the first three albums were recorded.",
			[]albumSeed{{"Gravel", "album", 6400, ""}, {"Echo Pit", "album", 5200, ""}, {"Limestone Heart", "album", 3100, ""},
				{"Collected Rubble", "album", 1500, "compilation"}, {"Daylight Shift", "album", 90, ""}}},
		{"Mira Solenne", "Person", "IT", "Soul", 2017, 7_480_000,
			"Mira Solenne sings in three languages and writes in a fourth. Her second record was finished in a hotel lift.",
			[]albumSeed{{"Open Window", "album", 1900, ""}, {"Third Floor", "album", 640, ""}, {"Warm Static", "ep", 8, ""}}},
		{"Slow Cartography", "Person", "IS", "Ambient", 2009, 410_000,
			"Slow Cartography is the work of one person, two tape machines and a great deal of coastline.",
			[]albumSeed{{"Tidal Rooms", "album", 4700, ""}, {"Maps of Quiet", "album", 2600, ""}, {"Northern Interval", "album", 150, ""}}},
		{"Juniper Static", "Group", "US", "Indie Folk", 2018, 980_000,
			"Juniper Static play old songs that did not exist before they played them.",
			[]albumSeed{{"Porch Theory", "album", 1500, ""}, {"Field Lights", "album", 25, ""}}},
		{"Kasimir & the Lifts", "Group", "PL", "Rock", 2013, 720_000,
			"Kasimir & the Lifts began as a wedding band and never quite stopped being one.",
			[]albumSeed{{"Going Up", "album", 3300, ""}, {"Between Floors", "album", 1200, ""}, {"Out of Order", "album", -12, ""}}},
	}
	first := []string{"Paper", "Harbour", "Silver", "Late", "Quiet", "Copper", "Winter", "Open", "Northern", "Slow", "Glass", "Second", "Bright", "Hollow"}
	second := []string{"Rain", "Signals", "Station", "Orchard", "Letters", "Tide", "Windows", "Engines", "Morning", "Distance", "Lanterns", "Street", "Season", "Weather"}
	today := time.Now().UTC()
	for _, seed := range seeds {
		a := &Artist{MBID: uuidOf("artist" + seed.name), Name: seed.name, Kind: seed.kind, Country: seed.country, Genre: seed.genre, Bio: seed.bio,
			Since: seed.since, Listeners: seed.listeners}
		for _, s := range seed.albums {
			al := &CatalogAlbum{MBID: uuidOf("album" + seed.name + s.name), Name: s.name, Kind: s.kind, Date: day(today.AddDate(0, 0, -s.ago)), Artist: a,
				Secondary: []string{}}
			if s.secondary != "" {
				al.Secondary = append(al.Secondary, s.secondary)
			}
			count := map[string]int{"album": 9 + hash(s.name)%4, "ep": 5, "single": 1}[s.kind]
			used := map[string]bool{}
			for n := 1; n <= count; n++ {
				h := hash(seed.name, s.name, n)
				name := pick(first, h) + " " + pick(second, h/17)
				for used[name] {
					h++
					name = pick(first, h) + " " + pick(second, h/3)
				}
				if n == 1 {
					name = s.name
				}
				used[name] = true
				al.Tracks = append(al.Tracks, &Track{number: n, name: name, ms: 150_000 + h%170_000})
			}
			a.Albums = append(a.Albums, al)
			albumBy[al.MBID] = al
		}
		artists = append(artists, a)
		artistBy[a.MBID] = a
	}

	on("GET /music-trending/art/{kind}/{mbid}", func(c *Ctx) any { return cover(c.path("mbid"), c.path("kind") == "wide") })
	on("GET /music/genre-art/{slug}", func(c *Ctx) any { return cover(c.path("slug"), false) })
	on("GET /albums/{id}/cover", func(c *Ctx) any {
		if a := c.w.album(c.id("id")); a != nil {
			return cover(a.MBID, false)
		}
		return notFound()
	})
	on("GET /music/artists/{mbid}", artistPage)
	on("GET /music/albums/{mbid}", albumPage)
	on("GET /artists/lookup", func(c *Ctx) any {
		term := strings.TrimPrefix(c.q("term"), "mbid:")
		found := A{}
		for _, a := range artists {
			if term == a.MBID || (len(term) > 0 && strings.Contains(strings.ToLower(a.Name), strings.ToLower(term))) {
				found = append(found, c.lookupArtist(a, c.q("albums") != ""))
			}
		}
		return M{"artists": found, "pending": false}
	})
	on("GET /explore/music", func(c *Ctx) any { return c.musicPage("", "") })
	on("GET /music/genre/{slug}", func(c *Ctx) any { return c.musicPage("genre", c.path("slug")) })
	on("GET /music/browse/{kind}/{slug}", func(c *Ctx) any { return c.musicPage(c.path("kind"), c.path("slug")) })
	on("GET /explore/music/rising", func(c *Ctx) any {
		return M{"id": "rising", "type": "songs", "title": c.L("Rising songs", "Aufsteigende Songs"), "reason": "", "shape": "song", "items": c.songCards(8)}
	})
	on("GET /music/browse-tiles", func(c *Ctx) any {
		genres := A{}
		for i, g := range genreList {
			genres = append(genres, M{"key": "genre:" + slug(g), "name": g, "href": "/music/genre/" + slug(g), "hue": i * 60, "covers": c.genreCovers(g)})
		}
		moods := A{}
		for i, m := range [][2]string{{"Rainy evening", "Regenabend"}, {"Long drive", "Lange Fahrt"}, {"Focus", "Konzentration"}} {
			moods = append(moods, M{"key": "mood:" + slug(m[0]), "name": c.L(m[0], m[1]), "href": "/music/browse/mood/" + slug(m[0]), "hue": 40 + i*90,
				"covers": c.genreCovers(genreList[(i*2)%len(genreList)])})
		}
		return M{"kid": false, "explore": genres[:4], "sections": A{
			M{"id": "genres", "title": c.L("Genres", "Genres"), "tiles": genres},
			M{"id": "moods", "title": c.L("Moods", "Stimmungen"), "tiles": moods}}}
	})
	on("GET /explore/new/music", func(c *Ctx) any {
		fresh, coming := A{}, A{}
		for _, al := range newestAlbums() {
			card := c.albumCard(al)
			if al.upcoming(c.w.last) {
				coming = append(coming, card)
			} else if len(fresh) < 10 {
				fresh = append(fresh, card)
			}
		}
		return M{"kid": false, "building": false, "hero": fresh[:3], "genres": anys(genreList), "rows": A{
			M{"id": "new", "type": "new", "title": c.L("New albums", "Neue Alben"), "shape": "square", "items": fresh},
			M{"id": "coming", "type": "coming", "title": c.L("Coming soon", "Demnächst"), "shape": "square", "items": coming}}}
	})
	follow := func(on bool) Handler {
		return func(c *Ctx) any {
			mbid := c.path("mbid")
			if albumBy[mbid] == nil {
				return notFound()
			}
			if on {
				c.w.follow(c.auth.user, "album", mbid, 0)
				return M{"mbid": mbid, "following": true}
			}
			c.w.unfollow(c.auth.user, "album", mbid)
			return M{"tmdb_id": "", "mbid": mbid, "following": false, "title_id": 0}
		}
	}
	on("PUT /metadata/album/{mbid}/follow", follow(true))
	on("DELETE /metadata/album/{mbid}/follow", follow(false))
	on("POST /artists", addArtist)
	on("PUT /titles/{id}/artist", func(c *Ctx) any {
		t := c.w.title(c.id("id"))
		if t == nil || t.artist == nil {
			return notFound()
		}
		merge(t.artistChoices, c.body)
		return M{"title": c.owned(t), "job_id": c.w.quickJob("refresh_title", nil)}
	})
	on("GET /titles/{id}/albums", func(c *Ctx) any {
		t := c.w.title(c.id("id"))
		if t == nil {
			return notFound()
		}
		out := A{}
		for _, a := range t.albums {
			if a.included || c.q("included") == "" || c.q("included") == "false" {
				out = append(out, a.summary())
			}
		}
		return M{"albums": out}
	})
	on("GET /albums/{id}", func(c *Ctx) any {
		a := c.w.album(c.id("id"))
		if a == nil {
			return notFound()
		}
		pressings := A{}
		for i, p := range a.pressings() {
			tracks := A{}
			for n, tr := range a.Tracks[:p.count] {
				tracks = append(tracks, M{"id": uuidOf(fmt.Sprint(a.MBID, i, n)), "disc": 1, "number": tr.number, "name": tr.name, "length_ms": tr.ms})
			}
			chosenBy := ""
			if a.pressing == i {
				chosenBy = "rule"
			}
			pressings = append(pressings, M{"id": a.id*10 + i, "mbid": uuidOf(fmt.Sprint(a.MBID, i)), "name": a.Name, "status": "official",
				"country": p.country, "date": a.Date, "disambiguation": p.note, "formats": A{p.format}, "track_count": p.count,
				"chosen": a.pressing == i, "chosen_by": chosenBy, "tracks": tracks})
		}
		return M{"album": a.summary(), "title_id": a.title.id, "pressings": pressings}
	})
	on("PUT /albums/{id}", func(c *Ctx) any {
		a := c.w.album(c.id("id"))
		if a == nil {
			return notFound()
		}
		if v, ok := c.body["keep_up_to_date"].(bool); ok {
			a.setKeep(v)
		}
		if v, ok := c.body["include"].(bool); ok {
			a.included = v
			a.setKeep(v)
		}
		if v, ok := c.body["pressing_id"]; ok {
			a.pressing = integer(v) % 10
		}
		c.w.changedTitle(a.title)
		return a.summary()
	})
	on("GET /albums/{id}/tracks", func(c *Ctx) any {
		a := c.w.album(c.id("id"))
		if a == nil {
			return notFound()
		}
		tracks := A{}
		for _, tr := range a.Tracks {
			slots := A{}
			keep := true
			id := 0
			for _, s := range a.title.slots {
				if s.album == a && s.track == tr {
					file := 0
					if s.file != nil {
						file = s.file.id
					}
					keep, id = s.keep, s.item
					slots = append(slots, M{"id": s.id, "version": s.version.label, "version_id": s.version.id, "state": s.state, "state_label": s.words(),
						"reason": s.reason, "file_id": file})
				}
			}
			tracks = append(tracks, M{"id": id, "disc": 1, "number": tr.number, "name": tr.name, "length_ms": tr.ms, "dropped": false,
				"keep_up_to_date": keep, "slots": slots})
		}
		return M{"album_id": a.id, "tracks": tracks}
	})
	on("GET /library/unmatched-music", func(c *Ctx) any {
		total, out := 0, A{}
		for _, t := range c.w.titles {
			if t.kind == "artist" && len(t.leftovers) > 0 {
				total += len(t.leftovers)
				out = append(out, M{"title_id": t.id, "name": t.name(), "files": len(t.leftovers)})
			}
		}
		return M{"total": total, "artists": out}
	})
}

type pressing struct {
	country, format, note string
	count                 int
}

func (a *Album) pressings() []pressing {
	n := len(a.Tracks)
	out := []pressing{{"XW", "Digital Media", "", n}, {a.Artist.Country, "CD", "", n}}
	if n > 8 {
		out = append(out, pressing{"US", "Vinyl", "side cut", n - 1})
	}
	return out
}

func slug(s string) string {
	return strings.ReplaceAll(strings.ReplaceAll(strings.ToLower(s), "&", "and"), " ", "-")
}

func (a *Artist) image() string { return "/api/v1/music-trending/art/artist/" + a.MBID }

func (a *CatalogAlbum) image() string { return "/api/v1/music-trending/art/album/" + a.MBID }

func (a *CatalogAlbum) upcoming(now time.Time) bool { return a.Date > day(now) }

func (a *CatalogAlbum) shelf() string {
	if len(a.Secondary) > 0 {
		return map[string]string{"live": "live", "compilation": "compilations", "remix": "other"}[a.Secondary[0]]
	}
	return map[string]string{"album": "albums", "ep": "singles", "single": "singles"}[a.Kind]
}

func newestAlbums() []*CatalogAlbum {
	out := []*CatalogAlbum{}
	for _, a := range artists {
		out = append(out, a.Albums...)
	}
	for i := range out {
		for j := i; j > 0 && out[j].Date > out[j-1].Date; j-- {
			out[j], out[j-1] = out[j-1], out[j]
		}
	}
	return out
}

func (w *World) album(id int) *Album {
	for _, t := range w.titles {
		for _, a := range t.albums {
			if a.id == id {
				return a
			}
		}
	}
	return nil
}

func (w *World) ownedAlbum(mbid string) *Album {
	for _, t := range w.titles {
		for _, a := range t.albums {
			if a.MBID == mbid {
				return a
			}
		}
	}
	return nil
}

func (a *Album) setKeep(on bool) {
	a.keep = on
	for _, s := range a.title.slots {
		if s.album == a {
			s.keep = on
		}
	}
}

type counts struct{ total, have, missing, notOut, better, down, failed, kept, gone, goneKept int }

func (n *counts) add(s *Slot) {
	n.total++
	if s.keep {
		n.kept++
	}
	if s.file != nil && s.file.missing {
		n.gone++
		if s.keep {
			n.goneKept++
		}
	}
	switch s.state {
	case "in_library":
		n.have++
	case "better_wanted":
		n.have++
		n.better++
	case "not_out_yet":
		n.notOut++
	case "downloading", "chosen", "importing", "stalled":
		n.down++
	case "failed", "needs_a_decision":
		n.failed++
	default:
		n.missing++
	}
}

func (a *Album) counts() counts {
	var n counts
	for _, s := range a.title.slots {
		if s.album == a {
			n.add(s)
		}
	}
	return n
}

func (a *Album) state() string {
	n := a.counts()
	switch {
	case !a.included:
		return "not_included"
	case n.have == n.total:
		return "complete"
	case n.down > 0:
		return "downloading"
	case n.notOut == n.total:
		return "not_out_yet"
	case !a.keep && n.have == 0:
		return "not_kept"
	case n.have > 0:
		return "partial"
	}
	return "missing"
}

func (a *Album) summary() M {
	n := a.counts()
	return M{"id": a.id, "mbid": a.MBID, "name": a.Name, "type": a.Kind, "secondary_types": anys(a.Secondary), "disambiguation": "",
		"release_date": a.Date, "included": a.included, "keep_up_to_date": a.keep, "dropped": false, "pressings": len(a.pressings()),
		"pressing": a.pressings()[a.pressing].format, "pressing_id": a.id*10 + a.pressing, "tracks": len(a.Tracks), "in_library": n.have,
		"missing": n.missing, "better_wanted": n.better, "not_out_yet": n.notOut, "state": a.state(), "edition": false, "file_missing": n.gone, "file_missing_kept": n.goneKept}
}

func (w *World) addArtistTitle(a *Artist, rules, folder int, included func(*CatalogAlbum) bool, ago time.Duration) *Title {
	t := &Title{id: w.next(), kind: "artist", artist: a, keep: true, rules: rules, folder: folder, added: w.last.Add(-ago), refreshed: w.last,
		gate: "released", wishes: A{}, artistChoices: M{"new_albums": "all", "album_types": A{"album", "ep"}, "secondary_types": A{"studio"},
			"release_statuses": A{"official"}, "album_choice": "all"}}
	w.newVersion(t, "Main", rules, folder)
	w.addAlbums(t, included)
	w.titles = append(w.titles, t)
	return t
}

func (w *World) addAlbums(t *Title, included func(*CatalogAlbum) bool) {
	for _, ca := range t.artist.Albums {
		al := &Album{CatalogAlbum: ca, name: ca.Name, date: ca.Date, id: w.next(), title: t, included: included(ca)}
		al.keep = al.included
		t.albums = append(t.albums, al)
		for _, tr := range ca.Tracks {
			s := &Slot{id: w.next(), item: w.next(), title: t, version: t.main(), album: al, track: tr, keep: al.included, state: "missing"}
			if ca.upcoming(w.last) {
				s.state = "not_out_yet"
			}
			t.slots = append(t.slots, s)
		}
	}
}

func studioAlbum(a *CatalogAlbum) bool { return len(a.Secondary) == 0 && a.Kind != "single" }

func (w *World) seedMusic() {
	flac := Quality{res: 0, source: "web_dl", format: "flac", bitDeep: 16, bitrate: 960, channels: "2.0", hdr: []string{}}
	mp3 := Quality{res: 0, source: "web_dl", format: "mp3", bitrate: 320, channels: "2.0", hdr: []string{}}
	for i := 0; i < 4; i++ {
		t := w.addArtistTitle(artists[i], 3, 3, studioAlbum, time.Duration(20+i*31)*24*time.Hour)
		for _, s := range t.slots {
			if s.state != "missing" || !s.album.included {
				continue
			}
			q := flac
			if i == 3 && s.album.Name == "Gravel" {
				q = mp3
			}
			if i == 1 && s.album.Name == "Chrome Weather" {
				continue
			}
			if i == 2 && s.album.Name == "Blue Staircase" && s.track.number > 6 {
				continue
			}
			s.setFile(w.fileFor(s, q, t.added.Add(time.Duration(s.track.number)*time.Minute), ""))
		}
	}
	t := w.titles[len(w.titles)-1]
	t.leftovers = []M{
		{"file_id": w.next(), "relative_path": "Halden Quarry/Demos/01 - Gravel (demo).flac", "size": 21_000_000, "resolution": 0, "reason": "unmatched",
			"dropped_season": 0, "dismissed": false, "music": M{"album_id": t.albums[0].id, "album_name": "Gravel", "track_id": 0, "owner": "", "pressing": ""}},
		{"file_id": w.next(), "relative_path": "Halden Quarry/Echo Pit (bonus)/11 - Hidden Track.flac", "size": 18_000_000, "resolution": 0,
			"reason": "unmatched", "dropped_season": 0, "dismissed": false},
	}
}

func addArtist(c *Ctx) any {
	id := strings.TrimPrefix(str(c.body["id"]), "mbid:")
	a := artistBy[id]
	if a == nil {
		return bad(404, "no artist with that id")
	}
	if t := c.w.owned("artist", id); t != nil {
		return bad(409, "that artist is in the library already")
	}
	choice := str(c.body["albums"])
	t := c.w.addArtistTitle(a, integer(c.body["pick_rules_id"]), integer(c.body["library_folder_id"]), func(al *CatalogAlbum) bool {
		return choice != "none" && len(al.Secondary) == 0 && contains(strs(c.body["album_types"]), al.Kind) &&
			(choice != "future" || al.upcoming(c.w.last)) && (choice != "latest" || al == latest(a, c.w.last)) && (choice != "first" || al == a.Albums[0])
	}, 0)
	merge(t.artistChoices, M{"album_choice": choice, "new_albums": c.body["new_albums"], "album_types": c.body["album_types"],
		"secondary_types": c.body["secondary_types"], "release_statuses": c.body["release_statuses"]})
	t.keep = truth(c.body["keep_up_to_date"])
	c.w.addedTitle(c, t, truth(c.body["follow"]), true)
	return created{M{"title": c.owned(t), "job_id": 0}}
}

func latest(a *Artist, now time.Time) *CatalogAlbum {
	var out *CatalogAlbum
	for _, al := range a.Albums {
		if !al.upcoming(now) && len(al.Secondary) == 0 {
			out = al
		}
	}
	return out
}

func (c *Ctx) lookupArtist(a *Artist, albums bool) M {
	out := M{"mbid": a.MBID, "name": a.Name, "disambiguation": "", "type": a.Kind, "country": a.Country, "image": a.image(), "title_id": 0,
		"never_add": false, "asks": A{}, "ask_albums": A{}}
	if t := c.w.owned("artist", a.MBID); t != nil {
		out["title_id"] = t.id
	}
	if ask := c.w.askFor("artist", a.MBID); ask != nil {
		out["ask"] = c.titleAsk(ask)
		out["asks"] = A{c.titleAsk(ask)}
	}
	if albums {
		out["ask_albums"] = c.askableAlbums(a)
	}
	return out
}

func (c *Ctx) askableAlbums(a *Artist) A {
	list := A{}
	for _, al := range a.Albums {
		own := c.w.ownedAlbum(al.MBID)
		list = append(list, M{"mbid": al.MBID, "name": al.Name, "type": al.Kind, "secondary_types": anys(al.Secondary), "release_date": al.Date,
			"kept": own != nil && own.keep, "left_out": len(al.Secondary) > 0})
	}
	return list
}

func (c *Ctx) pageAlbum(al *CatalogAlbum) M {
	out := M{"mbid": al.MBID, "name": al.Name, "type": al.Kind, "secondary_types": anys(al.Secondary), "release_date": al.Date, "disambiguation": "",
		"shelf": al.shelf(), "image": al.image(), "explicit": false, "upcoming": al.upcoming(c.w.last), "state": "", "part_id": 0,
		"following": c.w.isFollowing(c.auth.user, "album", al.MBID), "artist_mbid": al.Artist.MBID, "artist_name": al.Artist.Name,
		"listeners": al.Artist.Listeners / 6}
	if own := c.w.ownedAlbum(al.MBID); own != nil && own.included {
		out["state"], out["part_id"] = own.state(), own.id
	}
	return out
}

func pictures(keys ...string) M {
	out := M{}
	for _, k := range keys {
		_, id, _ := strings.Cut(k, ":")
		col := colorOf(id, 0)
		out[k] = M{"v": "1", "w": 600, "h": 600, "color": fmt.Sprintf("#%02x%02x%02x", col.R, col.G, col.B)}
	}
	return out
}

func (c *Ctx) likeArtist(a *Artist, note string) M {
	return M{"mbid": a.MBID, "name": a.Name, "image": a.image(), "note": note}
}

func artistPage(c *Ctx) any {
	a := artistBy[c.path("mbid")]
	if a == nil {
		return notFound()
	}
	at := 0
	for i, other := range artists {
		if other == a {
			at = i
		}
	}
	others := A{}
	for i := 1; i < 6; i++ {
		others = append(others, c.likeArtist(artists[(at+i)%len(artists)], ""))
	}
	switch c.q("part") {
	case "similar":
		return M{"similar": others}
	case "more":
		guest := artists[(at+3)%len(artists)].Albums[0]
		return M{"essential": A{a.Albums[0].MBID, a.Albums[1].MBID}, "appears_on": A{c.pageAlbum(guest)}}
	case "videos":
		videos := A{}
		for _, v := range sampleVideos {
			videos = append(videos, M{"id": v.key, "title": c.L("Sample: ", "Beispiel: ") + v.name, "duration": v.seconds})
		}
		return M{"videos": videos}
	}
	albums, have, total, missing, size := A{}, 0, 0, A{}, 0
	for _, al := range a.Albums {
		p := c.pageAlbum(al)
		albums = append(albums, p)
		if len(al.Secondary) > 0 || al.upcoming(c.w.last) {
			continue
		}
		total++
		if p["state"] == "complete" {
			have++
		} else {
			missing = append(missing, al.MBID)
			size += len(al.Tracks) * 26_000_000
		}
	}
	top := A{}
	for i, al := range a.Albums {
		tr := al.Tracks[(i+1)%len(al.Tracks)]
		top = append(top, M{"title": tr.name, "length_ms": tr.ms, "explicit": false, "album": al.Name, "album_mbid": al.MBID, "image": al.image()})
	}
	out := M{"mbid": a.MBID, "name": a.Name, "type": a.Kind, "country": a.Country, "disambiguation": "", "status": "active", "genres": A{a.Genre},
		"image": a.image(), "title_id": 0, "have": have, "total": total, "albums": albums, "top": top, "store_albums": A{},
		"bio":        M{"title": a.Name, "extract": a.Bio, "url": "", "license": "", "license_url": "", "attribution": c.L("Invented for this demo", "Für diese Demo erfunden")},
		"popularity": M{"monthly_listeners": a.Listeners, "world_rank": 40_000_000 / a.Listeners, "listeners_change_today": a.Listeners / 900, "total_plays": a.Listeners * 41},
		"similar":    A{}, "related": others[:2], "kid": false, "incomplete": false, "appears_on": A{}, "videos": A{}, "essential": A{},
		"missing":  M{"count": len(missing), "size_bytes": size, "albums": missing},
		"pictures": pictures("wide:"+a.MBID, "artist:"+a.MBID)}
	if t := c.w.owned("artist", a.MBID); t != nil {
		out["title_id"] = t.id
	}
	return out
}

func albumPage(c *Ctx) any {
	al := albumBy[c.path("mbid")]
	if al == nil {
		return notFound()
	}
	length, tracks := 0, A{}
	own := c.w.ownedAlbum(al.MBID)
	for _, tr := range al.Tracks {
		length += tr.ms
		have := ""
		if own != nil {
			for _, s := range own.title.slots {
				if s.album == own && s.track == tr && s.have() {
					have = "in_library"
				}
			}
		}
		tracks = append(tracks, M{"disc": 1, "number": tr.number, "name": tr.name, "length_ms": tr.ms, "explicit": false, "have": have})
	}
	moreBy, near := A{}, A{}
	for _, other := range al.Artist.Albums {
		if other != al {
			moreBy = append(moreBy, c.pageAlbum(other))
		}
	}
	for _, a := range artists {
		if a != al.Artist {
			near = append(near, c.pageAlbum(a.Albums[len(a.Albums)-1]))
		}
	}
	similar := A{}
	for _, a := range artists {
		if a != al.Artist && len(similar) < 5 {
			similar = append(similar, c.likeArtist(a, ""))
		}
	}
	out := c.pageAlbum(al)
	merge(out, M{"artist": c.likeArtist(al.Artist, ""), "title_id": 0, "label": "Harbor Records", "length_ms": length, "tracks": tracks,
		"editions": A{M{"mbid": uuidOf(al.MBID + "0"), "label": "Harbor Records", "tracks": len(al.Tracks), "date": al.Date, "list": tracks}},
		"more_by":  moreBy, "similar": similar, "near": near, "kid": false, "incomplete": false, "pictures": pictures("album:" + al.MBID)})
	if t := c.w.owned("artist", al.Artist.MBID); t != nil {
		out["title_id"] = t.id
	}
	return out
}

func (c *Ctx) albumCard(al *CatalogAlbum) M {
	out := M{"key": "album:" + al.MBID, "kind": "album", "mbid": al.MBID, "name": al.Name, "artist": al.Artist.Name, "artist_mbid": al.Artist.MBID,
		"title_id": 0, "part_id": 0, "image": al.image(), "artist_image": al.Artist.image(), "date": al.Date, "state": "", "rank": 0,
		"listen_count": al.Artist.Listeners / 6, "upcoming": al.upcoming(c.w.last), "genres": A{al.Artist.Genre}, "note": "", "badge": "", "kicker": "",
		"following": c.w.isFollowing(c.auth.user, "album", al.MBID), "explicit": false, "track": "", "hue": hash(al.MBID) % 360, "images": A{}, "cover": "", "href": ""}
	if own := c.w.ownedAlbum(al.MBID); own != nil {
		out["title_id"] = own.title.id
		if own.included {
			out["part_id"] = own.id
			if own.state() == "complete" {
				out["state"] = "have"
			}
		}
	} else if ask := c.w.askFor("artist", al.Artist.MBID); ask != nil && ask.hasAlbum(al.MBID) {
		out["state"] = map[string]string{"asked": "asked", "approved": "approved"}[ask.state]
	}
	return out
}

func (c *Ctx) artistCard(a *Artist, rank int) M {
	out := M{"key": "artist:" + a.MBID, "kind": "artist", "mbid": a.MBID, "name": a.Name, "artist": a.Name, "artist_mbid": a.MBID, "title_id": 0,
		"image": a.image(), "artist_image": a.image(), "rank": rank, "listen_count": a.Listeners, "genres": A{a.Genre}, "hue": hash(a.MBID) % 360, "images": A{}}
	if t := c.w.owned("artist", a.MBID); t != nil {
		out["title_id"], out["state"] = t.id, "have"
	}
	return out
}

func (c *Ctx) songCards(n int) A {
	out := A{}
	for i := 0; len(out) < n; i++ {
		a := artists[i%len(artists)]
		al := a.Albums[(i+1)%len(a.Albums)]
		tr := al.Tracks[(i+2)%len(al.Tracks)]
		out = append(out, M{"key": fmt.Sprintf("song:%s:%d", al.MBID, tr.number), "kind": "song", "mbid": al.MBID, "name": tr.name, "track": tr.name, "artist": a.Name,
			"artist_mbid": a.MBID, "image": al.image(), "rank": i + 1, "listen_count": a.Listeners / (i + 2), "genres": A{a.Genre}, "images": A{}, "date": al.Date})
	}
	return out
}

func (c *Ctx) genreCovers(genre string) A {
	out := A{}
	for _, a := range artists {
		if a.Genre == genre {
			for _, al := range a.Albums {
				if len(out) < 4 {
					out = append(out, al.image())
				}
			}
		}
	}
	return out
}

func (c *Ctx) musicPage(kind, name string) any {
	out := M{"kid": false, "cold": false, "partial": false, "genre": "", "region": c.q("region"), "regions": A{"", "CH", "US"}, "hero_alts": A{}, "next": "",
		"total": 0, "thin": false, "similar": A{}}
	albums, people := A{}, A{}
	title := ""
	for _, g := range genreList {
		if slug(g) == name {
			title = g
		}
	}
	for i, a := range artists {
		if kind == "genre" && title != "" && a.Genre != title {
			continue
		}
		people = append(people, c.artistCard(a, i+1))
		for _, al := range a.Albums {
			if !al.upcoming(c.w.last) && len(al.Secondary) == 0 {
				albums = append(albums, c.albumCard(al))
			}
		}
	}
	keys := []string{}
	for _, item := range albums {
		keys = append(keys, "album:"+str(obj(item)["mbid"]))
	}
	out["pictures"] = pictures(keys...)
	out["total"] = len(albums)
	row := func(id, shape, en, de string, items A) M {
		return M{"id": id, "type": id, "title": c.L(en, de), "reason": "", "shape": shape, "items": items}
	}
	if kind != "" {
		if title == "" {
			title = strings.ToUpper(name[:1]) + strings.ReplaceAll(name[1:], "-", " ")
		}
		out["genre"] = title
		out["tile"] = M{"key": kind + ":" + name, "kind": "genre", "name": title, "hue": hash(name) % 360, "images": c.genreCovers(title)}
		for _, g := range genreList {
			if g != title {
				out["similar"] = append(out["similar"].(A), M{"key": "genre:" + slug(g), "name": g, "href": "/music/genre/" + slug(g)})
			}
		}
		out["rows"] = A{row("albums", "grid", "Albums", "Alben", albums), row("artists", "round", "Artists", "Künstler", people)}
		return out
	}
	genres := A{}
	for _, g := range genreList {
		genres = append(genres, M{"key": "genre:" + slug(g), "kind": "genre", "name": g, "hue": hash(g) % 360, "images": c.genreCovers(g), "href": "/music/genre/" + slug(g)})
	}
	fresh := A{}
	for _, al := range newestAlbums() {
		if !al.upcoming(c.w.last) && len(fresh) < 10 {
			fresh = append(fresh, c.albumCard(al))
		}
	}
	out["hero"] = fresh[0]
	out["hero_alts"] = fresh[1:4]
	out["rows"] = A{row("top_albums", "square", "Popular albums", "Beliebte Alben", albums), row("trending_artists", "round", "Popular artists", "Beliebte Künstler", people),
		row("new_albums", "square", "New albums", "Neue Alben", fresh), row("songs", "song", "Popular songs", "Beliebte Songs", c.songCards(10)),
		row("genres", "tile", "Genres", "Genres", genres)}
	return out
}

func colorOf(seed string, turn float64) color.RGBA {
	hue := math.Mod(float64(hash("hue", seed)%360)+turn, 360) / 60
	x := 1 - math.Abs(math.Mod(hue, 2)-1)
	rgb := [][3]float64{{1, x, 0}, {x, 1, 0}, {0, 1, x}, {0, x, 1}, {x, 0, 1}, {1, 0, x}}[int(hue)%6]
	mix := func(v float64) uint8 { return uint8(50 + v*150) }
	return color.RGBA{mix(rgb[0]), mix(rgb[1]), mix(rgb[2]), 255}
}

func cover(seed string, wide bool) file {
	width, height := 480, 480
	if wide {
		width = 853
	}
	a, b, dark := colorOf(seed, 0), colorOf(seed, 40), color.RGBA{14, 18, 26, 255}
	img := image.NewRGBA(image.Rect(0, 0, width, height))
	type disc struct{ x, y, r float64 }
	discs := []disc{}
	for i := 0; i < 5; i++ {
		h := hash(seed, i)
		discs = append(discs, disc{float64(h % width), float64(h / 7 % height), float64(40 + h/13%170)})
	}
	blend := func(p, q color.RGBA, t float64) color.RGBA {
		m := func(x, y uint8) uint8 { return uint8(float64(x)*(1-t) + float64(y)*t) }
		return color.RGBA{m(p.R, q.R), m(p.G, q.G), m(p.B, q.B), 255}
	}
	for y := 0; y < height; y++ {
		for x := 0; x < width; x++ {
			px := blend(a, dark, float64(y)/float64(height))
			for i, d := range discs {
				if gap := d.r - math.Hypot(float64(x)-d.x, float64(y)-d.y); gap > 0 {
					px = blend(px, []color.RGBA{b, dark}[i%2], 0.45*math.Min(1, gap/2))
				}
			}
			img.SetRGBA(x, y, px)
		}
	}
	var out bytes.Buffer
	must(jpeg.Encode(&out, img, &jpeg.Options{Quality: 82}))
	return file{mime: "image/jpeg", data: out.Bytes()}
}
