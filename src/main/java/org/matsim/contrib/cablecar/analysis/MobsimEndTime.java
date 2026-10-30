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

import org.matsim.core.mobsim.framework.events.MobsimBeforeCleanupEvent;
import org.matsim.core.mobsim.framework.events.MobsimInitializedEvent;
import org.matsim.core.mobsim.framework.listeners.MobsimBeforeCleanupListener;
import org.matsim.core.mobsim.framework.listeners.MobsimInitializedListener;
import org.matsim.core.mobsim.qsim.interfaces.Netsim;

/**
 * Remembers the simulation time at which the mobsim of the current iteration ends (K8). That time, not the last event,
 * is the end of the iteration for the analysis: a queue that is still waiting at the mobsim end is measured up to it.
 * The value is reset when the next mobsim starts. A singleton, so that the analysis listener sees what the mobsim
 * listener records.
 */
public final class MobsimEndTime implements MobsimInitializedListener, MobsimBeforeCleanupListener {

	private volatile double endTime = Double.NaN;

	@Override
	public void notifyMobsimInitialized(MobsimInitializedEvent event) {
		endTime = Double.NaN;
	}

	@Override
	public void notifyMobsimBeforeCleanup(MobsimBeforeCleanupEvent event) {
		if (event.getQueueSimulation() instanceof Netsim netsim) {
			endTime = netsim.getSimTimer().getTimeOfDay();
		}
	}

	/** Simulation time of the cleanup of this iteration's mobsim, {@code NaN} before it. */
	public double endTime() {
		return endTime;
	}
}
