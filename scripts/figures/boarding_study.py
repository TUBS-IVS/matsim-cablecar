"""Rebuild the README boarding figures from the feeder and sensitivity study outputs."""

import csv
from pathlib import Path

import neon
import numpy as np
from matplotlib.patches import Patch


ROOT = Path(__file__).resolve().parents[2]
RESULTS = ROOT / "scenarios/flesser-bus-mdg/results"
IMAGES = ROOT / "docs/img"
RULES = (("step", "Step rule", neon.AMBER, ":"), ("random", "Random, no pressure", neon.MAGENTA, "-"),
         ("pressure", "Random, with pressure", neon.CYAN, "--"))


def rows(path):
    with path.open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream))


def boarding():
    data = rows(RESULTS / "feeder-benchmark/pulses.csv")
    fig = neon.card(11, 4.85, "One queue, three ways to fill a cabin",
                    "The same five-minute feeder timetable and eight-seat gondolas, with boarding rules varied at the station.",
                    "Measured at station A from queue entry until boarding starts. Seed 4711. Vertical guides mark scheduled feeder arrivals.")
    for feeder, left, title, end, unit in (("bus", .085, "20 transfers per bus", 60, 1),
                                           ("metro", .56, "225 transfers per metro", 900, 60)):
        ax = fig.add_axes([left, .26, .385, .45])
        neon.style_axes(ax)
        ax.set_title(title, loc="left", fontsize=12, weight="bold", pad=9)
        for mode, label, color, style in RULES:
            samples = sorted((float(r["elapsed_s"]), int(r["waiting"])) for r in data if r["feeder"] == feeder
                             and r["model"] == mode and float(r["headway_min"]) == 5 and int(r["seed"]) == 4711)
            times, counts = np.asarray(samples).T
            ax.step(times / unit, counts, where="post", label=label, color=color, ls=style,
                    lw=3.1 if mode == "step" else 1.65)
        for t in range(0, end, 300):
            ax.axvline(t/unit, color=neon.TEXT2, lw=.7, ls=":", zorder=0)
        ax.set(xlim=(0, end/unit), ylim=(0, None), ylabel="People waiting",
               xticks=[0, 15, 30, 45, 60] if feeder == "bus" else [0, 5, 10, 15],
               xlabel="Seconds after 07:30" if feeder == "bus" else "Minutes after 07:30")
        if feeder == "bus":
            ax.set(ylim=(0, 20), yticks=[0, 5, 10, 15, 20])
    fig.legend(*ax.get_legend_handles_labels(), loc="lower center", bbox_to_anchor=(.5, .065), ncols=3, fontsize=9)
    neon.save(fig, IMAGES / "boarding-queues.png")


