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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.testing.AnalysisFiles.StationRow;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/** T26: the feeder pulse of the paper's case 1 on the grid: 200 transferring passengers every 5 minutes at an MDG. */
class FeederPulseTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void t26FeederPulse() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-mdg.xml");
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
