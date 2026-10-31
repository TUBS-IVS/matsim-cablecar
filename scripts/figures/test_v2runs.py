"""Tests for v2runs.py, the tables of the Sioux Falls v2 runs.

The runs are synthetic and tiny: a base run without a cable car (its modestats.csv and the costs of its buses) and cable
car variants (the KPI files, the stations file and the costs of an iteration). Every expected number is worked out by
hand in the test, so the tests pin what the script does with the files: the difference to the base in percentage
points, the shares of the mode before, the LOS shares and waits per station (also at a station that nobody boards at),
the maximum outside, the energy per passenger-km, the costs of the other pt lines against the base, and the fare
revenue. The files are read by column name: the columns that the script does not read, and the order of all columns,
may change. The readers themselves are tested in test_runio.py.
"""

import math
import subprocess
import sys
from pathlib import Path

import pytest

import runio
import v2runs
from runio import RunError

HERE = Path(__file__).resolve().parent

# The headers of the writers: CablecarStatsWriter (cablecar_stats.csv, cablecar_mode_shift.csv), CablecarReportWriter
# (cablecar_stations.csv) and CostWriter (cablecar_costs.csv)
STATS_COLUMNS = ["iteration", "line", "rides", "passengerKm", "transferShare", "ptTripShare", "waitMean", "waitMedian",
                 "waitP95", "waitMax", "losA", "losB", "losC", "losD", "losE", "losF", "waitsAtLeast20Min", "maxQueue",
                 "worstAreaLos", "cabinRuns", "cabinKm", "cabinHours", "seatKm", "loadFactor", "peakSectionLoad",
                 "peakRoute", "peakSection", "peakHour", "cabinsLeftWithFreeSeatsWhileWaiting", "censored",
                 "maxOutside", "costPerDay", "kWh"]
MODE_SHIFT_COLUMNS = ["iteration", "line", "modeBefore", "cablecarTrips"]
STATION_COLUMNS = ["station", "route", "stopFacility", "boardings", "alightings", "waitMean", "waitMedian", "waitP95",
                   "waitMax", "untilBoardedMean", "untilDepartureMean", "maxWaiting", "peakHourStart", "losA", "losB",
                   "losC", "losD", "losE", "losF", "peakLosA", "peakLosB", "peakLosC", "peakLosD", "peakLosE",
                   "peakLosF", "waitsAtLeast20Min", "longTrips", "openTrips", "requiredArea", "areaPerPersonAtPeak",
                   "areaLos", "nominalMu", "achievedPeakMu", "seatUtilisation", "cabinsLeftWithFreeSeatsWhileWaiting",
                   "closedBySharingLimit", "meanOccupancyAtDeparture", "queueAtPeakHourEnd", "drainMinutes",
                   "censored", "maxOutside", "walkIns", "outsideWaitMean", "outsideWaitMax"]
COST_COLUMNS = ["mode", "line", "capital", "staff", "maintenance", "insurance", "energy", "overhead", "total",
                "vehicleKm", "vehicleHours", "passengers", "passengerKm", "costPerPassenger", "costPerPassengerKm",
                "kWh", "kWhPerPassengerKm", "fareRevenue", "unsourcedShare"]


# --- building synthetic runs -----------------------------------------------------------------------------------

def write_csv(path, columns, rows, delimiter=";"):
    lines = [delimiter.join(columns)]
    for row in rows:
        lines.append(delimiter.join("" if row.get(c) is None else str(row[c]) for c in columns))
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def cost(mode, line, total, fare, **values):
    """A row of cablecar_costs.csv; the components and the operation are placeholders, an empty cell is None."""
    row = dict(mode=mode, line=line, capital=1, staff=1, maintenance=1, insurance=0, energy=1, overhead=1, total=total,
               vehicleKm=100, vehicleHours=5, passengers=10, passengerKm=20, costPerPassenger=1,
               costPerPassengerKm=1, fareRevenue=fare, unsourcedShare=0.5)
    row.update(values)
    return row


def stat(iteration, line="L1", **values):
    """A row of cablecar_stats.csv: only what the script reads is set."""
    row = dict(iteration=iteration, line=line, rides=0, passengerKm=0, maxOutside=0)
    row.update(values)
    return row


def shift(iteration, mode, trips, line="L1"):
    return dict(iteration=iteration, line=line, modeBefore=mode, cablecarTrips=trips)


def station(name, route, boardings, **values):
    """A row of cablecar_stations.csv; waits and LOS shares stay empty unless given."""
    row = dict(station=name, route=route, stopFacility=f"cc_{route}_{name}", boardings=boardings, alightings=0,
               censored=0, maxOutside=0)
    row.update(values)
    return row


def scrambled(columns, scramble):
    """The columns in the reverse order and with a new one at the end, as a changed writer could give them."""
    return list(reversed(columns)) + ["newColumnAtTheEnd"] if scramble else columns


def write_iteration(run, prefix, iteration, *, costs, stations=None, delimiter=";", scramble=False):
    """The files of one iteration: the costs of every run, the stations file of a cable car run."""
    directory = run / "ITERS" / f"it.{iteration}"
    directory.mkdir(parents=True, exist_ok=True)
    write_csv(directory / f"{prefix}{iteration}.cablecar_costs.csv", scrambled(COST_COLUMNS, scramble), costs,
              delimiter)
    if stations is not None:
        write_csv(directory / f"{prefix}{iteration}.cablecar_stations.csv", scrambled(STATION_COLUMNS, scramble),
                  stations, delimiter)


