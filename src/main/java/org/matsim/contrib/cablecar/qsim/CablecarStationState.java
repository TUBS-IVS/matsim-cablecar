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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.vehicles.Vehicle;

/**
 * State shared by all cabins at one stop facility: when each waiting person was first seen (§5.4, no look-ahead),
 * who is currently being served by some cabin, which cabins are boarding, the latest virtual boarding start
 * (§5.5), and the last observed waiting list (§5.7, K13). Not thread-safe; used from the
 * single-threaded QSim.
 *
 * <p>With a waiting area limit of <i>C</i> persons (§10.1), the state also keeps each waiting person's place in the
 * day's queue order of the facility and the virtual boarding start of every place. Person <i>j</i> is inside from
 * {@code inside(j) = max(firstSeen(j), boardingStart(j - C))} and can start boarding from {@link #eligibleFrom}. Places
 * are given in the order of the facility's waiting list when a person is first observed in it.
 */
public final class CablecarStationState {

	private final Map<Id<Person>, Double> firstSeen = new HashMap<>();
	/** Persons the waiting area holds; empty for no limit, as in v1. */
	private OptionalInt waitingAreaCapacity = OptionalInt.empty();
	private double walkInSeconds = RouteStop.DEFAULT_WALK_IN_SECONDS;
	private boolean waitingAreaConfigured;
	/** The place in the day's queue order of every waiting person, while there is a limit (§10.1). */
	private final Map<Id<Person>, Integer> places = new HashMap<>();
	/** The virtual boarding start of each place, NaN while the person of the place has not started. */
	private final List<Double> boardingStartByPlace = new ArrayList<>();
	private final Map<Id<Person>, Id<Vehicle>> inService = new HashMap<>();
	private final Set<BoardingCabin> boardingCabins = new LinkedHashSet<>();
	/** The facility's waiting list at the last observation, for the queue pressure of the sharing rule (§5.7). */
	private final List<Id<Person>> waitingList = new ArrayList<>();
	private double lastBoardingStart = Double.NEGATIVE_INFINITY;

	/** Records {@code now} for every candidate not seen before; keeps earlier times. */
	public void observe(List<PassengerRef> candidates, double now) {
		for (PassengerRef c : candidates) {
			firstSeen.putIfAbsent(c.personId(), now);
		}
	}

	/**
	 * Sets the waiting area of the facility (§10.1). Every visit of the facility passes the values of its stop; they
	 * must not change. Without a call the area is unlimited.
	 */
	public void configureWaitingArea(OptionalInt capacity, double walkInSeconds) {
		if (waitingAreaConfigured) {
			if (!capacity.equals(waitingAreaCapacity) || Double.compare(walkInSeconds, this.walkInSeconds) != 0) {
				throw new IllegalStateException("waiting area " + capacity + ", walk-in " + walkInSeconds
						+ " s differs from the configured " + waitingAreaCapacity + ", walk-in " + this.walkInSeconds + " s");
			}
			return;
		}
		if (!firstSeen.isEmpty()) {
			throw new IllegalStateException("the waiting area must be configured before the first observation");
		}
		if (capacity.isPresent() && capacity.getAsInt() < 1) {
			throw new IllegalArgumentException("waiting area capacity must be at least 1, but is " + capacity.getAsInt());
		}
		this.waitingAreaCapacity = capacity;
		this.walkInSeconds = walkInSeconds;
		this.waitingAreaConfigured = true;
	}

	/**
	 * Records {@code now} as first-seen time for everyone in the facility's waiting list not seen before, and keeps
	 * the list for {@link #waitingSeenBy(double)} (§5.7). With a waiting area limit, every person new in the list gets
	 * the next place in the day's queue order (§10.1).
	 */
	public void observeWaitingList(List<PassengerRef> waiting, double now) {
		waitingList.clear();
		for (PassengerRef p : waiting) {
			firstSeen.putIfAbsent(p.personId(), now);
			waitingList.add(p.personId());
			if (waitingAreaCapacity.isPresent() && !places.containsKey(p.personId())) {
				places.put(p.personId(), boardingStartByPlace.size());
				boardingStartByPlace.add(Double.NaN);
			}
		}
	}

	/** People in the kept waiting list who are not in service and were first seen at or before {@code virtualTime}. */
	public int waitingSeenBy(double virtualTime) {
		int n = 0;
		for (Id<Person> p : waitingList) {
			if (!inService.containsKey(p) && firstSeen.get(p) <= virtualTime) {
				n++;
			}
		}
		return n;
	}

