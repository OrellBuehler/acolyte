package main

import (
	"embed"
	"encoding/json"
	"strconv"
	"strings"
	"time"
)

//go:embed data/catalog.json data/operations.json data/defaults.json data/version.txt data/two-factor-qr.txt
var dataFiles embed.FS

//go:embed data/trailer.mp4
var sampleClip []byte

type M = map[string]any
type A = []any

type CatalogTitle struct {
	Slug       string  `json:"slug"`
	Kind       string  `json:"kind"`
	ID         int     `json:"id"`
	Tmdb       string  `json:"tmdb"`
	Name       string  `json:"name"`
	Year       int     `json:"year"`
	Genre      string  `json:"genre"`
	GenreDE    string  `json:"genre_de"`
	Runtime    int     `json:"runtime"`
	Score      float64 `json:"score"`
	Rating     string  `json:"rating"`
	Tagline    string  `json:"tagline"`
	TaglineDE  string  `json:"tagline_de"`
	Overview   string  `json:"overview"`
	OverviewDE string  `json:"overview_de"`
	Upcoming   bool    `json:"upcoming"`
	Episodes   []int   `json:"episodes"`
	Cast       []struct {
		Person    int    `json:"person"`
		Character string `json:"character"`
	} `json:"cast"`
}

type Operation struct {
	Need string
	Part string
}

var (
	version    string
	catalog    []*CatalogTitle
	people     []string
	bySlug     = map[string]*CatalogTitle{}
	byTmdb     = map[string]*CatalogTitle{}
	operations = map[string]Operation{}
	defaults   map[string]json.RawMessage
)

var _ = load()

func load() bool {
	version = strings.TrimSpace(string(read("version.txt")))
	var c struct {
		People []string        `json:"people"`
		Titles []*CatalogTitle `json:"titles"`
	}
	must(json.Unmarshal(read("catalog.json"), &c))
	catalog, people = c.Titles, c.People
	for _, t := range catalog {
		bySlug[t.Slug] = t
		byTmdb[t.Tmdb] = t
	}
	var ops map[string][2]string
	must(json.Unmarshal(read("operations.json"), &ops))
	for key, v := range ops {
		operations[key] = Operation{v[0], v[1]}
	}
	must(json.Unmarshal(read("defaults.json"), &defaults))
	return true
}

func read(name string) []byte {
	b, err := dataFiles.ReadFile("data/" + name)
	must(err)
	return b
}

func must(err error) {
	if err != nil {
		panic(err)
	}
}

func defaultDoc(path string, now time.Time) M {
	raw, ok := defaults[path]
	if !ok {
		panic("no recorded default for " + path)
	}
	var v M
	must(json.Unmarshal(raw, &v))
	return relativeTimes(v, now).(M)
}

func relativeTimes(v any, now time.Time) any {
	switch x := v.(type) {
	case map[string]any:
		for k, item := range x {
			x[k] = relativeTimes(item, now)
		}
	case []any:
		for i, item := range x {
			x[i] = relativeTimes(item, now)
		}
	case string:
		if strings.HasPrefix(x, "@") {
			if seconds, err := strconv.Atoi(x[1:]); err == nil {
				return iso(now.Add(time.Duration(seconds) * time.Second))
			}
		}
	}
	return v
}

func iso(t time.Time) string {
	if t.IsZero() {
		return ""
	}
	return t.UTC().Format("2006-01-02T15:04:05Z")
}

func day(t time.Time) string { return t.UTC().Format("2006-01-02") }

func merge(into M, change M) M {
	for k, v := range change {
		if v == nil {
			continue
		}
		if sub, ok := v.(M); ok {
			if old, ok := into[k].(M); ok {
				into[k] = merge(old, sub)
				continue
			}
		}
		into[k] = v
	}
	return into
}

func clone(v any) any {
	switch x := v.(type) {
	case map[string]any:
		out := make(M, len(x))
		for k, item := range x {
			out[k] = clone(item)
		}
		return out
	case []any:
		out := make(A, len(x))
		for i, item := range x {
			out[i] = clone(item)
		}
		return out
	}
	return v
}

func str(v any) string {
	s, _ := v.(string)
	return s
}

func num(v any) float64 {
	switch x := v.(type) {
	case float64:
		return x
	case int:
		return float64(x)
	case int64:
		return float64(x)
	case string:
		f, _ := strconv.ParseFloat(x, 64)
		return f
	}
	return 0
}

func integer(v any) int { return int(num(v)) }

func truth(v any) bool {
	b, _ := v.(bool)
	return b
}

func list(v any) A {
	switch x := v.(type) {
	case []any:
		return x
	case []M:
		return anys(x)
	case []string:
		return anys(x)
	case []int:
		return anys(x)
	}
	return A{}
}

func anys[T any](in []T) A {
	out := make(A, 0, len(in))
	for _, v := range in {
		out = append(out, v)
	}
	return out
}

func strs(v any) []string {
	out := []string{}
	for _, item := range list(v) {
		if s := str(item); s != "" {
			out = append(out, s)
		}
	}
	return out
}

func ints(v any) []int {
	out := []int{}
	for _, item := range list(v) {
		out = append(out, integer(item))
	}
	return out
}

func obj(v any) M {
	m, _ := v.(M)
	if m == nil {
		return M{}
	}
	return m
}