def write_run(root, name, *, modes, costs, stats=None, mode_shift=None, stations=None, run_id="auto", delimiter=";",
              iterations=(0, 2), last=None, sample=1.0, seed=4711, cablecar_file="cablecar.xml", scramble=False):
    """A run directory like MATSim writes it: the output config, modestats.csv and the costs of every iteration given;
    a cable car run (stats is not None) also has the two KPI files and the stations file. With scramble every file but
    modestats.csv has its columns in another order and a new one at the end."""
    run = root / name
    run.mkdir(parents=True)
    run_id = name if run_id == "auto" else run_id
    prefix = "" if run_id is None else f"{run_id}."
    last = max(iterations) if last is None else last
    file_param = "" if cablecar_file is None else f'\t\t<param name="cablecarFile" value="{cablecar_file}" />\n'
    (run / f"{prefix}output_config.xml").write_text(
        '<?xml version="1.0" ?>\n<!DOCTYPE config SYSTEM "http://www.matsim.org/files/dtd/config_v2.dtd">\n<config>\n'
        f'\t<module name="cablecar" >\n{file_param}\t\t<param name="sampleSize" value="{sample}" />\n\t</module>\n'
        f'\t<module name="controller" >\n\t\t<param name="lastIteration" value="{last}" />\n'
        f'\t\t<param name="runId" value="{"null" if run_id is None else run_id}" />\n\t</module>\n'
        f'\t<module name="global" >\n\t\t<param name="defaultDelimiter" value="{delimiter}" />\n'
        f'\t\t<param name="randomSeed" value="{seed}" />\n\t</module>\n</config>\n', encoding="utf-8")
    write_csv(run / f"{prefix}modestats.csv", list(modes[0]), modes, delimiter)
    if stats is not None:
        write_csv(run / f"{prefix}cablecar_stats.csv", scrambled(STATS_COLUMNS, scramble), stats, delimiter)
        write_csv(run / f"{prefix}cablecar_mode_shift.csv", scrambled(MODE_SHIFT_COLUMNS, scramble), mode_shift,
                  delimiter)
    for iteration in iterations:
        write_iteration(run, prefix, iteration, costs=costs, stations=stations, delimiter=delimiter,
                        scramble=scramble)
    return run


# The base: 70 % car, 20 % pt and 10 % walk at iteration 2, and the costs and fares of two bus lines
BASE_MODES = [dict(iteration=0, car=0.8, pt=0.15, walk=0.05), dict(iteration=2, car=0.7, pt=0.2, walk=0.1)]
BASE_COSTS = [cost("bus", "Line1", 1000, 300), cost("bus", "Line2", 2000, 400)]

# The MDG variant at iteration 2: car 69 %, pt 21.5 %, walk 9.5 %; 2,554 rides, at most 17 people waited outside
MDG_MODES = [dict(iteration=0, car=0.8, pt=0.15, walk=0.05), dict(iteration=2, car=0.69, pt=0.215, walk=0.095)]
MDG_STATS = [stat(0, rides=1000, passengerKm=1500, transferShare=0.5, ptTripShare=0.03, maxOutside=3),
             stat(2, rides=2554, passengerKm=4728.201, transferShare=0.875, ptTripShare=0.07, maxOutside=17)]
MDG_SHIFT = [shift(0, "cablecar", 1000), shift(0, "pt", 0), shift(0, "car", 0), shift(0, "walk", 0),
             shift(0, "unknown", 0),
             shift(2, "cablecar", 1800), shift(2, "pt", 100), shift(2, "car", 80), shift(2, "walk", 0),
             shift(2, "unknown", 20)]
# S/SN: 800 boardings; M/SN: a boarding station that nobody boards at; N/NS: 1,200 boardings, waits all in grade A
MDG_STATIONS = [station("S", "SN", 800, waitMean=12.5, waitP95=60, losA=0.9, losB=0.05, losC=0.03, losD=0.01,
                        losE=0.005, losF=0.005, maxOutside=17),
                station("M", "SN", 0),
                station("N", "NS", 1200, waitMean=3.3, waitP95=15, losA=1, losB=0, losC=0, losD=0, losE=0, losF=0)]
MDG_COSTS = [cost("cablecar", "L1", 5000, 150, passengers=2554, passengerKm=4728.201, kWh=11663.160167901504,
                  kWhPerPassengerKm=2.4667225796664534),
             cost("bus", "Line1", 1010, 290), cost("bus", "Line2", 1980, 395)]

# The 6-seat variant: car 68 %, pt 22 %, walk 10 %; Line1 costs what it costs in the base, Line3 only runs here
SEAT_MODES = [dict(iteration=0, car=0.8, pt=0.15, walk=0.05), dict(iteration=2, car=0.68, pt=0.22, walk=0.1)]
SEAT_STATS = [stat(2, rides=900, passengerKm=1800, transferShare=0.5, ptTripShare=0.04, maxOutside=40)]
SEAT_SHIFT = [shift(2, "cablecar", 700), shift(2, "pt", 200)]
SEAT_STATIONS = [station("S", "SN", 900, waitMean=100, waitP95=500, losA=0.5, losB=0.25, losC=0.25, losD=0, losE=0,
                         losF=0, maxOutside=40)]
SEAT_COSTS = [cost("cablecar", "L1", 7000, 100, passengers=900, passengerKm=1800, kWh=1800, kWhPerPassengerKm=1),
              cost("bus", "Line1", 1000, 310), cost("bus", "Line2", 2020, 380), cost("bus", "Line3", 50, 5)]


def base_run(root, **overrides):
    return write_run(root, "base", **{**dict(modes=BASE_MODES, costs=BASE_COSTS), **overrides})


def mdg_run(root, **overrides):
    return write_run(root, "mdg", **{**dict(modes=MDG_MODES, costs=MDG_COSTS, stats=MDG_STATS, mode_shift=MDG_SHIFT,
                                          stations=MDG_STATIONS, cablecar_file="C:\\work\\cablecar-mdg.xml"),
                                   **overrides})


