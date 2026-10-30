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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.SplittableRandom;

import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.service.ServiceKey;
import org.matsim.contrib.cablecar.service.ServiceProcess;

/**
 * K6 (a): random stations, run through {@link CablecarStopService} and {@link CablecarStationState} with the fake
 * engine, keep the invariants of the stop service (§5.2–§5.5).
 */
class StopServiceInvariantTest {

	private static final int SCENARIOS = 2_000;

	enum Kind {
		/** Boarding only. */
		FIRST,
		/** Alighting, then boarding; through passengers stay on board. */
		MIDDLE,
		/** Alighting only. */
		LAST
	}

	/** A triangular service-time profile in seconds. */
	record Triangular(double min, double mode, double max) {

		static Triangular random(SplittableRandom r, double minFrom, double minTo, double spreadTo) {
			double min = r.nextDouble(minFrom, minTo);
			double max = min + r.nextDouble(0.05, spreadTo);
			return new Triangular(min, r.nextDouble(min, max), max);
		}

		/** The quantile at {@code u} in [0, 1). */
		double sample(double u) {
			double f = (mode - min) / (max - min);
			return u < f ? min + Math.sqrt(u * (max - min) * (mode - min))
					: max - Math.sqrt((1 - u) * (max - min) * (max - mode));
		}
	}

	/**
	 * A random station: cabins every {@code headway} seconds from {@code firstArrival} on, windows by the full-cabin
	 * rule (a full cabin can board and everyone can get off, §7.2) plus {@code slack} on the boarding window,
	 * triangular profiles, and Poisson arrivals at the stop. Every draw follows from {@code seed}; a service duration
	 * depends only on the seed and the service key, so every run of the scenario draws the same durations. A third of
	 * the scenarios have no waiting area limit; the others hold 1 to twice the cabin capacity, with a walk-in of 0 to
	 * 15 s (§10.1).
	 */
	record Scenario(long seed, Kind kind, int capacity, int headway, int firstArrival, int slack, Triangular boarding,
			Triangular alighting, List<Integer> through, List<Integer> alightingHere, List<Double> arrivals,
			OptionalInt waitingArea, double walkIn) {

		static Scenario random(long seed) {
			SplittableRandom r = new SplittableRandom(seed);
			Kind kind = Kind.values()[r.nextInt(Kind.values().length)];
			int capacity = r.nextInt(1, 36);
			int headway = r.nextInt(4, 31);
			int firstArrival = r.nextInt(0, headway + 1);
			int slack = r.nextInt(0, 11);
			Triangular boarding = Triangular.random(r, 0.5, 1.5, 2.0);
			Triangular alighting = Triangular.random(r, 0.3, 1.0, 1.0);
			int cabins = r.nextInt(2, 11);
			List<Integer> through = new ArrayList<>();
			List<Integer> alightingHere = new ArrayList<>();
			for (int k = 0; k < cabins; k++) {
				int onBoard = kind == Kind.FIRST ? 0 : r.nextInt(0, capacity + 1);
				int alight = kind == Kind.LAST ? onBoard : r.nextInt(0, onBoard + 1);
				through.add(onBoard - alight);
				alightingHere.add(alight);
			}
			// a load rho of 0.2 to 1.6 against the nominal capacity of one cabin per headway
			double perSecond = r.nextDouble(0.2, 1.6) * capacity / headway;
			double horizon = firstArrival + (double) cabins * headway;
			List<Double> arrivals = new ArrayList<>();
			for (double t = exponential(r, perSecond); t < horizon; t += exponential(r, perSecond)) {
				arrivals.add(t);
			}
			// drawn last, so the scenarios without a limit are those of before
			OptionalInt waitingArea = r.nextInt(3) == 0 ? OptionalInt.empty()
					: OptionalInt.of(r.nextInt(1, 2 * capacity + 1));
			double walkIn = r.nextDouble(0, 15);
			return new Scenario(seed, kind, capacity, headway, firstArrival, slack, boarding, alighting,
					List.copyOf(through), List.copyOf(alightingHere), List.copyOf(arrivals), waitingArea, walkIn);
		}

		private static double exponential(SplittableRandom r, double rate) {
			return -Math.log(1 - r.nextDouble()) / rate;
		}

		int cabins() {
			return through.size();
		}

		static String vehicle(int k) {
			return String.format("c%02d", k);
		}

		VisitWindows windows(int k) {
			double arrival = firstArrival + (double) k * headway;
			double alightingClose = kind == Kind.FIRST ? arrival : arrival + Math.ceil(capacity * alighting.max());
			if (kind == Kind.LAST) {
				return new VisitWindows(arrival, alightingClose, alightingClose, alightingClose, false);
			}
			double boardingClose = alightingClose + Math.ceil(capacity * boarding.max()) + slack;
			return new VisitWindows(arrival, alightingClose, alightingClose, boardingClose, true);
		}

		/** The duration of a service: a draw from the process's profile that depends only on the seed and the key. */
		double duration(ServiceKey key) {
			long h = seed * 31 + key.personId().toString().hashCode() * 7L + key.process().ordinal();
			double u = new SplittableRandom(h).nextDouble();
			return (key.process() == ServiceProcess.BOARDING ? boarding : alighting).sample(u);
		}

		/** The last second the fake engine has to call: every visit has closed by then. */
		int lastSecond() {
			return (int) Math.ceil(windows(cabins() - 1).departure()) + 1;
		}

		/** A fresh fake engine with the scenario's cabins and arrivals; the queue is p1, p2, … in arrival order. */
		FakeStopEngine engine() {
			FakeStopEngine e = FakeStopEngine.at("S", capacity, (key, model) -> duration(key))
					.withWaitingArea(waitingArea, walkIn);
			for (int k = 0; k < cabins(); k++) {
				e.cabin(vehicle(k), windows(k), through.get(k), alightingHere.get(k));
			}
			for (double t : arrivals) {
				e.waiting(1, t);
			}
			return e;
		}
	}

