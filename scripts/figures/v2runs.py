#!/usr/bin/env python3
"""Tables of the Sioux Falls v2 runs: every cable car variant against the base run without a cable car (B6, task 36).

    python -I scripts/figures/v2runs.py --base <base run> <variant run> [<variant run> ...] [--iteration N]

The arguments are output directories of runs: the base run (made with --no-cablecar), then one directory per cable car
variant. The script compares the runs at their last iteration, which has to be the same in all of them (--iteration
picks another one that the runs wrote analysis files for), and prints one markdown section per variant to stdout, in
the order of the command line, so that docs/siouxfalls-v2-runs.md can quote the numbers. Every section has seven tables:

    Mode shares                   per mode: the base, the variant and the difference in percentage points
    Cable car line                rides, passenger-km, transfer share, share of the pt trips, most people outside
    Mode before                   the cable car trips of the line by the mode of the same trip in the first iteration
    Waits and level of service    per station and direction: boardings, mean and 95th-percentile wait, the LOS shares
                                  A to F, most people outside the waiting area
    Cable car costs and energy    cost per day, energy per day and per passenger-km
    Costs of the other pt lines   per line and for all of them: the base, the variant and the difference
    Fare revenue                  the cable car, the other pt lines and all of them: base, variant, difference

What was compared, the label of every variant and where it comes from, and every note go to stderr; stdout stays a
markdown document. It is plain ASCII, because PowerShell and cmd decode what a program writes with the OEM code page: a
redirect to a file then gives the same tables in every shell.

Where each number comes from (iteration N of a run; <id>. is its run id, absent without one). Every file is read by the
readers of runio.py, by column name and with the delimiter of the run's output config (global.defaultDelimiter), so the
columns that the script does not read, and the order of all columns, do not matter; a column that a file lacks is an
error that names the file:

    mode shares           <id>.modestats.csv in the output directory, the row of iteration N: one column per mode,
                          the share of the trips by main mode (a trip with a cable car ride is a pt trip). A mode that
                          the file of a run does not list has not occurred in that run, so its share counts as 0
    cable car line        <id>.cablecar_stats.csv in the output directory, the row of iteration N and the line: rides,
                          passengerKm, transferShare, ptTripShare (cable car trips over all pt trips), maxOutside
    mode before           <id>.cablecar_mode_shift.csv in the output directory, the rows of iteration N and the line:
                          modeBefore and cablecarTrips; the share is the trips of a mode over the trips of the line
    waits, LOS, outside   ITERS/it.N/<id>.N.cablecar_stations.csv, one row per stop facility (station and direction):
                          boardings, waitMean, waitP95, losA to losF, maxOutside. The waits and shares of a station
                          that nobody boards at are empty in the file and read n/a
    cable car costs       ITERS/it.N/<id>.N.cablecar_costs.csv, the rows with the mode cablecar, one per line: total
                          (USD per simulated day), kWh and kWhPerPassengerKm (empty without passenger-km: n/a)
    other pt lines        the same file, the rows of every other mode, one per transit line: total
    fare revenue          the same file, fareRevenue, summed over the cablecar rows, over the other rows and over all

A line that has no row in one of the two runs reads n/a there and counts as 0 in the sums.

The iteration. The last iteration is the highest one that has a cablecar_costs.csv: every run with the analysis on
writes that file, with or without a cable car, in its first and its last iteration and in every writeAnalysisInterval-th
one (the base has no stations file, which is why that file cannot tell it). It has to be the same in all runs. The base
needs its cablecar_costs.csv: a base made before the cost model existed has none, and the script stops with a message.

Persons, not agents. These runs are 100 % runs, but the script does not assume it and weights nothing. Below 100 % the
files already count the companions of an agent as persons: rides, boardings, waits, LOS shares and the maximum outside
(a companion is a row <agentId>#c<k> of the passenger file), the trips of the mode before (an agent's trip counts 1 +
the companions of its first cable car leg), and, from the cost model, the passengers and the fare revenue of the buses
(scaled to the full population). The mode shares and the share of the pt trips are ratios of the agents' trips.

The label of a variant is its run id; a run without a run id is labelled by the name of its cable car file
(cablecar.cablecarFile of its output config, without the extension), and one without either by its directory. The
labels have to differ, and none may be base, the name of the column of the base run. A note on stderr says how many
labels come from each source. The base has to be a run without a cable car: its cablecar_costs.csv has no cable car
line, and the file of every variant has one, with the lines of its cablecar_stats.csv.
"""

