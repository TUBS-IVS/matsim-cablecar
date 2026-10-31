#!/usr/bin/env python3
"""Sample fidelity of the cable car: a sample run against the 100 % run, per facility (design section 11.4).

    python -I scripts/figures/samples.py <100 % run> <10 % run> docs/img/ [--iteration N]

Both arguments are output directories of the same line and seed, the second one made with `--sample 0.1`, so that its
cabins keep their real capacity and the missing persons ride as companions. The script compares the last iteration that
both runs analysed (--iteration picks another one) at every facility that boards, that is every cable car stop with a
boardingOpen in the specification:

    boardings, peak queue, mean and 95th-percentile wait, LOS shares, distribution of the occupancy at departure.

It writes five PNGs to the directory given (samples_boardings.png, samples_queue.png, samples_waits.png,
samples_los.png, samples_occupancy.png) and prints one markdown table per metric group to stdout, with the columns
100 %, 10 % and difference (second run minus first: absolute and relative, shares in percentage points), so that
docs/samples.md can quote the numbers. What was compared, and every note, goes to stderr; stdout stays a markdown
document.

Persons, not agents. Below 100 % every agent who joins a queue brings its companions (floor(1/f - 1) of them plus a
keyed draw for the rest, per person and leg). A companion is a person with an id of its own, <agentId>#c<k>. Every
station file of the analysis already counts the companions as persons: the passenger file has one row per person, the
queue and the occupancy include them, and so do the waits and the LOS shares. No figure of this script therefore needs
a weight; a companion is a row, and an id that recurs (the agent comes back on a later leg) is a row each time. Only
trip counts carry a weight, cablecar_mode_shift.csv (an agent's trip counts 1 + the companions of its first cable car
leg, weighted by the writer) and ptTripShare of cablecar_stats.csv (per agent, on purpose, a ratio of the sample); this
script reads no trip count.

Where each metric comes from (iteration N of a run; <id>. is its run id, absent without one):

    boardings           ITERS/it.N/<id>.N.cablecar_passengers.csv.gz: the rows with state BOARDED of the facility
    peak queue          ITERS/it.N/<id>.N.cablecar_queue_per_minute.csv: the largest maxWaiting of the facility
    mean wait, P95      cablecar_passengers.csv.gz, column wait of the BOARDED rows; the 95th percentile is the
                        nearest rank of CablecarEvaluator.percentile, not an interpolation
    LOS shares          cablecar_passengers.csv.gz, column los: the rows that have a grade, that is the boarded persons
                        of trips under 60 min and the censored people (still waiting or in service at the end)
    occupancy           the occupancy of the cablecarStopVisitClosed events at the facility in
                        ITERS/it.N/<id>.N.events.xml.gz (or .zst), every visit, the empty ones included

Every metric of every facility is checked against what the analysis itself wrote to cablecar_stations.csv (boardings,
censored, maxWaiting, waitMean, waitP95, losA to losF, meanOccupancyAtDeparture); if one differs, the script stops with
an error instead of drawing a number that the run does not confirm. The files are read with the delimiter of the run's
output config (global.defaultDelimiter).
"""

from __future__ import annotations

import argparse
import gzip
import io
import math
import re
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

# python -I leaves the directory of the script off sys.path; neon, runio and lineinfo live next to it
HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402
from matplotlib.patches import Rectangle  # noqa: E402
from matplotlib.ticker import MaxNLocator  # noqa: E402
from matplotlib.transforms import blended_transform_factory  # noqa: E402

import lineinfo  # noqa: E402
import neon  # noqa: E402
import runio  # noqa: E402
from neon import AMBER, AXIS, BG, CYAN, LOS_COLOURS, LOS_GRADES, MUTED, TEXT, TEXT2  # noqa: E402

GRADES = tuple(LOS_GRADES)
FULL_COLOUR, SAMPLE_COLOUR = CYAN, AMBER  # the first run (100 %) cyan, the second (the sample) amber
TOLERANCE = 1e-9  # relative, when a number is checked against the stations file: both are exact decimals
COMPANION = re.compile(r"#c\d+$")  # the id of a companion, Companions.ID_SEPARATOR
ALL = "all facilities"

# The columns read from the analysis files of an iteration
PASSENGER_COLUMNS = ("person", "station", "route", "wait", "los", "state")
QUEUE_COLUMNS = ("station", "route", "minute", "maxWaiting")
STATION_COLUMNS = ("station", "route", "stopFacility", "boardings", "censored", "waitMean", "waitP95", "maxWaiting",
                   *(f"los{g}" for g in GRADES), "meanOccupancyAtDeparture")
TEXT_COLUMNS = ("person", "station", "route", "stopFacility", "los", "state")  # ids such as 101 stay text

_VISIT = b'type="cablecarStopVisitClosed"'
_STOP = re.compile(rb'\bstop="([^"]*)"')
_OCCUPANCY = re.compile(rb'\boccupancy="(\d+)"')


class RunError(Exception):
    """A run cannot be compared: a file is missing, or the files do not say what the analysis promises."""


# ---------------------------------------------------------------------------------------------------------------
# Reading a run
# ---------------------------------------------------------------------------------------------------------------

def read_config(path: Path) -> dict[tuple[str, str], str]:
    """The parameters of an output_config.xml by (module, name); parameter sets are not included."""
    root = ET.parse(path).getroot()
    return {(m.get("name"), p.get("name")): p.get("value") for m in root.iter("module") for p in m.findall("param")}


