"""Draw the Grid README figure from a completed RunCablecarGrid output."""

from __future__ import annotations

import argparse
import csv
import xml.etree.ElementTree as ET
from pathlib import Path

import neon
from matplotlib.collections import LineCollection
from matplotlib.lines import Line2D
from matplotlib.ticker import MaxNLocator


def xy(element):
    return float(element.attrib["x"]), float(element.attrib["y"])


def draw_network(ax, inputs: Path, run: Path):
    network = ET.parse(inputs / "network.xml")
    nodes = {node.attrib["id"]: xy(node) for node in network.findall("nodes/node")}
    links = {link.attrib["id"]: tuple(sorted((link.attrib["from"], link.attrib["to"])))
             for link in network.findall("links/link")}
    schedule = ET.parse(inputs / "transitSchedule.xml")

    def draw_links(pairs, color, width, style="solid"):
        segments = [(nodes[a], nodes[b]) for a, b in sorted(set(pairs))]
        ax.add_collection(LineCollection(segments, colors=color, linewidths=width, linestyles=style))

    draw_links(links.values(), neon.AXIS, 0.9)
    for line, color, style in (("Blue Line", neon.VIOLET, "solid"),
                               ("direct", neon.TEXT2, "dashed"),
                               ("feeder", neon.AMBER, "dashed")):
        route_links = schedule.findall(f"transitLine[@id='{line}']/transitRoute/route/link")
        draw_links((links[link.attrib["refId"]] for link in route_links), color, 1.5, style)

    cablecar = ET.parse(run / "output_cablecar.xml")
    stations = {station.attrib["id"]: station for station in cablecar.findall("station")}
    for section in cablecar.findall("line[@id='L1']/section"):
        vertices = section.findall("geometry/vertex")
        if vertices:
            path = [xy(stations[v.attrib["station"]]) if "station" in v.attrib else xy(v)
                    for v in vertices]
        else:
            path = [xy(stations[section.attrib[end]]) for end in ("from", "to")]
        ax.plot(*zip(*path), color=neon.BG, lw=5.0, zorder=3)
        ax.plot(*zip(*path), color=neon.CYAN, lw=2.8, zorder=4)
        for vertex in vertices:
            if vertex.find("support") is not None:
                ax.scatter(*xy(vertex), marker="D", s=25, color=neon.CYAN, edgecolor=neon.BG, zorder=5)

    for station_id, station in stations.items():
        x, y = xy(station)
        ax.scatter(x, y, s=119, facecolor=neon.BG, edgecolor=neon.CYAN, linewidth=1.7, zorder=6)
        ax.text(x, y, station_id, color=neon.TEXT, ha="center", va="center", fontsize=8, zorder=7)
        ax.annotate(station.attrib["name"], (x, y), xytext=(0, 12), textcoords="offset points",
                    ha="center", color=neon.TEXT, fontsize=9, zorder=7)

    ax.set(xlim=(625, 4375), ylim=(760, 4190), aspect="equal")
    ax.axis("off")
    ax.plot([1060, 2060], [775, 775], color=neon.TEXT2, lw=1)
    ax.text(1560, 842, "1 km", color=neon.TEXT2, fontsize=8, ha="center")
    keys = (("Cable car L1", neon.CYAN, "-"), ("Blue Line", neon.VIOLET, "-"),
            ("Direct bus", neon.TEXT2, "--"), ("Feeder bus", neon.AMBER, "--"))
    handles = [Line2D([0], [0], color=color, linestyle=style, label=label)
               for label, color, style in keys]
    ax.legend(handles=handles, ncol=2, loc="upper center", bbox_to_anchor=(0.5, -0.05),
              fontsize=9, columnspacing=1.4)


def draw_boardings(ax, run: Path):
    path = run / "ITERS/it.0/0.cablecar_queue_per_minute.csv"
    with path.open(encoding="utf-8", newline="") as source:
        starts = {int(row["minute"]): int(row["servicesStarted"])
                  for row in csv.DictReader(source, delimiter=";")
                  if row["station"] == "A" and row["route"] == "AC" and int(row["servicesStarted"]) > 0}
    minutes = range(min(starts) - 1, max(starts) + 2)
    values = [starts.get(minute, 0) for minute in minutes]
    bars = ax.bar(minutes, values, width=0.58, color=neon.CYAN, zorder=3)
    ax.bar_label(bars, labels=[str(value) if value else "" for value in values],
                 padding=5, color=neon.TEXT, fontsize=12)
    ax.set_xticks(list(minutes), [f"{minute // 60:02}:{minute % 60:02}" for minute in minutes])
    ax.set_ylim(0, max(values) * 1.24)
    ax.yaxis.set_major_locator(MaxNLocator(nbins=5, integer=True))
    ax.set_ylabel("Passengers starting boarding")
    ax.set_xlabel("Simulation time (start of minute)")
    neon.style_axes(ax)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("grid_output", type=Path, help="Directory containing input/ and run/")
    parser.add_argument("--out", type=Path, default=Path("docs/img/grid-overview.png"))
    args = parser.parse_args()

    neon.setup()
    run = args.grid_output / "run"
    fig = neon.card(11, 5.9, "The Grid cable car in operation",
                    "Default routed profile  ·  Iteration 0  ·  Synthetic MATSim pt-tutorial network")
    fig.text(0.052, 0.825, "Network and alignment", fontsize=12, color=neon.TEXT)
    fig.text(0.558, 0.825, "Boarding at Valley toward Hill", fontsize=12, color=neon.TEXT)
    draw_network(fig.add_axes([0.036, 0.15, 0.453, 0.64]), args.grid_output / "input", run)
    draw_boardings(fig.add_axes([0.597, 0.177, 0.345, 0.585]), run)
    neon.save(fig, args.out)


if __name__ == "__main__":
    main()
