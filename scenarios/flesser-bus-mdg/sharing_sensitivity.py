"""Run the full three-factor design on the nine MATSim feeder benchmarks."""

import argparse
from bisect import bisect_right
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
import gzip
from itertools import product
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

from feeder_benchmark import DEFAULT_TRANSFERS, FEEDER_TYPES, analyse, arrivals_for
from generate import generate, write_xml
from sharing_study import ALPHA, BETA, GAMMA, SEEDS, prepare
from study import read_table, write_rows


LEVELS = {"alpha": (1.6, ALPHA, 3.6), "beta": (0.0, BETA / 2, BETA), "gamma": (3.0, GAMMA, 5.0)}
HEADWAYS = (5, 7.5, 10)
DETAIL_BETAS = (0.025, 0.05, 0.1, 0.2, 0.35, 0.7)
# At 320 even the last seat with one person behind the head scores 38.6.
# This exceeds logit(nextDown(1.0)); decisions with nobody behind stay stochastic.
HIGH_BETAS = (5.6, 11.2, 22.4, 320.0)


def departures(run, metrics):
    passengers = read_table(run / "ITERS/it.0/0.cablecar_passengers.csv.gz")
    boarded = {p["person"]: p["vehicle"] for p in passengers}
    entries = sorted(float(p["queueEntry"]) for p in passengers)
    starts = sorted(float(p["serviceStart"]) for p in passengers)
    visits = {}
    assignments = []
    counts = Counter()
    with gzip.open(run / "output_events.xml.gz", "rb") as events:
        for line in events:
            if b'stop="cc_AB_A"' not in line:
                continue
            if b'kind="DURATION_ASSIGNED"' in line:
                e = ET.fromstring(line)
                assignments.append((e.attrib["person"], e.attrib["vehicle"]))
            elif b'type="cablecarStopVisitClosed"' in line:
                e = ET.fromstring(line)
                t = float(e.attrib["time"])
                load = int(e.attrib["occupancy"])
                reason = e.attrib["reason"]
                visits[e.attrib["vehicle"]] = reason
                counts[load] += 1
                if 0 < load < 8:
                    waiting = bisect_right(entries, t) - bisect_right(starts, t)
                    counts["partial_wait"] += waiting > 0
                    counts["sharing"] += reason == "SHARING_LIMIT"
    if sum(counts[i] for i in range(1, 9)) != metrics["occupied_cabins"] or counts[8] != metrics["full_cabins"]:
        raise ValueError(f"{run}: passenger records disagree with cabin departures")
    confirmed = set()
    for person, vehicle in assignments:
        if boarded[person] == vehicle:
            raise ValueError(f"{run}: passenger boarded the closed cabin")
        if visits[vehicle] == "SHARING_LIMIT":
            confirmed.add(person)
    return dict(partial_wait=counts["partial_wait"], sharing_closures=counts["sharing"],
                confirmed_deferrals=len(confirmed), **{f"load_{i}": counts[i] for i in range(1, 9)})


