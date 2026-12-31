package main

import (
	"fmt"
	"net/http"
	"net/url"
	"slices"
	"strings"
	"time"
)

const month = 30 * 24 * time.Hour

func (w *World) linkAccount(u M, kind, name string) M {
	links := A{}
	for _, l := range list(u["links"]) {
		if obj(l)["provider"] != kind {
			links = append(links, l)
		}
	}
	link := M{"provider": kind, "name": name}
	u["links"] = append(links, link)
	return link
}

func (w *World) unlinkAccount(u M, kind string) bool {
	links := A{}
	for _, l := range list(u["links"]) {
		if obj(l)["provider"] != kind {
			links = append(links, l)
		}
	}
	gone := len(links) < len(list(u["links"]))
	u["links"] = links
	return gone
}

func linkedAs(u M, kind string) string {
	for _, l := range list(u["links"]) {
		if m := obj(l); m["provider"] == kind {
			return str(m["name"])
		}
	}
	return ""
}

func (w *World) deleteLinkedSso(u M, kind, issuer string) bool {
	links := A{}
	for _, l := range list(u["sso_links"]) {
		if m := obj(l); m["kind"] != kind || m["issuer"] != issuer {
			links = append(links, l)
		}
	}
	gone := len(links) < len(list(u["sso_links"]))
	u["sso_links"] = links
	return gone
}

func musicName(kind, ref string) (string, string) {
	if al := albumBy[ref]; kind == "album" && al != nil {
		return al.Name, al.Artist.Name
	}
	if a := artistBy[ref]; kind == "artist" && a != nil {
		return a.Name, ""
	}
	return "", ""
}

func (c *Ctx) profile() M {
	return M{"display_name": c.me["display_name"], "username": c.me["name"], "language": c.me["language"], "opens_on": c.me["opens_on"]}
}

func (c *Ctx) alerts() M {
	key := fmt.Sprintf("/mock/alerts/%d", c.auth.user)
	d := c.w.doc(key)
	return merge(M{"email": "", "discord_id": "", "new_episodes": true}, d)
}

func (w *World) rowsOf(name string, user int) []M {
	out := []M{}
	for _, m := range w.lists[name] {
		if integer(m["_user"]) == user {
			out = append(out, m)
		}
	}
	return out
}

func (c *Ctx) sessions(user int) M {
	rows := A{}
	for _, a := range c.s.authsOf(c.w, user, authCookie) {
		used := a.used
		rows = append(rows, M{"id": a.id, "device": a.device, "created_at": iso(a.created), "last_used_at": iso(used), "expires_at": iso(used.Add(month)),
			"current": a == c.auth})
	}
	for _, m := range c.w.rowsOf("sessions", user) {
		rows = append(rows, public(m))
	}
	return M{"sessions": rows}
}

func (c *Ctx) endSessions(user int, keepOwn bool) int {
	n := c.s.end(func(a *Auth) bool {
		return a.world == c.w && a.user == user && a.kind == authCookie && !(keepOwn && a == c.auth)
	})
	for _, m := range c.w.rowsOf("sessions", user) {
		c.w.remove("sessions", "id", m["id"])
		n++
	}
	return n
}

func (c *Ctx) endSession(user int, id string) any {
	n := c.s.end(func(a *Auth) bool { return a.world == c.w && a.user == user && a.kind == authCookie && a.id == id })
	for _, m := range c.w.rowsOf("sessions", user) {
		if m["id"] == id {
			c.w.remove("sessions", "id", id)
			n++
		}
	}
	if n == 0 {
		return notFound()
	}
	return nil
}

func (c *Ctx) appTokens(user int) M {
	rows := A{}
	for _, m := range c.w.rowsOf("app-tokens", user) {
		c.freshen(m)
		rows = append(rows, public(m))
	}
	return M{"app_tokens": rows}
}

func (c *Ctx) freshen(m M) {
	for _, kind := range []string{authApp, authKey} {
		for _, a := range c.s.authsOf(c.w, integer(m["_user"]), kind) {
			if a.keyID == integer(m["id"]) {
				m["last_used_at"] = iso(a.used)
			}
		}
	}
}

func (c *Ctx) dropToken(name string, user int, id int) any {
	for _, m := range c.w.rowsOf(name, user) {
		if integer(m["id"]) == id {
			c.w.remove(name, "id", m["id"])
			c.s.end(func(a *Auth) bool { return a.world == c.w && a.keyID == id })
			return nil
		}
	}
	return notFound()
}

func hintOf(secret string) string { return "…" + secret[len(secret)-4:] }

func passwordProblem(w *World, password string) *fail {
	if least := integer(w.doc("/auth/settings")["min_password_length"]); len([]rune(password)) < least {
		f := bad(400, fmt.Sprintf("the password needs at least %d characters", least))
		return &f
	}
	return nil
}

