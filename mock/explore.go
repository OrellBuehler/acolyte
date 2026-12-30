package main

import (
	"fmt"
	"sort"
	"strings"
	"time"
)

type service struct {
	id        int
	key, name string
}

var services = []service{{901, "harbor", "Harbor Stream"}, {902, "northlight", "Northlight"}, {903, "nine", "Channel Nine"}}

type genre struct {
	id       int
	en, de   string
	kind     string
	catalogs []string
}

var genres = []genre{
	{18, "Drama", "Drama", "movie", []string{"Drama"}}, {14, "Fantasy", "Fantasy", "movie", []string{"Fantasy"}},
	{16, "Animation", "Animation", "movie", []string{"Animation"}}, {878, "Science Fiction", "Science-Fiction", "movie", []string{"Science Fiction"}},
	{53, "Thriller", "Thriller", "movie", []string{"Thriller"}}, {12, "Adventure", "Abenteuer", "movie", []string{"Adventure"}},
	{9648, "Mystery", "Mystery", "movie", []string{"Mystery"}}, {37, "Western", "Western", "movie", []string{"Western"}},
	{35, "Comedy", "Komödie", "movie", []string{"Comedy"}}, {27, "Horror", "Horror", "movie", []string{"Horror"}},
	{10749, "Romance", "Liebesfilm", "movie", []string{"Romance"}}, {99, "Documentary", "Dokumentation", "movie", []string{"Documentary"}},
	{10751, "Family", "Familie", "movie", []string{"Family"}}, {10402, "Music", "Musik", "movie", []string{"Music"}},
	{28, "Action", "Action", "movie", []string{"Action"}}, {80, "Crime", "Krimi", "movie", []string{"Crime"}}, {36, "History", "Historie", "movie", nil},
	{10752, "War", "Krieg", "movie", nil},
	{10759, "Action & Adventure", "Action & Abenteuer", "show", []string{"Adventure", "Action"}}, {16, "Animation", "Animation", "show", []string{"Animation"}},
	{35, "Comedy", "Komödie", "show", []string{"Comedy"}}, {80, "Crime", "Krimi", "show", []string{"Crime", "Thriller"}},
	{99, "Documentary", "Dokumentation", "show", []string{"Documentary"}}, {18, "Drama", "Drama", "show", []string{"Drama"}},
	{9648, "Mystery", "Mystery", "show", []string{"Mystery"}}, {10765, "Sci-Fi & Fantasy", "Sci-Fi & Fantasy", "show", []string{"Science Fiction", "Fantasy"}},
	{10751, "Family", "Familie", "show", []string{"Animation"}}, {10762, "Kids", "Kinder", "show", []string{"Animation"}},
	{37, "Western", "Western", "show", nil}, {10768, "War & Politics", "Krieg & Politik", "show", nil}, {10764, "Reality", "Reality", "show", nil},
}

type theme struct {
	section, id, en, de string
	seed                string
}

var themes = []theme{
	{"moods", "cosy", "Cosy evenings", "Gemütliche Abende", "cardigan-club"}, {"moods", "tense", "Edge of the seat", "Hochspannung", "velvet-static"},
	{"moods", "quiet", "Quiet and thoughtful", "Ruhig und nachdenklich", "harbor-lights"},
	{"stories", "found-family", "Found families", "Wahlfamilien", "pip-and-the-paper-boat"}, {"stories", "second-chances", "Second chances", "Zweite Chancen", "the-weight-of-rain"},
	{"stories", "heists", "Clever heists", "Clevere Coups", "gold-plated-alibi"},
	{"worlds", "sea", "By the sea", "Am Meer", "tidewater"}, {"worlds", "space", "Far from Earth", "Fern der Erde", "orbit-nine"},
	{"worlds", "small-towns", "Small towns, big secrets", "Kleine Orte, grosse Geheimnisse", "greenwake"},
	{"eras", "this-decade", "This decade", "Dieses Jahrzehnt", "kestrel-run"}, {"eras", "frontier", "Frontier days", "Zeit der Pioniere", "copper-canyon"},
	{"world", "north", "From the north", "Aus dem Norden", "northern-lines"}, {"world", "alps", "From the Alps", "Aus den Alpen", "the-long-thaw"},
	{"collections", "critics", "Loved by critics", "Von der Kritik geliebt", "paper-moons"}, {"collections", "hidden", "Hidden gems", "Geheimtipps", "ironwood"},
}

type series struct {
	id       int
	en, de   string
	slugs    []string
	complete bool
}

var seriesList = []series{
	{7101, "Harbor Lights Collection", "Harbor-Lights-Reihe", []string{"harbor-lights", "the-weight-of-rain", "ember-tide"}, false},
	{7102, "Frontier Collection", "Pionier-Reihe", []string{"copper-canyon", "ironwood", "saffron-road"}, false},
}

func department(i int) string {
	switch i % 8 {
	case 6:
		return "Directing"
	case 7:
		return "Sound"
	}
	return "Acting"
}

func crew(cat *CatalogTitle, rest int) int { return (hash("crew", cat.Slug)%6)*8 + rest }

func personID(i int) string { return fmt.Sprint(5000 + i) }

func profile(i int) string { return fmt.Sprintf("https://image.tmdb.org/t/p/w185/profile-%d.jpg", i+1) }

var ratingAge = map[string]int{"G": 0, "TV-Y": 0, "TV-G": 0, "PG": 10, "TV-PG": 10, "PG-13": 13, "TV-14": 14, "R": 17, "TV-MA": 17, "NC-17": 18}

func (c *Ctx) kidOK(rating string) bool {
	limit := str(c.me["max_rating"])
	if limit == "" || rating == "" {
		return true
	}
	return ratingAge[rating] <= ratingAge[limit]
}

func (c *Ctx) hidden(cat *CatalogTitle) bool {
	for _, h := range c.w.lists["hidden"] {
		if h["user_id"] != c.auth.user {
			continue
		}
		if h["tmdb_id"] == cat.Tmdb || (h["genre"] != "" && h["genre"] == cat.Genre && (h["kind"] == "" || h["kind"] == cat.Kind)) {
			return true
		}
	}
	return false
}

func typeKind(kind string) string {
	return map[string]string{"movies": "movie", "shows": "show", "movie": "movie", "show": "show"}[kind]
}

func (c *Ctx) shows(cat *CatalogTitle, kind string) bool {
	return (kind == "" || cat.Kind == kind) && c.kidOK(cat.Rating) && !c.hidden(cat) && c.w.partOn(cat.Kind+"s")
}

func (c *Ctx) take(kind, seed string, n int, first ...string) []*CatalogTitle {
	out, seen := []*CatalogTitle{}, map[string]bool{}
	add := func(cat *CatalogTitle) {
		if cat != nil && len(out) < n && !seen[cat.Slug] && c.shows(cat, kind) {
			seen[cat.Slug] = true
			out = append(out, cat)
		}
	}
	for _, slug := range first {
		add(bySlug[slug])
	}
	rest := append([]*CatalogTitle{}, catalog...)
	sort.SliceStable(rest, func(i, j int) bool { return hash(seed, rest[i].Slug) < hash(seed, rest[j].Slug) })
	for _, cat := range rest {
		add(cat)
	}
	return out
}

func (c *Ctx) item(cat *CatalogTitle, extra M) M {
	out := M{"tmdb_id": cat.Tmdb, "kind": cat.Kind, "name": cat.Name, "year": cat.Year, "poster": cat.poster(), "backdrop": cat.backdrop(), "card_logo": cat.logo(),
		"overview": cat.overview(c), "genres": cat.genres(c), "in_library": false, "title_id": 0, "owned_on": A{}, "trailer_key": trailerKey(cat), "art_has_title": false,
		"rank": 0, "season_title": "", "what": "", "following": c.w.isFollowing(c.auth.user, cat.Kind, cat.Tmdb), "upcoming": cat.Upcoming}
	if t := c.w.owned(cat.Kind, cat.Tmdb); t != nil {
		out["in_library"], out["title_id"] = true, t.id
	}
	if a := c.w.askFor(cat.Kind, cat.Tmdb); a != nil {
		out["ask"] = c.titleAsk(a)
	}
	if fresh := c.w.freshOf(c, cat); fresh != nil {
		out["fresh"] = fresh
	}
	return merge(out, extra)
}

func (w *World) freshOf(c *Ctx, cat *CatalogTitle) M {
	switch {
	case cat.Upcoming:
		return M{"kind": "coming", "text": c.L("Coming soon", "Demnächst"), "rank": 0}
	case ending[cat.Slug] == 1 || ending[cat.Slug] == 2:
		return M{"kind": "new_episode", "text": c.L("New episode", "Neue Folge"), "rank": 1}
	}
	if t := w.owned(cat.Kind, cat.Tmdb); t != nil && w.last.Sub(t.lastActivity()) < 48*time.Hour {
		return M{"kind": "recently_added", "text": c.L("Recently added", "Neu dabei"), "rank": 2}
	}
	return nil
}

