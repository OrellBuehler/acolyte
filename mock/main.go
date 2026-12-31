package main

import (
	"flag"
	"log"
	"net/http"
	"os"
	"time"
)

func env(key, fallback string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return fallback
}

func main() {
	addr := flag.String("addr", env("MOCK_ADDR", ":6270"), "address to listen on")
	art := flag.String("art", env("MOCK_ART", "../scripts/screenshots/art"), "folder with the demo artwork")
	quiet := flag.Bool("quiet", false, "do not log requests")
	flag.Parse()

	s := newServer(Config{
		User:      env("MOCK_USER", "review"),
		Password:  env("MOCK_PASSWORD", "holyarrs-demo"),
		APIKey:    os.Getenv("MOCK_API_KEY"),
		Art:       *art,
		Quiet:     *quiet,
		MaxWorlds: 200,
		Idle:      12 * time.Hour,
	})
	if _, err := os.Stat(*art); err != nil {
		log.Printf("artwork folder %s not found: pictures answer 404", *art)
	}
	log.Printf("simulated HolyArrs %s on %s, sign in as %q", version, *addr, s.cfg.User)
	server := &http.Server{Addr: *addr, Handler: s, ReadHeaderTimeout: 10 * time.Second, IdleTimeout: 2 * time.Minute}
	log.Fatal(server.ListenAndServe())
}
