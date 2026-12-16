# Leggio – Documento di progetto

Versione approvata il 14 dicembre 2026. Fonte modificabile: il documento Claude "Leggio – Documento di progetto". Le modifiche ai contratti richiedono l'approvazione dell'admin.

## Panoramica

Leggio è un'app Android per leggere libri EPUB e PDF sul telefono. Con un tocco il telefono diventa anche un server sulla rete locale: dal browser del PC (Wi-Fi di casa o hotspot del telefono) si leggono gli stessi libri, con posizione e annotazioni sincronizzate.

- **Per chi:** il proprietario del telefono, più gli ospiti che lui approva (amici, famiglia), che leggono solo gli scaffali condivisi con loro.
- **Stato:** specifica. Lo sviluppo avviene in un repository git locale; pubblicazione, licenza e distribuzione si decidono dopo la v1.
- **Piattaforma:** Android 8.0 o superiore, interfaccia in italiano e inglese. Sul PC basta un browser moderno, senza installare nulla.
- **Principio guida:** il telefono è l'unica fonte dei dati. Il browser legge e scrive attraverso il server; a server spento, i dati esistono solo sul telefono.

### Glossario

| Termine | Significato |
| --- | --- |
| Proprietario | L'admin: chi possiede il telefono, con tutte le funzioni. Ha un solo profilo, "Io", condiviso tra il telefono e i browser approvati come proprietario. |
| Ospite | L'utente base: persona con un profilo proprio, approvata dal proprietario. Legge e annota gli scaffali condivisi con lei; non elimina libri e non gestisce nulla. |
| Dispositivo | Un browser, o il telefono stesso, riconosciuto dal server. Appartiene a un profilo. |
| Host | Il lato che fornisce i dati al lettore web: l'app Android (dentro la WebView) oppure il server HTTP (nel browser). |
| Locator | La descrizione di un punto preciso di un libro: posizione di lettura, inizio e fine di un'evidenziazione. |
| Scaffale | Raccolta di libri creata dal proprietario. È l'unità di condivisione con gli ospiti. |
| Tappa | Blocco di sviluppo autonomo (T1–T5) che un agente AI può completare da solo. |

## Decisioni prese

Le 47 decisioni del grilling del 14 dicembre 2026 fissano il perimetro della v1. Cambiarne una richiede l'approvazione del proprietario e l'aggiornamento di questo documento.