type Video struct {
	key, name string
	seconds   int
}

var sampleVideos = []Video{{"aqz-KE-bpKQ", "Big Buck Bunny", 635}, {"WhWc3b3KhnY", "Spring", 465}, {"SkVqJ1SGeL0", "Caminandes 3: Llamigos", 151}}

func sampleVideo(slug string) Video { return sampleVideos[hash(slug)%len(sampleVideos)] }

func trailerKey(cat *CatalogTitle) string { return sampleVideo(cat.Slug).key }

func (c *Ctx) items(cats []*CatalogTitle) A {
	out := A{}
	for _, cat := range cats {
		out = append(out, c.item(cat, nil))
	}
	return out
}

func (c *Ctx) shelf(kind, title string, cats []*CatalogTitle) M {
	return M{"id": kind + "-" + slug(title), "type": kind, "title": title, "subtitle": "", "title_layer": "plain", "wide": true, "items": c.items(cats)}
}

func (c *Ctx) exploreHead() M {
	kind := typeKind(c.q("type"))
	hero := c.take(kind, "hero", 5, "ember-tide", "starling-court", "quiet-machines", "aurora-protocol", "lowlight")
	head := A{
		c.shelf("top_services", c.L("Trending on streaming", "Beliebt im Streaming"), c.take(kind, "top", 10, "starling-court", "lowlight", "glasshouse")),
		c.shelf("cinemas", c.L("In cinemas now", "Jetzt im Kino"), c.take("movie", "cinemas", 9, "fjord-and-fire", "the-understudy", "moth-and-lamp", "brass-and-thunder",
			"saffron-road", "foxglove-summer", "the-quiet-hours")),
		c.shelf("because_have", c.L("Because you have Orbit Nine", "Weil du Orbit Nine hast"), c.take(kind, "because", 10, "sundial", "aurora-protocol", "quiet-machines",
			"deep-field", "velvet-static")),
		c.shelf("because_asked", c.L("Because you asked for The Cartographers", "Weil du The Cartographers angefragt hast"), c.take(kind, "asked", 9, "saffron-road", "wildlight",
			"fjord-and-fire")),
		c.shelf("returning", c.L("Shows that are back", "Serien sind zurück"), c.take("show", "returning", 9, "tidewater", "glasshouse", "night-shift-diaries",
			"cardigan-club")),
		c.shelf("new_seasons", c.L("New seasons", "Neue Staffeln"), c.take("show", "seasons", 9, "lowlight", "signal-fire", "paper-planes", "neon-parish", "greenwake",
			"salt-marsh")),
		c.shelf("person", c.L("More with Mara Venn", "Mehr mit Mara Venn"), c.withPerson(0, kind)),
		c.shelf("best", c.L("Critics' picks", "Tipps der Kritik"), c.best(kind)),
		c.shelf("household", c.L("Popular in your household", "Beliebt in deinem Haushalt"), c.take(kind, "household", 8)),
		c.shelf("hidden", c.L("Hidden gems", "Geheimtipps"), c.take(kind, "gems", 8, "ironwood", "cinder-hollow", "midnight-orchard")),
	}
	if kind == "movie" {
		head = append(A{}, head[0], head[1], head[2], head[3], head[6], head[7], head[8], head[9])
	} else if kind == "show" {
		head = append(A{}, head[0], head[2], head[4], head[5], head[7], head[8], head[9])
	}
	return M{"type": c.wire(), "building": false, "seeds": 3, "tail_cap": 8, "tail_rows": 6, "taste": A{"Drama", "Science Fiction"}, "hero": c.items(hero), "head": head,
		"source_off": false, "note": ""}
}

func (c *Ctx) wire() string {
	if v := c.q("type"); v != "" {
		return v
	}
	return "all"
}

func (c *Ctx) best(kind string) []*CatalogTitle {
	out := c.take(kind, "best", 60)
	sort.SliceStable(out, func(i, j int) bool { return out[i].Score > out[j].Score })
	return out[:min(10, len(out))]
}

func (c *Ctx) withPerson(person int, kind string) []*CatalogTitle {
	slugs := []string{}
	for _, cat := range catalog {
		for _, m := range cat.Cast {
			if m.Person == person {
				slugs = append(slugs, cat.Slug)
			}
		}
	}
	return c.take(kind, fmt.Sprint("person", person), max(8, len(slugs)), slugs...)
}

func (c *Ctx) serviceTop(s service, kind string, n int) A {
	first := []string{}
	for _, cat := range catalog {
		if network(cat) == s.name && cat.Kind == "show" {
			first = append(first, cat.Slug)
		}
	}
	out := A{}
	for i, cat := range c.take(kind, "service"+s.key, n, first...) {
		out = append(out, c.item(cat, M{"rank": i + 1, "streaming": M{"service": s.id, "name": s.name, "rank": i + 1}, "what": c.L("On ", "Auf ") + s.name}))
	}
	return out
}

func (c *Ctx) serviceByID(id int) *service {
	for i := range services {
		if services[i].id == id {
			return &services[i]
		}
	}
	return nil
}

func (c *Ctx) genreBy(id int, kind string) *genre {
	for i := range genres {
		if genres[i].id == id && (kind == "" || genres[i].kind == kind) {
			return &genres[i]
		}
	}
	return nil
}

func (g *genre) slugs() []string {
	out := []string{}
	for _, cat := range catalog {
		if cat.Kind == g.kind && contains(g.catalogs, cat.Genre) {
			out = append(out, cat.Slug)
		}
	}
	return out
}

func (c *Ctx) genrePicture(g genre) any {
	if s := g.slugs(); len(s) > 0 {
		return bySlug[s[hash(g.en)%len(s)]].backdrop()
	}
	return c.take(g.kind, g.en, 1)[0].backdrop()
}

func (c *Ctx) genreAnswer() any {
	kind := typeKind(c.q("type"))
	g := c.genreBy(c.qInt("genre", 0), kind)
	if g == nil {
		return bad(400, "genre must be a TMDB genre id of that type")
	}
	own := g.slugs()
	picks := func(seed string, n int) []*CatalogTitle { return c.take(g.kind, seed+g.en, n, own...) }
	name := c.L(g.en, g.de)
	return M{"type": c.wire(), "genre": M{"id": g.id, "name": name, "kind": g.kind}, "hero": c.items(picks("hero", 4)), "rows": A{
		c.shelf("trending", c.L("Trending in ", "Beliebt in ")+name, picks("trending", 10)),
		c.shelf("best", c.L("Critics' picks", "Tipps der Kritik"), c.take(g.kind, "best"+g.en, 9)),
		c.shelf("mood", c.L("Slow burn", "Langsam und stark"), c.take(g.kind, "slow"+g.en, 9)),
		c.shelf("hidden", c.L("Hidden gems", "Geheimtipps"), c.take(g.kind, "gems"+g.en, 8)),
	}, "partial": false, "source_off": false}
}

func (c *Ctx) themeTile(t theme) M {
	cat := bySlug[t.seed]
	return M{"kind": cat.Kind, "genre": 0, "genre_name": "", "mood": "", "name": c.L(t.en, t.de), "backdrop": cat.backdrop(), "from": cat.Name, "both": true,
		"category": t.id, "section": t.section, "count": 12}
}

func (c *Ctx) genreTiles(kind string) A {
	out := A{}
	for _, g := range genres {
		if (kind == "" && g.kind == "movie" || g.kind == kind) && len(g.slugs()) > 0 {
			out = append(out, M{"kind": g.kind, "genre": g.id, "genre_name": c.L(g.en, g.de), "mood": "", "name": c.L(g.en, g.de), "backdrop": c.genrePicture(g), "from": "",
				"both": false, "category": "", "section": "genres", "count": len(g.slugs())})
		}
	}
	return out
}

