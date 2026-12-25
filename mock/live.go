package main

import (
	"encoding/json"
	"fmt"
	"net/http"
	"time"
)

type liveEvent struct {
	id    int
	topic string
	data  any
}

func (w *World) hasListeners() bool {
	if !w.mu.TryLock() {
		return true
	}
	defer w.mu.Unlock()
	return len(w.listeners) > 0
}

func (w *World) tell(topic string, data any) {
	w.liveID++
	e := liveEvent{w.liveID, topic, clone(data)}
	for ch := range w.listeners {
		select {
		case ch <- e:
		default:
		}
	}
}

func (s *Server) live(rw http.ResponseWriter, r *http.Request) {
	auth := s.authOf(r)
	if auth == nil {
		s.reply(rw, r, 401, M{"error": "sign in first"})
		return
	}
	w := auth.world
	ch := make(chan liveEvent, 256)
	w.mu.Lock()
	w.listeners[ch] = true
	w.mu.Unlock()
	defer func() {
		w.mu.Lock()
		delete(w.listeners, ch)
		w.mu.Unlock()
	}()
	rw.Header().Set("Content-Type", "text/event-stream")
	rw.Header().Set("Cache-Control", "no-store")
	rw.Header().Set("X-Accel-Buffering", "no")
	out := http.NewResponseController(rw)
	fmt.Fprint(rw, ": connected\n\n")
	if out.Flush() != nil {
		return
	}
	tick := time.NewTicker(2 * time.Second)
	defer tick.Stop()
	beat := clock()
	for {
		select {
		case <-r.Context().Done():
			return
		case <-tick.C:
			s.mu.Lock()
			w.used = clock()
			s.mu.Unlock()
			w.mu.Lock()
			w.advance(clock())
			w.mu.Unlock()
			if s.gone(auth.secret) {
				return
			}
			if clock().Sub(beat) >= 14*time.Second {
				beat = clock()
				fmt.Fprint(rw, ": heartbeat\n\n")
			}
		case e := <-ch:
			data, err := json.Marshal(M{"topic": e.topic, "data": e.data})
			must(err)
			fmt.Fprintf(rw, "id: %d\ndata: %s\n\n", e.id, data)
		}
		if out.Flush() != nil {
			return
		}
	}
}

func init() {
	on("POST /live/interest", func(c *Ctx) any { return M{"ok": true, "ttl_seconds": 60} })
}
