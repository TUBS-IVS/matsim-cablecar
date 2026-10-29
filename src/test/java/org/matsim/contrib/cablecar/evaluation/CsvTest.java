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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/** The CSV helpers of the analysis files and the configured delimiter of the report writer (design §6.3). */
class CsvTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void numbersAndTimes() {
		assertThat(Csv.number(Double.NaN)).isEmpty();
		assertThat(Csv.number(3.0)).isEqualTo("3");
		assertThat(Csv.number(0.25)).isEqualTo("0.25");
		assertThat(Csv.time(21600)).isEqualTo("06:00:00");
	}

	@Test
	void timeIgnoresTheProcessGlobalFormat() {
		Time.setDefaultTimeFormat(Time.TIMEFORMAT_HHMM);
		try {
			assertThat(Csv.time(21660)).isEqualTo("06:01:00");
		} finally {
			Time.setDefaultTimeFormat(Time.TIMEFORMAT_HHMMSS);
		}
	}

	@Test
	void reportWriterUsesTheGivenDelimiter() throws IOException {
		String file = utils.getOutputDirectory() + "minutes.csv";
		CablecarReportWriter.writeQueuePerMinute(List.of(), file, ",");
		assertThat(Files.readAllLines(Path.of(file)).getFirst()).isEqualTo(String.join(",", CablecarReportWriter.MINUTE_COLUMNS));
	}
}
