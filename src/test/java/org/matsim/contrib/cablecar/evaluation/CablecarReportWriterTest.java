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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.Feeder;
import org.matsim.contrib.cablecar.evaluation.CablecarReportWriter.PassengerFile;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.testcases.MatsimTestUtils;

class CablecarReportWriterTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void thePassengerFileEndsWithTheFeederColumns() throws IOException {
		String file = utils.getOutputDirectory() + CablecarReportWriter.PASSENGERS_FILE;
		Feeder bus = new Feeder("feeder", true, Id.createVehicleId("bus_F_18"), 27215);
		try (PassengerFile out = CablecarReportWriter.openPassengers(file, ",",
				row -> row.person().equals("p1") ? bus : new Feeder("walk", false, null, Double.NaN))) {
			out.accept(row("p1"));
			out.accept(row("p2"));
		}
		assertThat(firstLine(file)).isEqualTo("person,station,route,stopFacility,vehicle,queueEntry,serviceStart,serviceEnd,"
				+ "boarded,cabinDeparture,wait,tripDuration,los,state,censored,scheduledBoardingClose,afterBoardingClose,feeder,feederVehicle,feederLeft");
		assertThat(parse(file, ",")).extracting(r -> r.get("person"), r -> r.get("feeder"), r -> r.get("feederVehicle"),
				r -> r.get("feederLeft"))
				.containsExactly(tuple("p1", "feeder", "bus_F_18", "27215"), tuple("p2", "walk", "", ""));
	}

	@Test
	void theFeederIsReadWhenTheFileIsClosed() throws IOException {
		// rows are written at close, so a feeder recorded after accept and before close is in the file
		String file = utils.getOutputDirectory() + CablecarReportWriter.PASSENGERS_FILE;
		Map<String, Feeder> feederOf = new HashMap<>();
		PassengerFile out = CablecarReportWriter.openPassengers(file, ",",
				row -> feederOf.getOrDefault(row.person(), Feeder.NONE));
		out.accept(row("p1"));
		feederOf.put("p1", new Feeder("feeder", true, Id.createVehicleId("bus_F_18"), 27215));
		out.close();
		assertThat(parse(file, ",")).extracting(r -> r.get("person"), r -> r.get("feeder"), r -> r.get("feederVehicle"),
				r -> r.get("feederLeft"))
				.containsExactly(tuple("p1", "feeder", "bus_F_18", "27215"));
	}

	@Test
	void acceptAfterCloseThrows() throws IOException {
		String file = utils.getOutputDirectory() + CablecarReportWriter.PASSENGERS_FILE;
		PassengerFile out = CablecarReportWriter.openPassengers(file, ",", row -> Feeder.NONE);
		out.close();
		assertThatThrownBy(() -> out.accept(row("late"))).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void aSecondCloseIsANoOp() throws IOException {
		String file = utils.getOutputDirectory() + CablecarReportWriter.PASSENGERS_FILE;
		PassengerFile out = CablecarReportWriter.openPassengers(file, ",", row -> Feeder.NONE);
		out.accept(row("p1"));
		out.close();
		out.close();
		assertThat(parse(file, ",")).extracting(r -> r.get("person")).containsExactly("p1");
	}

	@Test
	void aThrowingFeederFunctionPropagatesAndStillClosesTheFile() throws IOException {
		String file = utils.getOutputDirectory() + CablecarReportWriter.PASSENGERS_FILE;
		PassengerFile out = CablecarReportWriter.openPassengers(file, ",", row -> {
			throw new IllegalArgumentException("no feeder");
		});
		out.accept(row("p1"));
		assertThatThrownBy(out::close).isInstanceOf(IllegalArgumentException.class).hasMessage("no feeder");
		assertThatCode(out::close).doesNotThrowAnyException();
		// the printer was closed: the gzip is complete and holds the header; the failed row was not written
		assertThat(firstLine(file)).isEqualTo("person,station,route,stopFacility,vehicle,queueEntry,serviceStart,serviceEnd,"
				+ "boarded,cabinDeparture,wait,tripDuration,los,state,censored,scheduledBoardingClose,afterBoardingClose,feeder,feederVehicle,feederLeft");
		assertThat(parse(file, ",")).isEmpty();
	}

	private static PassengerRow row(String person) {
		return new PassengerRow(person, "B", "AC", "cc_AC_B", "cc_AC_0", 27000, 27010, 27100, 27100, 27160, 90, 300, "A",
				PassengerRow.State.BOARDED, Double.NaN);
	}

	private static String firstLine(String file) throws IOException {
		try (BufferedReader reader = IOUtils.getBufferedReader(file)) {
			return reader.readLine();
		}
	}

	private static List<CSVRecord> parse(String file, String delimiter) throws IOException {
		CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setHeader().setSkipHeaderRecord(true).get();
		try (BufferedReader reader = IOUtils.getBufferedReader(file); CSVParser parser = CSVParser.parse(reader, format)) {
			return parser.getRecords();
		}
	}
}