def seat_run(root, **overrides):
    return write_run(root, "6seat", **{**dict(modes=SEAT_MODES, costs=SEAT_COSTS, stats=SEAT_STATS,
                                            mode_shift=SEAT_SHIFT, stations=SEAT_STATIONS,
                                            cablecar_file="scenarios/siouxfalls/cablecar-6seat.xml"), **overrides})


def canonical(root):
    """The base and the two variants, as (base, mdg, 6seat)."""
    return base_run(root), mdg_run(root), seat_run(root)


def compare(base, *variants, iteration=None):
    return v2runs.compare(base, list(variants), iteration)


@pytest.fixture
def report(tmp_path):
    base, mdg, seat = canonical(tmp_path)
    return v2runs.report(compare(base, mdg, seat))


@pytest.fixture
def mdg_section(report):
    """The part of the report that is about the MDG variant."""
    return report.split("### mdg\n")[1].split("### 6seat\n")[0]


@pytest.fixture
def seat_section(report):
    return report.split("### 6seat\n")[1]


# --- number formats ----------------------------------------------------------------------------------------------

def test_values_are_formatted_by_kind():
    assert v2runs.value("count", 1234) == "1,234"
    assert v2runs.value("count", 4728.201) == "4,728"  # amounts and passenger-km are whole numbers
    assert v2runs.value("count", -0.4) == "0"  # never "-0"
    assert v2runs.value("seconds", 60) == "60.0"
    assert v2runs.value("share", 0.99822) == "99.8 %"
    assert v2runs.value("share2", 0.7223) == "72.23 %"  # the mode shares, whose differences are small
    assert v2runs.value("ratio", 2.4667225796664534) == "2.467"


def test_difference_of_counts_is_absolute_and_relative():
    assert v2runs.difference("count", 700, 835) == "+135 (+19.3 %)"
    assert v2runs.difference("count", 3000, 2990) == "-10 (-0.3 %)"
    assert v2runs.difference("count", 7, 28) == "+21 (+300 %)"
    assert v2runs.difference("count", 5, 5) == "0"
    assert v2runs.difference("count", 0, 150) == "+150 (n/a)"  # no relative difference to nothing


def test_a_difference_that_rounds_to_nothing_has_no_sign():
    assert v2runs.difference("count", 12050, 12048) == "-2 (0.0 %)"  # -0.017 %, not "-0.0 %"
    assert v2runs.difference("count", 12050, 12050.0000000001) == "0"  # float noise, not "+0"
    assert v2runs.difference("count", 1000, 999.6) == "0"  # less than half a unit
    assert v2runs.difference("seconds", 1.0, 1.04) == "0.0"


def test_difference_of_shares_is_in_percentage_points():
    assert v2runs.difference("share2", 0.7, 0.69) == "-1.00 pp"
    assert v2runs.difference("share2", 0.2, 0.215) == "+1.50 pp"
    assert v2runs.difference("share", 0.5, 0.4) == "-10.0 pp"
    assert v2runs.difference("share2", 0.2, 0.20004) == "0.00 pp"  # a difference that rounds to nothing is no sign
    assert v2runs.difference("share2", 0.20004, 0.2) == "0.00 pp"


def test_an_undefined_value_has_no_difference():
    nan = math.nan
    assert v2runs.value("seconds", nan) == "n/a"
    assert v2runs.difference("share", nan, 0.5) == "n/a"
    assert v2runs.difference("count", 3, nan) == "n/a"


# --- the labels of the variants --------------------------------------------------------------------------------

def label_of(tmp_path, name="x", **options):
    run = write_run(tmp_path, name, modes=BASE_MODES, costs=BASE_COSTS, **options)
    return v2runs.variant_label(runio.locate_run(run))


def test_a_variant_is_labelled_by_its_run_id(tmp_path):
    assert label_of(tmp_path, "somewhere", run_id="sf-v2-mdg", cablecar_file="cablecar-mdg.xml") == ("sf-v2-mdg",
                                                                                                    "run id")


def test_a_run_without_run_id_is_labelled_by_its_cable_car_file(tmp_path):
    # the output config of a run on Windows holds the path as given; the name is what follows either separator
    assert label_of(tmp_path, "a", run_id=None, cablecar_file="C:\\work\\scenarios\\cablecar-6seat.xml") == (
        "cablecar-6seat", "cable car file")
    assert label_of(tmp_path, "b", run_id=None, cablecar_file="scenarios/siouxfalls/cablecar.xml") == (
        "cablecar", "cable car file")


def test_a_run_with_neither_is_labelled_by_its_directory(tmp_path):
    assert label_of(tmp_path, "dir-name", run_id=None, cablecar_file=None) == ("dir-name", "directory name")
    assert label_of(tmp_path, "other", run_id=None, cablecar_file="null") == ("other", "directory name")


def test_two_variants_with_one_label_are_an_error(tmp_path):
    base = base_run(tmp_path)
    one = mdg_run(tmp_path)
    two = seat_run(tmp_path, run_id="mdg")
    with pytest.raises(RunError, match=r"label mdg.*mdg.*6seat|label mdg.*6seat.*mdg"):
        compare(base, one, two)


def test_a_variant_may_not_be_called_base(tmp_path):
    # the column of the base is called base
    base = base_run(tmp_path)
    variant = mdg_run(tmp_path, run_id="base")
    with pytest.raises(RunError, match="label base"):
        compare(base, variant)


# --- the iteration ---------------------------------------------------------------------------------------------

def runs_at(tmp_path, base_iterations, *variant_iterations):
    base = base_run(tmp_path, iterations=base_iterations)
    variants = [mdg_run(tmp_path, iterations=variant_iterations[0])]
    if len(variant_iterations) > 1:
        variants.append(seat_run(tmp_path, iterations=variant_iterations[1]))
    return [runio.locate_run(p) for p in [base, *variants]]


