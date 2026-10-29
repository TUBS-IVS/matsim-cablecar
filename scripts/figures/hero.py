#!/usr/bin/env python3
"""Write docs/img/hero.svg: an animated neon banner of a gondola line over a city.

    python scripts/figures/hero.py

The title is converted to paths with matplotlib, so the banner looks the same without the font. The cabins move with
SMIL (animateMotion), which GitHub renders in an <img>.
"""

from __future__ import annotations

import random
from pathlib import Path

from matplotlib.font_manager import FontProperties
from matplotlib.path import Path as MplPath
from matplotlib.textpath import TextPath

import neon

W, H = 1600, 560
CYAN, MAGENTA, VIOLET, AMBER = neon.CYAN, neon.MAGENTA, "#7B61FF", neon.AMBER
OUT = Path(__file__).resolve().parents[2] / "docs" / "img" / "hero.svg"


def text_path(text: str, size: float, x: float, y: float, family: str = neon.FONT) -> tuple[str, float]:
    """SVG path data of a string with its baseline at (x, y); returns the data and the advance width."""
    tp = TextPath((0, 0), text, size=size, prop=FontProperties(family=family))
    parts = []
    verts, codes = tp.vertices, tp.codes
    i = 0
    while i < len(codes):
        code = codes[i]
        px, py = verts[i]
        if code == MplPath.MOVETO:
            parts.append(f"M{x + px:.1f} {y - py:.1f}")
            i += 1
        elif code == MplPath.LINETO:
            parts.append(f"L{x + px:.1f} {y - py:.1f}")
            i += 1
        elif code == MplPath.CURVE3:
            (cx, cy), (ex, ey) = verts[i], verts[i + 1]
            parts.append(f"Q{x + cx:.1f} {y - cy:.1f} {x + ex:.1f} {y - ey:.1f}")
            i += 2
        elif code == MplPath.CURVE4:
            (c1x, c1y), (c2x, c2y), (ex, ey) = verts[i], verts[i + 1], verts[i + 2]
            parts.append(f"C{x + c1x:.1f} {y - c1y:.1f} {x + c2x:.1f} {y - c2y:.1f} {x + ex:.1f} {y - ey:.1f}")
            i += 3
        elif code == MplPath.CLOSEPOLY:
            parts.append("Z")
            i += 1
        else:
            i += 1
    return "".join(parts), tp.get_extents().width


def rope(points: list[tuple[float, float]], sag: float) -> str:
    """Spans between supports as quadratic curves that sag in the middle."""
    d = f"M{points[0][0]:.1f} {points[0][1]:.1f}"
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2 + 2 * sag * (x1 - x0) / 400
        d += f" Q{cx:.1f} {cy:.1f} {x1:.1f} {y1:.1f}"
    return d


