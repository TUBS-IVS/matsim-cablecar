"""Readers for a matsim-cablecar run and the Sioux Falls inputs used by the figures.

A run is given either as a plain Path, the output directory of a run without run id and with the delimiter ';' (what
make_figures.py has always passed), or as a RunDir from locate_run, which adds the run id that prefixes every file name
of a MATSim output and the run's global.defaultDelimiter (what samples.py passes).
"""

from __future__ import annotations

import gzip
import io
import json
import re
import xml.etree.ElementTree as ET
import zlib
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
import pandas as pd

_ATTR = re.compile(r'(\w+)="([^"]*)"')
_EVENT_TYPES = ("cablecarPassengerService", "cablecarStopVisitClosed", "VehicleArrivesAtFacility",
                "VehicleDepartsAtFacility", "waitingForPt")
# The text columns of the analysis files: an id is text even if it looks like a number or like what pandas takes for
# missing (NA, null, None). line, mode and modeBefore are those of the KPI files and the cost file (v2runs.py).
TEXT_COLUMNS = ("person", "station", "route", "stopFacility", "los", "state", "line", "mode", "modeBefore")
_VISIT = b'type="cablecarStopVisitClosed"'
_STOP = re.compile(rb'\bstop="([^"]*)"')
_OCCUPANCY = re.compile(rb'\boccupancy="(\d+)"')


def _open_text(path: Path):
    if path.suffix == ".zst":
        import zstandard
        return io.TextIOWrapper(zstandard.ZstdDecompressor().stream_reader(open(path, "rb")), encoding="utf-8")
    if path.suffix == ".gz":
        return gzip.open(path, "rt", encoding="utf-8")
    return open(path, encoding="utf-8")


# ---------------------------------------------------------------------------------------------------------------
# The run directory
# ---------------------------------------------------------------------------------------------------------------

class RunError(Exception):
    """A run cannot be read: a file is missing, or the files do not say what the analysis promises."""


class MissingFile(RunError, FileNotFoundError):
    """A file of a run that does not exist: a RunError, and a FileNotFoundError for callers that catch that."""


def read_config(path: Path) -> dict[tuple[str, str], str]:
    """The parameters of an output_config.xml by (module, name); parameter sets are not included."""
    root = ET.parse(path).getroot()
    return {(m.get("name"), p.get("name")): p.get("value") for m in root.iter("module") for p in m.findall("param")}


@dataclass(frozen=True)
class RunDir:
    """The output directory of a run: where it is and how its files are named and written.

    prefix is "<runId>." (every file name of a MATSim output carries the run id) or "" without one; delimiter is the
    run's global.defaultDelimiter; config holds the parameters of its output config, if it was read (locate_run).
    """
    path: Path
    prefix: str = ""
    delimiter: str = ";"
    config: dict = field(default_factory=dict, compare=False)

    def __post_init__(self):
        object.__setattr__(self, "path", Path(self.path))

    @property
    def label(self) -> str:
        """The run id; the name of the directory if the run has none."""
        return self.prefix[:-1] if self.prefix else self.path.name

    def param(self, module: str, name: str) -> str:
        """A parameter of the output config; a run that does not have it is not read."""
        try:
            return self.config[(module, name)]
        except KeyError:
            raise RunError(f"{self.path}: the output config has no {module}.{name}") from None

    def file(self, iteration: int, name: str) -> Path:
        """A file of an iteration: ITERS/it.N/<runId>.N.<name>."""
        return iteration_dir(self.path, iteration) / f"{self.prefix}{iteration}.{name}"

    def root_file(self, name: str) -> Path:
        """A file of the output directory itself: <runId>.<name>, for example output_legs.csv.gz."""
        return self.path / f"{self.prefix}{name}"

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


def as_run(run: Path | RunDir) -> RunDir:
    """A RunDir as it is; a plain path as a run without run id and with the delimiter ';'."""
    return run if isinstance(run, RunDir) else RunDir(Path(run))


