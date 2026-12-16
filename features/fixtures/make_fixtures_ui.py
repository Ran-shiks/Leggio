#!/usr/bin/env python3
"""PDF fixtures for US-1.13 (blank first page), written next to the others in features/fixtures/generated/.

Usage: python3 features/fixtures/make_fixtures_ui.py
Needs make_fixtures.py (same folder) for the PDF writer and the JPEG maker. Standard library only; all text is invented.

  blank-first-page.pdf    page 1 has an empty content stream (a blank white page), page 2 has text
  picture-and-text.pdf    page 1 shows a picture and a few lines of text
  wrapped-lines.pdf       "Wrapped Lines", author "Martin Kleppmann;Chris Riccomini;" (browser gaps 2): page 1 is one
                          paragraph drawn as three separate text lines (each its own Tj), see WRAPPED_LINES
  semicolon-authors.epub  "Semicolon Authors", one dc:creator "Martin Kleppmann;Chris Riccomini;", 2 chapters
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_fixtures as mf  # noqa: E402


def write(path, title, page_contents, author="Test Author"):
    """page_contents: content-stream bytes per page; object 5 is an image used by the pages that draw /Im0."""
    n = len(page_contents)
    first = 6
    with open(path, "wb") as fh:
        p = mf.Pdf(fh)
        p.obj(1, b"<< /Type /Catalog /Pages 2 0 R >>")
        p.obj(2, b"<< /Type /Pages /Count %d /Kids [ " % n + b" ".join(b"%d 0 R" % (first + 2 * i) for i in range(n)) + b" ] >>")
        p.obj(3, b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
        p.obj(4, b"<< /Title " + mf._pdf_str(title) + b" /Author " + mf._pdf_str(author) + b" /Producer (Leggio fixtures) >>")
        jpg, iw, ih = mf.make_jpeg(64, 96, 2), 64, 96
        p.stream(5, b"/Type /XObject /Subtype /Image /Width %d /Height %d "
                 b"/ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /DCTDecode" % (iw, ih), jpg)
        for i, content in enumerate(page_contents):
            pg = first + 2 * i
            res = b"/Font << /F1 3 0 R >> /XObject << /Im0 5 0 R >>"
            p.obj(pg, b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << " + res
                  + b" >> /Contents %d 0 R >>" % (pg + 1))
            p.stream(pg + 1, b"", content)
        p.finish(1, 4)


WRAPPED_LINES = [
    "However, as your application becomes more ambitious, you need to figure out which tools and which",
    "approaches are the most",
    "appropriate for the task at hand, and it can be difficult to combine tools when you",
    "need to do something that a single tool cannot do alone.",
]


def wrapped_page():
    ops = b"BT /F1 24 Tf 72 720 Td (Wrapped Lines) Tj ET\n"
    y = 680
    for line in WRAPPED_LINES:
        ops += b"BT /F1 11 Tf 72 %d Td (" % y + line.encode() + b") Tj ET\n"
        y -= 16
    return ops


def gen():
    os.makedirs(mf.OUT, exist_ok=True)
    path = lambda n: os.path.join(mf.OUT, n)
    write(path("blank-first-page.pdf"), "Blank Opening", [b"", mf.text_page("Page 2")])
    picture = b"q 400 0 0 600 100 150 cm /Im0 Do Q\n" + mf.text_page("A picture and text")
    write(path("wrapped-lines.pdf"), "Wrapped Lines", [wrapped_page(), mf.text_page("Page 2")],
          author="Martin Kleppmann;Chris Riccomini;")
    mf.build_epub(path("semicolon-authors.epub"), "Semicolon Authors", ["Martin Kleppmann;Chris Riccomini;"],
                  mf.simple_chapters(2), cover=mf.make_jpeg(64, 96, 2),
                  ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000077")
    write(path("picture-and-text.pdf"), "Picture And Text", [picture, mf.text_page("Page 2")])


if __name__ == "__main__":
    gen()
    print("UI fixtures generated in", mf.OUT)
