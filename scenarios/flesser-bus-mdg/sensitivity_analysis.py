"""Paired effects and an exact variance decomposition on the balanced MATSim grid."""

import argparse
import csv
from itertools import combinations, product
from pathlib import Path

import numpy as np

from feeder_benchmark import DEFAULT_TRANSFERS
from sharing_sensitivity import HEADWAYS, LEVELS, SEEDS
from study import write_rows


PARAMETERS = tuple(LEVELS)
METRICS = ("p95_wait_min", "mean_wait_min", "max_carryover", "max_queue", "queue_at_0830",
           "mean_occupied_load", "full_pct", "partial_wait_pct", "sharing_closure_pct",
           "confirmed_deferral_pct", "uncleared_gaps_pct")
SUBSETS = [subset for n in (1, 2, 3) for subset in combinations(range(3), n)]
DEFAULT = (1, 1, 1)


def rates(row):
    occupied = int(row["occupied_cabins"])
    num = lambda name: int(row[name])
    return {**row, "full_pct": 100 * num("full_cabins") / occupied,
            "partial_wait_pct": 100 * num("partial_wait") / occupied,
            "sharing_closure_pct": 100 * num("sharing_closures") / occupied,
            "confirmed_deferral_pct": 100 * num("confirmed_deferrals") / num("completed"),
            "uncleared_gaps_pct": 100 * (num("gaps") - num("cleared_gaps")) / num("gaps")}


def read_design(directory):
    grid, step = {}, {}
    with (directory / "runs.csv").open(newline="", encoding="utf-8") as file:
        for raw in csv.DictReader(file):
            row = rates(raw)
            case = row["feeder"], float(row["headway_min"])
            if case[0] not in DEFAULT_TRANSFERS or case[1] not in HEADWAYS:
                raise ValueError(f"Unexpected operating point {case}")
            if int(row["completed"]) != DEFAULT_TRANSFERS[case[0]] * int(60 / case[1]):
                raise ValueError(f"Incomplete cohort for {case}")
            if row["model"] == "step":
                if case in step:
                    raise ValueError(f"Duplicate reference for {case}")
                step[case] = {m: float(row[m]) for m in METRICS}
                continue
            if case not in grid:
                grid[case] = {m: np.full((3, 3, 3, len(SEEDS)), np.nan) for m in METRICS}
            index = tuple(LEVELS[p].index(float(row[p])) for p in PARAMETERS) + (SEEDS.index(int(row["seed"])),)
            if np.isfinite(grid[case][METRICS[0]][index]):
                raise ValueError(f"Duplicate factorial cell {case} {index}")
            for m in METRICS:
                grid[case][m][index] = float(row[m])
    if set(grid) != set(product(DEFAULT_TRANSFERS, HEADWAYS)) or set(step) != set(grid):
        raise ValueError("Missing operating points or reference cases")
    if any(not np.isfinite(data).all() for case in grid.values() for data in case.values()):
        raise ValueError("Incomplete factorial grid")
    return grid, step


def components(cells):
    """Orthogonal main and interaction terms for an equally weighted Cartesian grid."""
    pieces = {(): cells.mean()}
    for subset in SUBSETS:
        others = tuple(i for i in range(3) if i not in subset)
        marginal = cells.mean(axis=others, keepdims=True)
        pieces[subset] = marginal - sum(term for key, term in pieces.items() if set(key) < set(subset))
    variances = {key: np.mean(pieces[key] ** 2) for key in SUBSETS}
    if not np.allclose(sum(pieces.values()), cells) or not np.isclose(sum(variances.values()), cells.var()):
        raise ArithmeticError("Factorial decomposition failed")
    return variances


def export(directory, grid, step):
    summaries, contrasts, importance = [], [], []
    for (feeder, h), data in grid.items():
        ids = dict(feeder=feeder, headway_min=h)
        for i, j, k in product(range(3), repeat=3):
            coord = (i, j, k)
            cell = {**ids, **{p: LEVELS[p][v] for p, v in zip(PARAMETERS, coord)}}
            for m, values in data.items():
                seeds = values[coord]
                cell[m] = seeds.mean()
                cell[m + "_min"] = seeds.min()
                cell[m + "_max"] = seeds.max()
            summaries.append(cell)
        for m, values in data.items():
            cells = values.mean(axis=-1)
            variances = components(cells)
            between = cells.var()
            within = values.var(axis=-1).mean()
            if not np.isclose(between + within, values.var()):
                raise ArithmeticError("Within-cell and between-cell variances do not add up")
            allocation = {**ids, "metric": m, "between_variance": between, "within_variance": within,
                          "grid_mean": cells.mean(), "grid_min": cells.min(), "grid_max": cells.max(),
                          "default": cells[DEFAULT], "step_rule": step[feeder, h][m]}
            for subset, variance in variances.items():
                name = "_".join(PARAMETERS[d] for d in subset)
                allocation[name + "_pct"] = 100 * variance / between if between > 1e-20 else ""
            importance.append(allocation)
            for dim, p in enumerate(PARAMETERS):
                by_level = values.mean(axis=tuple(d for d in range(3) if d != dim))
                fixed = list(DEFAULT)
                fixed[dim] = slice(None)
                for lo, hi in ((0, 1), (1, 2), (0, 2)):
                    for label, levels in (("factorial_average", by_level), ("other_parameters_at_default", values[tuple(fixed)])):
                        diff = levels[hi] - levels[lo]
                        contrasts.append({**ids, "metric": m, "parameter": p, "from": LEVELS[p][lo],
                                          "to": LEVELS[p][hi], "comparison": label, "mean_change": diff.mean(),
                                          "min_paired_seed_change": diff.min(), "max_paired_seed_change": diff.max()})
    for name, rows in (("cells", summaries), ("paired-effects", contrasts), ("variance", importance)):
        write_rows(directory / (name + ".csv"), rows)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path)
    path = parser.parse_args().results
    export(path, *read_design(path))
