"""Tests for the run readers of runio.py.

Two forms of the same readers: a plain Path is a run without run id and with the delimiter ';', which is what
make_figures.py always passed; a RunDir (locate_run) adds the run id that prefixes every file name of a MATSim output
and the run's global.defaultDelimiter, which is what samples.py passes. The plain form has to read what it always read.
"""

import gzip
import json

import pytest

import runio
from runio import RunDir, RunError

CONFIG = """<?xml version="1.0" ?>
<!DOCTYPE config SYSTEM "http://www.matsim.org/files/dtd/config_v2.dtd">
<config>
	<module name="controller" >
		<param name="runId" value="{run_id}" />
	</module>
	<module name="global" >
		<param name="defaultDelimiter" value="{delimiter}" />
	</module>
</config>
"""

STATIONS = "station;route;stopFacility;boardings\nS;SN;cc_SN_S;5\nM;SN;cc_SN_M;2\n"
QUEUE = "station;route;minute;maxWaiting\nS;SN;400;2\nS;SN;401;3\n"
PASSENGERS = "person;station;route;wait;los;state\np1;S;SN;3.5;A;BOARDED\np2;S;SN;4;;WAITING_AT_END\n"
LEGS = "person;mode;dep_time\np1;car;21600\np2;pt;22000\n"


def put(root, iteration, name, text, prefix="", delimiter=";"):
    """A file of an iteration: ITERS/it.N/<prefix>N.<name>, written with the delimiter; .gz is compressed."""
    directory = root / "ITERS" / f"it.{iteration}"
    directory.mkdir(parents=True, exist_ok=True)
    path = directory / f"{prefix}{iteration}.{name}"
    text = text.replace(";", delimiter)
    if name.endswith(".gz"):
        path.write_bytes(gzip.compress(text.encode("utf-8")))
    else:
        path.write_text(text, encoding="utf-8")
    return path


def events_text(visits, closed=True):
    """An events file with cable car visits (a list of (stop, occupancy)) among other events."""
    lines = ['<?xml version="1.0" encoding="utf-8"?>', '<events version="1.0">',
             '\t<event time="21600.0" type="actend" person="p1" link="7" actType="home"  />']
    for k, (stop, occupancy) in enumerate(visits):
        lines.append(f'\t<event time="{21600.0 + k}" type="cablecarStopVisitClosed" vehicle="cc_x_{k}" stop="{stop}" '
                     f'boarded="0" alighted="0" occupancy="{occupancy}" stillWaiting="0" reason="QUEUE_EMPTY"  />')
    if closed:
        lines.append("</events>")
    return "\n".join(lines) + "\n"


VISITS = [("cc_SN_S", 0), ("cc_SN_S", 3), ("cc_SN_M", 6), ("cc_SN_S", 1)]


# --- the plain Path: what make_figures.py always read -------------------------------------------------------------

def test_a_plain_path_is_a_run_without_run_id_and_with_semicolons(tmp_path):
    put(tmp_path, 3, "cablecar_stations.csv", STATIONS)
    put(tmp_path, 3, "cablecar_queue_per_minute.csv", QUEUE)
    put(tmp_path, 3, "cablecar_passengers.csv.gz", PASSENGERS)
    assert runio.analysed_iterations(tmp_path) == [3]
    assert runio.iteration_dir(tmp_path, 3) == tmp_path / "ITERS" / "it.3"
    assert list(runio.stations_csv(tmp_path, 3).boardings) == [5, 2]
    assert list(runio.queue_per_minute(tmp_path, 3).maxWaiting) == [2, 3]
    passengers = runio.passengers(tmp_path, 3)
    assert list(passengers.person) == ["p1", "p2"]
    assert passengers.los.isna().tolist() == [False, True]  # an empty cell is missing


