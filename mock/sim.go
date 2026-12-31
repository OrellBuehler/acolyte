package main

import (
	"fmt"
	"math"
	"sort"
	"strings"
	"time"
)

type Release struct {
	id                                    int
	title                                 *Title
	slots                                 []*Slot
	name, group, protocol                 string
	source                                int
	sourceName, state, outcome, turnedFor string
	size                                  int64
	seeders, points, rank                 int
	q                                     Quality
	passed                                bool
	reasons                               []M
	published, holdUntil                  time.Time
	files                                 []M
}

type Download struct {
	id                               int
	title                            *Title
	slots                            []*Slot
	rel                              *Release
	name, protocol, hash             string
	client                           int
	size, up                         int64
	got                              float64
	rate                             int64
	phase, state, text, hint         string
	started, finished, next          time.Time
	seeds, peers, queue              int
	limitDown, limitUp               int64
	prio, category, folder           string
	tags                             []string
	limits                           M
	outside, linked, replaced, force bool
	automatic, paused, asked         bool
	requestedBy                      string
	tracker, trackerProblem          string
	availability                     float64
	failAt                           float64
	failWhy                          string
	decide                           string
	files, trackers                  []M
	refused                          string
	kind                             string
	speedNow, upNow                  int64
}

type Job struct {
	id                  int
	kind, state, note   string
	progress            float64
	at, started, ended  time.Time
	takes               time.Duration
	result              M
	by                  int
	finish              func() M
	errCode, errMessage string
}

func (w *World) advance(now time.Time) {
	gap := now.Sub(w.last)
	if gap <= 0 {
		return
	}
	step := max(time.Second, gap/600)
	before := w.last
	for w.last.Before(now) {
		if left := now.Sub(w.last); left < step {
			if left < 200*time.Millisecond && !before.Equal(w.last) {
				break
			}
			step = left
		}
		w.last = w.last.Add(step)
		w.step(step)
	}
	w.last = now
}

func (w *World) step(d time.Duration) {
	for i := 0; i < len(w.plans); i++ {
		if p := w.plans[i]; !p.at.After(w.last) {
			w.plans = append(w.plans[:i], w.plans[i+1:]...)
			i--
			p.do()
		}
	}
	for _, j := range w.jobs {
		w.stepJob(j)
	}
	if w.stageOn("downloads") {
		active := map[int]int{}
		for _, dl := range w.downloads {
			if dl.phase == "downloading" {
				active[dl.client]++
			}
		}
		for i := len(w.downloads) - 1; i >= 0; i-- {
			w.stepDownload(w.downloads[i], d, active)
		}
	}
}

func (w *World) stageOn(name string) bool {
	for _, s := range list(w.doc("/health/states")["states"]) {
		if m := obj(s); m["key"] == "stage:"+name {
			return m["state"] == "running"
		}
	}
	return true
}

func (w *World) job(kind string, takes time.Duration, by int, finish func() M) int {
	j := &Job{id: w.next(), kind: kind, state: "queued", at: w.last, takes: takes, by: by, finish: finish}
	w.jobs = append(w.jobs, j)
	if len(w.jobs) > 300 {
		w.jobs = w.jobs[len(w.jobs)-300:]
	}
	w.tell("job", M{"id": j.id, "ID": j.id, "kind": kind, "state": "queued"})
	return j.id
}

func (w *World) quickJob(kind string, finish func() M) int {
	return w.job(kind, 2*time.Second, 0, finish)
}

func (w *World) stepJob(j *Job) {
	switch j.state {
	case "queued":
		j.state, j.started = "running", w.last
	case "running":
		passed := w.last.Sub(j.started)
		j.progress = math.Min(1, float64(passed)/float64(max(j.takes, time.Millisecond)))
		if passed < j.takes {
			return
		}
		j.state, j.ended = "done", w.last
		if j.finish != nil {
			j.result = j.finish()
		}
		if j.errCode != "" {
			j.state = "failed"
		}
		w.tell("job", M{"id": j.id, "ID": j.id, "kind": j.kind, "state": j.state})
	}
}

