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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.SplittableRandom;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.service.ServiceTimeRegistry;
import org.matsim.contrib.cablecar.config.StochasticSharing;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.vehicles.Vehicle;

/**
 * Stands in for the SBB engine at one stop facility. Every second it calls the stop service of each cabin that has
 * arrived and not yet departed, building {@code leaving} and {@code candidates} the way SBB does (§4). Persons on
 * board are named {@code <vehicle>_t<i>} (through) and {@code <vehicle>_a<i>} (alighting here); waiting persons
 * {@code p1 … pn}. Companions (§11.2) take seats in the cabin's list like persons; as in SBB, the engine counts only
 * the real passengers, for the candidate list and for {@link StopServicePort#onBoard()}.
 */
final class FakeStopEngine {

	enum CallOrder {
		BY_VEHICLE_ID, REVERSE
	}

	private record Joiner(PassengerRef passenger, double visibleFrom) {
	}

	private final class Cabin {
		final String id;
		final VisitWindows windows;
		final List<PassengerRef> onBoard = new ArrayList<>();
		final List<PassengerRef> alightingHere = new ArrayList<>();
		final List<String> boarded = new ArrayList<>();
		final CablecarStopService service;
		boolean departed;

		Cabin(String id, VisitWindows windows) {
			this.id = id;
			this.windows = windows;
			this.service = new CablecarStopService(Id.create(id, Vehicle.class), stationId, capacity, windows, null, null,
					rule, station, registry, new Port(this), stochasticSharing, sharingSeed);
		}
	}

	private final class Port implements StopServicePort {
		private final Cabin cabin;

		Port(Cabin cabin) {
			this.cabin = cabin;
		}

		@Override
		public boolean completeAlighting(PassengerRef p, double now) {
			if (!cabin.alightingHere.contains(p) || !cabin.onBoard.contains(p)) {
				return false;
			}
			cabin.alightingHere.remove(p);
			cabin.onBoard.remove(p);
			alighted++;
			occupanciesAfterCompletions.add(cabin.onBoard.size());
			return true;
		}

		@Override
		public boolean completeBoarding(PassengerRef p, double now) {
			if (!p.isCompanion() && !waiting.contains(p) || cabin.onBoard.size() >= capacity) {
				return false;
			}
			waiting.remove(p);
			cabin.onBoard.add(p);
			cabin.boarded.add(p.id().toString());
			boardingCallbackTimes.put(p.id().toString(), now);
			occupanciesAfterCompletions.add(cabin.onBoard.size());
			return true;
		}

		@Override
		public int onBoard() {
			return (int) cabin.onBoard.stream().filter(p -> !p.isCompanion()).count();
		}

		@Override
		public int companionsOnBoard() {
			return cabin.onBoard.size() - onBoard();
		}

		@Override
		public List<PassengerRef> companionsLeaving() {
			return cabin.alightingHere.stream().filter(PassengerRef::isCompanion).toList();
		}

		@Override
		public void companionsJoined(PassengerRef agent, int count, int position) {
			companionsJoined.add(agent.personId() + ": " + count + " at " + position);
		}

		@Override
		public int waitingAtStop() {
			return waiting.size();
		}

		@Override
		public List<PassengerRef> waitingList() {
			return List.copyOf(waiting);
		}

		@Override
		public void serviceStarted(ServiceRecord record) {
			records.add(record);
			if (record.process() == ServiceProcess.BOARDING) {
				PassengerRef person = record.passenger();
				firstSeenAtBoardingStart.put(person.id().toString(), station.firstSeen(person));
			}
		}

		@Override
		public void walkedIn(PassengerRef p, double outsideSince, double virtualTime) {
			walkIns.add(p.id() + "@" + cabin.id + ": outside " + outsideSince + " to " + virtualTime);
			walkInTimes.put(p.id().toString(), List.of(outsideSince, virtualTime));
		}

		@Override
		public void durationAssigned(PassengerRef p, ServiceProcess process, double duration) {
			durationAssigned.add(p.id() + "@" + cabin.id + "=" + duration);
		}

		@Override
		public void visitClosed(VisitSummary summary) {
			summaries.put(cabin.id, summary);
		}
	}

	private final String stationId;
	private final int capacity;
	private final ServiceTimeRegistry registry;
	private final CablecarStationState station = new CablecarStationState();
	private final Map<String, Cabin> cabins = new LinkedHashMap<>();
	private final List<Joiner> joiners = new ArrayList<>();
	private final Map<String, Integer> leavers = new HashMap<>();
	private final List<PassengerRef> waiting = new ArrayList<>();
	private final List<ServiceRecord> records = new ArrayList<>();
	private final Map<String, Double> boardingCallbackTimes = new HashMap<>();
	private final List<String> durationAssigned = new ArrayList<>();
	private final Map<String, VisitSummary> summaries = new HashMap<>();
	private final Map<String, Integer> closeSeconds = new HashMap<>();
	private final List<Integer> occupanciesAfterCompletions = new ArrayList<>();
	private final List<String> walkIns = new ArrayList<>();
	private final Map<String, List<Double>> walkInTimes = new HashMap<>();
	private final Map<String, Double> firstSeenAtBoardingStart = new HashMap<>();
	private final List<String> companionsJoined = new ArrayList<>();
	private SharingRule rule;
	private StochasticSharing stochasticSharing;
	private long sharingSeed;
	private int nextWaiting = 1;
	private int alighted;

