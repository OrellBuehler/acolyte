package main

import (
	"compress/gzip"
	"context"
	"crypto/rand"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net/http"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	apiPrefix     = "/api/v1"
	sessionCookie = "holyarrs_session"
	maxBody       = 8 << 20
	proofLasts    = 15 * time.Minute
)

type Config struct {
	User, Password, APIKey, Art string
	Quiet                       bool
	MaxWorlds                   int
	Idle                        time.Duration
}

type Ctx struct {
	w    *World
	s    *Server
	r    *http.Request
	rw   http.ResponseWriter
	body M
	raw  []byte
	me   M
	auth *Auth
}

type Handler func(c *Ctx) any

type route struct {
	key                      string
	op                       Operation
	public, optional, reauth bool
	fn                       Handler
}

type fail struct {
	status int
	body   M
}

type file struct {
	mime, name string
	data       []byte
}

type written struct{}

type created struct{ body any }

type accepted struct{ body any }

var routes = map[string]*route{}

func on(pattern string, fn Handler) *route {
	method, path, _ := strings.Cut(pattern, " ")
	key := method + " " + apiPrefix + path
	op, ok := operations[key]
	if !ok {
		panic("not in the HolyArrs spec: " + key)
	}
	if routes[key] != nil {
		panic("registered twice: " + key)
	}
	r := &route{key: key, op: op, public: op.Need == "public", fn: fn}
	routes[key] = r
	return r
}

func (r *route) signedOutToo() *route { r.optional = true; return r }

func (r *route) risky() *route { r.reauth = true; return r }

func bad(status int, text string) fail { return fail{status, M{"error": text}} }

func notFound() fail { return bad(404, "not found") }

func (c *Ctx) id(name string) int {
	n, _ := strconv.Atoi(c.r.PathValue(name))
	return n
}

func (c *Ctx) path(name string) string { return c.r.PathValue(name) }

func (c *Ctx) q(name string) string { return c.r.URL.Query().Get(name) }

func (c *Ctx) qInt(name string, fallback int) int {
	if n, err := strconv.Atoi(c.q(name)); err == nil {
		return n
	}
	return fallback
}

func (c *Ctx) german() bool {
	return strings.HasPrefix(strings.ToLower(c.r.Header.Get("X-HolyArrs-Language")), "de")
}

func (c *Ctx) L(en, de string) string {
	if c.german() {
		return de
	}
	return en
}

type Server struct {
	cfg     Config
	mux     *http.ServeMux
	mu      sync.Mutex
	worlds  map[string]*World
	auths   map[string]*Auth
	tickets map[string]*Auth
	pins    int
	pinAt   map[int]time.Time
}

func newServer(cfg Config) *Server {
	s := &Server{cfg: cfg, mux: http.NewServeMux(), worlds: map[string]*World{}, auths: map[string]*Auth{}, tickets: map[string]*Auth{}, pinAt: map[int]time.Time{}}
	keys := make([]string, 0, len(routes))
	for key := range routes {
		keys = append(keys, key)
	}
	sort.Strings(keys)
	for _, key := range keys {
		s.mux.HandleFunc(key, s.serve(routes[key]))
	}
	s.mux.HandleFunc("GET /live", s.live)
	s.mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) { io.WriteString(w, "ok\n") })
	s.mux.HandleFunc("GET /{$}", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		io.WriteString(w, welcome)
	})
	for path, html := range demoPages {
		s.mux.HandleFunc("GET "+path, func(w http.ResponseWriter, r *http.Request) {
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			io.WriteString(w, html)
		})
	}
	s.mux.HandleFunc("GET /demo/trailer.mp4", func(w http.ResponseWriter, r *http.Request) { clip(w, r, "") })
	inner := s.mux
	s.mux = http.NewServeMux()
	s.mux.Handle("/", inner)
	s.mux.Handle("/new-server/", http.StripPrefix("/new-server", s.underFreshInstall(inner)))
	inner.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) { s.reply(w, r, 404, M{"error": "not found"}) })
	return s
}

const welcome = `This is a simulated HolyArrs server for the Acolyte app.

Every title, person, file, download, torrent and Usenet job on it is invented.
It connects to nothing: no download tool, no source, no media server.
`

type statusWriter struct {
	http.ResponseWriter
	status int
}

func (w *statusWriter) WriteHeader(code int) {
	w.status = code
	w.ResponseWriter.WriteHeader(code)
}

func (w *statusWriter) Unwrap() http.ResponseWriter { return w.ResponseWriter }

func (s *Server) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	sw := &statusWriter{ResponseWriter: w, status: 200}
	started := time.Now()
	defer func() {
		if p := recover(); p != nil {
			if p == http.ErrAbortHandler {
				panic(p)
			}
			log.Printf("panic on %s %s: %v", r.Method, r.URL.Path, p)
			s.reply(sw, r, 500, M{"error": "the simulated server failed"})
			if rethrow {
				panic(p)
			}
		}
		if !s.cfg.Quiet {
			log.Printf("%s %s %d %s", r.Method, r.URL.Path, sw.status, time.Since(started).Round(time.Millisecond))
		}
	}()
	sw.Header().Set("X-Content-Type-Options", "nosniff")
	s.mux.ServeHTTP(sw, r)
}