@dataclass(frozen=True)
class RunDir:
    """The output directory of a run: where it is, the prefix of its file names and its output config."""
    path: Path
    prefix: str  # "<runId>." or "" without a run id
    config: dict

    @property
    def label(self) -> str:
        """The run id; the directory name if the run has none."""
        return self.prefix[:-1] if self.prefix else self.path.name

    def param(self, module: str, name: str) -> str:
        try:
            return self.config[(module, name)]
        except KeyError:
            raise RunError(f"{self.path}: the output config has no {module}.{name}") from None

    def file(self, iteration: int, name: str) -> Path:
        return runio.iteration_dir(self.path, iteration) / f"{self.prefix}{iteration}.{name}"

    def analysed(self) -> list[int]:
        """The iterations that have cable car analysis files, ascending."""
        iters = self.path / "ITERS"
        if not iters.is_dir():
            return []
        found = []
        for directory in iters.iterdir():
            match = re.fullmatch(r"it\.(\d+)", directory.name)
            if match and self.file(int(match.group(1)), "cablecar_stations.csv").exists():
                found.append(int(match.group(1)))
        return sorted(found)


def locate_run(path: Path) -> RunDir:
    """The run in a directory: its output config gives the run id (as the prefix of the file names) and the settings."""
    path = Path(path)
    if not path.is_dir():
        raise RunError(f"{path} is not a directory")
    configs = [p for p in path.glob("*output_config.xml")
               if p.name == "output_config.xml" or p.name.endswith(".output_config.xml")]
    if not configs:
        raise RunError(f"{path} has no output_config.xml, so it is not the output directory of a run")
    if len(configs) > 1:
        raise RunError(f"{path} has more than one output config: {', '.join(sorted(p.name for p in configs))}")
    return RunDir(path, configs[0].name[:-len("output_config.xml")], read_config(configs[0]))


def choose_iteration(runs: list[RunDir], given: int | None) -> int:
    """--iteration, else the highest iteration with cable car files, which has to be the same in every run."""
    if given is not None:
        return given
    ends = []
    for run in runs:
        analysed = run.analysed()
        if not analysed:
            raise RunError(f"{run.path} has no iteration with cable car files "
                           f"(ITERS/it.N/{run.prefix}N.cablecar_stations.csv)")
        ends.append(analysed[-1])
    if len(set(ends)) > 1:
        raise RunError("the runs end at different iterations (" + ", ".join(
            f"{run.path}: {end}" for run, end in zip(runs, ends)) + "); pass --iteration")
    return ends[0]


def read_table(path: Path, delimiter: str, columns) -> pd.DataFrame:
    """The given columns of a CSV (also .csv.gz) written with the run's delimiter."""
    if not path.exists():
        raise RunError(f"{path} does not exist")
    try:
        return pd.read_csv(path, sep=delimiter, usecols=list(columns),
                           dtype={c: str for c in columns if c in TEXT_COLUMNS})
    except ValueError as e:
        raise RunError(f"{path}: {e}") from None


def _open_binary(path: Path):
    if path.suffix == ".zst":
        import zstandard
        return io.BufferedReader(zstandard.ZstdDecompressor().stream_reader(open(path, "rb"), read_across_frames=True))
    if path.suffix == ".gz":
        return gzip.open(path, "rb")
    return open(path, "rb")


def events_file(run: RunDir, iteration: int) -> Path:
    for suffix in ("xml.zst", "xml.gz", "xml"):
        path = run.file(iteration, f"events.{suffix}")
        if path.exists():
            return path
    name = run.file(iteration, "events.xml.gz").name
    raise RunError(f"{run.path} has no events file for iteration {iteration} ({name}); the occupancy at departure "
                   f"comes from its cablecarStopVisitClosed events, which are written in the iterations of "
                   f"controller.writeEventsInterval and the last one. Pass an --iteration that has them")


def read_visits(path: Path) -> pd.DataFrame:
    """The stop and the occupancy of every cablecarStopVisitClosed event (one event per line, as MATSim writes them)."""
    stops, occupancy = [], []
    with _open_binary(path) as lines:
        for line in lines:
            if _VISIT in line:
                stop, persons = _STOP.search(line), _OCCUPANCY.search(line)
                if stop is None or persons is None:
                    raise RunError(f"{path}: a cablecarStopVisitClosed event without stop or occupancy: {line[:200]!r}")
                stops.append(stop.group(1).decode())
                occupancy.append(int(persons.group(1)))
    return pd.DataFrame({"stop": pd.Series(stops, dtype=str), "occupancy": pd.Series(occupancy, dtype="int64")})


@dataclass(frozen=True)
class RunData:
    """One iteration of a run: the analysis files and the events that the comparison reads."""
    run: RunDir
    iteration: int
    sample: float
    seed: str
    spec: dict
    stations: pd.DataFrame
    passengers: pd.DataFrame
    queue: pd.DataFrame
    visits: pd.DataFrame


def load_run(run: RunDir, iteration: int) -> RunData:
    delimiter = run.param("global", "defaultDelimiter")
    text = run.param("cablecar", "sampleSize")
    try:
        sample = float(text)
    except ValueError:
        raise RunError(f"{run.path}: cablecar.sampleSize is {text!r}, not a number") from None
    spec = run.path / f"{run.prefix}output_cablecar.xml"
    if not spec.exists():
        raise RunError(f"{run.path} has no {spec.name}, the specification the run used")
    return RunData(run, iteration, sample, run.param("global", "randomSeed"), runio.cablecar_spec(spec),
                   read_table(run.file(iteration, "cablecar_stations.csv"), delimiter, STATION_COLUMNS),
                   read_table(run.file(iteration, "cablecar_passengers.csv.gz"), delimiter, PASSENGER_COLUMNS),
                   read_table(run.file(iteration, "cablecar_queue_per_minute.csv"), delimiter, QUEUE_COLUMNS),
                   read_visits(events_file(run, iteration)))


# ---------------------------------------------------------------------------------------------------------------
# The metrics
# ---------------------------------------------------------------------------------------------------------------

@dataclass(frozen=True)
class Facility:
    """A cable car stop that boards: station and route, a label such as 'S · S → N', and the seats of its cabins."""
    station: str
    route: str
    label: str
    capacity: int

    @property
    def key(self) -> str:
        return f"{self.station}/{self.route}"


