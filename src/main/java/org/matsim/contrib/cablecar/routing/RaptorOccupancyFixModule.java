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

package org.matsim.contrib.cablecar.routing;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import ch.sbb.matsim.routing.pt.raptor.CablecarOccupancyNormalizer;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;

/**
 * Binds {@link CablecarOccupancyNormalizer}, the local workaround for matsim-org/matsim-libs#5236 (SwissRailRaptor's
 * capacity learning on MATSim 2026.0), as a controller listener. It does so only if SwissRailRaptor uses capacity
 * constraints, the only case in which it records occupancy, and {@code cablecar.raptorOccupancyFix} is on (the
 * default). {@link org.matsim.contrib.cablecar.CablecarModule} installs it in a run with a cable car,
 * {@link org.matsim.contrib.cablecar.Cablecar#install} in a run without one; delete it with the normalizer once MATSim
 * contains the fix (docs/limitations.md).
 */
public final class RaptorOccupancyFixModule extends AbstractModule {

	@Override
	public void install() {
		boolean capacityConstraints = ConfigUtils.addOrGetModule(getConfig(), SwissRailRaptorConfigGroup.class)
				.isUseCapacityConstraints();
		boolean fix = ConfigUtils.addOrGetModule(getConfig(), CablecarConfigGroup.class).isRaptorOccupancyFix();
		if (capacityConstraints && fix) {
			addControllerListenerBinding().to(CablecarOccupancyNormalizer.class);
		}
	}
}