from __future__ import annotations

import argparse
import math
import re
import sys
from dataclasses import dataclass
from pathlib import Path, PureWindowsPath

# python -I leaves the directory of the script off sys.path; runio lives next to it
HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import pandas as pd  # noqa: E402

import runio  # noqa: E402
from runio import RunError  # noqa: E402

CABLECAR_MODE = "cablecar"  # the mode of a cable car line in cablecar_costs.csv (CostModel.CABLECAR_MODE)
BASE_LABEL = "base"  # the column of the base run
GRADES = tuple("ABCDEF")
SHARES_ADD_UP = 1e-3  # the shares of a row of modestats.csv add up to 1, up to this (a writer may round them)

MODESTATS_FILE = "modestats.csv"
STATS_FILE = "cablecar_stats.csv"
MODE_SHIFT_FILE = "cablecar_mode_shift.csv"
STATIONS_FILE = "cablecar_stations.csv"
COSTS_FILE = "cablecar_costs.csv"

# The columns that are read; every other column of these files does not matter. The ids are text (runio.TEXT_COLUMNS),
# the other columns have to be numbers: an empty cell is NaN, which a table shows as n/a.
STATS_COLUMNS = ("iteration", "line", "rides", "passengerKm", "transferShare", "ptTripShare", "maxOutside")
STATS_NUMBERS = tuple(c for c in STATS_COLUMNS if c != "line")
MODE_SHIFT_COLUMNS = ("iteration", "line", "modeBefore", "cablecarTrips")
MODE_SHIFT_NUMBERS = ("iteration", "cablecarTrips")
STATION_COLUMNS = ("station", "route", "boardings", "waitMean", "waitP95", *(f"los{g}" for g in GRADES), "maxOutside")
STATION_NUMBERS = tuple(c for c in STATION_COLUMNS if c not in ("station", "route"))
COST_COLUMNS = ("mode", "line", "total", "kWh", "kWhPerPassengerKm", "fareRevenue")
COST_NUMBERS = tuple(c for c in COST_COLUMNS if c not in ("mode", "line"))


# ---------------------------------------------------------------------------------------------------------------
# Reading the runs
# ---------------------------------------------------------------------------------------------------------------

def read(run: runio.RunDir, path: Path, columns, numbers) -> pd.DataFrame:
    """The columns of a file by name; those in numbers have to hold numbers (an empty cell is NaN)."""
    frame = runio.read_table(path, run.delimiter, columns)
    for column in numbers:
        try:
            frame[column] = pd.to_numeric(frame[column])
        except (ValueError, TypeError):
            raise RunError(f"{path}: column {column} has a cell that is not a number") from None
    return frame


def analysis_iterations(run: runio.RunDir) -> list[int]:
    """The iterations that have a cablecar_costs.csv, ascending: the file of every run with the analysis on."""
    iters = run.path / "ITERS"
    if not iters.is_dir():
        return []
    found = []
    for directory in iters.iterdir():
        match = re.fullmatch(r"it\.(\d+)", directory.name)
        if match and run.file(int(match.group(1)), COSTS_FILE).exists():
            found.append(int(match.group(1)))
    return sorted(found)


