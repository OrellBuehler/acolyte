# HolyArrs simulator

A stand-in for a HolyArrs server, written in Go without dependencies, so that Acolyte can be shown and tested with everything switched on and nothing real behind it. It speaks the `/api/v1` API of the release in `api/VERSION` and answers every call the app can make.

Nothing it shows is real. The movies, shows, albums, people and pictures are the invented ones of `scripts/screenshots`, the indexers, download clients, media servers, subtitle sites and alert channels are simulated, and the server never opens a connection to anything. A "download" is a number that counts up, and no media file exists: a saved file is a short generated clip.

The one exception are trailers and music videos: the Apple apps show them in YouTube's own player or app, where an invented video would not play. They point at open movies of the Blender Foundation on YouTube (Big Buck Bunny, Spring, Caminandes 3), and the app opens those, never the server.

## Run it

```sh
cd mock && go run .
```

or, from the top of the repository, as a container (about 20 MB, listens on 6270):

```sh
docker build -f mock/Dockerfile -t acolyte-mock .
docker run --rm -p 6270:6270 -e MOCK_PASSWORD=choose-one acolyte-mock
```

An iPhone or Apple TV needs an `https` address, so put it behind a host that adds the certificate.

| Variable | Default | |
|---|---|---|
| `MOCK_USER` | `review` | user name of the owner |
| `MOCK_PASSWORD` | `holyarrs-demo` | password of everyone |
| `MOCK_API_KEY` | none | an API key that signs in as the owner |
| `MOCK_ADDR` | `:6270` | address to listen on |
| `MOCK_ART` | `../scripts/screenshots/art` | folder with the pictures |

`-quiet` turns the request log off.

## Sign in

| Name | Sees |
|---|---|
| `review` (or `MOCK_USER`) | everything, as the owner |
| `lena` | an admin |
| `marek` | a member who asks for titles, the four-tab layout |
| `iris` | a member with two-factor sign-in, code `000000` |
| `pip` | a child account limited to PG |

- Every sign-in gets its own copy of the data. Changes stay for that sign-in and its devices, nobody else sees them, and an unused copy is dropped after 12 hours or when the server restarts.
- Plex, Jellyfin, Emby and Silo sign-in, Plex and Trakt links, invites and the password reset work too (code `000000`), and take any name and password.
- `<address>/new-server` is a server that was never set up: it shows the first-run setup.
- Any address typed into the app that contains `offline` does not answer, to show the error states.
- Nothing is held back (`held` is empty). Current HolyArrs releases still hold back the AI apps and the title statistics, so the Android app shows more here than on such a server. The Apple apps have neither.

## How it is built

| File | |
|---|---|
| `server.go`, `auth.go` | routing, permissions and parts from the spec, sign-in |
| `world.go`, `sim.go`, `live.go` | the data of one sign-in, what moves with time (searches, downloads, jobs), `/live` |
| `library.go`, `naming.go`, `music.go`, `seeds.go` | the sample library and its history |
| `titles.go`, `downloads.go`, `requests.go`, `explore.go`, `media.go`, `tools.go`, `settings.go`, `subtitles.go`, `account.go`, `move.go` | one file per area of the app |
| `data/` | generated: titles and people from `scripts/screenshots/catalog.py`, permissions from `api/openapi.json` (`python3 mock/data/generate.py`), factory settings of a real server (`record-defaults.py`) |

Time only passes when somebody asks: each request moves the simulation on to now.

## Tests

```sh
cd mock && go test .
```

They read the endpoints out of the app's Kotlin sources, so a new endpoint fails until it is answered here, and call every one of them. To decode those answers with the app's own models, and to run the live contract test against the simulator:

```sh
MOCK_ANSWERS=/tmp/answers.json go test -count=1 .
MOCK_API_KEY=demo go run . &
cd .. && ACOLYTE_MOCK_ANSWERS=/tmp/answers.json ACOLYTE_LIVE_URL=http://127.0.0.1:6270 ACOLYTE_LIVE_USER=review \
  ACOLYTE_LIVE_PASSWORD=holyarrs-demo ACOLYTE_LIVE_API_KEY=demo \
  ./gradlew shared:testDebugUnitTest --tests '*LiveContractTest*' --tests '*MockAnswersTest*'
```