| Area | Decisione | Rif. |
| --- | --- | --- |
| Contesto | Uso personale; repository git locale. Pubblicazione, licenza e distribuzione dopo la v1. | Q1, Q27 |
| Tecnologia | Kotlin + Jetpack Compose per l'app; Ktor come server integrato. | Q2 |
| Tecnologia | Un solo lettore web (foliate-js per EPUB, pdf.js per PDF), usato nell'app in WebView e nel browser del PC. | Q11 |
| Tecnologia | Android 8.0 o superiore; interfaccia in italiano e inglese. | Q26 |
| Libreria | I libri sono importati come copia nella memoria privata dell'app, anche tramite "Apri con / Condividi". I doppioni sono riconosciuti dall'impronta del file. | Q3, Q12 |
| Libreria | Formati della v1: solo EPUB e PDF. | Q4 |
| Libreria | Copertine, ricerca, ordinamento, scaffali (un libro in più scaffali), filtri In lettura / Da leggere / Finiti, metadati modificabili. | Q16 |
| Libreria | Lo stato Da leggere / In lettura / Finito è per profilo: diventa In lettura all'apertura, Finito oltre il 99%, e si può sempre cambiare a mano. | Q46 |
| Libreria | Cancellare un libro elimina tutte le sue annotazioni, anche degli ospiti, dopo un avviso con i conteggi e il pulsante "Esporta annotazioni prima". | Q32 |
| Libreria | Backup e ripristino in un unico .zip, con promemoria opzionale. | Q24 |
| Lettura | Funzioni v1: evidenziazioni in 5 colori con nome, note a margine, segnalibri, pannello annotazioni, esportazione Markdown, indice e avanzamento, ricerca nel testo, impostazioni di lettura. | Q13 |
| Lettura | Dopo la v1: dizionario, lettura ad alta voce, statistiche. | Q13 |
| Lettura | Negli EPUB la posizione si indica con percentuale e capitolo; nei PDF con il numero di pagina. | Q43 |
| Lettura | Impostazioni di lettura salvate per dispositivo; nomi dei colori salvati per profilo. | Q45 |
| Browser | Il PC visualizza il libro da sé; c'è anche il pulsante "Scarica". | Q5 |
| Browser | Dal browser il proprietario fa tutto ciò che fa sul telefono, compresi gestione della libreria, cancellazione dei libri, ospiti, backup e impostazioni. Restano solo sul telefono l'approvazione dei dispositivi nuovi e la promozione a proprietario. | Q7, Q17, Q42 |
| Browser | Grafica coerente con l'app, impaginazione per schermo grande, scorciatoie da tastiera. | Q29 |
| Browser | I libri caricati entrano in libreria, compaiono nel filtro "Caricati dal PC", con scaffale scelto al caricamento; i doppioni vengono saltati. | Q33 |
| Server | Accensione manuale, notifica fissa con Stop, spegnimento dopo 30 minuti di inattività con preavviso di 2 minuti; leggere dal browser conta come attività. | Q9, Q22 |
| Server | Indirizzo + QR code, aggiornati al cambio di rete. | Q10 |
| Server | HTTP in rete locale; per i font offuscati degli EPUB si usa una funzione SHA-1 sostitutiva. | Q25 |
| Server | Caricamenti fino a 300 MB, PDF aperti in modo progressivo, massimo 5 dispositivi collegati; tutto regolabile. | Q30 |
| Server | Porta 8080, modificabile nelle impostazioni del server. | Q47 |
| Server | Wi-Fi e processore tenuti attivi; esclusione dall'ottimizzazione batteria spiegata al primo avvio. | Q31 |
| Accessi | Codice a 6 cifre generato a ogni accensione, da inserire anche sui dispositivi già approvati. Dopo 5 codici sbagliati, l'indirizzo è bloccato per 5 minuti. | Q8, Q19, Q47 |
| Accessi | Un dispositivo nuovo inserisce codice + nome e va approvato sul telefono come proprietario o come ospite; la richiesta scade dopo 2 minuti. Un dispositivo già approvato entra con il solo codice. | Q14, Q18, Q28, Q47 |
| Accessi | Telefono e browser del proprietario condividono il profilo "Io": stessa posizione, stesse note. | Q44 |
| Ospiti | Leggono e annotano per conto proprio; non scaricano e non caricano; permessi regolabili per singolo ospite. | Q15 |
| Ospiti | Vedono solo gli scaffali condivisi con loro, scelti per singolo ospite. | Q20 |
| Ospiti | Ognuno vede solo le proprie note. Il proprietario può attivare per libro "mostra le note di…", in sola lettura. | Q21 |
| Sincronizzazione | Posizione di lettura condivisa tra telefono e browser. | Q6 |
| Sincronizzazione | Evidenziazioni e note in tempo reale; la posizione viene proposta con "vai lì?", senza salti automatici. | Q23 |
| Sincronizzazione | Coda offline nel browser; in caso di conflitto vince la modifica più recente. | Q22 |

## Architettura e componenti

Tutto vive sul telefono: database, file, logica e server. Il browser del PC non conserva nulla di suo, a parte la coda offline, e usa lo stesso lettore web dell'app.

```mermaid
flowchart LR
  subgraph Telefono["Telefono Android · app Leggio"]
    UI["Interfaccia Compose<br/>libreria, impostazioni, approvazioni, backup"]
    RA["Lettore web (WebView)<br/>foliate-js + pdf.js · AndroidHost"]
    DOM["Dominio · Kotlin puro<br/>import, libreria, permessi, sincronizzazione, backup"]
    DB[("Database Room + file<br/>unica fonte dei dati")]
    SRV["Server Ktor<br/>servizio in primo piano · API HTTP + WebSocket"]
    UI --> DOM
    RA --> DOM
    SRV --> DOM
    DOM --> DB
  end
  subgraph PC["PC o tablet · browser"]
    LIB["Libreria web<br/>griglia e caricamento"]
    RW["Lettore web<br/>stesso codice dell'app · HttpHost"]
  end
  LIB -- "HTTP + WS, rete locale" --> SRV
  RW -- "HTTP + WS, rete locale" --> SRV
```

L'interfaccia Compose, il lettore nella WebView e il server passano tutti dal dominio, che è l'unico a leggere e scrivere il database. Il lettore web è identico nei due posti: cambia solo l'host con cui parla.