	private FakeStopEngine(String stationId, int capacity, ServiceDurationSource durations) {
		this.stationId = stationId;
		this.capacity = capacity;
		this.registry = new ServiceTimeRegistry(durations);
	}

	static FakeStopEngine at(String stationId, int capacity, ServiceDurationSource durations) {
		return new FakeStopEngine(stationId, capacity, durations);
	}

	/** Every cabin of the fixture gets the rule; the port's waiting list is the fixture's. Call before adding cabins. */
	FakeStopEngine withRule(SharingRule rule) {
		if (!cabins.isEmpty()) {
			throw new IllegalStateException("set the sharing rule before adding cabins");
		}
		this.rule = rule;
		return this;
	}

	FakeStopEngine withStochasticSharing(StochasticSharing settings, long seed) {
		this.stochasticSharing = settings;
		this.sharingSeed = seed;
		return this;
	}

	/** Limits the waiting area of the station (§10.1). Without this call the area is unlimited, as in v1. */
	FakeStopEngine withWaitingArea(OptionalInt capacity, double walkInSeconds) {
		station.configureWaitingArea(capacity, walkInSeconds);
		return this;
	}

	/** Sets the sample size of the station (§11.2): every agent then brings keyed companions. Default 1, none. */
	FakeStopEngine withSampleSize(double sampleSize, long seed) {
		station.configureCompanions(sampleSize, seed, stationId);
		return this;
	}

	FakeStopEngine cabin(String vehicleId, VisitWindows windows, int throughOnBoard, int alightingOnBoard) {
		return cabin(vehicleId, windows, throughOnBoard, alightingOnBoard, 0);
	}

	/**
	 * A cabin whose every alighting passenger {@code <vehicle>_a<i>} brings {@code companionsPerAlighting} companions
	 * {@code <vehicle>_a<i>#c<k>}, who alight here too (§11.2).
	 */
	FakeStopEngine cabin(String vehicleId, VisitWindows windows, int throughOnBoard, int alightingOnBoard,
			int companionsPerAlighting) {
		Cabin c = new Cabin(vehicleId, windows);
		for (int i = 1; i <= throughOnBoard; i++) {
			c.onBoard.add(passenger(vehicleId + "_t" + i));
		}
		for (int i = 1; i <= alightingOnBoard; i++) {
			PassengerRef p = passenger(vehicleId + "_a" + i);
			c.onBoard.add(p);
			c.alightingHere.add(p);
			for (int k = 1; k <= companionsPerAlighting; k++) {
				PassengerRef companion = new PassengerRef(p.personId(), p.legIndex(), k);
				c.onBoard.add(companion);
				c.alightingHere.add(companion);
			}
		}
		if (c.onBoard.size() > capacity) {
			throw new IllegalArgumentException(c.onBoard.size() + " on board of " + vehicleId + " exceed " + capacity);
		}
		cabins.put(vehicleId, c);
		return this;
	}

	/** Adds p1 … pn (numbering continues across calls) in FIFO order, visible from {@code joinTime} on. */
	FakeStopEngine waiting(int count, double joinTime) {
		for (int i = 0; i < count; i++) {
			joiners.add(new Joiner(passenger("p" + nextWaiting++), joinTime));
		}
		return this;
	}

	/** The agent joins the queue again on its leg {@code legIndex}, visible from {@code joinTime} on (§11.2). */
	FakeStopEngine rejoins(String personId, int legIndex, double joinTime) {
		joiners.add(new Joiner(PassengerRef.agent(Id.create(personId, Person.class), legIndex), joinTime));
		return this;
	}

	/** The person joins the queue after all calls of {@code second}, so the first call that sees them is the next one. */
	FakeStopEngine joinAfterCalls(String personId, int second) {
		joiners.add(new Joiner(passenger(personId), second + 1));
		return this;
	}

	/** The waiting person leaves the station without boarding: from {@code second} on, the person is not in the list. */
	FakeStopEngine leavesAt(String personId, int second) {
		leavers.put(personId, second);
		return this;
	}

	void run(int fromSecond, int toSecond, CallOrder order) {
		Comparator<Cabin> byId = Comparator.comparing(c -> c.id);
		List<Cabin> ordered = new ArrayList<>(cabins.values());
		ordered.sort(order == CallOrder.BY_VEHICLE_ID ? byId : byId.reversed());
		for (int t = fromSecond; t <= toSecond; t++) {
			admitJoiners(t);
			for (Cabin c : ordered) {
				call(c, t);
			}
		}
	}