func (w *World) setPassword(user int, password string) {
	w.passwords[user], w.changed[user] = password, true
	w.user(user)["password"] = true
}

func (c *Ctx) approvals() M {
	rows := A{}
	for _, m := range c.w.rowsOf("approvals", c.auth.user) {
		at := obj(m["_at"])
		left := integer(at["unix"]) - int(c.w.last.Unix())
		if left > 0 {
			rows = append(rows, merge(public(m), M{"expires_in_s": left}))
		}
	}
	return M{"enabled": c.ai()["enabled"], "approvals": rows}
}

func (w *World) askApproval(user int, tool string, cat *CatalogTitle) {
	w.add("approvals", M{"_user": user, "_at": M{"unix": int(w.last.Add(10 * time.Minute).Unix())}, "token": token(9), "tool": tool, "client": "Demo assistant",
		"approved": false, "made": iso(w.last), "tmdb_id": cat.Tmdb, "kind": cat.Kind, "name": cat.Name, "year": cat.Year, "plugin_tool": "", "args": ""})
	w.tell("ai", M{"approvals": true})
}

func (c *Ctx) inviteServers() A {
	out := A{}
	for _, m := range c.w.lists["servers"] {
		if m["kind"] == "plex" {
			continue
		}
		row := M{"id": m["id"], "name": m["name"], "kind": m["kind"], "libraries": A{M{"id": "movies", "name": "Movies"}, M{"id": "shows", "name": "Shows"},
			M{"id": "music", "name": "Music"}}, "error": ""}
		if offline(m["url"]) {
			row["libraries"], row["error"] = A{}, "the server did not answer"
		}
		out = append(out, row)
	}
	return out
}

func (s *Server) invited(token string, fn func(w *World, invite M) any) any {
	id, _, _ := strings.Cut(token, ".")
	s.mu.Lock()
	w := s.worlds[id]
	s.mu.Unlock()
	gone := bad(404, "this invite link does not work any more")
	if w == nil {
		return gone
	}
	w.mu.Lock()
	defer w.mu.Unlock()
	w.advance(clock())
	invite := w.find("invites", "_token", token)
	if invite == nil || str(invite["used_at"]) != "" || (!truth(invite["never_expires"]) && str(invite["expires_at"]) < iso(w.last)) {
		return gone
	}
	return fn(w, invite)
}

func (c *Ctx) join(w *World, invite M, name, password, provider string) any {
	name = strings.TrimSpace(name)
	if name == "" {
		return bad(400, "pick a name")
	}
	for _, u := range w.users {
		if strings.EqualFold(str(u["name"]), name) {
			return bad(409, "that name is taken")
		}
	}
	if provider == "" {
		if problem := passwordProblem(w, password); problem != nil {
			return *problem
		}
	}
	id := w.next()
	u := w.addUser(person{id: id, name: name, display: name, role: str(invite["role"]), perms: strs(invite["perms"]), rating: str(invite["max_rating"])}, password)
	u["created_at"], u["last_seen_at"], u["avatar"] = iso(w.last), iso(w.last), nil
	if provider == "" {
		w.changed[id] = true
	} else {
		w.linkAccount(u, provider, name)
		w.passwords[id], w.changed[id], u["password"] = password, password != "", false
	}
	invite["joined"] = append(list(invite["joined"]), name)
	invite["uses"] = integer(invite["uses"]) + 1
	if most := integer(invite["max_uses"]); most > 0 && integer(invite["uses"]) >= most {
		invite["used_at"], invite["used_by"] = iso(w.last), name
	}
	w.event(id, "person_joined", name+" joined with an invite", nil, nil, nil, nil)
	return created{c.signedIn(w, id)}
}

func (w *World) newInvite(b M, by string) M {
	days, most := integer(b["days"]), integer(b["max_uses"])
	invite := M{"id": token(6), "_token": w.id + "." + token(12), "role": b["role"], "perms": anys(strs(b["perms"])), "note": str(b["note"]), "created_by": by,
		"created_at": iso(w.last), "expires_at": "", "used_at": "", "used_by": "", "max_rating": str(b["max_rating"]), "rating_country": "US",
		"max_uses": most, "uses": 0, "joined": A{}, "never_expires": days == 0, "media_server": 0, "media_server_name": ""}
	if days > 0 {
		invite["expires_at"] = w.at(time.Duration(days) * 24 * time.Hour)
	}
	if m := w.find("servers", "id", integer(b["media_server"])); m != nil {
		invite["media_server"], invite["media_server_name"] = m["id"], m["name"]
	}
	return w.add("invites", invite)
}