func (c *Ctx) popular() M {
	kind := typeKind(c.q("type"))
	entry := func(slug string, what string) M { return c.item(bySlug[slug], M{"what": what}) }
	on, out, coming := c.L("On Harbor Stream", "Auf Harbor Stream"), c.L("Out", "Erschienen"), c.L("Coming", "Demnächst")
	days := []struct {
		offset int
		slugs  []string
	}{
		{-3, []string{"cardigan-club", "harrow-and-finch", "saffron-road"}}, {-2, []string{"deep-field", "the-quiet-hours", "wildlight"}},
		{-1, []string{"glasshouse", "the-understudy", "crownless"}}, {0, []string{"fjord-and-fire", "starling-court", "lowlight", "brass-and-thunder"}},
		{1, []string{"moth-and-lamp", "ember-tide", "paper-planes"}}, {2, []string{"quiet-machines", "the-cartographers", "neon-parish"}},
		{3, []string{"foxglove-summer", "signal-fire", "greenwake"}}, {5, []string{"aurora-protocol", "the-long-thaw", "mister-bumblewick"}},
	}
	rail := A{}
	for _, d := range days {
		items := A{}
		for _, s := range d.slugs {
			if cat := bySlug[s]; c.shows(cat, kind) {
				what := out
				if cat.Kind == "show" {
					what = on
				} else if d.offset > 0 {
					what = coming
				}
				items = append(items, entry(s, what))
			}
		}
		if len(items) > 0 {
			rail = append(rail, M{"day": day(c.w.last.AddDate(0, 0, d.offset)), "items": items})
		}
	}
	rows := A{}
	ranked := func(id, title, only string) {
		if kind == "" || kind == only {
			r := c.shelf(id, title, nil)
			items := A{}
			for i, cat := range c.take(only, id, 10) {
				items = append(items, c.item(cat, M{"rank": i + 1}))
			}
			r["items"] = items
			rows = append(rows, r)
		}
	}
	page := c.qInt("page", 0)
	if page == 0 {
		ranked("np_top_shows", c.L("Top 10 shows today", "Top 10 Serien heute"), "show")
		ranked("np_top_movies", c.L("Top 10 movies today", "Top 10 Filme heute"), "movie")
		rows = append(rows, c.shelf("popular_streaming", c.L("Popular on Harbor Stream", "Beliebt auf Harbor Stream"), c.take(kind, "harbor", 10)),
			c.shelf("popular_cinemas", c.L("Popular in cinemas", "Beliebt im Kino"), c.take("movie", "np-cinemas", 9, "fjord-and-fire", "the-understudy", "ember-tide")))
	} else {
		rows = append(rows, c.shelf("popular_week", c.L("New this week", "Neu diese Woche"), c.take(kind, "week", 9)),
			c.shelf("popular_soon", c.L("Coming soon", "Demnächst"), c.take(kind, "soon", 9, "quiet-machines", "moth-and-lamp", "aurora-protocol", "mister-bumblewick")))
	}
	return M{"type": c.wire(), "page": page, "more": page == 0, "building": false, "services_set": true, "rows": rows,
		"hero": c.items(c.take(kind, "np-hero", 5, "starling-court", "ember-tide", "lowlight")), "rail": rail, "source_off": false, "note": ""}
}

type releaseDates struct{ cinema, digital, physical string }

func (w *World) dates(cat *CatalogTitle) releaseDates {
	if cat.Kind != "movie" {
		return releaseDates{}
	}
	var cinema time.Time
	switch {
	case cat.Upcoming:
		cinema = w.born.AddDate(0, 0, 4+hash(cat.Slug)%50)
	case cat.ID == 0:
		cinema = w.born.AddDate(0, 0, -6-hash(cat.Slug)%30)
	default:
		cinema = time.Date(cat.Year, time.Month(1+hash(cat.Slug)%12), 1+hash("d", cat.Slug)%27, 0, 0, 0, 0, time.UTC)
		if cinema.After(w.born) {
			cinema = w.born.AddDate(0, -5, 0)
		}
	}
	return releaseDates{day(cinema), day(cinema.AddDate(0, 0, 45)), day(cinema.AddDate(0, 0, 90))}
}

func (c *Ctx) details(cat *CatalogTitle) M {
	w := c.w
	cast := A{}
	for _, m := range cat.Cast {
		cast = append(cast, M{"name": people[m.Person], "role": "actor", "character": m.Character, "profile": profile(m.Person), "id": personID(m.Person)})
	}
	director, composer := crew(cat, 6), crew(cat, 7)
	role := "director"
	if cat.Kind == "show" {
		role = "creator"
	}
	cast = append(cast, M{"name": people[director], "role": role, "character": "", "profile": profile(director), "id": personID(director)},
		M{"name": people[composer], "role": "composer", "character": "", "profile": profile(composer), "id": personID(composer)})
	similar := A{}
	for _, s := range c.take("", "similar"+cat.Slug, 13) {
		if s != cat {
			similar = append(similar, c.titleCard(s))
		}
	}
	seasons := A{}
	for i, n := range cat.Episodes {
		seasons = append(seasons, M{"number": i + 1, "episode_count": n, "year": w.airs(cat, i+1, 1).Year()})
	}
	dates := w.dates(cat)
	view := M{"theaters": dates.cinema, "digital": dates.digital, "physical": dates.physical, "first_air": "", "last_air": ""}
	status, runtime, episodeRuntime := "Released", cat.Runtime, 0
	if cat.Upcoming {
		status = "Post Production"
	}
	out := M{}
	if cat.Kind == "show" {
		status, runtime, episodeRuntime = "Ended", 0, cat.Runtime
		last := len(cat.Episodes)
		view["first_air"], view["last_air"] = day(w.airs(cat, 1, 1)), day(w.airs(cat, last, cat.Episodes[last-1]))
		for ep := 1; ep <= cat.Episodes[last-1]; ep++ {
			if air := w.airs(cat, last, ep); air.After(w.last) {
				status = "Returning Series"
				out["next_episode"] = M{"season": last, "episode": ep, "name": episodeName(cat, last, ep, c.german()), "air_date": day(air)}
				break
			}
		}
	}
	merge(out, M{"tmdb_id": cat.Tmdb, "kind": cat.Kind, "name": cat.Name, "year": cat.Year, "poster": cat.poster(), "backdrop": cat.backdrop(),
		"overview": cat.overview(c), "genres": cat.genres(c), "logo": cat.logo(), "logos": M{}, "runtime_minutes": runtime, "rating": cat.Rating, "score": cat.Score,
		"votes": votesOf(cat), "people": cast, "keywords": A{"harbor", "found family", "slow burn"}, "content_notes": A{}, "status": status,
		"tagline": c.L(cat.Tagline, cat.TaglineDE), "original_title": cat.Name, "budget": 0, "revenue": 0, "studios": A{"Harbor Pictures"},
		"episode_runtime": episodeRuntime, "spoken_languages": A{"en"}, "dates": view, "seasons": seasons, "origin_country": A{"CH"}, "original_language": "en",
		"similar": similar, "backdrops": A{cat.backdrop()}, "in_library": false, "title_id": 0, "owned_on": A{}, "never_add": w.isNever(cat.Tmdb), "quality": "",
		"hidden": c.hidden(cat), "hides": A{},
		"videos": A{M{"key": trailerKey(cat), "name": c.L("Sample: ", "Beispiel: ") + sampleVideo(cat.Slug).name, "type": "Trailer", "official": true, "language": "en"}}})
	for _, s := range seriesList {
		if contains(s.slugs, cat.Slug) {
			parts := A{}
			for _, slug := range s.slugs {
				parts = append(parts, c.titleCard(bySlug[slug]))
			}
			out["collection"] = M{"id": fmt.Sprint(s.id), "name": c.L(s.en, s.de), "parts": parts}
		}
	}
	hides := A{}
	for _, h := range w.lists["hidden"] {
		if h["user_id"] == c.auth.user && h["tmdb_id"] == cat.Tmdb {
			hides = append(hides, h)
		}
	}
	out["hides"] = hides
	if t := w.owned(cat.Kind, cat.Tmdb); t != nil {
		out["in_library"], out["title_id"] = true, t.id
	}
	if a := w.askFor(cat.Kind, cat.Tmdb); a != nil {
		out["ask"] = c.titleAsk(a)
	}
	return out
}

func (c *Ctx) titleCard(cat *CatalogTitle) M {
	out := M{"tmdb_id": cat.Tmdb, "kind": cat.Kind, "name": cat.Name, "year": cat.Year, "poster": cat.poster(), "backdrop": cat.backdrop(), "overview": cat.overview(c),
		"in_library": false, "title_id": 0, "owned_on": A{}}
	if t := c.w.owned(cat.Kind, cat.Tmdb); t != nil {
		out["in_library"], out["title_id"] = true, t.id
	}
	if a := c.w.askFor(cat.Kind, cat.Tmdb); a != nil {
		out["ask"] = c.titleAsk(a)
	}
	return out
}

func withCatalog(fn func(c *Ctx, cat *CatalogTitle) any) Handler {
	return func(c *Ctx) any {
		ref := c.path("tmdb_id")
		if ref == "" {
			ref = c.path("id")
		}
		cat := byTmdb[ref]
		if cat == nil {
			return notFound()
		}
		return fn(c, cat)
	}
}

func matches(name, words string) bool {
	name = strings.ToLower(name)
	for _, word := range strings.Fields(strings.ToLower(words)) {
		if !strings.Contains(name, word) {
			return false
		}
	}
	return strings.TrimSpace(words) != ""
}