| Componente | Cartella | Tecnologia | Responsabilità |
| --- | --- | --- | --- |
| App Android | `android/app` | Kotlin, Jetpack Compose, Material 3 | Schermate (libreria, scaffali, impostazioni, server, dispositivi, ospiti, backup), servizio in primo piano, WebView del lettore con il lato Kotlin di `AndroidHost`. |
| Dominio | `android/core` | Kotlin puro | Import e doppioni, metadati, libreria, scaffali, permessi, regole di sincronizzazione, esportazione Markdown, backup. Usa solo interfacce di archiviazione. |
| Dati | `android/data` | Room, file system | Implementa le interfacce di archiviazione del dominio con lo schema dei Contratti. |
| Server | `android/server` | Ktor (Kotlin puro) | API, WebSocket, codice, sessioni, approvazioni, limiti. Sul telefono gira nel servizio; sul PC gira nei test con un'archiviazione in memoria. |
| Lettore web | `web/reader` | TypeScript, Vite, foliate-js, pdf.js | Lettura, annotazioni, ricerca, impostazioni. Parla solo con l'interfaccia `Host` (`AndroidHost` o `HttpHost`). |
| Libreria web | `web/library` | TypeScript, Vite | Pagine solo del browser: ingresso con codice, libreria, caricamento. |

Il pacchetto web viene compilato da Vite e copiato negli asset dell'app da un'attività Gradle. La WebView lo carica da lì; il server lo serve al browser dagli stessi asset.

```text
leggio/
├── DESIGN.md            questo documento
├── features/            T1/ … T5/, file .feature
├── android/
│   ├── app/
│   ├── core/
│   ├── data/
│   └── server/
└── web/
    ├── reader/
    ├── library/
    └── tests/           playwright-bdd
```

## Funzionalità della v1

La v1 copre sei aree. Tra parentesi la tappa che la realizza (vedi "Tappe di sviluppo").

### Libreria (T1)

- Import da selettore file (anche più file insieme) e da "Apri con / Condividi" di altre app. Il file viene copiato nella memoria privata.
- Doppioni riconosciuti con l'impronta SHA-256 del file: il secondo import viene saltato con un messaggio.
- Estrazione di titolo, autore e copertina. EPUB: dai metadati del pacchetto. PDF: dai metadati del documento e, per la copertina, dalla prima pagina. Se mancano, il titolo è il nome del file.
- Griglia di copertine con titolo, autore e barra di avanzamento.
- Ricerca per titolo e autore; ordinamento per ultimo letto, titolo, autore, data di aggiunta.
- Scaffali creati dal proprietario; un libro può stare in più scaffali.
- Filtri rapidi: In lettura, Da leggere, Finiti, Caricati dal PC.
- Modifica manuale di titolo, autore e copertina.
- Cancellazione con conferma (in T2 si aggiungono i conteggi delle annotazioni).

### Lettura (T1 la base, T2 il resto)

- Lettore EPUB e PDF nella WebView, con posizione salvata e ripresa (T1).
- Evidenziazioni in 5 colori; toccandole si cambia colore o si eliminano (T2).
- Un nome per ogni colore, per esempio giallo = importante (T2).
- Note a margine attaccate a un'evidenziazione, segnalate da un'icona a lato del testo (T2).
- Segnalibri su un punto preciso (T2).
- Pannello annotazioni per libro: elenco filtrabile per colore e tipo; toccando una voce si salta al punto (T2).
- Esportazione delle annotazioni in Markdown, con citazione, nota, capitolo e pagina o percentuale (T2).
- Indice navigabile; avanzamento in percentuale e tempo stimato alla fine del capitolo (T2).
- Ricerca nel testo del libro (T2).
- Impostazioni: tema chiaro, scuro o seppia; carattere, dimensione, interlinea, margini; scorrimento a pagine o continuo. Per i PDF: zoom e ritaglio dei margini bianchi (T2).
- Sui PDF senza testo (scansioni) evidenziazioni e note non sono disponibili, e l'app lo spiega.

### Server e lettura dal browser (T3)

