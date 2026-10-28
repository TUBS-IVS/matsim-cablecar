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

package org.matsim.contrib.cablecar.qsim;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;

/** The fill limit L(q) of §5.7. */
class FillLimitTest {

	@Test
	void withoutRuleTheLimitIsTheCapacity() {
		assertThat(FillLimit.of(null, 0, 6)).isEqualTo(6);
		assertThat(FillLimit.of(null, 50, 6)).isEqualTo(6);
	}

	@Test
	void limitFollowsTheThresholds() {
		SharingRule rule = new SharingRule("r", 2, 4, 8);
		for (int q = 0; q <= 4; q++) {
			assertThat(FillLimit.of(rule, q, 6)).as("q = %d", q).isEqualTo(2);
		}
		assertThat(FillLimit.of(rule, 5, 6)).isEqualTo(3);
		assertThat(FillLimit.of(rule, 6, 6)).isEqualTo(4);
		assertThat(FillLimit.of(rule, 7, 6)).isEqualTo(5);
		assertThat(FillLimit.of(rule, 8, 6)).isEqualTo(6);
		assertThat(FillLimit.of(rule, 20, 6)).isEqualTo(6);
	}
}