func (w *World) event(actor int, kind, summary string, t *Title, s *Slot, d *Download, data M) {
	e := M{"ID": w.next(), "At": iso(w.last), "Kind": kind, "Summary": summary, "TitleID": nil, "SlotID": nil, "DownloadID": nil,
		"Data": data, "GroupKey": "", "title_name": "", "episode": "", "version": "", "actor_name": "", "Actor": M{"kind": "system", "id": 0}}
	if data == nil {
		e["Data"] = M{}
	}
	if actor > 0 {
		e["Actor"], e["actor_name"] = M{"kind": "user", "id": actor}, w.who(actor)["display_name"]
	}
	if t != nil {
		e["TitleID"], e["title_name"] = t.id, t.name()
	}
	if s != nil {
		e["SlotID"], e["episode"] = s.id, s.label()
		if !s.version.main {
			e["version"] = s.version.label
		}
	}
	if d != nil {
		e["DownloadID"], e["GroupKey"] = d.id, fmt.Sprintf("d%d", d.id)
	}
	w.events = append(w.events, e)
	if len(w.events) > 2000 {
		w.events = w.events[len(w.events)-2000:]
	}
	live := merge(M{"id": e["ID"], "kind": kind}, e)
	if t != nil {
		live["title_id"] = t.id
	}
	w.tell("event", live)
}

func (w *World) changedTitle(t *Title) {
	if t != nil {
		w.tell("title", M{"id": t.id, "title_id": t.id})
	}
}

func (w *World) setSlots(d *Download, state, reason string) {
	for _, s := range d.slots {
		s.state, s.reason, s.dl = state, reason, d
		w.tell("slot", M{"id": s.id, "slot_id": s.id, "title_id": s.title.id, "state": state, "reason": reason})
	}
}

func (w *World) changedDownload(d *Download) {
	w.tell("download", M{"id": d.id, "state": d.state, "state_reason": d.text, "progress": d.got, "speed": d.speedNow, "up_speed": d.upNow,
		"seeds": d.seeds, "peers": d.peers, "eta": d.eta()})
}

func (d *Download) eta() int {
	if d.speedNow <= 0 {
		return 0
	}
	return int(float64(d.size) * (1 - d.got) / float64(d.speedNow))
}

func (d *Download) left() int64 { return int64(float64(d.size) * (1 - d.got)) }

func (d *Download) ratio() float64 {
	if d.size == 0 {
		return 0
	}
	return math.Round(float64(d.up)/float64(d.size)*100) / 100
}

func (w *World) client(id int) M { return w.find("downloaders", "id", id) }

func (w *World) clientLimit(id int) (down, up int64, paused bool) {
	c := w.client(id)
	if c == nil {
		return 0, 0, true
	}
	down, up = int64(num(c["_down"])), int64(num(c["_up"]))
	if truth(c["_slow"]) {
		down, up = 2_000_000, 200_000
	}
	return down, up, truth(c["_paused"]) || w.paused
}

