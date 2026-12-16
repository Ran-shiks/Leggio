#!/usr/bin/env python3
"""Extra test books for the T3 web scenarios, written next to the T1/T2 ones in features/fixtures/generated/.

Usage: python3 features/fixtures/make_fixtures_t3.py
Needs make_fixtures.py (same folder) for the EPUB/PDF writers. Standard library only; all text is invented.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_fixtures as mf  # noqa: E402


def gen():
    os.makedirs(mf.OUT, exist_ok=True)
    path = lambda n: os.path.join(mf.OUT, n)
    # US-3.06: "I import middlemarch.epub on the phone" (title Middlemarch).
    mf.build_epub(path("middlemarch.epub"), "Middlemarch", ["George Eliot"], mf.simple_chapters(3),
                  cover=mf.make_jpeg(64, 96, 1), ident="urn:uuid:aaaaaaaa-0000-4000-8000-000000000031")
    # US-3.10: uploaded from the PC; no Title in the PDF, so the library shows the file name "calculus".
    mf.numbered_pdf(path("calculus.pdf"), 6)
    # US-3.11: "a book with title scan_0042" (file name fallback, like my_thesis_final.pdf).
    mf.numbered_pdf(path("scan_0042.pdf"), 4)


if __name__ == "__main__":
    gen()
    print("T3 fixtures generated in", mf.OUT)