def listing(iterations: list[int]) -> str:
    """0, 10, 20, ..., 490, 500: all of them up to eight, else the first three and the last three."""
    if len(iterations) <= 8:
        return ", ".join(map(str, iterations))
    return ", ".join(map(str, iterations[:3])) + ", ..., " + ", ".join(map(str, iterations[-3:]))


def choose_iteration(runs: list[runio.RunDir], given: int | None) -> int:
    """--iteration, else the highest iteration with analysis files, which has to be the same in every run."""
    available = [analysis_iterations(run) for run in runs]
    for run, iterations in zip(runs, available):
        if not iterations:
            raise RunError(f"{run.path} has no iteration with a {COSTS_FILE} (ITERS/it.N/{run.prefix}N.{COSTS_FILE}): "
                           f"the analysis writes it in the first and the last iteration and in every "
                           f"writeAnalysisInterval-th one, in a run with a cable car and in one without, but not with "
                           f"cablecar.analysis off, not after controller.cleanItersAtEnd=delete and not in a run from "
                           f"before the cost model")
    if given is not None:
        for run, iterations in zip(runs, available):
            if given not in iterations:
                raise RunError(f"{run.path} has no {COSTS_FILE} for iteration {given}; the iterations with analysis "
                               f"files are {listing(iterations)}")
        return given
    ends = [iterations[-1] for iterations in available]
    if len(set(ends)) > 1:
        raise RunError("the runs end at different iterations (" + ", ".join(
            f"{run.path}: {end}" for run, end in zip(runs, ends)) + "); pass --iteration")
    return ends[0]


def cablecar_file_name(run: runio.RunDir) -> str | None:
    """The name of the cable car file of the run's output config (cablecar.cablecarFile), without its directory, which
    is written with the separators of the machine that ran it; None if the config has none."""
    value = run.config.get(("cablecar", "cablecarFile"))
    if value is None or value.strip() in ("", "null"):
        return None
    return PureWindowsPath(value.strip()).name or None  # PureWindowsPath knows both separators, whatever the platform


def variant_label(run: runio.RunDir) -> tuple[str, str]:
    """The label of a variant and where it comes from: the run id; without one the name of the cable car file without
    its extension; without that the name of the directory."""
    if run.prefix:
        return run.prefix[:-1], "run id"
    name = cablecar_file_name(run)
    if name:
        return PureWindowsPath(name).stem, "cable car file"
    return run.path.resolve().name, "directory name"


def mode_shares(run: runio.RunDir, iteration: int) -> dict[str, float]:
    """The share of the trips by mode at an iteration: modestats.csv, one column per mode and a row per iteration."""
    path = run.root_file(MODESTATS_FILE)
    table = runio.read_table(path, run.delimiter)
    if "iteration" not in table.columns:
        raise RunError(f"{path}: the file has no column iteration")
    modes = [c for c in table.columns if c != "iteration"]
    for column in table.columns:
        try:
            table[column] = pd.to_numeric(table[column])
        except (ValueError, TypeError):
            raise RunError(f"{path}: column {column} has a cell that is not a number") from None
    rows = table[table["iteration"] == iteration]
    if len(rows) != 1:
        raise RunError(f"{path} has {len(rows)} rows for iteration {iteration}, not one")
    shares = {mode: float(rows[mode].iloc[0]) for mode in modes}
    total = sum(shares.values())
    if not abs(total - 1) <= SHARES_ADD_UP:  # also true for a NaN
        raise RunError(f"{path}: the shares of iteration {iteration} add up to {total:g}, not to 1: is every column "
                       f"but iteration a mode?")
    return shares


@dataclass(frozen=True, eq=False)
class CablecarData:
    """What a cable car run has besides the modes and the costs: its KPI rows of the iteration and its stations."""
    stats: pd.DataFrame  # cablecar_stats.csv, one row per line
    mode_shift: pd.DataFrame  # cablecar_mode_shift.csv, rows per line and mode before
    stations: pd.DataFrame  # cablecar_stations.csv, one row per stop facility


