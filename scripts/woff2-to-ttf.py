#!/usr/bin/env python3
"""Offline WOFF2 -> TTF converter (one-off tool, stdlib + node's built-in brotli).

Android cannot load WOFF2, so the fonts of docs/design/mockups/html/fonts are converted once to TTF for
android/app/src/main/res/font. Usage: scripts/woff2-to-ttf.py in.woff2 out.ttf
"""
import struct
import subprocess
import sys

KNOWN = (
    "cmap head hhea hmtx maxp name OS/2 post cvt  fpgm glyf loca prep CFF  VORG EBDT EBLC gasp hdmx kern LTSH PCLT "
    "VDMX vhea vmtx BASE GDEF GPOS GSUB EBSC JSTF MATH CBDT CBLC COLR CPAL SVG  sbix acnt avar bdat bloc bsln cvar "
    "fdsc feat fmtx fvar gvar hsty just lcar mort morx opbd prop trak Zapf Silf Glat Gloc Feat Sill"
)
KNOWN = [KNOWN[i : i + 4] for i in range(0, len(KNOWN), 5)]


def brotli(data):
    js = "process.stdout.write(require('zlib').brotliDecompressSync(require('fs').readFileSync(0)))"
    return subprocess.run(["node", "-e", js], input=data, capture_output=True, check=True).stdout


class Reader:
    def __init__(self, data):
        self.d, self.p = data, 0

    def u8(self):
        self.p += 1
        return self.d[self.p - 1]

    def u16(self):
        self.p += 2
        return struct.unpack_from(">H", self.d, self.p - 2)[0]

    def i16(self):
        self.p += 2
        return struct.unpack_from(">h", self.d, self.p - 2)[0]

    def u32(self):
        self.p += 4
        return struct.unpack_from(">I", self.d, self.p - 4)[0]

    def base128(self):
        v = 0
        for _ in range(5):
            b = self.u8()
            v = (v << 7) | (b & 0x7F)
            if not b & 0x80:
                return v
        raise ValueError("bad base128")

    def u255(self):
        c = self.u8()
        if c == 253:
            return self.u16()
        if c == 255:
            return self.u8() + 253
        if c == 254:
            return self.u8() + 506
        return c

    def take(self, n):
        self.p += n
        return self.d[self.p - n : self.p]


def sign(flag, base):
    return base if flag & 1 else -base


