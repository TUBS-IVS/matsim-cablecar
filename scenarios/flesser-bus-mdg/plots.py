"""Plot the synthetic network, observed station queues and published area benchmarks."""

import argparse
from collections import Counter
import csv
import gzip
from pathlib import Path
import xml.etree.ElementTree as ET

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.ticker import MaxNLocator

from study import read_table
from generate import FEEDERS, FIRST_ARRIVAL, GRID, SYSTEMS


NAMES = dict(bus="Bus", artbus="Articulated bus", brt="BRT", tram="Tram", subway="Subway", rail="Commuter rail")
COLORS = dict(zip(SYSTEMS, ("#21678a", "#278079", "#854977", "#a65021")))


def scenario_plot(directory, bus_run):
    supply = ET.parse(bus_run / "output_cablecar.xml")
    network = ET.parse(GRID / "network.xml")
    xy = {n.get("id"): (float(n.get("x")) / 1000, float(n.get("y")) / 1000) for n in network.findall("nodes/node")}
    with gzip.open(bus_run / "output_transitSchedule.xml.gz", "rb") as stream:
        schedule = ET.parse(stream)
    stops = {s.get("id"): (float(s.get("x")) / 1000, float(s.get("y")) / 1000)
             for s in schedule.findall("transitStops/stopFacility")}
    fig, (map_ax, q_ax) = plt.subplots(1, 2, figsize=(12, 4.7), layout="constrained")
    for link in network.findall("links/link"):
        if "car" in link.get("modes", "").split(","):
            map_ax.plot(*zip(xy[link.get("from")], xy[link.get("to")]), color="#e2e6e8", lw=1, zorder=0)
    f, a, b = [stops[s] for s in ("F0", "cc_AB_A", "cc_AB_B")]
    map_ax.plot(*zip(f, xy["11"], xy["12"], a), color="#b75826", lw=3)
    map_ax.plot(*zip(a, b), color="#21678a", lw=3.5)
    map_ax.scatter(*zip(f, a, b), s=65, facecolor="white", edgecolor="#253b4a", linewidth=1.6, zorder=4)
    for point, label, off in [(f, "F0 · Board feeder", (10, -5)), (a, "A · Transfer queue", (-8, 24)),
                              (b, "B · Alight", (-57, 12))]:
        map_ax.annotate(label, point, xytext=off, textcoords="offset points", fontsize=9, weight="bold")
    map_ax.text(1.05, 1.48, "Feeder\n3 min 30 s", size=9, color="#92441e")
    travel = float(supply.find("line/section").get("travelTimeSeconds"))
    map_ax.text(1.76, 2.02, f"Cable car A → B\n{travel:g} s on the line", fontsize=9, color="#175a7a")
    map_ax.set(xlim=(.76, 2.85), ylim=(.78, 2.82), xlabel="Model x (km)", ylabel="Model y (km)")
    map_ax.set_aspect("equal", adjustable="box")
    map_ax.set_title("The passenger route", loc="left")
    people = read_table(bus_run / "ITERS/it.0/0.cablecar_passengers.csv.gz")
    changes = Counter()
    for p in people:
        changes[float(p["queueEntry"]) - FIRST_ARRIVAL] += 1
        changes[float(p["serviceStart"]) - FIRST_ARRIVAL] -= 1
    xs, ys, waiting = [0], [0], 0
    for t, change in sorted(changes.items()):
        if t > 300:
            break
        waiting += change
        xs.append(t / 60)
        ys.append(waiting)
    xs.append(5)
    ys.append(waiting)
    q_ax.fill_between(xs, ys, step="post", color="#dcecf2")
    q_ax.step(xs, ys, where="post", lw=1.8, color="#21678a")
    q_ax.set(xlim=(0, 5), ylim=(0, max(ys)*1.12), xlabel="Minutes after 07:30", ylabel="People waiting at station A")
    q_ax.grid(axis="y", alpha=.22)
    q_ax.set_title("First five bus arrivals", loc="left")
    fig.suptitle("Regular bus to monocable gondola", fontsize=17, weight="bold")
    fig.supxlabel("80 people per bus every minute   ·   8 seats per cabin every 8 seconds", fontsize=10)
    fig.savefig(directory / "scenario.png", dpi=180)
    plt.close(fig)