def test_the_iteration_defaults_to_the_highest_one_with_analysis_files(tmp_path):
    runs = runs_at(tmp_path, (0, 2, 5), (0, 2, 5))
    (runs[1].path / "ITERS" / "it.7").mkdir()  # an iteration directory without the costs file does not count
    assert v2runs.choose_iteration(runs, None) == 5
    assert v2runs.choose_iteration(runs, 2) == 2  # --iteration wins


def test_runs_that_end_at_different_iterations_need_an_explicit_choice(tmp_path):
    runs = runs_at(tmp_path, (0, 5), (0, 3))
    with pytest.raises(RunError, match="different iterations.*--iteration"):
        v2runs.choose_iteration(runs, None)
    assert v2runs.choose_iteration(runs, 0) == 0


def test_an_iteration_without_files_names_the_run_and_the_iterations_it_has(tmp_path):
    runs = runs_at(tmp_path, (0, 1, 2), (0, 2))
    with pytest.raises(RunError, match=r"mdg.*iteration 1.*0, 2"):
        v2runs.choose_iteration(runs, 1)


def test_a_run_without_analysis_files_has_no_iteration_to_choose(tmp_path):
    run = base_run(tmp_path, iterations=(), last=0)
    with pytest.raises(RunError, match="no iteration with a cablecar_costs.csv"):
        v2runs.choose_iteration([runio.locate_run(run)], None)


def test_a_long_list_of_iterations_is_shortened():
    assert v2runs.listing([0, 2]) == "0, 2"
    assert v2runs.listing(list(range(0, 510, 10))) == "0, 10, 20, ..., 480, 490, 500"


def test_a_base_without_cost_files_says_why_it_may_have_none(tmp_path):
    # the likely case: a base made before the cost model existed
    base = base_run(tmp_path, iterations=(), last=0)
    with pytest.raises(RunError, match=r"no iteration with a cablecar_costs\.csv.*before the cost model"):
        compare(base, mdg_run(tmp_path))


def test_the_base_has_no_stations_file_and_still_gives_the_iteration(tmp_path):
    base, mdg, _ = canonical(tmp_path)
    assert compare(base, mdg).iteration == 2


def test_the_iteration_that_was_asked_for_is_the_one_read(tmp_path):
    base, mdg, _ = canonical(tmp_path)
    # iteration 0 has other costs in the base and other stations in the variant
    write_iteration(base, "base.", 0, costs=[cost("bus", "Line1", 3000, 100)])
    write_iteration(mdg, "mdg.", 0, costs=MDG_COSTS, stations=[station("S", "SN", 5)])
    text = v2runs.report(compare(base, mdg, iteration=0))
    assert "| Line1 | 3,000 | 1,010 | -1,990 (-66.3 %) |" in text
    assert "| S / SN | 5 | n/a |" in text
    assert "| L1 | 1,000 | 1,500 |" in text  # the row of iteration 0 of cablecar_stats.csv
    assert "| car | 80.00 % | 80.00 % | 0.00 pp |" in text  # the modestats row of iteration 0
    assert "| S / SN | 800 |" in v2runs.report(compare(base, mdg))  # without it the highest one


# --- the mode shares -----------------------------------------------------------------------------------------------

def test_the_mode_shares_come_with_the_difference_to_the_base_in_percentage_points(mdg_section):
    assert "| mode | base | mdg | difference |" in mdg_section
    assert "| car | 70.00 % | 69.00 % | -1.00 pp |" in mdg_section
    assert "| pt | 20.00 % | 21.50 % | +1.50 pp |" in mdg_section
    assert "| walk | 10.00 % | 9.50 % | -0.50 pp |" in mdg_section
    assert "|---|---:|---:|---:|" in mdg_section  # the numbers are right-aligned


def test_a_share_that_does_not_move_has_a_difference_of_zero(seat_section):
    assert "| walk | 10.00 % | 10.00 % | 0.00 pp |" in seat_section
    assert "| car | 70.00 % | 68.00 % | -2.00 pp |" in seat_section


def test_modes_are_matched_by_name_whatever_the_order_of_the_columns(tmp_path):
    base = base_run(tmp_path)
    modes = [dict(iteration=0, walk=0.05, pt=0.15, car=0.8), dict(iteration=2, walk=0.095, pt=0.215, car=0.69)]
    mdg = mdg_run(tmp_path, modes=modes)
    text = v2runs.report(compare(base, mdg))
    assert "| car | 70.00 % | 69.00 % | -1.00 pp |" in text  # the base's order, and no value of another mode
    assert text.index("| car |") < text.index("| pt |") < text.index("| walk |")


def test_a_mode_that_a_file_does_not_list_has_not_occurred_and_is_zero_and_the_note_says_so(tmp_path):
    base = base_run(tmp_path)
    modes = [dict(iteration=0, car=0.8, pt=0.15, walk=0.04, bike=0.01), dict(iteration=2, car=0.68, pt=0.2,
                                                                          walk=0.1, bike=0.02)]
    mdg = mdg_run(tmp_path, modes=modes)
    comparison = compare(base, mdg)
    assert "| bike | 0.00 % | 2.00 % | +2.00 pp |" in v2runs.report(comparison)
    assert any("bike" in n and "modestats.csv of base" in n and "counts as 0" in n
               for n in v2runs.run_notes(comparison, None))


def test_shares_that_a_writer_rounded_still_add_up(tmp_path):
    base = base_run(tmp_path)
    modes = [dict(iteration=0, car=0.8, pt=0.15, walk=0.05), dict(iteration=2, car=0.6901, pt=0.2149, walk=0.0951)]
    text = v2runs.report(compare(base, mdg_run(tmp_path, modes=modes)))
    assert "| car | 70.00 % | 69.01 % | -0.99 pp |" in text


