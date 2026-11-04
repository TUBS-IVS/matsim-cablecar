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
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.FacilityOperation;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.RouteOperation;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.FacilityRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.OdRides;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.ArrivalRow;
import org.matsim.contrib.cablecar.evaluation.WaitBins.WaitBin;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

class CablecarDayWriterTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private final CablecarRideAnalysis.Result rides = new CablecarRideAnalysis.Result(1, List.of(),
			List.of(facilityRides("cc_AC_A", "A", new TreeMap<>(Map.of(24, 3, 26, 1)), new TreeMap<>(),
					new TreeMap<>(Map.of("feeder", 1, "walk", 3)), new TreeMap<>()),
					facilityRides("cc_AC_B", "B", new TreeMap<>(), new TreeMap<>(Map.of(26, 4)), new TreeMap<>(),
							new TreeMap<>(Map.of("walk", 4)))),
			List.of(new OdRides("L1", "AC", "A", "B", 2, 3.08)));

	private final List<WaitBin> waitBins = List.of(
			new WaitBin("L1", "AC", "A", "cc_AC_A", 24, 3, 3, 60.0, 110.0, 120.0, 0),
			new WaitBin("L1", "AC", "A", "cc_AC_A", 26, 1, 1, 30.0, 30.0, 30.0, 0));

	private final CablecarOperationAnalysis.Result operation = new CablecarOperationAnalysis.Result(
			List.of(new RouteOperation("L1", "AC", 10, 3000.0, 3, 4.62, 0.75)),
			List.of(new FacilityOperation("L1", "AC", "A", facilityId("cc_AC_A"), 4,
					closeReasons(Map.of(CloseReason.FULL, 1, CloseReason.QUEUE_EMPTY, 3)), 1, 6.5)),
			List.of(new SectionHour("L1", "AC", "AB", "A", "B", 6, 900, 100, 1000, 3000.0),
					new SectionHour("L1", "AC", "AB", "A", "B", 8, 300, 40, 400, 3000.0)));

	@Test
	void binsHaveNoGaps() throws IOException {
		String boardings = utils.getOutputDirectory() + CablecarDayWriter.BOARDINGS_FILE;
		CablecarDayWriter.writeBoardings(rides, boardings, ";", AnalysisSettings.DEFAULTS);
		assertThat(parse(boardings, ";")).filteredOn(r -> r.get("stopFacility").equals("cc_AC_A"))
				.extracting(r -> r.get("time"), r -> r.get("boardings"))
				.containsExactly(tuple("06:00:00", "3"), tuple("06:15:00", "0"), tuple("06:30:00", "1"));

		String waits = utils.getOutputDirectory() + CablecarDayWriter.WAITS_FILE;
		CablecarDayWriter.writeWaits(waitBins, waits, ";", AnalysisSettings.DEFAULTS);
		assertThat(parse(waits, ";").get(1).get("waitMean")).isEmpty(); // 06:15 has nobody

		String loads = utils.getOutputDirectory() + CablecarDayWriter.SECTION_LOADS_FILE;
		CablecarDayWriter.writeSectionLoads(operation, loads, ";");
		assertThat(parse(loads, ";")).extracting(r -> r.get("time"), r -> r.get("passengers"), r -> r.get("capacity"))
				.containsExactly(tuple("06:00:00", "900", "3000"), tuple("07:00:00", "0", "3000"),
						tuple("08:00:00", "300", "3000"));
	}

	@Test
	void theConfiguredBinWidthSetsTheTimes() throws IOException {
		String boardings = utils.getOutputDirectory() + "half-hour-" + CablecarDayWriter.BOARDINGS_FILE;
		CablecarDayWriter.writeBoardings(rides, boardings, ";", new AnalysisSettings(AnalysisSettings.DEFAULTS.waitBoundsMinutes(), AnalysisSettings.DEFAULTS.areaBoundsSquareMeters(), 30, 30,
				java.util.Optional.empty(), true, true, true));
		assertThat(parse(boardings, ";")).filteredOn(r -> r.get("stopFacility").equals("cc_AC_A"))
				.extracting(r -> r.get("time"), r -> r.get("boardings"))
				.containsExactly(tuple("12:00:00", "3"), tuple("12:30:00", "0"), tuple("13:00:00", "1"));

		String waits = utils.getOutputDirectory() + "half-hour-" + CablecarDayWriter.WAITS_FILE;
		CablecarDayWriter.writeWaits(waitBins, waits, ";", new AnalysisSettings(AnalysisSettings.DEFAULTS.waitBoundsMinutes(), AnalysisSettings.DEFAULTS.areaBoundsSquareMeters(), 30, 30,
				java.util.Optional.empty(), true, true, true));
		assertThat(parse(waits, ";")).extracting(r -> r.get("time")).containsExactly("12:00:00", "12:30:00", "13:00:00");
	}

	@Test
	void transfersOdAndOperation() throws IOException {
		String transfers = utils.getOutputDirectory() + CablecarDayWriter.TRANSFERS_FILE;
		CablecarDayWriter.writeTransfers(rides, transfers, ";");
		assertThat(parse(transfers, ";")).extracting(r -> r.get("side"), r -> r.get("category"), r -> r.get("rides"))
				.containsExactly(tuple("access", "feeder", "1"), tuple("access", "walk", "3"),
						tuple("egress", "walk", "4"));

		String od = utils.getOutputDirectory() + CablecarDayWriter.OD_FILE;
		CablecarDayWriter.writeOd(rides, od, ";");
		assertThat(parse(od, ";").getFirst().get("passengerKm")).isEqualTo("3.08");

		String ops = utils.getOutputDirectory() + CablecarDayWriter.OPERATION_FILE;
		CablecarDayWriter.writeOperation(operation, ops, ";");
		assertThat(firstLine(ops)).isEqualTo("line;route;station;stopFacility;visits;full;headDidNotFit;sharingLimit;"
				+ "queueEmpty;terminus;leftWithFreeSeatsWhileWaiting;meanOccupancyAtDeparture;walkIn");
		assertThat(parse(ops, ";").getFirst().get("queueEmpty")).isEqualTo("3");
		assertThat(parse(ops, ";").getFirst().get("walkIn")).isEqualTo("0");
	}

	@Test
	void feederArrivalsWithACommaDelimiter() throws IOException {
		// Review Focus 5: a visit at 90000 s is written as 25:00:00
		String file = utils.getOutputDirectory() + CablecarDayWriter.FEEDER_ARRIVALS_FILE;
		CablecarDayWriter.writeFeederArrivals(List.of(
				new ArrivalRow("L1", "AC", "A", "cc_AC_A", "FA", Math.sqrt(2900), "feeder", "F", "bus_F_18", 27210, 27240,
						3.0, 3),
				new ArrivalRow("L1", "CA", "C", "cc_CA_C", "DC", 90, "direct", "D", "bus_D_9", 90000, Double.NaN, 2.5, 0)),
				file, ",");
		assertThat(firstLine(file)).isEqualTo("line,route,station,stopFacility,feederStop,distance,transitLine,transitRoute,"
				+ "vehicle,arrival,departure,alighting,transferring");
		assertThat(parse(file, ",")).extracting(r -> r.get("distance"), r -> r.get("arrival"), r -> r.get("departure"),
				r -> r.get("alighting"), r -> r.get("transferring"))
				.containsExactly(tuple("54", "07:33:30", "07:34:00", "3", "3"), tuple("90", "25:00:00", "", "2.5", "0"));
	}

	private static FacilityRides facilityRides(String facility, String station, SortedMap<Integer, Integer> boardingsPerBin,
			SortedMap<Integer, Integer> alightingsPerBin, Map<String, Integer> access, Map<String, Integer> egress) {
		int boardings = boardingsPerBin.values().stream().mapToInt(Integer::intValue).sum();
		int alightings = alightingsPerBin.values().stream().mapToInt(Integer::intValue).sum();
		return new FacilityRides("L1", "AC", station, facilityId(facility), boardings, alightings,
				access.getOrDefault("feeder", 0), 0, new TreeMap<>(access), new TreeMap<>(egress),
				boardingsPerBin, alightingsPerBin);
	}

	private static Id<TransitStopFacility> facilityId(String id) {
		return Id.create(id, TransitStopFacility.class);
	}

	private static EnumMap<CloseReason, Integer> closeReasons(Map<CloseReason, Integer> counts) {
		EnumMap<CloseReason, Integer> reasons = new EnumMap<>(CloseReason.class);
		for (CloseReason reason : CloseReason.values()) {
			reasons.put(reason, counts.getOrDefault(reason, 0));
		}
		return reasons;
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
