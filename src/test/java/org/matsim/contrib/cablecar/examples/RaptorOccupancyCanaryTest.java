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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.testcases.MatsimTestUtils;

/**
 * Canary for the workaround of matsim-org/matsim-libs#5236: the scenario of T13 without the hook still shows the
 * defect. It fails once MATSim contains the fix, which says that the workaround can go.
 */
class RaptorOccupancyCanaryTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void theDefectIsStillThereWithoutTheHook() {
		CapacityLearningScenario run = CapacityLearningScenario.run(utils.getOutputDirectory(), false);

		double query = CapacityLearningScenario.t("07:29:55");
		assertThat(run.withoutCabinLeg).as("the canary's query found a route without a cable car leg: the scenario is broken, not fixed")
			.doesNotContain(query);
		assertThat(run.boardingTimes).as("the canary's query did not run").containsKey(query);
		// NaN: the query after the last observed boarder finds no cable car departure; a number means MATSim has the fix
		assertThat(run.boardingTimes.get(query))
			.as("MATSim contains the fix for matsim-libs#5236: delete CablecarOccupancyNormalizer and RaptorOccupancyFixModule (docs/limitations.md)")
			.isNaN();
	}
}
