#!/usr/bin/env python3
"""Records the factory settings of a freshly set up HolyArrs into defaults.json.

    eval "$(scripts/api/live-server.sh)"
    python3 mock/data/record-defaults.py

Times become "@<seconds>" relative to now, which the mock turns back into dates."""
import json
import os
import re
import urllib.request
from datetime import datetime, timezone

BASE = os.environ["ACOLYTE_LIVE_URL"].rstrip("/") + "/api/v1"
KEY = os.environ["ACOLYTE_LIVE_API_KEY"]
PATHS = """
/app/storage /app/update /app/update/install /auth/settings /backups /explore/browse /health/states /parts
/schedules /settings/alerts /settings/asks /settings/default-tracks /settings/downloaders /settings/files /settings/health
/settings/import-folders /settings/metadata /settings/music /settings/naming /settings/old-app-api /settings/plex-labels
/settings/proxy /settings/release-gate /settings/search /settings/shows /settings/side-files /settings/subtitles
/settings/subtitles/translator /settings/title-defaults /settings/trakt-signin /settings/ui /settings/url-base
/settings/watch-history /storage /subtitle-sites/kinds /subtitles/languages /pick-rules
""".split()
TIME = re.compile(r"^(\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d)(?:\.\d+)?Z$")
DROP = {"screens"}


def get(path):
    request = urllib.request.Request(BASE + path, headers={"X-Api-Key": KEY})
    with urllib.request.urlopen(request) as answer:
        return json.load(answer)


def clean(value, now):
    if isinstance(value, dict):
        return {k: clean(v, now) for k, v in value.items() if k not in DROP}
    if isinstance(value, list):
        return [clean(v, now) for v in value]
    if isinstance(value, str) and (m := TIME.match(value)) and not value.startswith("0001"):
        then = datetime.strptime(m.group(1), "%Y-%m-%dT%H:%M:%S").replace(tzinfo=timezone.utc)
        return f"@{round((then - now).total_seconds())}"
    return value


def main():
    out = {}
    for path in PATHS:
        out[path] = clean(get(path), datetime.now(timezone.utc))
    for rule in out["/pick-rules"]["pick_rules"]:
        path = f"/pick-rules/{rule['id']}"
        out[path] = clean(get(path), datetime.now(timezone.utc))
    out["/app/storage"]["library_folders"] = []
    out["/backups"]["backups"] = []
    out["/backups"]["key_kit"]["fingerprint"] = "demo0001"
    out["/auth/settings"]["seen_address"] = ""
    here = os.path.dirname(os.path.abspath(__file__))
    with open(os.path.join(here, "defaults.json"), "w", encoding="utf-8") as f:
        lines = (f"{json.dumps(k)}: {json.dumps(v, ensure_ascii=False, sort_keys=True)}" for k, v in sorted(out.items()))
        f.write("{\n" + ",\n".join(lines) + "\n}\n")


main()
