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

package org.matsim.contrib.cablecar.costs;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Guice;
import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.fare.PtFareHandler;

/** The fare revenue of the cost files needs the fare handler to be bound as an event handler by the fare module. */
class CostModuleTest {

	@Test
	void anUnboundFareHandlerIsDetected() {
		assertThat(CostModule.PtFareRevenue.handlerBound(Guice.createInjector())).isFalse();
		assertThat(CostModule.PtFareRevenue.handlerBound(Guice.createInjector(
			binder -> binder.bind(PtFareHandler.class).toProvider(() -> null)))).isTrue();
	}
}
