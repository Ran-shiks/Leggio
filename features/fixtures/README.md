# Test fixtures

All books are invented and generated; nothing is committed. Python 3 standard library only.

```text
python3 features/fixtures/make_fixtures.py            # writes features/fixtures/generated/
python3 features/fixtures/make_fixtures.py --large    # also large-900-pages.pdf (~250 MiB, ~1 s)
python3 features/fixtures/make_fixtures.py --check    # re-opens files and asserts the key facts
```

| File | Content | Used by |
| --- | --- | --- |
| `dracula.epub` | Title "Dracula", author "Bram Stoker", declared cover (`cover.jpg`, OPF `cover-image` + `<meta name="cover">`), 8 chapters "Chapter 1".."Chapter 8" (about 28 paragraphs each), nested TOC (Part One > Chapter 1-4, Part Two > Chapter 5-8, in nav and NCX). Chapter 3 contains "The castle is a veritable prison" (~18% of the book). T2 additions: chapter 2 contains "Listen to them, the children of the night" (~7%) and "I am the last of my race" (~11%), each exactly once. "veritable" occurs exactly once in the whole book (so "veritable prison" = 1 result; "VERITABLE" case-insensitive = 1); "spaceship" never occurs. Chapter 7 is the longest (40 paragraphs, about 10 min of reading); chapters 1-6 are short (6 paragraphs). The nested TOC "Part One" > "Chapter 1".."Chapter 4" also serves US-2.07 (tree with "Chapter 1" and "Chapter 2" inside "Part One"). | US-1.01, 1.02 (title, cover), 1.08, 1.09, 1.11; US-2.01-2.05, 2.07-2.09, 2.11 |
| `emma.epub` | "Emma" by "Jane Austen", 3 chapters, cover | US-1.01 (several files), US-1.09 |
| `multi-author.epub` | Two `dc:creator`: "Terry Pratchett", "Neil Gaiman" | US-1.02 several authors |
| `no-cover.epub` | No cover declared, no image | US-1.02 placeholder |
| `script.epub` | Chapter 1 has `<script>` setting `document.title` | US-1.10 scripts blocked |
| `remote-image.epub` | Chapter 1 has `<img src="http://example.com/tracker.png">` | US-1.10 remote resources |
| `obfuscated-font.epub` | `META-INF/encryption.xml` with `http://www.idpf.org/2008/embedding`; `OEBPS/fonts/leggio-test.ttf` XOR-obfuscated (first 1040 bytes, SHA-1 of the whitespace-stripped unique identifier); CSS `@font-face` "LeggioTestFont" | US-1.10 obfuscated fonts |
| `broken.epub` | Plain text, not a zip | US-1.01 damaged file |
| `thinking-in-systems.pdf` | 240 pages, each with text "Page N"; title "Thinking in Systems", author "Donella Meadows". T2 additions: page 12 has the single text run "A system is more than the sum of its parts"; "feedback loop" occurs exactly 3 times, on pages 30, 31 and 150; "spaceship" never. Outline (/Outlines, catalog PageMode UseOutlines): Part One (page 11) > Chapter 1 (12), Chapter 2 (40); Part Two (page 120) > Chapter 3 (121), Chapter 4 (200). | US-1.02, 1.08, 1.09; US-2.01, 2.04, 2.07-2.09 |
| `frankenstein.pdf` | 20 text pages, title "Frankenstein", author "Mary Shelley" | US-1.01 |
| `twelve-pages.pdf` | 12 pages with metadata | US-1.02 PDF cover is page 1 |
| `my_thesis_final.pdf` | 5 pages, no Title/Author in Info | US-1.02 file name fallback |
| `article.pdf` | 3 pages of selectable text | US-1.02 has text |
| `scanned.pdf` | 50 pages (was 2 in T1; T1 tests only need page 1) that only show a JPEG image, no text operators, no outline | US-1.02 no text, US-1.08; US-2.01, 2.07 (go to page 1..50), 2.08 |
| `notes.pdf` | 2 pages, title "Notes" | US-1.01 same name |
| `notes-different.pdf` | Different content (3 pages), also named "Notes"; the test imports it under the name `notes.pdf` | US-1.01 same name, different content |
| `story.mobi`, `comic.cbz`, `notes.txt` | Unsupported formats (MOBI-like bytes, zip of two JPEGs, plain text) | US-1.01 |
| `rosa-cover.jpg` | Valid 96x128 grayscale JPEG, hand-assembled | US-1.05 replace cover |
| `large-900-pages.pdf` (`--large` only) | 900 pages with "Page N", ~250 MiB: one 290000-byte random padding object per page (referenced from the page dict), classic xref at the end (range loaders work) | US-1.08 large PDF |

Not generated: `dracula-copy.epub` (the test copies `dracula.epub`); the "scanned PDF of about 300 MB"
(manual checklist US-1.12, make it by hand).

Limitation: the font inside `obfuscated-font.epub` is not a renderable font (sfnt header plus filler
bytes). The obfuscation is correct, so a de-obfuscation check works; "drawn with the embedded font"
can only be verified by a test through the loaded `FontFace` status or the bytes served, not by glyph shapes.
