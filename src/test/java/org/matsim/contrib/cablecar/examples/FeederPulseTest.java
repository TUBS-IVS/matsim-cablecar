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
import static org.assertj.core.api.Assertions.within;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.minuteRow;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.stationsRow;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.application.MATSimApplication;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.testing.AnalysisFiles.StationRow;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/** Station queues from synthetic pulses and from the scheduled buses of the published example. */
class FeederPulseTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void regularBusExampleReproducesThePeakHourQueue() {
		Path output = Path.of(utils.getOutputDirectory(), "bus-run");
		int result = MATSimApplication.execute(RunCablecar.class, "run", "--config",
			"scenarios/flesser-bus-mdg/config.xml", "--output", output.toString(), "--iterations", "0");
		assertThat(result).isZero();
		Path iteration = output.resolve("ITERS/it.0");
		String stations = iteration.resolve("0.cablecar_stations.csv").toString();
		assertThat(stationsRow(stations, "A", "AB").boardings()).isEqualTo(4800);
		assertThat(stationsRow(stations, "B", "AB").alightings()).isEqualTo(4800);

		// In one hour the buses deliver 4,800 people and the line offers 3,600 seats.
		// A minute boundary can cut through an eight-seat cabin's boarding window.
		String minutes = iteration.resolve("0.cablecar_queue_per_minute.csv").toString();
		assertThat(minuteRow(minutes, "A", "AB", 509).waitingAtEnd()).isBetween(1192, 1208);
	}

	@Test
	void t26FeederPulse() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-mdg.xml");
		config.getModules().get("cablecar").addParam("boardingModel", "fifo");
		config.qsim().setEndTime(Time.parseTime("10:00:00"));
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		// 2,400 pulse travelers and 120 background travelers
		CreateCablecarGridExample.addPulseTravelers(scenario, "AB", "A", "B", 200, Time.parseTime("07:30:00"), 300, 12, 30, 1800, "pulse_");
		SimulationRun.run(scenario, new CablecarModule());

		String stations = iterationFile("cablecar_stations.csv");
		String minutes = iterationFile("cablecar_queue_per_minute.csv");
		StationRow a = stationsRow(stations, "A", "AB");
		assertThat(a.nominalMu()).isEqualTo(60.0);
		assertThat(a.boardings()).isEqualTo(2520);
		assertThat(a.censored()).isZero();
		assertThat(a.lateArrivalAgents()).isZero();
		assertThat(a.freeSeatStopsWithWaiting()).isEqualTo(12);
		assertThat(a.maxWaiting()).isBetween(190, 200);
		assertThat(a.requiredArea()).isCloseTo(0.30 * a.maxWaiting(), within(1e-9));
		assertThat(a.achievedPeakMu()).isBetween(56, 72);   // seat-limited: 7 to 9 cabins of 8 seats start boarding in one minute; two cabins board at once, so the first minute of a pulse starts one extra
		assertThat(a.peakHourStart()).isPresent();
		assertThat(a.peakHourStart().getAsInt()).isBetween(446, 450);   // 07:26-07:30: the window holds all 12 pulses
		for (int k = 0; k < 12; k++) {
			int pulseMinute = 450 + 5 * k;   // 07:30, 07:35, ...
			assertThat(minuteRow(minutes, "A", "AB", pulseMinute).queueEntries()).isEqualTo(200);
			assertThat(minuteRow(minutes, "A", "AB", pulseMinute).rho()).isCloseTo(200.0 / 60, within(1e-9));
			assertThat(minuteRow(minutes, "A", "AB", pulseMinute + 4).waitingAtEnd()).isZero();   // drained before the next pulse
		}
	}

	private String iterationFile(String name) {
		return utils.getOutputDirectory() + "ITERS/it.0/0." + name;
	}
}
