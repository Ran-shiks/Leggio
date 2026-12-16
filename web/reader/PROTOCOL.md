# AndroidHost protocol (reader <-> Kotlin)

Implemented in `src/host/AndroidHost.ts`. The reader picks `AndroidHost` when `window.AndroidBridge` exists
(and the URL has no `host=test`). The URL is `.../?book=<bookId>`.

## Kotlin side

1. Register a JavaScript interface named `AndroidBridge` with `webView.addJavascriptInterface(obj, "AndroidBridge")`
   **before loading the page**. It needs one method:
   `@JavascriptInterface fun postMessage(json: String)`.
2. The reader calls `AndroidBridge.postMessage(json)` for every request. The call runs on a WebView binder thread:
   do the work off the main thread and answer asynchronously.
3. Answer by running on the main thread
   `webView.evaluateJavascript("window.__leggioAndroidReceive(" + JSONObject.quote(replyJson) + ")", null)`.
   The argument is a JS string literal that holds the reply JSON.

## Messages

Request (reader -> Kotlin), a JSON string:

```json
{ "id": 7, "type": "state.save", "payload": { ... } }
```

Reply (Kotlin -> reader), a JSON string. `id` is copied from the request:

```json
{ "id": 7, "ok": true,  "payload": { ... } }
{ "id": 7, "ok": false, "payload": { "message": "text for the log" } }
```

A request with no reply in 15 seconds fails inside the reader.

| type         | request payload                                               | reply payload                                                                                                                                       |
| ------------ | ------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------- |
| `book.get`   | `{ "bookId": "..." }`                                         | `BookInfo`: `{ "id", "format": "epub"\|"pdf", "title", "author", "fileUrl", "hasText": true\|false\|null }`                                         |
| `state.get`  | `{ "bookId": "..." }`                                         | `ReadingState` `{ "bookId", "locator": Locator\|null, "progression": 0-1, "status": "to_read"\|"reading"\|"finished" }`, or `null` if there is none |
| `state.save` | `{ "bookId": "...", "locator": Locator, "progression": 0-1 }` | `null` (any payload is ignored)                                                                                                                     |

`Locator` is the JSON of DESIGN.md "Formato del locator"; store `locator_json` exactly as received and give it
back unchanged. `state.save` arrives at every page turn and after every jump, plus once when the book is shown,
so debounce or write cheaply (one row per profile and book). `progression` is also `locator.progression`.

### Annotations, colours, settings (T2)

| type                | request payload                  | reply payload                                                               |
| ------------------- | -------------------------------- | --------------------------------------------------------------------------- |
| `annotation.list`   | `{ "bookId": "..." }`            | `Annotation[]` of the current profile for the book, not deleted (any order) |
| `annotation.upsert` | `{ "annotation": Annotation }`   | the stored `Annotation` (same JSON, `updatedAt` set by the host)            |
| `annotation.delete` | `{ "annotationId": "..." }`      | `null`; logical deletion (`deleted_at` set), unknown id is not an error     |
| `colors.get`        | `{}`                             | `{ "1": "Yellow", "2": "Green", "3": "Blue", "4": "Pink", "5": "Orange" }`  |
| `settings.get`      | `{}`                             | `ReaderSettings` of this device (`device.settings_json`), or `null`         |
| `settings.save`     | `{ "settings": ReaderSettings }` | `null`; always the FULL object, store it as `settings_json`                 |

`Annotation` JSON (camelCase, times in ms since the epoch):

```json
{ "id": "uuid", "bookId": "...", "kind": "highlight" | "bookmark", "color": 1-5 | null,
  "locator": Locator, "quote": "text" | null, "note": "text" | null,
  "createdAt": 0, "updatedAt": 0, "deletedAt": null }
```

- The reader generates the `id` (UUID v4) for new annotations, so `annotation.upsert` is "insert or replace by id".
  On insert keep `createdAt` as sent; on update keep the stored `createdAt`. The host sets `updatedAt` to now and
  `updated_by_device_id` to the phone. `locator` is stored as received (`locator_json`) and returned unchanged.
- The host files the row under the profile that is active in the app.
- A `highlight` has a `color` and a locator of kind `range`; a `bookmark` has `color: null`, `quote: null` and a
  locator of kind `position`. `note` is the margin note of a highlight.
- `colors.get` returns keys as strings (JSON); the host fills missing colours with the defaults.
- Deleting an already deleted or unknown annotation replies `ok: true`.

## Serving the book file

`fileUrl` must be an address the WebView can fetch **with HTTP Range requests** (`206`, `Accept-Ranges: bytes`,
`Content-Length`, `Content-Range`). With `WebViewAssetLoader` use a path handler that supports ranges, or the
local server. PDFs are read in 8 KiB range chunks: a 250 MB PDF costs a few MB. If the file is on another origin
than the reader page, that origin is added to the CSP `connect-src` automatically (and the response needs CORS
headers: `Access-Control-Allow-Origin`, `Access-Control-Expose-Headers: Content-Range, Accept-Ranges, Content-Length`,
and `Access-Control-Allow-Headers: Range`).

## Content Security Policy

Installed by the reader from `src/boot/csp.ts`: scripts only from the reader's own origin, no remote images,
fonts, styles or frames; connections only to the reader origin and the book file origin. Do not add a looser
policy on the Kotlin side.