func (c *Ctx) found(kind, words string) []*CatalogTitle {
	out := []*CatalogTitle{}
	ref := words[strings.LastIndex(words, ":")+1:]
	for _, cat := range catalog {
		if (kind == "" || cat.Kind == kind) && c.kidOK(cat.Rating) && (cat.Tmdb == ref || matches(cat.Name, words) || str(cat.ids()["imdb"]) == ref || str(cat.ids()["tvdb"]) == ref) {
			out = append(out, cat)
		}
	}
	return out
}

func (c *Ctx) lookup(cat *CatalogTitle) M {
	out := M{"name": cat.Name, "year": cat.Year, "ids": cat.ids(), "poster": cat.poster(), "title_id": 0, "overview": cat.overview(c), "original_language": "en",
		"backdrop": cat.backdrop(), "never_add": c.w.isNever(cat.Tmdb), "owned_on": A{}, "hidden": c.hidden(cat), "genres": cat.genres(c)}
	copies := A{}
	if t := c.w.owned(cat.Kind, cat.Tmdb); t != nil {
		out["title_id"] = t.id
		for _, v := range t.versions {
			if v.main {
				copies = append(copies, "standard")
			}
			if v.rules == 2 {
				copies = append(copies, "4k")
				out["has_4k"] = true
			}
		}
	}
	out["copies"] = copies
	lines := M{}
	for _, a := range c.w.asks {
		if a.kind != cat.Kind || a.ref != cat.Tmdb || !a.open() {
			continue
		}
		if a.quality == "4k" {
			out["ask_4k"], lines["4k"] = c.titleAsk(a), c.titleAsk(a)
		} else {
			out["ask"], lines["standard"] = c.titleAsk(a), c.titleAsk(a)
		}
	}
	if cat.Kind == "movie" {
		out["line_asks"] = lines
		if out["has_4k"] == nil {
			out["has_4k"] = false
		}
		return out
	}
	delete(out, "ask_4k")
	delete(out, "has_4k")
	out["source"] = "tmdb"
	seasons := A{}
	for i := range cat.Episodes {
		seasons = append(seasons, M{"number": i + 1, "name": c.L(fmt.Sprintf("Season %d", i+1), fmt.Sprintf("Staffel %d", i+1))})
	}
	out["seasons"] = seasons
	return out
}

func (c *Ctx) searchHit(t *Title) M {
	out := M{"id": t.id, "kind": t.kind, "name": t.name(), "year": t.year(), "artwork": A{t.poster()}, "backdrop": t.backdrop(), "logo": nil, "genres": t.genres(c),
		"ids": t.ids(), "slots": A{}}
	if t.cat != nil {
		out["logo"] = t.logo()
	}
	switch t.kind {
	case "movie":
		slots := A{}
		for _, s := range t.slots {
			slot := M{"state": s.state}
			if s.dl != nil {
				slot["download"] = M{"active": s.dl.active()}
			}
			slots = append(slots, slot)
		}
		out["slots"] = slots
	case "show":
		show := c.showView(t)
		seasons := A{}
		for _, n := range t.seasonNumbers() {
			seasons = append(seasons, M{"number": n})
		}
		out["show"] = M{"missing": show["missing"], "seasons": seasons}
	case "artist":
		a := c.artistView(t)
		out["artist"] = M{"albums": a["albums"], "missing": a["missing"]}
	}
	return out
}

func (c *Ctx) personHit(i int) M {
	known := A{}
	for _, cat := range catalog {
		if len(known) < 3 && c.inTitle(i, cat) != "" {
			known = append(known, M{"name": cat.Name, "year": cat.Year, "ids": M{"tmdb": cat.Tmdb}, "poster": cat.poster(), "backdrop": cat.backdrop()})
		}
	}
	return M{"id": personID(i), "name": people[i], "department": department(i), "profile": profile(i), "known_for": known}
}

func (c *Ctx) inTitle(i int, cat *CatalogTitle) string {
	for _, m := range cat.Cast {
		if m.Person == i {
			return "Actor"
		}
	}
	switch i {
	case crew(cat, 6):
		return "Director"
	case crew(cat, 7):
		return "Composer"
	}
	return ""
}

const tmdbNote = "Simulated data. Every person and title here is invented."

func (c *Ctx) filmography(i int) M {
	role, sortBy := c.q("role"), c.q("sort")
	all, library, asked, soon, known := A{}, A{}, A{}, A{}, A{}
	films, shows, first, last, rated := 0, 0, 0, 0, 0.0
	cats := []*CatalogTitle{}
	partners := map[int]int{}
	for _, cat := range catalog {
		does := c.inTitle(i, cat)
		if does == "" {
			continue
		}
		for _, m := range cat.Cast {
			if m.Person != i {
				partners[m.Person]++
			}
		}
		if cat.Kind == "show" {
			shows++
			continue
		}
		films++
		rated += cat.Score
		if first == 0 || cat.Year < first {
			first = cat.Year
		}
		last = max(last, cat.Year)
		if (role == "actor" && does != "Actor") || (role == "director" && does != "Director") {
			continue
		}
		cats = append(cats, cat)
	}
	sort.SliceStable(cats, func(a, b int) bool {
		switch sortBy {
		case "oldest":
			return cats[a].Year < cats[b].Year
		case "popular":
			return votesOf(cats[a]) > votesOf(cats[b])
		}
		return cats[a].Year > cats[b].Year
	})
	for _, cat := range cats {
		dates := c.w.dates(cat)
		characters := A{}
		for _, m := range cat.Cast {
			if m.Person == i {
				characters = append(characters, m.Character)
			}
		}
		row := M{"name": cat.Name, "year": cat.Year, "overview": cat.overview(c), "ids": M{"tmdb": cat.Tmdb}, "poster": cat.poster(), "backdrop": cat.backdrop(),
			"genres": cat.genres(c), "cinema_date": dates.cinema, "digital_date": dates.digital, "roles": A{c.inTitle(i, cat)}, "characters": characters,
			"popularity": float64(votesOf(cat)) / 100, "title_id": 0, "never_add": c.w.isNever(cat.Tmdb)}
		if t := c.w.owned("movie", cat.Tmdb); t != nil {
			row["title_id"] = t.id
			library = append(library, row)
		} else if cat.Upcoming {
			soon = append(soon, row)
		}
		if a := c.w.askFor("movie", cat.Tmdb); a != nil {
			row["ask"] = c.titleAsk(a)
			asked = append(asked, row)
		}
		all = append(all, row)
		if len(known) < 6 {
			known = append(known, row)
		}
	}
	often := A{}
	ids := []int{}
	for p := range partners {
		ids = append(ids, p)
	}
	sort.Slice(ids, func(a, b int) bool { return partners[ids[a]]*100-ids[a] > partners[ids[b]]*100-ids[b] })
	for _, p := range ids[:min(8, len(ids))] {
		often = append(often, c.personHit(p))
	}
	size := max(1, c.qInt("page_size", 40))
	page := max(1, c.qInt("page", 1))
	from := min((page-1)*size, len(all))
	stats := M{"first_year": first, "last_year": last, "active": true, "films": films, "shows": shows, "titles": films + shows, "rating": 0.0, "rated": films}
	if films > 0 {
		stats["rating"] = float64(int(rated/float64(films)*10)) / 10
	}
	born := 1950 + hash("born", i)%45
	return M{"person": M{"id": personID(i), "name": people[i], "department": department(i),
		"biography": c.L(people[i]+" is an invented person who exists only on this simulated server. Their biography says they grew up by the water and prefer night shoots.",
			people[i]+" ist eine erfundene Person, die es nur auf diesem simulierten Server gibt. Laut Biografie am Wasser aufgewachsen und am liebsten bei Nachtdrehs dabei."),
		"birthday": fmt.Sprintf("%d-%02d-%02d", born, 1+i%12, 1+i%27), "deathday": "", "birthplace": pick([]string{"Harbor City", "Lakeside", "Northport"}, i), "profile": profile(i)},
		"movies": all[from:min(len(all), from+size)], "page": page, "page_size": size, "total_pages": (len(all) + size - 1) / size, "total_results": len(all), "complete": true,
		"library": library, "asked": asked, "known_for": known, "coming_soon": soon, "stats": stats, "often_with": often, "attribution": tmdbNote}
}

func (w *World) series(id int) *series {
	for i := range seriesList {
		if seriesList[i].id == id {
			return &seriesList[i]
		}
	}
	return nil
}

func (w *World) seriesTitles(s *series) []*Title {
	out := []*Title{}
	for _, slug := range s.slugs {
		if t := w.owned("movie", bySlug[slug].Tmdb); t != nil {
			out = append(out, t)
		}
	}
	return out
}