func (w *World) newPeople() M {
	d := w.doc("/mock/new-people")
	if d["perms"] == nil {
		d["perms"] = A{"ask"}
	}
	n := 0
	for _, u := range w.users {
		if w.mayGetNewPerms(u) && !samePowers(u, strs(d["perms"])) {
			n++
		}
	}
	return M{"perms": d["perms"], "options": A{"ask", "ask_four_k", "auto_approve", "auto_approve_shows", "auto_approve_four_k"}, "to_change": n}
}

func (w *World) mayGetNewPerms(u M) bool { return u["role"] == "member" && str(u["max_rating"]) == "" }

var askPowers = []string{"ask", "ask_four_k", "auto_approve", "auto_approve_shows", "auto_approve_four_k"}

func samePowers(u M, perms []string) bool {
	have := strs(u["perms"])
	for _, p := range askPowers {
		if contains(have, p) != contains(perms, p) {
			return false
		}
	}
	return true
}

func (w *World) userView(u M) M {
	out := public(u)
	for _, key := range []string{"display_name", "language", "opens_on"} {
		delete(out, key)
	}
	return out
}

func withUser(fn func(c *Ctx, u M) any) Handler {
	return func(c *Ctx) any {
		u := c.w.user(c.id("id"))
		if u == nil {
			return notFound()
		}
		mine := integer(u["id"]) == c.auth.user
		if c.r.Method != http.MethodGet && (u["role"] == "owner" || mine || (u["role"] == "admin" && c.me["role"] != "owner")) {
			return bad(403, "you may not change this person")
		}
		return fn(c, u)
	}
}

var libraryPeople = map[string][]M{
	"plex": {
		{"id": "p1", "name": "lena.demo", "email": "lena@example.com", "kid": false, "server_admin": false},
		{"id": "p2", "name": "tomas.demo", "email": "tomas@example.com", "kid": false, "server_admin": false},
		{"id": "p3", "name": "mina.demo", "email": "", "kid": true, "server_admin": false}},
	"jellyfin": {
		{"id": "j1", "name": "marek.demo", "email": "", "kid": false, "server_admin": false},
		{"id": "j2", "name": "ada.demo", "email": "", "kid": false, "server_admin": true},
		{"id": "j3", "name": "junior.demo", "email": "", "kid": true, "server_admin": false}},
}

func accountsOn(kind string) []M {
	if rows := libraryPeople[kind]; rows != nil {
		return rows
	}
	return []M{{"id": kind + "1", "name": "sam.demo", "email": "", "kid": false, "server_admin": false}}
}

func (w *World) importable(kind string) A {
	out := A{}
	for _, m := range accountsOn(kind) {
		linked := ""
		for _, u := range w.users {
			if linkedAs(u, kind) == m["name"] {
				linked = str(u["name"])
			}
		}
		out = append(out, merge(M{"linked_to": linked}, m))
	}
	return out
}

func (c *Ctx) ssoView() M {
	d := c.w.doc("/mock/sso")
	return merge(M{"source": "settings", "on": false, "running": false, "issuer": "", "client_id": "", "secret_set": false, "redirect_url": "",
		"suggested_redirect_url": c.baseURL() + "/api/v1/auth/oidc/callback", "allow_join": false, "groups_claim": "", "group_roles": "", "links": 0,
		"local_network_allowed": false, "forward": M{"on": false, "issuer": "", "allow_join": false, "links": 0}}, d)
}

func (c *Ctx) signInSettings() M {
	d := c.w.doc("/auth/settings")
	ways := A{}
	for _, kind := range []string{"plex", "jellyfin", "emby", "silo"} {
		if truth(obj(d[kind])["on"]) {
			ways = append(ways, kind)
		}
	}
	d["media_sign_in"] = ways
	return d
}

func (w *World) mediaServerView(m M) M {
	return M{"id": m["id"], "name": m["name"], "kind": m["kind"]}
}