def facilities(spec: dict) -> list[Facility]:
    """The stops that board (a boardingOpen in the spec), in route and stop order."""
    capacity = {}
    for line in spec["lines"]:
        if line["cabinType"] not in spec["capacity"]:
            raise RunError(f"line {line['id']} uses the cabin type {line['cabinType']!r}, which the spec does not "
                           f"define")
        for route in line["routes"]:
            capacity[route] = spec["capacity"][line["cabinType"]]
    found = []
    for route_id, route in spec["routes"].items():
        stops = route["stops"]
        for stop in stops:
            if "boardingOpen" in stop:
                found.append(Facility(stop["station"], route_id,
                                      f"{stop['station']} · {stops[0]['station']} → {stops[-1]['station']}",
                                      capacity[route_id]))
    if not found:
        raise RunError("the spec has no stop that boards (a stop with boardingOpen)")
    return found


def nearest_rank(values, percent: int) -> float:
    """The nearest-rank percentile of CablecarEvaluator.percentile: element ceil(percent * n / 100) - 1 of the sorted
    values, in integers, NaN if there are none. numpy's percentile interpolates and gives other numbers."""
    ordered = np.sort(np.asarray(values, dtype=float))
    if len(ordered) == 0:
        return math.nan
    rank = (percent * len(ordered) + 99) // 100
    return float(ordered[max(0, rank - 1)])


@dataclass(frozen=True, eq=False)
class Stats:
    """The metrics of one facility in one run, or of all facilities pooled."""
    boardings: int  # persons who entered a cabin, companions included
    companions: int  # ... of whom companions
    censored: int  # people still waiting or in service at the end
    peak_queue: int  # the most persons waiting at once
    peak_minute: int | None  # the first minute of that peak, None without a queue
    waits: np.ndarray  # the waits of the boarded persons in seconds, sorted
    los: tuple  # persons per Flesser grade A to F
    occupancy: np.ndarray  # departures by the number of persons on board, 0 to the capacity
    queue: pd.Series  # the largest queue of every minute, by minute (empty for pooled facilities)

    @property
    def wait_mean(self) -> float:
        return float(self.waits.mean()) if len(self.waits) else math.nan

    @property
    def wait_p95(self) -> float:
        return nearest_rank(self.waits, 95)

    @property
    def los_n(self) -> int:
        return sum(self.los)

    def los_share(self, grade: str) -> float:
        return self.los[GRADES.index(grade)] / self.los_n if self.los_n else math.nan

    @property
    def departures(self) -> int:
        return int(self.occupancy.sum())

    def occupancy_share(self, persons: int) -> float:
        return float(self.occupancy[persons]) / self.departures if self.departures else math.nan

    @property
    def occupancy_mean(self) -> float:
        if not self.departures:
            return math.nan
        return float((self.occupancy * np.arange(len(self.occupancy))).sum()) / self.departures


def stop_facility(data: RunData, facility: Facility) -> str:
    rows = data.stations[(data.stations.station == facility.station) & (data.stations.route == facility.route)]
    if len(rows) != 1:
        raise RunError(f"{data.run.path}: cablecar_stations.csv has {len(rows)} rows for {facility.key}, not one")
    return rows.stopFacility.iloc[0]


def measure(data: RunData, facility: Facility) -> Stats:
    """The metrics of a facility from the passenger, queue and events files of a run."""
    where = (data.passengers.station == facility.station) & (data.passengers.route == facility.route)
    rows = data.passengers[where]
    boarded = rows[rows.state == "BOARDED"]
    graded = rows.los.dropna()
    unknown = sorted(set(graded) - set(GRADES))
    if unknown:
        raise RunError(f"{data.run.path}: {facility.key} has the LOS grade {unknown[0]!r}; the grades are A to F")
    queue = data.queue[(data.queue.station == facility.station) & (data.queue.route == facility.route)]
    queue = queue.set_index("minute").maxWaiting.sort_index()
    peak = int(queue.max()) if len(queue) else 0
    occupancy = data.visits.occupancy[data.visits.stop == stop_facility(data, facility)].to_numpy(dtype=np.int64)
    if len(occupancy) and occupancy.max() > facility.capacity:
        raise RunError(f"{data.run.path}: a visit at {facility.key} closed with {occupancy.max()} persons on board, "
                       f"above the cabin capacity of {facility.capacity}")
    return Stats(boardings=len(boarded), companions=int(boarded.person.str.contains(COMPANION).sum()),
                 censored=len(rows) - len(boarded), peak_queue=peak,
                 peak_minute=int(queue.idxmax()) if peak > 0 else None,
                 waits=np.sort(boarded.wait.to_numpy(dtype=float)),
                 los=tuple(int((graded == g).sum()) for g in GRADES),
                 occupancy=np.bincount(occupancy, minlength=facility.capacity + 1), queue=queue)


def pool(parts: list[Stats]) -> Stats:
    """All facilities as one: persons and departures add up, the peak queue is the largest (maxQueue of the stats)."""
    width = max(len(p.occupancy) for p in parts)
    biggest = max(parts, key=lambda p: p.peak_queue)  # the first of equals
    return Stats(boardings=sum(p.boardings for p in parts), companions=sum(p.companions for p in parts),
                 censored=sum(p.censored for p in parts), peak_queue=biggest.peak_queue,
                 peak_minute=biggest.peak_minute, waits=np.sort(np.concatenate([p.waits for p in parts])),
                 los=tuple(int(n) for n in np.sum([p.los for p in parts], axis=0)),
                 occupancy=np.sum([np.pad(p.occupancy, (0, width - len(p.occupancy))) for p in parts], axis=0),
                 queue=pd.Series(dtype="int64"))