def locate_run(path: Path) -> RunDir:
    """The run in a directory: its output config gives the run id (the prefix of the file names) and the delimiter."""
    path = Path(path)
    if not path.is_dir():
        raise RunError(f"{path} is not a directory")
    configs = [p for p in path.glob("*output_config.xml")
               if p.name == "output_config.xml" or p.name.endswith(".output_config.xml")]
    if not configs:
        raise RunError(f"{path} has no output_config.xml, so it is not the output directory of a run")
    if len(configs) > 1:
        raise RunError(f"{path} has more than one output config: {', '.join(sorted(p.name for p in configs))}")
    config = read_config(configs[0])
    try:
        delimiter = config[("global", "defaultDelimiter")]
    except KeyError:
        raise RunError(f"{configs[0]}: the output config has no global.defaultDelimiter") from None
    return RunDir(path, configs[0].name[:-len("output_config.xml")], delimiter, config)


def iteration_dir(run: Path | RunDir, iteration: int) -> Path:
    return (run.path if isinstance(run, RunDir) else Path(run)) / "ITERS" / f"it.{iteration}"


def read_table(path: Path, delimiter: str = ";", columns=None) -> pd.DataFrame:
    """A CSV of the analysis, also as .csv.gz. Ids stay text, even if they look like numbers or like what pandas takes
    for missing (NA, null, None): only an empty cell is missing. With columns, only these are read, and a column that
    the file lacks is an error."""
    path = Path(path)
    if not path.exists():
        raise MissingFile(f"{path} does not exist")
    wanted = None if columns is None else list(columns)
    try:
        return pd.read_csv(path, sep=delimiter, usecols=wanted, keep_default_na=False, na_values=[""],
                           dtype={c: str for c in TEXT_COLUMNS if wanted is None or c in wanted})
    except ValueError as e:
        raise RunError(f"{path}: {e}") from None


def events_file(run: Path | RunDir, iteration: int) -> Path:
    """The events file of an iteration: .xml.zst, .xml.gz or .xml, in this order."""
    run = as_run(run)
    for suffix in ("xml.zst", "xml.gz", "xml"):
        path = run.file(iteration, f"events.{suffix}")
        if path.exists():
            return path
    raise MissingFile(f"{run.path} has no events file for iteration {iteration} "
                      f"({run.file(iteration, 'events.xml.gz').name}); events are written in the iterations of "
                      f"controller.writeEventsInterval and in the last one")


def _lines(path: Path):
    """The lines of a plain, .gz or .zst file as bytes. A stream that ends early or is damaged is a RunError."""
    damaged = (EOFError, zlib.error, gzip.BadGzipFile)
    if path.suffix == ".zst":
        import zstandard
        damaged += (zstandard.ZstdError,)

        def opened():  # read_across_frames is how python-zstandard documents reading a file of several frames
            return io.BufferedReader(zstandard.ZstdDecompressor().stream_reader(open(path, "rb"),
                                                                                read_across_frames=True))
    elif path.suffix == ".gz":
        def opened():
            return gzip.open(path, "rb")
    else:
        def opened():
            return open(path, "rb")
    try:
        with opened() as lines:
            yield from lines
    except damaged as e:
        raise RunError(f"{path} is truncated or damaged ({type(e).__name__}: {e})") from None


def read_visits(path: Path) -> pd.DataFrame:
    """The stop and the occupancy of every cablecarStopVisitClosed event of an events file, which holds one event per
    line as MATSim writes it. Only these two attributes are read, which takes seconds where cablecar_events takes
    minutes. A file that is cut short (a run that is still writing, or was killed) is an error, not fewer visits: its
    last line has to be </events>."""
    stops, occupancy, closed = [], [], False
    for line in _lines(Path(path)):
        if _VISIT in line:
            stop, persons = _STOP.search(line), _OCCUPANCY.search(line)
            if stop is None or persons is None:
                raise RunError(f"{path}: a cablecarStopVisitClosed event without stop or occupancy: {line[:200]!r}")
            stops.append(stop.group(1).decode())
            occupancy.append(int(persons.group(1)))
        elif line.startswith(b"</events>"):
            closed = True
    if not closed:
        raise RunError(f"{path} is truncated or damaged: it does not end with </events>")
    return pd.DataFrame({"stop": pd.Series(stops, dtype=str), "occupancy": pd.Series(occupancy, dtype="int64")})


