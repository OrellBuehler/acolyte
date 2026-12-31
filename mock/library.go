package main

import (
	"fmt"
	"hash/fnv"
	"strings"
	"time"
)

type Title struct {
	id                                  int
	kind                                string
	cat                                 *CatalogTitle
	artist                              *Artist
	keep                                bool
	folder, rules                       int
	added, refreshed                    time.Time
	tags                                []string
	gate                                string
	gateDelay                           int
	newSeasons, order, source, group    string
	seasonFolders, seasonChoice, custom string
	packWindow                          int
	versions                            []*Version
	slots                               []*Slot
	seasons                             map[int]bool
	albums                              []*Album
	pinned                              bool
	leaves                              time.Time
	wishes                              A
	leftovers, matched                  []M
	trailerSaved                        string
	artistChoices                       M
	lastSearch                          time.Time
	seasonNames                         map[int]A
}

type Version struct {
	id            int
	label         string
	main, keep    bool
	rules, folder int
	edition       string
	audio         []string
	newEpisodes   string
	downloader    int
	category      string
	wishes        A
}

type Slot struct {
	id, item      int
	title         *Title
	version       *Version
	season, ep    int
	album         *Album
	track         *Track
	keep          bool
	state, reason string
	file          *File
	dl            *Download
	air           time.Time
}

type Quality struct {
	res              int
	source, codec    string
	hdr              []string
	audio, channels  string
	format           string
	bitrate, bitDeep int
}

type File struct {
	id             int
	version        int
	path           string
	size           int64
	added          time.Time
	q              Quality
	release, group string
	protected      bool
	edition        string
	languages      []string
	subs           []M
	missing, lost  bool
	origin         string
}

func hash(parts ...any) int {
	h := fnv.New32a()
	fmt.Fprint(h, parts...)
	return int(h.Sum32() & 0x7fffffff)
}

func pick[T any](in []T, seed int) T { return in[seed%len(in)] }

func (t *CatalogTitle) poster() string {
	return "https://image.tmdb.org/t/p/w500/poster-" + t.Slug + ".jpg"
}

func (t *CatalogTitle) backdrop() string {
	return "https://image.tmdb.org/t/p/w780/backdrop-" + t.Slug + ".jpg"
}

func (t *CatalogTitle) logo() string {
	return "https://image.tmdb.org/t/p/w500/logo-" + t.Slug + ".png"
}

func (t *CatalogTitle) overview(c *Ctx) string { return c.L(t.Overview, t.OverviewDE) }

func (t *CatalogTitle) genres(c *Ctx) A { return A{c.L(t.Genre, t.GenreDE)} }

func (t *CatalogTitle) ids() M {
	out := M{"tmdb": t.Tmdb, "imdb": "tt9" + t.Tmdb}
	if t.Kind == "show" {
		out["tvdb"] = "9" + t.Tmdb
	}
	return out
}

func (t *Title) name() string {
	switch {
	case t.custom != "":
		return t.custom
	case t.cat != nil:
		return t.cat.Name
	}
	return t.artist.Name
}

func (t *Title) year() int {
	if t.cat != nil {
		return t.cat.Year
	}
	return 0
}

func (t *Title) ref() string {
	if t.cat != nil {
		return t.cat.Tmdb
	}
	return t.artist.MBID
}

func (t *Title) poster() string {
	if t.cat != nil {
		return t.cat.poster()
	}
	return t.artist.image()
}

func (t *Title) backdrop() string {
	if t.cat != nil {
		return t.cat.backdrop()
	}
	return t.artist.image()
}

func (t *Title) logo() string {
	if t.cat != nil {
		return t.cat.logo()
	}
	return ""
}

func (t *Title) runtime() int {
	if t.cat != nil {
		return t.cat.Runtime
	}
	return 0
}

func cleanName(s string) string {
	return strings.NewReplacer(":", " -", "/", "-", "?", "", "\"", "").Replace(s)
}

func (t *Title) main() *Version {
	for _, v := range t.versions {
		if v.main {
			return v
		}
	}
	return t.versions[0]
}

func (t *Title) version(id int) *Version {
	for _, v := range t.versions {
		if v.id == id {
			return v
		}
	}
	return nil
}

func (t *Title) size() int64 {
	var n int64
	for _, s := range t.slots {
		if s.file != nil {
			n += s.file.size
		}
	}
	return n
}