def test_modestats_without_an_iteration_column_is_an_error(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path)
    (mdg / "mdg.modestats.csv").write_text("car;pt;walk\n0.7;0.2;0.1\n")
    with pytest.raises(RunError, match=r"modestats\.csv.*no column iteration"):
        compare(base, mdg)


def test_modestats_whose_shares_do_not_add_up_to_one_are_an_error(tmp_path):
    base = base_run(tmp_path)
    modes = [dict(iteration=0, car=0.8, pt=0.15, walk=0.05), dict(iteration=2, car=0.69, pt=0.215, walk=0.2)]
    mdg = mdg_run(tmp_path, modes=modes)
    with pytest.raises(RunError, match=r"modestats\.csv.*add up to 1\.1"):
        compare(base, mdg)


def test_modestats_without_the_iteration_is_an_error(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, modes=[dict(iteration=0, car=0.8, pt=0.15, walk=0.05)])
    with pytest.raises(RunError, match=r"modestats\.csv.*0 rows for iteration 2"):
        compare(base, mdg)


# --- the cable car ---------------------------------------------------------------------------------------------

def test_the_cable_car_table_has_rides_passenger_km_transfers_and_the_maximum_outside(mdg_section):
    assert ("| line | rides | passenger-km | transfer share | share of pt trips | max outside |") in mdg_section
    # the row of iteration 2, not that of iteration 0 (1,000 rides, 1,500 passenger-km)
    assert "| L1 | 2,554 | 4,728 | 87.5 % | 7.0 % | 17 |" in mdg_section


def test_the_mode_before_is_the_trips_by_the_mode_of_the_first_iteration_with_their_shares(mdg_section):
    assert "| line | mode before | cable car trips | share |" in mdg_section
    assert "|---|---|---:|---:|" in mdg_section
    # 1,800 + 100 + 80 + 0 + 20 = 2,000 trips of the line
    assert "| L1 | cablecar | 1,800 | 90.0 % |" in mdg_section
    assert "| L1 | pt | 100 | 5.0 % |" in mdg_section
    assert "| L1 | car | 80 | 4.0 % |" in mdg_section
    assert "| L1 | walk | 0 | 0.0 % |" in mdg_section
    assert "| L1 | unknown | 20 | 1.0 % |" in mdg_section
    assert mdg_section.index("| L1 | cablecar |") < mdg_section.index("| L1 | unknown |")  # the writer's order


def test_a_line_that_nobody_rides_has_undefined_shares_and_no_mode_before(tmp_path):
    # no rides: the writer leaves transferShare and ptTripShare empty, and the line has no mode-before rows
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, stats=[stat(0), stat(2)], mode_shift=[])
    text = v2runs.report(compare(base, mdg))
    assert "| L1 | 0 | 0 | n/a | n/a | 0 |" in text
    assert "| L1 | no cable car trips | 0 | n/a |" in text


def test_every_line_of_a_variant_has_its_own_rows_and_its_own_shares(tmp_path):
    # L1: 60 + 40 trips, L2: 10 + 30 trips; a share is of the trips of its own line, not of all the lines
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path,
                  stats=[stat(2, line="L1", rides=500, maxOutside=1), stat(2, line="L2", rides=70, maxOutside=2)],
                  mode_shift=[shift(2, "cablecar", 60), shift(2, "car", 40), shift(2, "cablecar", 10, line="L2"),
                              shift(2, "pt", 30, line="L2")],
                  costs=[cost("cablecar", "L1", 3000, 100, kWh=900, kWhPerPassengerKm=1.5),
                         cost("cablecar", "L2", 2000, 50, kWh=140, kWhPerPassengerKm=2),
                         cost("bus", "Line1", 1000, 300), cost("bus", "Line2", 2000, 400)])
    text = v2runs.report(compare(base, mdg))
    assert "| L1 | 500 | 0 | n/a | n/a | 1 |" in text and "| L2 | 70 | 0 | n/a | n/a | 2 |" in text
    assert "| L1 | cablecar | 60 | 60.0 % |" in text and "| L1 | car | 40 | 40.0 % |" in text
    assert "| L2 | cablecar | 10 | 25.0 % |" in text and "| L2 | pt | 30 | 75.0 % |" in text
    assert "| L1 | 3,000 | 900 | 1.500 |" in text and "| L2 | 2,000 | 140 | 2.000 |" in text
    assert "| cable car | 0 | 150 | +150 (n/a) |" in text  # the fares of both lines


def test_the_shares_of_the_mode_before_are_of_the_trips_of_the_line(seat_section):
    assert "| L1 | cablecar | 700 | 77.8 % |" in seat_section  # 700 of 900
    assert "| L1 | pt | 200 | 22.2 % |" in seat_section


# --- waits, LOS and maximum outside per station ------------------------------------------------------------------

def test_the_waits_and_los_shares_are_listed_per_station_and_direction(mdg_section):
    head = ("| station / route | boardings | mean wait (s) | 95th-percentile wait (s) | LOS A | LOS B | LOS C | LOS D "
            "| LOS E | LOS F | max outside |")
    assert head in mdg_section
    assert "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|" in mdg_section
    assert "| S / SN | 800 | 12.5 | 60.0 | 90.0 % | 5.0 % | 3.0 % | 1.0 % | 0.5 % | 0.5 % | 17 |" in mdg_section
    assert "| N / NS | 1,200 | 3.3 | 15.0 | 100.0 % | 0.0 % | 0.0 % | 0.0 % | 0.0 % | 0.0 % | 0 |" in mdg_section