# ---------------------------------------------------------------------------------------------------------------
# The files of a run
# ---------------------------------------------------------------------------------------------------------------

def cablecar_events(run: Path | RunDir, iteration: int) -> pd.DataFrame:
    """The cable car events of one iteration (service, visit closed, cabin arrivals and departures, queue entries).

    The first call scans the events file and caches the result next to it as N.cablecar_events_cache.csv.gz.
    """
    run = as_run(run)
    cache = run.file(iteration, "cablecar_events_cache.csv.gz")
    if cache.exists():
        return pd.read_csv(cache)
    rows = []
    with _open_text(events_file(run, iteration)) as lines:
        for line in lines:
            if "cc_" not in line or not any(t in line for t in _EVENT_TYPES):
                continue
            attrs = dict(_ATTR.findall(line))
            if attrs.get("type") not in _EVENT_TYPES:
                continue
            if attrs["type"] == "waitingForPt" and not attrs.get("atStop", "").startswith("cc_"):
                continue
            rows.append(attrs)
    events = pd.DataFrame(rows)
    events["time"] = events["time"].astype(float)
    if "facility" in events:
        events["stop"] = events["stop"].fillna(events["facility"])
    if "atStop" in events:
        events["stop"] = events["stop"].fillna(events["atStop"])
    keep = [c for c in ("time", "type", "vehicle", "stop", "person", "kind", "process", "virtualStart",
                        "virtualEnd", "duration", "boarded", "alighted", "occupancy", "stillWaiting", "reason")
            if c in events]
    events = events[keep]
    events.to_csv(cache, index=False)
    return events


def stations_csv(run: Path | RunDir, iteration: int, columns=None) -> pd.DataFrame:
    run = as_run(run)
    return read_table(run.file(iteration, "cablecar_stations.csv"), run.delimiter, columns)


def queue_per_minute(run: Path | RunDir, iteration: int, columns=None) -> pd.DataFrame:
    run = as_run(run)
    return read_table(run.file(iteration, "cablecar_queue_per_minute.csv"), run.delimiter, columns)


def passengers(run: Path | RunDir, iteration: int, columns=None) -> pd.DataFrame:
    run = as_run(run)
    return read_table(run.file(iteration, "cablecar_passengers.csv.gz"), run.delimiter, columns)


def analysed_iterations(run: Path | RunDir) -> list[int]:
    run = as_run(run)
    if not (run.path / "ITERS").is_dir():
        raise MissingFile(f"{run.path / 'ITERS'} does not exist")
    return run.analysed()


def trajectories(run: Path | RunDir, iteration: int) -> list[dict]:
    with open(as_run(run).file(iteration, "cablecar_trajectories.json"), encoding="utf-8") as f:
        return json.load(f)["features"]


def parse_time(text: str) -> float:
    """Seconds of hh:mm:ss, hh:mm or a plain number of seconds, as MATSim's Time.parseTime reads them."""
    parts = text.strip().split(":")
    if len(parts) == 1:
        return float(parts[0])
    hours, minutes, seconds = (float(p) for p in (parts + ["0"])[:3])
    return hours * 3600 + minutes * 60 + seconds


def cablecar_spec(path: Path) -> dict:
    """Stations, sections, routes and cabin types of a cablecar.xml (only what the figures need).

    `lines` lists the lines in file order, each with its cabin type and the ids of its sections and routes (routes in
    file order). `sections` and `routes` hold those of all lines by id; a route has its `line`, `headway`, `first` and
    `last` departure in seconds and its `stops` (the attributes of every <stop>, in stop order).
    """
    root = ET.parse(path).getroot()
    stations = {s.get("id"): dict(name=s.get("name"), x=float(s.get("x")), y=float(s.get("y")))
                for s in root.iter("station")}
    sections, routes, lines = {}, {}, []
    for line in root.iter("line"):
        line_sections, line_routes = [], []
        for sec in line.iter("section"):
            sections[sec.get("id")] = dict(frm=sec.get("from"), to=sec.get("to"),
                                           distance=float(sec.get("distanceMeters")),
                                           time=float(sec.get("travelTimeSeconds")))
            line_sections.append(sec.get("id"))
        for route in line.iter("route"):
            routes[route.get("id")] = dict(line=line.get("id"), headway=float(route.get("headwaySeconds")),
                                           first=parse_time(route.get("firstDeparture")),
                                           last=parse_time(route.get("lastDeparture")),
                                           stops=[dict(s.attrib) for s in route.iter("stop")])
            line_routes.append(route.get("id"))
        lines.append(dict(id=line.get("id"), cabinType=line.get("cabinType"), sections=line_sections,
                          routes=line_routes))
    capacity = {c.get("id"): int(c.get("capacity")) for c in root.iter("cabinType")}
    return dict(stations=stations, sections=sections, routes=routes, lines=lines, capacity=capacity)