- Pulsante "Avvia server" nell'app. Mostra indirizzo, QR code e codice a 6 cifre; indirizzo e QR si aggiornano quando cambia la rete.
- Notifica fissa "Server attivo" con pulsante Stop e tempo di accensione.
- Nel browser: libreria a griglia larga, lettore a tutto schermo con pannello annotazioni laterale.
- Gestione completa dal browser per il proprietario: scaffali, metadati e copertine, cancellazione dei libri (con lo stesso avviso del telefono), ospiti e permessi, impostazioni del server, backup e ripristino, spegnimento del server. Fa eccezione solo l'approvazione dei dispositivi.
- Scorciatoie: frecce per cambiare pagina, `1`–`5` per evidenziare la selezione nel colore corrispondente, `N` nota, `B` segnalibro, `Ctrl+F` ricerca nel libro.
- Pulsante "Scarica" e caricamento per trascinamento, con scaffale di destinazione.
- Funziona anche dal browser di un tablet o di un altro telefono.
- Limiti predefiniti, regolabili: 300 MB per file caricato, 5 dispositivi collegati.

### Accessi e ospiti (T3 il proprietario, T4 gli ospiti)

- Ingresso con codice + nome; richiesta di approvazione sul telefono con le scelte Ospite, Proprietario o Rifiuta (T3).
- Elenco dei dispositivi, sul telefono e nel browser del proprietario: chi è collegato, ruolo, ultimo accesso; revoca e passaggio a ospite (T3 per il proprietario, T4 per gli ospiti). Approvare un dispositivo nuovo o promuoverlo a proprietario si fa solo sul telefono.
- Profili ospite con posizione e annotazioni separate (T4).
- Permessi per ospite: scaricare e caricare, spenti di base (T4).
- Scaffali visibili scelti per singolo ospite; di base nessuno (T4).
- Livello "mostra le note di…" per libro, in sola lettura e con colori attenuati, visibile solo al proprietario (T4).

### Sincronizzazione (T3 la base, T5 l'offline)

- Evidenziazioni e note compaiono subito su tutti i dispositivi dello stesso profilo che hanno il libro aperto (T3).
- Quando un altro dispositivo dello stesso profilo avanza, compare "Sei arrivato al 42% (cap. 7) sul PC – vai lì?" (per i PDF: il numero di pagina) (T3).
- Coda offline nel browser: con il server irraggiungibile, le modifiche restano nel browser e partono al ritorno; in caso di conflitto vince la più recente (T5).

### Robustezza (T5)

- Spegnimento automatico dopo 30 minuti di inattività, con avviso nella notifica 2 minuti prima; la lettura dal browser conta come attività.
- Backup e ripristino in un unico .zip (libri, posizioni, annotazioni, scaffali, profili, dispositivi); promemoria opzionale dopo 30 giorni.
- Spiegazione al primo avvio e richiesta di esclusione dall'ottimizzazione batteria.
- Traduzione inglese completa (i testi sono nelle risorse fin dalla T1).

## Contratti

I contratti sono le interfacce tra i pezzi: database, formato del locator, API del server, eventi in tempo reale, messaggi tra lettore e host. Sono fissati qui una volta sola, così ogni tappa sa cosa trova e cosa deve lasciare.

- Un agente non modifica un contratto di sua iniziativa: propone la modifica e aspetta l'approvazione del proprietario.
- Fino al rilascio della v1 lo schema del database si cambia senza migrazioni (si ricrea il database). Dopo la v1 ogni modifica richiede una migrazione.
- Tutti gli orari sono millisecondi dall'epoca Unix, in UTC. Tutti gli identificativi sono UUID in testo, tranne il profilo `owner` e il dispositivo `local` (il telefono).

### Modello dati (Room / SQLite)

Lo schema completo viene creato già nella T1, anche le tabelle usate solo dalle tappe successive.

