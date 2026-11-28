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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.IterationKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.LineStats;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.StationStats;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService.Grade;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/** The over-iteration files: every write rewrites the whole history, one row per line or station and iteration. */
class CablecarStatsWriterTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private final CablecarStatsWriter writer = new CablecarStatsWriter(",");

	@Test
	void historyIsRewrittenWithEveryIteration() throws IOException {
		String stats = utils.getOutputDirectory() + CablecarStatsWriter.STATS_FILE;
		String stations = utils.getOutputDirectory() + CablecarStatsWriter.STATION_STATS_FILE;
		String shift = utils.getOutputDirectory() + CablecarStatsWriter.MODE_SHIFT_FILE;
		IterationKpis it0 = kpis(0, Map.of("cablecar", 3));
		IterationKpis it1 = kpis(1, Map.of("cablecar", 2, "car", 1));

		writer.add(it0);
		writer.write(stats, stations, shift);
		writer.add(it1);
		writer.write(stats, stations, shift);

		List<CSVRecord> rows = parse(stats, ",");
		assertThat(rows).hasSize(4); // 2 iterations × 2 lines
		CSVRecord r = rows.getFirst();
		assertThat(r.get("line")).isEqualTo("L1");
		assertThat(r.get("transferShare")).isEqualTo("0.5");
		assertThat(r.get("waitMean")).isEqualTo(Double.toString(1640 / 6.0));
		assertThat(r.get("worstAreaLos")).isEqualTo("E");
		assertThat(r.get("peakHour")).isEqualTo("07:00:00");
		assertThat(rows.get(1).get("line")).isEqualTo("L2");
		assertThat(rows.get(1).get("transferShare")).isEmpty(); // L2: NaN
		assertThat(rows.get(1).get("worstAreaLos")).isEmpty();
		assertThat(rows.get(1).get("peakHour")).isEmpty();
		assertThat(rows.get(1).get("peakRoute")).isEmpty();
		assertThat(firstLine(stats)).isEqualTo(String.join(",", "iteration", "line", "rides", "passengerKm",
				"transferShare", "ptTripShare", "waitMean", "waitMedian", "waitP95", "waitMax", "losA", "losB", "losC",
				"losD", "losE", "losF", "waitsAtLeast20Min", "maxQueue", "worstAreaLos", "cabinRuns", "cabinKm",
				"cabinHours", "seatKm", "loadFactor", "peakSectionLoad", "peakRoute", "peakSection", "peakHour",
				"cabinsLeftWithFreeSeatsWhileWaiting", "censored", "maxOutside", "costPerDay", "kWh", "lateArrivalAgents", "freeSeatStopsWithWaiting", "iterationLateArrivalAgents"));
		assertThat(r.get("maxOutside")).isEqualTo("4");
		assertThat(r.get("costPerDay")).isEqualTo("1234.5");
		assertThat(r.get("kWh")).isEqualTo("-50");
		assertThat(rows.get(1).get("costPerDay")).as("a line without costs: NaN").isEmpty();
		assertThat(rows.get(1).get("kWh")).isEmpty();
		assertThat(rows.get(1).get("maxOutside")).isEqualTo("0");
		assertThat(parse(shift, ",")).filteredOn(x -> x.get("line").equals("L1"))
				.extracting(x -> x.get("iteration"), x -> x.get("modeBefore"), x -> x.get("cablecarTrips"))
				.containsExactly(tuple("0", "cablecar", "3"), tuple("0", "car", "0"), tuple("1", "cablecar", "2"),
						tuple("1", "car", "1"));
		assertThat(parse(stations, ",")).hasSize(2 * it0.stations().size());
	}

	@Test
	void newColumnsComeLastAndOldColumnsKeepTheirOrder() {
		assertThat(CablecarReportWriter.STATION_COLUMNS).startsWith("station", "route", "stopFacility", "boardings")
				.containsSequence("queueAtPeakHourEnd", "drainMinutes", "censored", "maxOutside", "walkIns",
						"outsideWaitMean", "outsideWaitMax")
				.endsWith("outsideWaitMax", "lateArrivalAgents", "freeSeatStopsWithWaiting");
		assertThat(CablecarReportWriter.MINUTE_COLUMNS).containsSequence("losA", "losB", "losC", "losD", "losE", "losF")
				.endsWith("losF", "waitingInside", "waitingOutside");
		assertThat(CablecarStatsWriter.STATS_COLUMNS).containsSequence("cabinsLeftWithFreeSeatsWhileWaiting", "censored")
				.endsWith("kWh", "lateArrivalAgents", "freeSeatStopsWithWaiting", "iterationLateArrivalAgents");
	}

	@Test
	void stationFileHasItsColumnsAndFacilityIds() throws IOException {
		String stats = utils.getOutputDirectory() + CablecarStatsWriter.STATS_FILE;
		String stations = utils.getOutputDirectory() + CablecarStatsWriter.STATION_STATS_FILE;
		String shift = utils.getOutputDirectory() + CablecarStatsWriter.MODE_SHIFT_FILE;
		writer.add(kpis(0, Map.of("cablecar", 3)));
		writer.write(stats, stations, shift);

		assertThat(firstLine(stations)).isEqualTo(String.join(",", "iteration", "line", "route", "station",
				"stopFacility", "boardings", "alightings", "transferShare", "waitMean", "waitMedian", "waitP95",
				"waitMax", "losA", "losB", "losC", "losD", "losE", "losF", "maxQueue", "areaLos", "censored"));
		List<CSVRecord> rows = parse(stations, ",");
		assertThat(rows).extracting(r -> r.get("station"), r -> r.get("stopFacility"), r -> r.get("areaLos"))
				.containsExactly(tuple("A", "cc_A_AC", "E"), tuple("B", "cc_B_AC", ""));
	}

	@Test
	void modeShiftListsEveryModeOfTheLineHistoryInOrder() throws IOException {
		String stats = utils.getOutputDirectory() + CablecarStatsWriter.STATS_FILE;
		String stations = utils.getOutputDirectory() + CablecarStatsWriter.STATION_STATS_FILE;
		String shift = utils.getOutputDirectory() + CablecarStatsWriter.MODE_SHIFT_FILE;
		writer.add(kpis(0, Map.of("walk", 1, "car", 4)));
		writer.add(kpis(1, Map.of("unknown", 2, "cablecar", 5)));
		writer.write(stats, stations, shift);

		assertThat(firstLine(shift)).isEqualTo("iteration,line,modeBefore,cablecarTrips");
		assertThat(parse(shift, ",")).filteredOn(x -> x.get("line").equals("L1"))
				.extracting(x -> x.get("iteration"), x -> x.get("modeBefore"), x -> x.get("cablecarTrips"))
				.containsExactly(tuple("0", "cablecar", "0"), tuple("0", "car", "4"), tuple("0", "walk", "1"),
						tuple("0", "unknown", "0"), tuple("1", "cablecar", "5"), tuple("1", "car", "0"),
						tuple("1", "walk", "0"), tuple("1", "unknown", "2"));
	}

	/** Iteration {@code iteration}: L1 with two stations and {@code modes} before its cable car trips, and L2 never ridden. */
	private static IterationKpis kpis(int iteration, Map<String, Integer> modes) {
		LineStats l1 = new LineStats(iteration, "L1", 6, 9.0, 0.5, 0.25, 1640 / 6.0, 10.0, 1300.0, 1300.0,
				new double[] { 4 / 6.0, 1 / 6.0, 0, 0, 1 / 6.0, 0 }, 1, 200, Optional.of(Grade.E), 10, 300.0, 13.9,
				3000.0, 0.0015, 0.5, "AC", "BC", OptionalInt.of(7), 2, 1, modes, 4, 1234.5, -50.0, 3, 2);
		LineStats l2 = new LineStats(iteration, "L2", 0, 0.0, Double.NaN, 0.0, Double.NaN, Double.NaN, Double.NaN,
				Double.NaN, nan(6), 0, 0, Optional.empty(), 0, 0.0, 0.0, 0.0, Double.NaN, Double.NaN, "", "",
				OptionalInt.empty(), 0, 0, Map.of());
		StationStats a = new StationStats(iteration, "L1", "AC", "A", facility("cc_A_AC"), 3, 0, 2 / 3.0, 10.0, 20.0,
				300.0, 300.0, new double[] { 1, 0, 0, 0, 0, 0 }, 200, Optional.of(Grade.E), 0);
		StationStats b = new StationStats(iteration, "L1", "AC", "B", facility("cc_B_AC"), 1, 1, 0.5, 1300.0, 1300.0,
				1300.0, 1300.0, new double[] { 0, 0, 0, 0, 1, 0 }, 1, Optional.empty(), 1);
		return new IterationKpis(iteration, List.of(l1, l2), List.of(a, b), 3);
	}

	private static double[] nan(int n) {
		double[] values = new double[n];
		Arrays.fill(values, Double.NaN);
		return values;
	}

	private static Id<TransitStopFacility> facility(String id) {
		return Id.create(id, TransitStopFacility.class);
	}

	private static String firstLine(String file) throws IOException {
		return Files.readAllLines(Path.of(file)).getFirst();
	}

	private static List<CSVRecord> parse(String file, String delimiter) throws IOException {
		CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setHeader().setSkipHeaderRecord(true).get();
		try (BufferedReader reader = IOUtils.getBufferedReader(file); CSVParser parser = CSVParser.parse(reader, format)) {
			return parser.getRecords();
		}
	}
}
