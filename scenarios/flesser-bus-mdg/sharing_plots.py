"""Render the paired feeder results and the occupancy model for the same eight-place cabins."""

import argparse
import csv
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.backends.backend_pdf import PdfPages
from matplotlib.colors import LinearSegmentedColormap
from matplotlib.ticker import PercentFormatter
import numpy as np

from sharing_study import ALPHA, BETA, GAMMA, MODES, STEP


PAPER, INK, MUTED = "#FAF9F5", "#162D35", "#47616A"
COLORS = dict(fifo="#61556C", step="#273A68", random="#BE4E29", pressure="#008278")
LABELS = dict(fifo="FIFO · capacity only", step="Step rule", random="Random, no pressure", pressure="Random, with pressure")
STYLES = dict(fifo="-", step=":", random="-", pressure="--")


def rows(path):
    with path.open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream))


def matrix(table, mode, x, y):
    series = {}
    for r in table:
        if r["model"] == mode:
            series.setdefault(int(r["seed"]), {})[int(r[x])] = float(r[y])
    keys = sorted(next(iter(series.values())))
    return np.array(keys), np.array([[values[k] for k in keys] for values in series.values()])


def line(ax, x, samples, mode):
    color = COLORS[mode]
    ax.fill_between(x, samples.min(axis=0), samples.max(axis=0), color=color, alpha=.16, linewidth=0)
    ax.plot(x, samples.mean(axis=0), color=color, lw=4 if mode == "fifo" else 2,
            ls=STYLES[mode], label=LABELS[mode])


def header(fig, title, caption):
    fig.text(.075, .94, title, fontsize=25, fontweight="bold", color=INK)
    fig.text(.075, .895, caption, fontsize=11, color=MUTED)


def panel(ax, title, xlabel, ylabel):
    ax.set_title(title, loc="left", fontsize=15, pad=12, weight="bold")
    ax.set(xlabel=xlabel, ylabel=ylabel)
    ax.grid(axis="y", color="#C9D4D3", linewidth=.65)
    ax.set_axisbelow(True)


def operations(directory):
    queue, waits, occupancy = (rows(directory / name) for name in ("queues.csv", "waits.csv", "occupancies.csv"))
    seeds = len({r["seed"] for r in queue})
    fig = plt.figure(figsize=(13, 9.2))
    grid = fig.add_gridspec(2, 2, left=.08, right=.955, top=.78, bottom=.12, hspace=.60, wspace=.28,
                            height_ratios=(1.05, 1))
    q, loads, wait = fig.add_subplot(grid[0, :]), fig.add_subplot(grid[1, 0]), fig.add_subplot(grid[1, 1])
    header(fig, "How cabins clear the transfer queue",
           f"4,800 passengers  ·  60 buses in one hour  ·  8 places per cabin  ·  {seeds} matched seeds")
    q.axvspan(0, 60, color="#E4EAE7", zorder=-1)
    q.axvline(60, color=MUTED, lw=.9, ls=":")
    panel(q, "Queue at the valley station", "Time of day", "Waiting at minute end")
    panel(loads, "Cabin occupancy at departure", "Places occupied out of eight", "Share of departures")
    panel(wait, "Time until boarding starts", "Minutes after joining the queue", "Share who started boarding")
    for i, mode in enumerate(MODES):
        x, y = matrix(queue, mode, "elapsed_min", "waiting")
        line(q, x, y, mode)
        x, y = matrix(waits, mode, "wait_min", "boarded_pct")
        line(wait, x, y, mode)
        x, y = matrix(occupancy, mode, "occupancy", "departures")
        shares = 100 * y / y.sum(axis=1, keepdims=True)
        loads.bar(x + (i-1.5)*.21, shares.mean(axis=0), width=.2, color=COLORS[mode])
    q.set(xlim=(0, 150), ylim=(0, None), xticks=[0, 30, 60, 90, 120, 150],
          xticklabels=["07:30", "08:00", "08:30", "09:00", "09:30", "10:00"])
    q.text(59, q.get_ylim()[1]*.95, "Last feeder wave", ha="right", va="top", fontsize=9, color=MUTED)
    loads.set(xticks=range(9), ylim=(0, 105))
    loads.yaxis.set_major_formatter(PercentFormatter(100))
    wait.set(xlim=(0, max(int(r["wait_min"]) for r in waits if float(r["boarded_pct"]) < 100) + 2),
             ylim=(0, 102))
    wait.yaxis.set_major_formatter(PercentFormatter(100))
    fig.legend(*q.get_legend_handles_labels(), loc="upper right", bbox_to_anchor=(.963, .865),
               ncols=4, frameon=False, handlelength=2.7)
    fig.text(.08, .045, "Lines show seed means and bands show their range. Loads cover all 450 departures "
             "from 07:30 up to 08:30 per run.", fontsize=10, color=MUTED)
    return fig