@dataclass(frozen=True, eq=False)
class RunData:
    """One iteration of a run: what the tables read."""
    run: runio.RunDir
    iteration: int
    sample: float
    seed: str
    cablecar_file: str | None
    modes: dict  # the share of the trips by mode
    costs: pd.DataFrame  # cablecar_costs.csv, one row per line
    cablecar: CablecarData | None  # None in a run without a cable car


@dataclass(frozen=True, eq=False)
class Variant:
    data: RunData
    label: str
    source: str  # where the label comes from: run id, cable car file or directory name


@dataclass(frozen=True, eq=False)
class Comparison:
    iteration: int
    base: RunData
    variants: list


def rows_of(frame: pd.DataFrame, iteration: int) -> pd.DataFrame:
    return frame[frame["iteration"] == iteration]


def load_cablecar(run: runio.RunDir, iteration: int, cost_lines: set) -> CablecarData:
    """The KPI rows of the iteration, which have to be about the lines that the costs name, and the stations file."""
    stats_path = run.root_file(STATS_FILE)
    stats = rows_of(read(run, stats_path, STATS_COLUMNS, STATS_NUMBERS), iteration)
    if stats.empty:
        raise RunError(f"{stats_path} has no row for iteration {iteration}")
    for line, rows in stats["line"].value_counts().items():
        if rows != 1:
            raise RunError(f"{stats_path} has {rows} rows for the line {line} at iteration {iteration}, not one")
    if set(stats["line"]) != cost_lines:
        raise RunError(f"{run.path}: {STATS_FILE} has the lines {', '.join(sorted(stats['line']))}, but {COSTS_FILE} "
                       f"has the cable car lines {', '.join(sorted(cost_lines))}")
    shift_path = run.root_file(MODE_SHIFT_FILE)
    shift = rows_of(read(run, shift_path, MODE_SHIFT_COLUMNS, MODE_SHIFT_NUMBERS), iteration)
    unknown = sorted(set(shift["line"]) - cost_lines)
    if unknown:
        raise RunError(f"{shift_path} has rows for the line {unknown[0]} at iteration {iteration}, which {STATS_FILE} "
                       f"does not have")
    stations = read(run, run.file(iteration, STATIONS_FILE), STATION_COLUMNS, STATION_NUMBERS)
    return CablecarData(stats.reset_index(drop=True), shift.reset_index(drop=True), stations)


def load_run(run: runio.RunDir, iteration: int, with_cablecar: bool) -> RunData:
    """The modes, the costs and, for a cable car run, the KPI files of an iteration."""
    size = run.param("cablecar", "sampleSize")
    try:
        sample = float(size)
    except ValueError:
        raise RunError(f"{run.path}: cablecar.sampleSize is {size!r}, not a number") from None
    modes = mode_shares(run, iteration)
    costs_path = run.file(iteration, COSTS_FILE)
    costs = read(run, costs_path, COST_COLUMNS, COST_NUMBERS)
    on = costs["mode"] == CABLECAR_MODE  # a cable car line has its specification id, a bus its transit line id
    for lines in (costs["line"][on], costs["line"][~on]):
        twice = lines[lines.duplicated()]
        if len(twice):
            raise RunError(f"{costs_path}: the line {twice.iloc[0]} has more than one row")
    cost_lines = set(costs["line"][on])
    if with_cablecar and not cost_lines:
        raise RunError(f"{run.path} has no cable car line in its {COSTS_FILE} (mode {CABLECAR_MODE}): is it a run with "
                       f"a cable car?")
    if not with_cablecar and cost_lines:
        raise RunError(f"{run.path} is given as the base, but its {COSTS_FILE} has the cable car lines "
                       f"{', '.join(sorted(cost_lines))}: the base has to be a run without a cable car")
    return RunData(run, iteration, sample, run.param("global", "randomSeed"), cablecar_file_name(run), modes, costs,
                   load_cablecar(run, iteration, cost_lines) if with_cablecar else None)