func (w *World) stepDownload(d *Download, gap time.Duration, active map[int]int) {
	seconds := gap.Seconds()
	clientDown, clientUp, clientPaused := w.clientLimit(d.client)
	wobble := 0.82 + 0.36*float64(hash(d.id, w.last.Unix()/3)%100)/100
	d.speedNow, d.upNow = 0, 0
	if d.state == "seeding" {
		if !clientPaused && !d.paused {
			d.upNow = int64(float64(300_000+hash(d.hash)%2_400_000) * wobble)
			if limit := smaller(clientUp, d.limitUp); limit > 0 {
				d.upNow = min(d.upNow, limit)
			}
			d.up += int64(float64(d.upNow) * seconds)
		}
		return
	}
	set := func(phase, state, text, hint string) {
		d.phase, d.state, d.text, d.hint = phase, state, text, hint
		w.changedDownload(d)
	}
	switch d.phase {
	case "waiting":
		if d.paused {
			set("paused", "paused", "", "")
			return
		}
		if clientPaused {
			return
		}
		if active[d.client] < 3 || d.force || active[d.client] < 8 && d.started.After(w.started) {
			active[d.client]++
			d.queue = 0
			set("downloading", "downloading", "", "")
			w.setSlots(d, "downloading", "")
			w.event(0, "download_downloading", w.about(d)+": downloading", d.title, d.first(), d, M{"release": d.name, "progress": d.got})
		}
	case "paused":
		if !d.paused {
			set("waiting", "queued", "", "")
		}
	case "stalled":
		if d.paused {
			set("paused", "paused", "", "")
		}
	case "downloading":
		if d.paused || clientPaused {
			if d.paused {
				set("paused", "paused", "", "")
			}
			return
		}
		if d.hint != "" {
			if w.last.After(d.next) {
				w.nextStage(d, set)
			}
			return
		}
		d.speedNow = int64(float64(d.rate) * wobble)
		if limit := smaller(clientDown, d.limitDown); limit > 0 {
			d.speedNow = min(d.speedNow, limit)
		}
		if d.protocol == "torrent" {
			d.upNow = d.speedNow / 14
			if limit := smaller(clientUp, d.limitUp); limit > 0 {
				d.upNow = min(d.upNow, limit)
			}
			d.up += int64(float64(d.upNow) * seconds)
		}
		d.got += float64(d.speedNow) * seconds / float64(max(d.size, 1))
		if d.failAt > 0 && d.got >= d.failAt {
			w.failDownload(d, d.failWhy)
			return
		}
		if d.got >= 1 {
			d.got, d.speedNow = 1, 0
			w.nextStage(d, set)
		} else if len(w.listeners) > 0 {
			w.changedDownload(d)
		}
	case "waiting_to_import":
		if w.last.After(d.next) {
			d.next = w.last.Add(4 * time.Second)
			set("importing", "completed", "", "")
			w.setSlots(d, "importing", "")
		}
	case "importing":
		if w.last.After(d.next) {
			w.importDownload(d)
		}
	}
}

func smaller(a, b int64) int64 {
	if a == 0 || (b > 0 && b < a) {
		return b
	}
	return a
}

func (d *Download) first() *Slot {
	if len(d.slots) > 0 {
		return d.slots[0]
	}
	return nil
}

func (w *World) nextStage(d *Download, set func(phase, state, text, hint string)) {
	order := []string{"checking"}
	if d.protocol == "usenet" {
		order = []string{"verifying", "unpacking", "finishing"}
	}
	for i, hint := range order {
		if (i == 0 && d.hint == "") || (i > 0 && d.hint == order[i-1]) {
			d.next = w.last.Add(4 * time.Second)
			set("downloading", "downloading", "", hint)
			return
		}
	}
	d.finished = w.last
	w.event(0, "download_finished", w.about(d)+": finished downloading", d.title, d.first(), d, w.downloadFacts(d))
	if len(d.slots) == 0 {
		set("done", map[string]string{"torrent": "seeding", "usenet": "completed"}[d.protocol], "", "")
		return
	}
	d.next = w.last.Add(2 * time.Second)
	set("waiting_to_import", "completed", "", "")
}

func (w *World) about(d *Download) string {
	if d.title == nil {
		return d.name
	}
	if len(d.slots) == 1 && d.slots[0].label() != "" {
		return d.title.name() + " " + d.slots[0].label()
	}
	return d.title.name()
}

func (w *World) downloadFacts(d *Download) M {
	facts := M{"release": d.name, "size": d.size, "downloader": str(w.client(d.client)["name"])}
	if d.rel != nil {
		facts["release_id"], facts["source_name"], facts["quality"] = d.rel.id, d.rel.sourceName, qualityWords(d.rel.q)
	}
	return facts
}