def main() -> None:
    rnd = random.Random(7)
    horizon = 430
    s = []
    s.append(f'<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 {W} {H}" width="{W}" height="{H}" '
             f'role="img" aria-label="matsim-cablecar: urban aerial cable cars for MATSim">')
    s.append("""<defs>
  <filter id="glow" x="-50%" y="-50%" width="200%" height="200%">
    <feGaussianBlur stdDeviation="5" result="b1"/><feGaussianBlur in="SourceGraphic" stdDeviation="14" result="b2"/>
    <feMerge><feMergeNode in="b2"/><feMergeNode in="b1"/><feMergeNode in="SourceGraphic"/></feMerge>
  </filter>
  <filter id="soft" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="2.2"/></filter>
  <radialGradient id="sky" cx="50%" cy="78%" r="70%">
    <stop offset="0" stop-color="#2B1660" stop-opacity="0.85"/>
    <stop offset="0.45" stop-color="#120B2E" stop-opacity="0.6"/>
    <stop offset="1" stop-color="#07080D" stop-opacity="0"/>
  </radialGradient>
  <linearGradient id="floor" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#FF2BD6" stop-opacity="0.55"/><stop offset="1" stop-color="#FF2BD6" stop-opacity="0"/>
  </linearGradient>
  <clipPath id="card"><rect width="1600" height="560" rx="28"/></clipPath>
</defs>""")
    s.append('<g clip-path="url(#card)">')
    s.append(f'<rect width="{W}" height="{H}" fill="{neon.BG}"/>')
    s.append(f'<rect width="{W}" height="{H}" fill="url(#sky)"/>')
    # stars
    for _ in range(90):
        x, y, r = rnd.uniform(0, W), rnd.uniform(0, horizon - 120), rnd.uniform(0.4, 1.3)
        s.append(f'<circle cx="{x:.0f}" cy="{y:.0f}" r="{r:.1f}" fill="#C9D3FF" opacity="{rnd.uniform(0.15, 0.6):.2f}">'
                 + (f'<animate attributeName="opacity" values="0.1;0.7;0.1" dur="{rnd.uniform(3, 7):.1f}s" '
                    f'begin="{rnd.uniform(0, 5):.1f}s" repeatCount="indefinite"/>' if rnd.random() < 0.25 else "")
                 + "</circle>")
    # perspective floor
    s.append('<g opacity="0.55">')
    vp = W / 2
    for k in range(-22, 23):
        x = vp + k * 150
        s.append(f'<line x1="{vp + k * 9:.0f}" y1="{horizon}" x2="{x:.0f}" y2="{H}" stroke="url(#floor)" '
                 f'stroke-width="1"/>')
    y, step = horizon + 4, 4
    while y < H:
        s.append(f'<line x1="0" y1="{y:.0f}" x2="{W}" y2="{y:.0f}" stroke="#FF2BD6" stroke-width="1" '
                 f'opacity="{min(0.6, (y - horizon) / 160):.2f}"/>')
        step *= 1.32
        y += step
    s.append("</g>")
    # skyline
    x = -10
    s.append('<g>')
    while x < W:
        w = rnd.randint(34, 92)
        h = rnd.choice([rnd.randint(40, 110), rnd.randint(80, 190)])
        if 560 < x < 1040 and rnd.random() < 0.5:
            h = rnd.randint(30, 80)
        top = horizon - h
        s.append(f'<rect x="{x}" y="{top}" width="{w - 4}" height="{h}" fill="#0B1020" stroke="#2A2560" '
                 f'stroke-width="1"/>')
        for wx in range(x + 6, x + w - 10, 9):
            for wy in range(top + 8, horizon - 6, 12):
                if rnd.random() < 0.16:
                    col = rnd.choice([CYAN, AMBER, "#B7A8FF", "#B7A8FF"])
                    s.append(f'<rect x="{wx}" y="{wy}" width="4" height="5" fill="{col}" '
                             f'opacity="{rnd.uniform(0.25, 0.75):.2f}"/>')
        x += w
    s.append(f'<line x1="0" y1="{horizon}" x2="{W}" y2="{horizon}" stroke="{MAGENTA}" stroke-width="2" '
             f'filter="url(#glow)" opacity="0.9"/>')
    s.append('</g>')
    # the line: two stations, three towers, two ropes
    supports = [(120, 318), (470, 232), (820, 268), (1170, 224), (1480, 312)]
    for (tx, ty) in supports[1:-1]:
        s.append(f'<path d="M{tx - 22} {horizon} L{tx - 5} {ty + 12} L{tx + 5} {ty + 12} L{tx + 22} {horizon} Z" '
                 f'fill="none" stroke="{VIOLET}" stroke-width="2" filter="url(#glow)" opacity="0.9"/>')
        for k in range(1, 5):
            yy = ty + 12 + k * (horizon - ty - 12) / 5
            half = 5 + 17 * k / 5
            s.append(f'<line x1="{tx - half:.0f}" y1="{yy:.0f}" x2="{tx + half:.0f}" y2="{yy:.0f}" '
                     f'stroke="{VIOLET}" stroke-width="1.2" opacity="0.6"/>')
        s.append(f'<line x1="{tx - 26}" y1="{ty + 6}" x2="{tx + 26}" y2="{ty + 6}" stroke="{VIOLET}" '
                 f'stroke-width="3" filter="url(#glow)"/>')
    for (sx, sy), label in ((supports[0], "W"), (supports[-1], "E")):
        s.append(f'<path d="M{sx - 70} {horizon} L{sx - 70} {sy + 16} L{sx - 50} {sy - 6} L{sx + 50} {sy - 6} '
                 f'L{sx + 70} {sy + 16} L{sx + 70} {horizon}" fill="#0B1020" stroke="{CYAN}" stroke-width="2.5" '
                 f'filter="url(#glow)"/>')
        s.append(f'<rect x="{sx - 46}" y="{sy + 40}" width="92" height="{horizon - sy - 40}" fill="{CYAN}" '
                 f'opacity="0.08"/>')
    upper = [(x, y) for x, y in supports]
    lower = [(x, y + 16) for x, y in supports]
    d_up, d_down = rope(upper, 26), rope(list(reversed(lower)), 26)
    s.append(f'<path d="{d_up}" fill="none" stroke="#C9F6FF" stroke-width="1.6" opacity="0.85" filter="url(#glow)"/>')
    s.append(f'<path d="{rope(lower, 26)}" fill="none" stroke="#FFD0F4" stroke-width="1.6" opacity="0.7" '
             f'filter="url(#glow)"/>')
    s.append(f'<path id="ropeUp" d="{d_up}" fill="none" stroke="none"/>')
    s.append(f'<path id="ropeDown" d="{d_down}" fill="none" stroke="none"/>')
    # cabins
    dur = 26.0
    for rid, colour, n in (("ropeUp", CYAN, 9), ("ropeDown", MAGENTA, 9)):
        for k in range(n):
            begin = -dur * k / n
            s.append(f'<g filter="url(#glow)">'
                     f'<line x1="0" y1="0" x2="0" y2="16" stroke="{colour}" stroke-width="1.6"/>'
                     f'<rect x="-15" y="16" width="30" height="26" rx="7" fill="#0B1020" stroke="{colour}" '
                     f'stroke-width="2.2"/>'
                     f'<rect x="-10" y="21" width="20" height="9" rx="2" fill="{colour}" opacity="0.55"/>'
                     f'<animateMotion dur="{dur}s" begin="{begin:.2f}s" repeatCount="indefinite" '
                     f'calcMode="paced"><mpath href="#{rid}" xlink:href="#{rid}"/></animateMotion></g>')
    # title block
    d, width = text_path("matsim-cablecar", 92, 0, 0)
    tx = (W - width) / 2
    d, _ = text_path("matsim-cablecar", 92, tx, 112)
    s.append(f'<path d="{d}" fill="none" stroke="{CYAN}" stroke-width="5" opacity="0.55" filter="url(#glow)"/>')
    s.append(f'<path d="{d}" fill="#F4FDFF" stroke="#F4FDFF" stroke-width="1.2"/>')
    sub = "urban aerial cable cars for MATSim"
    d2, w2 = text_path(sub, 30, 0, 0)
    d2, _ = text_path(sub, 30, (W - w2) / 2, 158)
    s.append(f'<path d="{d2}" fill="#AAB3C5"/>')
    s.append("</g>")
    s.append(f'<rect x="0.5" y="0.5" width="{W - 1}" height="{H - 1}" rx="28" fill="none" stroke="{neon.GRID}"/>')
    s.append("</svg>")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(s), encoding="utf-8")
    print("wrote", OUT, f"{OUT.stat().st_size / 1024:.0f} KiB")


if __name__ == "__main__":
    main()
