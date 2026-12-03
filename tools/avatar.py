# Generates original anime-style mood avatars (female Ghosty + male Guige) as Android vector drawables.
import os
OUT = os.path.expanduser("~/ghosty/app/src/main/res/drawable")

def p(d, fill=None, stroke=None, w=0, alpha=None, join="round"):
    a = f' android:fillColor="{fill}"' if fill else ' android:fillColor="#00000000"'
    if stroke: a += f' android:strokeColor="{stroke}" android:strokeWidth="{w}" android:strokeLineCap="round" android:strokeLineJoin="{join}"'
    if alpha: a += f' android:fillAlpha="{alpha}"'
    return f'  <path{a} android:pathData="{d}"/>\n'
def ell(cx, cy, rx, ry): return f"M{cx-rx},{cy} a{rx},{ry} 0 1,0 {2*rx},0 a{rx},{ry} 0 1,0 {-2*rx},0 Z"

STYLES = {
  "f": dict(skin="#FBEFF2", skin_sh="#EFD3DE", hair="#2B2150", hair_sh="#1A1433", hair_hi="#6E5BC4",
            iris_top="#3B2A7A", iris="#7B5CD6", iris_low="#C3B2FF", bg="#8C74E0", robe="#F1ECFA", trim="#C8344A", mouth="#B4446A"),
  "m": dict(skin="#F7E9E4", skin_sh="#E6CFC8", hair="#1C2230", hair_sh="#10141D", hair_hi="#4A6A8F",
            iris_top="#123A46", iris="#2FA3B5", iris_low="#9BF0F5", bg="#4F8FB0", robe="#20232E", trim="#3FD1C4", mouth="#9A4A55"),
}

def base(g, c):
    s = p(ell(100, 100, 98, 98), c["bg"])
    s += p(ell(100, 100, 98, 98), "#FFFFFF", alpha="0.08")
    s += p("M150,150 C176,160 186,186 170,200 L128,200 Z", "#AEEFFF", alpha="0.35")
    if g == "f":
        s += p("M36,96 C34,40 68,16 100,16 C132,16 166,40 164,96 L172,200 L28,200 Z", c["hair"])
        s += p("M46,120 C44,150 40,175 36,200 L52,200 C54,170 56,145 58,124 Z", c["hair_sh"])
        s += p("M154,120 C156,150 160,175 164,200 L148,200 C146,170 144,145 142,124 Z", c["hair_sh"])
    else:
        s += p("M48,90 C44,44 72,20 100,20 C128,20 156,44 152,90 L146,104 L54,104 Z", c["hair"])
    s += p("M87,130 L113,130 L115,160 L85,160 Z", c["skin"])
    s += p("M87,140 L113,140 L113,146 C104,150 96,150 87,146 Z", c["skin_sh"])
    s += p("M38,200 C44,166 70,154 100,157 C130,154 156,166 162,200 Z", c["robe"])
    s += p("M77,157 L100,194 L107,187 L88,156 Z", c["trim"])
    s += p("M123,157 L100,194 L93,187 L112,156 Z", c["trim"])
    if g == "f":
        s += p("M60,92 C60,62 78,48 100,48 C122,48 140,62 140,92 C140,116 126,134 100,142 C74,134 60,116 60,92 Z", c["skin"])
    else:
        s += p("M61,90 C61,60 79,46 100,46 C121,46 139,60 139,90 C139,114 128,132 100,142 C72,132 61,114 61,90 Z", c["skin"])
    s += p(ell(59, 98, 5, 8), c["skin"]) + p(ell(141, 98, 5, 8), c["skin"])
    if g == "f":
        s += p("M56,94 C52,48 78,26 100,26 C122,26 148,48 144,94 L138,74 L132,92 L124,64 L116,86 L106,58 L100,84 L92,58 L84,86 L76,64 L68,92 L62,74 Z", c["hair"])
        s += p("M62,74 L68,92 L76,64 L84,86 L92,58 L88,62 L80,80 L76,60 L68,84 Z", c["hair_sh"])
        s += p("M74,44 C84,36 96,34 108,35", stroke=c["hair_hi"], w=4)
        s += p("M118,38 C124,40 128,43 131,47", stroke=c["hair_hi"], w=3)
        s += p("M58,90 C52,118 54,140 46,160 L60,156 C64,134 66,112 66,94 Z", c["hair"])
        s += p("M142,90 C148,118 146,140 154,160 L140,156 C136,134 134,112 134,94 Z", c["hair"])
        s += p(ell(136, 46, 8, 8), "#E0405A") + p(ell(136, 46, 3.5, 3.5), "#FFD27A")
        s += p(ell(129, 41, 4, 4), "#FF8FB1") + p("M131,53 L118,70", stroke="#FFD27A", w=2.5)
    else:
        s += p("M44,60 L56,52 L52,40 L66,42 L68,28 L80,34 L90,18 L100,30 L112,18 L120,34 L134,28 L136,42 L150,40 L146,52 L158,60 L150,80 L50,80 Z", c["hair"])
        s += p("M54,92 C50,44 76,22 100,22 C126,22 152,44 146,92 L140,70 L134,84 L128,58 L118,78 L110,52 L100,74 L90,50 L84,76 L72,56 L68,84 L60,68 Z", c["hair"])
        s += p("M60,68 L68,84 L72,56 L84,76 L90,50 L86,54 L80,70 L72,52 L66,76 Z", c["hair_sh"])
        s += p("M78,40 C88,32 100,30 112,32", stroke=c["hair_hi"], w=4)
    s += p("M166,22 C177,35 177,48 166,54 C155,48 155,35 166,22 Z", "#AEEFFF", alpha="0.9")
    s += p("M166,32 C171,39 171,46 166,49 C161,46 161,39 166,32 Z", "#FFFFFF", alpha="0.8")
    return s