def network(path: Path):
    """Node coordinates and link end points (x0, y0, x1, y1) of a MATSim network."""
    nodes, links = {}, []
    with _open_text(path) as f:
        for _, el in ET.iterparse(f, events=("end",)):
            if el.tag == "node":
                nodes[el.get("id")] = (float(el.get("x")), float(el.get("y")))
                el.clear()
            elif el.tag == "link":
                links.append((el.get("id"), el.get("from"), el.get("to")))
                el.clear()
    ends = {lid: (*nodes[a], *nodes[b]) for lid, a, b in links}
    return nodes, ends


def bus_routes(path: Path, link_ends: dict) -> tuple[list[np.ndarray], dict]:
    """Polylines of all transit routes (from their network links) and the stop facilities."""
    stops, polylines = {}, []
    with _open_text(path) as f:
        for _, el in ET.iterparse(f, events=("end",)):
            if el.tag == "stopFacility":
                stops[el.get("id")] = (float(el.get("x")), float(el.get("y")))
            elif el.tag == "transitRoute":
                ids = [l.get("refId") for l in el.iter("link")]
                pts = []
                for lid in ids:
                    if lid in link_ends:
                        x0, y0, x1, y1 = link_ends[lid]
                        if not pts:
                            pts.append((x0, y0))
                        pts.append((x1, y1))
                if len(pts) > 1:
                    polylines.append(np.array(pts))
                el.clear()
    return polylines, stops


def bus_line_routes(path: Path, link_ends: dict) -> list[tuple[str, np.ndarray]]:
    """Like bus_routes, with the line of every route ('Line3_r' becomes '3')."""
    out, line = [], None
    with _open_text(path) as f:
        for event, el in ET.iterparse(f, events=("start", "end")):
            if event == "start" and el.tag == "transitLine":
                line = el.get("id").replace("_r", "").replace("Line", "")
            elif event == "end" and el.tag == "transitRoute":
                pts = []
                for link in el.iter("link"):
                    if link.get("refId") in link_ends:
                        x0, y0, x1, y1 = link_ends[link.get("refId")]
                        if not pts:
                            pts.append((x0, y0))
                        pts.append((x1, y1))
                if len(pts) > 1:
                    out.append((line, np.array(pts)))
                el.clear()
    return out


def legs(run: Path | RunDir) -> pd.DataFrame:
    """MATSim's output_legs of a run (the last iteration), whichever compression it has."""
    run = as_run(run)
    for name in ("output_legs.csv.zst", "output_legs.csv.gz", "output_legs.csv"):
        if run.root_file(name).exists():
            with _open_text(run.root_file(name)) as f:
                return pd.read_csv(f, sep=run.delimiter, low_memory=False)
    raise MissingFile(f"{run.path} has no {run.prefix}output_legs.csv(.zst/.gz)")


def activity_coordinates(path: Path, cache_dir: Path) -> np.ndarray:
    """x, y of every activity in the plans of a population file (cached in cache_dir as .npy)."""
    cache = cache_dir / "population.activities.npy"
    if cache.exists():
        return np.load(cache)
    xs = []
    with _open_text(path) as f:
        for _, el in ET.iterparse(f, events=("end",)):
            if el.tag == "activity" and el.get("x") is not None:
                xs.append((float(el.get("x")), float(el.get("y"))))
            elif el.tag == "person":
                el.clear()
    arr = np.array(xs)
    np.save(cache, arr)
    return arr