var (
	rethrow bool
	clock   = time.Now
)

func (s *Server) serve(rt *route) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		c := &Ctx{s: s, r: r, rw: w, body: M{}}
		raw, err := io.ReadAll(http.MaxBytesReader(w, r.Body, maxBody))
		if err != nil {
			s.reply(w, r, 413, M{"error": "the body is too large"})
			return
		}
		c.raw = raw
		if len(raw) > 0 && strings.HasPrefix(r.Header.Get("Content-Type"), "application/json") {
			var v any
			if json.Unmarshal(raw, &v) != nil {
				s.reply(w, r, 400, M{"error": "the body is not JSON"})
				return
			}
			c.body = obj(v)
		}
		if rt.public {
			s.answer(w, r, rt.fn(c))
			return
		}
		auth := s.authOf(r)
		if auth == nil && !rt.optional {
			s.reply(w, r, 401, M{"error": "sign in first"})
			return
		}
		if auth != nil {
			c.auth, c.w = auth, auth.world
			auth.world.mu.Lock()
			defer auth.world.mu.Unlock()
			auth.world.advance(clock())
			c.me = auth.world.user(auth.user)
			if (c.me == nil || c.me["state"] != "active") && !rt.optional {
				s.reply(w, r, 401, M{"error": "sign in first"})
				return
			}
			if refused := c.refuse(rt); refused != nil {
				s.reply(w, r, refused.status, refused.body)
				return
			}
		}
		s.answer(w, r, rt.fn(c))
	}
}

func (c *Ctx) refuse(rt *route) *fail {
	if c.me == nil {
		return nil
	}
	unsafe := c.r.Method != http.MethodGet && c.r.Method != http.MethodHead
	if unsafe && c.auth.kind == authCookie && c.r.Header.Get("X-CSRF-Token") != c.auth.csrf {
		return &fail{403, M{"error": "csrf token missing or wrong"}}
	}
	may := c.allowed(rt.op.Need)
	if c.auth.kind == authApp {
		may = rt.key == "GET /api/v1/auth/me" || may && !strings.Contains(rt.key, "/ai")
	}
	if !may {
		return &fail{403, M{"error": "you may not do this"}}
	}
	if part := rt.op.Part; !c.w.partOn(part) && !strings.HasPrefix(rt.key, "POST /api/v1/parts/") {
		return &fail{409, M{"error": "this part is off", "part": part, "text": c.w.partName(part) + " is off"}}
	}
	if rt.reauth && c.auth.kind == authCookie && truth(c.me["password"]) && clock().Sub(c.auth.proved) > proofLasts {
		return &fail{403, M{"code": "reauth", "error": "confirm your local password again before using this route"}}
	}
	return nil
}

func (c *Ctx) allowed(need string) bool {
	if c.auth.kind == authApp {
		switch need {
		case "public", "signed_in", "ask", "ask_four_k", "auto_approve", "auto_approve_four_k", "approve":
		default:
			return false
		}
	}
	role := str(c.me["role"])
	switch need {
	case "public", "signed_in", "self":
		return true
	case "owner":
		return role == "owner"
	case "users":
		return role == "owner" || role == "admin"
	}
	return role == "owner" || contains(strs(c.me["perms"]), need)
}

func (s *Server) answer(w http.ResponseWriter, r *http.Request, v any) {
	switch x := v.(type) {
	case written:
	case nil:
		w.WriteHeader(204)
	case fail:
		s.reply(w, r, x.status, x.body)
	case created:
		s.reply(w, r, 201, x.body)
	case accepted:
		s.reply(w, r, 202, x.body)
	case file:
		w.Header().Set("Content-Type", x.mime)
		if x.name != "" {
			w.Header().Set("Content-Disposition", fmt.Sprintf("attachment; filename=%q", x.name))
		} else {
			w.Header().Set("Cache-Control", "private, max-age=86400")
		}
		w.Header().Set("Content-Length", strconv.Itoa(len(x.data)))
		w.Write(x.data)
	default:
		s.reply(w, r, 200, v)
	}
}

func (s *Server) reply(w http.ResponseWriter, r *http.Request, status int, v any) {
	data, err := json.Marshal(v)
	must(err)
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	if len(data) > 1400 && strings.Contains(r.Header.Get("Accept-Encoding"), "gzip") {
		w.Header().Set("Content-Encoding", "gzip")
		w.WriteHeader(status)
		z := gzip.NewWriter(w)
		z.Write(data)
		z.Close()
		return
	}
	w.WriteHeader(status)
	w.Write(data)
}

func token(bytes int) string {
	b := make([]byte, bytes)
	rand.Read(b)
	return base64.RawURLEncoding.EncodeToString(b)
}

func contains[T comparable](in []T, v T) bool {
	for _, item := range in {
		if item == v {
			return true
		}
	}
	return false
}

func without[T comparable](in []T, v T) []T {
	out := []T{}
	for _, item := range in {
		if item != v {
			out = append(out, item)
		}
	}
	return out
}

func (s *Server) underFreshInstall(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		next.ServeHTTP(w, r.WithContext(context.WithValue(r.Context(), freshKey{}, true)))
	})
}
