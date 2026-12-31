package main

import (
	"fmt"
	"path"
	"strings"
	"time"
)

func wantSubtitle(language string) M {
	return M{"language": language, "hearing_impaired": "normal", "forced": false, "translate_from": "", "audio": ""}
}

func (w *World) subtitle(f *File, language, place string, score int) M {
	row := M{"ID": w.next(), "file_id": f.id, "language": language, "forced": false, "hearing_impaired": false, "place": place, "codec": "srt",
		"relative_path": "", "site": "", "score": nil, "origin": "found", "state": "present", "saved_at": iso(f.added), "tries": 0,
		"next_try_at": "", "made": "", "picture": false, "track_index": nil, "sync": nil}
	switch place {
	case "built_in":
		row["track_index"], row["codec"] = 2, "subrip"
	case "beside":
		row["relative_path"] = strings.TrimSuffix(f.path, "."+extOf(f.path)) + "." + language + ".srt"
		if score > 0 {
			row["score"], row["origin"], row["site"] = score, "fetched", "OpenSubtitles.com"
		}
	case "wish":
		row["state"], row["tries"], row["codec"], row["saved_at"] = "wanted", 2, "", ""
		row["next_try_at"] = w.at(5 * time.Hour)
	}
	return row
}

func (w *World) wishFor(t *Title, item int) (A, string) {
	for _, level := range []struct {
		item int
		from string
	}{{item, "episode"}, {0, "title"}} {
		for _, row := range t.wishes {
			if m := obj(row); integer(m["item_id"]) == level.item {
				return list(m["languages"]), level.from
			}
		}
	}
	return list(w.doc("/settings/subtitles")["languages"]), "default"
}

func (w *World) wantedSubtitles(s *Slot) []M {
	wants, _ := w.wishFor(s.title, s.item)
	missing := []M{}
	keep := []M{}
	for _, row := range s.file.subs {
		if row["place"] != "wish" {
			keep = append(keep, row)
		}
	}
	for _, v := range wants {
		want := obj(v)
		found := false
		for _, row := range keep {
			found = found || row["language"] == want["language"] && truth(row["forced"]) == truth(want["forced"])
		}
		if found {
			continue
		}
		var row M
		for _, old := range s.file.subs {
			if old["place"] == "wish" && old["language"] == want["language"] && truth(old["forced"]) == truth(want["forced"]) {
				row = old
			}
		}
		if row == nil {
			row = w.subtitle(s.file, str(want["language"]), "wish", 0)
			row["forced"], row["hearing_impaired"] = truth(want["forced"]), want["hearing_impaired"] == "hi"
		}
		missing = append(missing, row)
	}
	s.file.subs = append(keep, missing...)
	return missing
}

func (w *World) subtitleSlots(match func(s *Slot) bool) []*Slot {
	out := []*Slot{}
	for _, t := range w.titles {
		if t.kind == "artist" {
			continue
		}
		for _, s := range t.slots {
			if s.have() && match(s) {
				out = append(out, s)
			}
		}
	}
	return out
}

func (w *World) subtitleSlot(id int) (*Slot, M) {
	for _, s := range w.subtitleSlots(func(*Slot) bool { return true }) {
		for _, row := range s.file.subs {
			if integer(row["ID"]) == id {
				return s, row
			}
		}
	}
	return nil, nil
}

func (w *World) languageName(code string) string {
	for _, v := range list(w.doc("/subtitles/languages")["languages"]) {
		if m := obj(v); m["code"] == code {
			return str(m["name"])
		}
	}
	return code
}

func (w *World) saveSubtitle(s *Slot, old M, site string, score int, origin, made string) M {
	language := str(old["language"])
	keep := []M{}
	for _, row := range s.file.subs {
		if !(row["language"] == language && truth(row["forced"]) == truth(old["forced"]) && row["place"] != "built_in") {
			keep = append(keep, row)
		}
	}
	row := w.subtitle(s.file, language, "beside", score)
	row["forced"], row["hearing_impaired"], row["saved_at"] = truth(old["forced"]), truth(old["hearing_impaired"]), iso(w.last)
	row["site"], row["origin"], row["made"] = site, origin, made
	if score == 0 {
		row["score"] = nil
	}
	s.file.subs = append(keep, row)
	return row
}