def results_plots(directory):
    with (directory / "systems.csv").open() as stream:
        summary = {(r["system"], r["feeder"]): r for r in csv.DictReader(stream)}
    with (directory / "minutes.csv").open() as stream:
        minutes = list(csv.DictReader(stream))
    feeders = [f for f in FEEDERS if ("MDG", f) in summary]
    fig, axs = plt.subplots(len(feeders), 4, figsize=(13.5, 1.74*len(feeders)+1.4),
                            sharex=True, sharey="row", layout="constrained", squeeze=False)
    for i, feeder in enumerate(feeders):
        ymax = max(int(r["max_queue"]) for r in minutes if r["feeder"] == feeder)
        for j, system in enumerate(SYSTEMS):
            ax = axs[i, j]
            row = summary[system, feeder]
            records = [r for r in minutes if (r["system"], r["feeder"]) == (system, feeder)]
            x = [int(r["minute"]) for r in records]
            q = [int(r["end_queue"]) for r in records]
            top = [int(r["max_queue"]) for r in records]
            ax.fill_between(x, q, top, color=COLORS[system], alpha=.22)
            ax.plot(x, top, color=COLORS[system], lw=.6, alpha=.65)
            ax.plot(x, q, color=COLORS[system], lw=1.45)
            ax.set_title(f"Headway {row['headway_min']} min", fontsize=8, loc="right", pad=2)
            if i == 0:
                ax.set_title(system, loc="left", fontsize=12, weight="bold", color=COLORS[system])
            if j == 0:
                ax.set_ylabel(f"{NAMES[feeder]}\n{row['load']} people/vehicle", fontsize=9)
            ax.set(xlim=(1, 60), ylim=(0, ymax * 1.08), xticks=[1, 15, 30, 45, 60])
            ax.yaxis.set_major_locator(MaxNLocator(nbins=3, integer=True))
            ax.grid(axis="y", alpha=.2)
    fig.suptitle("People waiting at station A in the peak hour", fontsize=17, weight="bold")
    fig.supxlabel("Peak-hour minute   ·   Line shows the queue at minute end. Shading extends to the maximum within the minute.",
                  fontsize=10)
    fig.savefig(directory / "queues.png", dpi=160)
    plt.close(fig)

    fig, axes = plt.subplots(1, 4, figsize=(13.5, 4.7), sharey=True, sharex=True, layout="constrained")
    for ax, system in zip(axes, SYSTEMS):
        for i, feeder in enumerate(feeders):
            r = summary[system, feeder]
            ref, end, peak = (float(r[k]) for k in ("area_thesis_table6_m2", "area_minute_end_m2", "area_event_peak_m2"))
            ax.plot([end, peak], [i, i], lw=2, color="#c5d2d7")
            ax.scatter(end, i, facecolors="white", edgecolors=COLORS[system], zorder=3)
            ax.scatter(peak, i, color=COLORS[system], zorder=3)
            ax.scatter(ref, i+.14, marker="D", s=23, color="#222", zorder=4)
        ax.set_title(system, color=COLORS[system], weight="bold")
        ax.grid(axis="x", alpha=.2)
        ax.set_yticks(range(len(feeders)), [NAMES[f] for f in feeders])
        ax.xaxis.set_major_locator(MaxNLocator(nbins=4))
    axes[0].invert_yaxis()
    fig.suptitle("Waiting area at 0.30 m² per person", fontsize=16, weight="bold")
    fig.supxlabel("Area (m²)     ◆ Flesser et al., Table 5 (rounded)     ○ MATSim peak at minute end     ● MATSim peak across all events",
                  fontsize=10)
    fig.savefig(directory / "areas.png", dpi=170)
    plt.close(fig)

    fig, axes = plt.subplots(1, 4, figsize=(13.5, 4.7), sharey=True, sharex=True, layout="constrained")
    for ax, system in zip(axes, SYSTEMS):
        ax.axvline(20, color="#ad4848", linestyle="--", lw=1.2)
        for i, feeder in enumerate(feeders):
            r = summary[system, feeder]
            avg, p95, longest = (float(r[k]) for k in ("mean_wait_min", "p95_wait_min", "max_wait_min"))
            ax.plot([avg, longest], [i, i], lw=1.6, color=COLORS[system], alpha=.5)
            ax.scatter(avg, i, facecolors="white", edgecolors=COLORS[system])
            ax.scatter(p95, i, marker="|", color=COLORS[system], s=85)
            ax.scatter(longest, i, color=COLORS[system])
        ax.set_title(system, color=COLORS[system], weight="bold")
        ax.grid(axis="x", alpha=.2)
        ax.set_yticks(range(len(feeders)), [NAMES[f] for f in feeders])
        ax.set_xlim(0, max(20, max(float(r["max_wait_min"]) for r in summary.values())) * 1.06)
    axes[0].invert_yaxis()
    fig.suptitle("Individual wait until boarding begins", fontsize=16, weight="bold")
    fig.supxlabel("Minutes     ○ Mean      | 95th percentile      ● Maximum      – – 20-minute benchmark",
                  fontsize=10)
    fig.savefig(directory / "waits.png", dpi=170)
    plt.close(fig)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--bus-run", type=Path)
    parser.add_argument("--map-only", action="store_true")
    args = parser.parse_args()
    plt.rcParams.update({"axes.spines.right": False, "axes.spines.top": False, "axes.axisbelow": True})
    bus_run = args.bus_run or args.directory / "MDG_bus/run"
    if args.map_only or args.bus_run or bus_run.is_dir():
        scenario_plot(args.directory, bus_run)
    if not args.map_only:
        results_plots(args.directory)