def compare(base: Path, variants: list[Path], given: int | None = None) -> Comparison:
    """Locate the runs, choose the iteration, and read the base and every variant, each with its label."""
    runs = [runio.locate_run(path) for path in [base, *variants]]
    iteration = choose_iteration(runs, given)
    base_data = load_run(runs[0], iteration, with_cablecar=False)
    seen: dict[str, Path] = {}
    labelled = []
    for run in runs[1:]:
        label, source = variant_label(run)
        if label == BASE_LABEL:
            raise RunError(f"the label {BASE_LABEL} is the name of the column of the base run, but {run.path} would "
                           f"be labelled so by its {source}; give it another run id")
        if label in seen:
            raise RunError(f"the label {label} is that of {seen[label]} and of {run.path}; give the runs different "
                           f"run ids")
        seen[label] = run.path
        labelled.append(Variant(load_run(run, iteration, with_cablecar=True), label, source))
    return Comparison(iteration, base_data, labelled)


# ---------------------------------------------------------------------------------------------------------------
# Numbers and tables
# ---------------------------------------------------------------------------------------------------------------

SHARE_DECIMALS = {"share": 1, "share2": 2}  # the mode shares have two, whose differences are small
AMOUNT_DECIMALS = {"count": 0, "seconds": 1, "ratio": 3}


def ascii_text(text: object) -> str:
    """The text with every character that is not ASCII written as an escape (an a-umlaut becomes \\xe4): what a table
    may print."""
    return str(text).encode("ascii", "backslashreplace").decode("ascii")


def undefined(x) -> bool:
    return x is None or (isinstance(x, float) and math.isnan(x))


def value(kind: str, x) -> str:
    """A number as the tables show it: count (also USD, kWh and passenger-km), seconds, share, share2 (a share with two
    decimals, of 1, shown in %) or ratio."""
    if undefined(x):
        return "n/a"
    if kind in SHARE_DECIMALS:
        return f"{100 * x:.{SHARE_DECIMALS[kind]}f} %"
    if kind == "count":
        return f"{int(round(x)):,}"
    if kind == "seconds":
        return f"{x:.1f}"
    if kind == "ratio":
        return f"{x:.3f}"
    raise ValueError(f"unknown kind {kind!r}")


def signed(x: float, decimals: int) -> str:
    """x with its sign and thousands separators; a number that rounds to zero has no sign."""
    text = f"{x:+,.{decimals}f}"
    return f"{0:.{decimals}f}" if float(text.replace(",", "")) == 0 else text


def difference(kind: str, a, b) -> str:
    """b - a, the variant minus the base. Shares are in percentage points; the others come with the relative difference
    (there is none to 0). A difference that rounds to nothing is shown as 0, without a sign."""
    if undefined(a) or undefined(b):
        return "n/a"
    d = b - a
    if kind in SHARE_DECIMALS:
        return signed(100 * d, SHARE_DECIMALS[kind]) + " pp"
    if kind not in AMOUNT_DECIMALS:
        raise ValueError(f"unknown kind {kind!r}")
    absolute = signed(d, AMOUNT_DECIMALS[kind])
    if float(absolute.replace(",", "")) == 0:
        return absolute
    if a == 0:
        return f"{absolute} (n/a)"
    relative = 100 * d / a
    return f"{absolute} ({signed(relative, 0 if abs(relative) >= 100 else 1)} %)"


def markdown(caption: str, header: list[str], rows: list[list[str]], text_columns: int = 1) -> str:
    """A caption line and a markdown table whose first columns are text and the others right-aligned numbers."""
    align = ["---"] * text_columns + ["---:"] * (len(header) - text_columns)
    lines = [caption, "", "| " + " | ".join(header) + " |", "|" + "|".join(align) + "|"]
    lines += ["| " + " | ".join(row) + " |" for row in rows]
    return "\n".join(lines)