func (c *Ctx) seriesRows(s *series, chosen []int, b M) A {
	rows := A{}
	for _, t := range c.w.seriesTitles(s) {
		files, versions, protected := A{}, A{}, false
		for _, v := range t.versions {
			versions = append(versions, v.id)
		}
		for _, slot := range t.slots {
			if f := slot.file; f != nil {
				protected = protected || f.protected
				files = append(files, M{"id": f.id, "version_id": slot.version.id, "path": c.w.folderPath(slot.version.folder) + "/" + f.path, "origin": f.origin, "state": f.state(),
					"protected": f.protected})
			}
		}
		skip := ""
		if protected && !truth(b["acknowledge_protection"]) && b != nil {
			skip = "protected"
		}
		rows = append(rows, M{"id": t.id, "name": t.name(), "year": t.year(), "state": t.slots[0].state, "version_ids": versions, "files": files, "protected": protected,
			"selected": contains(chosen, t.id), "skip": skip})
	}
	return rows
}

func (c *Ctx) seriesReview(s *series, apply bool) M {
	chosen := ints(c.body["title_ids"])
	info := M{"id": s.id, "source_id": fmt.Sprint(s.id), "name": c.L(s.en, s.de), "owned_titles": len(c.w.seriesTitles(s))}
	rows := c.seriesRows(s, chosen, c.body)
	results := A{}
	if apply {
		for _, r := range rows {
			row := obj(r)
			if !truth(row["selected"]) {
				continue
			}
			t := c.w.title(row["id"].(int))
			if row["skip"] != "" {
				results = append(results, M{"title_id": t.id, "name": t.name(), "status": "skipped", "error": ""})
				continue
			}
			c.w.applyRemoval(t, c.w.removalOf(t, M{"delete_files": c.body["delete_files"], "never_add": c.body["never_add"], "acknowledge_protection": true}), c.auth.user)
			results = append(results, M{"title_id": t.id, "name": t.name(), "status": "removed", "error": ""})
		}
	}
	return M{"collection": info, "titles": rows, "choice": M{"delete_files": truth(c.body["delete_files"]), "never_add": truth(c.body["never_add"]),
		"acknowledge_protection": truth(c.body["acknowledge_protection"])}, "review_token": fmt.Sprintf("review-%d", hash(chosen, c.body["delete_files"])), "applied": apply, "results": results}
}

func withSeries(fn func(c *Ctx, s *series) any) Handler {
	return func(c *Ctx) any {
		s := c.w.series(c.id("id"))
		if s == nil {
			return notFound()
		}
		return fn(c, s)
	}
}

func (c *Ctx) calendar() M {
	from, to := c.q("from"), c.q("to")
	if from == "" {
		from = day(c.w.last)
	}
	if to == "" {
		to = day(c.w.last.AddDate(0, 0, 30))
	}
	followers := func(kind, ref string) A {
		out := A{}
		for _, u := range c.w.users {
			if id := integer(u["id"]); c.w.isFollowing(id, kind, ref) {
				avatar, _ := u["avatar"].(string)
				out = append(out, M{"id": id, "name": u["display_name"], "avatar": avatar, "me": id == c.auth.user})
			}
		}
		return out
	}
	rows, mine := A{}, 0
	base := func(cat *CatalogTitle, kind, date string) M {
		id, keep := 0, false
		if t := c.w.owned(cat.Kind, cat.Tmdb); t != nil {
			id, keep = t.id, t.keep
		}
		dates := c.w.dates(cat)
		return M{"title_id": id, "name": cat.Name, "year": cat.Year, "kind": kind, "date": date, "item_id": 0, "season": 0, "episode": 0, "episode_name": "", "tmdb": cat.Tmdb,
			"air_day": "", "timed": false, "runtime": cat.Runtime, "network": "", "state": "", "versions": A{}, "part_id": 0, "album": "", "album_type": "", "tracks": 0, "have": 0,
			"poster": cat.poster(), "backdrop": cat.backdrop(), "still": "", "genres": cat.genres(c), "studio": "", "cinema_date": dates.cinema, "home_date": dates.digital, "nth": 0,
			"following": c.w.isFollowing(c.auth.user, cat.Kind, cat.Tmdb), "followers": followers(cat.Kind, cat.Tmdb), "keep_up_to_date": keep}
	}
	for _, cat := range catalog {
		if !c.kidOK(cat.Rating) || !c.w.partOn(cat.Kind+"s") {
			continue
		}
		t := c.w.owned(cat.Kind, cat.Tmdb)
		if cat.Kind == "movie" {
			dates := c.w.dates(cat)
			for _, d := range [][2]string{{"cinema", dates.cinema}, {"digital", dates.digital}, {"physical", dates.physical}} {
				if d[1] >= from && d[1] <= to {
					row := base(cat, d[0], d[1])
					row["studio"] = "Harbor Pictures"
					if t != nil {
						row["state"] = t.slots[0].state
					}
					rows = append(rows, row)
				}
			}
			continue
		}
		for i, count := range cat.Episodes {
			for ep := 1; ep <= count; ep++ {
				air := c.w.airs(cat, i+1, ep)
				if day(air) < from || day(air) > to {
					continue
				}
				row := base(cat, "episode", iso(air))
				merge(row, M{"season": i + 1, "episode": ep, "episode_name": episodeName(cat, i+1, ep, c.german()), "air_day": day(air), "timed": true, "network": network(cat)})
				if t != nil {
					versions := A{}
					for _, s := range t.slots {
						if s.season == i+1 && s.ep == ep {
							row["item_id"] = s.item
							versions = append(versions, M{"label": s.version.label, "state": s.state})
							if s.version.main {
								row["state"], row["keep_up_to_date"] = s.state, s.keep
							}
						}
					}
					row["versions"] = versions
				}
				rows = append(rows, row)
			}
		}
	}
	if c.w.partOn("music") {
		for _, a := range artists {
			for _, al := range a.Albums {
				if al.Date < from || al.Date > to {
					continue
				}
				row := M{"title_id": 0, "name": a.Name, "year": 0, "kind": "album", "date": al.Date, "item_id": 0, "season": 0, "episode": 0, "episode_name": "", "tmdb": "", "air_day": al.Date,
					"timed": false, "runtime": 0, "network": "", "state": "", "versions": A{}, "part_id": 0, "album": al.Name, "album_type": al.Kind, "tracks": len(al.Tracks), "have": 0,
					"poster": al.image(), "backdrop": "", "still": "", "genres": A{a.Genre}, "studio": "", "cinema_date": "", "home_date": "", "nth": 0,
					"following": c.w.isFollowing(c.auth.user, "album", al.MBID), "followers": followers("album", al.MBID), "keep_up_to_date": false}
				if own := c.w.ownedAlbum(al.MBID); own != nil {
					row["title_id"], row["part_id"], row["have"], row["keep_up_to_date"] = own.title.id, own.id, own.counts().have, own.keep
					row["state"] = map[string]string{"complete": "in_library", "not_out_yet": "not_out_yet", "missing": "missing", "partial": "missing", "downloading": "downloading"}[own.state()]
				}
				rows = append(rows, row)
			}
		}
	}
	for _, r := range rows {
		if truth(obj(r)["following"]) {
			mine++
		}
	}
	sort.SliceStable(rows, func(i, j int) bool { return str(obj(rows[i])["date"]) < str(obj(rows[j])["date"]) })
	return M{"from": from, "to": to, "dates": rows, "my_follows": len(c.w.follows[c.auth.user]), "people": len(c.w.users)}
}

func (c *Ctx) homeCard(t *Title, row, line string, season int, at time.Time) M {
	out := M{"key": fmt.Sprintf("%s-%d", row, t.id), "kind": t.kind, "title_id": t.id, "name": t.name(), "year": t.year(), "line": line, "href": fmt.Sprintf("/title/%d", t.id),
		"backdrop": t.backdrop(), "poster": t.poster(), "logo": nil, "season": season, "albums": A{}, "at": iso(at)}
	if t.cat != nil {
		out["logo"] = t.logo()
	}
	return out
}