def test_the_events_of_the_single_station_figures_keep_their_cache_name(tmp_path):
    text = events_text(VISITS) + '\t<event time="1.0" type="VehicleArrivesAtFacility" vehicle="cc_SN_0" ' \
                                 'facility="cc_SN_S" delay="0.0"  />\n'
    path = put(tmp_path, 3, "events.xml.gz", text)
    events = runio.cablecar_events(tmp_path, 3)
    assert set(events.type) == {"cablecarStopVisitClosed", "VehicleArrivesAtFacility"}
    cache = path.parent / "3.cablecar_events_cache.csv.gz"
    assert cache.exists()  # next to the events file, named as before
    again = runio.cablecar_events(tmp_path, 3)  # the second call reads the cache
    assert list(again.columns) == list(events.columns)
    assert len(again) == len(events)


def test_legs_and_trajectories_of_a_plain_path(tmp_path):
    (tmp_path / "output_legs.csv.gz").write_bytes(gzip.compress(LEGS.encode()))
    assert list(runio.legs(tmp_path)["mode"]) == ["car", "pt"]
    directory = tmp_path / "ITERS" / "it.3"
    directory.mkdir(parents=True)
    (directory / "3.cablecar_trajectories.json").write_text(json.dumps({"features": [{"id": 1}, {"id": 2}]}))
    assert runio.trajectories(tmp_path, 3) == [{"id": 1}, {"id": 2}]


def test_a_missing_file_is_a_file_not_found_error_and_a_run_error(tmp_path):
    with pytest.raises(FileNotFoundError):  # what callers always got from pandas
        runio.stations_csv(tmp_path, 1)
    with pytest.raises(RunError, match="does not exist"):  # what the strict readers of samples.py report
        runio.stations_csv(tmp_path, 1)
    with pytest.raises(FileNotFoundError):
        runio.analysed_iterations(tmp_path)  # a directory without ITERS
    with pytest.raises(FileNotFoundError, match="no events file for iteration 1"):
        runio.cablecar_events(tmp_path, 1)


# --- the run directory: run id and delimiter --------------------------------------------------------------------

def test_a_run_dir_adds_the_run_id_to_every_file_and_reads_with_its_delimiter(tmp_path):
    run = RunDir(tmp_path, "my-run.", "|")
    put(tmp_path, 3, "cablecar_stations.csv", STATIONS, "my-run.", "|")
    put(tmp_path, 3, "cablecar_queue_per_minute.csv", QUEUE, "my-run.", "|")
    put(tmp_path, 3, "cablecar_passengers.csv.gz", PASSENGERS, "my-run.", "|")
    (tmp_path / "my-run.output_legs.csv.gz").write_bytes(gzip.compress(LEGS.replace(";", "|").encode()))
    assert run.file(3, "cablecar_stations.csv") == tmp_path / "ITERS" / "it.3" / "my-run.3.cablecar_stations.csv"
    assert run.root_file("output_cablecar.xml") == tmp_path / "my-run.output_cablecar.xml"
    assert runio.analysed_iterations(run) == [3]
    assert list(runio.stations_csv(run, 3).boardings) == [5, 2]
    assert list(runio.queue_per_minute(run, 3).maxWaiting) == [2, 3]
    assert list(runio.passengers(run, 3).person) == ["p1", "p2"]
    assert list(runio.legs(run)["mode"]) == ["car", "pt"]
    assert runio.analysed_iterations(tmp_path) == []  # as a plain path the same directory has no such files


def test_a_run_dir_names_the_events_cache_after_the_run_id(tmp_path):
    run = RunDir(tmp_path, "x.")
    path = put(tmp_path, 3, "events.xml.gz", events_text(VISITS), "x.")
    runio.cablecar_events(run, 3)
    assert (path.parent / "x.3.cablecar_events_cache.csv.gz").exists()


def test_locate_run_reads_the_run_id_and_the_delimiter_from_the_output_config(tmp_path):
    (tmp_path / "my-run.output_config.xml").write_text(CONFIG.format(run_id="my-run", delimiter="|"))
    (tmp_path / "my-run.output_config_reduced.xml").write_text("<config/>")  # not the config
    run = runio.locate_run(tmp_path)
    assert (run.prefix, run.delimiter, run.label) == ("my-run.", "|", "my-run")
    assert run.param("controller", "runId") == "my-run"
    with pytest.raises(RunError, match=r"no global\.randomSeed"):
        run.param("global", "randomSeed")


