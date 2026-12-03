"""Draw the README comparison from the regular-bus example's minute-by-minute results."""

import argparse
import csv
from pathlib import Path

import neon
from matplotlib.ticker import StrMethodFormatter


ROOT = Path(__file__).resolve().parents[2]
EXAMPLE = ROOT / "scenarios/flesser-bus-mdg"


def draw(source, destination):
    with source.open(encoding="utf-8", newline="") as stream:
        rows = list(csv.DictReader(stream))
    marks = [r for r in rows if r["thesis_figure_approx"]]
    minute = [int(r["peak_minute"]) for r in rows]
    queue = [int(r["queue_at_minute_end"]) for r in rows]
    peak = [int(r["queue_max_within_minute"]) for r in rows]

    neon.setup()
    fig = neon.card(10.2, 4.65, "One full bus every minute",
                    "80 people arrive together. Eight-seat gondolas depart every eight seconds.",
                    "Regular bus to monocable gondola (MDG)   ·   Reference points read from Flesser et al. (2024), Fig. 3.")
    ax = fig.add_axes([.09, .235, .54, .52])
    neon.style_axes(ax)
    ax.fill_between(minute, queue, peak, color=neon.CYAN, alpha=.19, linewidth=0)
    neon.glow_line(ax, minute, queue, neon.CYAN, lw=1.8, glow=4)
    ax.scatter([int(r["peak_minute"]) for r in marks], [float(r["thesis_figure_approx"]) for r in marks],
               s=50, marker="D", color=neon.AMBER, edgecolors=neon.BG, linewidth=.9, zorder=6)
    ax.set(xlim=(0, 62), ylim=(0, 1320), xticks=[0, 15, 30, 45, 60], yticks=[0, 300, 600, 900, 1200],
           xlabel="Minute of the peak hour", ylabel="People waiting")
    ax.yaxis.set_major_formatter(StrMethodFormatter("{x:,.0f}"))

    fig.text(.685, .77, "Queue at minute end", fontsize=12, weight="bold")
    cols = (.685, .834, .946)
    for x, label, align, color in zip(cols, ("Minute", "MATSim", "Paper ≈"),
                                     ("left", "right", "right"), (neon.TEXT2, neon.CYAN, neon.AMBER)):
        fig.text(x, .685, label, ha=align, color=color, fontsize=9)
    for i, row in enumerate(marks):
        y = .605 - i * .093
        fig.text(cols[0], y, row["peak_minute"], color=neon.TEXT2, fontsize=11)
        fig.text(cols[1], y, f"{int(row['queue_at_minute_end']):,}", color=neon.CYAN, ha="right", fontsize=12)
        fig.text(cols[2], y, f"{int(row['thesis_figure_approx']):,}", color=neon.AMBER, ha="right", fontsize=12)
    fig.text(.685, .18, "Shading reaches the peak\nwithin each minute.", color=neon.TEXT2, fontsize=9)
    neon.save(fig, destination)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=EXAMPLE / "results/bus-queue-comparison.csv")
    parser.add_argument("--out", type=Path, default=ROOT / "docs/img/feeder-queue.png")
    args = parser.parse_args()
    draw(args.source, args.out)
