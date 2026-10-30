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
import org.matsim.contrib.cablecar.service.ServiceDurationSource;

/** First-seen times come from the stop's full waiting list, not from the engine's cut candidate list (K13). */
class FirstSeenTest {

	private static ServiceDurationSource constant(double duration) {
		return (key, model) -> duration;
	}

	@Test
	void aPersonBehindTheEnginesCutIsSeenAtItsFirstCall() {
		// 5 wait at t = 10; capacity 2, so the engine's candidates are p1, p2. After p1 boards at 11, the second cabin
		// arrives at 11 and its candidates are p2, p3: p3 enters a candidate list at 11, but was waiting since 10.
		FakeStopEngine engine = FakeStopEngine.at("M", 2, constant(1.0))
				.cabin("v1", new VisitWindows(10, 10, 10, 30, true), 0, 0)
				.cabin("v2", new VisitWindows(11, 11, 11, 30, true), 0, 0)
				.waiting(5, 10);
		engine.run(10, 11, FakeStopEngine.CallOrder.BY_VEHICLE_ID);

		assertThat(engine.firstSeen("p3")).isEqualTo(10.0);
		assertThat(engine.firstSeen("p5")).isEqualTo(10.0);
	}
}