def test_a_station_that_nobody_boards_at_has_a_row_with_undefined_waits(mdg_section):
    # the analysis leaves the waits and the LOS shares empty, and the maximum outside is 0
    assert "| M / SN | 0 | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | 0 |" in mdg_section


def test_the_maximum_outside_of_a_waiting_area_is_per_station(seat_section):
    assert "| S / SN | 900 | 100.0 | 500.0 | 50.0 % | 25.0 % | 25.0 % | 0.0 % | 0.0 % | 0.0 % | 40 |" in seat_section
    assert "| L1 | 900 | 1,800 | 50.0 % | 4.0 % | 40 |" in seat_section  # and per line, from cablecar_stats.csv


# --- costs, energy and fare revenue ------------------------------------------------------------------------------

def test_the_cable_car_costs_come_with_the_energy_per_passenger_km_of_the_file(mdg_section):
    assert "| line | cost per day (USD) | energy (kWh) | energy per passenger-km (kWh) |" in mdg_section
    assert "| L1 | 5,000 | 11,663 | 2.467 |" in mdg_section  # 11,663.16 kWh over 4,728.201 passenger-km


def test_the_energy_per_passenger_km_of_a_line_without_passengers_is_undefined(tmp_path):
    base = base_run(tmp_path)
    costs = [cost("cablecar", "L1", 5000, 0, passengers=0, passengerKm=0, kWh=9000, kWhPerPassengerKm=None),
             cost("bus", "Line1", 1010, 290), cost("bus", "Line2", 1980, 395)]
    mdg = mdg_run(tmp_path, costs=costs)
    assert "| L1 | 5,000 | 9,000 | n/a |" in v2runs.report(compare(base, mdg))


def test_the_costs_of_the_other_pt_lines_are_compared_with_the_base_per_line_and_in_all(mdg_section):
    assert "| line | base | mdg | difference |" in mdg_section
    assert "| Line1 | 1,000 | 1,010 | +10 (+1.0 %) |" in mdg_section
    assert "| Line2 | 2,000 | 1,980 | -20 (-1.0 %) |" in mdg_section
    assert "| all other pt lines | 3,000 | 2,990 | -10 (-0.3 %) |" in mdg_section
    assert "| cablecar |" not in mdg_section.split("**Costs of the other pt lines**")[1]  # the cable car is not "other"


def test_a_line_that_ran_in_one_run_only_is_undefined_in_the_other_and_counts_zero_in_the_sum(seat_section):
    assert "| Line3 | n/a | 50 | n/a |" in seat_section
    # 1,000 + 2,000 in the base, 1,000 + 2,020 + 50 in the variant
    assert "| all other pt lines | 3,000 | 3,070 | +70 (+2.3 %) |" in seat_section


def test_the_fare_revenue_is_the_cable_car_the_other_lines_and_all(mdg_section, seat_section):
    assert "| lines | base | mdg | difference |" in mdg_section
    assert "| cable car | 0 | 150 | +150 (n/a) |" in mdg_section  # the base has no cable car
    assert "| other pt lines | 700 | 685 | -15 (-2.1 %) |" in mdg_section
    assert "| all pt lines | 700 | 835 | +135 (+19.3 %) |" in mdg_section
    assert "| all pt lines | 700 | 795 | +95 (+13.6 %) |" in seat_section  # 100 + 310 + 380 + 5


# --- reading by name ---------------------------------------------------------------------------------------------

def test_the_files_are_read_by_column_name_not_by_position(tmp_path):
    # new columns at the end, and every column in another order: the tables are the same
    plain, other = tmp_path / "plain", tmp_path / "other"
    expected = v2runs.report(compare(base_run(plain), mdg_run(plain)))
    scrambled_report = v2runs.report(compare(base_run(other, scramble=True), mdg_run(other, scramble=True)))
    assert scrambled_report == expected
    assert "| L1 | 5,000 | 11,663 | 2.467 |" in scrambled_report


def test_a_run_with_another_delimiter_is_read_with_its_own(tmp_path):
    base = base_run(tmp_path, delimiter="|")
    mdg = mdg_run(tmp_path, delimiter="|")
    text = v2runs.report(compare(base, mdg))
    assert "| pt | 20.00 % | 21.50 % | +1.50 pp |" in text
    assert "| S / SN | 800 | 12.5 |" in text
    assert "| L1 | 5,000 | 11,663 | 2.467 |" in text


def test_ids_that_look_like_numbers_stay_text(tmp_path):
    # a cable car line called 1, a station called 1 on a route called 10: the files must agree on text, not on numbers
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, stats=[stat(2, line="1", rides=7)], mode_shift=[shift(2, "cablecar", 7, line="1")],
                  stations=[station("1", "10", 7, waitMean=1, waitP95=2, losA=1)],
                  costs=[cost("cablecar", "1", 5000, 150, kWh=1, kWhPerPassengerKm=1), cost("bus", "Line1", 1, 1)])
    text = v2runs.report(compare(base, mdg))
    assert "| 1 | 7 | 0 | n/a | n/a | 0 |" in text
    assert "| 1 | cablecar | 7 | 100.0 % |" in text
    assert "| 1 / 10 | 7 | 1.0 | 2.0 | 100.0 % |" in text


def test_ids_that_pandas_reads_as_missing_stay_text(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, stats=[stat(2, line="NA", rides=7)], mode_shift=[shift(2, "cablecar", 7, line="NA")],
                  stations=[station("null", "None", 7)],
                  costs=[cost("cablecar", "NA", 5000, 150, kWh=1, kWhPerPassengerKm=1), cost("bus", "Line1", 1, 1)])
    text = v2runs.report(compare(base, mdg))
    assert "| NA | 7 |" in text
    assert "| null / None | 7 |" in text


