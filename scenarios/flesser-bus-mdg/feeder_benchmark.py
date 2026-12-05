"""Benchmark partial bus, BRT and metro transfers onto the same eight-place gondolas."""

import argparse
from bisect import bisect_left
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
import math
from pathlib import Path
import subprocess

from generate import FEEDERS, FIRST_ARRIVAL, generate
from sharing_study import ALPHA, GAMMA, MODES, SEEDS, check_rule, prepare
from study import read_table, validate, write_rows


FEEDER_TYPES = {"bus": "bus", "brt": "brt", "metro": "subway"}
DEFAULT_TRANSFERS = {"bus": 20, "brt": 50, "metro": 225}
DEFAULT_BETA = 1.4


def arrivals_for(headway):
    if not math.isfinite(headway) or headway <= 0:
        raise ValueError("Headways must be finite and positive.")
    interval = round(headway * 60)
    if not math.isclose(headway * 60, interval) or interval < 1:
        raise ValueError("Headways must resolve to a positive whole number of seconds.")
    return range(FIRST_ARRIVAL, FIRST_ARRIVAL + 3600, interval)


def analyse(directory, feeder, headway, transfers, mode, seed, coefficients, include_trace):
    run = directory / "run"
    arrivals = arrivals_for(headway)
    check_rule(run, mode, seed, **coefficients)
    summary, minutes = validate(run, "MDG", FEEDER_TYPES[feeder], headway, arrivals=arrivals,
                                transfers_per_arrival=transfers)
    people = read_table(run / "ITERS/it.0/0.cablecar_passengers.csv.gz")
    loads = Counter(p["vehicle"] for p in people)
    pulses = defaultdict(list)
    for p in people:
        pulses[float(p["queueEntry"])].append(float(p["serviceStart"]))
    if len(pulses) != len(arrivals) or any(len(batch) != transfers for batch in pulses.values()):
        raise ValueError(f"{directory}: unexpected transfer pulse size or count")

    starts = sorted(t for batch in pulses.values() for t in batch)
    pulse_times = sorted(pulses)
    carryover = [i * transfers - bisect_left(starts, t) for i, t in enumerate(pulse_times) if i]
    ids = dict(feeder=feeder, headway_min=headway, model=mode, seed=seed)
    applied_beta = 0 if mode == "random" else coefficients["beta"]
    stochastic = mode in ("random", "pressure")
    metrics = dict(**ids, vehicle_capacity=FEEDERS[FEEDER_TYPES[feeder]][0], transfers_per_vehicle=transfers,
                   alpha=coefficients["alpha"] if stochastic else "",
                   beta=applied_beta if stochastic else "",
                   gamma=coefficients["gamma"] if stochastic else "",
                   arrivals=len(arrivals), completed=summary["transferred"], max_queue=summary["max_event_queue"],
                   queue_at_0830=summary["queue_at_60"], mean_wait_min=summary["mean_wait_min"],
                   p95_wait_min=summary["p95_wait_min"], max_wait_min=summary["max_wait_min"],
                   occupied_cabins=len(loads), full_cabins=sum(n == 8 for n in loads.values()),
                   mean_occupied_load=len(people) / len(loads), gaps=len(carryover),
                   cleared_gaps=carryover.count(0), max_carryover=max(carryover, default=0))
    series = [dict(**ids, minute=r["minute"], waiting=r["end_queue"], peak=r["max_queue"]) for r in minutes]
    trace = []
    if include_trace:
        # Use queue entry and virtual service start, as in the station analysis. A minute-end snapshot
        # would miss an entire bus pulse if the last of its passengers starts within that minute.
        end = FIRST_ARRIVAL + min(3600, round(3 * headway * 60))
        changes = Counter({FIRST_ARRIVAL: 0, end: 0})
        for t, batch in pulses.items():
            if t < end:
                changes[t] += len(batch)
            for start in batch:
                if start < end:
                    changes[start] -= 1
        waiting = 0
        for t, change in sorted(changes.items()):
            waiting += change
            trace.append(dict(**ids, elapsed_s=round(t - FIRST_ARRIVAL, 4), waiting=waiting))
    return metrics, series, trace


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("work", type=Path)
    parser.add_argument("--results", required=True, type=Path)
    parser.add_argument("--jar", type=Path, help="Omit to reanalyse the existing runs.")
    parser.add_argument("--headways", type=float, nargs="+", default=(10, 7.5, 5))
    parser.add_argument("--feeders", choices=FEEDER_TYPES, nargs="+", default=list(FEEDER_TYPES))
    for feeder, count in DEFAULT_TRANSFERS.items():
        parser.add_argument(f"--{feeder}-transfers", type=int, default=count)
    for name, value in dict(alpha=ALPHA, beta=DEFAULT_BETA, gamma=GAMMA).items():
        parser.add_argument(f"--{name}", type=float, default=value)
    parser.add_argument("--seeds", nargs="+", type=int, default=SEEDS)
    parser.add_argument("--workers", type=int, default=2)
    args = parser.parse_args()
    if any(len(values) != len(set(values)) for values in (args.seeds, args.headways, args.feeders)):
        parser.error("Use each seed, headway and feeder only once.")
    params = dict(alpha=args.alpha, beta=args.beta, gamma=args.gamma)
    if not all(map(math.isfinite, params.values())) or args.beta < 0 or args.gamma < 0:
        parser.error("Coefficients must be finite and beta and gamma nonnegative.")
    if args.jar and not args.jar.is_file():
        parser.error(f"Cannot find runner {args.jar}")

    cases = []
    for feeder in args.feeders:
        transfers = getattr(args, f"{feeder}_transfers")
        if not 1 <= transfers <= FEEDERS[FEEDER_TYPES[feeder]][0]:
            parser.error(f"Transfers per {feeder} must lie within vehicle capacity.")
        for headway in args.headways:
            directory = args.work.resolve() / f"{feeder}-{headway:g}min"
            arrivals = arrivals_for(headway)
            if args.jar:
                if directory.exists():
                    parser.error(f"Use a fresh work directory for {directory} or omit --jar to reanalyse.")
                generate(directory / "input", "MDG", FEEDER_TYPES[feeder], headway, arrivals=arrivals,
                         transfers_per_arrival=transfers)
            for mode in MODES:
                # The deterministic reference is identical across the five seeds in the reference experiment.
                for seed in args.seeds[:1] if mode in ("fifo", "step") else args.seeds:
                    cases.append((directory, feeder, headway, transfers, mode, seed))

    def run_case(case):
        source, feeder, headway, transfers, mode, seed = case
        directory = source / f"{mode}-{seed}"
        if args.jar:
            prepare(directory, mode, seed, source / "input", **params)
            with (directory / "console.log").open("x", encoding="utf-8") as log:
                subprocess.run(["java", "-Xmx1g", "-Djava.awt.headless=true", "-Dmatsim.preferLocalDtds=true",
                                "-jar", str(args.jar.resolve()), "run", "--config", str(directory / "config.xml"),
                                "--output", str(directory / "run"), "--iterations", "0"],
                               stdout=log, stderr=subprocess.STDOUT, check=True)
        return analyse(directory, feeder, headway, transfers, mode, seed, params, seed == args.seeds[0])

    # Validate one complete transfer and output path before launching the batch.
    results = [run_case(cases[0])]
    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        results.extend(pool.map(run_case, cases[1:]))
    args.results.mkdir(parents=True, exist_ok=True)
    write_rows(args.results / "runs.csv", [metrics for metrics, _, _ in results])
    write_rows(args.results / "queues.csv", [row for _, series, _ in results for row in series])
    write_rows(args.results / "pulses.csv", [row for _, _, trace in results for row in trace])
    print(f"{len(results)} validated runs, {sum(m['completed'] for m, _, _ in results):,} completed transfers")


if __name__ == "__main__":
    main()
