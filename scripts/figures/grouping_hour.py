"""Plot one hour and the first BRT pulse at Valley from a grouping example run."""

import argparse
from bisect import bisect_right
from collections import Counter
import csv
import gzip
from pathlib import Path
import xml.etree.ElementTree as ET

import neon
import numpy as np


START = 7 * 3600 + 30 * 60
STOP = START + 3600
FACILITY = "cc_AB_A"
OUTPUT = Path(__file__).resolve().parents[2] / "docs/img/grouping-hour.png"


def read_run(run):
    config = ET.parse(run / "output_config.xml")
    module = config.find("module[@name='cablecar']")
    model = module.find("param[@name='boardingModel']")
    rule = module.find("parameterset[@type='stochasticSharing']")
    cars = ET.parse(run / "output_cablecar.xml")
    stop = cars.find("line[@id='L1']/route[@id='AB']/stop[@station='A']")
    stochastic = model.get("value") == "stochastic" if model is not None else rule is not None
    if not stochastic or stop.get("sharingRule"):
        raise ValueError("The pressure plot requires stochastic boarding at Valley")
    # A current run may use the contrib default without writing a coefficient set.
    beta = 1.4 if rule is None else float(rule.find("param[@name='beta']").attrib["value"])
    cabin_type = cars.find("line[@id='L1']").get("cabinType")
    capacity = int(cars.find(f"cabinType[@id='{cabin_type}']").get("capacity"))
    it = run / "ITERS/it.0"
    with gzip.open(it / "0.cablecar_passengers.csv.gz", "rt", encoding="utf-8", newline="") as stream:
        people = [r for r in csv.DictReader(stream, delimiter=";") if r["stopFacility"] == FACILITY]
    with (it / "0.cablecar_feeder_arrivals.csv").open(encoding="utf-8", newline="") as stream:
        buses = [r for r in csv.DictReader(stream, delimiter=";") if r["stopFacility"] == FACILITY]
    arrivals = [sum(n * int(v) for n, v in zip((3600, 60, 1), r["arrival"].split(":"))) for r in buses]
    entries = sorted(float(r["queueEntry"]) for r in people)
    starts = sorted(float(r["serviceStart"]) for r in people)
    # All riders from a BRT enter together and are visible before its first boarding.
    # At tied starts FIFO consumes one head at a time, so each has a different Q.
    pressure = [beta * (bisect_right(entries, t) - i - 1) / capacity for i, t in enumerate(starts)]
    changes = Counter(entries)
    changes.subtract(starts)
    times = np.array(sorted({START, STOP, *changes}))
    waiting = np.cumsum([changes[t] for t in times])
    recorded_loads = Counter(r["vehicle"] for r in people)
    loads = {}
    departures = []
    with gzip.open(it / "0.events.xml.gz", "rb") as stream:
        for line in stream:
            if b'cc_AB_A"' not in line:
                continue
            if b'type="cablecarStopVisitClosed"' in line:
                event = ET.fromstring(line)
                if event.get("stop") == FACILITY:
                    loads[event.get("vehicle")] = int(event.get("occupancy"))
            elif b'type="VehicleDepartsAtFacility"' in line:
                event = ET.fromstring(line)
                t = float(event.get("time"))
                if event.get("facility") == FACILITY and START <= t < STOP:
                    vehicle = event.get("vehicle")
                    load = loads[vehicle]
                    if load != recorded_loads[vehicle] or not 0 <= load <= capacity:
                        raise ValueError(f"Passenger records disagree with the load of {vehicle}")
                    departures.append((t, load))
    if not (len(arrivals) == 12 and len(people) == sum(n for _, n in departures) == 600
            and all(START <= t < STOP for t in entries + starts + arrivals)
            and min(pressure) >= 0 and min(waiting) >= 0 and waiting[-1] == 0):
        raise ValueError("Expected the complete 600-passenger, twelve-BRT example at Valley")
    return times, waiting, np.array(starts), np.array(pressure), np.array(departures).T, np.array(arrivals), capacity, beta


