"""Zeichnet die Sticker fürs Tagebuch und schreibt sie als VectorDrawable.

Aufruf:  python3 tools/stickers/build_stickers.py [vorschau.html]
Ergebnis: app/src/main/res/drawable/sticker_*.xml (100 × 100 Einheiten).

Jeder Sticker ist eine Liste von Formen. Zuerst werden alle Formen dick in
Weiß gezeichnet (der ausgestanzte Papierrand), darüber die eigentliche
Zeichnung. Neue Sticker auch in PageStickers.kt eintragen; die Namen stehen
in den Daten der Reisen und dürfen sich nicht mehr ändern.
"""
import math
import pathlib
import sys

INK, RED, OCHRE, GREEN = "#3B2B20", "#B8452F", "#E2A53F", "#4B7A54"
BLUE, SKY, CREAM, BROWN = "#457A93", "#A9CDD6", "#F8E9C6", "#96623B"
PINK, WHITE, DARK, GREY = "#E09A86", "#FFFDF6", "#2F5239", "#C9BFAE"
W = 2.6


def n(v):
    return f"{v:.2f}".rstrip("0").rstrip(".")


def circle(cx, cy, r, ry=None):
    ry = ry or r
    return (f"M{n(cx - r)},{n(cy)}a{n(r)},{n(ry)} 0 1,0 {n(2 * r)},0"
            f"a{n(r)},{n(ry)} 0 1,0 {n(-2 * r)},0z")


def rect(x, y, w, h, r=0):
    if r == 0:
        return f"M{n(x)},{n(y)}h{n(w)}v{n(h)}h{n(-w)}z"
    return (f"M{n(x + r)},{n(y)}h{n(w - 2 * r)}a{n(r)},{n(r)} 0 0,1 {n(r)},{n(r)}v{n(h - 2 * r)}"
            f"a{n(r)},{n(r)} 0 0,1 {n(-r)},{n(r)}h{n(-(w - 2 * r))}a{n(r)},{n(r)} 0 0,1 {n(-r)},{n(-r)}"
            f"v{n(-(h - 2 * r))}a{n(r)},{n(r)} 0 0,1 {n(r)},{n(-r)}z")


def poly(*pts, close=True):
    return "M" + "L".join(f"{n(x)},{n(y)}" for x, y in pts) + ("z" if close else "")


def polar(cx, cy, r, deg):
    a = math.radians(deg)
    return cx + r * math.cos(a), cy + r * math.sin(a)


def star(cx, cy, r, inner, k=5, start=-90):
    return poly(*[polar(cx, cy, r if i % 2 == 0 else inner, start + i * 180 / k) for i in range(2 * k)])


def f(path, fill, stroke=INK, width=W):
    return path, fill, stroke, width


def line(path, color=INK, width=W):
    return path, None, color, width


CLOUD = "M28,58a14,14 0 0,1 1,-28a19,19 0 0,1 36,-3a16,16 0 0,1 8,31z"

S = {}
S["heart"] = [f("M50,84C18,60 14,44 18,32C23,18 42,16 50,33C58,16 77,18 82,32C86,44 82,60 50,84z", RED),
              line("M28,36C29,31 33,28 37,28", "#F0B9A6", 4)]
S["star"] = [f(star(50, 53, 38, 17), OCHRE), line("M45,33L41,43", "#FBE3A8", 4)]
S["smile"] = [f(circle(50, 50, 34), OCHRE), f(circle(39, 43, 3.6, 5), INK, None, 0),
              f(circle(61, 43, 3.6, 5), INK, None, 0), line("M33,57C38,70 62,70 67,57", INK, 3.4),
              f(circle(30, 56, 4.5, 3), PINK, None, 0), f(circle(70, 56, 4.5, 3), PINK, None, 0)]
S["sun"] = [f(star(50, 50, 40, 27, 12), OCHRE), f(circle(50, 50, 20), "#F3C765"),
            f(circle(43, 47, 2.2), INK, None, 0), f(circle(57, 47, 2.2), INK, None, 0),
            line("M42,54C46,60 54,60 58,54")]
S["rain"] = [f(CLOUD, SKY), line("M34,67L30,77M50,67L46,80M66,67L62,77", BLUE, 4.5)]
_arms = "".join(poly((50, 50), polar(50, 50, 36, a), close=False)
                + poly(polar(*polar(50, 50, 25, a), 11, a - 45), polar(50, 50, 25, a),
                       polar(*polar(50, 50, 25, a), 11, a + 45), close=False)
                for a in range(-90, 270, 60))
