"""Render the complete feeder sensitivity atlas from validated run metrics."""

import argparse
import csv
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.backends.backend_pdf import PdfPages
from matplotlib.colors import LinearSegmentedColormap, Normalize
from matplotlib.patches import Patch, Rectangle
import numpy as np

from feeder_benchmark import DEFAULT_TRANSFERS
from sensitivity_analysis import DEFAULT, PARAMETERS, components, export, rates, read_design
from sharing_plots import INK, MUTED, PAPER
from sharing_sensitivity import DETAIL_BETAS, HEADWAYS, LEVELS, SEEDS


NAMES = {"bus": "Bus", "brt": "BRT", "metro": "Metro"}
SYMBOLS = ("α", "β", "γ")
TEAL, AMBER, BLUE, GREY = "#087F77", "#BA4A27", "#374E84", "#BEC6CA"
SEQ = LinearSegmentedColormap.from_list("load", ["#EDF5F0", "#A9D6C7", "#438F85", "#12494D"])
WARM = LinearSegmentedColormap.from_list("delay", ["#FCF2D9", "#F1BE80", "#C8663F", "#782D38"])


def number(x, digits=1):
    return f"{x:.{digits}f}".replace(".", ",")


def format_h(h):
    return f"{h:g}".replace(".", ",")


def page(title, subtitle, note):
    fig = plt.figure(figsize=(12.8, 8), layout=None)
    fig.text(.073, .935, title, size=23, weight="bold", color=INK)
    fig.text(.075, .885, subtitle, size=11, color=MUTED)
    fig.text(.075, .041, note, size=9.4, color=MUTED)
    return fig


def guides(ax):
    ax.set_axisbelow(True)
    ax.grid(axis="y", alpha=.28, lw=.7)
    ax.spines["top"].set_visible(False)
    ax.spines["right"].set_visible(False)


def mechanism():
    fig = page("Wann nimmt jemand den nächsten Platz?",
               "Modellwahrscheinlichkeit bei gleicher Einstiegsgelegenheit. Pro Spalte variiert ein Parameter.",
               "Achtergondel, genügend Einstiegszeit. Je Kabinenhalt gilt dieselbe Zufallsschwelle für alle Plätze.")
    axes = fig.subplots(2, 3)
    fig.subplots_adjust(left=.085, right=.965, bottom=.16, top=.77, wspace=.26, hspace=.65)
    for col, param in enumerate(PARAMETERS):
        axes[0, col].set_title(("α   Grundbereitschaft", "β   Schlangendruck", "γ   Abneigung gegen Fülle")[col],
                               loc="left", size=13, weight="bold")
        for value, color in zip(LEVELS[param], [BLUE, AMBER, TEAL]):
            coeffs = dict(alpha=2.6, beta=2.8, gamma=4)
            coeffs[param] = value
            for row, ax in enumerate(axes[:, col]):
                if row == 0:
                    q, n = np.arange(25), 7
                    x = q
                else:
                    q, n = 4, np.arange(8)
                    x = n + 1
                score = coeffs["alpha"] + coeffs["beta"] * q / 8 - coeffs["gamma"] * n / 7
                accept = np.where(np.asarray(n) == 0, 100, 100 / (1 + np.exp(-score)))
                ax.plot(x, accept, color=color, lw=2.1, marker="o" if row else None, ms=3,
                        label=f"{SYMBOLS[col]} = {format_h(value)}")
                ax.set(ylim=(-2, 103), yticks=[0, 25, 50, 75, 100])
                guides(ax)
        axes[0, col].set(xlabel="Wartende hinter der ersten Person", xticks=[0, 4, 8, 12, 16, 20, 24])
        axes[1, col].set(xlabel="Platznummer bei vier Wartenden dahinter", xticks=range(1, 9))
        axes[1, col].legend(loc="lower left", fontsize=8, frameon=False, handlelength=1.2)
    axes[0, 0].set_ylabel("Annahme des 8. Platzes (%)")
    axes[1, 0].set_ylabel("Annahme des Platzes (%)")
    return fig


