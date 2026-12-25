package main

import (
	"crypto/hmac"
	"crypto/sha1"
	"crypto/sha256"
	"encoding/base32"
	"encoding/base64"
	"encoding/binary"
	"fmt"
	"net/http"
	"sort"
	"strconv"
	"strings"
	"time"
)

const (
	authCookie = "cookie"
	authKey    = "key"
	authApp    = "app"

	demoCode   = "000000"
	totpSecret = "ACOLYTEDEMO234567ACOLYTEDEMO2345"
	totpURI    = "otpauth://totp/HolyArrs%20demo?secret=" + totpSecret + "&issuer=HolyArrs%20demo"
)

type Auth struct {
	id, secret, kind, csrf, device string
	keyID, user                    int
	world                          *World
	created, used, proved          time.Time
}

func (s *Server) sign(text string) string {
	h := hmac.New(sha256.New, []byte("acolyte-mock|"+s.cfg.Password+"|"+s.cfg.APIKey))
	h.Write([]byte(text))
	return base64.RawURLEncoding.EncodeToString(h.Sum(nil)[:18])
}

func (s *Server) newAuth(w *World, user int, kind, device string) *Auth {
	secret := fmt.Sprintf("%s.%d.%s.%s", w.id, user, kind, token(9))
	secret += "." + s.sign(secret)
	return s.addAuth(w, user, kind, device, secret)
}

func (s *Server) addAuth(w *World, user int, kind, device, secret string) *Auth {
	now := clock()
	a := &Auth{id: s.sign("id" + secret)[:16], secret: secret, kind: kind, csrf: s.sign("csrf" + secret), device: device,
		user: user, world: w, created: now, used: now, proved: now}
	s.mu.Lock()
	s.auths[secret] = a
	s.mu.Unlock()
	return a
}

func (s *Server) authOf(r *http.Request) *Auth {
	secret := r.Header.Get("X-Api-Key")
	if secret == "" {
		cookie, err := r.Cookie(sessionCookie)
		if err != nil {
			return nil
		}
		secret = cookie.Value
	}
	s.mu.Lock()
	a := s.auths[secret]
	if a != nil {
		a.used, a.world.used = clock(), clock()
	}
	s.mu.Unlock()
	if a != nil {
		return a
	}
	if s.cfg.APIKey != "" && hmac.Equal([]byte(secret), []byte(s.cfg.APIKey)) {
		w := s.worldNamed("shared-key", false)
		return s.addAuth(w, 1, authKey, "API key", secret)
	}
	parts := strings.Split(secret, ".")
	if len(parts) != 5 || !hmac.Equal([]byte(parts[4]), []byte(s.sign(strings.Join(parts[:4], ".")))) || s.gone(secret) {
		return nil
	}
	user, _ := strconv.Atoi(parts[1])
	return s.addAuth(s.worldNamed(parts[0], false), user, parts[2], deviceName(r), secret)
}

func (s *Server) gone(secret string) bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	a, known := s.auths[secret]
	return known && a == nil
}

func (s *Server) end(match func(a *Auth) bool) int {
	s.mu.Lock()
	defer s.mu.Unlock()
	n := 0
	for secret, a := range s.auths {
		if a != nil && match(a) {
			s.auths[secret] = nil
			n++
		}
	}
	return n
}

func (s *Server) authsOf(w *World, user int, kind string) []*Auth {
	s.mu.Lock()
	defer s.mu.Unlock()
	out := []*Auth{}
	for _, a := range s.auths {
		if a != nil && a.world == w && a.user == user && a.kind == kind {
			out = append(out, a)
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].created.After(out[j].created) })
	return out
}

func (s *Server) worldNamed(id string, empty bool) *World {
	s.mu.Lock()
	defer s.mu.Unlock()
	if w := s.worlds[id]; w != nil {
		return w
	}
	now := clock()
	for key, w := range s.worlds {
		if now.Sub(w.used) > s.cfg.Idle && !w.hasListeners() {
			s.drop(key)
		}
	}
	for len(s.worlds) >= s.cfg.MaxWorlds {
		oldest := ""
		for key, w := range s.worlds {
			if oldest == "" || w.used.Before(s.worlds[oldest].used) {
				oldest = key
			}
		}
		s.drop(oldest)
	}
	w := newWorld(id, s.cfg, empty, now)
	s.worlds[id] = w
	return w
}

