package main

import (
	"fmt"
	"regexp"
	"strings"
)

var token0 = regexp.MustCompile(`\{([a-z_]+)\}`)

func render(pattern string, values map[string]string) string {
	out := token0.ReplaceAllStringFunc(pattern, func(m string) string { return values[m[1:len(m)-1]] })
	return strings.TrimSpace(strings.Join(strings.Fields(strings.ReplaceAll(out, "()", "")), " "))
}

func (w *World) naming() M { return obj(w.doc("/settings/naming")["naming"]) }

func namedName(rules M, key, s string) string {
	dash := " -"
	switch rules[key] {
	case "delete":
		dash = ""
	case "dash":
		dash = "-"
	}
	return strings.NewReplacer(":", dash, "/", "-", "?", "", "\"", "").Replace(s)
}

func letterOf(name string) string { return strings.ToUpper(name[:1]) + "/" }

func movieFolder(rules M, name, genre string, year int) string {
	v := map[string]string{"title": namedName(rules, "colon", name), "year": fmt.Sprint(year)}
	out := render(str(rules["folder_pattern"]), v)
	if truth(rules["group_by_letter"]) {
		out = letterOf(name) + out
	}
	if truth(rules["group_by_genre"]) {
		out = genre + "/" + out
	}
	return out
}

func showFolder(rules M, name string, year int) string {
	out := render(str(rules["show_folder_pattern"]), map[string]string{"title": namedName(rules, "show_colon", name), "year": fmt.Sprint(year)})
	if truth(rules["show_group_by_letter"]) {
		out = letterOf(name) + out
	}
	return out
}

func seasonFolder(rules M, season int) string {
	if season == 0 {
		return str(rules["specials_folder"]) + "/"
	}
	return render(str(rules["season_folder_pattern"]), map[string]string{"season": fmt.Sprint(season)}) + "/"
}

func (w *World) dirOf(t *Title) string {
	rules := w.naming()
	switch t.kind {
	case "movie":
		return movieFolder(rules, t.name(), t.cat.Genre, t.year())
	case "show":
		return showFolder(rules, t.name(), t.year())
	}
	return render(str(rules["artist_folder_pattern"]), map[string]string{"artist": namedName(rules, "music_colon", t.name())})
}

func (w *World) pathFor(s *Slot, q Quality, ext string) string {
	t, rules := s.title, w.naming()
	quality := fmt.Sprintf("%dp %s", q.res, map[string]string{"web_dl": "WEB", "web_rip": "WEBRip", "bluray": "BluRay", "remux": "Remux", "tv": "TV"}[q.source])
	name := ""
	switch {
	case s.track != nil:
		v := map[string]string{"artist": namedName(rules, "music_colon", t.name()), "album": namedName(rules, "music_colon", s.album.Name), "year": s.album.Date[:4], "disc": "1",
			"track": fmt.Sprintf("%02d", s.track.number), "track_title": namedName(rules, "music_colon", s.track.name), "format": strings.ToUpper(q.format)}
		name = render(str(rules["album_folder_pattern"]), v) + "/" + render(str(rules["track_pattern"]), v)
	case s.season > 0:
		name = render(str(rules["episode_pattern"]), map[string]string{"title": namedName(rules, "show_colon", t.name()), "year": fmt.Sprint(t.year()), "episode": s.label(),
			"season": fmt.Sprint(s.season), "episode_title": namedName(rules, "show_colon", episodeName(t.cat, s.season, s.ep, false)), "quality": quality, "air_date": day(s.air)})
		if t.seasonFolders != "off" && (truth(rules["season_folders"]) || t.seasonFolders == "on") {
			name = seasonFolder(rules, s.season) + name
		}
	default:
		name = render(str(rules["file_pattern"]), map[string]string{"title": namedName(rules, "colon", t.name()), "year": fmt.Sprint(t.year()), "quality": quality, "edition": s.version.edition})
	}
	if !s.version.main {
		name += " - " + s.version.label
	}
	return w.dirOf(t) + "/" + name + "." + ext
}

func namingExamples(rules M) M {
	movie := movieFolder(rules, "Harbor Lights", "Drama", 2024)
	show := showFolder(rules, "Tidewater", 2022)
	season := func(n int) string {
		if n > 0 && !truth(rules["season_folders"]) {
			return ""
		}
		return seasonFolder(rules, n)
	}
	digits := max(1, integer(rules["absolute_digits"]))
	episode := func(pattern string, n int, words M) string {
		v := map[string]string{"title": "Tidewater", "year": "2022", "season": fmt.Sprint(n), "quality": "1080p WEB", "absolute": fmt.Sprintf("%0*d", digits, 12)}
		for k, x := range words {
			v[k] = str(x)
		}
		return show + "/" + season(n) + render(str(rules[pattern]), v) + ".mkv"
	}
	multi := map[string]string{"range": "S01E02-E03", "extend": "S01E02-03", "repeat": "S01E02E03"}[str(rules["multi_episode_style"])]
	if multi == "" {
		multi = "S01E02-E03"
	}
	airs := map[string]string{"dash": "2026-03-14", "dot": "2026.03.14", "space": "2026 03 14"}[str(rules["air_date_style"])]
	if airs == "" {
		airs = "2026-03-14"
	}
	music := map[string]string{"artist": "The Slow Harbour", "album": "Night Ferry", "year": "2025", "track": "03", "disc": "2", "track_title": "Low Water", "format": "FLAC"}
	artist, album := render(str(rules["artist_folder_pattern"]), music), render(str(rules["album_folder_pattern"]), music)
	disc := ""
	if truth(rules["disc_folders"]) {
		disc = render(str(rules["disc_folder_pattern"]), music) + "/"
	}
	return M{
		"example":        render(str(rules["file_pattern"]), map[string]string{"title": "Harbor Lights", "year": "2024", "quality": "1080p BluRay"}) + ".mkv",
		"example_folder": movie,
		"example_episodes": M{"show_folder": show, "episode": episode("episode_pattern", 1, M{"episode": "S01E02", "episode_title": "The Mill"}),
			"multi":   episode("episode_pattern", 1, M{"episode": multi, "episode_title": "The Mill + Flood"}),
			"special": episode("episode_pattern", 0, M{"episode": "S00E01", "episode_title": "Behind the scenes"}),
			"daily":   episode("daily_pattern", 2026, M{"episode": "S2026E14", "air_date": airs, "episode_title": "Guests"}),
			"anime":   episode("anime_pattern", 5, M{"episode": "S05E12", "episode_title": "Rain"})},
		"example_music": M{"artist_folder": artist, "album_folder": album, "track": artist + "/" + album + "/" + render(str(rules["track_pattern"]), music) + ".flac",
			"multi_disc": artist + "/" + album + "/" + disc + render(str(rules["multi_disc_track_pattern"]), music) + ".flac",
			"various":    "Various Artists/" + album + "/" + render(str(rules["track_pattern"]), music) + ".mp3"},
	}
}

func (c *Ctx) namingView() M {
	d := c.w.doc("/settings/naming")
	return merge(M{"naming": d["naming"], "words": d["words"]}, namingExamples(c.w.naming()))
}

func init() {
	on("GET /settings/naming", func(c *Ctx) any { return c.namingView() })
	on("PUT /settings/naming", func(c *Ctx) any {
		merge(c.w.naming(), c.body)
		return c.namingView()
	})
	on("POST /settings/naming/example", func(c *Ctx) any {
		return namingExamples(merge(clone(c.w.naming()).(M), c.body))
	})
}
