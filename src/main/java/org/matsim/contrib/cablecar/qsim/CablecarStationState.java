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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;

import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * State shared by all cabins at one stop facility: when each waiting person was first seen (§5.4, no look-ahead),
 * the queue of the facility, who is currently being served by some cabin, which cabins are boarding and the latest
 * virtual boarding start (§5.5). Not thread-safe; used from the single-threaded QSim.
 *
 * <p>The queue holds everyone who waits and has not completed boarding, in the day's queue order. It is built from the
 * facility's full waiting list (§5.7, K13), not from the engine's candidate list, which the engine cuts to a cabin's
 * free seats at the start of a call. A person joins it at the first observation in that list. At a sample size
 * <i>f</i> below 1 (§11.2), the agent joins with its keyed number of companions ({@link Companions}), all with the
 * agent's first-seen time, in the order companions 1 to <i>position</i>, the agent, the other companions. The queue
 * head is its first member not in service; the sharing rule's queue pressure counts the members who wait.
 *
 * <p>With a waiting area limit of <i>C</i> persons (§10.1), the state also keeps each member's place in the queue order
 * and the virtual boarding start of every place; companions take places like persons. Member <i>j</i> is inside from
 * {@code inside(j) = max(firstSeen(j), boardingStart(j - C))} and can start boarding from {@link #eligibleFrom}.
 *
 * <p>Members are keyed by {@link PassengerRef}: person, leg and companion index. An agent may come back to the station
 * on a later leg while companions of its earlier leg still wait there; each leg has its own group, so two companions
 * with the same id {@code <agentId>#c<k>} may wait at once, the earlier one ahead.
 */
public final class CablecarStationState {

	/** An agent who joined the queue with {@code count} companions at {@code position} of its group (§11.2). */
	public record CompanionGroup(PassengerRef agent, int count, int position) {
	}

	/** A group while any of its members waits, with the agent's exit stop, recorded at queue entry. */
	private static final class Group {
		private int waiting;
		private Id<TransitStopFacility> exit;

		Group(int waiting) {
			this.waiting = waiting;
		}
	}

	private final Map<PassengerRef, Double> firstSeen = new HashMap<>();
	/** Persons the waiting area holds; empty for no limit, as in v1. */
	private OptionalInt waitingAreaCapacity = OptionalInt.empty();
	private double walkInSeconds = RouteStop.DEFAULT_WALK_IN_SECONDS;
	private boolean waitingAreaConfigured;
	/** The place in the day's queue order of every waiting member, while there is a limit (§10.1). */
	private final Map<PassengerRef, Integer> places = new HashMap<>();
	/**
	 * The virtual boarding start of each place, or the time its member left the station without boarding; NaN while
	 * the member of the place waits.
	 */
	private final List<Double> boardingStartByPlace = new ArrayList<>();
	private final Map<PassengerRef, Id<Vehicle>> inService = new HashMap<>();
	private final Set<BoardingCabin> boardingCabins = new LinkedHashSet<>();
	/** Everyone who waits and has not completed boarding, in the day's queue order. */
	private final Set<PassengerRef> queue = new LinkedHashSet<>();
	/** The groups with companions, by the agent of the leg ({@link #groupKey}), while one of their members waits. */
	private final Map<PassengerRef, Group> groups = new HashMap<>();
	private double sampleSize = 1.0;
	private long seed;
	private String stationId;
	private boolean companionsConfigured;
	private double lastBoardingStart = Double.NEGATIVE_INFINITY;

	/** Records {@code now} for every candidate not seen before; keeps earlier times. */
	public void observe(List<PassengerRef> candidates, double now) {
		for (PassengerRef c : candidates) {
			firstSeen.putIfAbsent(c, now);
		}
	}

	/** The key of the member's group: the agent of the member's leg (§11.2). */
	private static PassengerRef groupKey(PassengerRef member) {
		return member.isCompanion() ? PassengerRef.agent(member.personId(), member.legIndex()) : member;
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
	 * Sets the sample size of the run and the keys of the companion draws (§11.2): the global seed and the station id.
	 * Every visit of the facility passes the same values. Without a call the sample size is 1: no companions.
	 */
	public void configureCompanions(double sampleSize, long seed, String stationId) {
		if (companionsConfigured) {
			if (Double.compare(sampleSize, this.sampleSize) != 0 || seed != this.seed
					|| !stationId.equals(this.stationId)) {
				throw new IllegalStateException("sample size " + sampleSize + ", seed " + seed + ", station " + stationId
						+ " differs from the configured " + this.sampleSize + ", " + this.seed + ", " + this.stationId);
			}
			return;
		}
		if (!firstSeen.isEmpty()) {
			throw new IllegalStateException("the companions must be configured before the first observation");
		}
		if (!CablecarConfigGroup.isValidSampleSize(sampleSize)) {
			throw new IllegalArgumentException("the sample size must lie in [" + CablecarConfigGroup.MIN_SAMPLE_SIZE + ", 1], but is "
					+ sampleSize);
		}
		this.sampleSize = sampleSize;
		this.seed = seed;
		this.stationId = stationId;
		this.companionsConfigured = true;
	}

	/**
	 * Observes the facility's full waiting list (K13): records {@code now} as first-seen time of everyone not seen
	 * before, and appends every agent new in the list to the queue, with its companions (§11.2) and, with a waiting
	 * area limit, the next places in the queue order (§10.1). An agent who left the list without starting to board
	 * leaves the queue with those of its companions who have not started either; their places free at {@code now}.
	 *
	 * @param waiting the agents in the list, in FIFO order; people in service may be missing
	 * @return the groups with at least one companion that joined in this observation
	 */
	public List<CompanionGroup> observeWaitingList(List<PassengerRef> waiting, double now) {
		List<CompanionGroup> joined = new ArrayList<>();
		Set<PassengerRef> present = new HashSet<>();
		for (PassengerRef p : waiting) {
			if (p.isCompanion()) {
				throw new IllegalArgumentException("the waiting list holds agents only, but holds " + p.id());
			}
			present.add(p);
			firstSeen.putIfAbsent(p, now);
			if (queue.contains(p)) {
				continue;
			}
			// a group of an earlier leg may still wait here; only the same leg cannot join twice
			if (groups.containsKey(p)) {
				throw new IllegalStateException("person " + p.personId() + " joins the queue of " + stationId
						+ " on leg " + p.legIndex() + " while companions of the leg's group still wait");
			}
			int count = companionsConfigured ? Companions.count(sampleSize, seed, p.personId(), p.legIndex(), stationId) : 0;
			if (count == 0) {
				enqueue(p);
				continue;
			}
			int position = Companions.agentPosition(count + 1, seed, p.personId(), p.legIndex(), stationId);
			List<PassengerRef> members = new ArrayList<>(count + 1);
			for (int k = 1; k <= count; k++) {
				members.add(new PassengerRef(p.personId(), p.legIndex(), k));
			}
			members.add(position, p);
			double seen = firstSeen.get(p);
			for (PassengerRef m : members) {
				firstSeen.putIfAbsent(m, seen);
				enqueue(m);
			}
			groups.put(p, new Group(count + 1));
			joined.add(new CompanionGroup(p, count, position));
		}
		List<PassengerRef> gone = queue.stream()
				.filter(m -> !m.isCompanion() && !present.contains(m) && !inService.containsKey(m)).toList();
		for (PassengerRef agent : gone) {
			leave(agent, now);
			Group group = groups.get(agent);
			if (group == null) {
				continue;
			}
			group.waiting--;
			List<PassengerRef> waitingCompanions = queue.stream()
					.filter(m -> m.isCompanion() && groupKey(m).equals(agent) && !inService.containsKey(m)).toList();
			waitingCompanions.forEach(m -> leave(m, now));
			group.waiting -= waitingCompanions.size();
			// companions in service keep the group, and so their exit, until release
			if (group.waiting == 0) {
				groups.remove(agent);
			}
		}
		return joined;
	}

	/**
	 * The member left the station without starting to board: forgets the queue entry, the first-seen time and the
	 * place. With a waiting area limit the place frees at {@code now}, as if the member had started boarding then, so
	 * the member <i>C</i> places behind is inside from {@code max(firstSeen, now)} (§10.1).
	 */
	private void leave(PassengerRef member, double now) {
		queue.remove(member);
		firstSeen.remove(member);
		Integer place = places.remove(member);
		if (place != null) {
			boardingStartByPlace.set(place, now);
		}
	}

	private void enqueue(PassengerRef member) {
		queue.add(member);
		if (waitingAreaCapacity.isPresent() && !places.containsKey(member)) {
			places.put(member, boardingStartByPlace.size());
			boardingStartByPlace.add(Double.NaN);
		}
	}

	/** The first member of the queue who is not in service, or null if nobody waits (§5.5, §11.2). */
	PassengerRef queueHead() {
		for (PassengerRef m : queue) {
			if (!inService.containsKey(m)) {
				return m;
			}
		}
		return null;
	}

	/** Whether the member is in the queue: it waits or is in service, and has not completed boarding. */
	boolean isQueued(PassengerRef p) {
		return queue.contains(p);
	}

	/** Companions in the queue, those in service included: the companions still at the station (§11.2). */
	public int waitingCompanions() {
		int n = 0;
		for (PassengerRef m : queue) {
			if (m.isCompanion()) {
				n++;
			}
		}
		return n;
	}

	/** Members of the queue who are not in service and were first seen at or before {@code virtualTime}. */
	public int waitingSeenBy(double virtualTime) {
		int n = 0;
		for (PassengerRef m : queue) {
			if (!inService.containsKey(m) && firstSeen.get(m) <= virtualTime) {
				n++;
			}
		}
		return n;
	}

	/**
	 * The distinct first-seen times above {@code virtualTime} of the members of the queue who are not in service, in
	 * increasing order: the times at which the queue pressure can rise (§5.7).
	 */
	List<Double> firstSeenTimesAbove(double virtualTime) {
		TreeSet<Double> times = new TreeSet<>();
		for (PassengerRef m : queue) {
			double t = firstSeen.get(m);
			if (!inService.containsKey(m) && t > virtualTime) {
				times.add(t);
			}
		}
		return List.copyOf(times);
	}

	/** The first-seen time of a member. */
	public double firstSeen(PassengerRef member) {
		Double t = firstSeen.get(member);
		if (t == null) {
			throw new IllegalStateException("person " + member.id() + " has not been seen at this stop");
		}
		return t;
	}

	/**
	 * Records the exit stop of the agent's group at queue entry (§11.2): the agent's destination stop, where its
	 * companions alight.
	 */
	void recordExit(PassengerRef agent, Id<TransitStopFacility> exit) {
		Group group = groups.get(agent);
		if (group == null) {
			throw new IllegalStateException("person " + agent.personId() + " has no companions at this stop on leg "
					+ agent.legIndex());
		}
		group.exit = exit;
	}

	/** The exit stop of the companion's group, recorded at queue entry. */
	Id<TransitStopFacility> exitOf(PassengerRef companion) {
		Group group = groups.get(groupKey(companion));
		if (group == null || group.exit == null) {
			throw new IllegalStateException("companion " + companion.id() + " has no recorded exit at this stop");
		}
		return group.exit;
	}

	/**
	 * The virtual time from which the member is inside the waiting area (§10.1): the first-seen time without a limit
	 * or among the first <i>C</i> places, else {@code max(firstSeen(j), boardingStart(j - C))}.
	 *
	 * @throws IllegalStateException if the member of place {@code j - C} has not started boarding; the queue head never
	 *         is in that state, because boardings start in queue order
	 */
	double insideFrom(PassengerRef p) {
		double seen = firstSeen(p);
		if (waitingAreaCapacity.isEmpty()) {
			return seen;
		}
		int ahead = place(p) - waitingAreaCapacity.getAsInt();
		if (ahead < 0) {
			return seen;
		}
		double freed = boardingStartByPlace.get(ahead);
		if (Double.isNaN(freed)) {
			throw new IllegalStateException("person " + p.id() + " still waits outside the waiting area: the person "
					+ waitingAreaCapacity.getAsInt() + " places ahead has not started boarding");
		}
		return Math.max(seen, freed);
	}

	/**
	 * The earliest virtual boarding start the waiting area allows (§10.1): {@code inside(j) + walkInSeconds} if the
	 * member took a freed place after being first seen, else the first-seen time. Without a limit, the first-seen time.
	 */
	public double eligibleFrom(PassengerRef p) {
		double seen = firstSeen(p);
		double inside = insideFrom(p);
		return inside > seen ? inside + walkInSeconds : seen;
	}

	private int place(PassengerRef p) {
		Integer place = places.get(p);
		if (place == null) {
			throw new IllegalStateException("person " + p.id() + " has no place in the queue of this stop");
		}
		return place;
	}

	/** Whether the member is being served by some cabin. */
	public boolean isInService(PassengerRef member) {
		return inService.containsKey(member);
	}

	void markInService(PassengerRef member, Id<Vehicle> vehicle) {
		Id<Vehicle> previous = inService.putIfAbsent(member, vehicle);
		if (previous != null) {
			throw new IllegalStateException("person " + member.id() + " is already in service on " + previous);
		}
	}

	/**
	 * The member has boarded: forgets the service, the first-seen time, the place and the queue entry, so a later visit
	 * starts afresh and the queue pressure does not count the member as waiting any more (§5.7). The group is
	 * forgotten with its last member.
	 */
	void release(PassengerRef p) {
		inService.remove(p);
		firstSeen.remove(p);
		queue.remove(p);
		places.remove(p);
		PassengerRef key = groupKey(p);
		Group group = groups.get(key);
		if (group != null && --group.waiting == 0) {
			groups.remove(key);
		}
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
				.filter(c -> c.earliestStart(head) + duration <= c.boardingClose() + CablecarSpecification.END_TOLERANCE)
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
	 * area limit, the start is also kept for the member's place: it frees a place for the member <i>C</i> places behind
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