func (s *Server) drop(id string) {
	w := s.worlds[id]
	delete(s.worlds, id)
	for secret, a := range s.auths {
		if a == nil || a.world == w {
			delete(s.auths, secret)
		}
	}
}

func (s *Server) allWorlds() []*World {
	s.mu.Lock()
	defer s.mu.Unlock()
	out := make([]*World, 0, len(s.worlds))
	for _, w := range s.worlds {
		out = append(out, w)
	}
	sort.Slice(out, func(i, j int) bool { return out[i].used.After(out[j].used) })
	return out
}

func deviceName(r *http.Request) string {
	agent := r.UserAgent()
	if strings.HasPrefix(agent, "Acolyte/") {
		if _, platform, ok := strings.Cut(agent, "("); ok {
			return "Acolyte on " + strings.TrimSuffix(platform, ")")
		}
	}
	name, _, _ := strings.Cut(agent, "/")
	if name == "" {
		return "Unknown device"
	}
	return name
}

func (c *Ctx) baseURL() string {
	scheme := "http"
	if c.r.TLS != nil || c.r.Header.Get("X-Forwarded-Proto") == "https" {
		scheme = "https"
	}
	return scheme + "://" + c.r.Host
}

func (c *Ctx) signedIn(w *World, user int) any {
	a := c.s.newAuth(w, user, authCookie, deviceName(c.r))
	http.SetCookie(c.rw, &http.Cookie{Name: sessionCookie, Value: a.secret, Path: "/", HttpOnly: true, SameSite: http.SameSiteLaxMode,
		Secure: strings.HasPrefix(c.baseURL(), "https"), MaxAge: 30 * 24 * 3600})
	return M{"name": w.user(user)["name"], "csrf": a.csrf, "two_factor": false}
}

func (s *Server) check(name, password string) (*World, int) {
	name = strings.ToLower(strings.TrimSpace(name))
	for _, w := range s.allWorlds() {
		w.mu.Lock()
		for _, u := range w.users {
			if strings.ToLower(str(u["name"])) == name && w.passwords[integer(u["id"])] == password && str(u["state"]) == "active" &&
				(w.changed[integer(u["id"])]) {
				id := integer(u["id"])
				w.mu.Unlock()
				return w, id
			}
		}
		w.mu.Unlock()
	}
	if password != s.cfg.Password {
		return nil, 0
	}
	if name == strings.ToLower(s.cfg.User) {
		return s.worldNamed(token(9), false), 1
	}
	for _, u := range family {
		if u.name == name {
			return s.worldNamed(token(9), false), u.id
		}
	}
	return nil, 0
}

func signIn(c *Ctx) any {
	w, user := c.s.check(str(c.body["name"]), str(c.body["password"]))
	if w == nil {
		time.Sleep(300 * time.Millisecond)
		return bad(401, "wrong name or password")
	}
	w.mu.Lock()
	defer w.mu.Unlock()
	return c.enter(w, user)
}

func (c *Ctx) enter(w *World, user int) any {
	u := w.user(user)
	if truth(u["two_factor"]) {
		ticket := token(12)
		c.s.mu.Lock()
		c.s.tickets[ticket] = &Auth{world: w, user: user, created: clock()}
		c.s.mu.Unlock()
		return M{"name": u["name"], "two_factor": true, "ticket": ticket}
	}
	return c.signedIn(w, user)
}

