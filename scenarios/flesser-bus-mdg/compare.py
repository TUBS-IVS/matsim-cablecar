"""Verify the regular-bus benchmark and write comparable minute-end queue measurements."""

import argparse
from pathlib import Path

from study import validate, write_rows


# Approximate values read from the dashed regular-bus queue in Fig. 3, upper panel.
FIGURE_QUEUE = {15: 300, 30: 600, 45: 900, 60: 1200}


def compare(run):
    _, minutes = validate(run, "MDG", "bus", 1)
    rows = []
    for row in minutes:
        minute = row["minute"]
        if row["arrivals"] != 80:
            raise ValueError(f"Expected 80 transfers in peak minute {minute}")
        rows.append(dict(peak_minute=minute, queue_entries=row["arrivals"], service_starts=row["service_starts"],
                         queue_at_minute_end=row["end_queue"], queue_max_within_minute=row["max_queue"],
                         ideal_capacity_balance=20 * minute, thesis_figure_approx=FIGURE_QUEUE.get(minute, ""),
                         max_individual_wait_of_arrivals_min=round(row["max_person_wait_min"], 3)))
    comparison = run / "bus-queue-comparison.csv"
    write_rows(comparison, rows)
    return comparison


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run_directory", type=Path)
    print(compare(parser.parse_args().run_directory))