def simulate(directory, source, jar, mode, seed, coefficients):
    prepare(directory, mode, seed, source, **coefficients)
    config = directory / "config.xml"
    root = ET.parse(config).getroot()
    for module, name, value in (("controller", "createGraphsInterval", "0"),
                                ("cablecar", "writeGeometry", "false"),
                                ("cablecar", "writeTrajectories", "false"),
                                ("cablecar", "writeVehicleAnimation", "false")):
        root.find(f"module[@name='{module}']/param[@name='{name}']").set("value", value)
    write_xml(config, root, "config_v2.dtd")
    with (directory / "console.log").open("w", encoding="utf-8") as log:
        subprocess.run(["java", "-Xmx768m", "-XX:ActiveProcessorCount=2", "-XX:+UseSerialGC",
                        "-XX:TieredStopAtLevel=1", "-Djava.awt.headless=true", "-Dmatsim.preferLocalDtds=true",
                        "-jar", str(jar), "run", "--config", str(config), "--output", str(directory / "run"),
                        "--iterations", "0"], check=True, stdout=log, stderr=subprocess.STDOUT)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("work", type=Path)
    parser.add_argument("--results", required=True, type=Path)
    parser.add_argument("--jar", type=Path, help="Omit to reanalyse the existing runs.")
    parser.add_argument("--benchmark", type=Path, help="Reuse inputs and completed default runs from feeder_benchmark.py.")
    parser.add_argument("--workers", type=int, default=4)
    study = parser.add_mutually_exclusive_group()
    study.add_argument("--fifo-reference", action="store_true", help="Measure the capacity-only control at each operating point.")
    study.add_argument("--metro-detail", action="store_true", help="Resolve the onset of carryover at the five-minute metro.")
    study.add_argument("--pressure-limit", action="store_true", help="Extend queue pressure to saturation for all five-minute feeders.")
    args = parser.parse_args()
    if args.workers < 1 or (args.jar and not args.jar.is_file()):
        parser.error("Provide a positive worker count and an existing runner JAR.")
    work = args.work.resolve()
    archive = args.benchmark.resolve() if args.benchmark else None
    jar = args.jar.resolve() if args.jar else None
    cases = []
    # Begin with the most demanding low-throughput case so its observation horizon is checked up front.
    if args.fifo_reference:
        operating_points = product(("metro", "bus", "brt"), HEADWAYS)
        settings = []
        filename = "fifo-reference.csv"
    elif args.metro_detail:
        operating_points = [("metro", 5)]
        settings = list(product([ALPHA], DETAIL_BETAS, [GAMMA]))
        filename = "metro-detail.csv"
    elif args.pressure_limit:
        operating_points = product(("metro", "bus", "brt"), [5])
        settings = list(product([ALPHA], HIGH_BETAS, [GAMMA]))
        filename = "pressure-limit.csv"
    else:
        operating_points = product(("metro", "bus", "brt"), HEADWAYS)
        settings = list(product(LEVELS["alpha"], LEVELS["beta"], reversed(LEVELS["gamma"])))
        filename = "runs.csv"
    for feeder, headway in operating_points:
        key = f"{feeder}-{headway:g}min"
        source = (archive or work) / key / "input"
        if not (source / "config.xml").is_file():
            if archive or not jar:
                parser.error(f"Missing feeder input at {source}")
            generate(source, "MDG", FEEDER_TYPES[feeder], headway, arrivals=arrivals_for(headway),
                     transfers_per_arrival=DEFAULT_TRANSFERS[feeder])
        # Older benchmark archives used 2.8 for the pressure policy. Read the
        # executed value so both generations can supply their matching grid cell.
        archive_beta = None
        if archive and settings and not (args.metro_detail or args.pressure_limit):
            executed = ET.parse(archive / key / f"pressure-{SEEDS[0]}" / "run/output_config.xml")
            pressure = executed.find("module[@name='cablecar']/parameterset[@type='stochasticSharing']/param[@name='beta']")
            archive_beta = float(pressure.attrib["value"])
        for a, b, g in settings:
            mode = "random" if b == 0 else "pressure"
            for seed in SEEDS:
                directory = work / key / f"a{a:g}-b{b:g}-g{g:g}-{seed}"
                if archive and a == ALPHA and g == GAMMA and b in (0, archive_beta):
                    directory = archive / key / f"{mode}-{seed}"
                cases.append((directory, source, feeder, headway, a, b, g, mode, seed))
        if not (args.metro_detail or args.pressure_limit):
            control = "fifo" if args.fifo_reference else "step"
            cases.append(((archive or work) / key / f"{control}-{SEEDS[0]}", source, feeder, headway,
                          ALPHA, BETA, GAMMA, control, SEEDS[0]))

    def run_case(case):
        directory, source, feeder, h, a, b, g, mode, seed = case
        coefficients = dict(alpha=a, beta=b, gamma=g)
        if not (directory / "run/output_config.xml").is_file():
            if not jar or (archive and directory.is_relative_to(archive)):
                raise FileNotFoundError(f"Missing outputs at {directory}")
            simulate(directory, source, jar, mode, seed, coefficients)
        metrics, _, _ = analyse(directory, feeder, h, DEFAULT_TRANSFERS[feeder], mode, seed, coefficients, False)
        return {**metrics, **departures(directory / "run", metrics)}

    first = run_case(cases[0])
    print(f"Pilot passed: {first['completed']} passengers, p95 {first['p95_wait_min']:.2f} min", flush=True)
    args.results.mkdir(parents=True, exist_ok=True)
    rows = [first]
    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        for row in pool.map(run_case, cases[1:]):
            rows.append(row)
            if len(rows) % 100 == 0:
                print(f"{len(rows)}/{len(cases)} validated", flush=True)
    write_rows(args.results / filename, rows)
    print(f"{len(rows)} runs, {sum(r['completed'] for r in rows):,} completed transfers", flush=True)


if __name__ == "__main__":
    main()