func validCode(code string) bool {
	code = strings.ReplaceAll(strings.TrimSpace(code), " ", "")
	if code == demoCode || (strings.HasPrefix(code, "demo-") && len(code) == 10) {
		return true
	}
	key, err := base32.StdEncoding.WithPadding(base32.NoPadding).DecodeString(totpSecret)
	must(err)
	for step := int64(-1); step <= 1; step++ {
		var counter [8]byte
		binary.BigEndian.PutUint64(counter[:], uint64(clock().Unix()/30+step))
		h := hmac.New(sha1.New, key)
		h.Write(counter[:])
		sum := h.Sum(nil)
		at := sum[len(sum)-1] & 0xf
		value := binary.BigEndian.Uint32(sum[at:at+4]) & 0x7fffffff
		if fmt.Sprintf("%06d", value%1000000) == code {
			return true
		}
	}
	return false
}

func backupCodes() A {
	out := A{}
	for i := 0; i < 8; i++ {
		out = append(out, fmt.Sprintf("demo-%05d", 10007+i*8111))
	}
	return out
}

func (c *Ctx) freshInstall() bool { return c.r.Context().Value(freshKey{}) != nil }

type freshKey struct{}

func (c *Ctx) plexStart() any {
	id := c.s.nextPin()
	return M{"id": id, "auth_url": fmt.Sprintf("%s/demo/plex?pin=%d", c.baseURL(), id)}
}

func (s *Server) nextPin() int {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.pins++
	s.pinAt[s.pins] = clock()
	return s.pins
}

func (c *Ctx) plexWaiting() bool {
	id := integer(c.body["id"])
	c.s.mu.Lock()
	defer c.s.mu.Unlock()
	at, ok := c.s.pinAt[id]
	return ok && clock().Sub(at) < 3*time.Second
}

const demoPage = `<!doctype html><meta name="viewport" content="width=device-width"><title>Simulated server</title>
<body style="font:18px system-ui;max-width:32em;margin:4em auto;padding:0 1em"><h1>%s</h1><p>%s</p>`

var demoPages = map[string]string{
	"/demo/plex": fmt.Sprintf(demoPage, "Simulated Plex sign-in", "On a real server this is Plex's own sign-in page. This server is a simulation, "+
		"so there is nothing to type: the account <b>noor.demo</b> is approved already. Go back to the app."),
	"/demo/trakt": fmt.Sprintf(demoPage, "Simulated Trakt sign-in", "On a real server this is Trakt's own page, where the code is typed. This server is a "+
		"simulation, so the code is accepted already. Go back to the app."),
	"/demo/watch": fmt.Sprintf(demoPage, "Simulated media server", "On a real server this link opens the title in the owner's own Plex, Jellyfin or Emby. "+
		"This server is a simulation, so there is nothing to play here."),
	"/demo/connected": fmt.Sprintf(demoPage, "Simulated AI app", "On a real server this address belongs to the AI app that asked for access. "+
		"This server is a simulation, so nothing was connected."),
}