def close(mine: float, theirs: float) -> bool:
    if math.isnan(mine) or math.isnan(theirs):
        return math.isnan(mine) and math.isnan(theirs)
    return abs(mine - theirs) <= TOLERANCE * max(1.0, abs(mine), abs(theirs))


def verify(data: RunData, facility: Facility, stats: Stats) -> None:
    """Stop unless cablecar_stations.csv, which the analysis wrote from its own state, confirms every metric."""
    row = data.stations[(data.stations.station == facility.station) & (data.stations.route == facility.route)].iloc[0]
    checks = [("boardings", stats.boardings), ("censored", stats.censored), ("maxWaiting", stats.peak_queue),
              ("waitMean", stats.wait_mean), ("waitP95", stats.wait_p95),
              *((f"los{g}", stats.los_share(g)) for g in GRADES),
              ("meanOccupancyAtDeparture", stats.occupancy_mean)]
    for column, mine in checks:
        if not close(float(mine), float(row[column])):
            raise RunError(f"{data.run.path}: {facility.key}: {column} is {mine} from the passenger, queue and events "
                           f"files but {row[column]} in cablecar_stations.csv")


@dataclass(frozen=True)
class Comparison:
    """The two runs, their facilities and the metrics of every facility and of all of them pooled."""
    full: RunData
    sample: RunData
    facilities: list
    full_stats: dict
    sample_stats: dict
    full_all: Stats
    sample_all: Stats

    def pairs(self):
        return [(f, self.full_stats[f], self.sample_stats[f]) for f in self.facilities]


def compare(full: RunData, sample: RunData) -> Comparison:
    """Measure every facility in both runs, each checked against its stations file."""
    for key in ("lines", "routes", "capacity"):
        if full.spec[key] != sample.spec[key]:
            raise RunError(f"the runs are not on the same line: the {key} of {full.run.path} and {sample.run.path} "
                           f"differ in their output_cablecar.xml")
    found = facilities(full.spec)
    stats = []
    for data in (full, sample):
        measured = {}
        for facility in found:
            measured[facility] = measure(data, facility)
            verify(data, facility, measured[facility])
        stats.append(measured)
    return Comparison(full, sample, found, stats[0], stats[1], pool(list(stats[0].values())),
                      pool(list(stats[1].values())))


# ---------------------------------------------------------------------------------------------------------------
# Numbers and tables
# ---------------------------------------------------------------------------------------------------------------

def percent_label(sample_size: float) -> str:
    """0.1 -> '10 %', 1 -> '100 %'."""
    return f"{sample_size * 100:g} %"


def run_labels(c: Comparison) -> tuple[str, str]:
    return percent_label(c.full.sample), percent_label(c.sample.sample)


def clock(minute: int) -> str:
    """hh:mm of the start of a clock minute (minute m covers [60 m, 60 m + 60) s)."""
    return f"{minute // 60:02d}:{minute % 60:02d}"


def value(kind: str, x: float) -> str:
    """A number as the tables show it: count, seconds, share (of 1, shown in %) or persons."""
    if math.isnan(x):
        return "n/a"
    if kind == "count":
        return f"{int(round(x)):,}"
    if kind == "seconds":
        return f"{x:.1f}"
    if kind == "share":
        return f"{100 * x:.1f} %"
    if kind == "persons":
        return f"{x:.3f}"
    raise ValueError(f"unknown kind {kind!r}")


def difference(kind: str, a: float, b: float) -> str:
    """b - a, the second run minus the first. Counts, seconds and persons come with the relative difference, shares are
    in percentage points; there is no relative difference to 0."""
    if math.isnan(a) or math.isnan(b):
        return "n/a"
    d = b - a
    if kind == "share":
        text = f"{100 * d:+.1f}"
        return ("0.0" if float(text) == 0 else text) + " pp"
    if d == 0:
        return value(kind, 0.0)
    absolute = f"{d:+,.0f}" if kind == "count" else f"{d:+.1f}" if kind == "seconds" else f"{d:+.3f}"
    if a == 0:
        return f"{absolute} (n/a)"
    relative = 100 * d / a
    return f"{absolute} ({relative:+.0f} %)" if abs(relative) >= 100 else f"{absolute} ({relative:+.1f} %)"


def markdown(caption: str, header: list[str], rows: list[list[str]]) -> str:
    """A caption line and a markdown table whose last three columns (100 %, 10 %, difference) are right-aligned."""
    align = ["---"] * (len(header) - 3) + ["---:"] * 3
    lines = [caption, "", "| " + " | ".join(header) + " |", "|" + "|".join(align) + "|"]
    lines += ["| " + " | ".join(row) + " |" for row in rows]
    return "\n".join(lines)


def pair_row(label: str, kind: str, a: float, b: float, cells=None) -> list[str]:
    """[label, a, b, difference] for numbers of one kind; cells replace the formatted a and b."""
    shown = cells or (value(kind, a), value(kind, b))
    return [label, shown[0], shown[1], difference(kind, a, b)]


def stat_row(label: str, name: str, kind: str, a: float, b: float) -> list[str]:
    """[facility, statistic, a, b, difference]."""
    row = pair_row(label, kind, a, b)
    return [row[0], name, *row[1:]]


def boardings_table(c: Comparison, everything: list, head: list[str]) -> str:
    first, second = run_labels(c)
    rows = [pair_row(label, "count", a.boardings, b.boardings) for label, a, b in everything]
    text = markdown("**Boardings** (persons, companions included)", head, rows)
    return text + (f"\n\nCompanions are {c.full_all.companions:,} of the {c.full_all.boardings:,} boardings of the "
                   f"{first} run and {c.sample_all.companions:,} of the {c.sample_all.boardings:,} of the {second} run "
                   f"({100 * c.sample_all.companions / max(1, c.sample_all.boardings):.1f} %).")