| Tabella | Colonne | Note |
| --- | --- | --- |
| `profile` | `id` PK, `name`, `role` (owner · guest), `can_download`, `can_upload`, `created_at` | Il profilo `owner` ("Io") esiste sempre. Permessi a 0 di base per gli ospiti. |
| `device` | `id` PK, `profile_id` FK, `label`, `secret_hash`, `status` (pending · approved · revoked), `settings_json`, `created_at`, `approved_at`, `last_seen_at` | `label` è tipo "Chrome su Windows". Il telefono è il dispositivo `local`. `settings_json` = impostazioni di lettura del dispositivo. |
| `book` | `id` PK, `sha256` UNIQUE, `format` (epub · pdf), `title`, `author`, `cover_path`, `file_path`, `size_bytes`, `has_text` (solo PDF), `source` (import · share · upload), `added_by_profile_id`, `added_at` | `sha256` blocca i doppioni. `has_text` = 0 per i PDF scansionati. |
| `shelf` | `id` PK, `name` UNIQUE, `sort_order`, `created_at` | Creati solo dal proprietario. |
| `book_shelf` | `book_id`, `shelf_id` (PK composta) | Un libro può stare in più scaffali. |
| `guest_shelf_access` | `profile_id`, `shelf_id` (PK composta) | Scaffali visibili a ogni ospite. Nessuna riga = l'ospite non vede nulla. |
| `reading_state` | `profile_id`, `book_id` (PK composta), `locator_json`, `progression` (0–1), `status` (to\_read · reading · finished), `last_opened_at`, `updated_at`, `updated_by_device_id` | Una posizione per profilo e libro. |
| `annotation` | `id` PK, `book_id`, `profile_id`, `kind` (highlight · bookmark), `color` (1–5, solo highlight), `locator_json`, `quote`, `note`, `created_at`, `updated_at`, `deleted_at`, `updated_by_device_id` | Una nota a margine è il campo `note` di un'evidenziazione. La cancellazione imposta `deleted_at` (serve alla sincronizzazione). |
| `color_label` | `profile_id`, `color` (1–5) (PK composta), `name` | I colori sono fissi nel codice; il profilo sceglie solo i nomi. |
| `owner_overlay` | `book_id`, `guest_profile_id` (PK composta) | Le righe presenti attivano "mostra le note di…" per quel libro. |
| `setting` | `key` PK, `value` | Predefiniti: `server.port`=8080, `server.idle_timeout_min`=30, `server.max_clients`=5, `server.max_upload_mb`=300, `backup.reminder_days`=30, `backup.last_at`. |

I file stanno in `filesDir/books/<id>.<epub|pdf>`, le copertine in `filesDir/covers/<id>.jpg`.

### Formato del locator

Un locator descrive una posizione (`position`) o un tratto di testo (`range`). Il lettore web è l'unico a crearlo e a interpretarlo: app e server lo salvano così com'è.

```json
{
  "v": 1,
  "kind": "range",
  "epub": { "cfi": "epubcfi(/6/14!/4/2,/1:0,/1:25)" },
  "pdf": null,
  "progression": 0.42,
  "chapter": "Capitolo 7",
  "quote": { "exact": "il testo evidenziato", "prefix": "32 caratteri prima", "suffix": "32 caratteri dopo" }
}
```

- Esattamente uno tra `epub` e `pdf` è valorizzato. Per i PDF: `{ "page": 12, "start": 340, "end": 402 }`, con pagina da 1 e posizioni dei caratteri nel testo della pagina estratto da pdf.js; `start` ed `end` solo per i `range`.
- `quote` è obbligatorio per i `range` (`exact` al massimo 1000 caratteri) e facoltativo per le `position`.
- Per ritrovare un'evidenziazione il lettore prova prima CFI o posizione; se il testo lì non corrisponde a `quote.exact`, lo cerca nel capitolo o nella pagina. Se non lo trova, l'annotazione resta nel pannello come "posizione non trovata".

### API HTTP del server

Indirizzo base `/api/v1`, JSON in UTF-8. Dopo l'ingresso la sessione viaggia nel cookie `leggio_session` (HttpOnly, SameSite=Strict). Gli errori hanno la forma `{ "error": { "code": "forbidden", "message": "…" } }`. Ogni richiesta di un ospite è filtrata sui suoi scaffali e permessi.

