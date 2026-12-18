# Leggio

Leggio is an Android app for reading **EPUB** and **PDF** books on your phone. With one tap it starts a small server on
the local network: the same book, with the same notes and the same reading position, opens from the browser of a PC on
your home Wi-Fi or on the phone's hotspot. The phone is the only source of truth: there is no cloud, no account, and the
app never calls the internet.

The goal of the project was to learn how best to direct Claude Code to build an application from the initial intent all
the way to deployment. In particular:
• Planning and requirements: brainstorming through the /grillme skill.
• Design: architecture, flows and components.
• Development: writing the code through the use of agents.
• Testing and QA: functional verification, security and bug fixing.
• Release (deployment): going to production and continuous delivery.

## What it does

**On the phone**
- Imports EPUB and PDF files (including by sharing them from other apps), with duplicate detection, shelves and search.
- Reads with themes (light, dark, sepia), fonts, margins, paged or continuous scrolling, page-turn gestures, and zoom
  and margin cropping for PDFs; table of contents, in-book search, time left in the chapter; remembers your position.
- Highlights in five colors with customizable names, notes, bookmarks; an annotations panel with filters;
  exports annotations to Markdown.

**From the PC (local server)**
- Sign-in with a 6-digit code and approval of each device from the phone.
- Library, reading, annotations and management from the browser, synchronized in real time with the phone.
- Reading area proportional to the screen and adjustable, margin notes or list view, keyboard shortcuts.
- Offline queue: if the network drops, changes are held and sent when it returns.

**Guests**
- Other people join as guests, see only the shelves you share, and have their own position and notes.
- You can show their notes next to yours, read-only.
- Download and upload permissions for each guest, off by default.

**Robustness**
- Shutdown on inactivity with a warning 2 minutes before, backup and restore (even on another phone),
  request for battery-saver exemption, Italian and English.

## How it is built

```text
leggio/
├── android/        Gradle project
│   ├── app/        Compose UI, foreground service, WebView and bridge to the web reader
│   ├── core/       domain logic, pure Kotlin (no Android imports)
│   ├── data/       Room database and files, implements the core interfaces
│   └── server/     Ktor server, pure Kotlin
├── web/            TypeScript + Vite
│   ├── reader/     shared reader (foliate-js for EPUB, pdf.js for PDF) and the Host interface
│   ├── library/    browser-only pages: sign-in, library, upload, management
│   └── tests/      browser tests (Playwright, playwright-bdd)
├── features/       user stories in Gherkin and the scripts that generate the test books
├── docs/design/    colors, fonts and logo (tokens.json is the source of the Android and web themes)
├── scripts/        env.sh, check.sh, demo-server.sh and consistency checks
└── DESIGN.md       decisions, architecture and contracts (data model, API, events) – in Italian
```

The same web reader runs in the app's WebView (through `AndroidHost`) and in the browser (through `HttpHost`); for
tests there is also an in-memory `TestHost`. The contracts between the parts (locator format, HTTP API, events, host
messages) are in `DESIGN.md`.

## Requirements

- JDK 17, Android SDK (compileSdk 37.2, minSdk 26), Node.js, Python 3, an emulator or an Android 8.0+ phone.
- The scripts (`scripts/check.sh`, `scripts/demo-server.sh`) need the `JAVA_HOME` and `ANDROID_HOME` variables.
  If they are already set they are used as they are; otherwise `scripts/env.sh` tries the Homebrew paths on
  macOS. On Linux or Windows, just export them before running the scripts.
- When you open `android/` with Android Studio, the `android/local.properties` file (with `sdk.dir=...`) is created
  automatically. It is not in the repository.

## Try it and build it

```bash
. scripts/env.sh
python3 features/fixtures/make_fixtures.py        # generated test books (no copyrighted books)
python3 features/fixtures/make_fixtures_t3.py
python3 features/fixtures/make_fixtures_ui.py
(cd web && npm install)

cd android && ./gradlew :app:assembleDebug       # also builds the web reader (npm run build:all)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Test server on your computer, with demo data (used by the web tests):

```bash
scripts/demo-server.sh        # http://127.0.0.1:18080, code 482913
```

## Tests

```bash
scripts/check.sh --no-ui   # web, Kotlin, translations and theme consistency
scripts/check.sh           # same as above, plus the app screens on an emulator
```

With **multiple devices connected**, the on-device tests run on all of them and **erase the app's data** on
each one: export `ANDROID_SERIAL=emulator-5554` (or your emulator) before running them.

| Level | What it verifies | Command |
| --- | --- | --- |
| `@domain` | domain rules (Cucumber-JVM, in memory) | `./gradlew :core:test` |
| `@server` | API, sign-in, events, synchronization (in-process Ktor) | `./gradlew :server:test` |
| `@web` | reader and pages in the browser (Playwright) | `cd web && npm run test:bdd`, `test:t3` … `test:t5` |
| `@ui` | app screens on an emulator (Compose test) | `./gradlew :app:connectedDebugAndroidTest` |

### Continuous integration

`.github/workflows/ci.yml` runs the same checks as `scripts/check.sh` on GitHub, in three jobs: **web** (lint, unit
tests, translations, themes, browser tests against the demo server) and **kotlin** (`./gradlew check` and debug APK) on
every push and pull request; **emulator** (screen tests) only on `main`, nightly and on demand, because it is slow.

### Release

A tag starting with `v` (for example `git tag -a v1.0.1 -m "Leggio 1.0.1" && git push origin v1.0.1`) triggers
`.github/workflows/release.yml`: it builds the APK with the tag's version and publishes a release with `leggio-<tag>.apk`
and its SHA-256 checksum. A tag with a hyphen (`v1.1.0-rc1`) is a pre-release. For an existing tag: Actions → Release →
Run workflow. The APK is signed with the debug key: fine for manual installation, not for the Play Store.

## Security in brief

- The server is reachable only from the local network and is on only when you start it; it shuts itself off after a
  period of inactivity.
- You sign in with a 6-digit code that changes at every start, and every new device must be approved on the phone.
  Only the SHA-256 fingerprint of the device secret is stored; the session cookie is `HttpOnly` and `SameSite=Strict`.
- A single authorization table, deny by default, decides who can do what; guests cannot approve or promote anyone over
  the network (only from the phone).
- Scripts and remote resources inside books are blocked by a Content Security Policy.
- Known, accepted limits: the local network is in the clear (HTTP), without TLS; see `DESIGN.md`, "Limiti noti".

## Known limitations

- The foreground service type (`specialUse`) and the hotspot address detection were chosen from the Android
  documentation and still need to be confirmed on real phones.
- Only Italian and English exist; other languages fall back to English.

## License

No license has been chosen yet: until you add one (for example a `LICENSE` file), all rights remain reserved to the
author. The bundled libraries (foliate-js, pdf.js) have their own licenses, in their respective folders under
`web/reader/vendor/`.