def peak_queue_table(everything: list, head: list[str]) -> str:
    def peak(s: Stats) -> str:
        return f"{s.peak_queue} at {clock(s.peak_minute)}" if s.peak_minute is not None else "0"

    rows = [pair_row(ALL + " (largest)" if label == ALL else label, "count", a.peak_queue, b.peak_queue,
                     (peak(a), peak(b))) for label, a, b in everything]
    return markdown("**Peak queue** (most persons waiting at once, and its minute)", head, rows)


def waits_table(everything: list, head: list[str]) -> str:
    rows = []
    for label, a, b in everything:
        rows.append(stat_row(label, "mean wait (s)", "seconds", a.wait_mean, b.wait_mean))
        rows.append(stat_row(label, "95th-percentile wait (s)", "seconds", a.wait_p95, b.wait_p95))
    return markdown("**Waits** (boarded persons, companions included; 95th percentile by the nearest rank)", head, rows)


def los_table(everything: list, head: list[str]) -> str:
    rows = []
    for label, a, b in everything:
        for grade in GRADES:
            if a.los_share(grade) > 0 or b.los_share(grade) > 0:  # a grade that no run has at the facility is left out
                rows.append(stat_row(label, f"LOS {grade}", "share", a.los_share(grade), b.los_share(grade)))
        rows.append(stat_row(label, "persons in the shares", "count", a.los_n, b.los_n))
        rows.append(stat_row(label, "of which censored", "count", a.censored, b.censored))
    return markdown("**Level of service** (share of the waits of trips under 60 min and of the censored people, per "
                    "Flesser grade; companions included)", head, rows)


def occupancy_table(everything: list, head: list[str]) -> str:
    rows = []
    for label, a, b in everything:
        rows.append(stat_row(label, "departures", "count", a.departures, b.departures))
        top = len(a.occupancy) - 1
        for persons in range(top + 1):
            name = f"{persons} on board" + (" (full)" if persons == top and top > 0 else "")
            rows.append(stat_row(label, name, "share", a.occupancy_share(persons), b.occupancy_share(persons)))
        rows.append(stat_row(label, "mean on board", "persons", a.occupancy_mean, b.occupancy_mean))
        shares_a = np.array([a.occupancy_share(k) for k in range(top + 1)])
        shares_b = np.array([b.occupancy_share(k) for k in range(top + 1)])
        distance = 0.5 * float(np.abs(shares_a - shares_b).sum())
        rows.append([label, "distance of the distributions", "–", "–", value("share", distance).replace(" %", " pp")])
    return markdown("**Occupancy at departure** (share of the departures at the facility by the persons on board, "
                    "empty departures included; the distance is half the sum of the absolute differences of the "
                    "shares)", head, rows)


def seed_text(c: Comparison, between: str) -> str:
    return c.full.seed if c.full.seed == c.sample.seed else f"{c.full.seed}{between}{c.sample.seed}"


def report(c: Comparison) -> str:
    """The five markdown tables, one per metric group, for the facilities and all of them pooled, after a paragraph
    that says what was compared and how to read the difference."""
    first, second = run_labels(c)
    everything = [(f.label, a, b) for f, a, b in c.pairs()] + [(ALL, c.full_all, c.sample_all)]
    head = ["facility", first, second, "difference"]
    with_statistic = ["facility", "statistic", first, second, "difference"]
    intro = (f"Sample fidelity at iteration {c.full.iteration}: the {second} run {c.sample.run.label} against the "
             f"{first} run {c.full.run.label} (seed {seed_text(c, ' and ')}). The difference is the {second} run minus "
             f"the {first} run: counts, seconds and persons come with the relative difference in %, shares are in "
             f"percentage points (pp).")
    return "\n\n".join([intro, boardings_table(c, everything, head), peak_queue_table(everything, head),
                        waits_table(everything, with_statistic), los_table(everything, with_statistic),
                        occupancy_table(everything, with_statistic)]) + "\n"


# ---------------------------------------------------------------------------------------------------------------
# Figures
# ---------------------------------------------------------------------------------------------------------------

def footer(c: Comparison) -> str:
    first, second = run_labels(c)
    return (f"{c.full.run.label} ({first}) against {c.sample.run.label} ({second})  ·  iteration "
            f"{c.full.iteration}  ·  seed {seed_text(c, ' / ')}  ·  companions count as persons  ·  matsim-cablecar")


def group_sentence(c: Comparison) -> str:
    """What one agent stands for in the sample run; empty at 100 %."""
    f = c.sample.sample
    return (f" At {percent_label(f)} an agent brings {1 / f - 1:g} companions on average, so it stands for {1 / f:g} "
            f"persons." if f < 1 else "")


def legend(fig, height: float, items) -> None:
    """A row of swatches and labels below the subtitle; items are (colour, text)."""
    x, y = 0.036, 1 - 1.12 / height
    for colour, text in items:
        fig.add_artist(Rectangle((x, y - 0.06 / height), 0.012, 0.12 / height, transform=fig.transFigure,
                                 facecolor=colour, lw=0))
        fig.text(x + 0.017, y, text, color=TEXT2, fontsize=7.5, va="center")
        x += 0.017 + 0.0058 * len(text) + 0.03


def run_legend(fig, c: Comparison, height: float) -> None:
    first, second = run_labels(c)
    legend(fig, height, [(FULL_COLOUR, f"{first} run, {c.full.run.label}"),
                         (SAMPLE_COLOUR, f"{second} run, {c.sample.run.label}")])


def panels_height(n: int, columns: int = 2, panel: float = 1.95) -> float:
    """The height of a card with n panels in rows of two."""
    rows = math.ceil(n / min(columns, n))
    return 1.75 + rows * panel + (rows - 1) * 0.62 + 0.75