def rebuild_glyf(data):
    r = Reader(data)
    r.u16()
    option_flags = r.u16()
    num_glyphs = r.u16()
    r.u16()  # indexFormat: we always write long loca
    sizes = [r.u32() for _ in range(7)]
    streams = [Reader(r.take(s)) for s in sizes]
    n_contour, n_points, flags, glyphs, composite, bbox, instr = streams
    bitmap_len = ((num_glyphs + 31) >> 5) << 2
    bitmap = bbox.take(bitmap_len)
    out, loca = bytearray(), []
    for g in range(num_glyphs):
        loca.append(len(out))
        nc = n_contour.i16()
        if nc == 0:
            continue
        has_bbox = bitmap[g >> 3] & (0x80 >> (g & 7))
        body = bytearray()
        if nc < 0:
            start = composite.p
            while True:
                fl = composite.u16()
                composite.u16()
                composite.take(4 if fl & 1 else 2)
                if fl & 8:
                    composite.take(2)
                elif fl & 0x40:
                    composite.take(4)
                elif fl & 0x80:
                    composite.take(8)
                if not fl & 0x20:
                    break
            body += composite.d[start : composite.p]
            if fl & 0x100:
                n = glyphs.u255()
                body += struct.pack(">H", n) + instr.take(n)
            box = struct.unpack(">4h", bbox.take(8))
            out += struct.pack(">h4h", nc, *box) + body
        else:
            counts = [n_points.u255() for _ in range(nc)]
            total = sum(counts)
            pts, x, y = [], 0, 0
            for _ in range(total):
                f = flags.u8()
                on = not f >> 7
                f &= 0x7F
                if f < 10:
                    dx, dy = 0, sign(f, ((f & 14) << 7) + glyphs.u8())
                elif f < 20:
                    dx, dy = sign(f, (((f - 10) & 14) << 7) + glyphs.u8()), 0
                elif f < 84:
                    b0, b1 = f - 20, glyphs.u8()
                    dx = sign(f, 1 + (b0 & 0x30) + (b1 >> 4))
                    dy = sign(f >> 1, 1 + ((b0 & 0xC) << 2) + (b1 & 0xF))
                elif f < 120:
                    b0 = f - 84
                    dx = sign(f, 1 + ((b0 // 12) << 8) + glyphs.u8())
                    dy = sign(f >> 1, 1 + (((b0 % 12) >> 2) << 8) + glyphs.u8())
                elif f < 124:
                    b1, b2, b3 = glyphs.u8(), glyphs.u8(), glyphs.u8()
                    dx = sign(f, (b1 << 4) + (b2 >> 4))
                    dy = sign(f >> 1, ((b2 & 0xF) << 8) + b3)
                else:
                    dx = sign(f, glyphs.u16())
                    dy = sign(f >> 1, glyphs.u16())
                x, y = x + dx, y + dy
                pts.append((x, y, on))
            n_instr = glyphs.u255()
            if has_bbox:
                box = struct.unpack(">4h", bbox.take(8))
            else:
                xs, ys = [p[0] for p in pts], [p[1] for p in pts]
                box = (min(xs), min(ys), max(xs), max(ys))
            out += struct.pack(">h4h", nc, *box)
            end = -1
            for c in counts:
                end += c
                out += struct.pack(">H", end)
            out += struct.pack(">H", n_instr) + instr.take(n_instr)
            out += bytes(1 if p[2] else 0 for p in pts)
            px = py = 0
            for p in pts:
                out += struct.pack(">h", p[0] - px)
                px = p[0]
            for p in pts:
                out += struct.pack(">h", p[1] - py)
                py = p[1]
        out += b"\0" * (-len(out) % 4)
    loca.append(len(out))
    return bytes(out), struct.pack(f">{len(loca)}I", *loca)


def checksum(data):
    data = data + b"\0" * (-len(data) % 4)
    return sum(struct.unpack(f">{len(data) // 4}I", data)) & 0xFFFFFFFF


def convert(src, dst):
    d = open(src, "rb").read()
    r = Reader(d)
    r.u32()
    flavor = r.u32()
    r.u32()
    n = r.u16()
    r.u16()
    r.u32()
    comp_size = r.u32()
    r.take(24)
    entries = []
    for _ in range(n):
        fl = r.u8()
        tag = r.take(4).decode() if (fl & 63) == 63 else KNOWN[fl & 63]
        version = fl >> 6
        orig = r.base128()
        transformed = version == 0 if tag in ("glyf", "loca") else version != 0
        length = r.base128() if transformed else orig
        if tag == "hmtx" and transformed:
            raise SystemExit("transformed hmtx is not supported")
        entries.append((tag, length, transformed))
    raw = brotli(d[r.p : r.p + comp_size])
    tables, p = {}, 0
    for tag, length, transformed in entries:
        tables[tag] = (raw[p : p + length], transformed)
        p += length
    tables = {t: v[0] for t, v in tables.items()}
    if "glyf" in tables:
        tables["glyf"], tables["loca"] = rebuild_glyf(tables["glyf"])
        head = bytearray(tables["head"])
        struct.pack_into(">h", head, 50, 1)
        tables["head"] = bytes(head)
    tags = sorted(tables)
    header_len = 12 + 16 * len(tags)
    off, directory, body = header_len, b"", b""
    for t in tags:
        data = tables[t]
        directory += struct.pack(">4sIII", t.encode(), checksum(data), off, len(data))
        pad = data + b"\0" * (-len(data) % 4)
        body += pad
        off += len(pad)
    k = 1
    while 2 * k <= len(tags):
        k *= 2
    k_log = k.bit_length() - 1
    out = struct.pack(">IHHHH", flavor, len(tags), k * 16, k_log, len(tags) * 16 - k * 16) + directory + body
    open(dst, "wb").write(out)
    print(dst, len(out), "bytes", tags)


if __name__ == "__main__":
    convert(sys.argv[1], sys.argv[2])