func (c *Ctx) home() M {
	w := c.w
	arrived, seasons, following, soon := A{}, A{}, A{}, A{}
	titles := []*Title{}
	for _, t := range w.titles {
		if c.kidOK(t.rating()) && t.size() > 0 {
			titles = append(titles, t)
		}
	}
	sort.SliceStable(titles, func(i, j int) bool { return titles[i].lastActivity().After(titles[j].lastActivity()) })
	for _, t := range titles[:min(14, len(titles))] {
		line := ""
		var newest *Slot
		for _, s := range t.slots {
			if s.file != nil && (newest == nil || s.file.added.After(newest.file.added)) {
				newest = s
			}
		}
		if newest.season > 0 {
			line = fmt.Sprintf(c.L("Season %d · Episode %d", "Staffel %d · Folge %d"), newest.season, newest.ep)
		}
		card := c.homeCard(t, "arrived", line, newest.season, newest.file.added)
		if t.kind == "artist" {
			card["line"] = newest.album.Name
			card["albums"] = A{M{"id": newest.album.id, "name": newest.album.Name, "cover": newest.album.image()}}
		}
		arrived = append(arrived, card)
	}
	for _, t := range titles {
		if t.kind != "show" {
			continue
		}
		numbers := t.seasonNumbers()
		last := numbers[len(numbers)-1]
		if _, running := ending[t.cat.Slug]; running && len(seasons) < 8 {
			seasons = append(seasons, c.homeCard(t, "season", fmt.Sprintf(c.L("Season %d", "Staffel %d"), last), last, w.airs(t.cat, last, 1)))
		}
		var latest, next *Slot
		for _, s := range t.slots {
			if s.version != t.main() {
				continue
			}
			if s.have() && (latest == nil || s.air.After(latest.air)) {
				latest = s
			}
			if s.air.After(w.last) && (next == nil || s.air.Before(next.air)) {
				next = s
			}
		}
		if latest != nil && w.isFollowing(c.auth.user, "show", t.ref()) {
			following = append(following, c.homeCard(t, "following", fmt.Sprintf(c.L("Season %d · Episode %d", "Staffel %d · Folge %d"), latest.season, latest.ep), latest.season, latest.air))
		}
		if next != nil {
			soon = append(soon, c.homeCard(t, "soon", fmt.Sprintf(c.L("Season %d · Episode %d", "Staffel %d · Folge %d"), next.season, next.ep), next.season, next.air))
		}
	}
	sort.SliceStable(soon, func(i, j int) bool { return str(obj(soon[i])["at"]) < str(obj(soon[j])["at"]) })
	library := M{}
	for _, kind := range []string{"movie", "show", "artist"} {
		var n counts
		total, parts := 0, 0
		var size int64
		for _, t := range w.titles {
			if t.kind != kind {
				continue
			}
			total++
			size += t.size()
			parts += max(1, len(t.seasonNumbers()), len(t.albums))
			for _, s := range t.slots {
				if s.keep || s.file != nil {
					n.add(s)
				}
			}
		}
		library[kind] = M{"titles": total, "parts": parts, "items": n.total, "on_disk": n.have, "missing": n.missing, "downloading": n.down, "size": size}
	}
	progress := M{}
	for _, a := range w.asks {
		if a.state != "approved" || !a.mine(c.auth.user) {
			continue
		}
		if step, d := w.progress(a); d != nil {
			progress[fmt.Sprint(a.id)] = M{"progress": d["progress"], "state": step["kind"], "eta": d["eta"]}
		}
	}
	rows := A{"new_seasons", "arrived", "following", "soon"}
	if len(w.titles) == 0 {
		rows = A{"welcome"}
	}
	return M{"rows": rows, "owner": c.me["role"] == "owner", "kid": c.me["max_rating"] != "", "arrived": arrived, "new_seasons": seasons, "following": following, "soon": soon,
		"ask_progress": progress, "library": library}
}