func (t *Title) lastActivity() time.Time {
	at := t.added
	for _, s := range t.slots {
		if s.file != nil && s.file.added.After(at) {
			at = s.file.added
		}
	}
	return at
}

func (w *World) title(id int) *Title {
	for _, t := range w.titles {
		if t.id == id {
			return t
		}
	}
	return nil
}

func (w *World) owned(kind, ref string) *Title {
	for _, t := range w.titles {
		if t.ref() == ref && (kind == "" || t.kind == kind) {
			return t
		}
	}
	return nil
}

func (w *World) slot(id int) *Slot {
	for _, t := range w.titles {
		for _, s := range t.slots {
			if s.id == id {
				return s
			}
		}
	}
	return nil
}

func (w *World) fileSlot(id int) *Slot {
	for _, t := range w.titles {
		for _, s := range t.slots {
			if s.file != nil && s.file.id == id {
				return s
			}
		}
	}
	return nil
}

func (w *World) folder(id int) M { return w.find("folders", "id", id) }

func (w *World) folderPath(id int) string { return str(w.folder(id)["path"]) }

func (w *World) ruleName(id int) string {
	if r := w.find("rules", "id", id); r != nil {
		return str(r["name"])
	}
	return ""
}

func (w *World) firstFolder(kind string) int {
	for _, f := range w.lists["folders"] {
		if f["kind"] == kind {
			return integer(f["id"])
		}
	}
	return 0
}

func (w *World) newVersion(t *Title, label string, rules, folder int) *Version {
	v := &Version{id: w.next(), label: label, main: len(t.versions) == 0, keep: true, rules: rules, folder: folder, newEpisodes: "all"}
	t.versions = append(t.versions, v)
	return v
}

func (w *World) addTitle(cat *CatalogTitle, rules, folder int, ago time.Duration) *Title {
	t := &Title{id: cat.ID, kind: cat.Kind, cat: cat, keep: true, rules: rules, folder: folder, added: w.last.Add(-ago),
		refreshed: w.last.Add(-9 * time.Hour), gate: "released", newSeasons: "all", order: "aired", source: "tmdb", seasonFolders: "",
		seasonChoice: "all", seasons: map[int]bool{}, wishes: A{}}
	if t.id == 0 {
		t.id = w.next()
	}
	v := w.newVersion(t, "Main", rules, folder)
	if cat.Kind == "movie" {
		t.slots = append(t.slots, &Slot{id: w.next(), title: t, version: v, keep: true, state: "missing"})
	} else {
		w.addEpisodes(t, v)
	}
	w.titles = append(w.titles, t)
	return t
}

func (w *World) addEpisodes(t *Title, v *Version) {
	for i, count := range t.cat.Episodes {
		season := i + 1
		if _, ok := t.seasons[season]; !ok {
			t.seasons[season] = true
		}
		for ep := 1; ep <= count; ep++ {
			air := w.airs(t.cat, season, ep)
			s := &Slot{id: w.next(), item: t.id*10000 + season*100 + ep, title: t, version: v, season: season, ep: ep,
				keep: t.seasons[season], state: "missing", air: air}
			if air.After(w.last) {
				s.state = "not_out_yet"
			}
			t.slots = append(t.slots, s)
		}
	}
}

var ending = map[string]int{"cardigan-club": 4, "harrow-and-finch": 5, "glasshouse": 2, "wildlight": 2, "tidewater": 1, "lowlight": 3,
	"starling-court": 4, "deep-field": 6, "night-shift-diaries": 1}

func (w *World) airs(t *CatalogTitle, season, ep int) time.Time {
	seasons := len(t.Episodes)
	morning := time.Date(w.born.Year(), w.born.Month(), w.born.Day(), 20, 0, 0, 0, time.UTC)
	if left, running := ending[t.Slug]; running && season == seasons {
		last := t.Episodes[season-1]
		return morning.AddDate(0, 0, 7*(ep-(last-left))-hash(t.Slug)%5-1)
	}
	first := time.Date(t.Year+season-1, time.Month(1+hash(t.Slug)%9), 4, 20, 0, 0, 0, time.UTC)
	if limit := morning.AddDate(0, -(seasons-season)*11-3, 0); first.After(limit) {
		first = limit
	}
	return first.AddDate(0, 0, 7*(ep-1))
}

func (s *Slot) label() string {
	if s.track != nil {
		return fmt.Sprintf("%02d %s", s.track.number, s.track.name)
	}
	if s.season > 0 {
		return fmt.Sprintf("S%02dE%02d", s.season, s.ep)
	}
	return ""
}