| Metodo e percorso | Chi | Cosa fa |
| --- | --- | --- |
| `POST /auth/join` | chiunque | Corpo: `code`, `label`, e `deviceId` + `deviceSecret` se già noti, oppure `name` se nuovo. Risposte: 200 sessione aperta · 202 `requestId`, `deviceId`, `deviceSecret` (in attesa di approvazione) · 401 `wrong_code` · 403 `revoked` · 429 `too_many_attempts`. |
| `GET /auth/requests/{id}` | dispositivo in attesa | Stato della richiesta: pending, approved (apre la sessione) o rejected. |
| `POST /auth/logout` | tutti | Chiude la sessione. |
| `GET /me` | tutti | Profilo, ruolo, permessi, dispositivo. |
| `GET /books` | tutti | Libreria con l'avanzamento del profilo. Filtri `q`, `shelf`, `status`, `source`, `sort`. |
| `GET /books/{id}` | tutti | Metadati del libro. |
| `GET /books/{id}/cover` | tutti | Copertina (JPEG). |
| `GET /books/{id}/file` | tutti | File del libro, con richieste parziali (Range). `?download=1` lo invia come allegato e richiede il proprietario o il permesso di scaricare. |
| `POST /books` | proprietario o permesso upload | Caricamento multipart: `file` e `shelfId` facoltativo. 201 creato · 409 `duplicate` con `existingBookId` · 413 `too_large` · 415 `unsupported_format`. |
| `PATCH /books/{id}` | proprietario | Titolo, autore e scaffali del libro. |
| `PUT /books/{id}/cover` | proprietario | Sostituisce la copertina con un'immagine caricata. |
| `GET /books/{id}/deletion-impact` | proprietario | Quante evidenziazioni e note la cancellazione eliminerebbe, divise per profilo. |
| `DELETE /books/{id}` | proprietario | Cancella libro, file e annotazioni di tutti i profili. |
| `GET /shelves` | tutti | Scaffali visibili al profilo. |
| `POST /shelves` · `PATCH` / `DELETE /shelves/{id}` | proprietario | Crea, rinomina, riordina, elimina scaffali. Eliminare uno scaffale non cancella i libri. |
| `GET` / `PUT /books/{id}/state` | tutti | Posizione e stato di lettura del profilo. |
| `GET /books/{id}/annotations` | tutti | Annotazioni del profilo. Per il proprietario, anche quelle degli ospiti attivati in `owner_overlay`, con `readOnly: true`. |
| `POST /annotations` · `PATCH` / `DELETE /annotations/{id}` | tutti, solo sulle proprie | Crea, modifica, cancella (cancellazione logica). |
| `POST /sync` | tutti | Invia la coda offline: `ops` con `opId`, `type` (annotation.upsert · annotation.delete · state.put), `payload`, `clientUpdatedAt`, più `clientTime` opzionale (orologio del browser all'invio: il server ne ricava lo scarto d'orologio prima di applicare le operazioni). Al massimo 500 operazioni; corpi troppo grandi: 413 `payload_too_large`. Risponde con l'esito di ogni operazione. |
| `GET /books/{id}/annotations/export.md` | tutti | Annotazioni del profilo in Markdown. |
| `GET` / `PUT /settings/reader` | tutti | Impostazioni di lettura del dispositivo. |
| `GET` / `PUT /color-labels` | tutti | Nomi dei colori del profilo. |
| `GET` / `PUT /books/{id}/overlays` | proprietario | Ospiti di cui mostrare le note su quel libro. |
| `GET /profiles` · `PATCH /profiles/{id}` | proprietario | Elenco degli ospiti; nome e permessi (scaricare, caricare). Con DELETE /profiles/{id} si elimina un ospite insieme a dispositivi, posizioni e annotazioni. |
| `PUT /profiles/{id}/shelves` | proprietario | Scaffali visibili a un ospite. |
| `GET /devices` | proprietario | Dispositivi con profilo, ruolo, stato, ultimo accesso. |
| `POST /devices/{id}/revoke` · `POST /devices/{id}/demote` | proprietario | Revoca un dispositivo; oppure lo passa da proprietario a ospite, creando un profilo ospite. Non esiste un'API per approvare o promuovere a proprietario: si fa solo sul telefono. |
| `GET` / `PUT /settings/server` | proprietario | Porta, inattività, limiti, promemoria del backup. Una porta nuova vale dal riavvio successivo. |
| `POST /server/stop` | proprietario | Spegne il server, dopo aver inviato `server.stopping`. |
| `GET /backup` | proprietario | Scarica il backup .zip. |
| `POST /backup/restore` | proprietario | Carica un backup .zip; dopo la conferma sostituisce tutti i dati e il server si riavvia. |

### Eventi in tempo reale (WebSocket `/api/v1/events`)

Ogni dispositivo riceve solo gli eventi del proprio profilo, più quelli degli ospiti che il proprietario ha attivato in sovrapposizione.