def panel_axes(fig, n: int, height: float, top: float = 1.75, bottom: float = 0.75, columns: int = 2) -> list:
    """The axes of n panels, in rows of two from the top; top and bottom are the margins in inches."""
    columns = min(columns, n)
    rows = math.ceil(n / columns)
    left, right, gap = 0.07, 0.03, 0.08
    width = (1 - left - right - gap * (columns - 1)) / columns
    space = 0.62 / height  # between two rows: the title of the lower panel sits there
    tall = ((1 - top / height) - bottom / height - space * (rows - 1)) / rows
    axes = []
    for k in range(n):
        row, column = divmod(k, columns)
        x0 = left + column * (width + gap)
        y0 = (1 - top / height) - (row + 1) * tall - row * space
        axes.append(fig.add_axes([x0, y0, width, tall]))
    return axes


def corner_text(ax, lines, bottom: bool = False) -> None:
    """Coloured lines of text in a right-hand corner of a panel; lines are (colour, text), the first one nearest the
    top (or, with bottom, the last one nearest the bottom)."""
    for k, (colour, text) in enumerate(lines):
        y = (0.05 + 0.115 * (len(lines) - 1 - k)) if bottom else (0.95 - 0.115 * k)
        ax.text(0.985, y, text, transform=ax.transAxes, color=colour, fontsize=7.5, ha="right",
                va="bottom" if bottom else "top", zorder=6,
                bbox=dict(facecolor=BG, edgecolor="none", alpha=0.85, pad=1.5))


def style_panel(ax, label: str) -> None:
    neon.style_axes(ax, grid_axis="y")
    ax.set_title(label, loc="left", fontsize=9, color=TEXT, pad=9)
    ax.tick_params(labelsize=7.5)


def time_axis(ax, lo: int, hi: int) -> None:
    step = 120 if hi - lo > 540 else 60
    ticks = np.arange(math.ceil(lo / step) * step, hi + 1, step)
    ax.set_xticks(ticks)
    ax.set_xticklabels([clock(int(t)) for t in ticks])
    ax.set_xlim(lo, hi)