func (s *Slot) have() bool { return s.file != nil && !s.file.missing }

func (s *Slot) words() string {
	return map[string]string{"in_library": "In library", "missing": "Missing", "not_out_yet": "Not out yet", "searching": "Searching",
		"chosen": "Chosen", "downloading": "Downloading", "importing": "Importing", "better_wanted": "Better copy wanted", "failed": "Failed",
		"needs_a_decision": "Needs a decision", "stalled": "Stalled", "held": "Held", "file_missing": "File missing"}[s.state]
}

func (s *Slot) wanted() bool {
	return s.keep && s.title.keep && (s.state == "missing" || s.state == "failed" || s.state == "better_wanted")
}

func (s *Slot) setFile(f *File) {
	s.file, s.state, s.reason, s.dl = f, "in_library", "", nil
}

func (q Quality) view() M {
	return M{"resolution": q.res, "source": q.source, "codec": q.codec, "hdr": anys(q.hdr), "audio": q.audio}
}

func (q Quality) read() M {
	return M{"resolution": q.res, "source": q.source, "codec": q.codec, "hdr": anys(q.hdr), "channels": q.channels,
		"atmos": strings.Contains(q.audio, "Atmos"), "languages": A{"en"}, "group": "", "proper": false, "format": q.format,
		"bitrate": q.bitrate, "bit_depth": q.bitDeep, "lossless": q.format == "flac"}
}

func (q Quality) rank() int {
	source := map[string]int{"remux": 9, "bluray": 8, "web_dl": 7, "web_rip": 6, "tv": 5, "telesync": 1, "cam": 0}[q.source]
	return q.res*10 + source
}

func (q Quality) media() M {
	if q.format != "" {
		return M{"audio_codec": q.format, "audio_channels": "2.0", "container": q.format, "bit_depth": fmt.Sprint(q.bitDeep)}
	}
	codec := map[string]string{"h265": "HEVC", "h264": "AVC", "av1": "AV1"}[q.codec]
	return M{"video_codec": codec, "resolution": fmt.Sprintf("%dp", q.res), "hdr": strings.Join(q.hdr, " "), "audio_codec": q.audio,
		"audio_channels": q.channels, "container": "mkv", "audio_languages": A{"en", "de"}, "subtitle_languages": A{"en", "de"}}
}

func qualityOf(res int, seed int) Quality {
	switch {
	case res >= 2160:
		return Quality{res: 2160, source: pick([]string{"web_dl", "bluray", "remux"}, seed), codec: "h265", hdr: []string{"dv", "hdr10"},
			audio: "TrueHD Atmos", channels: "7.1"}
	case res >= 1080:
		return Quality{res: 1080, source: pick([]string{"web_dl", "bluray", "web_dl"}, seed), codec: pick([]string{"h264", "h265"}, seed/3),
			hdr: []string{}, audio: "DDP", channels: "5.1"}
	}
	return Quality{res: 720, source: "web_dl", codec: "h264", hdr: []string{}, audio: "AAC", channels: "2.0"}
}

func sizeOf(q Quality, minutes int) int64 {
	perMinute := map[int]float64{2160: 165e6, 1080: 58e6, 720: 26e6}[q.res]
	switch q.source {
	case "bluray":
		perMinute *= 1.5
	case "remux":
		perMinute *= 3
	}
	if minutes == 0 {
		minutes = 45
	}
	return int64(perMinute * float64(minutes) * (0.93 + float64(minutes%13)/100))
}

func (w *World) fileFor(s *Slot, q Quality, added time.Time, release string) *File {
	t := s.title
	folder := w.folderPath(s.version.folder)
	ext, size := "mkv", sizeOf(q, t.runtime())
	if s.track != nil {
		ext, size = q.format, int64(s.track.ms)*110
		if q.format == "mp3" {
			size = int64(s.track.ms) * 40
		}
	}
	f := &File{id: w.next(), version: s.version.id, path: w.pathFor(s, q, ext), size: size, added: added, q: q, release: release,
		languages: []string{"en"}, origin: "import"}
	if f.release == "" {
		f.release = releaseName(t, s, q, hash(t.ref(), s.season, s.ep))
	}
	if i := strings.LastIndex(f.release, "-"); i > 0 {
		f.group = f.release[i+1:]
	}
	if folder != "" && s.track == nil {
		f.subs = []M{w.subtitle(f, "en", "built_in", 0)}
		if s.item%3 != 1 && t.id%4 != 1 {
			f.subs = append(f.subs, w.subtitle(f, "de", "beside", 91))
		}
	}
	return f
}

