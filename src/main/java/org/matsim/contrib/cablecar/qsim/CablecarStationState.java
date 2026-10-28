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

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.vehicles.Vehicle;

/**
 * State shared by all cabins at one stop facility: when each waiting person was first seen (§5.4, no look-ahead),
 * who is currently being served by some cabin, which cabins are boarding, and the latest virtual boarding start
 * (§5.5). Not thread-safe; used from the single-threaded QSim.
 */
public final class CablecarStationState {

	private final Map<Id<Person>, Double> firstSeen = new HashMap<>();
	private final Map<Id<Person>, Id<Vehicle>> inService = new HashMap<>();
	private final Set<BoardingCabin> boardingCabins = new LinkedHashSet<>();
	private double lastBoardingStart = Double.NEGATIVE_INFINITY;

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

	void register(BoardingCabin cabin) {
		if (!boardingCabins.add(cabin)) {
			throw new IllegalStateException("cabin " + cabin.vehicleId() + " is already registered");
		}
	}

	void deregister(BoardingCabin cabin) {
		boardingCabins.remove(cabin);
	}

	/**
	 * The cabin that boards the head (§5.5): among the registered cabins with a free seat in which the head's
	 * service fits by the close, the one that closes first, ties broken by vehicle id. Empty if the head fits nowhere.
	 */
	Optional<BoardingCabin> chooseCabin(PassengerRef head, double duration) {
		return boardingCabins.stream()
				.filter(BoardingCabin::hasFreeSeat)
				.filter(c -> c.earliestStart(head) + duration <= c.boardingClose())
				.min(Comparator.comparingDouble(BoardingCabin::boardingClose).thenComparing(BoardingCabin::vehicleId));
	}

	/** The latest virtual boarding start at this stop; negative infinity before the first boarding. */
	public double lastBoardingStart() {
		return lastBoardingStart;
	}

	/** Boardings start in queue order across cabins (plan decision 4), so the start never goes back. */
	void recordBoardingStart(double virtualStart) {
		if (virtualStart < lastBoardingStart) {
			throw new IllegalStateException("boarding start " + virtualStart + " before the previous boarding start "
					+ lastBoardingStart);
		}
		lastBoardingStart = virtualStart;
	}
}