def mechanism():
    fig, axes = plt.subplots(1, len(MODES), figsize=(14, 6), sharey=True)
    fig.subplots_adjust(left=.075, right=.967, top=.73, bottom=.28, wspace=.08)
    header(fig, "When is the next place accepted?",
           "Eight-seat cabin arriving with through passengers  ·  acceptance at door opening  ·  enough time to board")
    cmap = LinearSegmentedColormap.from_list("sharing", ["#FAF4DD", "#A9CFBB", "#368883", "#104459"])
    behind = np.arange(25)
    occupied = np.arange(8)[:, None]
    party, low, high = (int(STEP[k]) for k in ("partySize", "aloneUpToQueue", "fullFromQueue"))
    limit = party + np.floor((8 - party) * np.clip((behind + 1 - low) / (high - low), 0, 1))
    for ax, mode in zip(axes, MODES):
        if mode == "fifo":
            probability = np.ones((len(occupied), len(behind)))
        elif mode == "step":
            probability = (occupied < limit).astype(float)
        else:
            beta = BETA if mode == "pressure" else 0
            score = ALPHA + beta * behind / 8 - GAMMA * occupied / 7
            probability = 1 / (1 + np.exp(-score))
            probability[0] = 1
        image = ax.imshow(probability, origin="lower", aspect="auto", interpolation="nearest", cmap=cmap,
                          vmin=0, vmax=1, extent=(-.5, 24.5, .5, 8.5))
        ax.set_title(LABELS[mode], color=COLORS[mode], weight="bold", loc="left", fontsize=15, pad=12)
        ax.set(xticks=(0, 4, 8, 12, 16, 20, 24), yticks=range(1, 9))
        for col in (0, 4, 8, 16, 24):
            p = probability[-1, col]
            align = "left" if col == 0 else "right" if col == 24 else "center"
            ax.text(col, 8, f"{100*p:.0f}", ha=align, va="center", fontsize=8,
                    color="white" if p > .6 else INK, fontweight="bold")
    axes[0].set_ylabel("Next place in the cabin")
    fig.text(.52, .185, "People waiting behind the front passenger", ha="center", fontsize=11)
    bar = fig.colorbar(image, cax=fig.add_axes((.075, .075, .23, .024)), orientation="horizontal",
                       ticks=[0, .5, 1], format=PercentFormatter(1))
    bar.outline.set_visible(False)
    fig.text(.37, .077, "Numbers in the top row give the chance of accepting the last place, in percent.",
             color=MUTED, fontsize=10)
    return fig


def last_departures(directory):
    table = rows(directory / "last-departures.csv")
    seeds = sorted({int(r["seed"]) for r in table})
    times = sorted({r["departure"] for r in table})
    cases = [("fifo", seeds[0]), ("step", seeds[0]), ("random", seeds[0])] + [("pressure", seed) for seed in seeds]
    fig, ax = plt.subplots(figsize=(13, 6))
    fig.subplots_adjust(left=.22, right=.95, top=.75, bottom=.22)
    header(fig, "Cabin loads as the queue drains",
           "Passenger count per scheduled departure at station A around 08:50.")
    counts = {(r["model"], int(r["seed"]), r["departure"]): int(r["occupancy"]) for r in table}
    values = np.array([[counts[mode, seed, t] for t in times] for mode, seed in cases])
    cmap = LinearSegmentedColormap.from_list("load", ["#EEEDE8", "#AFD7C2", "#468E87", "#104459"])
    ax.imshow(values, aspect="auto", interpolation="nearest", cmap=cmap, vmin=0, vmax=8)
    for (i, j), n in np.ndenumerate(values):
        ax.text(j, i, str(n), ha="center", va="center", fontsize=13,
                color="white" if n >= 6 else INK, weight="bold")
    ax.axhline(2.5, color=PAPER, lw=4)
    ax.set_xticks(range(len(times)), times)
    ax.set_yticks(range(len(cases)), [f"{LABELS[m]}  ·  {s}" for m, s in cases])
    ax.tick_params(length=0, pad=8)
    ax.set_xlabel("Departure time", labelpad=10)
    ax.spines[["left", "bottom"]].set_visible(False)
    fig.text(.075, .07, "8 = full, 0 = empty. Each column follows the same scheduled cabin across rules.",
             color=MUTED, fontsize=10)
    return fig


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path)
    args = parser.parse_args()
    plt.rcParams.update({"figure.facecolor": PAPER, "axes.facecolor": PAPER, "text.color": INK,
                         "axes.labelcolor": INK, "axes.titlecolor": INK, "xtick.color": MUTED, "ytick.color": MUTED,
                         "axes.spines.top": False, "axes.spines.right": False, "axes.edgecolor": "#B7C7C8",
                         "font.size": 10, "savefig.dpi": 180, "pdf.fonttype": 42})
    with PdfPages(args.results / "sharing-comparison.pdf") as pdf:
        for name, figure in (("operations", operations(args.results)), ("probabilities", mechanism()),
                             ("departures", last_departures(args.results))):
            figure.savefig(args.results / f"{name}.png")
            pdf.savefig(figure)
            plt.close(figure)


if __name__ == "__main__":
    main()