	/**
	 * Invariants (1) to (4) of K6, each under two random call orders of the cabins within every second, and (6), the
	 * eligibility rule of the waiting area limit (§10.1).
	 *
	 * <p>Invariant (5), "two call orders within the same second give identical service records", does not hold and is
	 * not asserted (task-6-report.md, "Invariant (5) fails"). It fails in 98 of the 2,000 scenarios, for example
	 * scenario 1343 (seed 5711534516387395678: FIRST, capacity 20, headway 4). The smallest case found: capacity 3,
	 * p1 to p4 waiting at 0, every boarding 0.6 s, cabin X boarding 0 to 2 and cabin Y 1 to 6. Called in vehicle-id
	 * order, X boards p1, p2 and Y boards p3 (1.0) and p4 (1.6); called in reverse order, X boards p1, p2 and p4 (1.2)
	 * and Y boards p3. In its closing call at 2, X completes p2 but its candidate list, cut to its free seats at the
	 * start of the call, still holds p2 and p3 and not p4; whether p4 goes to X then depends on whether Y was called
	 * before X in that second. {@code ParallelBoardingTest.aClosingCabinCanMissTheHeadDependingOnTheCallOrder} pins
	 * this case.
	 */
	@Test
	void randomStationsKeepTheInvariants() {
		SplittableRandom seeds = new SplittableRandom(20261029);
		List<String> failures = new ArrayList<>();
		int boardings = 0;
		int parallel = 0;
		int walkIns = 0;
		for (int i = 0; i < SCENARIOS; i++) {
			Scenario s = Scenario.random(seeds.nextLong());
			for (long orderSeed : new long[] { s.seed() ^ 0x5DEECE66DL, s.seed() ^ 0xB5AD4ECEDA1CE2A9L }) {
				try {
					FakeStopEngine e = s.engine();
					e.run(0, s.lastSecond(), new SplittableRandom(orderSeed));
					checkInvariants(s, e);
					boardings += e.boardingRecords().size();
					parallel += overlappingBoardings(e.boardingRecords());
					walkIns += e.walkIns().size();
				} catch (AssertionError | RuntimeException ex) {
					failures.add("scenario " + i + " (seed " + s.seed() + ", call order " + orderSeed + "): "
							+ ex.getMessage());
				}
			}
		}
		assertThat(failures).as("failing scenarios").isEmpty();
		// guards against a vacuous run: the scenarios board many people, and cabins do board side by side
		assertThat(boardings).isGreaterThan(SCENARIOS * 10);
		assertThat(parallel).isGreaterThan(SCENARIOS);
		assertThat(walkIns).isGreaterThan(SCENARIOS);
	}