def test_a_run_without_run_id_has_no_prefix_and_is_labelled_by_its_directory(tmp_path):
    (tmp_path / "output_config.xml").write_text(CONFIG.format(run_id="null", delimiter=";"))
    run = runio.locate_run(tmp_path)
    assert run.prefix == ""
    assert run.label == tmp_path.name


def test_a_directory_that_is_no_run_is_an_error(tmp_path):
    with pytest.raises(RunError, match="output_config.xml"):
        runio.locate_run(tmp_path)
    with pytest.raises(RunError, match="not a directory"):
        runio.locate_run(tmp_path / "missing")
    (tmp_path / "a.output_config.xml").write_text(CONFIG.format(run_id="a", delimiter=";"))
    (tmp_path / "b.output_config.xml").write_text(CONFIG.format(run_id="b", delimiter=";"))
    with pytest.raises(RunError, match="more than one output config"):
        runio.locate_run(tmp_path)


def test_only_iteration_directories_with_the_stations_file_are_analysed(tmp_path):
    run = RunDir(tmp_path, "r.")
    put(tmp_path, 0, "cablecar_stations.csv", STATIONS, "r.")
    put(tmp_path, 12, "cablecar_stations.csv", STATIONS, "r.")
    (tmp_path / "ITERS" / "it.7").mkdir()  # no cable car files
    (tmp_path / "ITERS" / "other").mkdir()  # not an iteration
    assert run.analysed() == [0, 12]  # in numeric order


# --- strict reading: ids stay text, columns are checked -------------------------------------------------------------

def test_text_ids_that_pandas_takes_for_missing_stay_text(tmp_path):
    path = tmp_path / "t.csv"
    path.write_text("station;route;boardings;waitMean\nNA;None;3;\nnull;NaN;4;1.5\nN/A;nan;5;2.5\nS;SN;6;3\n")
    table = runio.read_table(path, ";", ["station", "route", "boardings", "waitMean"])
    assert list(table.station) == ["NA", "null", "N/A", "S"]
    assert list(table.route) == ["None", "NaN", "nan", "SN"]
    assert table.station.notna().all() and table.route.notna().all()
    assert table.waitMean.isna().tolist() == [True, False, False, False]  # an empty cell is the only missing value


def test_ids_that_look_like_numbers_stay_text(tmp_path):
    path = tmp_path / "t.csv"
    path.write_text("station;route;boardings\n101;7;3\n")
    table = runio.read_table(path, ";", ["station", "route", "boardings"])
    assert table.station.tolist() == ["101"] and table.route.tolist() == ["7"]
    assert table.boardings.tolist() == [3]


def test_the_ids_of_the_kpi_and_cost_files_stay_text(tmp_path):
    # lines called 1 and 007, modes called 7 to 9: the KPI files (line, modeBefore) and the cost file (mode, line) are
    # joined on these ids, so a number in one file and a text in the other would not match, and 007 would become 7
    path = tmp_path / "t.csv"
    path.write_text("line;mode;modeBefore;rides\n1;7;1;3\n007;8;2;4\n12;9;3;5\n")
    table = runio.read_table(path, ";", ["line", "mode", "modeBefore", "rides"])
    assert table.line.tolist() == ["1", "007", "12"]
    assert table["mode"].tolist() == ["7", "8", "9"]
    assert table.modeBefore.tolist() == ["1", "2", "3"]
    assert table.rides.tolist() == [3, 4, 5]


