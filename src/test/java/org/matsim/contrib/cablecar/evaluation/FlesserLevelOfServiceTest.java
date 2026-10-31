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
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService.Grade;

/** The Flesser classes of §7.2 and §7.3. */
class FlesserLevelOfServiceTest {

	private static final AnalysisSettings D = AnalysisSettings.DEFAULTS;

	@Test
	void t17WaitingTimeClasses() {
		assertThat(Stream.of(299.9, 300.0, 600.0, 900.0, 1200.0, 1800.0).map(w -> FlesserLevelOfService.waitingTime(D, w)))
				.containsExactly(Grade.A, Grade.B, Grade.C, Grade.D, Grade.E, Grade.F);
	}

	@Test
	void t17RequiredArea() {
		assertThat(FlesserLevelOfService.requiredAreaSquareMeters(D, 100)).isCloseTo(30.0, within(1e-9));
	}

	@Test
	void areaBoundsBelongToTheBetterClass() {
		assertThat(FlesserLevelOfService.areaPerPerson(D, 1.20)).isEqualTo(Grade.A);
		assertThat(FlesserLevelOfService.areaPerPerson(D, 1.19)).isEqualTo(Grade.B);
		assertThat(FlesserLevelOfService.areaPerPerson(D, 0.90)).isEqualTo(Grade.B);
		assertThat(FlesserLevelOfService.areaPerPerson(D, 0.70)).isEqualTo(Grade.C);
		assertThat(FlesserLevelOfService.areaPerPerson(D, 0.30)).isEqualTo(Grade.D);
		assertThat(FlesserLevelOfService.areaPerPerson(D, 0.20)).isEqualTo(Grade.E);
		assertThat(FlesserLevelOfService.areaPerPerson(D, 0.19)).isEqualTo(Grade.F);
	}

	@Test
	void personsAtAreaLimit() {
		assertThat(FlesserLevelOfService.personsAtAreaLimit(60, 0.30)).isEqualTo(200);
		assertThat(FlesserLevelOfService.personsAtAreaLimit(40, 0.30)).isEqualTo(133);
	}

	@Test
	void configuredBoundsMoveTheGradesAndTheRequiredArea() {
		AnalysisSettings s = new AnalysisSettings(List.of(2.0, 4.0, 6.0, 8.0, 10.0), List.of(2.0, 1.5, 1.0, 0.5, 0.25), 60, 15,
				Optional.empty(), true, true, true);
		assertThat(Stream.of(119.9, 120.0, 240.0, 360.0, 480.0, 600.0).map(w -> FlesserLevelOfService.waitingTime(s, w)))
				.containsExactly(Grade.A, Grade.B, Grade.C, Grade.D, Grade.E, Grade.F);
		assertThat(Stream.of(2.0, 1.5, 1.0, 0.5, 0.25, 0.24).map(a -> FlesserLevelOfService.areaPerPerson(s, a)))
				.containsExactly(Grade.A, Grade.B, Grade.C, Grade.D, Grade.E, Grade.F);
		assertThat(FlesserLevelOfService.requiredAreaSquareMeters(s, 100)).isCloseTo(50.0, within(1e-9));
		assertThat(FlesserLevelOfService.personsAtAreaLimit(60, 0.5)).isEqualTo(120);
	}
}