func init() {
	on("GET /home", func(c *Ctx) any { return c.home() })
	on("GET /calendar", func(c *Ctx) any { return c.calendar() })
	on("GET /explore/head", func(c *Ctx) any { return c.exploreHead() })
	on("GET /explore/tail", func(c *Ctx) any {
		page, kind := c.qInt("page", 0), typeKind(c.q("type"))
		sets := [][]M{
			{c.shelf("popular_decade", c.L("The best of this decade", "Das Beste des Jahrzehnts"), c.take(kind, "decade", 9)),
				c.shelf("mood", c.L("Quiet and thoughtful", "Ruhig und nachdenklich"), c.take(kind, "quiet", 9)),
				c.shelf("trending", c.L("Everyone is talking about", "Alle reden darüber"), c.take(kind, "talk", 10))},
			{c.shelf("classics", c.L("Modern classics", "Moderne Klassiker"), c.take(kind, "classics", 9)),
				c.shelf("collection", c.L("Harbor Lights Collection", "Harbor-Lights-Reihe"), c.take("movie", "series", 3, seriesList[0].slugs...)),
				c.shelf("popular_genre", c.L("Because you like drama", "Weil du Drama magst"), c.take(kind, "drama", 9, "the-long-thaw", "foxglove-summer", "starling-court"))},
		}
		if page >= len(sets) {
			return M{"type": c.wire(), "page": page, "more": false, "rows": A{}}
		}
		return M{"type": c.wire(), "page": page, "more": page+1 < len(sets), "rows": anys(sets[page])}
	})
	on("GET /explore/service-top", func(c *Ctx) any {
		rows := A{}
		for _, s := range services {
			rows = append(rows, M{"service": s.id, "key": s.key, "name": s.name, "source": "simulated", "fetched_at": c.w.at(-40 * time.Minute), "age_seconds": 2400, "stale": false,
				"ranked": true, "items": c.serviceTop(s, typeKind(c.q("type")), 10)})
		}
		return M{"region": region(c), "attribution": "Simulated streaming charts", "services": rows}
	})
	on("GET /explore/top", func(c *Ctx) any {
		s := services[0]
		if x := c.serviceByID(c.qInt("chip", 0)); x != nil {
			s = *x
		}
		items := c.serviceTop(s, typeKind(c.q("type")), 10)
		if g := c.genreBy(c.qInt("genre", 0), typeKind(c.q("type"))); g != nil {
			items = c.items(c.take(g.kind, "top"+g.en+s.key, 10, g.slugs()...))
		}
		return M{"chip": c.q("chip"), "region": region(c), "source": "simulated", "items": items}
	})
	on("GET /explore/new/services", func(c *Ctx) any {
		return M{"type": c.wire(), "building": false, "row": c.shelf("np_services", c.L("New on your services", "Neu bei deinen Diensten"), c.take(typeKind(c.q("type")), "np", 10))}
	})
	on("GET /explore/new/service", func(c *Ctx) any {
		s := c.serviceByID(c.qInt("id", 0))
		if s == nil {
			return bad(400, "id must be a service id")
		}
		r := c.shelf("np_services", c.L("New on ", "Neu auf ")+s.name, nil)
		r["items"] = c.serviceTop(*s, typeKind(c.q("type")), 10)
		return M{"type": c.wire(), "building": false, "row": r}
	})
	on("GET /explore/new", func(c *Ctx) any { return c.popular() })
	on("GET /explore/genre-row", func(c *Ctx) any {
		rows := A{}
		for _, t := range c.genreTiles(typeKind(c.q("type"))) {
			m := obj(t)
			rows = append(rows, M{"kind": m["kind"], "id": m["genre"], "name": m["name"], "backdrop": m["backdrop"], "from": "", "both": false})
		}
		return M{"type": c.wire(), "genres": rows}
	})
	on("GET /explore/genre", func(c *Ctx) any { return c.genreAnswer() })
	on("GET /explore/strip", func(c *Ctx) any {
		tiles := A{}
		for _, t := range themes {
			tiles = append(tiles, c.themeTile(t))
		}
		return M{"type": c.wire(), "tiles": tiles[:8], "partial": false}
	})
	on("GET /explore/browse", func(c *Ctx) any {
		return M{"type": c.wire(), "tiles": c.genreTiles(typeKind(c.q("type"))), "sections": c.sections()}
	})
	on("GET /explore/browse/section", func(c *Ctx) any {
		tiles := A{}
		if c.q("section") == "genres" {
			tiles = c.genreTiles(typeKind(c.q("type")))
		}
		for _, t := range themes {
			if t.section == c.q("section") {
				tiles = append(tiles, c.themeTile(t))
			}
		}
		return M{"type": c.wire(), "section": c.q("section"), "tiles": tiles, "building": false}
	})
	on("GET /explore/browse/category", func(c *Ctx) any {
		for _, t := range themes {
			if t.id == c.q("id") {
				return M{"type": c.wire(), "id": t.id, "name": c.L(t.en, t.de), "section": t.section, "items": c.items(c.take(typeKind(c.q("type")), "theme"+t.id, 12, t.seed))}
			}
		}
		return notFound()
	})
	on("POST /explore/strip/counts", func(c *Ctx) any { return nil })
	on("DELETE /explore/strip/counts", func(c *Ctx) any { return nil })
	on("POST /explore/counts", func(c *Ctx) any {
		c.w.count(str(c.body["row_type"]), str(c.body["event"]), 1)
		return nil
	})
	on("GET /explore/row-stats", func(c *Ctx) any {
		rows := A{}
		for _, key := range sortedKeys(c.w.rowCounts) {
			rows = append(rows, c.w.rowCounts[key])
		}
		return M{"days": 30, "rows": rows}
	})
	on("GET /explore/title-stats", func(c *Ctx) any {
		return M{"days": 30, "templates": 4, "layers": A{M{"layer": "plain", "shown": 412, "opens": 58, "asks": 9}, M{"layer": "taste", "shown": 260, "opens": 61, "asks": 14},
			M{"layer": "reason", "shown": 198, "opens": 33, "asks": 5}, M{"layer": "time", "shown": 87, "opens": 12, "asks": 1}}}
	})

	on("GET /search/suggest", func(c *Ctx) any {
		words, kind := c.q("q"), c.q("kind")
		items, completions := A{}, A{}
		if strings.TrimSpace(words) == "" {
			return M{"q": words, "completions": completions, "items": items}
		}
		if kind != "people" && kind != "music" {
			for _, cat := range c.found(typeKind(kind), words) {
				state, id := "", 0
				if t := c.w.owned(cat.Kind, cat.Tmdb); t != nil {
					id = t.id
					state = "missing"
					if s, _ := c.stateOf(t); s == "in_library" || s == "partial" {
						state = "have"
					}
				} else if a := c.w.askFor(cat.Kind, cat.Tmdb); a != nil && a.open() {
					state = "asked"
				}
				if len(items) < 6 {
					items = append(items, M{"kind": cat.Kind, "name": cat.Name, "sub": fmt.Sprint(cat.Year), "art": cat.poster(), "state": state, "title_id": id, "tmdb": cat.Tmdb,
						"person_id": "", "mbid": "", "artist_mbid": ""})
				}
				completions = append(completions, strings.ToLower(cat.Name))
			}
		}
		if kind == "" || kind == "all" || kind == "people" {
			for i, name := range people {
				if matches(name, words) && len(items) < 9 {
					items = append(items, M{"kind": "person", "name": name, "sub": department(i), "art": profile(i), "state": "", "title_id": 0, "tmdb": "", "person_id": personID(i), "mbid": "",
						"artist_mbid": ""})
				}
			}
		}
		if (kind == "" || kind == "all" || kind == "music") && c.w.partOn("music") {
			for _, a := range artists {
				if matches(a.Name, words) {
					id := 0
					if t := c.w.owned("artist", a.MBID); t != nil {
						id = t.id
					}
					items = append(items, M{"kind": "artist", "name": a.Name, "sub": a.Genre, "art": a.image(), "state": "", "title_id": id, "tmdb": "", "person_id": "", "mbid": a.MBID,
						"artist_mbid": ""})
				}
			}
		}
		return M{"q": words, "completions": completions[:min(5, len(completions))], "items": items}
	})
	on("GET /search", func(c *Ctx) any {
		words := strings.ToLower(c.q("q"))
		kind := ""
		if strings.Contains(words, "movie") || strings.Contains(words, "film") {
			kind = "movie"
		} else if strings.Contains(words, "show") || strings.Contains(words, "serie") {
			kind = "show"
		}
		picked, more, wanted, named := A{}, A{}, A{}, A{}
		slugs := []string{}
		for _, g := range genres {
			if strings.Contains(words, strings.ToLower(g.en)) || strings.Contains(words, strings.ToLower(g.de)) {
				slugs = append(slugs, g.slugs()...)
				if len(wanted) == 0 {
					wanted = append(wanted, g.en)
				}
			}
		}
		for i, name := range people {
			if strings.Contains(words, strings.ToLower(name)) {
				named = append(named, name)
				for _, cat := range catalog {
					if c.inTitle(i, cat) != "" {
						slugs = append(slugs, cat.Slug)
					}
				}
			}
		}
		if len(slugs) > 0 {
			for _, cat := range c.take(kind, words, len(slugs), slugs...) {
				if t := c.w.owned(cat.Kind, cat.Tmdb); t != nil {
					picked = append(picked, c.searchHit(t))
				} else {
					more = append(more, c.item(cat, nil))
				}
			}
		}
		return M{"query": M{"text": c.q("q"), "plain": true, "name": "", "kind": kind, "year_from": 0, "year_to": 0, "genres": wanted, "people": named, "words": A{}}, "titles": picked,
			"more": more, "note": ""}
	})
	on("GET /library/search", func(c *Ctx) any {
		titles, albums, persons := A{}, A{}, A{}
		words, kind := c.q("q"), c.q("kind")
		if len(words) == 0 {
			return M{"titles": titles, "albums": albums, "people": persons}
		}
		for _, t := range c.w.titles {
			if matches(t.name(), words) && c.kidOK(t.rating()) && (typeKind(kind) == "" || typeKind(kind) == t.kind) && kind != "people" && (kind != "music" || t.kind == "artist") {
				titles = append(titles, c.searchHit(t))
			}
			for _, a := range t.albums {
				if matches(a.Name, words) {
					albums = append(albums, M{"id": a.id, "title_id": t.id, "name": a.Name, "artist": t.name(), "year": integer(a.Date[:4]), "image": a.image()})
				}
			}
		}
		for i, name := range people {
			if !matches(name, words) {
				continue
			}
			in := A{}
			for _, t := range c.w.titles {
				if t.cat != nil && c.inTitle(i, t.cat) != "" {
					in = append(in, M{"id": t.id, "name": t.name(), "kind": t.kind})
				}
			}
			if len(in) > 0 {
				persons = append(persons, M{"name": name, "titles": in})
			}
		}
		return M{"titles": titles, "albums": albums, "people": persons}
	})
	on("GET /titles/lookup", func(c *Ctx) any {
		rows := A{}
		for _, cat := range c.found("movie", c.q("term")) {
			if y := c.qInt("year", 0); y == 0 || y == cat.Year {
				rows = append(rows, c.lookup(cat))
			}
		}
		return M{"movies": rows}
	})
	on("GET /shows/lookup", func(c *Ctx) any {
		rows := A{}
		for _, cat := range c.found("show", c.q("term")) {
			rows = append(rows, c.lookup(cat))
		}
		return M{"shows": rows}
	})

	hits := func(c *Ctx, keep func(i int) bool) M {
		page := max(1, c.qInt("page", 1))
		all := A{}
		for i := range people {
			if keep(i) {
				all = append(all, c.personHit(i))
			}
		}
		from := min((page-1)*20, len(all))
		return M{"people": all[from:min(len(all), from+20)], "page": page, "total_pages": (len(all) + 19) / 20, "total_results": len(all), "attribution": tmdbNote, "source_off": false}
	}
	on("GET /people/search", func(c *Ctx) any { return hits(c, func(i int) bool { return matches(people[i], c.q("q")) }) })
	on("GET /people/popular", func(c *Ctx) any { return hits(c, func(i int) bool { return true }) })
	shelves := func(c *Ctx) [][3]string {
		return [][3]string{{"loved", c.L("In your Library the most", "Am häufigsten in deiner Bibliothek"), ""}, {"directors", c.L("Directors to know", "Regie, die man kennen sollte"), "Directing"},
			{"composers", c.L("Behind the music", "Hinter der Musik"), "Sound"}}
	}
	on("GET /people/shelves", func(c *Ctx) any {
		rows := A{}
		for _, s := range shelves(c) {
			n := M{"Acting": 0, "Directing": 0, "Sound": 0}
			total := 0
			for i := range people {
				if s[2] == "" || department(i) == s[2] {
					n[department(i)] = n[department(i)].(int) + 1
					total++
				}
			}
			rows = append(rows, M{"id": s[0], "title": s[1], "count": total, "departments": n})
		}
		return M{"shelves": rows, "attribution": tmdbNote}
	})
	on("GET /people/shelves/{id}", func(c *Ctx) any {
		for _, s := range shelves(c) {
			if s[0] != c.path("id") {
				continue
			}
			rows := A{}
			for i := range people {
				if s[2] == "" || department(i) == s[2] {
					rows = append(rows, M{"id": personID(i), "name": people[i], "department": department(i), "profile": profile(i), "note": ""})
				}
			}
			return M{"id": s[0], "title": s[1], "people": rows, "attribution": tmdbNote}
		}
		return notFound()
	})
	on("GET /people/{id}", func(c *Ctx) any {
		i := c.id("id") - 5000
		if i < 0 || i >= len(people) {
			return notFound()
		}
		return c.filmography(i)
	})

	on("GET /collections", func(c *Ctx) any {
		rows := A{}
		for i := range seriesList {
			s := &seriesList[i]
			ids := A{}
			for _, t := range c.w.seriesTitles(s) {
				ids = append(ids, t.id)
			}
			if len(ids) > 0 {
				rows = append(rows, M{"id": s.id, "name": c.L(s.en, s.de), "title_ids": ids, "source_id": fmt.Sprint(s.id), "keep_complete": truth(c.w.doc("/mock/series")[fmt.Sprint(s.id)])})
			}
		}
		return M{"collections": rows}
	})
	on("GET /collections/missing", func(c *Ctx) any {
		rows := A{}
		for _, id := range strings.Split(c.q("ids"), ",") {
			for _, s := range seriesList {
				if fmt.Sprint(s.id) != id {
					continue
				}
				parts, coming := A{}, 0
				for _, slug := range s.slugs {
					if cat := bySlug[slug]; c.w.owned("movie", cat.Tmdb) == nil {
						parts = append(parts, c.item(cat, nil))
						if cat.Upcoming {
							coming++
						}
					}
				}
				rows = append(rows, M{"tmdb_id": id, "parts": parts, "coming": coming, "unread": false})
			}
		}
		return M{"collections": rows}
	})
	on("PUT /collections/{id}/keep", withSeries(func(c *Ctx, s *series) any {
		c.w.doc("/mock/series")[fmt.Sprint(s.id)] = truth(c.body["keep_complete"])
		if truth(c.body["keep_complete"]) {
			for _, slug := range s.slugs {
				if cat := bySlug[slug]; c.w.owned("movie", cat.Tmdb) == nil {
					t := c.w.addTitle(cat, 1, c.w.firstFolder("movie"), 0)
					c.w.waitForRelease(t)
					c.w.addedTitle(c, t, false, true)
				}
			}
		}
		return M{"id": s.id, "keep_complete": truth(c.body["keep_complete"])}
	}))
	on("GET /collections/{id}", withSeries(func(c *Ctx, s *series) any {
		return M{"id": s.id, "source_id": fmt.Sprint(s.id), "name": c.L(s.en, s.de), "owned_titles": len(c.w.seriesTitles(s)), "titles": c.seriesRows(s, nil, nil)}
	}))
	on("POST /collections/{id}/remove/preview", withSeries(func(c *Ctx, s *series) any { return c.seriesReview(s, false) }))
	on("POST /collections/{id}/remove", withSeries(func(c *Ctx, s *series) any { return c.seriesReview(s, true) }))

	on("GET /hidden", func(c *Ctx) any {
		rows := A{}
		user := c.qInt("user_id", c.auth.user)
		for _, h := range c.w.lists["hidden"] {
			if h["user_id"] == user {
				rows = append(rows, h)
			}
		}
		return M{"hidden": rows}
	})
	on("POST /hidden", func(c *Ctx) any {
		user := c.auth.user
		if id := integer(c.body["user_id"]); id > 0 && c.allowed("users") {
			user = id
		}
		return created{c.w.add("hidden", M{"kind": str(c.body["kind"]), "tmdb_id": str(c.body["tmdb_id"]), "genre": str(c.body["genre"]), "name": str(c.body["name"]), "user_id": user,
			"created_at": iso(c.w.last)})}
	})
	on("DELETE /hidden/{id}", func(c *Ctx) any {
		if c.w.remove("hidden", "id", c.id("id")) == nil {
			return notFound()
		}
		return nil
	})

	on("GET /metadata/{kind}/{tmdb_id}", withCatalog(func(c *Ctx, cat *CatalogTitle) any {
		if cat.Kind != c.path("kind") || !c.kidOK(cat.Rating) {
			return notFound()
		}
		return c.details(cat)
	}))
	on("GET /metadata/show/{tmdb_id}/seasons/{number}", withCatalog(func(c *Ctx, cat *CatalogTitle) any {
		n := c.id("number")
		if n < 1 || n > len(cat.Episodes) {
			return notFound()
		}
		rows := A{}
		for ep := 1; ep <= cat.Episodes[n-1]; ep++ {
			rows = append(rows, M{"number": ep, "name": episodeName(cat, n, ep, c.german()), "overview": episodePlot(cat, n, ep, c), "runtime": cat.Runtime + ep%3*2, "still": cat.backdrop(),
				"air_day": day(c.w.airs(cat, n, ep))})
		}
		return M{"season": n, "episodes": rows}
	}))
	on("GET /metadata/{kind}/{tmdb_id}/anime", withCatalog(func(c *Ctx, cat *CatalogTitle) any { return M{"anime": false, "seasons": A{}} }))
	on("GET /metadata/{kind}/{tmdb_id}/more-from", withCatalog(func(c *Ctx, cat *CatalogTitle) any {
		i := crew(cat, 6)
		rows := A{}
		for _, x := range catalog {
			if x != cat && c.inTitle(i, x) != "" && c.shows(x, "") {
				rows = append(rows, c.titleCard(x))
			}
		}
		return M{"person": people[i], "role": "director", "items": rows}
	}))
	on("GET /metadata/{kind}/{tmdb_id}/reviews", withCatalog(func(c *Ctx, cat *CatalogTitle) any {
		rows := A{}
		texts := [][2]string{
			{"I came for the pictures and stayed for the last twenty minutes.", "Wegen der Bilder gekommen, wegen der letzten zwanzig Minuten geblieben."},
			{"Patient, funny and a little sad. The harbour scenes are worth it alone.", "Geduldig, lustig und etwas traurig. Allein die Hafenszenen lohnen sich."},
			{"Not everything lands, but I would watch it again tomorrow.", "Nicht alles gelingt, aber ich würde es morgen wieder schauen."},
			{"The one where the lighthouse goes dark. You will know when you see it.", "Der mit dem dunklen Leuchtturm. Du wirst es merken."},
		}
		for i, t := range texts {
			rows = append(rows, M{"author": people[(hash(cat.Slug)+i*7)%len(people)], "date": day(c.w.last.AddDate(0, 0, -9*(i+1))), "rating": float64(6 + (hash(cat.Slug)+i)%4), "text": c.L(t[0], t[1]),
				"likes": 40 - i*9, "spoiler": i == 3})
		}
		if c.q("order") == "oldest" {
			for i, j := 0, len(rows)-1; i < j; i, j = i+1, j-1 {
				rows[i], rows[j] = rows[j], rows[i]
			}
		}
		return M{"source": "tmdb", "sources": A{M{"id": "tmdb", "name": "Simulated reviews", "orders": A{"newest", "oldest"}}}, "order": "newest", "score": cat.Score, "votes": votesOf(cat),
			"distribution": A{1, 1, 2, 3, 6, 10, 18, 27, 20, 12}, "watching": 0, "reviews": rows, "page": 1, "pages": 1, "reviews_hidden": false}
	}))
	on("GET /extras/{kind}/{id}", withCatalog(func(c *Ctx, cat *CatalogTitle) any {
		return M{"logo": cat.logo(), "scores": A{M{"source": "tmdb", "value": cat.Score, "max": 10.0, "votes": votesOf(cat)}, M{"source": "imdb", "value": cat.Score - 0.2, "max": 10.0, "votes": votesOf(cat) * 3},
			M{"source": "rt_critics", "value": float64(int(cat.Score * 11)), "max": 100.0, "votes": 84}, M{"source": "rt_audience", "value": float64(int(cat.Score * 10)), "max": 100.0, "votes": 900},
			M{"source": "metacritic", "value": float64(int(cat.Score * 9.5)), "max": 100.0, "votes": 31}, M{"source": "letterboxd", "value": float64(int(cat.Score*5)) / 10, "max": 5.0, "votes": 2100}}}
	}))
	on("GET /wiki/{kind}/{id}", withCatalog(func(c *Ctx, cat *CatalogTitle) any {
		if cat.Score < 7.5 {
			return M{"badges": A{}, "awards": A{}}
		}
		return M{"badges": A{"Harbor Film Prize"}, "awards": A{M{"name": "Harbor Film Prize", "family": "harbor", "won": true, "year": cat.Year}, M{"name": "Lakeside Festival", "family": "lakeside",
			"won": false, "year": cat.Year}}}
	}))
	on("GET /trailer/{kind}/{tmdb_id}", withCatalog(func(c *Ctx, cat *CatalogTitle) any {
		url := c.baseURL() + "/demo/trailer.mp4"
		return M{"type": "mp4", "url": url, "expires_at": c.w.at(6 * time.Hour), "mp4_url": url, "audio": true, "key": trailerKey(cat), "proxy_url": ""}
	}))
}