def test_read_table_returns_the_columns_asked_for_and_names_a_missing_one(tmp_path):
    path = tmp_path / "t.csv"
    path.write_text("station;route;boardings\nS;SN;3\n")
    assert list(runio.read_table(path, ";", ["boardings"]).columns) == ["boardings"]
    assert list(runio.read_table(path, ";").columns) == ["station", "route", "boardings"]  # no columns: all of them
    with pytest.raises(RunError, match=r"t\.csv.*nope"):
        runio.read_table(path, ";", ["boardings", "nope"])


# --- the visit-closed events ---------------------------------------------------------------------------------------

@pytest.mark.parametrize("suffix", ["xml", "xml.gz", "xml.zst"])
def test_read_visits_gives_the_stop_and_the_occupancy_of_every_visit(tmp_path, suffix):
    path = tmp_path / f"3.events.{suffix}"
    data = events_text(VISITS).encode("utf-8")
    if suffix.endswith("gz"):
        data = gzip.compress(data)
    elif suffix.endswith("zst"):
        zstandard = pytest.importorskip("zstandard")
        data = zstandard.ZstdCompressor().compress(data)
    path.write_bytes(data)
    visits = runio.read_visits(path)
    assert visits.stop.tolist() == ["cc_SN_S", "cc_SN_S", "cc_SN_M", "cc_SN_S"]
    assert visits.occupancy.tolist() == [0, 3, 6, 1]


def test_a_zstd_file_of_several_frames_is_read_to_the_end(tmp_path):
    zstandard = pytest.importorskip("zstandard")
    lines = events_text(VISITS).splitlines(keepends=True)
    first, second = "".join(lines[:4]), "".join(lines[4:])  # two frames, cut between two events
    path = tmp_path / "3.events.xml.zst"
    path.write_bytes(zstandard.ZstdCompressor().compress(first.encode()) +
                     zstandard.ZstdCompressor().compress(second.encode()))
    assert runio.read_visits(path).occupancy.tolist() == [0, 3, 6, 1]


@pytest.mark.parametrize("suffix", ["xml", "xml.gz", "xml.zst"])
def test_a_truncated_events_file_is_an_error_not_fewer_visits(tmp_path, suffix):
    data = events_text(VISITS * 20).encode("utf-8")
    if suffix.endswith("gz"):
        data = gzip.compress(data)
    elif suffix.endswith("zst"):
        zstandard = pytest.importorskip("zstandard")
        data = zstandard.ZstdCompressor().compress(data)
    path = tmp_path / f"3.events.{suffix}"
    path.write_bytes(data[:len(data) * 2 // 3])
    with pytest.raises(RunError, match="truncated or damaged"):
        runio.read_visits(path)


def test_an_events_file_that_does_not_end_with_the_closing_tag_is_an_error(tmp_path):
    complete_stream = tmp_path / "3.events.xml.gz"
    complete_stream.write_bytes(gzip.compress(events_text(VISITS, closed=False).encode()))
    with pytest.raises(RunError, match="does not end with </events>"):
        runio.read_visits(complete_stream)
    empty = tmp_path / "4.events.xml"
    empty.write_bytes(b"")
    with pytest.raises(RunError, match="does not end with </events>"):
        runio.read_visits(empty)


def test_a_visit_event_without_a_stop_or_an_occupancy_is_an_error(tmp_path):
    path = tmp_path / "3.events.xml"
    path.write_text('<events version="1.0">\n\t<event time="1.0" type="cablecarStopVisitClosed" vehicle="cc_x_1"  />\n'
                    '</events>\n')
    with pytest.raises(RunError, match="without stop or occupancy"):
        runio.read_visits(path)


def test_a_run_without_events_for_the_iteration_says_which(tmp_path):
    run = RunDir(tmp_path, "r.")
    with pytest.raises(RunError, match=r"events file for iteration 2 \(r\.2\.events\.xml\.gz\)"):
        runio.events_file(run, 2)
    path = put(tmp_path, 2, "events.xml", events_text(VISITS), "r.")
    assert runio.events_file(run, 2) == path
    zst = put(tmp_path, 2, "events.xml.zst", "", "r.")
    assert runio.events_file(run, 2) == zst  # the order is .zst, .gz, plain