func qualityWords(q Quality) string {
	if q.format != "" {
		return strings.ToUpper(q.format)
	}
	if q.res == 2160 {
		return "4K"
	}
	return fmt.Sprintf("%dp", q.res)
}

func (w *World) failDownload(d *Download, why string) {
	d.phase, d.state, d.text, d.hint, d.speedNow, d.finished = "failed", "failed", why, "", 0, w.last
	if d.rel != nil {
		d.rel.state = "turned_down"
		d.rel.turnedFor = why
	}
	for _, s := range d.slots {
		s.dl = nil
		s.state, s.reason = "failed", why
		w.tell("slot", M{"id": s.id, "slot_id": s.id, "title_id": s.title.id, "state": "failed", "reason": why})
	}
	facts := w.downloadFacts(d)
	facts["reason"] = why
	w.event(0, "download_failed", w.about(d)+": the download failed", d.title, d.first(), d, facts)
	w.changedDownload(d)
}

func (w *World) importDownload(d *Download) {
	if d.decide != "" {
		d.phase, d.state, d.text = "needs_a_decision", "completed", d.decide
		w.setSlots(d, "needs_a_decision", d.decide)
		w.event(0, "needs_decision", w.about(d)+" needs a decision", d.title, d.first(), d, M{"reason": d.decide, "download_id": d.id})
		w.changedDownload(d)
		return
	}
	plan, result := A{}, A{}
	upgraded := false
	from := ""
	for i, s := range d.slots {
		q := Quality{res: 1080, source: "web_dl", codec: "h264", hdr: []string{}, audio: "DDP", channels: "5.1"}
		if d.rel != nil {
			q = d.rel.q
		}
		if s.file != nil {
			upgraded, from = true, qualityWords(s.file.q)
			w.hold(s.title, s, true)
		}
		file := w.fileFor(s, q, w.last, d.name)
		if d.rel != nil {
			file.size = d.size / int64(len(d.slots))
		}
		s.setFile(file)
		source := fmt.Sprintf("%s/%s/%02d.%s", d.folder, d.name, i+1, "mkv")
		plan = append(plan, M{"source_file": source, "target_path": w.folderPath(s.version.folder) + "/" + file.path})
		result = append(result, M{"source_file": source, "outcome": "placed", "placed_by": "hardlink", "error": ""})
		w.tell("slot", M{"id": s.id, "slot_id": s.id, "title_id": s.title.id, "state": "in_library", "reason": ""})
	}
	record := M{"ID": w.next(), "DownloadID": d.id, "Kind": "download", "State": "done", "Plan": plan, "Result": result}
	w.imports = append(w.imports, record)
	d.phase, d.state = "done", "completed"
	if d.protocol == "torrent" {
		d.state = "seeding"
	}
	facts := w.downloadFacts(d)
	if d.title != nil {
		facts["folder"] = w.folderPath(d.title.folder) + "/" + w.dirOf(d.title)
	}
	kind := "import_done"
	if upgraded {
		kind = "file_replaced"
		facts["old_quality"], facts["new_quality"] = from, qualityWords(d.rel.q)
	}
	w.event(0, kind, w.about(d)+": imported", d.title, d.first(), d, facts)
	w.tell("import", record)
	w.changedDownload(d)
	w.changedTitle(d.title)
	w.settleAsks(d.title)
}

func (w *World) hold(t *Title, s *Slot, replaced bool) {
	f := s.file
	if f == nil || f.missing {
		return
	}
	by := ""
	if replaced {
		by = "a better copy"
	}
	w.holding = append(w.holding, M{"id": w.next(), "path": w.folderPath(s.version.folder) + "/" + f.path, "held_path": "/config/holding/" + fmt.Sprint(f.id) + ".mkv",
		"folder": w.folderPath(s.version.folder), "title_id": t.id, "title": t.name(), "kind": t.kind, "title_deleted": false, "size": f.size,
		"deleted_at": iso(w.last), "expires_at": w.at(time.Duration(max(1, integer(w.doc("/settings/files")["holding_days"]))) * 24 * time.Hour),
		"replaced": replaced, "replaced_by": by, "_slot": s.id, "_file": f})
}

