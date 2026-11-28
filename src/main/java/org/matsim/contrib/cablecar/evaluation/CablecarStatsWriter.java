/* *********************************************************************** *
 * project: org.matsim.*
 *                                                                         *
 * *********************************************************************** *
 *                                                                         *
 * copyright       : (C) 2026 by the members listed in the COPYING,        *
 *                   LICENSE and WARRANTY file.                            *
 * email           : info at matsim dot org                                *
 *                                                                         *
 * *********************************************************************** *
 *                                                                         *
 *   This program is free software; you can redistribute it and/or modify  *
 *   it under the terms of the GNU General Public License as published by  *
 *   the Free Software Foundation; either version 2 of the License, or     *
 *   (at your option) any later version.                                   *
 *   See also COPYING, LICENSE and WARRANTY file                           *
 *                                                                         *
 * *********************************************************************** */

package org.matsim.contrib.cablecar.evaluation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

import org.apache.commons.csv.CSVPrinter;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.IterationKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.LineStats;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.StationStats;

/**
 * Keeps the KPI records of every iteration and rewrites the over-iteration files (§6.1) from the whole history, as
 * core rewrites {@code modestats.csv}. Cells are separated by the given delimiter; unknown values are empty cells.
 */
public final class CablecarStatsWriter {

	public static final String STATS_FILE = "cablecar_stats.csv";
	public static final String STATION_STATS_FILE = "cablecar_station_stats.csv";
	public static final String MODE_SHIFT_FILE = "cablecar_mode_shift.csv";

	static final String[] STATS_COLUMNS = { "iteration", "line", "rides", "passengerKm", "transferShare", "ptTripShare",
			"waitMean", "waitMedian", "waitP95", "waitMax", "losA", "losB", "losC", "losD", "losE", "losF",
			"waitsAtLeast20Min", "maxQueue", "worstAreaLos", "cabinRuns", "cabinKm", "cabinHours", "seatKm", "loadFactor",
			"peakSectionLoad", "peakRoute", "peakSection", "peakHour", "cabinsLeftWithFreeSeatsWhileWaiting", "censored", "maxOutside", "costPerDay", "kWh",
			"lateArrivalAgents", "freeSeatStopsWithWaiting", "iterationLateArrivalAgents" };

	static final String[] STATION_STATS_COLUMNS = { "iteration", "line", "route", "station", "stopFacility", "boardings",
			"alightings", "transferShare", "waitMean", "waitMedian", "waitP95", "waitMax", "losA", "losB", "losC", "losD",
			"losE", "losF", "maxQueue", "areaLos", "censored" };

	static final String[] MODE_SHIFT_COLUMNS = { "iteration", "line", "modeBefore", "cablecarTrips" };

	private final String delimiter;
	private final List<IterationKpis> history = new ArrayList<>();

	public CablecarStatsWriter(String delimiter) {
		this.delimiter = delimiter;
	}

	/** Appends the KPI records of one iteration to the history. */
	public void add(IterationKpis kpis) {
		history.add(kpis);
	}

	/** The iterations added so far, in the order they were added. */
	public List<IterationKpis> history() {
		return List.copyOf(history);
	}

	/** Rewrites the three files from the whole history. */
	public void write(String statsFile, String stationStatsFile, String modeShiftFile) {
		writeStats(statsFile);
		writeStationStats(stationStatsFile);
		writeModeShift(modeShiftFile);
	}

	private void writeStats(String file) {
		try (CSVPrinter out = Csv.printer(file, delimiter, STATS_COLUMNS)) {
			for (IterationKpis kpis : history) {
				for (LineStats l : kpis.lines()) {
					List<Object> row = new ArrayList<>();
					row.add(l.iteration());
					row.add(l.lineId());
					row.add(l.rides());
					row.add(Csv.number(l.passengerKm()));
					row.add(Csv.number(l.transferShare()));
					row.add(Csv.number(l.ptTripShare()));
					row.add(Csv.number(l.waitMean()));
					row.add(Csv.number(l.waitMedian()));
					row.add(Csv.number(l.waitP95()));
					row.add(Csv.number(l.waitMax()));
					for (double share : l.losShares()) {
						row.add(Csv.number(share));
					}
					row.add(l.waitsAtLeast20Min());
					row.add(l.maxQueue());
					row.add(l.worstAreaLos().map(Enum::name).orElse(""));
					row.add(l.cabinRuns());
					row.add(Csv.number(l.cabinKm()));
					row.add(Csv.number(l.cabinHours()));
					row.add(Csv.number(l.seatKm()));
					row.add(Csv.number(l.loadFactor()));
					row.add(Csv.number(l.peakSectionLoad()));
					row.add(l.peakRoute());
					row.add(l.peakSection());
					row.add(l.peakHour().isPresent() ? Csv.time(l.peakHour().getAsInt() * 3600.0) : "");
					row.add(l.cabinsLeftWithFreeSeatsWhileWaiting());
					row.add(l.censored());
					row.add(l.maxOutside());
					row.add(Csv.number(l.costPerDay()));
					row.add(Csv.number(l.kWh()));
					row.add(l.lateArrivalAgents());
					row.add(l.freeSeatStopsWithWaiting());
					row.add(kpis.lateArrivalAgents());
					out.printRecord(row);
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private void writeStationStats(String file) {
		try (CSVPrinter out = Csv.printer(file, delimiter, STATION_STATS_COLUMNS)) {
			for (IterationKpis kpis : history) {
				for (StationStats s : kpis.stations()) {
					List<Object> row = new ArrayList<>();
					row.add(s.iteration());
					row.add(s.lineId());
					row.add(s.routeId());
					row.add(s.stationId());
					row.add(s.facilityId().toString());
					row.add(s.boardings());
					row.add(s.alightings());
					row.add(Csv.number(s.transferShare()));
					row.add(Csv.number(s.waitMean()));
					row.add(Csv.number(s.waitMedian()));
					row.add(Csv.number(s.waitP95()));
					row.add(Csv.number(s.waitMax()));
					for (double share : s.losShares()) {
						row.add(Csv.number(share));
					}
					row.add(s.maxQueue());
					row.add(s.areaLos().map(Enum::name).orElse(""));
					row.add(s.censored());
					out.printRecord(row);
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * One row per iteration, line and mode that occurs in the history of the line; a mode a line did not have in an
	 * iteration has zero trips, and the modes are in {@link CablecarKpis#MODE_ORDER}.
	 */
	private void writeModeShift(String file) {
		Map<String, SortedSet<String>> modesByLine = new HashMap<>();
		for (IterationKpis kpis : history) {
			for (LineStats l : kpis.lines()) {
				modesByLine.computeIfAbsent(l.lineId(), id -> new TreeSet<>(CablecarKpis.MODE_ORDER))
						.addAll(l.tripsByModeBefore().keySet());
			}
		}
		try (CSVPrinter out = Csv.printer(file, delimiter, MODE_SHIFT_COLUMNS)) {
			for (IterationKpis kpis : history) {
				for (LineStats l : kpis.lines()) {
					for (String mode : modesByLine.get(l.lineId())) {
						out.printRecord(l.iteration(), l.lineId(), mode, l.tripsByModeBefore().getOrDefault(mode, 0));
					}
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}
}
