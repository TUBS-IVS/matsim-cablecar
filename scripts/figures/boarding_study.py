"""Rebuild the README boarding figures from the feeder and sensitivity study outputs."""

import csv
from pathlib import Path

import neon
import numpy as np
from matplotlib.patches import Patch


ROOT = Path(__file__).resolve().parents[2]
RESULTS = ROOT / "scenarios/flesser-bus-mdg/results"
IMAGES = ROOT / "docs/img"
RULES = (("fifo", "FIFO · capacity only", neon.WHITE, "-"),
         ("step", "Step rule", neon.AMBER, ":"), ("random", "Random, no pressure", neon.MAGENTA, "-"),
         ("pressure", "Default · β = 1.4", neon.CYAN, "--"))


def rows(path):
    with path.open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream))


def boarding():
    data = rows(RESULTS / "feeder-benchmark/pulses.csv")
    settings = rows(RESULTS / "feeder-benchmark/runs.csv")
    if {float(r["beta"]) for r in settings if r["model"] == "pressure"} != {1.4}:
        raise ValueError("The default queue chart requires pressure runs with beta = 1.4")
    fig = neon.card(7.5, 9.8, "How quickly does the queue clear?",
                    "Eight-seat cabins. One feeder every five minutes. Same timetable and seed (4711).",
                    "Queue length after boarding starts at each instant. Vertical guides mark feeder arrivals.")
    for feeder, bottom, title, end, unit in (("bus", .66, "Bus   ·   20 transfers per arrival", 60, 1),
                                              ("brt", .375, "BRT   ·   50 transfers per arrival", 120, 1),
                                              ("metro", .09, "Metro   ·   225 transfers per arrival", 900, 60)):
        ax = fig.add_axes([.12, bottom, .81, .17])
        neon.style_axes(ax)
        ax.set_title(title, loc="left", fontsize=12, weight="bold", pad=9)
        for mode, label, color, style in RULES:
            samples = sorted((float(r["elapsed_s"]), int(r["waiting"])) for r in data if r["feeder"] == feeder
                             and r["model"] == mode and float(r["headway_min"]) == 5 and int(r["seed"]) == 4711)
            times, counts = np.asarray(samples).T
            ax.step(times / unit, counts, where="post", label=label, color=color, ls=style,
                    lw=4 if mode == "fifo" else 1.7)
            if mode == "fifo":
                first_clear = times[(times > times[counts > 0][0]) & (counts == 0)][0]
                ax.text(.99, .96, f"FIFO clears the first wave at +{first_clear:g} s",
                        transform=ax.transAxes, ha="right", va="top", fontsize=9, color=neon.WHITE,
                        bbox=dict(facecolor=neon.BG, edgecolor="none", pad=2))
        for t in range(0, end, 300):
            ax.axvline(t/unit, color=neon.TEXT2, lw=.7, ls=":", zorder=0)
        ax.set(xlim=(0, end/unit), ylim=(0, None), ylabel="People waiting",
               xticks=np.linspace(0, end/unit, 5 if unit == 1 else 4),
               xlabel="Seconds after 07:30" if unit == 1 else "Minutes after 07:30")
        if feeder == "bus":
            ax.set(ylim=(-.5, 20), yticks=[0, 5, 10, 15, 20])
    fig.legend(*ax.get_legend_handles_labels(), loc="center", bbox_to_anchor=(.5, .89), ncols=2, fontsize=9.5)
    neon.save(fig, IMAGES / "boarding-queues.png", glow=False)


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
    fifo = fifo_references()["metro"]
    ax.axhline(float(fifo["p95_wait_min"]), color=neon.WHITE, ls=":", lw=1.5,
               label="FIFO · capacity only")
    ax.legend(loc="upper right", fontsize=8)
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


def fifo_references():
    return {r["feeder"]: r for r in rows(RESULTS / "sensitivity/fifo-reference.csv")
            if r["model"] == "fifo" and float(r["headway_min"]) == 5 and int(r["seed"]) == 4711}


def occupancy_and_deferrals():
    directory = RESULTS / "sensitivity"
    records = rows(directory / "runs.csv") + rows(directory / "pressure-limit.csv")
    selected = [r for r in records if r["model"] != "step" and float(r["headway_min"]) == 5
                and float(r["alpha"]) == 2.6 and float(r["gamma"]) == 4]
    betas = sorted({float(r["beta"]) for r in selected})
    x = np.arange(len(betas))
    control_x = x[-1] + 1.7
    reference = fifo_references()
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
                ax.annotate(f"{means[-1]:.1f}%", (x[-1], means[-1]), xytext=(5, 1),
                            textcoords="offset points", color=colour, va="center", fontsize=8)
            baseline = 100 * int(reference[feeder][numerator]) / int(reference[feeder][denominator])
            offset = {"bus": -.18, "brt": 0, "metro": .18}[feeder]
            ax.plot(control_x + offset, baseline, marker=marker, color=colour, clip_on=False, zorder=4)
        ax.axvline(x[-1]+.85, color=neon.TEXT2, lw=.7, ls=":")
        ax.set(xticks=[*x, control_x], xticklabels=[*["1.4\ndefault" if beta == 1.4 else f"{beta:g}" for beta in betas], "FIFO"],
               xlim=(-.15, control_x+.5), ylim=(0, limit), ylabel="Share (%)",
               xlabel="Stochastic queue pressure β    ·    FIFO = capacity only")
    fig.legend(*ax.get_legend_handles_labels(), loc="center", bbox_to_anchor=(.46, .855), ncols=3, fontsize=9)
    fig.text(.05, .09, "At β = 320, every place is accepted when someone is waiting behind the queue head.",
             color=neon.TEXT, fontsize=9)
    fig.text(.05, .055, "Lines average five stochastic runs. Separate FIFO markers show sharing disabled at seed 4711.",
             color=neon.TEXT2, fontsize=8)
    neon.save(fig, IMAGES / "boarding-occupancy.png", glow=False)


if __name__ == "__main__":
    neon.setup()
    boarding()
    sensitivity()
    occupancy_and_deferrals()
