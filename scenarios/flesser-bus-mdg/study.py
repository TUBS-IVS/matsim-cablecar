"""Run the 24 published scheduled-feeder cases and verify their event outputs."""

import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
import csv
import gzip
import math
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

from generate import AREAS, BOARDING_SECONDS, FEEDERS, FIRST_ARRIVAL, HEADWAYS, SYSTEMS, clock, generate, scheduled_arrivals


def read_table(path):
    opener = gzip.open if path.suffix == ".gz" else open
    with opener(path, "rt", encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream, delimiter=";"))


def write_rows(path, rows):
    with path.open("w", newline="", encoding="utf-8") as file:
        writer = csv.DictWriter(file, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)


def validate(run, system, feeder, headway, *, arrivals=None, transfers_per_arrival=None):
    it = run / "ITERS/it.0"
    seats, interval = SYSTEMS[system]
    load = FEEDERS[feeder][0] if transfers_per_arrival is None else transfers_per_arrival
    if arrivals is None:
        arrivals = scheduled_arrivals(headway)
    expected = {f"{feeder}_{n:02}": t for n, t in enumerate(arrivals)}
    cars = ET.parse(run / "output_cablecar.xml")
    if (int(cars.find("cabinType").get("capacity")), float(cars.find("line/route").get("headwaySeconds"))) != (seats, interval):
        raise ValueError(f"{run}: cabin capacity or interval differs from the reference")
    profile = cars.find("line/route/stop[@station='A']").get("boardingProfile")
    if float(cars.find(f"serviceTimeProfile[@id='{profile}']").get("value")) != BOARDING_SECONDS[system]:
        raise ValueError(f"{run}: inconsistent boarding time for {system}")
    visits = read_table(it / "0.cablecar_feeder_arrivals.csv")
    if len(visits) != len(expected) or {r["vehicle"] for r in visits} != expected.keys():
        raise ValueError(f"{run}: incomplete or unexpected feeder vehicles")
    for r in visits:
        if r["arrival"] != clock(expected[r["vehicle"]]) or (int(r["alighting"]), int(r["transferring"])) != (load, load):
            raise ValueError(f"{run}: unexpected arrival or incomplete transfer from {r['vehicle']}")
    passengers = read_table(it / "0.cablecar_passengers.csv.gz")
    total = len(expected) * load
    if len(passengers) != total or len({r["person"] for r in passengers}) != total:
        raise ValueError(f"{run}: missing or duplicate passengers")
    entry_times = {v: [] for v in expected}
    cabin_loads = Counter()
    for r in passengers:
        if r["state"] != "BOARDED" or r["feederVehicle"] not in expected:
            raise ValueError(f"{run}: passenger did not complete a scheduled transfer")
        entry_times[r["feederVehicle"]].append(float(r["queueEntry"]))
        cabin_loads[r["vehicle"]] += 1
    if max(cabin_loads.values()) > seats:
        raise ValueError(f"{run}: cable-car cabin capacity exceeded")
    for vehicle, times in entry_times.items():
        if len(times) != load or len(set(times)) != 1 or not 0 <= times[0] - expected[vehicle] < 60:
            raise ValueError(f"{run}: {vehicle} did not arrive as a single batch in the scheduled minute")
    stations = {r["station"]: r for r in read_table(it / "0.cablecar_stations.csv")}
    a = stations["A"]
    if int(a["boardings"]) != total or int(stations["B"]["alightings"]) != total or int(a["censored"]) != 0:
        raise ValueError(f"{run}: incomplete journeys")
    if not math.isclose(float(a["nominalMu"]), 60 * seats / interval):
        raise ValueError(f"{run}: unexpected service capacity")
    by_minute = {int(r["minute"]): r for r in read_table(it / "0.cablecar_queue_per_minute.csv")
                 if r["station"] == "A" and r["route"] == "AB"}
    minutes = []
    initial = FIRST_ARRIVAL // 60
    queue = 0
    active_arrivals = {int(times[0] // 60) for times in entry_times.values()}
    for m in range(60):
        r = by_minute.get(initial + m)
        if r is None:
            if queue or initial + m in active_arrivals:
                raise ValueError(f"{run}: no output for active minute {m + 1}")
            # The contrib omits entirely idle minutes.
            r = dict(queueEntries=0, servicesStarted=0, waitingAtEnd=0, maxWaiting=0, maxWait="")
        queue += int(r["queueEntries"]) - int(r["servicesStarted"])
        if queue != int(r["waitingAtEnd"]):
            raise ValueError(f"{run}: inconsistent queue balance in minute {m + 1}")
        minutes.append(dict(system=system, feeder=feeder, minute=m + 1, arrivals=int(r["queueEntries"]),
                            service_starts=int(r["servicesStarted"]), end_queue=queue, max_queue=int(r["maxWaiting"]),
                            max_person_wait_min=float(r["maxWait"]) / 60 if r["maxWait"] else ""))
    end_peak = max(r["end_queue"] for r in minutes)
    drain = 0 if queue == 0 else next((m - (initial + 59) for m in sorted(by_minute)
                                        if m > initial + 59 and int(by_minute[m]["waitingAtEnd"]) == 0), None)
    if drain is None:
        raise ValueError(f"{run}: queue did not drain")
    summary = dict(system=system, feeder=feeder, headway_min=headway, load=load, arrivals=len(expected),
                   transferred=total, cabin_seats=seats, cabin_interval_s=interval, nominal_p_h=3600*seats/interval,
                   boarding_s=BOARDING_SECONDS[system], full_cabins=sum(n == seats for n in cabin_loads.values()),
                   max_observed_cabin_load=max(cabin_loads.values()),
                   queue_at_60=queue, max_minute_end_queue=end_peak, max_event_queue=int(a["maxWaiting"]),
                   area_minute_end_m2=round(0.3*end_peak, 1), area_event_peak_m2=round(float(a["requiredArea"]), 1),
                   area_thesis_table6_m2=AREAS[system][list(FEEDERS).index(feeder)] if transfers_per_arrival is None else "",
                   mean_wait_min=float(a["waitMean"])/60, p95_wait_min=float(a["waitP95"])/60,
                   max_wait_min=float(a["waitMax"])/60, waits_at_least_20min=int(a["waitsAtLeast20Min"]),
                   drain_after_hour_min=drain)
    return summary, minutes


def run_case(root, java_args, pair, previous_bus):
    system, feeder = pair
    headway = HEADWAYS[system][list(FEEDERS).index(feeder)]
    directory = root / f"{system}_{feeder}"
    run = directory / "run"
    if previous_bus and pair == ("MDG", "bus"):
        run = previous_bus
    elif not (run / "stopwatch.csv").is_file():
        generate(directory / "input", system, feeder, headway)
        with (directory / "console.log").open("w", encoding="utf-8") as log:
            subprocess.run([*java_args, "run", "--config", str(directory / "input/config.xml"),
                            "--output", str(run), "--iterations", "0"], stdout=log, stderr=subprocess.STDOUT, check=True)
    summary, minutes = validate(run, system, feeder, headway)
    print(f"{system} / {feeder}: {summary['transferred']} completed transfers", flush=True)
    return summary, minutes


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    launcher = parser.add_mutually_exclusive_group(required=True)
    launcher.add_argument("--jar", type=Path)
    launcher.add_argument("--classpath-args", type=Path)
    parser.add_argument("--previous-bus", type=Path)
    parser.add_argument("--workers", type=int, default=2)
    parser.add_argument("--feeders", choices=FEEDERS, nargs="+", default=list(FEEDERS))
    args = parser.parse_args()
    root = args.directory.resolve()
    root.mkdir(exist_ok=True, parents=True)
    java = ["java", "-Xmx2g", "-Djava.awt.headless=true", "-Dmatsim.preferLocalDtds=true"]
    if args.jar:
        java += ["-jar", str(args.jar.resolve())]
    else:
        java += ["@" + str(args.classpath_args.resolve()), "org.matsim.contrib.cablecar.examples.RunCablecar"]
    pairs = [(s, f) for s in SYSTEMS for f in args.feeders]
    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        results = list(pool.map(lambda p: run_case(root, java, p, args.previous_bus), pairs))
    write_rows(root / "systems.csv", [s for s, _ in results])
    write_rows(root / "minutes.csv", [r for _, rows in results for r in rows])