def plot(run, output):
    times, waiting, starts, pressure, (dep, loads), arrivals, capacity, beta = read_run(run)
    fig = neon.card(7.5, 9.5, "One hour at Valley",
                    f"{len(starts)} transfers  ·  12 BRT arrivals  ·  {capacity} places per gondola  ·  β = {beta:g}")
    fig.text(.05, .881, "07:30–08:30   /   All twelve arrivals", color=neon.TEXT, size=13, weight="bold")
    fig.text(.05, .853, f"{np.count_nonzero(loads)} of {len(loads)} departures carried passengers"
             f"   ·   {np.count_nonzero(loads == capacity)} departed full", color=neon.TEXT2, size=9)
    fig.text(.05, .462, "07:30:00–07:31:12   /   The first bus in detail", color=neon.TEXT, size=13, weight="bold")
    first_starts = starts[starts < arrivals[1]]
    fig.text(.05, .434, f"Last boarding starts at +{first_starts[-1] - START:.1f} s"
             f"   ·   Last occupied cabin departs at +{max(dep[(dep < arrivals[1]) & (loads > 0)]) - START:g} s",
             color=neon.TEXT2, size=9)
    for zoom, bottom in ((False, .55), (True, .13)):
        duration = 72 if zoom else 3600
        scale = 1 if zoom else 60
        upper = START + duration
        axes = [fig.add_axes([.16, bottom + dy, .77, .078]) for dy in (.21, .105, 0)]
        for ax, label in zip(axes, ("People\nwaiting", "Pressure\n(log odds)", "Cabin load\n(people)")):
            neon.style_axes(ax)
            ax.set_xlim(0, duration / scale)
            ax.set_ylabel(label, rotation=0, ha="right", va="center", labelpad=12, fontsize=9)
            for t in arrivals[arrivals < upper]:
                ax.axvline((t - START) / scale, color=neon.TEXT2, lw=.65, alpha=.5, ls=":", zorder=0)

        x = (times - START) / scale
        axes[0].fill_between(x, waiting, step="post", color=neon.CYAN, alpha=.18)
        axes[0].step(x, waiting, where="post", color=neon.CYAN, lw=1.5)
        axes[0].set(ylim=(-2, 53), yticks=[0, 24, 48], xticks=[])

        mask = starts < upper
        axes[1].scatter((starts[mask] - START) / scale, pressure[mask], s=10 if zoom else 4,
                        color=neon.AMBER, linewidths=0, clip_on=False)
        axes[1].set(ylim=(-.4, max(9, max(pressure) * 1.05)), yticks=[0, 4, 8], xticks=[])

        mask = dep < upper
        dx, load = (dep[mask] - START) / scale, loads[mask]
        occupied = load > 0
        axes[2].scatter(dx[~occupied], load[~occupied], marker="|", color=neon.MUTED, s=22, linewidths=.7)
        axes[2].vlines(dx[occupied], 0, load[occupied], color=neon.MAGENTA, lw=1, alpha=.6)
        axes[2].scatter(dx[occupied], load[occupied], color=neon.MAGENTA, s=20 if zoom else 6, linewidths=0)
        axes[2].set(ylim=(-.6, capacity + 2), yticks=[0, capacity // 2, capacity])
        if zoom:
            for t, n in zip(dx[occupied], load[occupied]):
                axes[2].annotate(f"{n:.0f}", (t, n), xytext=(0, 5), textcoords="offset points",
                                 ha="center", color=neon.TEXT, fontsize=9)
            axes[2].set(xticks=range(0, 73, 8), xlabel="Seconds after the first BRT arrives")
        else:
            axes[2].set(xticks=range(0, 61, 10), xticklabels=["07:30", "07:40", "07:50", "08:00",
                                                              "08:10", "08:20", "08:30"])
    fig.text(.05, .054, "Amber dots show β × people behind the head / cabin capacity at each boarding start.",
             color=neon.TEXT2, size=8.5)
    fig.text(.05, .029, "Vertical guides mark BRT arrivals. Grey ticks mark empty gondolas at departure.",
             color=neon.TEXT2, size=8.5)
    neon.save(fig, output, glow=False)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run", type=Path, help="Output directory of the packaged grouping-brt example")
    parser.add_argument("--output", type=Path, default=OUTPUT)
    args = parser.parse_args()
    neon.setup()
    plot(args.run, args.output)
