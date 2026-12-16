#!/usr/bin/env python3
"""Generate the Leggio T1 test books into features/fixtures/generated/.

Usage: python3 features/fixtures/make_fixtures.py [--large] [--check]
Standard library only. All text is invented. Output is deterministic
(except the random padding of the large PDF).
"""
import hashlib
import os
import re
import struct
import sys
import zipfile
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "generated")
SENTENCE = "The castle is a veritable prison"
QUOTE_LISTEN = "Listen to them, the children of the night"      # T2: chapter 2, ~5% of the book
QUOTE_RACE = "I am the last of my race"                          # T2: chapter 2, ~10% of the book
PDF_SENTENCE = "A system is more than the sum of its parts"      # T2: page 12 of thinking-in-systems.pdf
PDF_SEARCH = "feedback loop"                                     # T2: pages 30, 31, 150 of thinking-in-systems.pdf
PDF_SEARCH_PAGES = (30, 31, 150)
SCANNED_PAGES = 50
# nested outline of thinking-in-systems.pdf: (title, page, children)
PDF_OUTLINE = [("Part One", 11, [("Chapter 1", 12, []), ("Chapter 2", 40, [])]),
               ("Part Two", 120, [("Chapter 3", 121, []), ("Chapter 4", 200, [])])]
FONT_ID = "urn:uuid:5d1c7b0e-3f4a-4c55-9a52-0a1b2c3d4e5f"

# ---------------------------------------------------------------- text
_WORDS = ("lantern river window stone garden letter winter candle bridge morning shadow "
          "harvest silver corridor whisper meadow carriage storm violet harbour ledger "
          "orchard thunder compass velvet journey mirror kettle horizon quiet").split()


def paragraph(seed, n=60):
    out, x = [], seed * 2654435761 + 12345
    for _ in range(n):
        x = (x * 1103515245 + 12345) & 0x7FFFFFFF
        out.append(_WORDS[x % len(_WORDS)])
    s = " ".join(out)
    return s[0].upper() + s[1:] + "."


def paragraphs(chapter, count=28):
    return [paragraph(chapter * 100 + i) for i in range(count)]


# ---------------------------------------------------------------- JPEG
def _huff(bits, vals):
    codes, code, k = {}, 0, 0
    for length in range(1, 17):
        for _ in range(bits[length - 1]):
            codes[vals[k]] = (code, length)
            code += 1
            k += 1
        code <<= 1
    return codes


_DC_BITS = [0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0]
_DC_VALS = list(range(12))
_AC_BITS = [1] + [0] * 15  # single symbol 0x00 (EOB) with code "0"
_AC_VALS = [0]


def make_jpeg(w=64, h=96, shade=0):
    """Hand-assembled baseline grayscale JPEG built from DC-only blocks."""
    dc, ac = _huff(_DC_BITS, _DC_VALS), _huff(_AC_BITS, _AC_VALS)
    bw, bh = w // 8, h // 8
    bits, prev = [], 0
    for by in range(bh):
        for bx in range(bw):
            level = ((bx + by + shade) % 2) * 90 + by * 4 - 60  # q=8 => coefficient ~ pixel offset
            level = max(-120, min(120, level))
            diff, prev = level - prev, level
            s = abs(diff).bit_length()
            code, ln = dc[s]
            bits.append(format(code, "0%db" % ln))
            if s:
                v = diff if diff > 0 else diff + (1 << s) - 1
                bits.append(format(v, "0%db" % s))
            code, ln = ac[0]
            bits.append(format(code, "0%db" % ln))
    bits = "".join(bits)
    bits += "1" * (-len(bits) % 8)
    scan = bytes(int(bits[i:i + 8], 2) for i in range(0, len(bits), 8)).replace(b"\xff", b"\xff\x00")

    def seg(marker, data):
        return b"\xff" + bytes([marker]) + struct.pack(">H", len(data) + 2) + data

    return (b"\xff\xd8"
            + seg(0xDB, b"\x00" + bytes([8] * 64))
            + seg(0xC0, struct.pack(">BHHB", 8, h, w, 1) + b"\x01\x11\x00")
            + seg(0xC4, b"\x00" + bytes(_DC_BITS) + bytes(_DC_VALS))
            + seg(0xC4, b"\x10" + bytes(_AC_BITS) + bytes(_AC_VALS))
            + seg(0xDA, b"\x01\x01\x00" + b"\x00\x3f\x00")
            + scan + b"\xff\xd9")