| Evento | Direzione | Contenuto |
| --- | --- | --- |
| `annotation.changed` | server → browser | L'annotazione completa. |
| `annotation.deleted` | server → browser | `id`, `bookId`. |
| `state.changed` | server → browser | `bookId`, `locator`, `progression`, `deviceLabel`. Il lettore mostra "vai lì?". |
| `library.changed` | server → browser | Libri o scaffali visibili cambiati. |
| `server.stopping` | server → browser | `inSeconds`, `reason` (stop · idle). |
| `session.revoked` | server → browser | Il dispositivo è stato revocato. |
| `heartbeat` | browser → server | Ogni 30 secondi, con `bookId` se un libro è aperto. Conta come attività. |

### Interfaccia tra lettore web e host

Il lettore web parla solo con un oggetto `Host`. Ne esistono due implementazioni con lo stesso comportamento: `AndroidHost` (nell'app, via `WebMessagePort`) e `HttpHost` (nel browser, via API ed eventi). I contenuti dei messaggi sono gli stessi JSON delle API.

| Messaggio | Equivalente HTTP |
| --- | --- |
| `book.get` | `GET /books/{id}` + indirizzo del file |
| `state.get` · `state.save` | `GET` / `PUT /books/{id}/state` |
| `annotation.list` · `annotation.upsert` · `annotation.delete` | `GET /books/{id}/annotations` · `POST`/`PATCH` · `DELETE /annotations/{id}` |
| `settings.get` · `settings.save` | `GET` / `PUT /settings/reader` |
| `colors.get` | `GET /color-labels` |
| evento `connection` | `{ "online": true }` o `false`; solo `HttpHost` lo emette |

Ogni richiesta è `{ "id": "…", "type": "state.save", "payload": {…} }`; ogni risposta è `{ "id": "…", "ok": true, "payload": {…} }` oppure `{ "id": "…", "ok": false, "error": {…} }`. Gli eventi arrivano come `{ "type": "event", "name": "annotation.changed", "payload": {…} }`.

## Sicurezza e accessi

Per entrare servono sempre due cose: il codice del momento, che dimostra che sei vicino al telefono adesso, e un dispositivo approvato almeno una volta dal proprietario.

### Codice, dispositivi e sessioni

- **Codice:** 6 cifre casuali (generatore sicuro), nuovo a ogni accensione del server e valido finché resta acceso. Dopo 5 tentativi sbagliati dallo stesso indirizzo IP, quell'indirizzo resta bloccato per 5 minuti.
- **Identità del dispositivo:** alla prima richiesta il server genera `deviceId` e `deviceSecret` (32 byte casuali). Il browser li conserva; il telefono salva solo l'impronta SHA-256 del secret.
- **Sessione:** dopo l'ingresso il cookie porta un token casuale. Tutte le sessioni scadono quando il server si spegne.
- **Revoca:** chiude subito la sessione e invia `session.revoked`. Un dispositivo revocato, se riprova, è trattato come nuovo e va riapprovato.

### Come si entra

1. Il browser apre l'indirizzo, o inquadra il QR, e chiede il codice.
2. Dispositivo già approvato: invia codice, `deviceId` e `deviceSecret`. Se tutto torna, entra con nome, ruolo, posizioni e note di prima.
3. Dispositivo nuovo: invia codice e nome. Sul telefono compaiono una notifica e la richiesta "Nuovo dispositivo: *Marco – Chrome su Windows* (192.168.1.40)", con le scelte **Ospite**, **Proprietario**, **Rifiuta**.
4. Il browser aspetta la risposta controllando ogni 2 secondi. Una richiesta senza risposta scade dopo 2 minuti.
5. Se approvato come ospite, viene creato un profilo ospite con il nome indicato. Se approvato come proprietario, il dispositivo si aggancia al profilo "Io".

### Chi può fare cosa

Ci sono due livelli. L'admin (il proprietario) ha tutte le funzioni sul telefono e, dal browser, tutte tranne l'approvazione dei dispositivi. L'utente base (ospite) ha solo le funzioni di lettura: non elimina libri, scaffali o altri contenuti e non gestisce nulla. Può solo modificare o cancellare le proprie evidenziazioni e note.

| Azione | Admin sul telefono | Admin dal browser | Utente base (ospite) |
| --- | --- | --- | --- |
| Leggere i libri | tutti | tutti | solo i suoi scaffali |
| Annotare (evidenziazioni, note, segnalibri) | sì | sì | sì, le proprie |
| Scaricare il file | — | sì | solo con permesso |
| Caricare libri | import | sì | solo con permesso |
| "Mostra le note di…" | sì | sì | no |
| Scaffali, metadati, copertine, cancellazione libri | sì | sì | no |
| Permessi e scaffali degli ospiti | sì | sì | no |
| Revocare un dispositivo, passarlo a ospite | sì | sì | no |
| Approvare un dispositivo nuovo, promuoverlo a proprietario | sì | no | no |
| Backup, ripristino, impostazioni e spegnimento del server | sì | sì | no |

### Limiti noti, accettati per la v1

- **Traffico non cifrato:** il server usa HTTP. Sulla rete di casa o sul proprio hotspot il rischio è basso; HTTPS è tra le idee future.
- **"Non scaricare" vale solo nell'interfaccia:** per mostrare il libro, il browser dell'ospite riceve comunque il file. Un ospite esperto può salvarlo dagli strumenti del browser. Approva solo persone di fiducia.
- **Script dentro gli EPUB:** un EPUB può contenere codice JavaScript. Il lettore applica una Content Security Policy che blocca ogni script tranne il proprio, come raccomanda [foliate-js](https://github.com/johnfactotum/foliate-js).

## Rischi e verifiche

Nove punti tecnici vanno verificati all'inizio della tappa indicata, prima di scrivere il resto del codice. Se una verifica fallisce, l'agente si ferma e propone un'alternativa.

| Punto | Rischio | Cosa fare | Tappa |
| --- | --- | --- | --- |
| PDF nel lettore web | Il supporto PDF di foliate-js è sperimentale. | I PDF usano pdf.js direttamente, dietro un'interfaccia comune del lettore. | T1 |
| PDF grandi nella WebView | Un file da centinaia di MB caricato tutto in memoria rallenta o blocca l'app. | Servire il file alla WebView con richieste parziali e verificare che pdf.js carichi solo le pagine necessarie. | T1 |
| Test Compose in Gherkin | Il collegamento tra Cucumber e i test sull'emulatore potrebbe essere scomodo. | Se lo è, gli scenari `@ui` restano la specifica e i test Compose portano lo stesso nome dello scenario. | T1 |
| Evidenziazioni che "scivolano" | Lo stesso CFI può essere interpretato in modo diverso. | Un solo motore ovunque, più la citazione del testo per ritrovare il punto. | T2 |
| Servizio in primo piano | Le versioni recenti di Android richiedono un tipo di servizio dichiarato e ne limitano alcuni. | Verificare il tipo adatto a un server locale e il comportamento su Android 14 e successivi. | T3 |
| Indirizzo in hotspot | L'indirizzo del telefono in hotspot cambia da marca a marca. | Elencare tutte le interfacce di rete attive e mostrare ogni indirizzo valido. | T3 |
| Font offuscati degli EPUB | In HTTP manca la funzione SHA-1 del browser. | Funzione SHA-1 sostitutiva nel lettore. Nell'app la WebView usa un'origine HTTPS locale, quindi il problema non si pone. | T3 |
| Orologi diversi | Se l'ora del PC è sbagliata, "vince la modifica più recente" sceglie male. | Il browser invia la sua ora a ogni heartbeat; il server calcola lo scarto e corregge gli orari della coda offline. | T5 |
| Chiusura delle app in background | Alcune marche chiudono il server anche con la notifica attiva. | Esclusione dall'ottimizzazione batteria e prova su un telefono reale di una di quelle marche. | T5 |

Prima di una eventuale pubblicazione vanno controllate le licenze di foliate-js, pdf.js e Ktor rispetto a quella scelta per Leggio.

## Idee per il futuro

Nessuna di queste entra nella v1. Ognuna, prima di essere costruita, passa per una user story approvata.

- **Lettura:** dizionario e traduzione della parola selezionata; lettura ad alta voce con la frase evidenziata; statistiche di lettura; evidenziazione a riquadro sui PDF scansionati.
- **Formati:** MOBI, AZW3, FB2, CBZ, TXT (foliate-js li supporta già in parte).
- **Rete:** HTTPS; nome fisso `leggio.local`; catalogo OPDS per altre app di lettura.
- **Distribuzione:** scelta della licenza, Release su GitHub, F-Droid, Play Store; controllo aggiornamenti nell'app.
- **Altre piattaforme:** sincronizzazione tra due telefoni, versione iOS.
