package main

import (
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"testing"
)

var (
	kotlinConst    = regexp.MustCompile(`val ([A-Z_]+) = "(/api/v1/[^"]*)"`)
	kotlinEndpoint = regexp.MustCompile(`\b(get|post|put|patch|delete)\w*\(\s*(?:"([^"]*)"|([A-Z_]+))`)
	kotlinRef      = regexp.MustCompile(`\$\{?([A-Z_]+)\}?`)
)

func appEndpoints(t *testing.T) []string {
	files, err := filepath.Glob("../shared/src/commonMain/kotlin/ch/orellbuehler/acolyte/api/*Endpoints.kt")
	if err != nil || len(files) == 0 {
		t.Fatal("the app's endpoint files are not where they were")
	}
	seen, out := map[string]bool{}, []string{}
	for _, name := range files {
		raw, err := os.ReadFile(name)
		if err != nil {
			t.Fatal(err)
		}
		text, consts := string(raw), map[string]string{}
		for _, m := range kotlinConst.FindAllStringSubmatch(text, -1) {
			consts[m[1]] = m[2]
		}
		for _, m := range kotlinEndpoint.FindAllStringSubmatch(text, -1) {
			path := m[2]
			if m[3] != "" {
				path = consts[m[3]]
			}
			path = kotlinRef.ReplaceAllStringFunc(path, func(ref string) string { return consts[strings.Trim(ref, "${}")] })
			if key := strings.ToUpper(m[1]) + " " + path; strings.HasPrefix(path, apiPrefix) && !seen[key] {
				seen[key] = true
				out = append(out, key)
			}
		}
	}
	return out
}

func TestEveryEndpointOfTheAppIsAnswered(t *testing.T) {
	endpoints := appEndpoints(t)
	if len(endpoints) < 480 {
		t.Fatalf("found only %d endpoints in the app", len(endpoints))
	}
	for _, key := range endpoints {
		if routes[key] == nil {
			t.Errorf("not simulated: %s", key)
		}
	}
}