def mode_table(base: RunData, variant: Variant) -> str:
    modes = list(base.modes) + [m for m in variant.data.modes if m not in base.modes]  # the base's order
    rows = []
    for mode in modes:
        a, b = base.modes.get(mode, 0.0), variant.data.modes.get(mode, 0.0)
        rows.append([ascii_text(mode), value("share2", a), value("share2", b), difference("share2", a, b)])
    return markdown("**Mode shares** (share of the trips by main mode; a trip with a cable car ride is a pt trip; "
                    "the difference is in percentage points)", ["mode", BASE_LABEL, ascii_text(variant.label),
                                                              "difference"], rows)


def cablecar_table(variant: Variant) -> str:
    rows = [[ascii_text(r["line"]), value("count", r["rides"]), value("count", r["passengerKm"]),
             value("share", r["transferShare"]), value("share", r["ptTripShare"]), value("count", r["maxOutside"])]
            for r in variant.data.cablecar.stats.to_dict("records")]
    return markdown("**Cable car line** (the day; rides are persons, companions included; transfer share: rides with "
                    "another transit line directly before or after; share of pt trips: cable car trips over all pt "
                    "trips; max outside: most people waiting outside a full waiting area)",
                    ["line", "rides", "passenger-km", "transfer share", "share of pt trips", "max outside"], rows)


def mode_before_table(variant: Variant) -> str:
    cablecar = variant.data.cablecar
    rows = []
    for line in cablecar.stats["line"]:
        mine = cablecar.mode_shift[cablecar.mode_shift["line"] == line].to_dict("records")
        total = sum(r["cablecarTrips"] for r in mine)
        if not mine:
            rows.append([ascii_text(line), "no cable car trips", "0", "n/a"])
        for r in mine:
            share = r["cablecarTrips"] / total if total else math.nan
            rows.append([ascii_text(line), ascii_text(r["modeBefore"]), value("count", r["cablecarTrips"]),
                         value("share", share)])
    return markdown("**Mode before** (cable car trips of the day by the mode of the same trip in the first iteration "
                    "of the run; an agent's trip counts with the companions of its first cable car leg)",
                    ["line", "mode before", "cable car trips", "share"], rows, text_columns=2)


def station_table(variant: Variant) -> str:
    rows = []
    for r in variant.data.cablecar.stations.to_dict("records"):
        rows.append([ascii_text(f"{r['station']} / {r['route']}"), value("count", r["boardings"]),
                     value("seconds", r["waitMean"]), value("seconds", r["waitP95"]),
                     *(value("share", r[f"los{g}"]) for g in GRADES), value("count", r["maxOutside"])])
    return markdown("**Waits and level of service per station and direction** (boarded persons, companions included; "
                    "LOS shares of the waits of trips under 60 min and of the censored people; max outside: most "
                    "people waiting outside a full waiting area; n/a: no value in the file, because nobody boarded or "
                    "no wait counts in a share)",
                    ["station / route", "boardings", "mean wait (s)", "95th-percentile wait (s)",
                     *(f"LOS {g}" for g in GRADES), "max outside"], rows)


def cablecar_cost_table(variant: Variant) -> str:
    costs = variant.data.costs
    rows = [[ascii_text(r["line"]), value("count", r["total"]), value("count", r["kWh"]),
             value("ratio", r["kWhPerPassengerKm"])]
            for r in costs[costs["mode"] == CABLECAR_MODE].to_dict("records")]
    return markdown("**Cable car costs and energy** (per simulated day; USD of the price base of the cost file)",
                    ["line", "cost per day (USD)", "energy (kWh)", "energy per passenger-km (kWh)"], rows)


def by_line(costs: pd.DataFrame, column: str) -> dict[str, float]:
    """The column by line for every line that is not a cable car line."""
    other = costs[costs["mode"] != CABLECAR_MODE]
    return {line: float(x) for line, x in zip(other["line"], other[column])}