func (w *World) searchSubtitles(slots []*Slot, by int) []int {
	ids := []int{}
	for _, s := range slots {
		if len(ids) >= 100 {
			break
		}
		if len(w.wantedSubtitles(s)) == 0 {
			continue
		}
		s := s
		ids = append(ids, w.job("search_subtitles", time.Duration(3+len(ids)%4)*time.Second, by, func() M {
			fetched := 0
			for _, row := range w.wantedSubtitles(s) {
				if hash("subtitle", s.id, row["language"])%5 == 0 {
					row["state"], row["tries"], row["next_try_at"] = "none_good_enough", integer(row["tries"])+1, w.at(6*time.Hour)
					w.event(by, "subtitle_none", fmt.Sprintf("No %s subtitle for %s is good enough yet", w.languageName(str(row["language"])), s.title.name()),
						s.title, s, nil, M{"language": row["language"]})
					continue
				}
				got := w.saveSubtitle(s, row, "OpenSubtitles.com", 84+hash(s.id)%15, "fetched", "")
				fetched++
				w.event(by, "subtitle_fetched", fmt.Sprintf("%s subtitle saved for %s", w.languageName(str(row["language"])), s.title.name()),
					s.title, s, nil, M{"language": row["language"], "site": got["site"], "score": got["score"]})
			}
			return M{"fetched": fetched}
		}))
	}
	return ids
}

func started(ids []int) M { return M{"queued": len(ids), "job_ids": anys(ids)} }

func (c *Ctx) subtitleSheet(t *Title, item int) M {
	files := A{}
	for _, s := range t.slots {
		if !s.have() || (item > 0 && s.item != item) {
			continue
		}
		c.w.wantedSubtitles(s)
		wants, from := c.w.wishFor(t, s.item)
		label := ""
		if !s.version.main {
			label = s.version.label
		}
		files = append(files, M{"file_id": s.file.id, "item_id": s.item, "version_id": s.version.id, "version_label": label, "relative_path": s.file.path,
			"wish": M{"languages": wants, "from": from}, "subtitles": anys(s.file.subs)})
	}
	return M{"wishes": t.wishes, "files": files}
}

func (c *Ctx) subtitleChoices(s *Slot) M {
	outcomes, sites := A{}, []string{}
	for _, m := range c.w.lists["sites"] {
		if m["state"] == "enabled" {
			sites = append(sites, str(m["name"]))
		}
	}
	wants, _ := c.w.wishFor(s.title, s.item)
	stem := strings.TrimSuffix(path.Base(s.file.path), "."+extOf(s.file.path))
	for i, v := range wants {
		want := obj(v)
		out := M{"want": want, "result": "", "reason": "", "choices": A{}, "covered": A{}}
		for _, row := range s.file.subs {
			if row["language"] == want["language"] && row["place"] != "wish" && truth(row["forced"]) == truth(want["forced"]) {
				out["covered"] = append(list(out["covered"]), M{"place": row["place"], "picture": row["picture"]})
			}
		}
		choices := A{}
		for n, name := range []string{s.file.release, stem + ".WEB", stem + ".HDTV"} {
			if len(sites) == 0 {
				break
			}
			total := []int{96, 81, 38}[n]
			refused := ""
			if n == 2 {
				refused = "made for another cut"
			}
			choices = append(choices, M{"site": sites[(n+i)%len(sites)], "key": fmt.Sprintf("%d-%s-%d", s.file.id, str(want["language"]), n),
				"language": want["language"], "hearing_impaired": n == 1, "forced": want["forced"], "release_names": A{name}, "title": s.title.name(),
				"trusted": n == 0, "downloads": 18240 / (n*n*7 + 1), "machine_made": "",
				"score": M{"total": total, "refused": refused, "parts": A{
					M{"name": "title", "points": 40, "matched": true}, M{"name": "release_group", "points": 36, "matched": n == 0},
					M{"name": "source", "points": 20, "matched": n < 2}}}})
		}
		out["choices"], out["result"] = choices, "choices"
		outcomes = append(outcomes, out)
	}
	return M{"file_id": s.file.id, "outcomes": outcomes, "sites_asked": anys(sites)}
}

func (w *World) cleanSubtitle(s *Slot, row M, found bool) bool {
	ours := row["place"] == "beside" && row["origin"] != "found"
	foundOne := row["place"] == "beside" && row["origin"] == "found"
	if truth(row["_clean"]) || !(ours || found && foundOne) {
		return false
	}
	row["_clean"] = true
	w.event(0, "subtitle_cleaned", "Subtitle cleaned: "+path.Base(str(row["relative_path"])), s.title, s, nil, M{"language": row["language"]})
	return true
}

