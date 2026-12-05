"""Compare capacity-only FIFO and three sharing rules on the 4,800-passenger bus feeder."""

import argparse
from bisect import bisect_right
from concurrent.futures import ThreadPoolExecutor
import gzip
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

from generate import FIRST_ARRIVAL, clock, write_xml
from study import read_table, validate, write_rows


SCENARIO = Path(__file__).resolve().parent
MODES = ("fifo", "step", "random", "pressure")
SEEDS = (4711, 4712, 4713, 4714, 4715)
ALPHA, BETA, GAMMA = 2.6, 2.8, 4.0
STEP = dict(partySize="2", aloneUpToQueue="5", fullFromQueue="20")


def prepare(directory, mode, seed, scenario=SCENARIO, *, alpha=ALPHA, beta=BETA, gamma=GAMMA):
    directory.mkdir(parents=True, exist_ok=True)
    config = ET.parse(scenario / "config.xml").getroot()
    cablecar = config.find("module[@name='cablecar']")
    boarding = cablecar.find("param[@name='boardingModel']")
    if boarding is None:
        boarding = ET.Element("param", name="boardingModel")
        cablecar.insert(0, boarding)
    boarding.set("value", "stochastic" if mode in ("random", "pressure") else "fifo")
    for module, name in (("plans", "inputPlansFile"), ("network", "inputNetworkFile"),
                         ("transit", "vehiclesFile"), ("transit", "transitScheduleFile")):
        param = config.find(f"module[@name='{module}']/param[@name='{name}']")
        param.set("value", Path(os.path.relpath(scenario / param.get("value"), directory)).as_posix())
    cars = ET.parse(scenario / "cablecar.xml").getroot()
    if mode == "step":
        cars.insert(list(cars).index(cars.find("station")), ET.Element("sharingRule", id="leisure", **STEP))
        cars.find("line/route/stop[@station='A']").set("sharingRule", "leisure")
    elif mode in ("random", "pressure"):
        rule = ET.SubElement(cablecar, "parameterset", type="stochasticSharing")
        for name, value in dict(alpha=alpha, beta=beta if mode == "pressure" else 0, gamma=gamma).items():
            ET.SubElement(rule, "param", name=name, value=str(value))
    with (directory / "cablecar.xml").open("wb") as stream:
        stream.write(b'<?xml version="1.0" encoding="UTF-8"?>\n<!DOCTYPE cablecar SYSTEM "cablecar_v1.dtd">\n')
        ET.ElementTree(cars).write(stream, encoding="utf-8")
    config.find("module[@name='global']/param[@name='randomSeed']").set("value", str(seed))
    # Observe the same supply until its final arrival for every boarding policy.
    last_departure = cars.find("line/route").get("lastDeparture")
    h, m, s = map(int, last_departure.split(":"))
    config.find("module[@name='qsim']/param[@name='endTime']").set("value", clock(h*3600 + m*60 + s + 180))
    write_xml(directory / "config.xml", config, "config_v2.dtd")


def check_rule(run, mode, seed, *, alpha=ALPHA, beta=BETA, gamma=GAMMA):
    config = ET.parse(run / "output_config.xml")
    settings = config.find("module[@name='cablecar']/parameterset[@type='stochasticSharing']")
    boarding = config.find("module[@name='cablecar']/param[@name='boardingModel']")
    expected_model = "fifo" if mode in ("fifo", "step") else "stochastic"
    if boarding is not None and boarding.get("value") != expected_model:
        raise ValueError(f"{run}: wrong global boarding model")
    actual_seed = int(config.find("module[@name='global']/param[@name='randomSeed']").get("value"))
    if mode not in MODES or actual_seed != seed or (settings is None) != (mode in ("fifo", "step")):
        raise ValueError(f"{run}: wrong seed or model in the executed configuration")
    cars = ET.parse(run / "output_cablecar.xml")
    stop = cars.find("line/route/stop[@station='A']")
    if mode == "fifo":
        if stop.get("sharingRule"):
            raise ValueError(f"{run}: capacity-only FIFO cannot have a local sharing override")
    elif mode == "step":
        rule = cars.find(f"sharingRule[@id='{stop.get('sharingRule')}']")
        if rule is None or any(rule.get(k) != v for k, v in STEP.items()):
            raise ValueError(f"{run}: wrong local sharing rule")
    else:
        coefficients = {p.get("name"): float(p.get("value")) for p in settings.findall("param")}
        if stop.get("sharingRule") or coefficients != dict(alpha=alpha, beta=beta if mode == "pressure" else 0, gamma=gamma):
            raise ValueError(f"{run}: local override or incorrect stochastic coefficients")