	/** Like {@link #run(int, int, CallOrder)}, but the cabins are called in a new random order in every second. */
	void run(int fromSecond, int toSecond, SplittableRandom order) {
		List<Cabin> ordered = new ArrayList<>(cabins.values());
		for (int t = fromSecond; t <= toSecond; t++) {
			admitJoiners(t);
			for (int i = ordered.size() - 1; i > 0; i--) {
				int j = order.nextInt(i + 1);
				ordered.set(i, ordered.set(j, ordered.get(i)));
			}
			for (Cabin c : ordered) {
				call(c, t);
			}
		}
	}

	/** One call of the cabin's stop service at {@code second}, whether or not the cabin has arrived or departed. */
	double handle(String vehicleId, int second) {
		Cabin c = cabins.get(vehicleId);
		admitJoiners(second);
		return c.service.handle(second, leaving(c), candidates(c));
	}

	private void call(Cabin c, int t) {
		if (c.departed || t < c.windows.arrival()) {
			return;
		}
		if (c.service.handle(t, leaving(c), candidates(c)) == 0.0) {
			c.departed = true;
			closeSeconds.put(c.id, t);
		}
	}

	/** The engine's leaving list: the real passengers alighting here; the port hands over the companions. */
	private static List<PassengerRef> leaving(Cabin c) {
		return c.alightingHere.stream().filter(p -> !p.isCompanion()).toList();
	}

	/**
	 * The engine's candidate list: as many of the waiting as the cabin has seats once everyone leaving is out, counting
	 * only real passengers, as SBB does (§11.2).
	 */
	private List<PassengerRef> candidates(Cabin c) {
		int free = Math.max(0, capacity - real(c.onBoard) + real(c.alightingHere));
		return List.copyOf(waiting.subList(0, Math.min(free, waiting.size())));
	}

	private static int real(List<PassengerRef> passengers) {
		return (int) passengers.stream().filter(p -> !p.isCompanion()).count();
	}

	private void admitJoiners(int t) {
		joiners.removeIf(j -> {
			if (j.visibleFrom() <= t) {
				waiting.add(j.passenger());
				return true;
			}
			return false;
		});
		waiting.removeIf(p -> leavers.getOrDefault(p.id().toString(), Integer.MAX_VALUE) <= t);
	}

	private static PassengerRef passenger(String id) {
		return PassengerRef.agent(Id.create(id, Person.class), 0);
	}

	/** Every group reported through a port: {@code <agent>: <companions> at <agent position>}. */
	List<String> companionsJoined() {
		return List.copyOf(companionsJoined);
	}

	List<ServiceRecord> records() {
		return List.copyOf(records);
	}

	List<ServiceRecord> boardingRecords() {
		return records.stream().filter(r -> r.process() == ServiceProcess.BOARDING).toList();
	}

	/** The last service started for the person. */
	ServiceRecord record(String personId) {
		for (int i = records.size() - 1; i >= 0; i--) {
			if (records.get(i).passenger().id().toString().equals(personId)) {
				return records.get(i);
			}
		}
		throw new IllegalArgumentException("no service record for " + personId);
	}

	List<String> boardedBy(String vehicleId) {
		return List.copyOf(cabins.get(vehicleId).boarded);
	}

	Map<String, Double> boardingCallbackTimes() {
		return Map.copyOf(boardingCallbackTimes);
	}

	/** Every walk-in reported through a port: {@code <person>@<cabin>: outside <since> to <virtual walk-in>}. */
	List<String> walkIns() {
		return List.copyOf(walkIns);
	}

	/** {@code outsideSince} and {@code virtualTime} of every walk-in, by person. */
	Map<String, List<Double>> walkInTimes() {
		return Map.copyOf(walkInTimes);
	}

	/** The first-seen time the station held for each person when the person's boarding started. */
	Map<String, Double> firstSeenAtBoardingStart() {
		return Map.copyOf(firstSeenAtBoardingStart);
	}

	List<String> durationAssigned() {
		return List.copyOf(durationAssigned);
	}

	VisitSummary summary(String vehicleId) {
		VisitSummary s = summaries.get(vehicleId);
		if (s == null) {
			throw new IllegalArgumentException("visit of " + vehicleId + " has not closed");
		}
		return s;
	}

	/** The second of the call in which the visit of the cabin closed. */
	int closeSecond(String vehicleId) {
		Integer t = closeSeconds.get(vehicleId);
		if (t == null) {
			throw new IllegalArgumentException("visit of " + vehicleId + " has not closed");
		}
		return t;
	}

	/** The first-seen time the station state holds for the person; throws if never seen. */
	double firstSeen(String personId) {
		return station.firstSeen(passenger(personId));
	}

	int stillWaiting() {
		return waiting.size();
	}

	int onBoard(String vehicleId) {
		return cabins.get(vehicleId).onBoard.size();
	}

	/** The persons in the cabin now, in the order they got on board. */
	List<String> onBoardIds(String vehicleId) {
		return cabins.get(vehicleId).onBoard.stream().map(p -> p.id().toString()).toList();
	}

	/** The cabin's occupancy after every completed alighting or boarding, over all cabins in completion order. */
	List<Integer> occupanciesAfterCompletions() {
		return List.copyOf(occupanciesAfterCompletions);
	}

	int alighted() {
		return alighted;
	}
}