S["snow"] = [line(_arms, INK, 8), line(_arms, "#8FC0D0", 4.2)]
S["rainbow"] = [f("M12,70a38,38 0 0,1 76,0h-10a28,28 0 0,0 -56,0z", RED),
                f("M22,70a28,28 0 0,1 56,0h-9a19,19 0 0,0 -38,0z", OCHRE),
                f("M31,70a19,19 0 0,1 38,0h-9a10,10 0 0,0 -20,0z", BLUE),
                f("M12,78a8,8 0 0,1 4,-14a10,10 0 0,1 18,2a7,7 0 0,1 0,12z", WHITE),
                f("M66,78a7,7 0 0,1 0,-12a10,10 0 0,1 18,-2a8,8 0 0,1 4,14z", WHITE)]
S["mountain"] = [f(poly((38, 80), (66, 30), (94, 80)), "#6E8B8E"),
                 f(poly((58.2, 44), (66, 30), (74, 44), (69, 48), (65, 43), (61, 48)), WHITE),
                 f(poly((6, 80), (38, 22), (70, 80)), GREEN),
                 f(poly((28, 40), (38, 22), (48, 40), (43, 46), (38, 39), (33, 46)), WHITE)]
S["wave"] = [f("M10,76C8,40 34,20 60,28C76,33 80,48 70,54C70,44 60,40 53,45C42,53 52,68 90,66V78H10z", BLUE),
             line("M22,70C24,50 36,38 50,37", SKY, 3.4), line("M46,72C60,76 74,74 84,72", SKY, 3.4)]
S["palm"] = [f("M22,84C28,74 72,74 78,84z", OCHRE),
             f("M45,79C50,64 50,52 47,40L54,39C58,52 57,66 54,79z", BROWN),
             f("M50,40C38,26 22,28 14,42C28,36 38,38 50,40z", GREEN),
             f("M50,40C62,26 78,28 86,42C72,36 62,38 50,40z", GREEN),
             f("M50,40C46,22 32,14 22,18C34,24 42,30 50,40z", DARK),
             f("M50,40C54,22 68,14 78,18C66,24 58,30 50,40z", DARK),
             f(circle(46, 44, 4), BROWN), f(circle(55, 45, 4), BROWN)]
S["tree"] = [f(rect(45, 74, 10, 14), BROWN), f(poly((50, 44), (76, 76), (24, 76)), DARK),
             f(poly((50, 28), (71, 56), (29, 56)), GREEN), f(poly((50, 12), (65, 37), (35, 37)), GREEN)]
S["flower"] = [line("M50,52C52,68 50,78 48,90", INK, 7), line("M50,52C52,68 50,78 48,90", GREEN, 3),
               f("M50,78C58,66 70,66 76,70C70,80 60,82 50,78z", GREEN)] + \
              [f(circle(*polar(50, 38, 16, a), 11), PINK) for a in range(-90, 270, 60)] + \
              [f(circle(50, 38, 9), OCHRE)]
S["tent"] = [f(poly((50, 24), (92, 78), (8, 78)), OCHRE), f(poly((50, 24), (64, 78), (36, 78)), CREAM),
             f(poly((50, 40), (50, 78), (38, 78)), BROWN), line("M46,18L50,24L54,18")]
S["campfire"] = [f("M50,72C28,70 28,50 38,40C39,47 43,48 44,44C44,32 50,24 58,16C57,30 72,38 72,54C72,66 62,72 50,72z", RED),
                 f("M51,71C39,69 40,58 47,51C49,55 52,54 53,47C60,53 64,69 51,71z", OCHRE),
                 f(poly((20, 70), (24, 64), (80, 80), (77, 87)), BROWN),
                 f(poly((80, 70), (76, 64), (20, 80), (23, 87)), BROWN)]
S["compass"] = [f(circle(50, 17, 7), OCHRE), f(circle(50, 55, 33), OCHRE), f(circle(50, 55, 25), CREAM),
                line("M50,33v5M50,72v5M28,55h5M67,55h5"),
                f(poly((62, 39), (55, 59), (46, 51)), RED, INK, 1.8),
                f(poly((38, 71), (55, 59), (46, 51)), WHITE, INK, 1.8)]
S["camera"] = [f("M36,32L41,22H59L64,32z", BROWN), f(rect(12, 32, 76, 46, 7), BROWN),
               f(rect(12, 42, 76, 24), CREAM), f(circle(50, 54, 18), GREY), f(circle(50, 54, 11), BLUE),
               line("M45,51C46,48 48,47 51,47", WHITE, 3), f(rect(72, 35, 9, 5, 1), OCHRE, INK, 1.8)]
S["backpack"] = [line("M40,24C40,12 60,12 60,24", INK, 5), f(rect(18, 50, 14, 26, 5), GREEN),
                 f(rect(68, 50, 14, 26, 5), GREEN), f("M26,42a24,24 0 0,1 48,0V80a6,6 0 0,1 -6,6H32a6,6 0 0,1 -6,-6z", RED),
                 f(rect(33, 56, 34, 24, 5), OCHRE), line("M33,65H67"), f(rect(46, 62, 8, 8, 1), CREAM, INK, 1.8),
                 line("M38,42H62", INK, 3.4)]