func releaseName(t *Title, s *Slot, q Quality, seed int) string {
	groups := []string{"HRBR", "TIDE", "LANTERN", "KESTREL", "NOVA9", "DRIFT"}
	name := strings.NewReplacer(" ", ".", "'", "", "&", "and", ",", "", ":", "").Replace(t.name())
	if q.format != "" {
		album := ""
		if s != nil && s.album != nil {
			album = strings.ReplaceAll(s.album.Name, " ", ".") + "-" + s.album.Date[:4]
		}
		return fmt.Sprintf("%s-%s-%s-%s", name, album, strings.ToUpper(q.format), pick(groups, seed))
	}
	parts := []string{name}
	if t.kind == "movie" {
		parts = append(parts, fmt.Sprint(t.year()))
	} else if s != nil {
		parts = append(parts, s.label())
	}
	parts = append(parts, fmt.Sprintf("%dp", q.res), map[string]string{"web_dl": "WEB-DL", "web_rip": "WEBRip", "bluray": "BluRay", "remux": "BluRay.REMUX",
		"tv": "HDTV", "telesync": "TS", "cam": "CAM"}[q.source])
	if contains(q.hdr, "dv") {
		parts = append(parts, "DV")
	}
	if len(q.hdr) > 0 {
		parts = append(parts, "HDR")
	}
	parts = append(parts, map[string]string{"DDP": "DDP5.1", "AAC": "AAC2.0", "TrueHD Atmos": "TrueHD.7.1.Atmos"}[q.audio],
		map[string]string{"h264": "H.264", "h265": "H.265"}[q.codec])
	return strings.Join(parts, ".") + "-" + pick(groups, seed)
}

func stepOf(q Quality) string {
	switch q.format {
	case "flac":
		return "lossless"
	case "mp3":
		return "lossy_high"
	}
	source := map[string]string{"web_dl": "web", "web_rip": "web", "bluray": "bluray", "remux": "remux", "tv": "tv"}[q.source]
	if source == "" {
		return q.source
	}
	return fmt.Sprintf("%dp_%s", q.res, source)
}

func (w *World) allowedSteps(rules int) []string {
	return strs(w.ruleDoc(rules)["allowed"])
}

func (w *World) judge(r *Release, v *Version) {
	r.passed, r.outcome, r.reasons, r.points = false, "", nil, 0
	step := stepOf(r.q)
	steps := w.allowedSteps(v.rules)
	for i, s := range steps {
		if s == step {
			r.passed, r.rank = true, i+1
		}
	}
	if r.q.codec == "h265" {
		r.points += 10
	}
	if r.q.source == "web_dl" {
		r.points += 5
	}
	if len(r.q.hdr) > 0 {
		r.points += 20
	}
	if !r.passed {
		r.outcome = "refused"
		text := "Quality " + strings.ReplaceAll(step, "_", " ") + " is off in " + w.ruleName(v.rules)
		if r.q.source == "telesync" {
			text = "Telesync is never taken"
		}
		r.reasons = append(r.reasons, M{"code": "quality_off", "effect": "fail", "text": text})
	}
	if r.size > 0 && r.q.res > 0 && r.size < 200_000_000 {
		r.passed, r.outcome = false, "refused"
		r.reasons = append(r.reasons, M{"code": "too_small", "effect": "fail", "text": "Too small for the runtime"})
	}
	if r.points > 0 {
		r.reasons = append(r.reasons, M{"code": "points", "effect": "rank", "text": fmt.Sprintf("%d points", r.points)})
	}
	if r.state == "turned_down" {
		r.passed, r.outcome = false, "turned_down"
	}
	if r.passed && r.holdUntil.After(w.last) {
		r.outcome, r.state = "held", "held"
		r.reasons = append(r.reasons, M{"code": "early", "effect": "hold", "text": "Waits for the release date"})
	}
}