def day_range(c: Comparison) -> tuple[int, int]:
    """The day axis in minutes: the first departure to half an hour after the last, widened to hold every peak."""
    routes = c.full.spec["routes"].values()
    lo = int(min(r["first"] for r in routes) // 60)
    hi = math.ceil(max(r["last"] for r in routes) / 60) + lineinfo.AFTER_LAST_DEPARTURE_MIN
    peaks = [s.peak_minute for _, a, b in c.pairs() for s in (a, b) if s.peak_minute is not None]
    if peaks:
        lo, hi = min(lo, min(peaks) - 10), max(hi, max(peaks) + 10)
    return lo, hi


def draw_boardings(c: Comparison, out: Path) -> None:
    pairs = c.pairs()
    n = len(pairs)
    height = 1.65 + 0.82 * n + 0.85
    fig = neon.card(10, height, "Boardings per station",
                    f"Persons who entered a cabin during the day, companions included.{group_sentence(c)}", footer(c))
    run_legend(fig, c, height)
    ax = fig.add_axes([0.19, 0.95 / height, 0.50, 1 - (1.5 + 0.95) / height])
    neon.style_axes(ax, grid_axis="x")
    top = max(max(a.boardings, b.boardings) for _, a, b in pairs) or 1
    ys = [n - 1 - k for k in range(n)]
    mixed = blended_transform_factory(fig.transFigure, ax.transData)
    for y, (facility, a, b) in zip(ys, pairs):
        for dy, stats, colour in ((0.17, a, FULL_COLOUR), (-0.17, b, SAMPLE_COLOUR)):
            ax.barh(y + dy, stats.boardings, height=0.28, color=colour, zorder=3)
            ax.text(stats.boardings + top * 0.012, y + dy, f"{stats.boardings:,}", color=TEXT, fontsize=8, va="center")
        ax.text(0.745, y, difference("count", a.boardings, b.boardings), transform=mixed, color=TEXT, fontsize=9.5,
                va="center")
    ax.text(0.745, n - 0.42, "difference", transform=mixed, color=MUTED, fontsize=7, va="bottom")
    ax.set_xlim(0, top * 1.14)
    ax.set_ylim(-0.6, n - 0.4)
    ax.set_yticks(ys)
    ax.set_yticklabels([f.label for f, _, _ in pairs], fontsize=9.5, color=TEXT)
    ax.tick_params(axis="x", labelsize=7.5)
    ax.set_xlabel("boardings per day", fontsize=8, color=MUTED)
    fig.text(0.036, 0.42 / height, f"All stations: {c.full_all.boardings:,} against {c.sample_all.boardings:,} "
             f"boardings, {difference('count', c.full_all.boardings, c.sample_all.boardings)}.",
             color=TEXT, fontsize=9, va="center")
    neon.save(fig, out / "samples_boardings.png")


def peak_text(label: str, stats: Stats) -> str:
    at = f" at {clock(stats.peak_minute)}" if stats.peak_minute is not None else ""
    return f"{label}: peak {stats.peak_queue}{at}"


def draw_queue(c: Comparison, out: Path) -> None:
    first, second = run_labels(c)
    lo, hi = day_range(c)
    pairs = c.pairs()
    height = panels_height(len(pairs))
    fig = neon.card(10, height, "Queue over the day",
                    "Most people waiting in each minute at every station that boards, companions included. The "
                    "companions of an agent join the queue\nin the same second as the agent. Dots mark the peak.",
                    footer(c))
    run_legend(fig, c, height)
    for ax, (facility, a, b) in zip(panel_axes(fig, len(pairs), height), pairs):
        style_panel(ax, facility.label)
        for stats, colour in ((a, FULL_COLOUR), (b, SAMPLE_COLOUR)):
            series = stats.queue.reindex(range(lo, hi + 1), fill_value=0)
            neon.glow_line(ax, series.index.to_numpy() + 0.5, series.to_numpy(), colour, lw=1.1, glow=4, layers=4)
            if stats.peak_minute is not None:
                neon.glow_dot(ax, stats.peak_minute + 0.5, stats.peak_queue, colour, size=22, glow=4, layers=4)
        time_axis(ax, lo, hi)
        ax.set_ylim(0, max(a.peak_queue, b.peak_queue, 1) * 1.5)
        ax.yaxis.set_major_locator(MaxNLocator(integer=True, nbins=4))
        ax.set_ylabel("people waiting", fontsize=7.5)
        corner_text(ax, [(FULL_COLOUR, peak_text(first, a)), (SAMPLE_COLOUR, peak_text(second, b))])
    neon.save(fig, out / "samples_queue.png")


def ecdf(waits: np.ndarray, end: float) -> tuple[np.ndarray, np.ndarray]:
    """The share of persons who waited at most x as steps: x from 0 to end, y from 0 up to 1."""
    values, counts = np.unique(waits, return_counts=True)
    share = np.cumsum(counts) / len(waits)
    return (np.concatenate([[0.0], values, [max(end, values[-1])]]),
            np.concatenate([[0.0], share, [1.0]]))


def wait_text(label: str, stats: Stats) -> str:
    return f"{label}: mean {value('seconds', stats.wait_mean)} s, P95 {value('seconds', stats.wait_p95)} s"


def draw_waits(c: Comparison, out: Path) -> None:
    first, second = run_labels(c)
    pairs = c.pairs()
    height = panels_height(len(pairs))
    fig = neon.card(10, height, "Distribution of the waits",
                    "Share of the boarded persons, companions included, who waited at most x seconds. Dots mark the "
                    "95th percentile (nearest rank).\nThe axis of a station ends at the larger 99th percentile of the "
                    "two runs.", footer(c))
    run_legend(fig, c, height)
    axes = panel_axes(fig, len(pairs), height)
    for k, (ax, (facility, a, b)) in enumerate(zip(axes, pairs)):
        style_panel(ax, facility.label)
        end = max([nearest_rank(s.waits, 99) for s in (a, b) if len(s.waits)] + [1.0]) * 1.15
        for stats, colour in ((a, FULL_COLOUR), (b, SAMPLE_COLOUR)):
            if len(stats.waits):
                x, y = ecdf(stats.waits, end)
                neon.glow_line(ax, x, y, colour, lw=1.2, glow=4, layers=4, drawstyle="steps-post")
                neon.glow_dot(ax, stats.wait_p95, 0.95, colour, size=26, glow=4, layers=4)
        ax.axhline(0.95, color=AXIS, lw=0.6, ls=(0, (3, 3)), zorder=1)
        ax.set_xlim(0, end)
        ax.set_ylim(0, 1.04)
        ax.set_yticks([0, 0.25, 0.5, 0.75, 1.0])
        ax.set_yticklabels(["0 %", "25 %", "50 %", "75 %", "100 %"])
        if k + 2 >= len(axes):  # the lowest panel of each column carries the axis label
            ax.set_xlabel("wait (s)", fontsize=7.5, color=MUTED)
        corner_text(ax, [(FULL_COLOUR, wait_text(first, a)), (SAMPLE_COLOUR, wait_text(second, b))], bottom=True)
    neon.save(fig, out / "samples_waits.png")


def los_bar(ax, y: float, stats: Stats, height: float, label_min: float = 0.06) -> None:
    """One stacked bar of the LOS shares of a facility; the grade and its share are written into wide parts."""
    left = 0.0
    for grade in GRADES:
        share = stats.los_share(grade)
        if not share > 0:
            continue
        ax.barh(y, share, left=left, height=height, color=LOS_COLOURS[grade], edgecolor=BG, linewidth=1.5, zorder=3)
        if share >= label_min:
            ax.text(left + 0.012, y, f"{grade}  {share * 100:.1f} %", color=BG, fontsize=7.5, va="center", ha="left",
                    zorder=4)
        left += share
    if stats.los_n == 0:
        ax.text(0.012, y, "no waits", color=MUTED, fontsize=7.5, va="center", ha="left")


def draw_los(c: Comparison, out: Path) -> None:
    first, second = run_labels(c)
    pairs = c.pairs()
    n = len(pairs)
    height = 1.95 + 0.95 * n + 0.45
    fig = neon.card(10, height, "Level of service",
                    "Share of the waits per Flesser grade (trips under 60 min and the censored people), companions "
                    "included.\nRight: the share of waits worse than grade A, and the persons behind the shares.",
                    footer(c))
    x = 0.22
    for grade, bound in zip(GRADES, ["< 5 min", "< 10", "< 15", "< 20", "< 30", "≥ 30"]):
        fig.add_artist(Rectangle((x, 1 - 1.2 / height), 0.018, 0.2 / height, transform=fig.transFigure,
                                 facecolor=LOS_COLOURS[grade], lw=0))
        fig.text(x + 0.009, 1 - 1.1 / height, grade, color=BG, fontsize=7.5, ha="center", va="center")
        fig.text(x + 0.023, 1 - 1.1 / height, bound, color=TEXT2, fontsize=7, va="center")
        x += 0.07
    ax = fig.add_axes([0.22, 0.45 / height, 0.50, 1 - (1.75 + 0.45) / height])
    neon.style_axes(ax, grid_axis=None)
    ax.spines["bottom"].set_visible(False)
    ax.set_xlim(0, 1)
    ax.set_ylim(-0.55, n - 0.45)
    ax.set_xticks([])
    ax.set_yticks([])
    mixed = blended_transform_factory(fig.transFigure, ax.transData)
    ax.text(0.745, n - 0.42, "worse than A", transform=mixed, color=MUTED, fontsize=7, va="bottom")
    ax.text(0.865, n - 0.42, "persons", transform=mixed, color=MUTED, fontsize=7, va="bottom")
    for k, (facility, a, b) in enumerate(pairs):
        y = n - 1 - k
        ax.text(-0.17, y, facility.label, color=TEXT, fontsize=9.5, ha="right", va="center")
        for dy, label, stats, colour in ((0.17, first, a, FULL_COLOUR), (-0.17, second, b, SAMPLE_COLOUR)):
            los_bar(ax, y + dy, stats, 0.28)
            ax.text(-0.015, y + dy, label, color=colour, fontsize=7.5, ha="right", va="center")
            worse = 1 - stats.los_share("A") if stats.los_n else math.nan
            ax.text(0.745, y + dy, value("share", worse), transform=mixed, color=colour, fontsize=8, va="center")
            ax.text(0.865, y + dy, f"{stats.los_n:,}" + (f" ({stats.censored} censored)" if stats.censored else ""),
                    transform=mixed, color=colour, fontsize=8, va="center")
    neon.save(fig, out / "samples_los.png")


def occupancy_text(label: str, stats: Stats) -> str:
    return f"{label}: empty {value('share', stats.occupancy_share(0))}, mean {value('persons', stats.occupancy_mean)}"


def draw_occupancy(c: Comparison, out: Path) -> None:
    first, second = run_labels(c)
    pairs = c.pairs()
    height = panels_height(len(pairs))
    fig = neon.card(10, height, "Occupancy at departure",
                    "Share of the cabin departures at every station that boards, by the persons on board when the "
                    "cabin may depart, companions\nincluded. Empty departures are left out of the bars and printed as "
                    "a share; the mean counts them.", footer(c))
    run_legend(fig, c, height)
    axes = panel_axes(fig, len(pairs), height)
    for k, (ax, (facility, a, b)) in enumerate(zip(axes, pairs)):
        style_panel(ax, facility.label)
        persons = np.arange(1, facility.capacity + 1)
        top = 0.0
        for dx, stats, colour in ((-0.19, a, FULL_COLOUR), (0.19, b, SAMPLE_COLOUR)):
            shares = np.nan_to_num(np.array([stats.occupancy_share(int(p)) for p in persons])) * 100
            ax.bar(persons + dx, shares, width=0.36, color=colour, zorder=3)
            top = max(top, float(shares.max()))
        ax.set_xticks(persons)
        ax.set_xticklabels([str(p) if p < facility.capacity else f"{p} (full)" for p in persons])
        ax.set_xlim(0.4, facility.capacity + 0.6)
        ax.set_ylim(0, max(top, 0.5) * 1.55)
        ax.yaxis.set_major_locator(MaxNLocator(nbins=4))
        ax.yaxis.set_major_formatter(lambda v, _: f"{v:g} %")
        if k + 2 >= len(axes):
            ax.set_xlabel("persons on board", fontsize=7.5, color=MUTED)
        corner_text(ax, [(FULL_COLOUR, occupancy_text(first, a)), (SAMPLE_COLOUR, occupancy_text(second, b))])
    neon.save(fig, out / "samples_occupancy.png")


DRAWINGS = {"boardings": draw_boardings, "queue": draw_queue, "waits": draw_waits, "los": draw_los,
            "occupancy": draw_occupancy}


# ---------------------------------------------------------------------------------------------------------------
# The script
# ---------------------------------------------------------------------------------------------------------------

def run_notes(data: list[RunData], given: int | None) -> list[str]:
    """The lines for stderr: what was compared, and what to keep in mind. They are no fallbacks: the iteration is the
    highest one with cable car files, and the notes say when that is not the one the run's config calls the last."""
    notes = []
    for d in data:
        notes.append(f"{percent_label(d.sample)}: {d.run.path}  (run id {d.run.label}, iteration {d.iteration}, sample "
                     f"size {d.sample:g}, seed {d.seed})")
        last = d.run.config.get(("controller", "lastIteration"))
        if given is None and last is not None and int(last) != d.iteration:
            notes.append(f"note: {d.run.path}: controller.lastIteration is {last}, but the highest iteration with "
                         f"cable car files is {d.iteration}")
    if data[0].seed != data[1].seed:
        notes.append(f"note: the runs have different seeds ({data[0].seed} and {data[1].seed}); the check compares "
                     f"runs with the same seed")
    return notes


def main(argv=None) -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("full", type=Path, help="output directory of the 100 %% run")
    parser.add_argument("sample", type=Path, help="output directory of the sample run (--sample 0.1)")
    parser.add_argument("out", type=Path, nargs="?", default=HERE.parents[1] / "docs" / "img",
                        help="directory for the PNGs (default: docs/img)")
    parser.add_argument("--iteration", type=int, help="iteration to compare (default: the highest one with cable car "
                        "files, the same in both runs)")
    args = parser.parse_args(argv)
    # the labels have arrows and middle dots, and a pipe must not stop on them; stdout is a markdown document, so it
    # writes UTF-8 and plain line feeds on every platform
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", newline="\n")
    if hasattr(sys.stderr, "reconfigure"):
        sys.stderr.reconfigure(encoding="utf-8")
    try:
        runs = [locate_run(args.full), locate_run(args.sample)]
        iteration = choose_iteration(runs, args.iteration)
        data = [load_run(run, iteration) for run in runs]
        comparison = compare(*data)
    except RunError as e:
        raise SystemExit(f"error: {e}") from None
    for line in run_notes(data, args.iteration):
        print(line, file=sys.stderr)
    print(f"checked against cablecar_stations.csv: {len(comparison.facilities)} facilities in each run, every metric "
          f"confirmed (boardings, censored, maxWaiting, waitMean, waitP95, losA to losF, meanOccupancyAtDeparture)",
          file=sys.stderr)
    print(report(comparison), flush=True)  # the numbers first: they are what the docs quote
    neon.setup()
    args.out.mkdir(parents=True, exist_ok=True)
    for name, draw in DRAWINGS.items():
        draw(comparison, args.out)
        print(f"drew {args.out / f'samples_{name}.png'}", file=sys.stderr)


if __name__ == "__main__":
    main()