def baselines(grid, step, fifo):
    fig = page("How queue pressure affects service",
               "At α = 2.6 and γ = 4, points average five runs. Bars span their range.",
               "Dashed lines show the step rule at each headway. Waiting-time scales vary by feeder.")
    axes = fig.subplots(2, 3)
    fig.subplots_adjust(left=.09, right=.965, bottom=.15, top=.76, wspace=.3, hspace=.43)
    for col, feeder in enumerate(NAMES):
        axes[0, col].set_title(f"{NAMES[feeder]}   ·   {DEFAULT_TRANSFERS[feeder]} transfers",
                               loc="left", weight="bold", size=14)
        for row, metric in enumerate(("p95_wait_min", "full_pct")):
            ax = axes[row, col]
            for i, (h, color) in enumerate(zip(HEADWAYS, (AMBER, BLUE, TEAL))):
                samples = grid[feeder, h][metric][1, :, 1, :]
                mean = samples.mean(axis=1)
                ax.axhline(step[feeder, h][metric], color=color, ls="--", lw=.85, alpha=.65)
                if fifo:
                    ax.plot(3 + .08 * (i - 1), float(fifo[feeder, h][metric]),
                            marker=("s", "o", "D")[i], color=color, ms=5)
                ax.errorbar(np.arange(3) + .055 * (i - 1), mean,
                            yerr=[mean - samples.min(1), samples.max(1) - mean], color=color, lw=2,
                            marker=("s", "o", "D")[i], ms=5, capsize=3, label=f"{h:g} min")
            labels = ["0", "1.4", "2.8"] + (["FIFO"] if fifo else [])
            ax.set(xticks=range(len(labels)), xticklabels=labels, xlim=(-.2, len(labels)-.75))
            ax.set_ylim(bottom=-2 if row else 0, top=102 if row else None)
            guides(ax)
            if row:
                ax.set_xlabel("Queue pressure β")
    axes[0, 0].set_ylabel("95th-percentile wait (min)")
    axes[1, 0].set_ylabel("Full occupied cabins (%)")
    fig.legend(*axes[0, 0].get_legend_handles_labels(), loc="upper right", bbox_to_anchor=(.965, .866),
               ncols=3, frameon=False, title="Feeder headway")
    return fig


def surfaces(grid, metric, h):
    wait = metric == "p95_wait_min"
    title = "Wartezeit im" if wait else "Volle Kabinen im"
    fig = page(f"{title} {format_h(h)}-Minuten-Takt",
               "Jede Zahl ist ein Mittel über fünf Zufallsstarts. Rahmen markieren die gegenwärtige Standardeinstellung.",
               ("Zellen zeigen das 95. Perzentil in Minuten. Die Farbskala reicht je Zubringer von seiner kürzesten bis zur längsten Wartezeit."
                if wait else "Zellen zeigen volle Kabinen in Prozent aller besetzten Kabinen. Die Farbskala reicht überall von 0 bis 100 %."))
    axes = fig.subplots(3, 3)
    fig.subplots_adjust(left=.16, right=.965, top=.77, bottom=.14, wspace=.26, hspace=.64)
    for row, feeder in enumerate(NAMES):
        values = grid[feeder, h][metric].mean(axis=-1)
        scale = Normalize(vmin=values.min(), vmax=values.max()) if wait else Normalize(vmin=0, vmax=100)
        cmap = WARM if wait else SEQ
        for j, ax in enumerate(axes[row]):
            matrix = values[:, j, :]
            ax.imshow(matrix, aspect="auto", cmap=cmap, norm=scale)
            if row == 0:
                ax.set_title(f"β = {format_h(LEVELS['beta'][j])}", size=14, weight="bold")
            if j == 0:
                ax.set_ylabel(f"{NAMES[feeder]}\nα", rotation=0, labelpad=25, va="center", weight="bold")
            ax.set(xticks=range(3), xticklabels=["3", "4", "5"], yticks=range(3),
                   yticklabels=[format_h(v) for v in LEVELS["alpha"]])
            if row == 2:
                ax.set_xlabel("Abneigung gegen Fülle γ")
            ax.tick_params(length=0)
            for a, g in np.ndindex(3, 3):
                value = matrix[a, g]
                ax.text(g, a, number(value, 2 if wait else 1), ha="center", va="center", weight="bold",
                        color="white" if scale(value) > .63 else INK)
            if j == DEFAULT[1]:
                ax.add_patch(Rectangle((.5, .5), 1, 1, fill=False, edgecolor="#172D42", lw=2.2))
    return fig