def sensitivity():
    directory = RESULTS / "sensitivity"
    data = rows(directory / "runs.csv") + rows(directory / "metro-detail.csv")
    levels = {}
    for r in data:
        if (r["model"] != "step" and r["feeder"] == "metro" and float(r["headway_min"]) == 5
                and float(r["alpha"]) == 2.6 and float(r["gamma"]) == 4):
            levels.setdefault(float(r["beta"]), []).append(float(r["p95_wait_min"]))
    xs = sorted(levels)
    fig = neon.card(11, 5.0, "Where queue pressure changes the wait",
                    "Five-minute feeder service. The metro response is steep near zero pressure, then levels off.",
                    "Band spans five seeds at α = 2.6 and γ = 4. The β axis is logarithmic above 0.05. Variance uses 27 settings per feeder.")
    ax = fig.add_axes([.09, .245, .37, .465])
    neon.style_axes(ax)
    ax.set_title("Metro   ·   225 transfers per arrival", loc="left", fontsize=11, weight="bold", pad=9)
    ax.fill_between(xs, [min(levels[b]) for b in xs], [max(levels[b]) for b in xs], color=neon.CYAN, alpha=.19)
    ax.plot(xs, [np.mean(levels[b]) for b in xs], color=neon.CYAN, lw=2, marker="o", ms=4)
    ax.set_xscale("symlog", linthresh=.05, linscale=.65)
    ax.set(xticks=[0, .05, .2, .7, 2.8], xticklabels=["0", "0.05", "0.2", "0.7", "2.8"],
           ylabel="95th-percentile wait (min)", xlabel="Queue pressure β", ylim=(0, None))
    ax = fig.add_axes([.575, .245, .37, .465])
    neon.style_axes(ax, "x")
    ax.set_title("What explains the spread in wait times?", loc="left", fontsize=11, weight="bold", pad=9)
    variance = {r["feeder"]: r for r in rows(directory / "variance.csv")
                if r["metric"] == "p95_wait_min" and float(r["headway_min"]) == 5}
    colors = (neon.VIOLET, neon.CYAN, neon.AMBER, neon.TEXT2)
    for i, feeder in enumerate(("bus", "brt", "metro")):
        record = variance[feeder]
        main = [float(record[p + "_pct"]) for p in ("alpha", "beta", "gamma")]
        left = 0
        for width, color in zip([*main, 100 - sum(main)], colors):
            ax.barh(i, width, left=left, color=color, height=.54, edgecolor=neon.BG)
            if width >= 10:
                ax.text(left + width/2, i, f"{width:.0f}", ha="center", va="center", color=neon.BG, fontsize=9)
            left += width
    ax.set(xlim=(0, 100), xticks=[0, 25, 50, 75, 100], yticks=[0, 1, 2], yticklabels=["Bus", "BRT", "Metro"],
           ylim=(2.65, -.65), xlabel="Share of variation (%)")
    fig.legend([Patch(color=c) for c in colors], ["α   willingness", "β   queue pressure", "γ   crowding", "Interactions"],
               loc="lower center", bbox_to_anchor=(.57, .057), ncols=4, fontsize=8.5)
    neon.save(fig, IMAGES / "boarding-sensitivity.png", glow=False)


def occupancy_and_deferrals():
    selected = [r for r in rows(RESULTS / "sensitivity/cells.csv")
                if float(r["headway_min"]) == 5 and float(r["alpha"]) == 2.6 and float(r["gamma"]) == 4]
    fig = neon.card(11, 5.1, "Who takes the next cabin?",
                    "Five-minute feeder arrivals. Each point averages five runs with the same timetable and matched seeds.",
                    "Shading spans the five runs. Deferrals count identified passengers who later boarded another cabin after a sharing closure.")
    metrics = (("full_pct", "Occupied cabins departing full", "Occupied departures (%)", .09, 100),
               ("confirmed_deferral_pct", "Passengers taking a later cabin", "Transferring passengers (%)", .57, 25))
    for metric, title, ylabel, left, limit in metrics:
        ax = fig.add_axes([left, .26, .37, .44])
        neon.style_axes(ax)
        ax.set_title(title, fontsize=11, loc="left", weight="bold", pad=10)
        for feeder, label, colour, marker in (("bus", "Bus · 20 transfers", neon.AMBER, "o"),
                                               ("brt", "BRT · 50", neon.CYAN, "s"),
                                               ("metro", "Metro · 225", neon.MAGENTA, "^")):
            data = sorted((r for r in selected if r["feeder"] == feeder), key=lambda r: float(r["beta"]))
            beta = [float(r["beta"]) for r in data]
            ax.fill_between(beta, [float(r[metric + "_min"]) for r in data],
                            [float(r[metric + "_max"]) for r in data], color=colour, alpha=.12)
            ax.plot(beta, [float(r[metric]) for r in data], color=colour, marker=marker, lw=2, label=label)
        ax.set(xticks=[0, 1.4, 2.8], xticklabels=["0", "1.4", "2.8"], xlim=(-.13, 2.93), ylim=(0, limit),
               ylabel=ylabel, xlabel="Queue pressure β")
    fig.legend(*ax.get_legend_handles_labels(), loc="lower center", bbox_to_anchor=(.5, .068), ncols=3, fontsize=9)
    neon.save(fig, IMAGES / "boarding-occupancy.png", glow=False)


if __name__ == "__main__":
    neon.setup()
    boarding()
    sensitivity()
    occupancy_and_deferrals()
