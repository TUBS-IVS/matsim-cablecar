"""Plot the measured service levels and event-level passenger pulses of the feeder benchmark."""

import argparse
from collections import defaultdict
from pathlib import Path
from statistics import mean

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.backends.backend_pdf import PdfPages
from matplotlib.lines import Line2D
import numpy as np

from sharing_plots import COLORS, INK, LABELS, MUTED, PAPER, header, rows
from sharing_study import MODES
from study import write_rows


NAMES = {"bus": "Bus", "brt": "BRT", "metro": "Metro"}


def summarize(runs):
    groups = defaultdict(list)
    for r in runs:
        groups[r["feeder"], float(r["headway_min"]), r["model"]].append(r)
    result = []
    for (feeder, headway, mode), group in groups.items():
        metrics = dict(feeder=feeder, headway_min=headway, model=mode, runs=len(group),
                       transfers_per_vehicle=int(group[0]["transfers_per_vehicle"]),
                       transfers_in_hour=int(group[0]["completed"]))
        for field in ("mean_wait_min", "p95_wait_min", "mean_occupied_load", "max_queue", "queue_at_0830", "max_carryover"):
            values = [float(r[field]) for r in group]
            metrics[field] = mean(values)
            metrics[f"{field}_min"] = min(values)
            metrics[f"{field}_max"] = max(values)
        metrics["full_pct_of_occupied"] = mean(100 * int(r["full_cabins"]) / int(r["occupied_cabins"]) for r in group)
        gaps = sum(int(r["gaps"]) for r in group)
        metrics["cleared_gaps_pct"] = 100 * sum(int(r["cleared_gaps"]) for r in group) / gaps if gaps else ""
        result.append(metrics)
    return result


def legend(fig):
    fig.legend([Line2D([], [], color=COLORS[m], lw=2.5, ls="--" if m == "pressure" else "-") for m in MODES],
               [LABELS[m] for m in MODES], ncols=3, loc="upper right", bbox_to_anchor=(.96, .865), frameon=False)


def comparison(summary, feeders):
    fig, axes = plt.subplots(2, len(feeders), squeeze=False, figsize=(13, 8))
    fig.subplots_adjust(left=.085, right=.965, top=.73, bottom=.16, wspace=.34, hspace=.45)
    header(fig, "Wie Zubringertakt und Umsteigerzahl zusammenwirken",
           "Wartezeit und Gondelbelegung pro Betriebsfall. Die Striche an den Punkten zeigen die Spannweite der Zufallsstarts.")
    legend(fig)
    for column, feeder in enumerate(feeders):
        cases = [r for r in summary if r["feeder"] == feeder]
        headways = sorted({r["headway_min"] for r in cases}, reverse=True)
        x = np.arange(len(headways))
        axes[0, column].set_title(f"{NAMES[feeder]}  ·  {cases[0]['transfers_per_vehicle']} Umsteiger",
                                  loc="left", fontsize=14, fontweight="bold", pad=10)
        for row, field in enumerate(("p95_wait_min", "mean_occupied_load")):
            ax = axes[row, column]
            for i, mode in enumerate(MODES):
                points = sorted((r for r in cases if r["model"] == mode), key=lambda r: -r["headway_min"])
                y = np.array([r[field] for r in points])
                lo = np.array([r[field + "_min"] for r in points])
                hi = np.array([r[field + "_max"] for r in points])
                ax.errorbar(x + .055*(i-1), y, yerr=np.maximum(0, [y-lo, hi-y]), color=COLORS[mode],
                            ls="--" if mode == "pressure" else "-", marker=["s", "o", "D"][i],
                            lw=2, ms=5, capsize=3)
            ax.set(xticks=x, xticklabels=[f"{h:g}".replace(".", ",") for h in headways],
                   xlim=(-.28, max(x)+.28))
            ax.set_ylim(bottom=0, top=8.5 if row else None)
            ax.grid(axis="y", alpha=.24)
            if row:
                ax.set_xlabel("Takt in Minuten")
            if column == 0:
                ax.set_ylabel("95. Perzentil der Wartezeit (min)" if row == 0 else "Personen je besetzter Gondel")
    fig.text(.085, .057, "Wartezeit ab Eintritt in die Seilbahnschlange. Jede belegte Gondel zählt einmal. "
             "Die Wartezeitachsen sind je Zubringer skaliert.", color=MUTED, fontsize=10)
    return fig


def pulse_detail(trace, feeders):
    headway = min(float(r["headway_min"]) for r in trace)
    selected = [r for r in trace if float(r["headway_min"]) == headway]
    fig, axes = plt.subplots(len(feeders), 1, squeeze=False, figsize=(13, 8), sharex=True)
    fig.subplots_adjust(left=.12, right=.965, top=.76, bottom=.14, hspace=.68)
    header(fig, "Was zwischen zwei Ankünften passiert",
           f"Die ersten drei Intervalle im {headway:g}-Minuten-Takt. Gezählt wird ab Ankunft am Einstieg bis zum Beginn des Einsteigens.")
    legend(fig)
    for i, feeder in enumerate(feeders):
        ax = axes[i, 0]
        ax.set_title(NAMES[feeder], loc="left", fontsize=13, weight="bold", pad=5)
        for j in range(3):
            ax.axvline(j*headway, color=MUTED, alpha=.36, ls=":", lw=1)
        for mode in MODES:
            data = [r for r in selected if r["model"] == mode and r["feeder"] == feeder]
            x = [float(r["elapsed_s"])/60 for r in data]
            y = [int(r["waiting"]) for r in data]
            ax.step(x, y, where="post", color=COLORS[mode], ls="--" if mode == "pressure" else "-",
                    lw=2.5 if mode == "step" else 1.8)
        ax.set(xlim=(0, 3*headway), ylim=(0, None), ylabel="Wartende")
        ax.grid(axis="y", alpha=.2)
    axes[-1, 0].set_xlabel("Minuten seit 07:30 Uhr")
    fig.text(.12, .042, f"Einzellauf mit Zufallsstart {selected[0]['seed']}. "
             "Gepunktete Linien markieren die planmäßigen Ankünfte der Zubringer.", color=MUTED, fontsize=10)
    return fig


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path)
    directory = parser.parse_args().results
    summary = summarize(rows(directory / "runs.csv"))
    write_rows(directory / "comparison.csv", summary)
    feeders = [f for f in NAMES if any(r["feeder"] == f for r in summary)]
    plt.rcParams.update({"figure.facecolor": PAPER, "axes.facecolor": PAPER, "text.color": INK,
                         "axes.labelcolor": INK, "axes.titlecolor": INK, "xtick.color": MUTED, "ytick.color": MUTED,
                         "axes.spines.top": False, "axes.spines.right": False, "axes.edgecolor": "#B7C7C8",
                         "font.size": 10, "savefig.dpi": 180, "pdf.fonttype": 42})
    with PdfPages(directory / "benchmark.pdf") as pdf:
        for name, fig in (("comparison", comparison(summary, feeders)),
                          ("pulses", pulse_detail(rows(directory / "pulses.csv"), feeders))):
            fig.savefig(directory / f"{name}.png")
            pdf.savefig(fig)
            plt.close(fig)


if __name__ == "__main__":
    main()