func withSubtitle(fn func(c *Ctx, s *Slot, row M) any) Handler {
	return func(c *Ctx) any {
		s, row := c.w.subtitleSlot(c.id("id"))
		if row == nil {
			return notFound()
		}
		return fn(c, s, row)
	}
}

func withAnyFile(fn func(c *Ctx, t *Title, s *Slot) any) Handler {
	return func(c *Ctx) any {
		s := c.w.fileSlot(c.id("id"))
		if s == nil {
			return notFound()
		}
		return fn(c, s.title, s)
	}
}

func subtitleKind(t *Title) string {
	if t.kind == "show" {
		return "episode"
	}
	return t.kind
}

func init() {
	on("GET /subtitles/languages", func(c *Ctx) any { return c.w.doc("/subtitles/languages") })
	on("GET /subtitles/missing", func(c *Ctx) any {
		rows, titles, perTitle, only := A{}, A{}, map[int]M{}, c.q("titles_only") == "1"
		for _, s := range c.w.subtitleSlots(func(*Slot) bool { return true }) {
			for _, row := range c.w.wantedSubtitles(s) {
				if q := c.q("language"); q != "" && !only && row["language"] != q {
					continue
				}
				if q := c.q("kind"); q != "" && !only && subtitleKind(s.title) != q {
					continue
				}
				if m := perTitle[s.title.id]; m != nil {
					m["count"] = integer(m["count"]) + 1
				} else {
					perTitle[s.title.id] = M{"id": s.title.id, "name": s.title.name(), "kind": s.title.kind, "year": s.title.year(), "count": 1}
					titles = append(titles, perTitle[s.title.id])
				}
				if q := c.qInt("title", 0); q > 0 && s.title.id != q {
					continue
				}
				rows = append(rows, M{"file_id": s.file.id, "item_id": s.item, "title_id": s.title.id, "title": s.title.name(), "kind": subtitleKind(s.title),
					"season": s.season, "episode": s.ep, "language": row["language"], "forced": row["forced"], "hearing_impaired": row["hearing_impaired"],
					"state": row["state"], "tries": row["tries"], "next_try_at": row["next_try_at"]})
			}
		}
		if only {
			return M{"titles": titles}
		}
		total := len(rows)
		rows, _, _ = page(c, rows, 100)
		out := M{"missing": rows, "total": total}
		if c.q("titles") != "0" {
			out["titles"] = titles
		}
		return out
	})
	on("POST /subtitles/missing/search", func(c *Ctx) any {
		kind, language, title := str(c.body["kind"]), str(c.body["language"]), integer(c.body["title_id"])
		return started(c.w.searchSubtitles(c.w.subtitleSlots(func(s *Slot) bool {
			if kind != "" && subtitleKind(s.title) != kind || title > 0 && s.title.id != title {
				return false
			}
			for _, row := range c.w.wantedSubtitles(s) {
				if language == "" || row["language"] == language {
					return true
				}
			}
			return false
		}), c.auth.user))
	})
	on("POST /subtitles/search", func(c *Ctx) any {
		f, t, item := integer(c.body["file_id"]), integer(c.body["title_id"]), integer(c.body["item_id"])
		return started(c.w.searchSubtitles(c.w.subtitleSlots(func(s *Slot) bool {
			if f > 0 {
				return s.file.id == f
			}
			return s.title.id == t && (item == 0 || s.item == item)
		}), c.auth.user))
	})
	on("POST /subtitles/clean", func(c *Ctx) any {
		found := c.q("found") == "true"
		c.w.quickJob("clean_subtitles", func() M {
			n := 0
			for _, s := range c.w.subtitleSlots(func(*Slot) bool { return true }) {
				for _, row := range s.file.subs {
					if c.w.cleanSubtitle(s, row, found) {
						n++
					}
				}
			}
			return M{"changed": n}
		})
		return M{"queued": true}
	})
	on("GET /titles/{id}/subtitles", withTitle(func(c *Ctx, t *Title) any { return c.subtitleSheet(t, c.qInt("item_id", 0)) }))
	on("PUT /titles/{id}/subtitle-wish", withTitle(func(c *Ctx, t *Title) any {
		item := integer(c.body["item_id"])
		wishes := A{}
		for _, row := range t.wishes {
			if integer(obj(row)["item_id"]) != item {
				wishes = append(wishes, row)
			}
		}
		if !truth(c.body["inherit"]) {
			languages := A{}
			for _, v := range list(c.body["languages"]) {
				languages = append(languages, merge(wantSubtitle(""), obj(v)))
			}
			wishes = append(wishes, M{"ID": c.w.next(), "version_id": 0, "item_id": item, "languages": languages})
		}
		t.wishes = wishes
		c.w.event(c.auth.user, "subtitle_wish_changed", t.name()+": subtitle languages changed", t, nil, nil, nil)
		return M{"wishes": wishes}
	}))
	on("POST /titles/{id}/subtitles/clean", withTitle(func(c *Ctx, t *Title) any {
		n := 0
		for _, s := range t.slots {
			if s.have() {
				for _, row := range s.file.subs {
					if c.w.cleanSubtitle(s, row, c.q("found") == "true") {
						n++
					}
				}
			}
		}
		return M{"changed": n}
	}))
	on("POST /files/{id}/subtitles/choices", withAnyFile(func(c *Ctx, t *Title, s *Slot) any { return c.subtitleChoices(s) }))
	on("POST /files/{id}/subtitles/choose", withAnyFile(func(c *Ctx, t *Title, s *Slot) any {
		parts := strings.Split(str(c.body["key"]), "-")
		if len(parts) < 3 {
			return bad(400, "that choice is not known any more")
		}
		language := strings.Join(parts[1:len(parts)-1], "-")
		old := M{"language": language}
		for _, row := range s.file.subs {
			if row["language"] == language && row["place"] == "wish" {
				old = row
			}
		}
		row := c.w.saveSubtitle(s, old, str(c.body["site"]), []int{96, 81, 38}[integer(parts[len(parts)-1])%3], "by_hand", "")
		c.w.event(c.auth.user, "subtitle_chosen", c.w.languageName(language)+" subtitle chosen by hand for "+t.name(), t, s, nil, M{"language": language})
		return M{"path": row["relative_path"]}
	}))
	on("POST /files/{id}/subtitles/translate", withAnyFile(func(c *Ctx, t *Title, s *Slot) any {
		if str(c.w.doc("/settings/subtitles/translator")["kind"]) == "" {
			return bad(409, "no translator is set up")
		}
		old := M{"language": c.body["language"], "forced": truth(c.body["forced"])}
		by := c.auth.user
		c.w.job("translate_subtitle", 4*time.Second, by, func() M {
			c.w.saveSubtitle(s, old, "", 0, "fetched", "translated")
			c.w.event(by, "subtitle_translated", c.w.languageName(str(old["language"]))+" subtitle translated for "+t.name(), t, s, nil, M{"language": old["language"]})
			return M{}
		})
		return M{"queued": true}
	}))
	on("POST /subtitles/{id}/sync", withSubtitle(func(c *Ctx, s *Slot, row M) any {
		from, to := num(c.body["from_fps"]), num(c.body["to_fps"])
		if integer(c.body["offset_ms"]) == 0 && (from == 0 || to == 0) {
			return bad(400, "say how far to move it")
		}
		row["sync"] = M{"from_subtitle_id": 0, "offset_ms": integer(c.body["offset_ms"]), "from_fps": from, "to_fps": to,
			"original": str(row["relative_path"]) + ".original"}
		c.w.event(c.auth.user, "subtitle_synced", "Subtitle timing changed: "+path.Base(str(row["relative_path"])), s.title, s, nil, M{"language": row["language"]})
		return row
	}))
	on("POST /subtitles/{id}/sync/undo", withSubtitle(func(c *Ctx, s *Slot, row M) any {
		row["sync"] = nil
		c.w.event(c.auth.user, "subtitle_synced", "Subtitle timing put back: "+path.Base(str(row["relative_path"])), s.title, s, nil, M{"language": row["language"]})
		return row
	}))
	on("POST /subtitles/{id}/clean", withSubtitle(func(c *Ctx, s *Slot, row M) any {
		return M{"changed": c.w.cleanSubtitle(s, row, c.q("found") == "true")}
	}))
	on("POST /subtitles/{id}/turn-down", withSubtitle(func(c *Ctx, s *Slot, row M) any {
		keep := []M{}
		for _, other := range s.file.subs {
			if integer(other["ID"]) != integer(row["ID"]) {
				keep = append(keep, other)
			}
		}
		s.file.subs = keep
		c.w.wantedSubtitles(s)
		c.w.event(c.auth.user, "subtitle_turned_down", "Subtitle turned down: "+path.Base(str(row["relative_path"])), s.title, s, nil,
			M{"language": row["language"], "reason": str(c.body["reason"])})
		return nil
	}))
}