func init() {
	on("GET /my/profile", func(c *Ctx) any { return c.profile() })
	on("PUT /my/profile", func(c *Ctx) any {
		c.apply(c.me, "display_name")
		return c.profile()
	})
	on("PUT /my/language", func(c *Ctx) any {
		c.apply(c.me, "language")
		return c.profile()
	})
	on("PUT /my/opens-on", func(c *Ctx) any {
		c.apply(c.me, "opens_on")
		return c.profile()
	})
	on("GET /my/alerts", func(c *Ctx) any { return c.alerts() })
	on("PUT /my/alerts", func(c *Ctx) any {
		c.apply(c.w.doc(fmt.Sprintf("/mock/alerts/%d", c.auth.user)), "email", "discord_id", "new_episodes")
		return c.alerts()
	})
	on("PUT /my/views", func(c *Ctx) any {
		views := c.w.views[c.auth.user]
		for k, v := range c.body {
			if v == nil {
				delete(views, k)
			} else if s := str(v); len(s) <= 256 {
				views[k] = s
			}
		}
		return views
	})
	on("GET /my/follows", func(c *Ctx) any {
		rows := []M{}
		for key, at := range c.w.follows[c.auth.user] {
			kind, ref, _ := strings.Cut(key, ":")
			row := M{"title_id": 0, "kind": kind, "name": "", "year": 0, "followed_at": iso(at), "tmdb_id": "", "mbid": "", "artist": "", "unfollow": ""}
			t := c.w.owned(kind, ref)
			switch {
			case t != nil:
				row["title_id"], row["name"], row["year"] = t.id, t.name(), t.year()
				row["unfollow"] = fmt.Sprintf("/api/v1/titles/%d/follow", t.id)
				if kind != "artist" {
					row["tmdb_id"] = ref
				} else {
					row["mbid"] = ref
				}
			case byTmdb[ref] != nil:
				cat := byTmdb[ref]
				row["name"], row["year"], row["tmdb_id"], row["unfollow"] = cat.Name, cat.Year, ref, "/api/v1/metadata/"+kind+"/"+ref+"/follow"
			default:
				name, artist := musicName(kind, ref)
				if name == "" {
					continue
				}
				row["name"], row["mbid"], row["artist"], row["unfollow"] = name, ref, artist, "/api/v1/metadata/"+kind+"/"+ref+"/follow"
			}
			rows = append(rows, row)
		}
		slices.SortFunc(rows, func(a, b M) int { return strings.Compare(str(b["followed_at"]), str(a["followed_at"])) })
		return M{"follows": anys(rows)}
	})

	on("POST /auth/password", func(c *Ctx) any {
		if truth(c.me["password"]) && str(c.body["current"]) != c.w.passwords[c.auth.user] {
			return bad(400, "the current password is wrong")
		}
		if problem := passwordProblem(c.w, str(c.body["new"])); problem != nil {
			return *problem
		}
		c.w.setPassword(c.auth.user, str(c.body["new"]))
		c.endSessions(c.auth.user, true)
		return nil
	})
	on("POST /auth/two-factor/setup", func(c *Ctx) any {
		if c.auth.kind != authCookie {
			return bad(403, "sign in with your password to do this")
		}
		return M{"secret": totpSecret, "uri": totpURI, "qr": anys(strings.Fields(string(read("two-factor-qr.txt"))))}
	})
	withCode := func(fn func(c *Ctx) any) Handler {
		return func(c *Ctx) any {
			if !validCode(str(c.body["code"])) {
				return bad(400, "that code is wrong")
			}
			return fn(c)
		}
	}
	on("POST /auth/two-factor/enable", withCode(func(c *Ctx) any {
		c.me["two_factor"] = true
		c.w.changed[c.auth.user] = true
		return M{"backup_codes": backupCodes()}
	}))
	on("POST /auth/two-factor/disable", withCode(func(c *Ctx) any {
		c.me["two_factor"] = false
		return nil
	}))
	on("POST /auth/two-factor/backup-codes", withCode(func(c *Ctx) any { return M{"backup_codes": backupCodes()} }))
	on("GET /auth/sessions", func(c *Ctx) any { return c.sessions(c.auth.user) })
	on("DELETE /auth/sessions", func(c *Ctx) any { return M{"ended": c.endSessions(c.auth.user, true)} })
	on("DELETE /auth/sessions/{sid}", func(c *Ctx) any { return c.endSession(c.auth.user, c.path("sid")) })
	on("GET /auth/app-tokens", func(c *Ctx) any { return c.appTokens(c.auth.user) })
	on("POST /auth/app-tokens", func(c *Ctx) any {
		if c.auth.kind != authCookie {
			return bad(403, "sign in with your password to do this")
		}
		a := c.s.newAuth(c.w, c.auth.user, authApp, str(c.body["device"]))
		row := c.w.add("app-tokens", M{"_user": c.auth.user, "device": str(c.body["device"]), "hint": hintOf(a.secret), "created_at": iso(c.w.last),
			"last_used_at": iso(c.w.last), "expires_at": c.w.at(90 * 24 * time.Hour)})
		a.keyID = integer(row["id"])
		return created{M{"id": row["id"], "device": row["device"], "token": a.secret, "expires_after_idle_days": 90}}
	})
	on("DELETE /auth/app-tokens/{tid}", func(c *Ctx) any { return c.dropToken("app-tokens", c.auth.user, c.id("tid")) })
	on("GET /auth/sso/links", func(c *Ctx) any { return M{"links": c.me["sso_links"]} })
	on("POST /auth/sso/unlink", func(c *Ctx) any {
		if !c.w.deleteLinkedSso(c.me, str(c.body["kind"]), str(c.body["issuer"])) {
			return notFound()
		}
		return nil
	})
	on("GET /auth/plex/my-link", func(c *Ctx) any {
		name := linkedAs(c.me, "plex")
		return M{"linked": name != "", "name": name, "kept": name != "", "waiting": false}
	})
	on("POST /auth/plex/my-link/start", (*Ctx).plexStart)
	on("POST /auth/plex/my-link/finish", func(c *Ctx) any {
		if c.plexWaiting() {
			return M{"linked": false, "name": "", "kept": false, "waiting": true}
		}
		name := str(c.me["name"]) + ".demo"
		c.w.linkAccount(c.me, "plex", name)
		return M{"linked": true, "name": name, "kept": true, "waiting": false}
	})
	on("DELETE /auth/plex/my-link", func(c *Ctx) any {
		c.w.unlinkAccount(c.me, "plex")
		return nil
	})
	on("GET /auth/media-link", func(c *Ctx) any {
		servers, links := A{}, A{}
		for _, m := range c.w.lists["servers"] {
			if m["kind"] != "plex" {
				servers = append(servers, c.w.mediaServerView(m))
			}
		}
		for _, l := range list(c.me["links"]) {
			if obj(l)["provider"] != "plex" {
				links = append(links, l)
			}
		}
		return M{"servers": servers, "links": links}
	})
	on("POST /auth/media-link/{server}", func(c *Ctx) any {
		m := c.w.find("servers", "id", c.path("server"))
		if m == nil {
			return notFound()
		}
		if str(c.body["password"]) == "" || offline(c.body["name"]) {
			return bad(401, "wrong name or password")
		}
		return c.w.linkAccount(c.me, str(m["kind"]), str(c.body["name"]))
	})
	on("DELETE /auth/media-link/{kind}", func(c *Ctx) any {
		if !c.w.unlinkAccount(c.me, c.path("kind")) {
			return notFound()
		}
		return nil
	})

	on("GET /auth/ai-connect", func(c *Ctx) any {
		back := c.q("redirect_uri")
		if back == "" {
			back = c.baseURL() + "/demo/connected"
		}
		u, _ := url.Parse(back)
		host := ""
		if u != nil {
			host = u.Hostname()
		}
		return M{"client_name": "Demo assistant", "returns_to": host, "local": host == "localhost" || host == "127.0.0.1", "name_verified": false,
			"enabled": c.ai()["enabled"], "deny_url": back + "?error=access_denied&state=" + url.QueryEscape(c.q("state"))}
	})
	on("POST /auth/ai-connect", func(c *Ctx) any {
		q, err := url.ParseQuery(strings.TrimPrefix(str(c.body["query"]), "?"))
		back := q.Get("redirect_uri")
		if err != nil || back == "" {
			back = c.baseURL() + "/demo/connected"
		}
		c.w.add("keys", M{"_user": c.auth.user, "label": "Demo assistant", "hint": "…demo", "created_at": iso(c.w.last), "last_used_at": "", "scopes": A{"mcp"},
			"mcp_groups": A{"see", "add"}})
		return M{"redirect": back + "?code=simulated&state=" + url.QueryEscape(q.Get("state"))}
	}).risky()
	on("GET /ai/approvals", func(c *Ctx) any { return c.approvals() })
	on("POST /ai/approvals/{token}", func(c *Ctx) any {
		if c.auth.kind != authCookie {
			return bad(403, "answer this from a browser sign-in")
		}
		m := c.w.find("approvals", "token", c.path("token"))
		if m == nil || integer(m["_user"]) != c.auth.user {
			return notFound()
		}
		if !truth(c.body["allow"]) {
			c.w.remove("approvals", "token", m["token"])
			return M{"approved": false, "expires_in_s": 0}
		}
		m["approved"] = true
		if cat := byTmdb[str(m["tmdb_id"])]; cat != nil {
			c.w.event(c.auth.user, "ai_allowed", "Allowed an AI app to ask for "+cat.Name, nil, nil, nil, nil)
			c.w.later(20*time.Second, func() { c.w.remove("approvals", "token", m["token"]) })
		}
		return M{"approved": true, "expires_in_s": 20}
	})

	on("GET /auth/keys", func(c *Ctx) any {
		rows := A{}
		for _, m := range c.w.lists["keys"] {
			own := integer(m["_user"]) == c.auth.user
			if own || c.me["role"] == "owner" && c.q("mine") == "" {
				c.freshen(m)
				row := public(m)
				if !own {
					row["owner"] = c.w.who(integer(m["_user"]))["name"]
				}
				rows = append(rows, row)
			}
		}
		return M{"keys": rows}
	})
	on("POST /auth/keys", func(c *Ctx) any {
		scopes := strs(c.body["scopes"])
		if len(scopes) == 0 {
			scopes = []string{"all"}
		}
		if str(c.body["label"]) == "" {
			return bad(400, "give the key a name")
		}
		a := c.s.newAuth(c.w, c.auth.user, authKey, str(c.body["label"]))
		row := c.w.add("keys", M{"_user": c.auth.user, "label": str(c.body["label"]), "hint": hintOf(a.secret), "created_at": iso(c.w.last), "last_used_at": "",
			"scopes": anys(scopes), "mcp_groups": anys(strs(c.body["mcp_groups"]))})
		a.keyID = integer(row["id"])
		return created{merge(public(row), M{"key": a.secret, "note": "This key is shown once."})}
	}).risky()
	key := func(fn func(c *Ctx, m M) any) Handler {
		return inList("keys", func(c *Ctx, m M) any {
			if c.me["role"] != "owner" && integer(m["_user"]) != c.auth.user {
				return notFound()
			}
			return fn(c, m)
		})
	}
	on("PUT /auth/keys/{id}", key(func(c *Ctx, m M) any {
		c.apply(m, "mcp_groups")
		return M{"id": m["id"], "label": m["label"], "mcp_groups": m["mcp_groups"]}
	}))
	on("DELETE /auth/keys/{id}", key(func(c *Ctx, m M) any { return c.dropToken("keys", integer(m["_user"]), integer(m["id"])) }))

	on("GET /auth/settings", func(c *Ctx) any { return c.signInSettings() })
	on("PUT /auth/settings", func(c *Ctx) any {
		d := c.w.doc("/auth/settings")
		for _, kind := range []string{"plex", "jellyfin", "emby", "silo"} {
			if way := obj(c.body[kind]); way["join"] == "everyone" && obj(d[kind])["join"] != "everyone" && !truth(c.body["confirm_everyone"]) {
				return bad(409, "confirm that everyone may join")
			}
		}
		if n, ok := c.body["min_password_length"]; ok && n != nil && (integer(n) < 4 || integer(n) > 64) {
			return bad(400, "the shortest password must be between 4 and 64 characters")
		}
		c.apply(d, "skip_login_local_network", "local_networks", "local_person", "trusted_proxies", "require_two_factor_admins", "owner_reset_link",
			"min_password_length", "allowed_hosts")
		for _, kind := range []string{"plex", "jellyfin", "emby", "silo"} {
			if way := obj(c.body[kind]); len(way) > 0 {
				d[kind] = merge(obj(d[kind]), way)
			}
		}
		c.w.event(c.auth.user, "settings_changed", "Sign-in settings changed", nil, nil, nil, nil)
		return c.signInSettings()
	}).risky()
	on("POST /auth/plex/link/start", (*Ctx).plexStart).risky()
	on("POST /auth/plex/link/finish", func(c *Ctx) any {
		if c.plexWaiting() {
			return M{"waiting": true, "name": "", "servers": A{}}
		}
		c.w.doc("/auth/settings")["plex_owner"] = M{"linked": true, "name": "noor.demo", "can_import": true}
		return M{"waiting": false, "name": "noor.demo", "servers": A{M{"id": "demo-plex-1", "name": "Harbor Plex"}, M{"id": "demo-plex-2", "name": "Cabin Plex"}}}
	})
	on("DELETE /auth/plex/link", func(c *Ctx) any {
		owner := M{"linked": false, "name": "", "can_import": false}
		c.w.doc("/auth/settings")["plex_owner"] = owner
		return owner
	}).risky()
	on("POST /auth/media-server/{kind}/test", func(c *Ctx) any {
		kind := c.path("kind")
		if address := str(c.body["url"]); address == "" || offline(address) {
			return M{"ok": false, "message": "no answer from this address", "name": "", "version": "", "product": ""}
		}
		product := strings.ToUpper(kind[:1]) + kind[1:]
		return M{"ok": true, "message": "", "name": "Living Room " + product, "version": "10.11.4", "product": product}
	})
	on("GET /auth/sso", func(c *Ctx) any { return c.ssoView() }).risky()
	on("PUT /auth/sso", func(c *Ctx) any {
		if str(c.body["password"]) != c.w.passwords[c.auth.user] {
			return fail{403, M{"error": "wrong password", "code": "wrong_proof"}}
		}
		if truth(c.me["two_factor"]) && !validCode(str(c.body["code"])) {
			return fail{403, M{"error": "wrong code", "code": "wrong_proof"}}
		}
		if truth(c.body["allow_join"]) && !truth(c.body["confirm_everyone"]) {
			return bad(409, "confirm that everyone may join")
		}
		d := c.w.doc("/mock/sso")
		c.apply(d, "on", "issuer", "client_id", "redirect_url", "allow_join", "groups_claim", "group_roles")
		d["running"] = d["on"]
		if str(c.body["client_secret"]) != "" {
			d["secret_set"] = true
		}
		if truth(c.body["public_client"]) {
			d["secret_set"] = false
		}
		return M{"sso": c.ssoView(), "links_removed": 0, "sessions_ended": 0}
	})
	on("POST /auth/sso/test", func(c *Ctx) any {
		if issuer := str(c.body["issuer"]); !strings.HasPrefix(issuer, "http") || offline(issuer) {
			return bad(400, "no sign-in service answers there")
		}
		return M{"ok": true}
	})

	on("POST /auth/import/{kind}/preview", func(c *Ctx) any {
		kind := c.path("kind")
		if kind != "plex" && str(c.body["password"]) == "" {
			return bad(401, "wrong name or password")
		}
		return M{"people": c.w.importable(kind)}
	})
	on("POST /auth/import/{kind}", func(c *Ctx) any {
		kind, made, skipped := c.path("kind"), []string{}, 0
		for _, v := range list(c.body["people"]) {
			pick := obj(v)
			for _, p := range c.w.importable(kind) {
				m := obj(p)
				if m["id"] != pick["id"] {
					continue
				}
				if str(m["linked_to"]) != "" {
					skipped++
					continue
				}
				name := strings.TrimSuffix(str(m["name"]), ".demo")
				np := person{id: c.w.next(), name: name, display: strings.ToUpper(name[:1]) + name[1:], role: "member", perms: []string{"ask"}}
				if truth(pick["kid"]) {
					np.rating = "PG"
				}
				u := c.w.addUser(np, "")
				u["avatar"], u["password"], u["created_at"], u["last_seen_at"] = nil, false, iso(c.w.last), ""
				c.w.linkAccount(u, kind, str(m["name"]))
				made = append(made, name)
			}
		}
		return M{"made": anys(made), "skipped": skipped}
	}).risky()

	on("GET /auth/invites/{token}", func(c *Ctx) any {
		return c.s.invited(c.path("token"), func(w *World, m M) any {
			return M{"role": m["role"], "note": m["note"], "max_rating": m["max_rating"], "rating_country": m["rating_country"]}
		})
	})
	on("POST /auth/invites/{token}", func(c *Ctx) any {
		return c.s.invited(c.path("token"), func(w *World, m M) any { return c.join(w, m, str(c.body["name"]), str(c.body["password"]), "") })
	})
	on("POST /auth/invites/{token}/plex/start", func(c *Ctx) any {
		return c.s.invited(c.path("token"), func(w *World, m M) any { return c.plexStart() })
	})
	on("POST /auth/invites/{token}/plex/finish", func(c *Ctx) any {
		return c.s.invited(c.path("token"), func(w *World, m M) any {
			if c.plexWaiting() {
				return M{"waiting": true}
			}
			return c.join(w, m, fmt.Sprintf("guest%d", len(w.users)), "", "plex")
		})
	})
	on("POST /auth/invites/{token}/media-server/{kind}", func(c *Ctx) any {
		return c.s.invited(c.path("token"), func(w *World, m M) any {
			if str(c.body["password"]) == "" {
				return bad(401, "wrong name or password")
			}
			return c.join(w, m, str(c.body["name"]), str(c.body["password"]), c.path("kind"))
		})
	})

	on("GET /users", func(c *Ctx) any {
		rows := A{}
		for _, u := range c.w.users {
			rows = append(rows, c.w.userView(u))
		}
		return M{"users": rows, "perms": anys(allPerms), "new_people": c.w.newPeople()}
	})
	on("GET /users/invites", func(c *Ctx) any { return M{"invites": c.w.rows("invites")} })
	on("POST /users/invites", func(c *Ctx) any {
		if c.body["role"] == "admin" && c.me["role"] != "owner" {
			return bad(403, "only the owner can invite an admin")
		}
		m := c.w.newInvite(c.body, str(c.me["display_name"]))
		return created{merge(public(m), M{"path": "/invite/" + str(m["_token"])})}
	})
	on("DELETE /users/invites/{id}", dropping("invites"))
	on("GET /users/invite-media", func(c *Ctx) any { return M{"servers": c.inviteServers()} })
	on("GET /users/media-accounts", func(c *Ctx) any {
		servers, owners := A{}, A{}
		for _, m := range c.w.lists["servers"] {
			kind := str(m["kind"])
			row := M{"id": m["id"], "name": m["name"], "kind": kind, "accounts": A{}, "error": ""}
			for _, p := range accountsOn(kind) {
				taken := M{"id": p["id"], "name": p["name"], "taken_by": 0, "taken_name": ""}
				for _, u := range c.w.users {
					if linkedAs(u, kind) == p["name"] {
						taken["taken_by"], taken["taken_name"] = u["id"], u["name"]
					}
				}
				row["accounts"] = append(list(row["accounts"]), taken)
			}
			servers = append(servers, row)
			if kind == "plex" {
				owners = append(owners, M{"id": m["id"], "name": m["name"], "kind": kind, "account": "noor.demo", "error": ""})
			}
		}
		return M{"servers": servers, "owner_servers": owners}
	})
	on("PUT /users/new-people", func(c *Ctx) any {
		c.w.doc("/mock/new-people")["perms"] = anys(strs(c.body["perms"]))
		return c.w.newPeople()
	})
	on("POST /users/new-people/apply", func(c *Ctx) any {
		perms, n := strs(c.w.newPeople()["perms"]), 0
		for _, u := range c.w.users {
			if !c.w.mayGetNewPerms(u) || samePowers(u, perms) {
				continue
			}
			next := slices.Clone(perms)
			for _, p := range strs(u["perms"]) {
				if !contains(askPowers, p) {
					next = append(next, p)
				}
			}
			u["perms"] = anys(next)
			n++
		}
		return M{"changed": n, "perms": anys(perms)}
	})
	on("PUT /users/{id}", withUser(func(c *Ctx, u M) any {
		role, perms, rating := str(u["role"]), strs(u["perms"]), str(u["max_rating"])
		if v := str(c.body["role"]); v != "" {
			role = v
		}
		if role == "admin" && c.me["role"] != "owner" || role == "owner" {
			return bad(403, "only the owner can do this")
		}
		if v, ok := c.body["perms"].([]any); ok {
			perms = strs(v)
		}
		if v, ok := c.body["max_rating"].(string); ok {
			rating = v
		}
		if role == "admin" {
			rating = ""
		}
		if rating != "" {
			for _, p := range perms {
				if !contains(askPowers, p) {
					return bad(400, "A Kid account can only ask for titles.")
				}
			}
		}
		u["role"], u["perms"], u["max_rating"] = role, anys(perms), rating
		if v := str(c.body["state"]); v != "" {
			u["state"], u["off_reason"] = v, ""
			if v != "active" {
				c.endSessions(integer(u["id"]), false)
			}
		}
		return M{"id": u["id"], "role": role, "state": u["state"], "perms": u["perms"], "max_rating": rating, "rating_country": u["rating_country"]}
	}))
	on("DELETE /users/{id}", withUser(func(c *Ctx, u M) any {
		id := integer(u["id"])
		c.w.users = slices.DeleteFunc(c.w.users, func(x M) bool { return integer(x["id"]) == id })
		delete(c.w.changed, id)
		c.s.end(func(a *Auth) bool { return a.world == c.w && a.user == id })
		return nil
	}))
	on("POST /users/{id}/password", withUser(func(c *Ctx, u M) any {
		if problem := passwordProblem(c.w, str(c.body["password"])); problem != nil {
			return *problem
		}
		id := integer(u["id"])
		c.w.setPassword(id, str(c.body["password"]))
		c.s.end(func(a *Auth) bool { return a.world == c.w && a.user == id })
		return nil
	})).risky()
	on("POST /users/{id}/two-factor/reset", withUser(func(c *Ctx, u M) any {
		u["two_factor"] = false
		return nil
	})).risky()
	on("GET /users/{id}/sessions", withUser(func(c *Ctx, u M) any { return c.sessions(integer(u["id"])) }))
	on("POST /users/{id}/sessions/end-all", withUser(func(c *Ctx, u M) any { return M{"ended": c.endSessions(integer(u["id"]), false)} }))
	on("DELETE /users/{id}/sessions/{sid}", withUser(func(c *Ctx, u M) any { return c.endSession(integer(u["id"]), c.path("sid")) }))
	on("GET /users/{id}/app-tokens", withUser(func(c *Ctx, u M) any { return c.appTokens(integer(u["id"])) }))
	on("DELETE /users/{id}/app-tokens/{tid}", withUser(func(c *Ctx, u M) any { return c.dropToken("app-tokens", integer(u["id"]), c.id("tid")) }))
	on("POST /users/{id}/sso/unlink", withUser(func(c *Ctx, u M) any {
		if !truth(u["password"]) && len(list(u["links"])) == 0 && !truth(c.body["confirm_no_way_in"]) {
			return fail{409, M{"error": "this is their only way in", "code": "no_way_in"}}
		}
		if !c.w.deleteLinkedSso(u, str(c.body["kind"]), str(c.body["issuer"])) {
			return notFound()
		}
		return nil
	}))
	on("PUT /users/{id}/media-link", func(c *Ctx) any {
		u, m := c.w.user(c.id("id")), c.w.find("servers", "id", integer(c.body["server"]))
		if u == nil || m == nil {
			return notFound()
		}
		for _, p := range accountsOn(str(m["kind"])) {
			if p["id"] == c.body["account"] {
				return c.w.linkAccount(u, str(m["kind"]), str(p["name"]))
			}
		}
		return notFound()
	})
	on("DELETE /users/{id}/media-link/{kind}", func(c *Ctx) any {
		u := c.w.user(c.id("id"))
		if u == nil || !c.w.unlinkAccount(u, c.path("kind")) {
			return notFound()
		}
		return nil
	})
}