def drivers(grid):
    fig = page("Welche Parameter erklären die Unterschiede?",
               "Anteil an der Streuung der 27 Variantenmittel je Betriebsfall. Alle Parameterstufen sind gleich gewichtet.",
               "Die Interaktionen umfassen die drei Zweierkombinationen und das Zusammenspiel aller drei Parameter.")
    axes = fig.subplots(1, 3)
    fig.subplots_adjust(left=.165, right=.965, top=.76, bottom=.16, wspace=.16)
    colors = [BLUE, TEAL, AMBER, GREY]
    for ax, metric, label in zip(axes, ("p95_wait_min", "full_pct", "partial_wait_pct"),
                                 ("Wartezeit P95", "Volle Kabinen", "Freie Plätze trotz Schlange")):
        ax.set_title(label, size=13, loc="left", weight="bold")
        labels, y = [], []
        for row, feeder in enumerate(NAMES):
            for i, h in enumerate(HEADWAYS):
                v = components(grid[feeder, h][metric].mean(-1))
                total = sum(v.values())
                parts = [v[(d,)] for d in range(3)] + [sum(x for k, x in v.items() if len(k) > 1)]
                pos, left = 4*row + i, 0.0
                labels.append(f"{NAMES[feeder]}  ·  {format_h(h)} min")
                y.append(pos)
                for part, color in zip(parts, colors):
                    width = 100 * part / total if total else 0
                    ax.barh(pos, width, left=left, color=color, height=.77)
                    if width > 13:
                        ax.text(left + width/2, pos, number(width, 0), ha="center", va="center",
                                color=INK if color == GREY else "white", fontsize=8)
                    left += width
        ax.set(yticks=y, yticklabels=labels if ax == axes[0] else [], xlim=(0, 100),
               xticks=[0, 50, 100], xlabel="Anteil (%)")
        ax.invert_yaxis()
        ax.tick_params(axis="y", length=0)
        for s in ("top", "right", "left"):
            ax.spines[s].set_visible(False)
    fig.legend([Patch(color=c) for c in colors], ["α", "β", "γ", "Interaktionen"],
               loc="upper right", bbox_to_anchor=(.965, .86), ncols=4, frameon=False)
    return fig


def boarding(grid, step, fifo):
    fig = page("When do cabins leave partly full?",
               "Five-minute feeder headways. Stochastic runs use α = 2.6 and γ = 4. The upper panels count occupied cabins.",
               "The lower panels count passengers confirmed to have taken another cabin after a sharing closure.")
    axes = fig.subplots(2, 3)
    fig.subplots_adjust(left=.10, right=.96, top=.75, bottom=.17, hspace=.37, wspace=.26)
    colors = (TEAL, "#E4C798", AMBER)
    labels = (["FIFO"] if fifo else []) + ["Step", "β = 0", "β = 1.4", "β = 2.8"]
    x = np.arange(len(labels))
    def values(feeder, metric):
        control = [float(fifo[feeder, 5][metric])] if fifo else []
        return np.r_[control, step[feeder, 5][metric], grid[feeder, 5][metric][1, :, 1, :].mean(-1)]
    for col, feeder in enumerate(NAMES):
        ax, people = axes[:, col]
        ax.set_title(NAMES[feeder], loc="left", weight="bold")
        full = values(feeder, "full_pct")
        waiting = values(feeder, "partial_wait_pct")
        bottom = np.zeros(len(labels))
        for band, color in zip((full, 100 - full - waiting, waiting), colors):
            ax.bar(x, band, bottom=bottom, color=color, width=.7)
            bottom += band
        ax.set(ylim=(0, 101), xticks=[], yticks=[0, 50, 100])
        data = values(feeder, "confirmed_deferral_pct")
        people.bar(x, data, color=BLUE, width=.66)
        for pos, val in enumerate(data):
            people.annotate(f"{val:.2f}", (pos, val), xytext=(0, 4), textcoords="offset points", ha="center", size=9)
        people.set(xticks=x, xticklabels=labels,
                   ylim=(0, max(data)*1.24 + .03))
        for inner in (ax, people):
            guides(inner)
    axes[0, 0].set_ylabel("Share of cabins (%)")
    axes[1, 0].set_ylabel("Confirmed deferrals (%)")
    fig.legend([Patch(color=c) for c in colors], ["Full", "Partial, queue empty", "Partial, passengers waiting"],
               ncols=3, frameon=False, loc="upper right", bbox_to_anchor=(.965, .86))
    return fig