def test_the_numbers_are_the_files_whatever_the_sample_size(tmp_path):
    # persons, not agents: the analysis files already count the companions, so nothing is scaled up here
    base = base_run(tmp_path, sample=0.1)
    mdg = mdg_run(tmp_path, sample=0.1)
    text = v2runs.report(compare(base, mdg))
    assert "| L1 | 2,554 | 4,728 | 87.5 % | 7.0 % | 17 |" in text
    assert "| S / SN | 800 |" in text
    assert "| Line1 | 1,000 | 1,010 |" in text


# --- what a run has to have --------------------------------------------------------------------------------------

def test_the_base_is_a_run_without_a_cable_car(tmp_path):
    base = base_run(tmp_path, costs=BASE_COSTS + [cost("cablecar", "L1", 5000, 150)])
    with pytest.raises(RunError, match=r"base.*cable car"):
        compare(base, mdg_run(tmp_path))


def test_a_variant_has_a_cable_car_line_in_its_costs(tmp_path):
    base = base_run(tmp_path)
    variant = mdg_run(tmp_path, costs=BASE_COSTS)
    with pytest.raises(RunError, match=r"mdg.*no cable car line"):
        compare(base, variant)


def test_the_lines_of_the_kpi_file_and_of_the_costs_have_to_be_the_same(tmp_path):
    base = base_run(tmp_path)
    variant = mdg_run(tmp_path, stats=[stat(2, line="L2")], mode_shift=[shift(2, "cablecar", 1, line="L2")])
    with pytest.raises(RunError, match=r"L2.*L1|L1.*L2"):
        compare(base, variant)


def test_a_mode_shift_row_of_another_line_is_an_error(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, mode_shift=MDG_SHIFT + [shift(2, "car", 5, line="L9")])
    with pytest.raises(RunError, match=r"cablecar_mode_shift\.csv.*L9"):
        compare(base, mdg)


def test_a_line_with_two_rows_in_the_costs_is_an_error(tmp_path):
    base = base_run(tmp_path, costs=BASE_COSTS + [cost("bus", "Line1", 5, 5)])
    with pytest.raises(RunError, match=r"base\.2\.cablecar_costs\.csv.*Line1.*more than one row"):
        compare(base, mdg_run(tmp_path))


def test_a_bus_line_may_have_the_id_of_a_cable_car_line(tmp_path):
    # the line column holds the specification id for a cable car and the transit line id for a bus: they are no key
    base = base_run(tmp_path, costs=BASE_COSTS + [cost("bus", "L1", 10, 1)])
    mdg = mdg_run(tmp_path, costs=MDG_COSTS + [cost("bus", "L1", 12, 1)])
    text = v2runs.report(compare(base, mdg))
    assert "| L1 | 10 | 12 | +2 (+20.0 %) |" in text
    assert "| L1 | 5,000 | 11,663 | 2.467 |" in text  # and the cable car line L1 is still its own


def test_a_missing_file_is_an_error_that_names_it(tmp_path):
    base, mdg, _ = canonical(tmp_path)
    (mdg / "mdg.modestats.csv").unlink()
    with pytest.raises(RunError, match=r"mdg\.modestats\.csv"):
        compare(base, mdg)


def test_a_missing_file_of_the_iteration_names_the_iteration(tmp_path):
    base, mdg, _ = canonical(tmp_path)
    (mdg / "ITERS" / "it.2" / "mdg.2.cablecar_stations.csv").unlink()
    with pytest.raises(RunError, match=r"mdg\.2\.cablecar_stations\.csv"):
        compare(base, mdg)


def test_a_missing_column_is_an_error_that_names_the_file_and_the_column(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path)
    (mdg / "ITERS" / "it.2" / "mdg.2.cablecar_stations.csv").write_text("station;route;boardings\nS;SN;5\n")
    with pytest.raises(RunError, match=r"cablecar_stations\.csv.*(waitMean|maxOutside)"):
        compare(base, mdg)


def test_a_cell_that_is_not_a_number_is_an_error(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, stats=[stat(2, rides="many")])
    with pytest.raises(RunError, match=r"cablecar_stats\.csv.*rides.*not a number"):
        compare(base, mdg)


def test_a_line_with_two_rows_in_one_iteration_is_an_error(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, stats=MDG_STATS + [stat(2, rides=5)])
    with pytest.raises(RunError, match=r"cablecar_stats\.csv.*2 rows.*L1.*iteration 2"):
        compare(base, mdg)


def test_a_kpi_file_without_the_iteration_is_an_error(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, stats=[stat(0, rides=1)])
    with pytest.raises(RunError, match=r"cablecar_stats\.csv.*iteration 2"):
        compare(base, mdg)


# --- the report --------------------------------------------------------------------------------------------------

def test_the_report_has_the_groups_of_the_brief_for_every_variant_in_the_order_given(report):
    headings = [line for line in report.splitlines() if line.startswith("### ")]
    assert headings == ["### mdg", "### 6seat"]
    captions = [line.split("**")[1] for line in report.splitlines() if line.startswith("**")]
    assert captions == ["Mode shares", "Cable car line", "Mode before", "Waits and level of service per station and "
                        "direction", "Cable car costs and energy", "Costs of the other pt lines", "Fare revenue"] * 2


def test_the_report_says_what_was_compared_and_how_to_read_the_difference(report):
    intro = report.splitlines()[0]
    assert "iteration 2" in intro
    assert "mdg (cablecar-mdg.xml)" in intro and "6seat (cablecar-6seat.xml)" in intro
    assert "base run base" in intro and "no cable car" in intro
    assert "seed 4711" in intro
    assert "minus" in intro and "percentage points" in intro
    assert "persons" in intro and "companions" in intro


def test_the_report_is_ascii_so_that_a_redirect_works_in_every_shell(report):
    assert report.isascii()  # PowerShell and cmd decode a pipe with the OEM code page


