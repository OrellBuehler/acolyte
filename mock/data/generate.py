#!/usr/bin/env python3
"""Writes catalog.json, operations.json and version.txt for the mock server from
scripts/screenshots/catalog.py and api/. Run it after changing either."""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(ROOT, "scripts", "screenshots"))
from catalog import PEOPLE, TITLES, cast_of  # noqa: E402

METHODS = ("get", "post", "put", "patch", "delete")


def write(name, text):
    with open(os.path.join(HERE, name), "w", encoding="utf-8") as f:
        f.write(text)


def titles():
    for t in TITLES:
        yield {
            "slug": t["slug"], "kind": t["kind"], "id": t["id"], "tmdb": t["tmdb"], "name": t["name"], "year": t["year"],
            "genre": t["genres"][0], "genre_de": t["genres"][1], "runtime": t["runtime"], "score": t["score"], "rating": t["rating"],
            "tagline": t["tagline"], "tagline_de": t["tagline_de"], "overview": t["overview"], "overview_de": t["overview_de"],
            "upcoming": t.get("upcoming", False), "episodes": list(t.get("episodes", ())),
            "cast": [{"person": p, "character": c} for p, c in cast_of(t)],
        }


with open(os.path.join(ROOT, "api", "openapi.json"), encoding="utf-8") as f:
    spec = json.load(f)
operations = {
    f"{m.upper()} {path}": ["public" if op.get("security") == [] else op["x-holyarrs-permission"], op["x-holyarrs-part"]]
    for path, item in spec["paths"].items() for m, op in item.items() if m in METHODS and "/plugin" not in path
}
with open(os.path.join(ROOT, "api", "VERSION"), encoding="utf-8") as f:
    write("version.txt", f.read().strip() + "\n")
write("operations.json", "{\n" + ",\n".join(f"{json.dumps(k)}: {json.dumps(v)}" for k, v in sorted(operations.items())) + "\n}\n")
rows = ",\n".join("  " + json.dumps(t, ensure_ascii=False) for t in titles())
write("catalog.json", '{\n"people": ' + json.dumps(PEOPLE, ensure_ascii=False) + ',\n"titles": [\n' + rows + "\n]\n}\n")
