# Leggio

Leggio è un'app Android per leggere libri **EPUB** e **PDF** sul telefono. Con un tocco avvia un piccolo server nella
rete locale: lo stesso libro, con le stesse note e la stessa posizione di lettura, si apre dal browser di un PC sul
Wi-Fi di casa o sull'hotspot del telefono. Il telefono è l'unica fonte di verità: non c'è cloud, non c'è account, l'app
non chiama mai internet.

L'obiettivo del progetto è stato quello di capire come dirigere al meglio claude code al fine di costruire un applicazione
dall'intent iniziale fino alla fase di deployment. In particolare:
• Pianificazione e requisiti: brainstorming attraverso la skill /grillme
• Progettazione: architettura, flussi e componenti.
• Sviluppo: scrittura del codice attraverso l'uso di agents.
• Testing e QA: verifica funzionale, sicurezza e correzione bug.
• Rilascio (deployment): messa in produzione e distribuzione continua.

## Cosa fa

**Sul telefono**
- Importa EPUB e PDF (anche condividendoli da altre app), con riconoscimento dei duplicati, scaffali e ricerca.
- Legge con temi (chiaro, scuro, seppia), caratteri, margini, scorrimento a pagine o continuo, gesti per girare pagina,
  zoom e ritaglio dei margini per i PDF; indice, ricerca nel libro, tempo rimasto nel capitolo; ricorda la posizione.
- Evidenzia in cinque colori con nomi personalizzabili, note, segnalibri; pannello delle annotazioni con filtri;
  esporta le annotazioni in Markdown.

**Dal PC (server locale)**
- Ingresso con un codice di 6 cifre e approvazione di ogni dispositivo dal telefono.
- Biblioteca, lettura, annotazioni e gestione dal browser, sincronizzate in tempo reale con il telefono.
- Area di lettura proporzionale allo schermo e regolabile, note a margine o elenco, scorciatoie da tastiera.
- Coda offline: se la rete cade i cambiamenti restano in attesa e vengono inviati al ritorno.

**Ospiti**
- Altre persone entrano come ospiti, vedono solo gli scaffali che condividi, hanno posizione e note proprie.
- Tu puoi mostrare le loro note accanto alle tue, in sola lettura.
- Permessi di download e caricamento per ogni ospite, spenti di default.

**Robustezza**
- Spegnimento per inattività con avviso 2 minuti prima, backup e ripristino (anche su un altro telefono),
  richiesta di esclusione dal risparmio batteria, italiano e inglese.

## Come è fatto

```text
leggio/
├── android/        progetto Gradle
│   ├── app/        interfaccia Compose, servizio in primo piano, WebView e ponte con il lettore web
│   ├── core/       logica di dominio, Kotlin puro (nessun import Android)
│   ├── data/       database Room e file, implementa le interfacce di core
│   └── server/     server Ktor, Kotlin puro
├── web/            TypeScript + Vite
│   ├── reader/     lettore condiviso (foliate-js per EPUB, pdf.js per PDF) e interfaccia Host
│   ├── library/    pagine solo browser: ingresso, biblioteca, caricamento, gestione
│   └── tests/      test dei browser (Playwright, playwright-bdd)
├── features/       le user story in Gherkin e gli script che generano i libri di prova
├── docs/design/    colori, caratteri e logo (tokens.json è la fonte dei temi Android e web)
├── scripts/        env.sh, check.sh, demo-server.sh e controlli di coerenza
└── DESIGN.md       decisioni, architettura e contratti (modello dati, API, eventi) – in italiano
```

Lo stesso lettore web gira nella WebView dell'app (tramite `AndroidHost`) e nel browser (tramite `HttpHost`): per i
test c'è anche un `TestHost` in memoria. I contratti tra le parti (formato del locator, API HTTP, eventi, messaggi
host) sono in `DESIGN.md`.

## Requisiti

- JDK 17, Android SDK (compileSdk 37.2, minSdk 26), Node.js, Python 3, un emulatore o un telefono Android 8.0+.
- Gli script (`scripts/check.sh`, `scripts/demo-server.sh`) hanno bisogno delle variabili `JAVA_HOME` e `ANDROID_HOME`.
  Se sono già impostate vengono usate così come sono; altrimenti `scripts/env.sh` prova i percorsi di Homebrew su
  macOS. Su Linux o Windows basta esportarle prima di lanciare gli script.