def other_lines_table(base: RunData, variant: Variant) -> str:
    a, b = by_line(base.costs, "total"), by_line(variant.data.costs, "total")
    rows = [[ascii_text(line), value("count", a.get(line)), value("count", b.get(line)),
             difference("count", a.get(line), b.get(line))] for line in sorted(set(a) | set(b))]
    all_a, all_b = sum(a.values()), sum(b.values())
    rows.append(["all other pt lines", value("count", all_a), value("count", all_b), difference("count", all_a, all_b)])
    return markdown("**Costs of the other pt lines** (USD per simulated day; the cable car is not one of them; n/a: "
                    "the line did not run, and counts as 0 in the sum)",
                    ["line", BASE_LABEL, ascii_text(variant.label), "difference"], rows)


def revenue(costs: pd.DataFrame) -> tuple[float, float]:
    """The fare revenue of the cable car lines and of the other lines."""
    on = costs["mode"] == CABLECAR_MODE
    return (sum(float(x) for x in costs["fareRevenue"][on]), sum(float(x) for x in costs["fareRevenue"][~on]))


def fare_table(base: RunData, variant: Variant) -> str:
    (base_cc, base_other), (cc, other) = revenue(base.costs), revenue(variant.data.costs)
    rows = [[name, value("count", a), value("count", b), difference("count", a, b)] for name, a, b in
            (("cable car", base_cc, cc), ("other pt lines", base_other, other),
             ("all pt lines", base_cc + base_other, cc + other))]
    return markdown("**Fare revenue** (USD per simulated day; the fare of a trip is shared among its rides by "
                    "passenger-km)", ["lines", BASE_LABEL, ascii_text(variant.label), "difference"], rows)


def seed_text(c: Comparison) -> str:
    seeds = list(dict.fromkeys([c.base.seed] + [v.data.seed for v in c.variants]))
    return f"seed {seeds[0]}" if len(seeds) == 1 else f"seeds {', '.join(seeds)}"


def intro(c: Comparison) -> str:
    runs = ", ".join(ascii_text(v.label) + (f" ({ascii_text(v.data.cablecar_file)})" if v.data.cablecar_file else "")
                     for v in c.variants)
    return (f"Sioux Falls v2 runs at iteration {c.iteration}: the cable car runs {runs} against the base run "
            f"{ascii_text(c.base.run.label)}, which has no cable car ({ascii_text(seed_text(c))}). The difference is "
            f"the cable car run minus the base run: shares in percentage points (pp), amounts in USD per day with the "
            f"relative difference in %. Rides, boardings, waits and trips are persons, companions of a sample run "
            f"included, as the analysis writes them; the script weights nothing.")


def report(c: Comparison) -> str:
    """The markdown: a paragraph that says what was compared and how to read the difference, then the seven tables of
    every variant. The text is ASCII only, whatever the ids of the runs are."""
    parts = [intro(c)]
    for variant in c.variants:
        parts.append(f"### {ascii_text(variant.label)}")
        parts += [mode_table(c.base, variant), cablecar_table(variant), mode_before_table(variant),
                  station_table(variant), cablecar_cost_table(variant), other_lines_table(c.base, variant),
                  fare_table(c.base, variant)]
    return "\n\n".join(parts) + "\n"


# ---------------------------------------------------------------------------------------------------------------
# The script
# ---------------------------------------------------------------------------------------------------------------

def run_facts(d: RunData) -> list[str]:
    return [f"run id {d.run.prefix[:-1]}" if d.run.prefix else "no run id", f"iteration {d.iteration}",
            f"sample size {d.sample:g}", f"seed {d.seed}"]


