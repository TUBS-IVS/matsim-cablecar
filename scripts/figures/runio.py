"""Readers for a matsim-cablecar run and the Sioux Falls inputs used by the figures."""

from __future__ import annotations

import gzip
import io
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

import numpy as np
import pandas as pd

_ATTR = re.compile(r'(\w+)="([^"]*)"')
_EVENT_TYPES = ("cablecarPassengerService", "cablecarStopVisitClosed", "VehicleArrivesAtFacility",
                "VehicleDepartsAtFacility", "waitingForPt")


def _open_text(path: Path):
    if path.suffix == ".zst":
        import zstandard
        return io.TextIOWrapper(zstandard.ZstdDecompressor().stream_reader(open(path, "rb")), encoding="utf-8")
    if path.suffix == ".gz":
        return gzip.open(path, "rt", encoding="utf-8")
    return open(path, encoding="utf-8")


def iteration_dir(run: Path, iteration: int) -> Path:
    return run / "ITERS" / f"it.{iteration}"


def _events_file(run: Path, iteration: int) -> Path:
    for name in (f"{iteration}.events.xml.zst", f"{iteration}.events.xml.gz", f"{iteration}.events.xml"):
        path = iteration_dir(run, iteration) / name
        if path.exists():
            return path
    raise FileNotFoundError(f"no events file for iteration {iteration} in {run}")


def cablecar_events(run: Path, iteration: int) -> pd.DataFrame:
    """The cable car events of one iteration (service, visit closed, cabin arrivals and departures, queue entries).

    The first call scans the events file and caches the result next to it as N.cablecar_events_cache.csv.gz.
    """
    cache = iteration_dir(run, iteration) / f"{iteration}.cablecar_events_cache.csv.gz"
    if cache.exists():
        return pd.read_csv(cache)
    rows = []
    with _open_text(_events_file(run, iteration)) as lines:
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


def stations_csv(run: Path, iteration: int) -> pd.DataFrame:
    return pd.read_csv(iteration_dir(run, iteration) / f"{iteration}.cablecar_stations.csv", sep=";")


def queue_per_minute(run: Path, iteration: int) -> pd.DataFrame:
    return pd.read_csv(iteration_dir(run, iteration) / f"{iteration}.cablecar_queue_per_minute.csv", sep=";")


def passengers(run: Path, iteration: int) -> pd.DataFrame:
    return pd.read_csv(iteration_dir(run, iteration) / f"{iteration}.cablecar_passengers.csv.gz", sep=";")


def analysed_iterations(run: Path) -> list[int]:
    its = []
    for d in (run / "ITERS").iterdir():
        n = int(d.name.split(".")[1])
        if (d / f"{n}.cablecar_stations.csv").exists():
            its.append(n)
    return sorted(its)


def trajectories(run: Path, iteration: int) -> list[dict]:
    with open(iteration_dir(run, iteration) / f"{iteration}.cablecar_trajectories.json", encoding="utf-8") as f:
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


def legs(run: Path) -> pd.DataFrame:
    """MATSim's output_legs of a run (the last iteration), whichever compression it has."""
    for name in ("output_legs.csv.zst", "output_legs.csv.gz", "output_legs.csv"):
        if (run / name).exists():
            with _open_text(run / name) as f:
                return pd.read_csv(f, sep=";", low_memory=False)
    raise FileNotFoundError(f"{run} has no output_legs.csv(.zst/.gz)")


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