type scope struct {
	t      *Title
	slots  []*Slot
	season int
	pack   bool
	key    string
}

func (w *World) scopeOf(t *Title, slot, item, season, version, album int) *scope {
	v := t.main()
	if x := t.version(version); x != nil {
		v = x
	}
	sc := &scope{t: t, season: season}
	if s := w.slot(slot); s != nil && s.title == t {
		if s.season > 0 {
			item = s.item
		}
		v = s.version
	}
	for _, s := range t.slots {
		switch {
		case s.version != v:
		case t.kind == "movie",
			item > 0 && s.item == item,
			item == 0 && season > 0 && s.season == season,
			item == 0 && album > 0 && s.album != nil && s.album.id == album:
			if s.state != "not_out_yet" {
				sc.slots = append(sc.slots, s)
			}
		}
	}
	sc.pack = item == 0 && (season > 0 || album > 0)
	sc.key = fmt.Sprintf("%d/%d/%d/%d/%d", t.id, v.id, item, season, album)
	return sc
}

func (w *World) wantedScopes(t *Title) []*scope {
	out := []*scope{}
	seen := map[string]bool{}
	for _, s := range t.slots {
		if !s.wanted() || !s.version.keep {
			continue
		}
		var sc *scope
		switch {
		case s.album != nil:
			sc = w.scopeOf(t, 0, 0, 0, s.version.id, s.album.id)
		case s.season > 0:
			sc = w.scopeOf(t, 0, 0, s.season, s.version.id, 0)
			missing := 0
			for _, x := range sc.slots {
				if x.wanted() {
					missing++
				}
			}
			if missing < len(sc.slots) || missing < 3 {
				sc = w.scopeOf(t, 0, s.item, 0, s.version.id, 0)
			}
		default:
			sc = w.scopeOf(t, s.id, 0, 0, s.version.id, 0)
		}
		if !seen[sc.key] {
			seen[sc.key] = true
			out = append(out, sc)
		}
	}
	return out
}

