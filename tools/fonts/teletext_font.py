"""Makes the Teletext theme's font from Bedstead (Ben Harris, https://bjh21.me.uk/bedstead/, public domain).

Adds the Turkish Ğ and ğ, which Bedstead lacks, and keeps the letters, digits and signs the app shows, so it stays small.
Needs fonttools:  python tools/fonts/teletext_font.py bedstead.otf app/src/main/res/font/teletext.otf
"""
import sys

from fontTools import subset
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.pens.t2CharStringPen import T2CharStringPen
from fontTools.ttLib import TTFont

# A cup of the font's stroke width, 50 units above a small letter; a capital's sits higher.
BREVE = [(200, 700), (200, 621), (271, 550), (429, 550), (500, 621), (500, 700), (400, 700), (400, 650), (300, 650), (300, 700)]
KEEP = [(0x20, 0x17F), (0x18F, 0x18F), (0x259, 0x259), (0x218, 0x21B), (0x370, 0x3FF), (0x400, 0x4FF), (0x2010, 0x2027), (0x2030, 0x203A),
        (0x20AC, 0x20AC), (0x2190, 0x2199), (0x2212, 0x2212), (0x25A0, 0x25CF), (0x2713, 0x2713)]


def add(font, char, name, base, rise):
    glyphs, cmap = font.getGlyphSet(), font.getBestCmap()
    source = cmap[ord(base)]
    drawing = DecomposingRecordingPen(glyphs)
    glyphs[source].draw(drawing)
    pen = T2CharStringPen(font["hmtx"][source][0], glyphs)
    drawing.replay(pen)
    pen.moveTo((BREVE[0][0], BREVE[0][1] + rise))
    for x, y in BREVE[1:]:
        pen.lineTo((x, y + rise))
    pen.closePath()
    top = font["CFF "].cff.topDictIndex[0]
    chars = top.CharStrings
    chars.charStringsIndex.append(pen.getCharString(top.Private, top.GlobalSubrs))
    chars.charStrings[name] = len(chars.charStringsIndex) - 1
    top.charset.append(name)
    font["hmtx"][name] = font["hmtx"][source]
    for table in font["cmap"].tables:
        if table.isUnicode():
            table.cmap[ord(char)] = name


def main(source, out):
    font = TTFont(source)
    font.getGlyphOrder()
    add(font, "ğ", "gbreve", "g", 0)
    add(font, "Ğ", "Gbreve", "G", 180)
    font.setGlyphOrder(font["CFF "].cff.topDictIndex[0].charset)
    options = subset.Options(layout_features=["kern"], name_IDs=["*"], notdef_outline=True)
    keep = subset.Subsetter(options)
    keep.populate(unicodes=[u for a, b in KEEP for u in range(a, b + 1)])
    keep.subset(font)
    font.save(out)


if __name__ == "__main__":
    main(*sys.argv[1:3])
