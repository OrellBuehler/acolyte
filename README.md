<p align="center"><img src="assets/readme/banner.jpg" alt="Acolyte: your HolyArrs server, on every screen. An Apple TV, an Android TV, an iPhone and an Android phone showing the app." width="100%"></p>

# Acolyte (for HolyArrs)

An unofficial app for [HolyArrs](https://github.com/HolyArrs/HolyArrs), the self-hosted media server, on **iPhone**, **Android**, **Apple TV** and **Android TV**.

Acolyte talks to your own HolyArrs server over its `/api/v1` JSON API: there is no backend of ours in between, no account with us, no analytics and no ads. It is a separate project and is not affiliated with or endorsed by HolyArrs. The logic is Kotlin Multiplatform and shared by all four apps; the screens are native on each platform (Compose, SwiftUI).

[Website](https://orellbuehler.github.io/acolyte/) · [Privacy policy](https://orellbuehler.github.io/acolyte/privacy/) · [Support](https://orellbuehler.github.io/acolyte/support/) · [Releases](https://github.com/OrellBuehler/acolyte/releases)

## Screenshots

Dark mode, English; the invented demo titles come from the `Store Screenshots` workflow (see Store screenshots below). German sets are in `store/screenshots/*/de-DE/`.

**iPhone** (Home, Explore, Title, Library, Downloads, Requests)

<p align="center"><img src="assets/readme/ios.jpg" alt="Six iPhone screens: Home, Explore, a title page, Library, Downloads and Requests" width="100%"></p>

**Android**

<p align="center"><img src="assets/readme/android.jpg" alt="Six Android phone screens: Home, Explore, a title page, Library, Downloads and Requests" width="100%"></p>

**Apple TV** (Home, Explore, New and popular, Calendar, ...)

<p align="center"><img src="assets/readme/tvos.jpg" alt="Three Apple TV screens: Home with the Featured row, Explore and New and popular" width="100%"></p>

**Android TV**

<p align="center"><img src="assets/readme/androidtv.jpg" alt="Three Android TV screens: Home with the Featured row, Explore and Calendar" width="100%"></p>

## What it does

- **Home, Explore and Search**: what is new on your server, browsing by genre, person or collection, and title pages with cast, seasons, episodes and trailers.
- **Library**: films, series and music with filters you can save.
- **Requests**: ask for a title and follow it; approvers answer requests in the app.
- **Calendar and Downloads**: what is coming up and what the server is working on, updated live. Managers can also control the torrent and Usenet downloads of their server on the phone: add torrents by magnet link or file, pause, prioritise and remove them. Everything downloads to the server, not to your device.
- **Manage** (phones, for managers): status and health checks, people and permissions, and the server settings, including the torrent and Usenet apps the server uses (such as qBittorrent and SABnzbd) and the indexers it searches. Pages that are switched off on the server are listed as "Off on this server".
- **Sign-in**: HolyArrs password with two-factor, a Jellyfin, Emby, Silo or Plex account, or an API key. Secrets are kept in the Android Keystore or the Apple Keychain. Single sign-on (OIDC) is not supported yet.
- English and German, light and dark mode.

What the TV apps leave out on purpose: the manager tools and settings pages that need a keyboard or long forms (they stay on the phone), Plex sign-in (it needs a browser), and anything that opens a web page. They show Home, Explore, Search, Calendar, Downloads, Requests and Settings, with title pages and trailers, and are driven by the remote or the D-pad. Android TV mirrors the Apple TV app screen for screen.

What the iPhone and Apple TV apps leave out on purpose: the sites built into HolyArrs (add and change them on the server's web page; Torznab, Newznab and RSS feeds can be managed in the app), saving trailers to the server, and the HolyArrs sponsor page. Trailers play in YouTube's own player on the iPhone and in the YouTube app on Apple TV.

## Install

Acolyte is in testing, so there are no store pages yet.

| Platform | How |
|---|---|
| iPhone | A public beta on TestFlight is on its way: we are working on getting it reviewed by Apple. Until then you can build the app from source with Xcode (see Build). Needs iOS 18. |
| Android | Download `acolyte-<version>.apk` from the [latest release](https://github.com/OrellBuehler/acolyte/releases/latest), open it on the phone and allow installs from that source when asked. Needs Android 8.0. Or use the closed beta on Google Play: join the [acolyte-test group](https://groups.google.com/g/acolyte-test), then [become a tester](https://play.google.com/apps/testing/ch.orellbuehler.acolyte) and install from Play. |
| Apple TV | Comes with the same public TestFlight beta as the iPhone app, once Apple has reviewed it. Until then you can build it from source with Xcode (see Build). Needs tvOS 18. |
| Android TV, Google TV | Sideload `acolyte-tv-<version>.apk` from the latest release (steps below). Google Play for TV is prepared but not live. Needs Android 8.0. |

Sideloading on Android TV or Google TV, either way:

- **With a computer (adb)**: on the TV open Settings, Device Preferences, About and press OK on "Build" seven times to unlock Developer options, then switch on network (or USB) debugging there. Install with `adb connect <tv ip>:5555` followed by `adb install acolyte-tv-<version>.apk` (the TV asks once to trust the computer).
- **Without a computer**: copy the APK to a USB stick or send it with a file transfer app, open it with a file manager on the TV (for example Files by Google) and allow "Install unknown apps" for that file manager when asked.

Acolyte then shows up with the other apps on the TV home screen. The phone and TV apps share one application id, so install the TV APK on the TV and the phone APK on phones and tablets. You need a HolyArrs server of your own; Acolyte does not include one. The notes of each [release](https://github.com/OrellBuehler/acolyte/releases) name the HolyArrs versions it works with, under "Compatible HolyArrs versions".

## Status

In testing. Signed builds of every [release](https://github.com/OrellBuehler/acolyte/releases) go to Google Play, where the Android app is in a closed beta that anyone can join through a Google Group (see Get the app), and to TestFlight, where we are working on getting the iPhone and Apple TV apps reviewed by Apple for a public beta, and the phone and Android TV APKs are attached to each release; the apps are not in the stores yet. The Apple TV app ships to TestFlight with the release builds once the tvOS profile secret exists (see Release), and Android TV to Google Play once the form factor is enabled. Nothing has been tested on a physical TV yet: both TV apps have only run on the Apple TV simulator and an Android TV emulator.

## How it fits together

| Part | What it is |
|---|---|
| `shared/` | Kotlin Multiplatform: the HolyArrs client (Ktor), sign-in and session, secure storage (Android Keystore, iOS Keychain), live updates (`/live`), image URLs, navigation rules and one presenter per feature. `AcolyteSdk` is the entry point. |
| `androidApp/` | Jetpack Compose and Material 3. Renders the shared state. |
| `androidTvApp/` | The Android TV app (Compose for TV), same application id as the phone app. Renders the same shared state with D-pad navigation. |
| `androidCommon/` | Small Android library both Android apps use: the palette, server images, error texts and the session view model. |
| `iosApp/` | SwiftUI (iPhone app `Acolyte` and the Apple TV app `AcolyteTV` on the same shared code), project generated with [XcodeGen](https://github.com/yonaskolb/XcodeGen). Uses the shared framework through [SKIE](https://skie.touchlab.co). |
| `api/` | The OpenAPI spec of the HolyArrs release the app is built against (`VERSION`). |

Every endpoint the app calls is declared once in `shared` and checked against that spec in CI, and a CI job runs the client against the published HolyArrs Docker image of the same release. [CLAUDE.md](CLAUDE.md) has the conventions for adding endpoints and screens.

Connecting: enter the server address as you open HolyArrs in a browser, including a URL base such as `/holyarrs`. Without a scheme the app tries HTTPS first, then HTTP. It falls back to HTTP whenever HTTPS gives no usable answer (nothing listens, a timeout, a failed connection without a certificate to show, an error answer from the server), but never after a certificate problem on HTTPS, which stops at the certificate prompt. The host and port of the server you last connected to are remembered, also after signing out or forgetting it: when it was HTTPS, an address without a scheme for that host and port is never tried over HTTP (the path and the letter case do not matter), and an invite link with an `http://` address for it is opened over HTTPS. An `http://` address you type yourself into the sign-in screen is used as typed. Whenever the app talks to a server over HTTP, every step that sends a secret (password, owner setup, two-factor code, reset code, joining through an invite) says that the address is not encrypted. On iPhone and Apple TV plain HTTP works on the local network only (IP addresses, `.local` names and host names without a dot); remote servers need HTTPS. Android also accepts plain HTTP for remote servers, but use HTTPS there: over HTTP your sign-in travels unencrypted. A host name other than an IP address must be in the server's allowed host names (HolyArrs Settings, Sign-in and security).

Self-signed certificates: when the server's certificate is not one the device trusts (self-signed, or signed by a CA the device does not know), the connection is refused and the app shows the certificate's subject, issuer, validity dates and SHA-256 fingerprint. Compare the fingerprint with `openssl x509 -noout -fingerprint -sha256 -in cert.pem` on the server, then choose "Trust this certificate". This is opt-in per server and never a default:

- The app stores the fingerprint with the server entry and from then on accepts exactly that certificate, for that host and port only. Every other server keeps the normal checks; there is no switch that accepts all certificates.
- If the server later presents a different certificate (renewed, replaced or an interception), the connection stays blocked and the app says that the certificate changed, with the old and the new fingerprint, until you trust the new one. Declining keeps it blocked, and in that prompt the safe button comes first. Trusting acts on the fingerprint shown in the prompt only: a certificate that shows up while a prompt is open does not replace it.
- A server whose certificate the device accepted on its own before is never offered for trust afterwards: if it suddenly presents a certificate the device cannot check, the app shows a blocking warning that the connection may be intercepted. The only way on is to forget the server (after a confirmation; this removes the saved sign-in, the pin and the flag below from the device, not your account on the server, and keeps the address so that a retyped address without a scheme still means HTTPS) and connect again, which shows the new certificate like a first connection. The flag is kept with the server you last connected to, next to the pin, and it only exists after the first connection that the device validated on a version of the app that has this feature, so a connection saved by an older version is not protected until it has been used once. Other servers that validated during the current run of the app (sign-in attempts, picture and trailer hosts) are remembered for that run only, the latest 16 of them; the last connected server is never pushed out by them.
- Remove trust under Account (phones) or Settings (TV apps); the next connection asks again. Signing out keeps the trust, so signing in to the same server again does not ask twice.
- A pinned certificate is accepted even if its name does not match the host you typed (typical for an IP address) or if it has expired; the prompt warns about both before you trust it. The certificate's identity, not its dates or names, is what is pinned. Renewing it changes the fingerprint and asks again.
- A redirect to another host or port gets no relaxed verification: the pin is for one host and port, so the target is checked normally. Host names are compared in one normalised form (lower case, international names as ASCII, IPv6 in its canonical form) on every platform, and the text of a certificate is shortened and cleaned (no control or direction characters) before the app shows it.
- Everything that talks to the server uses the same decision: API calls, live updates, pictures, trailers on Android, and on iPhone the background file saves. Not covered: on Android phones "Save to device" (Android's download manager cannot use a pin, the app says so), and invite links to a server you have not connected to before (connect once with its address first).
- Android: certificates the user installed as CA certificates in the system settings are trusted as well (both apps, release builds too, through `network_security_config.xml`); nothing needs to be pinned then. Apple: App Transport Security still applies to host names (not to IP addresses or `.local`), so a self-signed certificate on a public host name needs TLS 1.2, SHA-256 and RSA 2048 or ECC 256.
- The decision lives in `shared/.../tls/` (`TlsTrust`, `X509`, `Sha256`), the platform glue in `ServerTls.kt` (Android, `X509ExtendedTrustManager` and host name verifier) and `ServerTrustChallenge.kt` (Darwin, server trust challenge); images and trailers on Android build their OkHttp client through `ServerCalls` (rebuilt whenever the pin changes, which also drops open connections), Swift `URLSession`s use `ServerTrustDelegate` (the picture loader and the file save connections are reset when the pin changes).


## Build

### Android

Requirements: JDK 17 and the Android SDK (set `ANDROID_HOME` or `sdk.dir` in `local.properties`). `compileSdk` is 37, `minSdk` is 26.

```sh
./gradlew androidApp:assembleDebug        # debug APK in androidApp/build/outputs/apk/debug/
./gradlew shared:allTests                 # shared module tests (the iOS test targets only run on macOS)
./gradlew androidApp:testDebugUnitTest    # Android unit tests
./gradlew androidApp:lintDebug            # Android lint
./gradlew shared:ktlintCheck androidApp:ktlintCheck
```

The Android TV app is the `androidTvApp` module and has the same tasks (`androidTvApp:assembleDebug`, `androidTvApp:testDebugUnitTest`, `androidTvApp:lintDebug`, `androidTvApp:ktlintCheck`); the shared library module is `androidCommon` (`androidCommon:lintDebug`, `androidCommon:ktlintCheck`). To try the TV app, install the debug APK on an Android TV device or emulator (an `Android TV` system image) with `adb install androidTvApp/build/outputs/apk/debug/androidTvApp-debug.apk`.

### iOS

Requires macOS with Xcode, JDK 17 and XcodeGen (`brew install xcodegen`). The deployment target is iOS 18. These are the steps CI runs:

```sh
./gradlew shared:linkDebugFrameworkIosSimulatorArm64

SDK_NAME=$(xcrun --sdk iphonesimulator --show-sdk-version)
DEST="shared/build/xcode-frameworks/Debug/iphonesimulator${SDK_NAME}"
mkdir -p "$DEST"
cp -R shared/build/bin/iosSimulatorArm64/debugFramework/shared.framework "$DEST/"

cd iosApp
xcodegen generate
xcodebuild build \
  -project Acolyte.xcodeproj \
  -scheme Acolyte \
  -destination 'generic/platform=iOS Simulator' \
  -configuration Debug \
  CODE_SIGNING_ALLOWED=NO \
  ARCHS=arm64
```

`ARCHS=arm64` because the staged framework is the arm64 simulator slice. The Kotlin/Native tests of the shared module run with `./gradlew shared:iosSimulatorArm64Test`. To run the app, open `iosApp/Acolyte.xcodeproj` after the steps above.

The Apple TV app is the `AcolyteTV` scheme of the same project. Build `shared:linkDebugFrameworkTvosSimulatorArm64`, copy `shared/build/bin/tvosSimulatorArm64/debugFramework/shared.framework` to `shared/build/xcode-frameworks/Debug/appletvsimulator<sdk version>/` (CI does exactly this in `ios.yml`, job `tvos-build`), run `xcodegen generate` and build with `-destination 'generic/platform=tvOS Simulator'`. The tvOS Kotlin tests run with `./gradlew shared:tvosSimulatorArm64Test`.

### Against a real server

With Docker, `scripts/api/live-server.sh` starts the HolyArrs image of the release in `api/VERSION` on `http://127.0.0.1:6262`, finishes its setup and prints a user, password and API key:

```sh
eval "$(scripts/api/live-server.sh)"
./gradlew shared:testDebugUnitTest --tests '*LiveContractTest*'
scripts/api/live-server.sh stop
```

`ACOLYTE_LIVE_IMAGE=holyarrs/holyarrs:<version>` boots another release instead; `--tests '*LiveContractTest.olderServersStillWork'` is the check for servers older than `api/VERSION`.

### Against a simulated server

`mock/` is a HolyArrs simulator in Go: every screen of the app has something to show and every button works, with invented titles and nothing real behind them. `cd mock && go run .` serves it on port 6270 (sign in as `review`, password `holyarrs-demo`); see [mock/README.md](mock/README.md).

## Continuous integration

| Workflow | Runs on | What it does |
|---|---|---|
| `android.yml` | pull requests and pushes to `main`, manual | ktlint, shared module build, debug APKs of the phone and TV apps (uploaded as artifacts), Android lint, shared and Android unit tests (phone and TV), informational Kover coverage. `android-gate` is the always-reporting required check. |
| `ios.yml` | pull requests and pushes to `main`, manual | `ios-build` (string table check, shared framework and simulator app build, the fast compile signal), then `ios-tests` (Kotlin/Native tests of `shared`). `ios-gate` is the always-reporting required check. |
| `api.yml` | pull requests and pushes to `main`; weekly and manual for the drift report | `spec`: `api/openapi.json` equals the spec of the release in `api/VERSION`. `contract`: every endpoint the client declares exists in the spec with the same parameters, permission and part, and its models fit the typed schemas. `live`: the published Docker image of that release, set up over the API, answers every read endpoint (password and API key sign-in, strict decoding), and the oldest supported release (`api/MIN_VERSION`) still serves the everyday screens. `drift` (weekly, manual): compares with the latest HolyArrs release and `main`, writes the job summary and opens or updates an `api-drift` issue when a newer release exists or an endpoint the app uses changed. `api-gate` is the always-reporting required check. |
| `mock.yml` | pull requests that touch `mock/`, `api/` or the client endpoints, manual | Tests the simulator, checks its generated data and decodes its answers with the app's models. Not a required check. |
| `release.yml` | published GitHub release, manual dispatch | Signed release builds, see below. |
| `pages.yml` | pushes to `main` that touch `site/**`, manual | Deploys the website in `site/` to GitHub Pages, see Website. |
| `store-screenshots.yml` | manual dispatch; pull requests that touch the screenshot files | Store screenshots for both stores, see below. Not a required check. |

To move to a new HolyArrs release: `scripts/api/update-spec.sh [tag]` (default: the latest release), then fix what the contract and live tests report. The iOS jobs run on GitHub's `xcode-27` image with the Xcode 27.0 GM pinned and verified by `.github/actions/ios-setup`. Dependabot proposes weekly Gradle and GitHub Actions updates (Kotlin is bumped by hand together with SKIE).

## Store screenshots

The `Store Screenshots` workflow (Actions tab, Run workflow) captures the App Store and Google Play screenshots without anyone running the app: an emulator (Android) and simulators (iPhone Pro Max, Apple TV 4K) run the Debug apps against `scripts/screenshots/demo-server.py`, a small HolyArrs stand-in (Python standard library only) that answers the `/api/v1` calls of the captured screens from the invented catalog in `scripts/screenshots/catalog.py` (invented titles, people and generated artwork, see `scripts/screenshots/art/NOTICE.md`). The apps go through the normal sign-in flow; only the Debug builds read the launch arguments (iOS) or intent extras (Android) in `ScreenshotLaunch.swift` / `TVScreenshotLaunch.swift` / `ScreenshotLaunch.kt` that sign in and open a screen. The language follows the apps' own locale (English, and German with the Swiss locale), dark mode, clean status bar (9:41, full battery).

| Where | What |
|---|---|
| Artifacts `ios-store-screenshots`, `android-store-screenshots`, `androidtv-store-screenshots`, `tvos-store-screenshots` | The PNGs, laid out like `store/screenshots/` |
| `store/screenshots/ios/<locale>/iphone-6.9/NN-name.png` | 1320 x 2868, the App Store 6.9 inch slot |
| `store/screenshots/android/<locale>/phone/NN-name.png` | 1080 x 1920, Google Play phone screenshots |
| `store/screenshots/androidtv/<locale>/NN-name.png` | 1920 x 1080, Google Play Android TV screenshots from an Android TV emulator (`tv_1080p`, API 34). `scripts/screenshots/androidtv.sh` reaches the tab screens with the remote, waits until two frames two seconds apart are identical, presses DPAD_DOWN to put the focus on a card, and first walks the whole app once: the job fails when the app crashes or hangs, so it doubles as the TV app's smoke test |
| `store/screenshots/tvos/<locale>/NN-name.png` | 3840 x 2160, the App Store Apple TV slot (`scripts/screenshots/tvos.sh` waits until the demo server is quiet, so pictures are loaded, then captures) |

Locales are `en-US` and `de-DE` (the app runs as `de-CH` for the German set). Tick `commit` when running the workflow to put the new PNGs (losslessly recompressed) on the branch `store-screenshots/refresh`; Actions may not be allowed to open pull requests in this repository, in which case the job ends green with a notice and you open it with `gh pr create --head store-screenshots/refresh`. A plain run only uploads the artifacts. The `commit` job also redraws the promo images (`python3 scripts/store/make-promo.py`, see Icon and store graphics), so the pull request carries both.

Locally, `python3 scripts/screenshots/demo-server.py` serves the demo data on port 6263 (sign in with any user and password), and `ACOLYTE_DEMO_URL=http://127.0.0.1:6263 ./gradlew shared:testDebugUnitTest --tests '*DemoServerTest*'` checks that the shared presenters accept it, with strict decoding. To add a screen: add a line to `scripts/screenshots/screens.sh` (`SCREENS` for the phones, `TV_SCREENS` for the TV apps; a section name or `title:<kind>:<tmdb id>`), serve what the screen calls in `demo-server.py` (the log lists every call it did not know), and look at the result in the next workflow run. New artwork: add the title to `catalog.py` and run `scripts/screenshots/make-art.py` (needs Pillow).

## Release

Every store build belongs to a [GitHub release](https://github.com/OrellBuehler/acolyte/releases): publishing a release (tag such as `v1.0.0`) runs `release.yml`, and the tag is the version in both stores. Starting the workflow by hand from the Actions tab (inputs: `version`, `platforms` = all, both (the two phone apps), android, androidtv, ios or tvos, and `mac`) only retries a platform of a release that already exists. When GitHub has no free Xcode 27 Mac and drops the iOS or tvOS job before it starts, start it again with `mac` = macos-26: that image builds with Xcode 26.6. The version must look like `1.2.3` or `v1.2.3`. Until the secrets exist the workflow does nothing on pushes and a release run fails in its first step, naming the missing secrets.

- **Versions**: the tag without `v` is the Android `versionName` and the iOS `MARKETING_VERSION`. The workflow run number is the iOS build number and is folded into the Android `versionCode` (`(major*10000 + minor*100 + patch) * 1000 + run number`), so re-runs always increase.
- **Android job**: builds a signed AAB and APK, uploads both as workflow artifacts, attaches them to the GitHub release as `acolyte-<version>.apk` and `.aab`, and uploads the AAB to the Google Play internal testing track when `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` is set.
- **Android TV job** (`androidtv-release`, separate so a TV failure never blocks the phone upload): the same for `androidTvApp`, with the same keystore secrets. Files: `acolyte-tv-<version>.apk` and `.aab`, workflow artifacts `release-tv-apk` and `release-tv-aab`. The TV build has the phone's application id; its `versionCode` is the phone code plus 1,000,000,000 (the phone codes stay below that up to version 99.99.99), so the two never collide in Play. The AAB goes to the Android TV form factor track `tv:internal`. That upload is refused until the owner enables the form factor (Play Console > Testing > Advanced settings > Form factors > Add form factor > Android TV) and the listing has the TV screenshots (1920 x 1080) and the 1280 x 720 TV banner; a refused upload only raises a warning, a build or signing failure still fails the job. After enabling it, re-run with `platforms` = androidtv. If Play names the track `tv:qa` instead (the Tracks API page lists `qa` as the internal testing name), change `track:` in the job.
- **Release notes**: `release-notes` appends two sections to the notes of the release once, below what the owner wrote, each found again by an HTML comment marker: "Compatible HolyArrs versions" (from `api/MIN_VERSION` to `api/VERSION` as they are at the release's tag, both tested by `api.yml`) and "Downloads" (which file is for phones and tablets, which for Android TV, which are Play bundles). It does nothing when the release is missing.
- **iOS job**: checks the stored provisioning profile, builds the shared release framework, archives with App Store Connect API key cloud signing, removes the development certificates that cloud signing created, exports with manual signing (Apple Distribution certificate and the stored profile), verifies the signature and uploads to TestFlight. The IPA is kept as workflow artifact.
- **tvOS job**: the same steps for the `AcolyteTV` scheme (release framework for `tvosArm64`, archive for `generic/platform=tvOS`, `iosApp/ExportOptionsTV.plist`, upload with `altool -t appletvos`). It uses the same marketing version and build number (the run number) as the iOS job, in the same App Store Connect app, and runs after the iOS job because both create and revoke cloud-signing development certificates. While `TVOS_PROFILE_APP_BASE64` is not set the job `tvos-config` ends green with a notice and the build is skipped; once it is set, any missing secret or failure fails the run like iOS. It never blocks the Android and iOS jobs.

| Secret | Job | Content |
|---|---|---|
| `ANDROID_KEYSTORE_BASE64` | Android | The signing keystore, base64 on one line: `base64 -w0 release.jks \| gh secret set ANDROID_KEYSTORE_BASE64` |
| `ANDROID_KEYSTORE_PASSWORD` | Android | Keystore password |
| `ANDROID_KEY_ALIAS` | Android | Key alias in the keystore |
| `ANDROID_KEY_PASSWORD` | Android | Password of that key |
| `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` | Android, optional | Play Console service account JSON (plain text). Without it the Play upload is skipped. The app `ch.orellbuehler.acolyte` must exist in the Play Console first; a brand-new app may refuse the `completed` release status, then do the first upload by hand. |
| `APP_STORE_CONNECT_API_KEY_BASE64` | iOS | The `.p8` App Store Connect API key (role Admin or App Manager): `openssl base64 -A -in AuthKey_XXXXXXXXXX.p8 \| gh secret set APP_STORE_CONNECT_API_KEY_BASE64` |
| `APP_STORE_CONNECT_KEY_ID` | iOS | Key ID of that API key |
| `APP_STORE_CONNECT_ISSUER_ID` | iOS | Issuer ID of the App Store Connect account |
| `APPLE_TEAM_ID` | iOS | Apple developer team ID (injected into `iosApp/ExportOptions.plist` during the job) |
| `IOS_DIST_CERT_P12_BASE64` | iOS | Apple Distribution certificate with private key, exported as `.p12`, base64 on one line |
| `IOS_DIST_CERT_PASSWORD` | iOS | Password of the `.p12` |
| `TVOS_PROFILE_APP_BASE64` | tvOS, optional | tvOS App Store provisioning profile for `ch.orellbuehler.acolyte` named `Acolyte tvOS App Store`, base64 on one line: `openssl base64 -A -in Acolyte_tvOS_App_Store.mobileprovision \| gh secret set TVOS_PROFILE_APP_BASE64`. Without it the tvOS build is skipped. The other Apple secrets are shared with iOS. |
| `IOS_PROFILE_APP_BASE64` | iOS | App Store provisioning profile for `ch.orellbuehler.acolyte`, base64 on one line: `openssl base64 -A -in Acolyte_App_Store.mobileprovision \| gh secret set IOS_PROFILE_APP_BASE64` |

One-time iOS setup: register the App ID `ch.orellbuehler.acolyte`, create the app in App Store Connect, and create the App Store provisioning profile with the exact name `Acolyte App Store` (the name `iosApp/ExportOptions.plist` refers to). The app uses no capabilities yet; if it gains some, regenerate the profile and update the secret.

One-time tvOS setup: in App Store Connect open the app, add the tvOS platform (same bundle ID, so it is one app record), then in the Apple Developer portal create a tvOS App Store provisioning profile for `ch.orellbuehler.acolyte` with the Apple Distribution certificate, named exactly `Acolyte tvOS App Store` (the name `iosApp/ExportOptionsTV.plist` refers to), and store it in `TVOS_PROFILE_APP_BASE64`. A tvOS build needs the tvOS App Store icon (1280 x 768) and the top shelf images, which the asset catalog `iosApp/AcolyteTV/Assets.xcassets` has. Not verified by a real upload yet: the tvOS job has never run with signing.

## Website

The public site (landing page, privacy policy, support page, in English and German) is plain static HTML and CSS in `site/`, with no build step and no external requests. English lives at the root (`site/index.html`, `site/privacy/`, `site/support/`), German under `site/de/`, shared files in `site/assets/`. Links are relative, so the site works under the `/acolyte/` path of GitHub Pages and at `/` in a local preview.

It is served at https://orellbuehler.github.io/acolyte/ and deployed by `.github/workflows/pages.yml` on every push to `main` that touches `site/**` (or can be started by hand). Pages must be switched on once in the repository settings (Settings, Pages, Source: GitHub Actions). The store listings use `/privacy/` as the privacy policy URL and `/support/` as the support URL.

Preview locally:

```sh
python3 -m http.server -d site 8000   # then open http://localhost:8000
```

When a change in the app alters what it stores or which hosts it contacts, update both privacy pages (`site/privacy/index.html` and `site/de/privacy/index.html`) and the effective date in the same change.

## Icon and store graphics

`scripts/store/make-promo.py` (needs Pillow and numpy; the Inter font is in `scripts/store/fonts`) draws all of these from `store/screenshots/` and `assets/icon`, with devices drawn by the script (plain bezels, no manufacturer artwork). After a screenshot refresh is merged, redraw everything with one command (the `commit` job of the Store Screenshots workflow does it too, so a refresh pull request already contains the new images):

```sh
python3 scripts/store/make-promo.py            # or: readme | site | store | captioned
```

| Output | Purpose |
|---|---|
| `assets/readme/banner.jpg`, `ios.jpg`, `android.jpg`, `tvos.jpg`, `androidtv.jpg` | README banner and one strip per platform |
| `site/assets/img/` | Website pictures, English and German: `hero-*`, `tvos-*` and `androidtv-*` at 1200 and 2400 px (WebP), one framed phone per screen (`ios-*`, `android-*`, WebP with alpha), sharing pictures `og-en.jpg` and `og-de.jpg` (1200 x 630) |
| `assets/store/appstore-header-5244x2950.png`, `appstore-search-3840x2560.png` | App Store header and search results images (iPhone) |
| `assets/store/feature-graphic.png` | Google Play feature graphic, 1024 x 500 |
| `assets/store/androidtv-banner-1280x720.png` | Google Play Android TV banner, 1280 x 720 (required to publish an Android TV app; JPEG or 24-bit PNG without alpha) |
| `assets/store/captioned/<platform>/<locale>/` | Optional screenshots with a headline above a framed screen (JPEG): iPhone 1320 x 2868, Android 1080 x 1920, Apple TV and Android TV 1920 x 1080. The plain sets in `store/screenshots/` stay the ones to upload; use these where a store allows marketing captions |

The Apple TV icon and Top Shelf images are made by `scripts/ios/make-tvos-assets.py`. The old `feature-graphic.svg` is gone: the script draws the PNG.

The icon files are in `assets/icon`.

| File | Use |
|---|---|
| `icon.svg`, `icon-1024.png`, `icon-512.png` | App icon, full square (the store or the system rounds the corners) |
| `adaptive-foreground.svg`, `adaptive-foreground-1024.png` | Android adaptive icon foreground, on background `#05080D` |
| `icon-small.svg`, `icon-small-48.png`, `icon-small-32.png`, `icon-small-16.png` | Simplified drawing for 48 px and below |

The Android launcher icon (`androidCommon/src/androidMain/res/drawable/ic_launcher_*.xml`) is the same drawing as a vector; the iOS app icon is `icon-1024.png` flattened onto `#05080D` (App Store icons cannot have an alpha channel).