func (w *World) releasesFor(sc *scope) []*Release {
	if have, ok := w.scopes[sc.key]; ok {
		for _, r := range have {
			if r.state != "chosen" {
				w.judge(r, sc.slots0().version)
			}
		}
		return have
	}
	if len(sc.slots) == 0 {
		return nil
	}
	first := sc.slots[0]
	type spec struct {
		res               int
		source, codec     string
		hdr               []string
		audio, ch, format string
		protocol          string
		scale             float64
	}
	specs := []spec{
		{2160, "web_dl", "h265", []string{"dv", "hdr10"}, "TrueHD Atmos", "7.1", "", "torrent", 1},
		{2160, "bluray", "h265", []string{"hdr10"}, "TrueHD Atmos", "7.1", "", "usenet", 1.1},
		{2160, "remux", "h265", []string{"dv", "hdr10"}, "TrueHD Atmos", "7.1", "", "torrent", 1},
		{1080, "web_dl", "h264", nil, "DDP", "5.1", "", "torrent", 1},
		{1080, "web_dl", "h265", nil, "DDP", "5.1", "", "usenet", 0.7},
		{1080, "bluray", "h264", nil, "DDP", "5.1", "", "usenet", 1},
		{1080, "bluray", "h265", nil, "DDP", "5.1", "", "torrent", 0.8},
		{1080, "tv", "h264", nil, "DDP", "5.1", "", "torrent", 0.8},
		{720, "web_dl", "h264", nil, "AAC", "2.0", "", "torrent", 1},
		{1080, "telesync", "h264", nil, "AAC", "2.0", "", "torrent", 0.3},
	}
	if first.track != nil {
		specs = []spec{
			{0, "web_dl", "", nil, "", "2.0", "flac", "torrent", 1},
			{0, "web_dl", "", nil, "", "2.0", "flac", "usenet", 1},
			{0, "web_dl", "", nil, "", "2.0", "mp3", "torrent", 1},
			{0, "web_dl", "", nil, "", "2.0", "mp3", "usenet", 1},
		}
	}
	out := []*Release{}
	for i, sp := range specs {
		seed := hash(sc.key, i)
		src := w.sourceFor(sp.protocol, seed)
		if src == nil {
			continue
		}
		q := Quality{res: sp.res, source: sp.source, codec: sp.codec, hdr: append([]string{}, sp.hdr...), audio: sp.audio, channels: sp.ch, format: sp.format}
		switch sp.format {
		case "flac":
			q.bitDeep, q.bitrate = 16, 960
		case "mp3":
			q.bitrate = 320
		}
		size := int64(0)
		for _, s := range sc.slots {
			if s.track != nil {
				size += int64(s.track.ms) * int64(map[string]int{"flac": 110, "mp3": 40}[sp.format])
			} else {
				size += int64(float64(sizeOf(q, sc.t.runtime())) * sp.scale)
			}
		}
		name := releaseName(sc.t, first, q, seed)
		if sc.pack && first.track == nil {
			name = strings.Replace(name, first.label(), fmt.Sprintf("S%02d", sc.season), 1)
		}
		r := &Release{id: w.next(), title: sc.t, slots: sc.slots, name: name, protocol: sp.protocol, source: integer(src["id"]), sourceName: str(src["name"]),
			size: size, seeders: -1, q: q, published: w.last.Add(-time.Duration(3+seed%900) * time.Hour)}
		r.group = name[strings.LastIndex(name, "-")+1:]
		if sp.protocol == "torrent" {
			r.seeders = 4 + seed%480
		}
		for n, s := range sc.slots {
			ext := "mkv"
			if s.track != nil {
				ext = sp.format
			}
			r.files = append(r.files, M{"path": fmt.Sprintf("%s/%02d.%s", name, n+1, ext), "size": size / int64(len(sc.slots))})
		}
		r.files = append(r.files, M{"path": name + "/" + name + ".nfo", "size": 4_200})
		w.releases[r.id] = r
		w.judge(r, first.version)
		out = append(out, r)
	}
	sort.SliceStable(out, func(i, j int) bool {
		if out[i].passed != out[j].passed {
			return out[i].passed
		}
		return out[i].rank*1000+out[i].points > out[j].rank*1000+out[j].points
	})
	w.scopes[sc.key] = out
	return out
}

func (sc *scope) slots0() *Slot { return sc.slots[0] }

func (w *World) sourceFor(protocol string, seed int) M {
	fit := []M{}
	for _, s := range w.lists["sources"] {
		if s["protocol"] == protocol && s["state"] != "paused" {
			fit = append(fit, s)
		}
	}
	if len(fit) == 0 {
		return nil
	}
	return fit[seed%len(fit)]
}

func (w *World) search(sc *scope, by int, pickOne bool) int {
	t := sc.t
	for _, s := range sc.slots {
		if s.dl == nil && s.file == nil {
			s.state = "searching"
			w.tell("slot", M{"id": s.id, "slot_id": s.id, "title_id": t.id, "state": s.state})
		}
	}
	return w.job("search", 5*time.Second, by, func() M {
		found := w.releasesFor(sc)
		t.lastSearch = w.last
		w.event(by, "search_done", "Searched for "+t.name(), t, nil, nil, M{"found": len(found)})
		chosen := 0
		if pickOne {
			for _, r := range found {
				if r.passed && r.state == "" && w.betterThanHave(r, sc) {
					w.choose(r, sc.slots, by, false)
					chosen = r.id
					break
				}
			}
		}
		for _, s := range sc.slots {
			if s.state == "searching" {
				s.state, s.reason = "missing", "No Release passed the Quality set yet."
				if s.file != nil {
					s.state, s.reason = "in_library", ""
				}
				w.tell("slot", M{"id": s.id, "slot_id": s.id, "title_id": t.id, "state": s.state, "reason": s.reason})
			}
		}
		w.tell("releases", M{"title_id": t.id})
		return M{"found": len(found), "chosen": chosen}
	})
}