def who_notes(c: Comparison) -> list[str]:
    """What was compared, and where each label comes from, with the rate of each source: the cable car file and the
    directory only stand in for a missing run id."""
    notes = [f"{BASE_LABEL}: {c.base.run.path}  ({', '.join(run_facts(c.base))})"]
    for v in c.variants:
        facts = run_facts(v.data)
        facts[1:1] = [f"label from the {v.source}", f"cable car file {v.data.cablecar_file or 'unknown'}"]
        notes.append(f"{v.label}: {v.data.run.path}  ({', '.join(facts)})")
    sources = [v.source for v in c.variants]
    notes.append(f"labels: {sources.count('run id')} of {len(sources)} cable car runs labelled by the run id, "
                 f"{sources.count('cable car file')} by the cable car file, {sources.count('directory name')} by the "
                 f"directory name")
    return notes


def doubt_notes(c: Comparison, given: int | None) -> list[str]:
    """What to keep in mind when reading the differences: a run that ended before its last iteration, and runs that
    differ in the seed or the sample size."""
    notes = []
    for d in [c.base] + [v.data for v in c.variants]:
        last = d.run.config.get(("controller", "lastIteration"))
        if given is None and last is not None and last.strip().isdigit() and int(last) != d.iteration:
            notes.append(f"note: {d.run.path}: controller.lastIteration is {last}, but the highest iteration with "
                         f"analysis files is {d.iteration}")
    for what, name, of in (("seeds", "seed", str), ("sample sizes", "sample", lambda x: f"{x:g}")):
        values = [(BASE_LABEL, getattr(c.base, name))] + [(v.label, getattr(v.data, name)) for v in c.variants]
        if len({x for _, x in values}) > 1:
            shown = ", ".join(f"{k}: {of(x)}" for k, x in values)
            notes.append(f"note: the runs have different {what} ({shown})")
    return notes


def stand_in_notes(c: Comparison) -> list[str]:
    """Where a table puts 0 for what a run does not have, with the rate: a mode that a modestats.csv does not list has
    not occurred (share 0), and a transit line that ran in one run only counts as 0 in the sum of the other pt lines."""
    notes = []
    for v in c.variants:
        for mode in v.data.modes:
            if mode not in c.base.modes:
                notes.append(f"note: mode {mode} is not in the {MODESTATS_FILE} of {BASE_LABEL}: its share counts as 0")
        for mode in c.base.modes:
            if mode not in v.data.modes:
                notes.append(f"note: mode {mode} is not in the {MODESTATS_FILE} of {v.label}: its share counts as 0")
    notes = notes or [f"modes: {', '.join(c.base.modes)} in every {MODESTATS_FILE}"]
    base_lines = set(by_line(c.base.costs, "total"))
    counts = []
    for v in c.variants:
        lines = set(by_line(v.data.costs, "total"))
        counts.append(f"{len(lines)} in {v.label} ({len(base_lines & lines)} in both)")
    return notes + [f"other pt lines: {len(base_lines)} in {BASE_LABEL}, " + ", ".join(counts)]


def run_notes(c: Comparison, given: int | None) -> list[str]:
    """The lines for stderr, which keep stdout a markdown document."""
    return who_notes(c) + doubt_notes(c, given) + stand_in_notes(c)


def main(argv=None) -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base", type=Path, required=True,
                        help="output directory of the base run, a run without a cable car (--no-cablecar)")
    parser.add_argument("variants", type=Path, nargs="+", help="output directory of a cable car run")
    parser.add_argument("--iteration", type=int, help="iteration to compare (default: the highest one with analysis "
                        "files, the same in every run)")
    args = parser.parse_args(argv)
    # stdout is a markdown document of plain ASCII, so it writes plain line feeds on every platform; stderr names paths
    # and run ids, which may have any character, and must not stop on one
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(newline="\n")
    if hasattr(sys.stderr, "reconfigure"):
        sys.stderr.reconfigure(encoding="utf-8")
    try:
        comparison = compare(args.base, args.variants, args.iteration)
    except RunError as e:
        raise SystemExit(f"error: {e}") from None
    for line in run_notes(comparison, args.iteration):
        print(line, file=sys.stderr)
    print(report(comparison), end="", flush=True)


if __name__ == "__main__":
    main()