def same_last_place(directory):
    fig = page("Gleiche Chance am letzten Platz, andere Kabinenfüllung",
               "Drei Parametersätze mit α − γ = −1,4. Ohne Druck ergibt sich jedes Mal rund 20 % Annahme für den letzten Platz.",
               "Links steht die Modellgleichung. Rechts sind die Abfahrten bei 225 Umsteigern je Metro und fünf Minuten Takt ausgewertet.")
    axes = fig.subplots(1, 2)
    fig.subplots_adjust(left=.085, right=.965, top=.75, bottom=.16, wspace=.25)
    with (directory / "runs.csv").open(newline="", encoding="utf-8") as file:
        rows = [r for r in csv.DictReader(file) if r["feeder"] == "metro" and float(r["headway_min"]) == 5
                and r["model"] == "random"]
    ranks = np.arange(1, 9)
    for i, (a, g, color) in enumerate(zip(LEVELS["alpha"], LEVELS["gamma"], (BLUE, AMBER, TEAL))):
        matching = [r for r in rows if float(r["alpha"]) == a and float(r["gamma"]) == g]
        if len(matching) != len(SEEDS):
            raise ValueError(f"Missing occupancy samples for {a}, {g}")
        score = a - g * (ranks - 1) / 7
        p = 100 / (1 + np.exp(-score))
        p[0] = 100
        label = f"α = {format_h(a)}, γ = {format_h(g)}"
        axes[0].plot(ranks, p, color=color, marker="o", lw=2.2, label=label)
        shares = [[100 * int(r[f"load_{n}"])/int(r["occupied_cabins"]) for n in ranks] for r in matching]
        axes[1].bar(ranks + (i-1)*.25, np.mean(shares, axis=0), width=.23, color=color)
    for ax, title, xlabel, ylabel in zip(axes, ("Annahme nach Platznummer", "Tatsächliche Besetzung bei Abfahrt"),
                                        ("Nächster Platz", "Personen in der Kabine"),
                                        ("Annahmewahrscheinlichkeit (%)", "Anteil besetzter Kabinen (%)")):
        ax.set_title(title, loc="left", weight="bold", size=14)
        ax.set(xticks=ranks, xlabel=xlabel, ylabel=ylabel, ylim=(0, None))
        guides(ax)
    fig.legend(*axes[0].get_legend_handles_labels(), loc="upper right", bbox_to_anchor=(.96, .86),
               ncols=3, frameon=False)
    return fig