func init() {
	on("GET /auth/state", func(c *Ctx) any {
		return M{"needs_setup": c.freshInstall(), "ways": A{"password", "jellyfin", "emby", "silo", "plex"}, "min_password_length": 8,
			"safe_mode": false, "setup_open": false, "setup_ways": A{}, "config_unmapped": false, "owner_reset": true,
			"owner_reset_env": false, "discreet_signin": false}
	})
	on("POST /auth/login", signIn)
	on("POST /auth/media-server/{kind}", signIn)
	on("POST /auth/login/two-factor", func(c *Ctx) any {
		c.s.mu.Lock()
		pending := c.s.tickets[str(c.body["ticket"])]
		c.s.mu.Unlock()
		if pending == nil || clock().Sub(pending.created) > 10*time.Minute {
			return bad(401, "this sign-in has ended, start again")
		}
		if !validCode(str(c.body["code"])) {
			return bad(401, "that code is wrong")
		}
		pending.world.mu.Lock()
		defer pending.world.mu.Unlock()
		return c.signedIn(pending.world, pending.user)
	})
	on("POST /auth/logout", func(c *Ctx) any {
		if c.auth == nil {
			return nil
		}
		if c.auth.kind == authApp {
			return bad(403, "an app sign-in is removed under My account")
		}
		secret := c.auth.secret
		if c.auth.kind == authCookie {
			c.s.end(func(a *Auth) bool { return a.secret == secret })
			http.SetCookie(c.rw, &http.Cookie{Name: sessionCookie, Path: "/", MaxAge: -1})
		}
		return nil
	}).signedOutToo()
	on("GET /auth/me", func(c *Ctx) any {
		u := c.me
		via := map[string]string{authCookie: "session", authKey: "api_key", authApp: "api_key"}[c.auth.kind]
		me := M{"id": u["id"], "name": u["name"], "via": via, "csrf": c.auth.csrf, "role": u["role"], "perms": u["perms"],
			"two_factor": u["two_factor"], "must_two_factor": false, "auth_method": "local_password", "has_password": u["password"],
			"avatar": u["avatar"], "safe_mode": truth(c.w.doc("/parts")["safe_mode"]), "held": A{}, "max_rating": u["max_rating"],
			"rating_country": u["rating_country"], "hands_off": truth(c.w.doc("/settings/hands-off")["on"]), "setup_open": c.w.setupOpen,
			"setup_skipped": c.w.setupSkipped, "views": c.w.views[integer(u["id"])], "opens_on": u["opens_on"]}
		return me
	})
	on("POST /auth/reauth", func(c *Ctx) any {
		if str(c.body["password"]) != c.w.passwords[c.auth.user] {
			return bad(401, "wrong password")
		}
		if truth(c.me["two_factor"]) && !validCode(str(c.body["code"])) {
			return bad(401, "that code is wrong")
		}
		c.auth.proved = clock()
		return M{"name": c.me["name"], "csrf": c.auth.csrf, "two_factor": false}
	})
	on("POST /auth/plex/start", (*Ctx).plexStart)
	on("POST /auth/plex/finish", func(c *Ctx) any {
		if c.plexWaiting() {
			return M{"waiting": true}
		}
		w := c.s.worldNamed(token(9), false)
		w.mu.Lock()
		defer w.mu.Unlock()
		return c.signedIn(w, 1)
	})
	on("POST /auth/owner-reset/code", func(c *Ctx) any { return M{"ok": true} })
	on("POST /auth/owner-reset/check", func(c *Ctx) any {
		if !validCode(str(c.body["code"])) {
			return bad(401, "that code is wrong")
		}
		return M{"ok": true, "name": c.s.cfg.User}
	})
	on("POST /auth/owner-reset/finish", func(c *Ctx) any {
		if !validCode(str(c.body["code"])) {
			return bad(401, "that code is wrong")
		}
		w := c.s.worldNamed(token(9), false)
		w.mu.Lock()
		defer w.mu.Unlock()
		w.user(1)["name"] = str(c.body["name"])
		w.passwords[1], w.changed[1] = str(c.body["password"]), true
		return M{"ok": true, "name": str(c.body["name"])}
	})
	on("POST /auth/setup", func(c *Ctx) any {
		if !c.freshInstall() {
			return bad(409, "this server is set up already")
		}
		w := c.s.worldNamed(token(9), true)
		w.mu.Lock()
		defer w.mu.Unlock()
		u := w.user(1)
		u["name"], u["display_name"] = str(c.body["name"]), str(c.body["display_name"])
		w.passwords[1], w.changed[1] = str(c.body["password"]), true
		w.setupOpen = true
		return c.signedIn(w, 1)
	})
	on("GET /auth/setup/discover", func(c *Ctx) any {
		return M{"servers": A{
			M{"kind": "jellyfin", "name": "Living Room Jellyfin", "address": "http://jellyfin.demo:8096"},
			M{"kind": "plex", "name": "Harbor Plex", "address": "http://plex.demo:32400"},
		}}
	})
	on("POST /auth/setup/link/{kind}", func(c *Ctx) any {
		kind := c.path("kind")
		c.w.linkAccount(c.me, kind, str(c.body["name"]))
		return M{"provider": kind, "name": str(c.body["name"]), "url": str(c.body["url"])}
	})
	on("POST /auth/setup/done", func(c *Ctx) any {
		c.w.setupOpen, c.w.setupSkipped = false, c.q("skipped") == "1"
		return M{"done": true}
	})
}