def collect(run, mode, seed):
    summary, _ = validate(run, "MDG", "bus", 1)
    it = run / "ITERS/it.0"
    check_rule(run, mode, seed)
    ids = dict(model=mode, seed=seed)
    loads = [0] * 9
    last_departures = []
    with gzip.open(run / "output_events.xml.gz", "rb") as stream:
        for line in stream:
            if b'type="cablecarStopVisitClosed"' not in line:
                continue
            visit = ET.fromstring(line)
            if visit.get("stop") != "cc_AB_A":
                continue
            time = int(float(visit.attrib["time"]))
            load = int(visit.attrib["occupancy"])
            if FIRST_ARRIVAL <= time < FIRST_ARRIVAL + 3600:
                loads[load] += 1
            # Inspect the minute around 08:50 when the baseline queue clears.
            if FIRST_ARRIVAL + 80*60 - 16 <= time <= FIRST_ARRIVAL + 80*60 + 40:
                last_departures.append(dict(**ids, departure=clock(time), occupancy=load, reason=visit.attrib["reason"]))
    if sum(loads) != 450:
        raise ValueError(f"{run}: expected 450 departures in the common peak hour, found {sum(loads)}")
    metrics = dict(**ids, completed=summary["transferred"], queue_at_0830=summary["queue_at_60"],
                   peak_queue=summary["max_event_queue"], mean_wait_min=summary["mean_wait_min"],
                   p95_wait_min=summary["p95_wait_min"], drain_min=summary["drain_after_hour_min"],
                   peak_full_pct=100 * loads[8] / sum(loads),
                   peak_mean_load=sum(n * count for n, count in enumerate(loads)) / sum(loads))
    hist = [dict(**ids, occupancy=n, departures=count) for n, count in enumerate(loads)]
    queue = {int(r["minute"]): int(r["waitingAtEnd"]) for r in read_table(it / "0.cablecar_queue_per_minute.csv")
             if r["station"] == "A" and r["route"] == "AB"}
    series = [dict(**ids, elapsed_min=m+1, waiting=queue.get(FIRST_ARRIVAL // 60 + m, 0)) for m in range(150)]
    waits = sorted(float(p["wait"]) / 60 for p in read_table(it / "0.cablecar_passengers.csv.gz"))
    distribution = [dict(**ids, wait_min=m, boarded_pct=100 * bisect_right(waits, m) / len(waits))
                    for m in range(151)]
    return metrics, hist, series, distribution, last_departures


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("work", type=Path)
    parser.add_argument("--results", required=True, type=Path)
    parser.add_argument("--jar", type=Path, help="Omit to reanalyse existing runs.")
    parser.add_argument("--workers", type=int, default=2)
    parser.add_argument("--seeds", nargs="+", type=int, default=SEEDS)
    args = parser.parse_args()
    if len(set(args.seeds)) != len(args.seeds):
        parser.error("seeds must be unique")

    def run_case(case):
        mode, seed = case
        directory = args.work.resolve() / f"{mode}-{seed}"
        run = directory / "run"
        if args.jar:
            if directory.exists():
                raise FileExistsError(f"Use a fresh output directory for {directory} or omit --jar to reanalyse.")
            prepare(directory, mode, seed)
            with (directory / "console.log").open("x", encoding="utf-8") as log:
                subprocess.run(["java", "-Xmx2g", "-Djava.awt.headless=true", "-Dmatsim.preferLocalDtds=true",
                                "-jar", str(args.jar.resolve()), "run", "--config", str(directory / "config.xml"),
                                "--output", str(run), "--iterations", "0"], stdout=log, stderr=subprocess.STDOUT,
                               check=True)
        result = collect(run, mode, seed)
        print(f"{mode} / {seed}: {result[0]}", flush=True)
        return result

    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        runs = list(pool.map(run_case, [(mode, seed) for seed in args.seeds for mode in MODES]))
    args.results.mkdir(parents=True, exist_ok=True)
    write_rows(args.results / "runs.csv", [run[0] for run in runs])
    for column, name in enumerate(("occupancies", "queues", "waits", "last-departures"), start=1):
        write_rows(args.results / f"{name}.csv", [row for run in runs for row in run[column]])


if __name__ == "__main__":
    main()