def metro_detail(directory, grid):
    detail = {}
    with (directory / "metro-detail.csv").open(newline="", encoding="utf-8") as file:
        for raw in csv.DictReader(file):
            row = rates(raw)
            key = float(row["beta"]), int(row["seed"])
            if key in detail or (row["feeder"], float(row["headway_min"]), float(row["alpha"]), float(row["gamma"])) != ("metro", 5, 2.6, 4):
                raise ValueError(f"Incorrect metro detail row {key}")
            detail[key] = row
    expected = {(b, s) for b in DETAIL_BETAS for s in SEEDS}
    if set(detail) != expected:
        raise ValueError("Incomplete metro detail")
    xs = sorted([*LEVELS["beta"], *DETAIL_BETAS])
    fig = page("Ab welchem Druck räumt die Metro-Schlange?",
               "225 Umsteiger alle fünf Minuten. α = 2,6 und γ = 4. Jede Einstellung nutzt dieselben fünf Zufallsstarts.",
               "Punkte sind die simulierten β-Werte, Bänder zeigen die Spannweite der fünf Läufe. Der Abstand auf der β-Achse ist logarithmisch ab 0,05.")
    axes = fig.subplots(1, 2)
    fig.subplots_adjust(left=.09, right=.965, top=.77, bottom=.19, wspace=.25)
    for ax, m, title, ylabel, color in zip(axes, ("p95_wait_min", "uncleared_gaps_pct"),
                                           ("Wartezeit bis zum Einstieg", "Übergreifender Rückstau"),
                                           ("95. Perzentil (min)", "Ankünfte mit Restschlange (%)"), (BLUE, AMBER)):
        series = np.array([grid["metro", 5][m][1, LEVELS["beta"].index(b), 1, :]
                           if b in LEVELS["beta"] else [float(detail[b, s][m]) for s in SEEDS] for b in xs])
        ax.fill_between(xs, series.min(1), series.max(1), color=color, alpha=.17)
        ax.plot(xs, series.mean(1), color=color, lw=2.5, marker="o", ms=5)
        ax.set_xscale("symlog", linthresh=.05, linscale=.65)
        ticks = [0, .05, .2, .7, 2.8]
        ax.set(xticks=ticks, xticklabels=[format_h(v) for v in ticks], xlabel="Schlangendruck β", ylabel=ylabel)
        ax.set_title(title, loc="left", weight="bold", size=14)
        ax.set_ylim(bottom=-2 if m == "uncleared_gaps_pct" else 0)
        if m == "uncleared_gaps_pct":
            cleared = np.flatnonzero(series.max(axis=1) == 0)
            if len(cleared):
                first = xs[cleared[0]]
                ax.annotate(f"Bei β = {format_h(first)} ist die Schlange\nvor allen 55 Folgeankünften leer.",
                            xy=(first, 0), xytext=(.52, .43), textcoords="axes fraction",
                            arrowprops=dict(arrowstyle="->", color=MUTED), fontsize=10, color=INK)
        guides(ax)
    return fig


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path)
    directory = parser.parse_args().results
    grid, step = read_design(directory)
    fifo = {}
    if (directory / "fifo-reference.csv").is_file():
        with (directory / "fifo-reference.csv").open(newline="", encoding="utf-8") as stream:
            fifo = {(r["feeder"], float(r["headway_min"])): rates(r) for r in csv.DictReader(stream)}
        if set(fifo) != set(step):
            raise ValueError("FIFO controls must cover the same feeder and headway combinations as the step rule")
    export(directory, grid, step)
    plt.rcParams.update({"figure.facecolor": PAPER, "axes.facecolor": PAPER, "text.color": INK,
                         "axes.labelcolor": INK, "axes.titlecolor": INK, "xtick.color": MUTED, "ytick.color": MUTED,
                         "axes.edgecolor": "#ADBCBB", "font.size": 10, "pdf.fonttype": 42, "savefig.dpi": 175})
    figures = [("betriebsvergleich", baselines(grid, step, fifo)), ("metro-druck", metro_detail(directory, grid)),
               ("einstieg", boarding(grid, step, fifo)), ("einfluss", drivers(grid)), ("modell", mechanism()),
               ("platzverteilung", same_last_place(directory))]
    with PdfPages(directory / "sensitivitaet.pdf") as pdf:
        for h in HEADWAYS:
            for metric, short in (("p95_wait_min", "wartezeit"), ("full_pct", "belegung")):
                figures.append((f"{short}-{h:g}min", surfaces(grid, metric, h)))
        for name, fig in figures:
            fig.savefig(directory / f"{name}.png")
            pdf.savefig(fig)
            plt.close(fig)


if __name__ == "__main__":
    main()
