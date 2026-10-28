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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.vehicles.Vehicle;

/**
 * State shared by all cabins at one stop facility: when each waiting person was first seen (§5.4, no look-ahead)
 * and who is currently being served by some cabin. Not thread-safe; used from the single-threaded QSim.
 */
public final class CablecarStationState {

	private final Map<Id<Person>, Double> firstSeen = new HashMap<>();
	private final Map<Id<Person>, Id<Vehicle>> inService = new HashMap<>();

	/** Records {@code now} for every candidate not seen before; keeps earlier times. */
	public void observe(List<PassengerRef> candidates, double now) {
		for (PassengerRef c : candidates) {
			firstSeen.putIfAbsent(c.personId(), now);
		}
	}

	public double firstSeen(Id<Person> person) {
		Double t = firstSeen.get(person);
		if (t == null) {
			throw new IllegalStateException("person " + person + " has not been seen at this stop");
		}
		return t;
	}

	public boolean isInService(Id<Person> person) {
		return inService.containsKey(person);
	}

	void markInService(Id<Person> person, Id<Vehicle> vehicle) {
		Id<Vehicle> previous = inService.putIfAbsent(person, vehicle);
		if (previous != null) {
			throw new IllegalStateException("person " + person + " is already in service on " + previous);
		}
	}

	/** The person has boarded: forgets the service and the first-seen time, so a later visit starts afresh. */
	void release(Id<Person> person) {
		inService.remove(person);
		firstSeen.remove(person);
	}
}
