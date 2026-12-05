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
    directory = RESULTS / "sensitivity"
    records = rows(directory / "runs.csv") + rows(directory / "pressure-limit.csv")
    selected = [r for r in records if r["model"] != "step" and float(r["headway_min"]) == 5
                and float(r["alpha"]) == 2.6 and float(r["gamma"]) == 4]
    betas = sorted({float(r["beta"]) for r in selected})
    x = np.arange(len(betas))
    fig = neon.card(7.5, 8.0, "Do all occupied cabins ever leave full?",
                    "Eight places per cabin. Bus, BRT and metro feeders arrive every five minutes.")
    metrics = (("full_cabins", "occupied_cabins", "Full cabins among occupied departures", .56, 106),
               ("confirmed_deferrals", "completed", "Passengers confirmed to have taken another cabin", .20, 25))
    for numerator, denominator, title, bottom, limit in metrics:
        ax = fig.add_axes([.11, bottom, .77, .23])
        neon.style_axes(ax)
        ax.set_title(title, fontsize=11, loc="left", weight="bold", pad=10)
        if numerator == "full_cabins":
            ax.axhline(100, color=neon.TEXT2, ls="--", lw=1.1)
            ax.text(.12, 97, "100% · every cabin full", color=neon.TEXT2, va="top", fontsize=9)
        for feeder, label, colour, marker in (("bus", "Bus · 20 riders", neon.AMBER, "o"),
                                               ("brt", "BRT · 50", neon.CYAN, "s"),
                                               ("metro", "Metro · 225", neon.MAGENTA, "^")):
            values = []
            for beta in betas:
                group = [r for r in selected if r["feeder"] == feeder and float(r["beta"]) == beta]
                if sorted(int(r["seed"]) for r in group) != list(range(4711, 4716)):
                    raise ValueError(f"Expected five matched runs for {feeder} at beta={beta}")
                values.append([100 * int(r[numerator]) / int(r[denominator]) for r in group])
            means = np.mean(values, axis=1)
            ax.fill_between(x, np.min(values, axis=1), np.max(values, axis=1), color=colour, alpha=.16)
            ax.plot(x, means, color=colour, marker=marker, lw=2, label=label)
            if numerator == "full_cabins":
                ax.annotate(f"{means[-1]:.1f}%", (x[-1], means[-1]), xytext=(8, 0), textcoords="offset points",
                            color=colour, va="center", weight="bold", annotation_clip=False)
        ax.set(xticks=x, xticklabels=[f"{beta:g}" for beta in betas], xlim=(-.15, x[-1]+.13), ylim=(0, limit),
               ylabel="Share (%)", xlabel="Tested queue pressure β")
    fig.legend(*ax.get_legend_handles_labels(), loc="center", bbox_to_anchor=(.46, .855), ncols=3, fontsize=9)
    fig.text(.05, .09, "At β = 320, every place is accepted when someone is waiting behind the queue head.",
             color=neon.TEXT, fontsize=9)
    fig.text(.05, .055, "Markers average five runs. Shading spans their range. The β settings are equally spaced on the chart.",
             color=neon.TEXT2, fontsize=8)
    neon.save(fig, IMAGES / "boarding-occupancy.png", glow=False)


if __name__ == "__main__":
    neon.setup()
    boarding()
    sensitivity()
    occupancy_and_deferrals()