def test_the_report_is_ascii_even_if_the_ids_are_not(tmp_path):
    base = base_run(tmp_path)
    mdg = mdg_run(tmp_path, run_id="l\u00e4uft", stations=[station("Z\u00fcrich", "SN", 5)])
    text = v2runs.report(compare(base, mdg))
    assert text.isascii()
    assert "### l\\xe4uft" in text  # an escape, not a dropped letter
    assert "| Z\\xfcrich / SN | 5 |" in text


def test_the_docstring_is_ascii_because_it_is_the_help_text():
    assert v2runs.__doc__.isascii()


# --- the notes on stderr -------------------------------------------------------------------------------------------

def test_the_notes_say_what_was_compared_and_where_every_label_comes_from(tmp_path):
    base = base_run(tmp_path)
    by_id = mdg_run(tmp_path)
    by_file = seat_run(tmp_path, run_id=None)
    notes = v2runs.run_notes(compare(base, by_id, by_file), None)
    assert "base" in notes[0] and "run id base" in notes[0] and "iteration 2" in notes[0] and "seed 4711" in notes[0]
    assert any("mdg" in n and "label from the run id" in n and "cablecar-mdg.xml" in n for n in notes)
    assert any("cablecar-6seat" in n and "label from the cable car file" in n for n in notes)
    # a fallback is not silent: the rate of the two ways is logged
    assert any("labels: 1 of 2" in n and "run id" in n and "1" in n and "cable car file" in n for n in notes)


def test_the_notes_warn_when_a_run_ended_before_its_last_iteration_or_differs_in_seed_or_sample(tmp_path):
    base = base_run(tmp_path, last=5, seed=1, sample=1.0)
    mdg = mdg_run(tmp_path, last=5, sample=0.1)
    comparison = compare(base, mdg)
    notes = v2runs.run_notes(comparison, None)
    assert any("controller.lastIteration is 5" in n and "files is 2" in n for n in notes)
    assert any("different seeds" in n and "1" in n and "4711" in n for n in notes)
    assert "seeds 1, 4711" in v2runs.report(comparison).splitlines()[0]
    assert any("different sample sizes" in n and "0.1" in n for n in notes)
    assert not any("lastIteration" in n for n in v2runs.run_notes(comparison, 2))  # an iteration that was asked for


def test_the_notes_count_the_other_pt_lines_that_only_one_of_two_runs_has(tmp_path):
    # a line that ran in one run only reads n/a in the table and counts as 0 in the sum: the notes give the rate
    base, mdg, seat = canonical(tmp_path)
    notes = v2runs.run_notes(compare(base, mdg, seat), None)
    assert any("other pt lines" in n and "2 in base" in n and "2 in mdg (2 in both)" in n and
               "3 in 6seat (2 in both)" in n for n in notes)


# --- the script --------------------------------------------------------------------------------------------------

def test_main_prints_the_tables_to_stdout_and_the_notes_to_stderr(tmp_path, capsys):
    base, mdg, seat = canonical(tmp_path)
    v2runs.main(["--base", str(base), str(mdg), str(seat)])
    captured = capsys.readouterr()
    assert "| car | 70.00 % | 69.00 % | -1.00 pp |" in captured.out
    assert captured.out.isascii()
    assert "iteration 2" in captured.err
    assert "| mode |" not in captured.err  # stdout stays a markdown document


def test_main_compares_the_iteration_that_was_asked_for(tmp_path, capsys):
    base, mdg, _ = canonical(tmp_path)
    v2runs.main(["--base", str(base), str(mdg), "--iteration", "0"])
    captured = capsys.readouterr()
    assert "| car | 80.00 % | 80.00 % | 0.00 pp |" in captured.out
    assert "iteration 0" in captured.err and "lastIteration" not in captured.err


def test_main_stops_with_a_message_when_a_run_cannot_be_read(tmp_path):
    base, mdg, _ = canonical(tmp_path)
    (mdg / "mdg.cablecar_stats.csv").unlink()
    with pytest.raises(SystemExit, match=r"error: .*mdg\.cablecar_stats\.csv"):
        v2runs.main(["--base", str(base), str(mdg)])


def test_main_stops_with_a_message_when_a_directory_is_no_run(tmp_path):
    base, mdg, _ = canonical(tmp_path)
    with pytest.raises(SystemExit, match="error: .*output_config.xml"):
        v2runs.main(["--base", str(base), str(tmp_path)])


def test_the_help_runs_under_python_dash_i():
    # -I keeps the script's own directory off sys.path; the script has to add it to import runio. The help is the
    # docstring, which has to be ASCII: a console of another code page must be able to print it
    done = subprocess.run([sys.executable, "-I", str(HERE / "v2runs.py"), "--help"], capture_output=True, text=True,
                          timeout=180)
    assert done.returncode == 0, done.stderr
    assert "usage:" in done.stdout and "--base" in done.stdout


def test_the_command_of_the_brief_gives_ascii_markdown_with_line_feeds(tmp_path):
    base, mdg, seat = canonical(tmp_path)
    done = subprocess.run([sys.executable, "-I", str(HERE / "v2runs.py"), "--base", str(base), str(mdg), str(seat)],
                          capture_output=True, timeout=300)
    assert done.returncode == 0, done.stderr.decode("utf-8", "replace")
    text = done.stdout.decode("ascii")  # plain ASCII: a redirect gives the same file in bash, PowerShell and cmd
    assert "| pt | 20.00 % | 21.50 % | +1.50 pp |" in text
    assert "| pt | 20.00 % | 22.00 % | +2.00 pp |" in text
    assert "\r" not in text  # plain line feeds, whatever the platform
    assert b"iteration 2" in done.stderr
