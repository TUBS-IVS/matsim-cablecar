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

import org.junit.jupiter.api.Test;

/** The write gates of the per-iteration analysis files and of the charts (design §7). */
class OutputGatesTest {

	@Test
	void analysisIterationsAreFirstLastAndMultiples() {
		assertThat(OutputGates.isAnalysisIteration(0, 0, false, 3)).isTrue();
		assertThat(OutputGates.isAnalysisIteration(3, 0, false, 3)).isTrue();
		assertThat(OutputGates.isAnalysisIteration(4, 0, false, 3)).isFalse();
		assertThat(OutputGates.isAnalysisIteration(4, 0, true, 3)).isTrue();   // stopped early by a termination criterion
		assertThat(OutputGates.isAnalysisIteration(5, 5, false, 3)).isTrue();  // continued run
		assertThat(OutputGates.isAnalysisIteration(0, 0, true, 0)).isFalse();  // 0 switches the files off
	}

	@Test
	void chartsFollowCreateGraphsInterval() {
		assertThat(OutputGates.chartsActive(10, false, 10)).isTrue();
		assertThat(OutputGates.chartsActive(11, false, 10)).isFalse();
		assertThat(OutputGates.chartsActive(11, true, 10)).isTrue();
		assertThat(OutputGates.chartsActive(5, true, 0)).isFalse();
	}
}