func region(c *Ctx) string {
	if r := c.q("region"); r != "" {
		return r
	}
	return "CH"
}

func (c *Ctx) sections() A {
	de := map[string]string{"genres": "Genres", "moods": "Stimmungen", "stories": "Geschichten & Themen", "worlds": "Welten & Schauplätze", "eras": "Epochen",
		"world": "Rund um die Welt", "collections": "Sammlungen"}
	out := A{}
	for _, s := range list(c.w.doc("/explore/browse")["sections"]) {
		m := obj(s)
		out = append(out, M{"id": m["id"], "title": c.L(str(m["title"]), de[str(m["id"])])})
	}
	return out
}

func (w *World) count(row, event string, n int) {
	if w.rowCounts[row] == nil {
		w.rowCounts[row] = M{"row_type": row, "title": strings.ToUpper(row[:min(1, len(row))]) + strings.ReplaceAll(row[min(1, len(row)):], "_", " "), "shown": 0, "opens": 0, "asks": 0}
	}
	key := map[string]string{"shown": "shown", "open": "opens", "ask": "asks"}[event]
	if key != "" {
		w.rowCounts[row][key] = w.rowCounts[row][key].(int) + n
	}
}

func sortedKeys[V any](m map[string]V) []string {
	out := []string{}
	for k := range m {
		out = append(out, k)
	}
	sort.Strings(out)
	return out
}