def eyes(g, c, look_down=0):
    s = ""
    rx, ry = (9, 12) if g == "f" else (8, 9.5)
    for cx in (82, 118):
        cy = 98 + look_down
        s += p(ell(cx, cy, rx + 2, ry + 1), "#FFFFFF")
        s += p(ell(cx, cy + 1, rx, ry), c["iris"])
        s += p(f"M{cx-rx},{cy} C{cx-rx},{cy-ry*1.1} {cx+rx},{cy-ry*1.1} {cx+rx},{cy} Z", c["iris_top"])
        s += p(ell(cx, cy + ry * 0.55, rx * 0.65, ry * 0.3), c["iris_low"], alpha="0.8")
        s += p(ell(cx, cy + 1, rx * 0.4, ry * 0.45), "#1B1230")
        s += p(ell(cx - rx * 0.35, cy - ry * 0.35, rx * 0.32, ry * 0.28), "#FFFFFF")
        s += p(ell(cx + rx * 0.4, cy + ry * 0.35, rx * 0.15, ry * 0.12), "#FFFFFF")
        lash = 4 if g == "f" else 3.2
        s += p(f"M{cx-rx-3},{cy-ry*0.55} Q{cx},{cy-ry*1.45} {cx+rx+3},{cy-ry*0.6}", stroke="#1B1230", w=lash)
        if g == "f":
            wing = 1 if cx > 100 else -1
            s += p(f"M{cx+wing*(rx+2)},{cy-ry*0.6} l{wing*4},{-3}", stroke="#1B1230", w=2.5)
        s += p(f"M{cx-9},{cy-ry-9} Q{cx},{cy-ry-13} {cx+9},{cy-ry-9}", stroke=c["hair"], w=2.5 if g == "f" else 3.2)
    return s

def hatch_blush(strong=False):
    s = ""
    for cx in (72, 128):
        s += p(ell(cx, 116, 11 if strong else 9, 5 if strong else 4), "#FF7AA2", alpha="0.7" if strong else "0.45")
        for i in range(-2, 3):
            x = cx + i * 4
            s += p(f"M{x-2},119 L{x+2},113", stroke="#E0446E", w=1.3)
    return s

def heart(cx, cy, k=1.0, col="#FF4F87"):
    return p(f"M{cx},{cy+7*k} C{cx-10*k},{cy} {cx-8*k},{cy-8*k} {cx},{cy-3*k} C{cx+8*k},{cy-8*k} {cx+10*k},{cy} {cx},{cy+7*k} Z", col)

def moods(g, c):
    m = c["mouth"]
    closed = "".join(p(f"M{cx-9},101 Q{cx},91 {cx+9},101", stroke="#1B1230", w=3.2) for cx in (82, 118))
    brows_up = "".join(p(f"M{cx-9},80 Q{cx},75 {cx+9},80", stroke=c["hair"], w=2.5) for cx in (82, 118))
    return {
      "normal": eyes(g, c) + hatch_blush() + p("M93,124 Q100,129 107,124", stroke=m, w=2.5),
      "happy": closed + brows_up + hatch_blush() + p("M89,121 Q100,136 111,121 Z", m) + p("M93,123 Q100,127 107,123 Z", "#FFFFFF"),
      "shy": eyes(g, c, 3) + hatch_blush(True) + p("M92,127 Q96,123 100,127 Q104,131 108,127", stroke=m, w=2.2)
             + p("M150,98 C152,104 150,108 147,106", stroke="#7FD3FF", w=2.2) + p(ell(149, 109, 2.2, 2.8), "#7FD3FF"),
      "pout": "".join(p(f"M{cx-11},100 Q{cx},88 {cx+11},100 Q{cx},108 {cx-11},100 Z", "#FFFFFF", stroke="#1B1230", w=2.6) for cx in (82, 118))
              + p("M70,82 L94,90 M130,82 L106,90", stroke="#1B1230", w=3.5)
              + hatch_blush(True)
              + p("M86,120 L114,120 L112,131 L88,131 Z", "#FFFFFF", stroke="#1B1230", w=2.2)
              + p("M86,125.5 L114,125.5 M93,120 L93,131 M100,120 L100,131 M107,120 L107,131", stroke="#1B1230", w=1.4)
              + p("M150,62 l6,0 m-3,-3 l0,6 M156,56 l6,0 m-3,-3 l0,6", stroke="#FF4B4B", w=3),
      "sad": eyes(g, c, 1) + p("M71,80 L92,76 M129,80 L108,76", stroke=c["hair"], w=2.5)
             + p("M77,110 C72,120 76,128 81,124 C84,119 80,114 77,110 Z", "#7FE7FF")
             + p("M123,110 C118,120 122,128 127,124 C130,119 126,114 123,110 Z", "#7FE7FF")
             + p("M93,128 Q100,121 107,128", stroke=m, w=2.5),
      "love": heart(82, 99, 1.3) + heart(118, 99, 1.3) + p(ell(78, 95, 2, 2), "#FFFFFF") + p(ell(114, 95, 2, 2), "#FFFFFF")
              + brows_up + hatch_blush(True) + p("M90,121 Q100,132 110,121", stroke=m, w=2.8)
              + heart(162, 82, 0.8) + heart(40, 70, 0.6) + heart(150, 128, 0.5),
    }

for g, c in STYLES.items():
    b = base(g, c)
    for name, face in moods(g, c).items():
        prefix = "ghosty" if g == "f" else "guige"
        xml = ('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="200dp" '
               'android:height="200dp" android:viewportWidth="200" android:viewportHeight="200">\n' + b + face + '</vector>\n')
        open(f"{OUT}/{prefix}_{name}.xml", "w").write(xml)
print("ok")
