#!/usr/bin/env python3
"""Draw the documentation figures of matsim-cablecar that need no simulation run.

    python scripts/figures/make_figures.py [--out docs/img] [--only architecture,sharing-rule,los-scales]

draws architecture, sharing-rule and los-scales to --out (default docs/img). They show how the pieces fit, the
sharing rule and the Flesser scales, all from constants in this file. hero.py draws docs/img/hero.svg.

The run-based figures of docs/img (the station visit, the line, the queue, the waits, ...) are illustrations of the
Sioux Falls study; they are drawn from its runs by scripts/figures/make_figures.py in TUBS-IVS/matsim-siouxfalls-cablecar.
"""

from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
from matplotlib.patches import FancyArrowPatch

import neon
from neon import AMBER, BG, CYAN, GRID, LOS_COLOURS, LOS_GRADES, MAGENTA, MUTED, TEXT, TEXT2, VIOLET, WHITE

REPO = Path(__file__).resolve().parents[2]
FIGURES = {}


def figure(name):
    def register(fn):
        FIGURES[name] = fn
        return fn
    return register


# ---------------------------------------------------------------------------------------------------------------
# The architecture (no run data)
# ---------------------------------------------------------------------------------------------------------------

@figure("architecture")
def architecture(out: Path):
    from matplotlib.patches import FancyBboxPatch
    fig = neon.card(10, 5.4, "How the pieces fit",
                    "The cable car is a normal transit line with one small vehicle per departure. Standard MATSim parts "
                    "route and move it;\nthe extension adds the station: queue, boarding windows and service times. "
                    "Everything it measures comes from the events.",
                    "matsim-cablecar  ·  CablecarModule installs the stop handler factory and the analysis")
    ax = fig.add_axes([0.02, 0.06, 0.96, 0.72])
    ax.set_xlim(0, 100)
    ax.set_ylim(0, 56)
    ax.axis("off")

    def box(x, y, w, h, title, lines, colour, core=False):
        ax.add_patch(FancyBboxPatch((x, y), w, h, boxstyle="round,pad=0,rounding_size=1.6", facecolor=neon.PANEL,
                                    edgecolor=colour, lw=2.0 if core else 1.2, zorder=2))
        if core:
            ax.add_patch(FancyBboxPatch((x, y), w, h, boxstyle="round,pad=0,rounding_size=1.6", facecolor=colour,
                                        alpha=0.07, lw=0, zorder=2))
        ax.text(x + 1.6, y + h - 2.0, title, color=TEXT, fontsize=9.5 if core else 8.8, va="top", zorder=3)
        for k, line in enumerate(lines):
            ax.text(x + 1.6, y + h - 6.4 - k * 3.3, line, color=TEXT2, fontsize=7.2, va="top", zorder=3)

    def arrow(x0, y0, x1, y1, colour=MUTED, rad=0.0):
        ax.add_patch(FancyArrowPatch((x0, y0), (x1, y1), arrowstyle="-|>,head_length=4,head_width=2.5",
                                     connectionstyle=f"arc3,rad={rad}", color=colour, lw=1.1, zorder=1))

    box(1, 30, 17, 22, "cablecar.xml", ["stations, sections", "routes, headway", "windows, profiles",
                                        "sharing rule, area", "geometry (optional)"], TEXT2)
    box(1, 5, 17, 21, "config", ["cablecar group", "SBBPt deterministic", "qsim 1 s, 1 thread",
                                 "100 % sample"], TEXT2)
    box(22, 17, 18, 26, "CablecarSupplyBuilder", ["validates everything,", "lists every problem",
                                                  "one transit route", "per direction,", "one cabin per departure"],
        VIOLET)
    box(44, 33, 19, 19, "SwissRailRaptor", ["routes passengers", "through the line", "like any other line"], VIOLET)
    box(44, 5, 19, 24, "SBB deterministic engine", ["runs every cabin", "exactly on schedule",
                                                     "cable car stop handler:", "queue, windows,", "service times"],
        CYAN, core=True)
    box(67, 33, 15, 19, "events", ["cablecarPassenger-", "Service", "cablecarStop-", "VisitClosed"], AMBER)
    box(85.5, 33, 13.5, 19, "analysis", ["stations CSV", "per-minute CSV", "passengers CSV", "Flesser LOS"],
        LOS_COLOURS["A"])
    box(67, 5, 32, 24, "geometry and trajectories", ["cablecar_geometry.geojson: stations, alignment,",
                                                     "towers in WGS84, from cablecar.xml",
                                                     "N.cablecar_trajectories.json: every cabin",
                                                     "run from the events, kepler.gl trip format"], MAGENTA)
    arrow(18, 41, 22, 34)
    arrow(18, 15, 22, 25)
    arrow(40, 34, 44, 41)
    arrow(40, 26, 44, 19)
    arrow(53.5, 33, 53.5, 29)
    arrow(63, 17, 67, 39)
    arrow(82, 42.5, 85.5, 42.5)
    arrow(74.5, 33, 74.5, 29)
    neon.save(fig, out / "architecture.png")


# ---------------------------------------------------------------------------------------------------------------
# Rules and scales (no run data)
# ---------------------------------------------------------------------------------------------------------------

