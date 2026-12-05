"""Reproduce the README comparison with peak occupancy on Valisera I (OITAF 2024, slide 22)."""

from pathlib import Path

import neon
from matplotlib.ticker import PercentFormatter
from scipy.optimize import brentq
from scipy.special import expit

CAPACITY = 10
ALPHA = 2.6
GAMMA = 4.0
PEAK_RANGE = (0.75, 0.80)
QUEUES = (12, 15, 20, 30)
OUTPUT = Path(__file__).resolve().parents[2] / "docs/img/valisera-queue-pressure.png"


def mean_occupancy(waiting, beta):
    """Expected fraction of seats taken on one empty visit with everyone already waiting."""
    load = float(waiting > 0)  # The first place is always accepted.
    for rank in range(2, min(waiting, CAPACITY) + 1):
        behind = waiting - rank
        aboard = rank - 1
        # With one draw per visit, reaching this rank implies reaching each earlier rank.
        load += expit(ALPHA + beta * behind / CAPACITY - GAMMA * aboard / (CAPACITY - 1))
    return load / CAPACITY


def matching_beta(waiting, occupancy):
    return brentq(lambda beta: mean_occupancy(waiting, beta) - occupancy, 0, 64)


def main():
    neon.setup()
    fig = neon.card(7.5, 7.5, "What queue pressure fits the Valisera gondola?",
                    "One empty 10-seat cabin, ample boarding time, α = 2.6 and γ = 4.",
                    "Occupancy source: Silvretta Montafon, OITAF 2024, slide 22. Queue lengths are assumptions.")
    load = fig.add_axes([.13, .57, .81, .22])
    neon.style_axes(load)
    load.set_title("Mean share of seats occupied", loc="left", weight="bold", pad=8)
    load.axhspan(*PEAK_RANGE, color=neon.AMBER, alpha=.19)
    load.text(30, .755, "Valisera I   75–80%", ha="right", va="bottom", color=neon.AMBER)
    waiting = range(10, 31)
    load.axhline(1, color=neon.WHITE, ls=":", lw=1.6, label="Capacity-only FIFO")
    for beta, color, style in ((0, neon.TEXT2, "-."), (1.4, neon.CYAN, "-"), (2.8, neon.MAGENTA, "--")):
        load.plot(waiting, [mean_occupancy(m, beta) for m in waiting],
                  color=color, ls=style, lw=2, label=f"β = {beta:g}")
    load.plot(15, mean_occupancy(15, 1.4), "o", color=neon.CYAN, mec=neon.BG, ms=7)
    load.set(xlim=(10, 30), ylim=(.50, 1.035), xticks=[10, 15, 20, 25, 30],
             xlabel="People waiting when the cabin opens (assumed)")
    load.yaxis.set_major_formatter(PercentFormatter(1, decimals=0))
    fig.legend(*load.get_legend_handles_labels(), loc="center", bbox_to_anchor=(.50, .855), ncols=4)

    fit = fig.add_axes([.13, .14, .81, .24])
    neon.style_axes(fit, "x")
    fit.set_title("Which β values reproduce 75–80% occupancy?", loc="left", weight="bold", pad=10)
    fit.axvline(1.4, color=neon.CYAN, lw=1, ls=":")
    midpoint = sum(PEAK_RANGE) / 2
    print("Waiting | Occupancy at beta 1.4 | Matching beta range | Beta at midpoint")
    for row, m in enumerate(QUEUES):
        lower, upper = [matching_beta(m, value) for value in PEAK_RANGE]
        center = matching_beta(m, midpoint)
        fit.hlines(row, lower, upper, color=neon.AMBER, lw=3)
        fit.plot([lower, upper], [row, row], "|", color=neon.AMBER, ms=10)
        fit.plot(center, row, "o", color=neon.AMBER, ms=5)
        fit.text(upper + .08, row, f"{lower:.2f}–{upper:.2f}", va="center")
        print(f"{m:7} | {mean_occupancy(m, 1.4):19.1%} | {lower:.2f} to {upper:.2f} | {center:.2f}")
    fit.set(xlim=(0, 3.45), ylim=(3.55, -.55), xticks=[0, .5, 1, 1.4, 2, 2.5, 3],
            yticks=range(len(QUEUES)), yticklabels=[f"{m} waiting" for m in QUEUES],
            xlabel="Queue pressure coefficient β   ·   dot marks the 77.5% midpoint")
    neon.save(fig, OUTPUT, glow=False)


if __name__ == "__main__":
    main()