func (f *File) view() M {
	return M{"ID": f.id, "Protected": f.protected, "VersionID": f.version, "RelativePath": f.path, "Size": f.size, "AddedAt": iso(f.added),
		"Quality": f.q.view(), "Languages": anys(f.languages), "MediaInfo": f.q.media(), "ReleaseName": f.release, "Group": f.group,
		"Origin": f.origin, "State": f.state()}
}

func (f *File) state() string {
	if f.missing {
		return "missing"
	}
	return "present"
}

func (w *World) seedTitles() {
	four := map[string]bool{"paper-moons": true, "orbit-nine": true, "wild-meridian": true}
	low := map[string]bool{"gold-plated-alibi": true}
	for _, cat := range catalog {
		if cat.ID == 0 {
			continue
		}
		kind, rules := 1, 1
		if cat.Kind == "show" {
			kind = 2
		}
		if four[cat.Slug] {
			rules = 2
		}
		ago := time.Duration(30+cat.ID*9) * 24 * time.Hour
		t := w.addTitle(cat, rules, kind, ago)
		for _, s := range t.slots {
			if s.state != "missing" {
				continue
			}
			res := 1080
			if four[cat.Slug] {
				res = 2160
			}
			if low[cat.Slug] {
				res = 720
			}
			added := t.added.Add(time.Duration(s.ep) * time.Hour)
			if !s.air.IsZero() && s.air.After(added) {
				added = s.air.Add(5 * time.Hour)
			}
			s.setFile(w.fileFor(s, qualityOf(res, cat.ID), added, ""))
			if low[cat.Slug] {
				s.state, s.reason = "better_wanted", "A better copy is wanted: 720p WEB is below 1080p WEB."
			}
		}
	}
	missing := func(id, season, ep int, state, reason string) *Slot {
		for _, s := range w.title(id).slots {
			if s.season == season && s.ep == ep {
				s.file, s.state, s.reason = nil, state, reason
				return s
			}
		}
		panic("no such slot")
	}
	missing(12, 1, 5, "missing", "No Release passed the Quality set yet.")
	missing(12, 1, 6, "missing", "No Release passed the Quality set yet.")
	missing(34, 2, 7, "missing", "Not searched for yet.")
	missing(23, 0, 0, "missing", "")
	gone := w.title(27).slots[0]
	gone.file.missing, gone.state, gone.reason = true, "file_missing", "The file is not where it was."
	w.title(17).slots[0].file.lost = true
	w.title(20).slots[0].file.protected = true
	w.title(20).slots[0].file.edition = "Director's Cut"
	w.title(26).keep = false
	w.title(2).tags = []string{"family", "favourites"}
	w.title(3).tags = []string{"family"}
	w.title(35).tags = []string{"documentaries"}
	w.title(16).leaves = w.last.Add(5 * 24 * time.Hour)
	w.title(25).leaves = w.last.Add(9 * 24 * time.Hour)
	second := w.newVersion(w.title(4), "1080p for travel", 1, 1)
	s := &Slot{id: w.next(), title: w.title(4), version: second, keep: true}
	s.setFile(w.fileFor(s, qualityOf(1080, 4), w.last.Add(-20*24*time.Hour), ""))
	w.title(4).slots = append(w.title(4).slots, s)
	w.title(13).leftovers = []M{
		{"file_id": w.next(), "relative_path": "Tidewater (2022)/Extras/Tidewater - behind the scenes 1080p.mkv", "size": 740_000_000, "resolution": 1080,
			"reason": "unmatched", "dropped_season": 0, "guess": nil, "dismissed": false},
		{"file_id": w.next(), "relative_path": "Tidewater (2022)/Season 2/Tidewater.2x03.720p.WEB-DL.mkv", "size": 980_000_000, "resolution": 720,
			"reason": "episode_has_file", "dropped_season": 0, "guess": M{"season": 2, "episodes": A{3}}, "dismissed": false},
	}
	for id, movies := range map[int][]string{1: {"910001", "910002", "910003"}, 3: {"910004", "910101"}} {
		w.watched[id] = map[string]bool{}
		for _, ref := range movies {
			w.watched[id]["movie:"+ref] = true
		}
		for ep := 1; ep <= 6; ep++ {
			w.watched[id][fmt.Sprintf("show:920001:1:%d", ep)] = true
		}
	}
}
