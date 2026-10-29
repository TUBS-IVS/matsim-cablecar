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

import com.google.inject.Inject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.core.mobsim.framework.events.MobsimBeforeCleanupEvent;
import org.matsim.core.mobsim.framework.listeners.MobsimBeforeCleanupListener;

/**
 * Logs once per QSim, at its cleanup, how many stop handlers the factory created for cabins and how many it delegated.
 * A QSim component of {@link CablecarQSimModule}, so it exists in every iteration's QSim.
 */
final class CablecarStopHandlerLog implements MobsimBeforeCleanupListener {

	private static final Logger LOG = LogManager.getLogger(CablecarStopHandlerLog.class);

	private final CablecarTransitStopHandlerFactory factory;

	@Inject
	CablecarStopHandlerLog(CablecarTransitStopHandlerFactory factory) {
		this.factory = factory;
	}

	@Override
	public void notifyMobsimBeforeCleanup(MobsimBeforeCleanupEvent event) {
		LOG.info("cable car stop handlers: {} cabins, {} delegated", factory.cabinHandlers(), factory.delegatedHandlers());
	}
}
