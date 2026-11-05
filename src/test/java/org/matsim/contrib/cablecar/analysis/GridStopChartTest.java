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

package org.matsim.contrib.cablecar.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/**
 * A full grid run with the transferring travelers of {@code GridKpiTest.feederTransfersShowTheBusLine}: the feeder arrivals
 * file and the stop charts appear, and the feeder arrivals agree with the passengers file, the transfers and the queue per
 * minute (design §9).
 */
class GridStopChartTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void aBusFeederAtValley() throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "feeder", "grid-cablecar.xml");
		config.controller().setLastIteration(1); // two iterations, the second one must start clean
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "xfer_", 7, new Coord(1010, 1010), new Coord(3900, 3000),
			Time.parseTime("07:28:00"), 3);
		SimulationRun.run(scenario, new CablecarModule());

		List<CSVRecord> atA = parse(iterationFile("feeder", 0, "cablecar_feeder_arrivals.csv"), ";").stream()
			.filter(r -> r.get("stopFacility").equals("cc_AC_A")).toList();
		assertThat(atA).extracting(r -> r.get("feederStop")).containsOnly("DA", "FA");
		assertThat(atA).filteredOn(r -> r.get("feederStop").equals("FA")).isNotEmpty().allSatisfy(r -> {
			assertThat(r.get("transitLine")).isEqualTo("feeder");
			assertThat(r.get("distance")).isEqualTo("54");
			assertThat(r.get("departure")).isNotEmpty(); // core departs at a route's last stop too
		});
		assertThat(parse(iterationFile("feeder", 0, "cablecar_feeder_arrivals.csv"), ";")).extracting(r -> r.get("stopFacility"))
			.doesNotContain("cc_AC_B", "cc_CA_B"); // no pt stop within 200 m of B
		List<CSVRecord> passengers = parse(iterationFile("feeder", 0, "cablecar_passengers.csv.gz"), ";").stream()
			.filter(r -> r.get("stopFacility").equals("cc_AC_A")).toList();
		List<CSVRecord> byPt = passengers.stream().filter(r -> !r.get("feederVehicle").isEmpty()).toList();
		// the transferring persons are the queue entries with a transit-line feeder, boarded or not ...
		assertThat(atA.stream().mapToInt(r -> Integer.parseInt(r.get("transferring"))).sum()).isEqualTo(byPt.size()).isEqualTo(7);
		// ... restricted to those who boarded, the rides with a transit-line access ...
		assertThat(byPt.stream().filter(r -> r.get("state").equals("BOARDED")).count())
			.isEqualTo(accessRides(iterationFile("feeder", 0, "cablecar_transfers.csv"), "cc_AC_A", "feeder"));
		// ... and the demand panel's entries are the stop's queue entries
		assertThat(passengers).hasSize(queueEntries(iterationFile("feeder", 0, "cablecar_queue_per_minute.csv"), "A", "AC"));
		assertThat(byPt).allSatisfy(r -> {
			assertThat(r.get("feeder")).isEqualTo("feeder");
			assertThat(r.get("feederVehicle")).startsWith("bus_F_");
			assertThat(Double.parseDouble(r.get("feederLeft"))).isLessThan(Double.parseDouble(r.get("queueEntry")));
		});
		for (String stop : List.of("L1_AC_A", "L1_AC_B", "L1_CA_C", "L1_CA_B")) {
			BufferedImage png = ImageIO.read(new File(iterationFile("feeder", 0, "cablecar_stop_" + stop + ".png")));
			assertThat(png.getWidth()).isEqualTo(1024);
			assertThat(png.getHeight()).isEqualTo(1120);
		}
		// the second iteration of the same run starts clean and finds the same seven transferring persons
		assertThat(parse(iterationFile("feeder", 1, "cablecar_feeder_arrivals.csv"), ";").stream()
			.mapToInt(r -> Integer.parseInt(r.get("transferring"))).sum()).isEqualTo(7);
		assertThat(new File(iterationFile("feeder", 0, "cablecar_stop_peak_L1_AC_A.png"))).exists();
		for (String stop : List.of("L1_AC_B", "L1_CA_C", "L1_CA_B")) {
			assertThat(new File(iterationFile("feeder", 0, "cablecar_stop_peak_" + stop + ".png"))).doesNotExist();
		}
	}

	// --- helpers (those of GridKpiTest) ----------------------------------------------------------------------------

	private String iterationFile(String run, int iteration, String name) {
		return utils.getOutputDirectory() + run + "/ITERS/it." + iteration + "/" + iteration + "." + name;
	}

	private static List<CSVRecord> parse(String file, String delimiter) {
		CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setHeader().setSkipHeaderRecord(true).get();
		try (BufferedReader reader = IOUtils.getBufferedReader(file);
				CSVParser parser = CSVParser.parse(reader, format)) {
			return parser.getRecords();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The {@code rides} of the {@code access} rows of the transfers file at {@code facility} with {@code category}. */
	private static int accessRides(String file, String facility, String category) {
		return parse(file, ";").stream().filter(r -> r.get("side").equals("access"))
			.filter(r -> r.get("stopFacility").equals(facility) && r.get("category").equals(category))
			.mapToInt(r -> Integer.parseInt(r.get("rides"))).sum();
	}

	/** The {@code queueEntries} of the queue per minute file at {@code station} and {@code route}. */
	private static int queueEntries(String file, String station, String route) {
		return parse(file, ";").stream().filter(r -> r.get("station").equals(station) && r.get("route").equals(route))
			.mapToInt(r -> Integer.parseInt(r.get("queueEntries"))).sum();
	}
}