func (w *World) betterThanHave(r *Release, sc *scope) bool {
	for _, s := range sc.slots {
		if s.dl == nil && (s.file == nil || r.q.rank() > s.file.q.rank()) {
			return true
		}
	}
	return false
}

func (w *World) choose(r *Release, slots []*Slot, by int, force bool) *Download {
	take := []*Slot{}
	for _, s := range slots {
		if s.dl != nil && s.dl.phase != "done" {
			if !force && !s.dl.finished.IsZero() {
				continue
			}
			w.dropDownload(s.dl, false)
		}
		take = append(take, s)
	}
	client := w.clientFor(r.protocol)
	if client == nil || len(take) == 0 {
		return nil
	}
	r.state = "chosen"
	d := &Download{id: w.next(), title: r.title, slots: take, rel: r, name: r.name, protocol: r.protocol, hash: fmt.Sprintf("%040x", hash(r.name)),
		client: integer(client["id"]), size: r.size, rate: min(max(r.size/95, 1_500_000), 112_000_000), phase: "waiting", state: "queued", started: w.last,
		prio: "normal", category: w.categoryOf(client, r.title.kind), folder: "/downloads/complete", tags: []string{}, automatic: by == 0,
		kind: r.title.kind, availability: 1.4}
	if r.protocol == "torrent" {
		d.seeds, d.peers, d.tracker = max(1, r.seeders/3), r.seeders/9, "tracker."+slug(r.sourceName)+".demo"
		d.availability = float64(1 + d.seeds)
	}
	if by > 0 {
		d.requestedBy = str(w.who(by)["display_name"])
	}
	if ask := w.askFor(r.title.kind, r.title.ref()); ask != nil {
		d.requestedBy = str(w.who(ask.by)["display_name"])
	}
	w.downloads = append(w.downloads, d)
	kind := "release_chosen"
	if by > 0 {
		kind = "release_chosen_by_hand"
	}
	w.event(by, kind, w.about(d)+": chose "+r.name, r.title, take[0], d, w.downloadFacts(d))
	w.event(0, "download_queued", w.about(d)+": sent to "+str(client["name"]), r.title, take[0], d, w.downloadFacts(d))
	w.setSlots(d, "chosen", "")
	w.changedDownload(d)
	w.changedTitle(r.title)
	return d
}

func (w *World) categoryOf(client M, kind string) string {
	return str(client[map[string]string{"movie": "category_movies", "show": "category_shows", "artist": "category_music"}[kind]])
}

func (w *World) clientFor(protocol string) M {
	for _, c := range w.lists["downloaders"] {
		if c["protocol"] == protocol {
			return c
		}
	}
	return nil
}

func (w *World) download(id int) *Download {
	for _, d := range w.downloads {
		if d.id == id {
			return d
		}
	}
	return nil
}

func (w *World) item(client int, hash string) *Download {
	for _, d := range w.downloads {
		if d.client == client && d.hash == hash {
			return d
		}
	}
	return nil
}

func (w *World) dropDownload(d *Download, deleted bool) {
	for i, x := range w.downloads {
		if x == d {
			w.downloads = append(append([]*Download{}, w.downloads[:i]...), w.downloads[i+1:]...)
			break
		}
	}
	for _, s := range d.slots {
		if s.dl == d || (s.dl == nil && s.state == "failed") {
			s.dl = nil
			if s.file != nil {
				s.state, s.reason = "in_library", ""
			} else {
				s.state, s.reason = "missing", ""
			}
			w.tell("slot", M{"id": s.id, "slot_id": s.id, "title_id": s.title.id, "state": s.state})
		}
	}
	if d.rel != nil && d.rel.state == "chosen" {
		d.rel.state = ""
	}
	w.tell("download", M{"id": d.id, "state": "removed"})
	w.changedTitle(d.title)
}