- Aprendo `android/` con Android Studio, il file `android/local.properties` (con `sdk.dir=...`) viene creato da solo.
  Non è nel repository.

## Provare e costruire

```bash
. scripts/env.sh
python3 features/fixtures/make_fixtures.py        # libri di prova generati (nessun libro protetto da copyright)
python3 features/fixtures/make_fixtures_t3.py
python3 features/fixtures/make_fixtures_ui.py
(cd web && npm install)

cd android && ./gradlew :app:assembleDebug       # costruisce anche il lettore web (npm run build:all)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Server di prova sul computer, con dati demo (usato dai test web):

```bash
scripts/demo-server.sh        # http://127.0.0.1:18080, codice 482913
```

## Test

```bash
scripts/check.sh --no-ui   # web, Kotlin, traduzioni e coerenza dei temi
scripts/check.sh           # come sopra, più le schermate dell'app su emulatore
```

Con **più dispositivi collegati** i test su dispositivo girano su tutti e **cancellano i dati dell'app** su
ciascuno: esporta `ANDROID_SERIAL=emulator-5554` (o il tuo emulatore) prima di lanciarli.

| Livello | Cosa verifica | Comando |
| --- | --- | --- |
| `@domain` | regole di dominio (Cucumber-JVM, in memoria) | `./gradlew :core:test` |
| `@server` | API, accessi, eventi, sincronizzazione (Ktor in processo) | `./gradlew :server:test` |
| `@web` | lettore e pagine nel browser (Playwright) | `cd web && npm run test:bdd`, `test:t3` … `test:t5` |
| `@ui` | schermate dell'app su emulatore (Compose test) | `./gradlew :app:connectedDebugAndroidTest` |

### Integrazione continua

`.github/workflows/ci.yml` lancia su GitHub gli stessi controlli di `scripts/check.sh`, in tre job: **web** (lint, test
unitari, traduzioni, temi, test del browser contro il server demo) e **kotlin** (`./gradlew check` e APK di debug) a
ogni push e pull request; **emulator** (test delle schermate) solo su `main`, ogni notte e a richiesta, perché è lento.

### Release

Un tag che inizia con `v` (per esempio `git tag -a v1.0.1 -m "Leggio 1.0.1" && git push origin v1.0.1`) lancia
`.github/workflows/release.yml`: costruisce l'APK con la versione del tag e pubblica una release con `leggio-<tag>.apk` e
la sua somma SHA-256. Un tag con un trattino (`v1.1.0-rc1`) è una pre-release. Per un tag già esistente: Actions → Release →
Run workflow. L'APK è firmato con la chiave di debug: va bene per installarlo a mano, non per Play Store.

## Sicurezza in breve

- Il server è raggiungibile solo dalla rete locale ed è acceso solo quando lo avvii; si spegne da solo dopo un periodo
  di inattività.
- Si entra con un codice di 6 cifre che cambia a ogni avvio, e ogni nuovo dispositivo va approvato sul telefono.
  Del segreto del dispositivo si conserva solo l'impronta SHA-256; il cookie di sessione è `HttpOnly` e `SameSite=Strict`.
- Una sola tabella di autorizzazioni, con rifiuto di default, decide chi può fare cosa; gli ospiti non possono né
  approvare né promuovere nessuno via rete (solo dal telefono).
- Nei libri gli script e le risorse remote sono bloccati da una Content Security Policy.
- Limiti noti, accettati: la rete locale è in chiaro (HTTP), senza TLS; vedi `DESIGN.md`, «Limiti noti».

## Limiti noti

- Il tipo di servizio in primo piano (`specialUse`) e il riconoscimento dell'indirizzo hotspot sono scelti dalla
  documentazione Android e vanno confermati su telefoni veri.
- Esistono solo italiano e inglese; altre lingue ricadono sull'inglese.

## Licenza

Nessuna licenza è stata ancora scelta: finché non ne aggiungi una (per esempio un file `LICENSE`), tutti i diritti
restano riservati all'autore. Le librerie incluse (foliate-js, pdf.js) hanno le proprie licenze, nelle rispettive
cartelle sotto `web/reader/vendor/`.