S["footprints"] = [f("M34,86C26,82 28,70 26,62C24,52 30,46 37,48C44,50 44,60 42,68C41,76 42,86 34,86z", BROWN),
                   f("M66,58C58,56 59,46 58,38C56,28 62,20 69,22C76,24 77,34 74,42C73,50 74,59 66,58z", BROWN)] + \
                  [f(circle(x, y, r), BROWN, INK, 2) for x, y, r in
                   [(25, 43, 4), (32, 39, 4), (39, 40, 3.6), (45, 44, 3.2), (58, 17, 4), (65, 13, 4), (72, 14, 3.6), (78, 19, 3.2)]]
S["pin"] = [f("M50,90C32,64 24,52 24,39a26,26 0 0,1 52,0C76,52 68,64 50,90z", RED), f(circle(50, 38, 10), CREAM)]
S["car"] = [f("M24,48L33,29H66L77,48z", SKY), line("M50,29V48"),
            f("M10,68V55a7,7 0 0,1 7,-7H81a9,9 0 0,1 9,9V68z", RED), f(circle(28, 69, 9), INK), f(circle(72, 69, 9), INK),
            f(circle(28, 69, 4), GREY, None, 0), f(circle(72, 69, 4), GREY, None, 0), f(circle(84, 56, 3), OCHRE, INK, 1.8)]
S["camper"] = [f("M10,70V32a7,7 0 0,1 7,-7H70a8,8 0 0,1 7,5L90,52V70z", CREAM), f("M10,70V52H90V70z", GREEN),
               f(rect(19, 33, 17, 13, 2), SKY), f(rect(42, 33, 17, 13, 2), SKY), f("M65,33H72L80,46H65z", SKY),
               f(circle(28, 71, 9), INK), f(circle(73, 71, 9), INK),
               f(circle(28, 71, 4), GREY, None, 0), f(circle(73, 71, 4), GREY, None, 0)]
S["train"] = [f(rect(24, 16, 52, 58, 10), RED), f(rect(31, 25, 38, 21, 4), SKY), line("M50,25V46"),
              f(rect(24, 52, 52, 7), CREAM), f(circle(34, 66, 3.6), OCHRE, INK, 1.8), f(circle(66, 66, 3.6), OCHRE, INK, 1.8),
              line("M36,75L26,88M64,75L74,88M31,82H69", INK, 4)]
S["plane"] = [f("M88,14C82,8 74,12 68,18L56,30L20,20L13,27L42,44L30,57L17,55L12,60L27,70"
                "L38,86L43,81L42,69L55,57L72,87L79,80L69,44L81,32C88,25 93,19 88,14z", "#DCE6E6"),
              line("M76,20L83,27", BLUE, 3.4), line("M56,30L69,44", INK, 1.8)]
S["boat"] = [line("M50,16V66", INK, 4), f(poly((53, 18), (82, 60), (53, 60)), CREAM), f(poly((47, 26), (47, 60), (24, 60)), RED),
             f("M12,66H88L78,84H24z", BROWN), line("M8,88C16,82 22,94 32,88C42,82 48,94 58,88C68,82 74,94 90,88", BLUE, 4)]
S["bike"] = [line(circle(26, 64, 17), INK, 4), line(circle(74, 64, 17), INK, 4),
             line("M26,64L40,38H66L50,64H26M40,38L50,64M62,28L74,64", RED, 4.4),
             line("M34,37H46M62,28H72", INK, 4.4), f(circle(50, 64, 4), OCHRE, INK, 2)]
S["coffee"] = [line("M70,46h6a10,10 0 0,1 0,22h-8", INK, 8), line("M70,46h6a10,10 0 0,1 0,22h-8", CREAM, 3),
               f("M20,40H72V62a18,18 0 0,1 -18,18H38a18,18 0 0,1 -18,-18z", CREAM), f(circle(46, 40, 26, 6), BROWN),
               f("M12,82H80C78,90 14,90 12,82z", RED), line("M36,28C30,22 42,18 36,10M52,28C46,22 58,18 52,10", BROWN, 3.4)]
S["icecream"] = [f(poly((32, 48), (68, 48), (50, 92)), OCHRE), line("M40,49L56,76M60,49L44,76", BROWN, 2),
                 f(circle(38, 38, 14), PINK), f(circle(62, 38, 14), CREAM), f(circle(50, 25, 14), "#A9C6A0"),
                 f(circle(52, 10, 4.5), RED)]
