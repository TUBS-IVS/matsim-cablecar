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

package org.matsim.contrib.cablecar.examples;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.application.MATSimApplication;
import org.matsim.contrib.cablecar.testing.AnalysisFiles;
import org.matsim.testcases.MatsimTestUtils;

class GroupingBrtExampleTest {
	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void packagedExampleTransfersEveryFeederPassengerAlongTheGridAlignment() throws Exception {
		var config = Objects.requireNonNull(getClass().getResource("/cablecar/examples/grouping-brt/config.xml"));
		Path run = Path.of(utils.getOutputDirectory(), "run");
		assertThat(MATSimApplication.execute(RunCablecar.class, "run", "--config", Path.of(config.toURI()).toString(),
			"--iterations", "0", "--output", run.toString())).isZero();

		Path iteration = run.resolve("ITERS/it.0");
		var feederFormat = CSVFormat.DEFAULT.builder().setDelimiter(';').setHeader().setSkipHeaderRecord(true).get();
		try (var reader = Files.newBufferedReader(iteration.resolve("0.cablecar_feeder_arrivals.csv"));
				var arrivals = feederFormat.parse(reader)) {
			assertThat(arrivals.getRecords()).hasSize(12).allSatisfy(arrival -> {
				assertThat(arrival.get("station")).isEqualTo("A");
				assertThat(arrival.get("feederStop")).isEqualTo("FA");
				assertThat(Double.parseDouble(arrival.get("distance"))).isZero();
				assertThat(Integer.parseInt(arrival.get("transferring"))).isEqualTo(50);
			});
		}

		String stations = iteration.resolve("0.cablecar_stations.csv").toString();
		var valley = AnalysisFiles.stationsRow(stations, "A", "AB");
		assertThat(valley.boardings()).isEqualTo(600);
		assertThat(valley.closedBySharingLimit()).isPositive();
		assertThat(valley.censored()).isZero();
		assertThat(AnalysisFiles.stationsRow(stations, "B", "AB").alightings()).isEqualTo(600);

		var features = new ObjectMapper().readTree(run.resolve("cablecar_geometry.geojson").toFile()).get("features");
		Map<String, JsonNode> coordinates = new HashMap<>();
		for (JsonNode feature : features) {
			JsonNode properties = feature.get("properties");
			String key = properties.path("id").asText(properties.get("layer").asText());
			coordinates.put(key, feature.get("geometry").get("coordinates"));
		}
		assertThat(coordinates.keySet()).containsExactlyInAnyOrder("A", "tower", "B", "alignment");
		assertThat(coordinates.get("alignment")).containsExactly(coordinates.get("A"), coordinates.get("tower"), coordinates.get("B"));
	}
}