@figure("sharing-rule")
def sharing_rule(out: Path, capacity=6, party=2, alone_up_to=4, full_from=8):
    q = np.arange(0, 12)

    def limit(n):
        if n <= alone_up_to:
            return party
        if n >= full_from:
            return capacity
        return party + (capacity - party) * (n - alone_up_to) // (full_from - alone_up_to)

    lim = np.array([limit(n) for n in q])
    fig = neon.card(10, 4.6, "Sharing rule: how full does a cabin get?",
                    f"Fill limit L(q) of a {capacity}-seat cabin with partySize {party}, aloneUpToQueue {alone_up_to} "
                    f"and fullFromQueue {full_from}. While the queue is short a party keeps the cabin to\nitself; as "
                    f"the queue pressure q grows, people accept strangers. Off by default; the values are placeholders.",
                    "matsim-cablecar  ·  sharingRule in cablecar.xml, design section 5.7")
    ax = fig.add_axes([0.07, 0.14, 0.86, 0.6])
    neon.style_axes(ax)
    for (x0, x1, label) in ((-0.5, alone_up_to + 0.5, "party keeps the cabin"),
                            (alone_up_to + 0.5, full_from - 0.5, "sharing grows"),
                            (full_from - 0.5, q[-1] + 0.5, "fills up")):
        ax.text((x0 + x1) / 2, capacity + 0.75, label, color=MUTED, fontsize=8, ha="center")
        ax.axvline(x0, color=GRID, lw=0.8) if x0 > 0 else None
    ax.axhline(capacity, color=TEXT2, lw=0.8)
    ax.text(q[-1] + 0.6, capacity, f"capacity {capacity}", color=TEXT2, fontsize=7.5, va="center")
    neon.glow_line(ax, q, lim, CYAN, lw=1.8, glow=7, layers=7, drawstyle="steps-mid")
    ax.scatter(q, lim, s=26, color=CYAN, edgecolors=BG, linewidths=1.5, zorder=6)
    for n, txt in ((3, "3 waiting: 2 board,\n1 waits for the next cabin"), (6, "6 waiting: 4 board"),
                   (9, "9 waiting: the cabin fills")):
        ax.annotate(txt, xy=(n, limit(n)), xytext=(n + 0.25, limit(n) - 1.3), color=TEXT, fontsize=7.5,
                    arrowprops=dict(arrowstyle="-", color=TEXT2, lw=0.6))
    ax.set_xlim(-0.5, q[-1] + 0.5)
    ax.set_ylim(0, capacity + 1.4)
    ax.set_xticks(q)
    ax.set_yticks(range(0, capacity + 1))
    ax.set_xlabel("queue pressure q (boarded this visit + seen waiting)", fontsize=8, color=MUTED)
    ax.set_ylabel("fill limit L(q)", fontsize=8)
    neon.save(fig, out / "sharing-rule.png")


@figure("los-scales")
def los_scales(out: Path):
    fig = neon.card(10, 4.2, "Flesser level of service",
                    "Waiting time and waiting area per person, Flesser, Shalaby & Friedrich (2024), Table 3. The waiting "
                    "grades apply to trips under 60 min;\n20 min is the paper's benchmark. The required area is "
                    "0.30 m² per waiting person. On a bound the better grade applies.",
                    "matsim-cablecar  ·  FlesserLevelOfService.java")

    def ruler(ax, edges, grades, unit, xmax, marks):
        for k, grade in enumerate(grades):
            x0, x1 = edges[k], min(edges[k + 1], xmax)
            ax.barh(0, x1 - x0, left=x0, height=0.5, color=LOS_COLOURS[grade], edgecolor=BG, linewidth=2.5,
                    zorder=3)
            ax.text((x0 + x1) / 2, 0, grade, color=BG, fontsize=13, ha="center", va="center", zorder=4)
        ax.set_xticks([e for e in edges if e <= xmax])
        ax.set_xticklabels([f"{e:g}" for e in edges if e <= xmax], fontsize=7.5)
        ax.set_xlim(0, xmax)
        ax.set_ylim(-0.6, 0.75)
        ax.set_yticks([])
        neon.style_axes(ax, grid_axis=None)
        ax.spines["bottom"].set_visible(False)
        ax.set_xlabel(unit, fontsize=8, color=MUTED, labelpad=3)
        for x, label in marks:
            ax.plot([x, x], [-0.3, 0.42], color=WHITE, lw=1.2, zorder=5)
            ax.text(x, 0.47, label, color=TEXT, fontsize=7.5, ha="center", va="bottom")

    ax1 = fig.add_axes([0.07, 0.50, 0.86, 0.20])
    ruler(ax1, [0, 5, 10, 15, 20, 30, 40], LOS_GRADES, "wait (min)", 40, [(20, "benchmark 20 min")])
    ax1.text(40, -0.42, "F: 30 min and more", color=MUTED, fontsize=7, ha="right", va="top")
    ax2 = fig.add_axes([0.07, 0.15, 0.86, 0.20])
    edges = [0, 0.20, 0.30, 0.70, 0.90, 1.20, 1.60]
    ruler(ax2, edges, ["F", "E", "D", "C", "B", "A"], "area per waiting person (m²)", 1.6,
          [(0.30, "required 0.30 m²")])
    ax2.text(1.6, -0.42, "A: 1.20 m² and more", color=MUTED, fontsize=7, ha="right", va="top")
    neon.save(fig, out / "los-scales.png")

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, default=REPO / "docs" / "img")
    parser.add_argument("--only", help="comma-separated figure names (default: all of " + ", ".join(FIGURES) + ")")
    args = parser.parse_args()
    names = [n.strip() for n in args.only.split(",") if n.strip()] if args.only else list(FIGURES)
    unknown = [n for n in names if n not in FIGURES]
    if unknown:
        parser.error(f"unknown figure {', '.join(unknown)}; choose from {', '.join(FIGURES)}")
    neon.setup()
    args.out.mkdir(parents=True, exist_ok=True)
    for name in names:
        print("drawing", name)
        FIGURES[name](args.out)


if __name__ == "__main__":
    main()