S["pizza"] = [f("M14,28C36,12 64,12 86,28L80,38C62,26 38,26 20,38z", BROWN),
              f("M20,38C38,26 62,26 80,38L50,90z", OCHRE), f(circle(42, 44, 6.5), RED), f(circle(60, 46, 6.5), RED),
              f(circle(50, 65, 6), RED), line("M50,52L53,55M36,54L38,57", GREEN, 3.4)]
S["fish"] = [f("M14,50C28,28 54,28 70,48L88,34C84,46 84,56 88,68L70,54C54,74 28,72 14,50z", BLUE),
             line("M36,36C42,44 42,56 36,65"), f(circle(27, 47, 3.4), WHITE, INK, 2),
             line("M50,44C54,46 54,48 50,50M58,48C62,50 62,52 58,54", SKY, 2.6)]
S["paw"] = [f("M50,48C62,48 74,62 72,72C70,82 60,80 50,79C40,80 30,82 28,72C26,62 38,48 50,48z", BROWN),
            f(circle(22, 48, 7.5, 9.5), BROWN), f(circle(39, 30, 8, 11), BROWN), f(circle(61, 30, 8, 11), BROWN), f(circle(78, 48, 7.5, 9.5), BROWN)]
S["arrow"] = [f("M12,66C22,38 44,30 62,34L58,20L90,42L62,64L62,50C46,46 30,52 22,72z", RED)]
S["stamp"] = [f("M22,14" + "a4,4 0 0,0 8,0" * 7 + "V86" + "a4,4 0 0,0 -8,0" * 7 + "z", CREAM),
              f(rect(29, 24, 42, 52), SKY), f(poly((29, 68), (44, 42), (54, 58), (60, 50), (71, 68), (71, 76), (29, 76)), GREEN),
              f(circle(60, 35, 5), OCHRE, INK, 2)]


def _tape(base, stripe):
    edge = "M4,40l3,4l-3,4l3,4l-3,4l3,4H93l3,-4l-3,-4l3,-4l-3,-4l3,-4z"
    marks = "".join(f"M{x},60l10,-20" for x in range(10, 86, 12))
    return [(edge, base, None, 0), (marks, None, stripe, 3.4)]


S["tape_green"] = _tape("#D98FB392", "#B34B7A54")
S["tape_red"] = _tape("#D9E3A999", "#B3B8452F")
S["tape_yellow"] = _tape("#D9F0D08A", "#B3E2A53F")

NO_BORDER = {"tape_green", "tape_red", "tape_yellow"}


def layers(name):
    shapes = S[name]
    if name not in NO_BORDER:
        for path, fill, _, width in shapes:
            yield path, "#FFFFFF" if fill else None, "#FFFFFF", (width or 0) + 8
    yield from shapes


def xml(name):
    out = ['<?xml version="1.0" encoding="utf-8"?>',
           "<!-- Tagebuch-Sticker, erzeugt mit tools/stickers/build_stickers.py. -->",
           '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           '    android:width="100dp"', '    android:height="100dp"',
           '    android:viewportWidth="100"', '    android:viewportHeight="100">']
    for path, fill, stroke, width in layers(name):
        out.append("    <path")
        attrs = [f'android:pathData="{path}"']
        if fill:
            attrs.append(f'android:fillColor="{fill}"')
        if stroke:
            attrs += [f'android:strokeColor="{stroke}"', f'android:strokeWidth="{n(width)}"',
                      'android:strokeLineCap="round"', 'android:strokeLineJoin="round"']
        out += [f"        {a}" for a in attrs]
        out[-1] += " />"
    out.append("</vector>")
    return "\n".join(out) + "\n"


def css(color):
    if color and len(color) == 9:  # #AARRGGBB -> #RRGGBBAA
        return "#" + color[3:] + color[1:3]
    return color or "none"


def svg(name):
    body = "".join(f'<path d="{p}" fill="{css(a)}" stroke="{css(s)}" stroke-width="{w}" '
                   'stroke-linecap="round" stroke-linejoin="round"/>' for p, a, s, w in layers(name))
    return f'<svg viewBox="0 0 100 100" width="130" style="filter:drop-shadow(1px 2px 1px #0005)">{body}</svg>'


if __name__ == "__main__":
    res = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/res/drawable"
    for key in S:
        (res / f"sticker_{key}.xml").write_text(xml(key), encoding="utf-8")
    print(len(S), "Sticker:", " ".join(S))
    if len(sys.argv) > 1:
        cells = "".join(f"<div>{svg(k)}<br>{k}</div>" for k in S)
        pathlib.Path(sys.argv[1]).write_text(
            "<body style='background:#efe2c6;display:grid;grid-template-columns:repeat(8,140px);"
            f"text-align:center;font:12px sans-serif'>{cells}</body>", encoding="utf-8")
