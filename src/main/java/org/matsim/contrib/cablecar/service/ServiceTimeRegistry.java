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

package org.matsim.contrib.cablecar.service;

import java.util.HashMap;
import java.util.Map;

/**
 * Keeps the duration drawn for a passenger service until that service is complete, so a passenger
 * who is retried for the next cabin keeps the same draw. Not thread-safe; used from the single-threaded QSim.
 */
public final class ServiceTimeRegistry {

	private final ServiceDurationSource source;
	private final Map<ServiceKey, Double> open = new HashMap<>();

	public ServiceTimeRegistry(ServiceDurationSource source) {
		this.source = source;
	}

	/** Draws once, then returns the kept draw. */
	public double durationFor(ServiceKey key, PassengerServiceTimeModel model) {
		return open.computeIfAbsent(key, k -> source.draw(k, model));
	}

	/** Forgets the draw once the service is done. */
	public void complete(ServiceKey key) {
		open.remove(key);
	}

	public int openDraws() {
		return open.size();
	}
}