	/**
	 * The distinct first-seen times above {@code virtualTime} of the people in the kept waiting list who are not in
	 * service, in increasing order: the times at which the queue pressure can rise (§5.7).
	 */
	List<Double> firstSeenTimesAbove(double virtualTime) {
		TreeSet<Double> times = new TreeSet<>();
		for (Id<Person> p : waitingList) {
			double t = firstSeen.get(p);
			if (!inService.containsKey(p) && t > virtualTime) {
				times.add(t);
			}
		}
		return List.copyOf(times);
	}

	public double firstSeen(Id<Person> person) {
		Double t = firstSeen.get(person);
		if (t == null) {
			throw new IllegalStateException("person " + person + " has not been seen at this stop");
		}
		return t;
	}

	/**
	 * The virtual time from which the person is inside the waiting area (§10.1): the first-seen time without a limit
	 * or among the first <i>C</i> places, else {@code max(firstSeen(j), boardingStart(j - C))}.
	 *
	 * @throws IllegalStateException if the person of place {@code j - C} has not started boarding; the queue head never
	 *         is in that state, because boardings start in queue order
	 */
	double insideFrom(PassengerRef p) {
		double seen = firstSeen(p.personId());
		if (waitingAreaCapacity.isEmpty()) {
			return seen;
		}
		int ahead = place(p) - waitingAreaCapacity.getAsInt();
		if (ahead < 0) {
			return seen;
		}
		double freed = boardingStartByPlace.get(ahead);
		if (Double.isNaN(freed)) {
			throw new IllegalStateException("person " + p.personId() + " still waits outside the waiting area: the person "
					+ waitingAreaCapacity.getAsInt() + " places ahead has not started boarding");
		}
		return Math.max(seen, freed);
	}

	/**
	 * The earliest virtual boarding start the waiting area allows (§10.1): {@code inside(j) + walkInSeconds} if the
	 * person took a freed place after being first seen, else the first-seen time. Without a limit, the first-seen time.
	 */
	public double eligibleFrom(PassengerRef p) {
		double seen = firstSeen(p.personId());
		double inside = insideFrom(p);
		return inside > seen ? inside + walkInSeconds : seen;
	}

	private int place(PassengerRef p) {
		Integer place = places.get(p.personId());
		if (place == null) {
			throw new IllegalStateException("person " + p.personId() + " has no place in the queue of this stop");
		}
		return place;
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

	/**
	 * The person has boarded: forgets the service, the first-seen time and the entry in the kept waiting list, so a
	 * later visit starts afresh and the queue pressure does not count the person as waiting any more (§5.7).
	 */
	void release(Id<Person> person) {
		inService.remove(person);
		firstSeen.remove(person);
		waitingList.remove(person);
		places.remove(person);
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
	 * service fits by the close, the one where the head can start first ({@link BoardingCabin#earliestStart}). Ties
	 * go to the cabin that closes first, then to the smaller vehicle id. Empty if the head fits nowhere.
	 *
	 * <p>A station is built so that a full cabin can board, so the doors of overlapping cabins work side by side. The
	 * head must therefore not wait for the cabin that closes first while that cabin's door is busy and the door of
	 * the next cabin is free.
	 */
	Optional<BoardingCabin> chooseCabin(PassengerRef head, double duration) {
		return boardingCabins.stream()
				.filter(BoardingCabin::hasFreeSeat)
				.filter(c -> c.earliestStart(head) + duration <= c.boardingClose() + CablecarStopService.END_TOLERANCE)
				.min(Comparator.comparingDouble((BoardingCabin c) -> c.earliestStart(head))
						.thenComparingDouble(BoardingCabin::boardingClose)
						.thenComparing(BoardingCabin::vehicleId));
	}

	/** The latest virtual boarding start at this stop; negative infinity before the first boarding. */
	public double lastBoardingStart() {
		return lastBoardingStart;
	}

	/**
	 * Boardings start in queue order across cabins (plan decision 4), so the start never goes back. With a waiting
	 * area limit, the start is also kept for the person's place: it frees a place for the person <i>C</i> places behind
	 * (§10.1).
	 */
	void recordBoardingStart(PassengerRef p, double virtualStart) {
		if (virtualStart < lastBoardingStart) {
			throw new IllegalStateException("boarding start " + virtualStart + " before the previous boarding start "
					+ lastBoardingStart);
		}
		lastBoardingStart = virtualStart;
		if (waitingAreaCapacity.isPresent()) {
			boardingStartByPlace.set(place(p), virtualStart);
		}
	}
}
