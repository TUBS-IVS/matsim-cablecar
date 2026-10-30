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

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;

/**
 * Identifies one passenger service: a person's boarding or alighting at a station on one leg. {@code companion} is 0
 * for the agent and 1 to n for the companions the agent brings at a sample size below 1 (§11.2), so every companion
 * has its own draws.
 */
public record ServiceKey(Id<Person> personId, int legIndex, String stationId, ServiceProcess process, int companion) {

	public ServiceKey {
		if (companion < 0) {
			throw new IllegalArgumentException("the companion index must not be negative, but is " + companion);
		}
	}

	/** The key of the agent's own service, companion 0. */
	public ServiceKey(Id<Person> personId, int legIndex, String stationId, ServiceProcess process) {
		this(personId, legIndex, stationId, process, 0);
	}
}