	private static void checkInvariants(Scenario s, FakeStopEngine e) {
		for (int k = 0; k < s.cabins(); k++) {
			assertThat(e.summary(Scenario.vehicle(k))).as("visit of %s closed", Scenario.vehicle(k)).isNotNull();
		}

		// (1) virtual boarding starts are non-decreasing in queue order across cabins
		List<ServiceRecord> inQueueOrder = e.boardingRecords().stream()
				.sorted(Comparator.comparingInt(r -> queuePosition(r.passenger()))).toList();
		for (int j = 1; j < inQueueOrder.size(); j++) {
			assertThat(inQueueOrder.get(j).virtualStart()).as("(1) start of %s after %s",
					inQueueOrder.get(j).passenger().personId(), inQueueOrder.get(j - 1).passenger().personId())
					.isGreaterThanOrEqualTo(inQueueOrder.get(j - 1).virtualStart());
		}

		// (2) occupancy <= capacity after every completion
		assertThat(e.occupanciesAfterCompletions()).as("(2) occupancy").allMatch(n -> n <= s.capacity());

		// (3) nobody boards twice, and nobody alights anywhere but at the exit
		assertThat(e.boardingRecords()).extracting(r -> r.passenger().personId())
				.as("(3) boardings").doesNotHaveDuplicates();
		List<String> allBoarded = new ArrayList<>();
		for (int k = 0; k < s.cabins(); k++) {
			allBoarded.addAll(e.boardedBy(Scenario.vehicle(k)));
		}
		assertThat(allBoarded).as("(3) boarded").doesNotHaveDuplicates();
		int alightings = 0;
		for (int k = 0; k < s.cabins(); k++) {
			String v = Scenario.vehicle(k);
			List<String> alightedHere = e.records().stream()
					.filter(r -> r.process() == ServiceProcess.ALIGHTING && r.vehicleId().toString().equals(v))
					.map(r -> r.passenger().personId().toString()).toList();
			assertThat(alightedHere).as("(3) alightings from %s", v).doesNotHaveDuplicates()
					.hasSize(s.alightingHere().get(k)).allMatch(p -> p.startsWith(v + "_a"));
			assertThat(e.onBoardIds(v)).as("(3) on board of %s", v).noneMatch(p -> p.startsWith(v + "_a"))
					.filteredOn(p -> p.startsWith(v + "_t")).hasSize(s.through().get(k));
			alightings += alightedHere.size();
		}
		assertThat(e.records()).filteredOn(r -> r.process() == ServiceProcess.ALIGHTING).as("(3) alightings")
				.hasSize(alightings);
		assertThat(e.alighted()).as("(3) alightings completed").isEqualTo(alightings);

		// (4) every service starts >= its window's open and ends <= its close + END_TOLERANCE
		for (ServiceRecord r : e.records()) {
			VisitWindows w = s.windows(Integer.parseInt(r.vehicleId().toString().substring(1)));
			boolean boarding = r.process() == ServiceProcess.BOARDING;
			double open = boarding ? w.boardingOpen() : w.arrival();
			double close = boarding ? w.boardingClose() : w.alightingClose();
			assertThat(r.virtualStart()).as("(4) start of %s", r).isGreaterThanOrEqualTo(open);
			assertThat(r.virtualEnd()).as("(4) end of %s", r)
					.isLessThanOrEqualTo(close + CablecarStopService.END_TOLERANCE);
		}

		// (6) with a waiting area of C persons, person j is inside from max(firstSeen(j), start(j - C)) and starts no
		// earlier than 10.1's eligibility; a walk-in is reported exactly for those inside after their first-seen time,
		// with outsideSince = firstSeen(j) and virtualTime = inside(j)
		if (s.waitingArea().isPresent()) {
			int c = s.waitingArea().getAsInt();
			Map<Integer, Double> startByPosition = new HashMap<>();
			for (ServiceRecord r : e.boardingRecords()) {
				startByPosition.put(queuePosition(r.passenger()), r.virtualStart());
			}
			Map<String, List<Double>> expectedWalkIns = new HashMap<>();
			for (ServiceRecord r : e.boardingRecords()) {
				int j = queuePosition(r.passenger());
				double firstSeen = e.firstSeenAtBoardingStart().get(r.passenger().personId().toString());
				double inside = firstSeen;
				if (j - c >= 1) {
					assertThat(startByPosition).as("(6) p%d boarded before p%d", j - c, j).containsKey(j - c);
					inside = Math.max(firstSeen, startByPosition.get(j - c));
				}
				double eligible = inside > firstSeen ? inside + s.walkIn() : firstSeen;
				if (inside > firstSeen) {
					expectedWalkIns.put(r.passenger().personId().toString(), List.of(firstSeen, inside));
				}
				assertThat(r.virtualStart()).as("(6) start of %s", r).isGreaterThanOrEqualTo(eligible);
			}
			assertThat(e.walkInTimes()).as("(6) walk-ins").isEqualTo(expectedWalkIns);
			assertThat(e.walkIns()).as("(6) one walk-in per person").hasSameSizeAs(expectedWalkIns.keySet());
		} else {
			assertThat(e.walkIns()).as("(6) no walk-ins without a limit").isEmpty();
		}
	}

	/** The person's place in the queue: p1, p2, … join in this order. */
	private static int queuePosition(PassengerRef p) {
		return Integer.parseInt(p.personId().toString().substring(1));
	}

	/** Boardings whose service overlaps a boarding service of another cabin. */
	private static int overlappingBoardings(List<ServiceRecord> boardings) {
		Set<ServiceRecord> overlapping = new HashSet<>();
		for (ServiceRecord x : boardings) {
			for (ServiceRecord y : boardings) {
				if (!x.vehicleId().equals(y.vehicleId()) && x.virtualStart() < y.virtualEnd()
						&& y.virtualStart() < x.virtualEnd()) {
					overlapping.add(x);
				}
			}
		}
		return overlapping.size();
	}
}