# ---------------------------------------------------------------- PDF
class Pdf:
    """Streaming PDF writer: tracks offsets, writes classic xref + trailer."""

    def __init__(self, fh):
        self.fh, self.pos, self.offsets = fh, 0, {}
        self.w(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")

    def w(self, b):
        self.fh.write(b)
        self.pos += len(b)

    def obj(self, num, body):
        self.offsets[num] = self.pos
        self.w(b"%d 0 obj\n" % num + body + b"\nendobj\n")

    def stream(self, num, d, data):
        self.obj(num, b"<< " + d + b" /Length %d >>\nstream\n" % len(data) + data + b"\nendstream")

    def finish(self, root, info=None):
        n = max(self.offsets) + 1
        start = self.pos
        x = b"xref\n0 %d\n0000000000 65535 f \n" % n
        for i in range(1, n):
            x += b"%010d 00000 n \n" % self.offsets[i]
        tr = b"<< /Size %d /Root %d 0 R" % (n, root) + (b" /Info %d 0 R" % info if info else b"") + b" >>"
        self.w(x + b"trailer\n" + tr + b"\nstartxref\n%d\n%%%%EOF\n" % start)


def _pdf_str(s):
    return b"(" + s.encode("latin-1").replace(b"\\", b"\\\\").replace(b"(", b"\\(").replace(b")", b"\\)") + b")"


def text_page(label):
    ops = b"BT /F1 24 Tf 72 720 Td (" + label.encode() + b") Tj ET\n"
    y = 680
    for i in range(4):
        ops += b"BT /F1 11 Tf 72 %d Td (" % y + paragraph(len(label) * 7 + i, 9).encode() + b") Tj ET\n"
        y -= 18
    return ops


def write_pdf(path, pages, title=None, author=None, pad=0, image=None, outline=None):
    """pages: list of content-stream bytes (None = page showing the image only).
    pad: bytes of incompressible padding per page (separate objects, referenced from the page)."""
    n = len(pages)
    per = 3 if pad else 2
    first = 6 if image else 5
    with open(path, "wb") as fh:
        p = Pdf(fh)
        ol_root = first + n * per  # outline objects come after the pages
        p.obj(1, b"<< /Type /Catalog /Pages 2 0 R" + (b" /Outlines %d 0 R /PageMode /UseOutlines" % ol_root if outline else b"") + b" >>")
        kids = b" ".join(b"%d 0 R" % (first + i * per) for i in range(n))
        p.obj(2, b"<< /Type /Pages /Count %d /Kids [ " % n + kids + b" ] >>")
        p.obj(3, b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
        info = None
        if title is not None or author is not None:
            d = b"<< "
            if title is not None:
                d += b"/Title " + _pdf_str(title) + b" "
            if author is not None:
                d += b"/Author " + _pdf_str(author) + b" "
            p.obj(4, d + b"/Producer (Leggio fixtures) >>")
            info = 4
        else:
            p.obj(4, b"<< /Producer (Leggio fixtures) >>")
        if image:
            jpg, iw, ih = image
            p.stream(5, b"/Type /XObject /Subtype /Image /Width %d /Height %d "
                     b"/ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /DCTDecode" % (iw, ih), jpg)
        for i, content in enumerate(pages):
            pg = first + i * per
            res = b"/Font << /F1 3 0 R >>"
            if content is None:
                res += b" /XObject << /Im0 5 0 R >>"
                content = b"q 612 0 0 792 0 0 cm /Im0 Do Q\n"
            padref = b" /LeggioPad %d 0 R" % (pg + 2) if pad else b""
            p.obj(pg, b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << " + res
                  + b" >> /Contents %d 0 R" % (pg + 1) + padref + b" >>")
            p.stream(pg + 1, b"", content)
            if pad:
                p.stream(pg + 2, b"/Type /LeggioPadding", os.urandom(pad))
        if outline:
            write_outline(p, outline, ol_root, lambda pg: first + (pg - 1) * per)
        p.finish(1, info)


def write_outline(p, items, root, page_obj):
    """items: nested [(title, page, children)]. Object numbers: root, then depth-first."""
    flat = []

    def walk(lst, parent):
        nums = []
        for t, pg, kids in lst:
            e = {"n": root + 1 + len(flat), "t": t, "pg": pg, "parent": parent}
            flat.append(e)
            e["kids"] = walk(kids, e["n"])
            nums.append(e)
        return nums

    tops = walk(items, root)
    p.obj(root, b"<< /Type /Outlines /First %d 0 R /Last %d 0 R /Count %d >>" % (tops[0]["n"], tops[-1]["n"], len(flat)))
    for e in flat:
        d = b"<< /Title " + _pdf_str(e["t"]) + b" /Parent %d 0 R /Dest [%d 0 R /Fit]" % (e["parent"], page_obj(e["pg"]))
        sibs = tops if e["parent"] == root else next(f for f in flat if f["n"] == e["parent"])["kids"]
        i = sibs.index(e)
        if i > 0:
            d += b" /Prev %d 0 R" % sibs[i - 1]["n"]
        if i < len(sibs) - 1:
            d += b" /Next %d 0 R" % sibs[i + 1]["n"]
        if e["kids"]:
            d += b" /First %d 0 R /Last %d 0 R /Count %d" % (e["kids"][0]["n"], e["kids"][-1]["n"], len(e["kids"]))
        p.obj(e["n"], d + b" >>")


def numbered_pdf(path, n, title=None, author=None, extra=None, outline=None):
    """extra: {page: [text lines]} appended below the standard text (does not touch the "Page N" line)."""
    pages = []
    for i in range(n):
        c = text_page("Page %d" % (i + 1))
        for k, line in enumerate((extra or {}).get(i + 1, [])):
            c += b"BT /F1 11 Tf 72 %d Td (" % (600 - 18 * k) + line.encode() + b") Tj ET\n"
        pages.append(c)
    write_pdf(path, pages, title, author, outline=outline)


# ---------------------------------------------------------------- EPUB
def xhtml(title, body, head=""):
    return ('<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n'
            '<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">'
            '<head><meta charset="utf-8"/><title>%s</title>%s</head><body>%s</body></html>' % (title, head, body))


def chapter_body(num, label, extra_first="", special_in=None, special="", count=28, quotes=False):
    ps = paragraphs(num, count)
    if special_in == num:
        ps[5] = "%s, and I am its only guest. %s" % (SENTENCE, ps[5])
    if num == 2 and quotes:  # T2 quotes (only in dracula.epub, whose chapter 2 has 6 paragraphs)
        ps[1] = "%s, said the old man. %s" % (QUOTE_LISTEN, ps[1])
        ps[4] = "%s, he whispered. %s" % (QUOTE_RACE, ps[4])
    return "<h1>%s</h1>%s%s%s" % (label, extra_first, "".join("<p>%s</p>" % p for p in ps), special)


def write_zip(path, entries):
    with zipfile.ZipFile(path, "w") as z:
        for name, data, stored in entries:
            zi = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_STORED if stored else zipfile.ZIP_DEFLATED
            z.writestr(zi, data)


def build_epub(path, title, authors, chapters, cover=None, toc=None, extra_files=None,
               extra_manifest="", encryption=None, ident="urn:uuid:11111111-2222-3333-4444-555555555555",
               head=""):
    """chapters: list of (label, body_html). toc: nested [(label, chapter_index, [children])] or None (flat)."""
    mani = ['<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>',
            '<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>']
    spine = []
    for i in range(len(chapters)):
        mani.append('<item id="c%d" href="c%d.xhtml" media-type="application/xhtml+xml"/>' % (i + 1, i + 1))
        spine.append('<itemref idref="c%d"/>' % (i + 1))
    meta = ['<dc:identifier id="bookid">%s</dc:identifier>' % ident, "<dc:title>%s</dc:title>" % title,
            "<dc:language>en</dc:language>"]
    meta += ["<dc:creator>%s</dc:creator>" % a for a in authors]
    meta.append('<meta property="dcterms:modified">2026-01-01T00:00:00Z</meta>')
    if cover:
        mani.append('<item id="cover-image" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/>')
        meta.append('<meta name="cover" content="cover-image"/>')
    opf = ('<?xml version="1.0" encoding="utf-8"?>\n<package xmlns="http://www.idpf.org/2007/opf" version="3.0" '
           'unique-identifier="bookid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">%s</metadata>'
           '<manifest>%s%s</manifest><spine toc="ncx">%s</spine></package>'
           % ("".join(meta), "".join(mani), extra_manifest, "".join(spine)))
    if toc is None:
        toc = [(lbl, i, []) for i, (lbl, _) in enumerate(chapters)]

    def nav_li(items):
        return "<ol>" + "".join('<li><a href="c%d.xhtml">%s</a>%s</li>' % (i + 1, l, nav_li(c) if c else "")
                                for l, i, c in items) + "</ol>"

    counter = [0]

    def ncx_pts(items):
        s = ""
        for l, i, c in items:
            counter[0] += 1
            k = counter[0]
            s += ('<navPoint id="np%d" playOrder="%d"><navLabel><text>%s</text></navLabel>'
                  '<content src="c%d.xhtml"/>%s</navPoint>' % (k, k, l, i + 1, ncx_pts(c)))
        return s

    nav = xhtml("Contents", '<nav epub:type="toc"><h1>Contents</h1>%s</nav>' % nav_li(toc))
    ncx = ('<?xml version="1.0" encoding="utf-8"?>\n<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">'
           '<head><meta name="dtb:uid" content="%s"/></head><docTitle><text>%s</text></docTitle><navMap>%s</navMap></ncx>'
           % (ident, title, ncx_pts(toc)))
    container = ('<?xml version="1.0"?>\n<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">'
                 '<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>'
                 '</rootfiles></container>')
    write_zip(path, [("mimetype", b"application/epub+zip", True),
                     ("META-INF/container.xml", container.encode(), False)]
              + ([("META-INF/encryption.xml", encryption.encode(), False)] if encryption else [])
              + [("OEBPS/content.opf", opf.encode(), False), ("OEBPS/nav.xhtml", nav.encode(), False),
                 ("OEBPS/toc.ncx", ncx.encode(), False)]
              + [("OEBPS/c%d.xhtml" % (i + 1), xhtml(l, b, head).encode(), False) for i, (l, b) in enumerate(chapters)]
              + ([("OEBPS/cover.jpg", cover, False)] if cover else [])
              + [("OEBPS/" + k, v, False) for k, v in (extra_files or {}).items()])


def simple_chapters(n):
    return [("Chapter %d" % i, chapter_body(i, "Chapter %d" % i)) for i in range(1, n + 1)]


def idpf_obfuscate(data, ident):
    key = hashlib.sha1(re.sub(r"\s", "", ident).encode("utf-8")).digest()
    b = bytearray(data)
    for i in range(min(1040, len(b))):
        b[i] ^= key[i % 20]
    return bytes(b)


def build_ttf():
    """Smallest valid TrueType font: one empty glyph (.notdef). Pure stdlib."""
    be = struct.pack
    head = be(">IIIIHHqqhhhhHHhhh", 0x00010000, 0x00010000, 0, 0x5F0F3CF5, 0x0003, 1000, 0, 0, 0, 0, 0, 0, 0, 8, 2, 0, 0)
    hhea = be(">IhhhHhhhhhh4hhH", 0x00010000, 800, -200, 0, 500, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1)
    maxp = be(">IH13H", 0x00010000, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0)
    hmtx = be(">Hh", 500, 0)
    seg = be(">HHHHHHHH", 0xFFFF, 0, 0xFFFF, 0, 0, 0, 0, 0)  # placeholder, replaced below
    # cmap format 4 with only the terminating segment 0xFFFF
    sub = be(">HHHHHHH", 4, 24, 0, 2, 2, 0, 0) + be(">H", 0xFFFF) + be(">H", 0) + be(">H", 0xFFFF) + be(">h", 1) + be(">H", 0)
    sub = be(">HHH", 4, len(sub) + 0, 0)[:0] + sub
    sub = bytearray(sub)
    struct.pack_into(">H", sub, 2, len(sub))
    cmap = be(">HHHHI", 0, 1, 3, 1, 12) + bytes(sub)
    # .notdef: one triangle contour (3 on-curve points), no instructions
    glyf = (be(">hhhhh", 1, 0, 0, 500, 700) + be(">H", 2) + be(">H", 0) + bytes([1, 1, 1])
            + be(">hhh", 0, 500, -250) + be(">hhh", 0, 0, 700))
    glyf += b"\0" * (-len(glyf) % 2)
    loca = be(">HH", 0, len(glyf) // 2)
    names = [(1, "Leggio Test"), (2, "Regular"), (4, "Leggio Test"), (6, "LeggioTest")]
    recs, pool = b"", b""
    for nid, text in names:
        enc = text.encode("utf-16-be")
        recs += be(">HHHHHH", 3, 1, 0x409, nid, len(enc), len(pool))
        pool += enc
    name = be(">HHH", 0, len(names), 6 + 12 * len(names)) + recs + pool
    os2 = (be(">HhHHH", 0, 500, 400, 5, 0) + be(">11h", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0) + b"\0" * 10
           + be(">IIII", 0, 0, 0, 0) + b"NONE" + be(">HHH", 32, 32, 126) + be(">hhhHH", 800, -200, 0, 800, 200))
    assert len(os2) == 78, len(os2)
    post = be(">IIhhIIIII", 0x00030000, 0, -100, 50, 0, 0, 0, 0, 0)
    tables = {b"OS/2": os2, b"cmap": cmap, b"glyf": glyf, b"head": head, b"hhea": hhea, b"hmtx": hmtx,
              b"loca": loca, b"maxp": maxp, b"name": name, b"post": post}

    def csum(b):
        b += b"\0" * (-len(b) % 4)
        return sum(struct.unpack(">%dI" % (len(b) // 4), b)) & 0xFFFFFFFF

    tags = sorted(tables)
    n = len(tags)
    out = bytearray(be(">IHHHH", 0x00010000, n, 128, 3, n * 16 - 128 if n * 16 > 128 else 0))
    # searchRange/entrySelector/rangeShift for n=10: 8*16=128, log2(8)=3, 10*16-128=32
    out = bytearray(be(">IHHHH", 0x00010000, n, 128, 3, 32))
    off = 12 + 16 * n
    body, entries = b"", []
    for t in tags:
        d = tables[t]
        entries.append(be(">4sIII", t, csum(d), off + len(body), len(d)))
        body += d + b"\0" * (-len(d) % 4)
    font = bytearray(bytes(out) + b"".join(entries) + body)
    adj = (0xB1B0AFBA - csum(bytes(font))) & 0xFFFFFFFF
    head_off = struct.unpack(">I", entries[tags.index(b"head")][8:12])[0]
    struct.pack_into(">I", font, head_off + 8, adj)
    return bytes(font)


def fake_font():
    """A real, minimal TrueType font (one triangle glyph) that browsers accept; kept under the old name."""
    return build_ttf()


# ---------------------------------------------------------------- generation
def gen(large):
    os.makedirs(OUT, exist_ok=True)
    P = lambda n: os.path.join(OUT, n)
    cover = make_jpeg(64, 96)

    # Uneven chapter sizes so that 42% of the book falls in chapter 7 (US-1.08).
    sizes = {1: 6, 2: 6, 3: 6, 4: 6, 5: 6, 6: 6, 7: 40, 8: 20}
    ch = [("Chapter %d" % i, chapter_body(i, "Chapter %d" % i, special_in=3, count=sizes[i], quotes=True)) for i in range(1, 9)]
    nested = [("Part One", 0, [("Chapter %d" % i, i - 1, []) for i in range(1, 5)]),
              ("Part Two", 4, [("Chapter %d" % i, i - 1, []) for i in range(5, 9)])]
    build_epub(P("dracula.epub"), "Dracula", ["Bram Stoker"], ch, cover=cover, toc=nested,
               ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000001")
    # T4: two known sentences in chapter 1 of Emma (inserted into existing paragraphs, so the size is unchanged).
    emma_ch = simple_chapters(3)
    label, body = emma_ch[0]
    body = body.replace("<p>", "<p>It is a truth universally acknowledged, ", 1)
    parts = body.split("<p>")
    parts[2] = "Emma Woodhouse, handsome, clever and rich, " + parts[2]
    body = "<p>".join(parts)
    emma_ch[0] = (label, body)
    build_epub(P("emma.epub"), "Emma", ["Jane Austen"], emma_ch, cover=make_jpeg(64, 96, 1),
               ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000002")
    # T4: books for the guest scenarios.
    build_epub(P("diary-2025.epub"), "Diary 2025", ["A. Writer"], simple_chapters(2), cover=make_jpeg(64, 96, 2),
               ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000041")
    build_epub(P("persuasion.epub"), "Persuasion", ["Jane Austen"], simple_chapters(3), cover=make_jpeg(64, 96, 3),
               ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000042")
    build_epub(P("multi-author.epub"), "Good Omens", ["Terry Pratchett", "Neil Gaiman"], simple_chapters(2),
               cover=make_jpeg(64, 96, 1), ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000003")
    build_epub(P("no-cover.epub"), "The Coverless Book", ["Ada Nobody"], simple_chapters(2), cover=None,
               ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000004")
    script = '<script type="text/javascript">document.title = "HACKED BY BOOK";</script>'
    build_epub(P("script.epub"), "Script Book", ["Eve Mallory"],
               [("Chapter 1", chapter_body(1, "Chapter 1", special=script))],
               ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000005")
    img = '<p><img src="http://example.com/tracker.png" alt="tracker"/></p>'
    build_epub(P("remote-image.epub"), "Tracker Book", ["Eve Mallory"],
               [("Chapter 1", chapter_body(1, "Chapter 1", extra_first=img))],
               ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000006")
    enc = ('<?xml version="1.0"?>\n<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" '
           'xmlns:enc="http://www.w3.org/2001/04/xmlenc#"><enc:EncryptedData>'
           '<enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>'
           '<enc:CipherData><enc:CipherReference URI="OEBPS/fonts/leggio-test.ttf"/></enc:CipherData>'
           '</enc:EncryptedData></encryption>')
    css = ('@font-face { font-family: "LeggioTestFont"; src: url("fonts/leggio-test.ttf"); }\n'
           'body { font-family: "LeggioTestFont", serif; }\n')
    build_epub(P("obfuscated-font.epub"), "Font Book", ["Fay Typeface"],
               [("Chapter 1", chapter_body(1, "Chapter 1"))], ident=FONT_ID, encryption=enc,
               extra_files={"fonts/leggio-test.ttf": idpf_obfuscate(fake_font(), FONT_ID), "style.css": css.encode()},
               extra_manifest='<item id="font1" href="fonts/leggio-test.ttf" media-type="font/ttf"/>'
                              '<item id="css" href="style.css" media-type="text/css"/>',
               head='<link rel="stylesheet" type="text/css" href="style.css"/>')

    extra = {12: [PDF_SENTENCE]}
    for pg in PDF_SEARCH_PAGES:
        extra.setdefault(pg, []).append("Every %s keeps the stock in balance" % PDF_SEARCH)
    numbered_pdf(P("thinking-in-systems.pdf"), 240, "Thinking in Systems", "Donella Meadows",
                 extra=extra, outline=PDF_OUTLINE)
    numbered_pdf(P("frankenstein.pdf"), 20, "Frankenstein", "Mary Shelley")
    numbered_pdf(P("twelve-pages.pdf"), 12, "Twelve Pages", "Test Author")
    numbered_pdf(P("my_thesis_final.pdf"), 5)
    write_pdf(P("article.pdf"), [text_page("Selectable text article page %d" % i) for i in (1, 2, 3)],
              "An Article With Text", "Ann Writer")
    write_pdf(P("scanned.pdf"), [None] * SCANNED_PAGES, "Scanned Pages", "Scan Ner", image=(make_jpeg(64, 96), 64, 96))
    write_pdf(P("notes.pdf"), [text_page("Notes original page %d" % i) for i in (1, 2)], "Notes", "Nora Notes")
    write_pdf(P("notes-different.pdf"), [text_page("Different notes page %d" % i) for i in (1, 2, 3)],
              "Notes", "Nora Notes")

    with open(P("rosa-cover.jpg"), "wb") as f:
        f.write(make_jpeg(96, 128, 1))
    with open(P("story.mobi"), "wb") as f:
        f.write(b"\x00" * 60 + b"BOOKMOBI" + bytes(range(256)) * 4)
    write_zip(P("comic.cbz"), [("page-01.jpg", make_jpeg(64, 96), False), ("page-02.jpg", make_jpeg(64, 96, 1), False)])
    with open(P("notes.txt"), "w") as f:
        f.write("Plain text notes. Not a supported book format.\n")
    with open(P("broken.epub"), "wb") as f:
        f.write(b"This is not a zip archive and not an EPUB.\n")

    if large:
        gen_large(P("large-900-pages.pdf"))


def gen_large(path, pages=900, pad=290000):
    write_pdf(path, [text_page("Page %d" % (i + 1)) for i in range(pages)], "Large Book", "Big Writer", pad=pad)
    print("large-900-pages.pdf: %.1f MiB" % (os.path.getsize(path) / 1048576))


# ---------------------------------------------------------------- check
def pdf_facts(path):
    data = open(path, "rb").read()
    assert data.startswith(b"%PDF-"), path
    m = re.search(rb"startxref\s+(\d+)\s+%%EOF\s*$", data)
    assert m, "no startxref in " + path
    assert data[int(m.group(1)):int(m.group(1)) + 4] == b"xref", "bad startxref in " + path
    return data


def check_xref(data):
    x = int(re.search(rb"startxref\s+(\d+)", data).group(1))
    size = int(re.match(rb"xref\n0 (\d+)\n", data[x:x + 30]).group(1))
    rows = data[x:].split(b"\n")[3:2 + size]
    for i, row in enumerate(rows, 1):
        assert data[int(row[:10]):].startswith(b"%d 0 obj" % i), "xref entry %d wrong" % i


def pdf_meta(data, key):
    m = re.search(rb"/" + key + rb" \(([^)]*)\)", data)
    return m.group(1).decode() if m else None


def epub_facts(path):
    z = zipfile.ZipFile(path)
    assert z.testzip() is None
    assert z.namelist()[0] == "mimetype" and z.read("mimetype") == b"application/epub+zip"
    assert z.getinfo("mimetype").compress_type == zipfile.ZIP_STORED
    ns = {"c": "urn:oasis:names:tc:opendocument:xmlns:container", "o": "http://www.idpf.org/2007/opf",
          "d": "http://purl.org/dc/elements/1.1/"}
    opf_path = ET.fromstring(z.read("META-INF/container.xml")).find(".//c:rootfile", ns).get("full-path")
    opf = ET.fromstring(z.read(opf_path))
    title = opf.find(".//d:title", ns).text
    authors = [e.text for e in opf.findall(".//d:creator", ns)]
    has_cover = opf.find(".//o:item[@properties='cover-image']", ns) is not None
    for it in opf.findall(".//o:item", ns):
        z.getinfo("OEBPS/" + it.get("href"))  # every manifest item exists
    return z, title, authors, has_cover, len(opf.findall(".//o:spine/o:itemref", ns))


def check():
    P = lambda n: os.path.join(OUT, n)
    epubs = {"dracula.epub": ("Dracula", ["Bram Stoker"], True, 8),
             "emma.epub": ("Emma", ["Jane Austen"], True, 3),
             "multi-author.epub": ("Good Omens", ["Terry Pratchett", "Neil Gaiman"], True, 2),
             "no-cover.epub": ("The Coverless Book", ["Ada Nobody"], False, 2),
             "script.epub": ("Script Book", ["Eve Mallory"], False, 1),
             "remote-image.epub": ("Tracker Book", ["Eve Mallory"], False, 1),
             "obfuscated-font.epub": ("Font Book", ["Fay Typeface"], False, 1)}
    for n, want in epubs.items():
        z, *got = epub_facts(P(n))
        assert tuple(got) == (want[0], want[1], want[2], want[3]), (n, got)
        if want[2]:
            assert z.read("OEBPS/cover.jpg")[:2] == b"\xff\xd8"
        else:
            assert "OEBPS/cover.jpg" not in z.namelist()
    z = epub_facts(P("dracula.epub"))[0]
    nav = z.read("OEBPS/nav.xhtml").decode()
    assert "Part One" in nav and re.search(r"<ol>.*<ol>", nav), "TOC not nested"
    assert SENTENCE.encode() in z.read("OEBPS/c3.xhtml")
    for i in range(1, 9):
        assert ("<h1>Chapter %d</h1>" % i).encode() in z.read("OEBPS/c%d.xhtml" % i)
    assert b"<script" in epub_facts(P("script.epub"))[0].read("OEBPS/c1.xhtml")
    assert b"http://example.com/tracker.png" in epub_facts(P("remote-image.epub"))[0].read("OEBPS/c1.xhtml")
    z = epub_facts(P("obfuscated-font.epub"))[0]
    assert b"http://www.idpf.org/2008/embedding" in z.read("META-INF/encryption.xml")
    stored = z.read("OEBPS/fonts/leggio-test.ttf")
    assert stored[:4] != b"\x00\x01\x00\x00" and idpf_obfuscate(stored, FONT_ID) == fake_font()
    try:
        zipfile.ZipFile(P("broken.epub"))
        raise SystemExit("broken.epub should not be a zip")
    except zipfile.BadZipFile:
        pass
    assert zipfile.ZipFile(P("comic.cbz")).testzip() is None
    assert b"BOOKMOBI" in open(P("story.mobi"), "rb").read()
    assert open(P("rosa-cover.jpg"), "rb").read()[:3] == b"\xff\xd8\xff"

    pdfs = {"thinking-in-systems.pdf": (240, "Thinking in Systems", "Donella Meadows"),
            "frankenstein.pdf": (20, "Frankenstein", "Mary Shelley"),
            "twelve-pages.pdf": (12, "Twelve Pages", "Test Author"),
            "my_thesis_final.pdf": (5, None, None),
            "article.pdf": (3, "An Article With Text", "Ann Writer"),
            "scanned.pdf": (SCANNED_PAGES, "Scanned Pages", "Scan Ner"),
            "notes.pdf": (2, "Notes", "Nora Notes"),
            "notes-different.pdf": (3, "Notes", "Nora Notes")}
    for n, (pages, t, a) in pdfs.items():
        d = pdf_facts(P(n))
        check_xref(d)
        assert len(re.findall(rb"/Type\s*/Page(?![s\w])", d)) == pages, n
        assert (pdf_meta(d, b"Title"), pdf_meta(d, b"Author")) == (t, a), n
    d = pdf_facts(P("thinking-in-systems.pdf"))
    assert all(b"(Page %d) Tj" % i in d for i in (1, 87, 240))
    assert b" Tj" in pdf_facts(P("article.pdf")) and b" Tj" not in pdf_facts(P("scanned.pdf"))
    assert b"/DCTDecode" in pdf_facts(P("scanned.pdf")) and b"/Outlines" not in pdf_facts(P("scanned.pdf"))
    # T2 facts
    assert b"(%s) Tj" % PDF_SENTENCE.encode() in d
    assert d.count(PDF_SEARCH.encode()) == len(PDF_SEARCH_PAGES), "feedback loop count"
    assert b"spaceship" not in d.lower()
    assert b"/Outlines" in d and all(b"/Title (%s)" % t.encode() in d for t in ("Part One", "Chapter 1", "Part Two"))
    # Part One -> page 11: its /Dest points at the page object of page 11 (object 5 + 2 * 10)
    m = re.search(rb"/Title \(Part One\) /Parent \d+ 0 R /Dest \[(\d+) 0 R", d)
    assert m and int(m.group(1)) == 5 + 2 * 10, "Part One dest"
    pg = re.search(rb"\n%s 0 obj\n<< /Type /Page " % m.group(1), d)
    assert pg, "outline target is not a page"
    for t in (b"Page 11", b"Page 12"):
        assert t in d
    z = epub_facts(P("dracula.epub"))[0]
    allhtml = b"".join(z.read("OEBPS/c%d.xhtml" % i) for i in range(1, 9))
    assert allhtml.count(b"veritable") == 1 and allhtml.count(b"VERITABLE") == 0 and b"spaceship" not in allhtml.lower()
    c2 = z.read("OEBPS/c2.xhtml").decode()
    assert QUOTE_LISTEN in c2 and QUOTE_RACE in c2 and c2.index(QUOTE_LISTEN) < c2.index(QUOTE_RACE)
    assert allhtml.count(QUOTE_LISTEN.encode()) == 1 and allhtml.count(QUOTE_RACE.encode()) == 1
    nav = z.read("OEBPS/nav.xhtml").decode()
    assert re.search(r"Part One</a><ol>(<li><a href=\"c\d.xhtml\">Chapter \d</a></li>){4}</ol>", nav), "Part One tree"
    assert open(P("notes.pdf"), "rb").read() != open(P("notes-different.pdf"), "rb").read()

    big = P("large-900-pages.pdf")
    if os.path.exists(big):
        size = os.path.getsize(big)
        assert 240 * 2**20 < size < 260 * 2**20, size
        with open(big, "rb") as f:
            f.seek(-100, 2)
            m = re.search(rb"startxref\s+(\d+)\s+%%EOF\s*$", f.read())
            assert m
            x = int(m.group(1))
            f.seek(x)
            xr = f.read()
            assert xr.startswith(b"xref\n0 2705\n"), xr[:20]
            rows = xr.split(b"\n")[2:]
            for i in (1, 2, 500, 1500, 2704):
                f.seek(int(rows[i][:10]))
                assert f.read(12).startswith(b"%d 0 obj" % i), i
            f.seek(int(rows[2][:10]))
            assert b"/Count 900" in f.read(40)
        print("large PDF ok: %.1f MiB" % (size / 1048576))
    print("all fixture checks passed")


if __name__ == "__main__":
    args = sys.argv[1:]
    if "--check" in args:
        check()
    else:
        gen("--large" in args)
        print("generated in", OUT)
