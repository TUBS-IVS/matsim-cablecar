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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;

/** Service ends within {@link CablecarSpecification#END_TOLERANCE} of their close are accepted (K1). */
class EndToleranceTest {

	private static ServiceDurationSource constant(double duration) {
		return (key, model) -> duration;
	}

	@Test
	void aDayOfFullCabinsWithConstantProfilesBoardsAndAlightsEveryone() {
		int visits = 4200;
		int capacity = 10;
		FakeStopEngine engine = FakeStopEngine.at("M", capacity, constant(0.9));
		for (int k = 0; k < visits; k++) {
			double a = 21600 + 12 * k;
			engine.cabin(String.format("v%05d", k), new VisitWindows(a, a + 9, a + 9, a + 18, true), 0, capacity);
			engine.waiting(capacity, a);
		}
		engine.run(21600, 21600 + 12 * visits + 20, FakeStopEngine.CallOrder.BY_VEHICLE_ID);

		assertThat(engine.alighted()).isEqualTo(visits * capacity);
		for (int k = 0; k < visits; k++) {
			String id = String.format("v%05d", k);
			assertThat(engine.boardedBy(id)).as("visit %d", k).hasSize(capacity);
			// the tolerated end completes in the call of the close second, so the cabin departs on time
			assertThat(engine.closeSecond(id)).as("close of visit %d", k).isEqualTo(21600 + 12 * k + 18);
		}
	}

	@Test
	void anEndBeyondTheToleranceIsStillRefused() {
		FakeStopEngine engine = FakeStopEngine.at("M", 10, constant(0.9))
				.cabin("v1", new VisitWindows(100, 100 + 9 - 1e-6, 100 + 9, 100 + 18, true), 0, 10);

		assertThatThrownBy(() -> engine.run(100, 130, FakeStopEngine.CallOrder.BY_VEHICLE_ID))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("after the alighting close");
	}

	@Test
	void aBoardingEndBeyondTheToleranceDoesNotStartInThatCabin() {
		// the head would start at 109 and end at 118 + 1e-6, after the boarding close of 118
		FakeStopEngine engine = FakeStopEngine.at("M", 10, constant(9 + 1e-6))
				.cabin("v1", new VisitWindows(100, 100, 109, 118, true), 0, 0)
				.waiting(1, 100);
		engine.run(100, 130, FakeStopEngine.CallOrder.BY_VEHICLE_ID);

		assertThat(engine.boardedBy("v1")).isEmpty();
		assertThat(engine.boardingRecords()).isEmpty();
		assertThat(engine.stillWaiting()).isEqualTo(1);
	}
}
