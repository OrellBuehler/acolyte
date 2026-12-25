package main

import (
	"bytes"
	"fmt"
	"io"
	"mime"
	"mime/multipart"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"time"
)

var pictureName = regexp.MustCompile(`^[a-z0-9-]+\.(jpg|png)$`)

func (s *Server) picture(name string) any {
	if !pictureName.MatchString(name) {
		return notFound()
	}
	data, err := os.ReadFile(filepath.Join(s.cfg.Art, name))
	if err != nil {
		return notFound()
	}
	kind := "image/jpeg"
	if strings.HasSuffix(name, ".png") {
		kind = "image/png"
	}
	return file{mime: kind, data: data}
}

func clip(w http.ResponseWriter, r *http.Request, name string) {
	w.Header().Set("Content-Type", "video/mp4")
	if name != "" {
		w.Header().Set("Content-Disposition", fmt.Sprintf("attachment; filename=%q", name))
	}
	http.ServeContent(w, r, "", time.Time{}, bytes.NewReader(sampleClip))
}

func (c *Ctx) sample(name string) any {
	clip(c.rw, c.r, name)
	return written{}
}

func init() {
	on("GET /artwork/tmdb/{size}/{file}", func(c *Ctx) any { return c.s.picture(c.path("file")) })
	on("GET /artwork/{name}", func(c *Ctx) any { return c.s.picture(c.path("name")) })
	on("GET /users/{id}/avatar", func(c *Ctx) any {
		id := c.id("id")
		if c.w.user(id) == nil {
			return notFound()
		}
		if own := c.w.pictures[id]; own != nil {
			return *own
		}
		return c.s.picture(fmt.Sprintf("profile-%d.jpg", 40+id))
	})
	on("PUT /account/avatar", func(c *Ctx) any {
		data := c.raw
		for _, part := range c.parts() {
			data = part.data
		}
		kind := http.DetectContentType(data)
		if !strings.HasPrefix(kind, "image/") || len(data) > 2<<20 {
			return bad(400, "send a picture of up to 2 MB")
		}
		c.w.pictures[c.auth.user] = &file{mime: kind, data: data}
		c.me["avatar"] = fmt.Sprintf("/api/v1/users/%d/avatar?v=%d", c.auth.user, c.w.next())
		return M{"avatar": c.me["avatar"]}
	})
	on("DELETE /account/avatar", func(c *Ctx) any {
		c.me["avatar"] = nil
		return nil
	})
}

type formPart struct {
	field, name string
	data        []byte
}

func (c *Ctx) parts() []formPart {
	out := []formPart{}
	kind, params, err := mime.ParseMediaType(c.r.Header.Get("Content-Type"))
	if err != nil || kind != "multipart/form-data" {
		return out
	}
	reader := multipart.NewReader(bytes.NewReader(c.raw), params["boundary"])
	for {
		part, err := reader.NextPart()
		if err != nil {
			return out
		}
		data, _ := io.ReadAll(part)
		out = append(out, formPart{part.FormName(), part.FileName(), data})
	}
}
