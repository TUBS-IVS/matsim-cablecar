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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.inject.Inject;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.events.ActivityEndEvent;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.api.core.v01.events.handler.ActivityEndEventHandler;
import org.matsim.api.core.v01.events.handler.ActivityStartEventHandler;
import org.matsim.api.core.v01.events.handler.PersonEntersVehicleEventHandler;
import org.matsim.api.core.v01.events.handler.TransitDriverStartsEventHandler;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService.Grade;
import org.matsim.contrib.cablecar.evaluation.StationMeasures;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEventHandler;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEventHandler;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.RouteTemplate;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.StopTemplate;
import org.matsim.core.api.experimental.events.AgentWaitingForPtEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.api.experimental.events.handler.AgentWaitingForPtEventHandler;
import org.matsim.core.api.experimental.events.handler.VehicleDepartsAtFacilityEventHandler;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * Turns the live event stream of one iteration into the {@link StationMeasures} of every cable car stop facility
 * (§7.1). It only observes. State is cleared by {@link #startIteration}, not by {@code reset}.
 *
 * <p>An episode opens at the {@link AgentWaitingForPtEvent} at a cable car facility (queue entry), takes the virtual
 * service times and the cabin from {@code SERVICE_STARTED} (boarding), counts as boarded at the
 * {@link PersonEntersVehicleEvent} and gets its departure at the cabin's {@link VehicleDepartsAtFacilityEvent} there.
 * The row then waits for the end of its trip: the next start of an activity that is not a stage activity. Only then
 * does the wait enter the statistics of its queue-entry minute.
 *
 * <p>Virtual times can lie before or after the event that reports them (a boarding can start virtually after the reporting call when alighting finished early); the analysis assumes they lie up to one boarding window before it. The change points of the
 * queue curve are therefore buffered per facility in time order and integrated only once they are older than the last
 * event time minus the longest boarding window and one second; {@link #finish} integrates the rest.
 */
public final class CablecarEventsAnalysis implements TransitDriverStartsEventHandler, AgentWaitingForPtEventHandler, CablecarPassengerServiceEventHandler,
		CablecarStopVisitClosedEventHandler, PersonEntersVehicleEventHandler, VehicleDepartsAtFacilityEventHandler,
		ActivityEndEventHandler, ActivityStartEventHandler {

	/** The measures of every cable car stop facility, in the order of the routes and their stops. */
	public record Result(List<StationMeasures> measures) {
	}

	/** Receives the passenger rows as they complete. */
	public interface PassengerRowSink {
		void accept(PassengerRow row);

		PassengerRowSink NONE = row -> {
		};
	}

	/**
	 * One completed or censored service at a cable car stop. Times are seconds; unknown times are {@code NaN}, an
	 * unknown vehicle or grade is {@code null}.
	 *
	 * @param waitTime service start minus queue entry; for {@link State#WAITING_AT_END} the minimum wait, end time minus
	 *            queue entry
	 * @param tripDuration start of the next activity minus the end of the previous one, stage activities ignored;
	 *            {@code NaN} if the trip was still open at the end
	 * @param los Flesser grade of the wait: for boarded passengers of trips under 60 min, and for censored people
	 *            (their wait so far)
	 */
	public record PassengerRow(String person, String station, String route, String stopFacility, String vehicle,
			double queueEntry, double serviceStart, double serviceEnd, double boarded, double cabinDeparture,
			double waitTime, double tripDuration, String los, State state) {

		public enum State {
			BOARDED, WAITING_AT_END, IN_SERVICE_AT_END
		}

		/** True if the person was still waiting or in service at the end, so that the wait is only a minimum (K8). */
		public boolean censored() {
			return state != State.BOARDED;
		}
	}

	private static final int GRADES = Grade.values().length;

	private final List<FacilityState> facilityOrder = new ArrayList<>();
	private final Map<Id<TransitStopFacility>, FacilityState> facilities = new HashMap<>();
	private final double horizon;

	/** Episodes waiting or in service, not yet in the cabin. */
	private final Map<Id<Person>, Episode> queued = new LinkedHashMap<>();
	/** Boarded episodes whose trip has not ended. */
	private final Map<Id<Person>, List<Episode>> openTrips = new LinkedHashMap<>();
	private final Map<Visit, List<Episode>> awaitingDeparture = new HashMap<>();
	/** End of each person's last activity that is not a stage activity. */
	private final Map<Id<Person>, Double> tripStarts = new HashMap<>();
	/** Transit drivers of this iteration; their own entering of the cabin is no boarding. */
	private final Set<Id<Person>> drivers = new HashSet<>();

	private PassengerRowSink sink = PassengerRowSink.NONE;
	private double lastEventTime = Double.NEGATIVE_INFINITY;
	private int lateEvents;
	private int unmatchedEvents;
	private final CablecarServiceIndex index;

	@Inject
	public CablecarEventsAnalysis(CablecarServiceIndex index) {
		this.index = index;
		this.horizon = index.maxBoardingWindow() + 1;
		for (RouteTemplate route : index.routes()) {
			for (StopTemplate stop : route.stops()) {
				FacilityState f = new FacilityState(stop, route.capacity());
				facilityOrder.add(f);
				facilities.put(stop.facilityId(), f);
			}
		}
	}

	/** Clears all state and sends the rows of this iteration to {@code sink}. */
	public void startIteration(int iteration, PassengerRowSink sink) {
		this.sink = sink;
		queued.clear();
		openTrips.clear();
		awaitingDeparture.clear();
		tripStarts.clear();
		drivers.clear();
		lastEventTime = Double.NEGATIVE_INFINITY;
		lateEvents = 0;
		unmatchedEvents = 0;
		facilityOrder.forEach(FacilityState::clear);
	}

	/** Time of the last event handled since {@link #startIteration}; negative infinity if there was none. */
	public double lastEventTime() {
		return lastEventTime;
	}

	/**
	 * Events since {@link #startIteration} whose time lies in a minute that is already closed, that is a minute that
	 * ends before the last event time minus the longest boarding window and one second. They are dropped.
	 */
	public int lateEvents() {
		return lateEvents;
	}

	/**
	 * Events since {@link #startIteration} that belong to a cable car but to no open episode, and are dropped. Counted:
	 * a {@code SERVICE_STARTED} boarding without a queue entry (or for another facility, or for a person already in
	 * service), the entering of a cabin by a passenger without a matching episode, a second queue entry of a person
	 * who is still queued, and, counted at {@link #finish}, a change point at which more people were walking in than
	 * waiting. Not counted: drivers entering their cabin, other vehicles, other facilities, alightings.
	 */
	public int unmatchedEvents() {
		return unmatchedEvents;
	}

	// --- events --------------------------------------------------------------------------------------------------

	@Override
	public void handleEvent(TransitDriverStartsEvent event) {
		drivers.add(event.getDriverId());
	}

	@Override
	public void handleEvent(AgentWaitingForPtEvent event) {
		if (advanceClock(event.getTime())) {
			return;
		}
		FacilityState f = facilities.get(event.getWaitingAtStopId());
		if (f == null) {
			return;
		}
		if (queued.containsKey(event.getPersonId())) {
			unmatchedEvents++;
			return;
		}
		double entry = event.getTime();
		queued.put(event.getPersonId(), new Episode(event.getPersonId(), f, entry,
				tripStarts.getOrDefault(event.getPersonId(), Double.NaN)));
		f.addPoint(entry, +1, 0);
		f.minute(minuteOf(entry)).queueEntries++;
	}

	@Override
	public void handleEvent(CablecarPassengerServiceEvent event) {
		if (advanceClock(event.getTime())) {
			return;
		}
		FacilityState f = facilities.get(event.getStopId());
		if (f == null) {
			return;
		}
		if (event.getCompanionOf() != null) {
			// companions (§11.2) have no queue entry of their own; Task 29 opens their episodes from COMPANIONS_JOINED
			return;
		}
		if (event.getKind() == CablecarPassengerServiceEvent.Kind.WALKED_IN) {
			Episode walker = queued.get(event.getPersonId());
			if (walker == null || walker.facility != f) {
				unmatchedEvents++;
				return;
			}
			f.outside.add(new double[] { event.getOutsideSince(), event.getVirtualTime() });
			return;
		}
		if (event.getKind() != CablecarPassengerServiceEvent.Kind.SERVICE_STARTED) {
			return;
		}
		if (event.getProcess() == ServiceProcess.ALIGHTING) {
			f.alightings++;
			return;
		}
		Episode e = queued.get(event.getPersonId());
		if (e == null || e.facility != f || e.vehicle != null) {
			unmatchedEvents++;
			return;
		}
		e.vehicle = event.getVehicleId();
		e.serviceStart = event.getVirtualStart();
		e.serviceEnd = event.getVirtualEnd();
		f.addPoint(e.serviceStart, -1, +1);
		f.addPoint(e.serviceEnd, 0, -1);
		f.minute(minuteOf(e.serviceStart)).servicesStarted++;
	}

	@Override
	public void handleEvent(PersonEntersVehicleEvent event) {
		if (advanceClock(event.getTime())) {
			return;
		}
		Episode e = queued.get(event.getPersonId());
		if (e == null || !event.getVehicleId().equals(e.vehicle)) {
			if (index.isCablecarVehicle(event.getVehicleId()) && !drivers.contains(event.getPersonId())) {
				unmatchedEvents++;
			}
			return;
		}
		queued.remove(event.getPersonId());
		e.boarded = event.getTime();
		e.facility.boardings++;
		openTrips.computeIfAbsent(e.person, p -> new ArrayList<>()).add(e);
		awaitingDeparture.computeIfAbsent(new Visit(e.vehicle, e.facility.stop.facilityId()), v -> new ArrayList<>()).add(e);
	}

	@Override
	public void handleEvent(VehicleDepartsAtFacilityEvent event) {
		if (advanceClock(event.getTime())) {
			return;
		}
		List<Episode> onBoard = awaitingDeparture.remove(new Visit(event.getVehicleId(), event.getFacilityId()));
		if (onBoard != null) {
			onBoard.forEach(e -> e.departure = event.getTime());
		}
	}

	@Override
	public void handleEvent(CablecarStopVisitClosedEvent event) {
		if (advanceClock(event.getTime())) {
			return;
		}
		FacilityState f = facilities.get(event.getStopId());
		if (f == null) {
			return;
		}
		if (event.getStillWaiting() > 0 && event.getOccupancy() < f.capacity) {
			f.cabinsLeftWithFreeSeatsWhileWaiting++;
		}
		if (event.getReason() == CloseReason.SHARING_LIMIT) {
			f.closedBySharingLimit++;
		}
		if (f.stop.boardingOpenOffset().isPresent()) {
			f.occupancySum += event.getOccupancy();
			f.boardingVisits++;
		}
	}

	@Override
	public void handleEvent(ActivityEndEvent event) {
		if (advanceClock(event.getTime())) {
			return;
		}
		if (!TripStructureUtils.isStageActivityType(event.getActType())) {
			tripStarts.put(event.getPersonId(), event.getTime());
		}
	}

	@Override
	public void handleEvent(ActivityStartEvent event) {
		if (advanceClock(event.getTime())) {
			return;
		}
		if (TripStructureUtils.isStageActivityType(event.getActType())) {
			return;
		}
		// A trip without a known start (no non-stage activity end before the queue entry, e.g. an analysis started
		// mid-iteration) has an unknown duration: its waits count as waits of open trips, outside the LOS shares.
		List<Episode> trip = openTrips.remove(event.getPersonId());
		if (trip != null) {
			for (Episode e : trip) {
				complete(e, event.getTime() - e.tripStart);
			}
		}
	}

	// --- end of iteration ---------------------------------------------------------------------------------------

	/**
	 * Reports what is still open and returns the measures. Boarded passengers of open trips become {@code BOARDED}
	 * rows without a trip duration, people still waiting {@code WAITING_AT_END} rows with their minimum wait
	 * {@code endTime − entry}, people in service {@code IN_SERVICE_AT_END} rows. These censored people count in the LOS
	 * shares with their wait (a lower bound for those still waiting), whatever the length of their trip, and the
	 * facility's {@code censoredMinimumWaits} reach the maximum wait of the evaluation (K8). The queue curve ends at
	 * {@code endTime}, which is the end of the mobsim in a live run (see {@link MobsimEndTime}).
	 */
	public Result finish(double endTime) {
		for (List<Episode> trip : openTrips.values()) {
			for (Episode e : trip) {
				complete(e, Double.NaN);
			}
		}
		openTrips.clear();
		for (Episode e : queued.values()) {
			boolean inService = e.vehicle != null;
			double wait = inService ? e.serviceStart - e.entry : endTime - e.entry;
			e.facility.censoredMinimumWaits.add(wait);
			// K8: a censored wait counts in the LOS shares as a lower bound; the 60-minute trip rule needs a closed
			// trip, so it is skipped
			Grade grade = FlesserLevelOfService.waitingTime(wait);
			MinuteAccumulator minute = e.facility.minute(minuteOf(e.entry));
			minute.entriesByGrade[grade.ordinal()]++;
			minute.maxWait = Math.max(minute.maxWait, wait);
			sink.accept(row(e, wait, Double.NaN, grade.name(),
					inService ? PassengerRow.State.IN_SERVICE_AT_END : PassengerRow.State.WAITING_AT_END));
		}
		queued.clear();
		awaitingDeparture.clear();
		tripStarts.clear();
		List<StationMeasures> measures = new ArrayList<>();
		for (FacilityState f : facilityOrder) {
			f.integrateUntil(endTime);
			unmatchedEvents += f.integrateOutside(endTime);
			measures.add(f.measures());
		}
		sink = PassengerRowSink.NONE;
		return new Result(measures);
	}

	// --- internals ---------------------------------------------------------------------------------------------

	/** Advances the clock; returns true, and counts the event, if {@code time} lies in a minute that is already closed. */
	private boolean advanceClock(double time) {
		if (minuteOf(time) < Math.floor((lastEventTime - horizon) / 60.0)) {
			lateEvents++;
			return true;
		}
		if (time > lastEventTime) {
			lastEventTime = time;
			double threshold = time - horizon;
			for (FacilityState f : facilityOrder) {
				f.integrateBefore(threshold);
			}
		}
		return false;
	}

	/** A boarded episode whose trip ended; {@code tripDuration} is NaN if the trip is still open or its start unknown. */
	private void complete(Episode e, double tripDuration) {
		FacilityState f = e.facility;
		double wait = e.serviceStart - e.entry;
		f.waits.add(wait);
		f.waitsUntilBoarded.add(e.serviceEnd - e.entry);
		if (!Double.isNaN(e.departure)) {
			f.waitsUntilDeparture.add(e.departure - e.entry);
		}
		MinuteAccumulator m = f.minute(minuteOf(e.entry));
		m.waitSum += wait;
		m.waitCount++;
		m.maxWait = Math.max(m.maxWait, wait);
		if (wait >= FlesserLevelOfService.ACCEPTABLE_WAIT_SECONDS) {
			m.waitsAtLeast20Min++;
		}
		String los = null;
		if (Double.isNaN(tripDuration)) {
			f.waitsOfOpenTrips++;
		} else if (tripDuration < FlesserLevelOfService.MAX_TRIP_SECONDS) {
			Grade grade = FlesserLevelOfService.waitingTime(wait);
			m.entriesByGrade[grade.ordinal()]++;
			los = grade.name();
		} else {
			f.waitsOfLongTrips++;
		}
		sink.accept(row(e, wait, tripDuration, los, PassengerRow.State.BOARDED));
	}

	private static PassengerRow row(Episode e, double wait, double tripDuration, String los, PassengerRow.State state) {
		StopTemplate stop = e.facility.stop;
		return new PassengerRow(e.person.toString(), stop.stationId(), stop.routeId(), stop.facilityId().toString(),
				e.vehicle == null ? null : e.vehicle.toString(), e.entry, e.serviceStart, e.serviceEnd, e.boarded,
				e.departure, wait, tripDuration, los, state);
	}

	/** Clock minute m covers [60·m, 60·m + 60) s. */
	private static int minuteOf(double time) {
		return (int) Math.floor(time / 60.0);
	}

	private record Visit(Id<Vehicle> vehicle, Id<TransitStopFacility> facility) {
	}

	private static final class Episode {
		final Id<Person> person;
		final FacilityState facility;
		final double entry;
		final double tripStart;
		Id<Vehicle> vehicle;
		double serviceStart = Double.NaN;
		double serviceEnd = Double.NaN;
		double boarded = Double.NaN;
		double departure = Double.NaN;

		Episode(Id<Person> person, FacilityState facility, double entry, double tripStart) {
			this.person = person;
			this.facility = facility;
			this.entry = entry;
			this.tripStart = tripStart;
		}
	}

	private record ChangePoint(double time, int waiting, int inService) {
	}

	private static final class MinuteAccumulator {
		int queueEntries;
		int servicesStarted;
		double waitingSeconds;
		double outsideSeconds;
		double inServiceSeconds;
		int maxWaiting;
		int waitingAtEnd;
		double waitSum;
		int waitCount;
		double maxWait = Double.NEGATIVE_INFINITY;
		int waitsAtLeast20Min;
		final int[] entriesByGrade = new int[GRADES];

		MinuteStats toStats(int minute) {
			return new MinuteStats(minute, queueEntries, servicesStarted, waitingSeconds / 60.0, maxWaiting,
					waitingAtEnd, inServiceSeconds / 60.0, waitCount == 0 ? Double.NaN : waitSum / waitCount,
					maxWait == Double.NEGATIVE_INFINITY ? Double.NaN : maxWait, waitsAtLeast20Min, entriesByGrade.clone(),
					(waitingSeconds - outsideSeconds) / 60.0, outsideSeconds / 60.0);
		}
	}

	/** Everything about one stop facility, that is one station and direction. */
	private static final class FacilityState {
		final StopTemplate stop;
		final int capacity;

		int boardings;
		int alightings;
		int waitsOfLongTrips;
		int waitsOfOpenTrips;
		int cabinsLeftWithFreeSeatsWhileWaiting;
		int closedBySharingLimit;
		long occupancySum;
		int boardingVisits;
		final List<Double> waits = new ArrayList<>();
		final List<Double> waitsUntilBoarded = new ArrayList<>();
		final List<Double> waitsUntilDeparture = new ArrayList<>();
		final List<Double> censoredMinimumWaits = new ArrayList<>();
		/** Outside intervals {from, to} of the people who walked in (§10.3); only these are known. */
		final List<double[]> outside = new ArrayList<>();
		/** The waiting level after each change, kept only at a stop with a limit, for the maximum inside. */
		final List<double[]> curve = new ArrayList<>();
		int maxOutside;
		int maxInside;

		final PriorityQueue<ChangePoint> buffer = new PriorityQueue<>(Comparator.comparingDouble(ChangePoint::time));
		final TreeMap<Integer, MinuteAccumulator> minutes = new TreeMap<>();
		/** Time up to which the queue curve is integrated; NaN before the first change point. */
		double integrated = Double.NaN;
		int waiting;
		int inService;
		int maxWaiting;

		FacilityState(StopTemplate stop, int capacity) {
			this.stop = stop;
			this.capacity = capacity;
		}

		void clear() {
			boardings = 0;
			alightings = 0;
			waitsOfLongTrips = 0;
			waitsOfOpenTrips = 0;
			cabinsLeftWithFreeSeatsWhileWaiting = 0;
			closedBySharingLimit = 0;
			occupancySum = 0;
			boardingVisits = 0;
			waits.clear();
			waitsUntilBoarded.clear();
			waitsUntilDeparture.clear();
			censoredMinimumWaits.clear();
			outside.clear();
			curve.clear();
			maxOutside = 0;
			maxInside = 0;
			buffer.clear();
			minutes.clear();
			integrated = Double.NaN;
			waiting = 0;
			inService = 0;
			maxWaiting = 0;
		}

		MinuteAccumulator minute(int m) {
			return minutes.computeIfAbsent(m, k -> new MinuteAccumulator());
		}

		void addPoint(double time, int dWaiting, int dInService) {
			buffer.add(new ChangePoint(time, dWaiting, dInService));
		}

		/** Integrates the change points strictly before {@code threshold}; later events cannot precede them. */
		void integrateBefore(double threshold) {
			while (!buffer.isEmpty() && buffer.peek().time() < threshold) {
				applyGroup();
			}
		}

		/** Integrates the change points up to {@code endTime}, drops later ones and ends the curve at {@code endTime}. */
		void integrateUntil(double endTime) {
			while (!buffer.isEmpty() && buffer.peek().time() <= endTime) {
				applyGroup();
			}
			buffer.clear();
			if ((waiting > 0 || inService > 0) && integrated < endTime) {
				advanceTo(endTime);
			}
		}

		/** Applies all change points of the earliest time together, so that ties never show a spurious level. */
		private void applyGroup() {
			double t = buffer.peek().time();
			if (Double.isNaN(integrated)) {
				integrated = t;
			}
			advanceTo(t);
			while (!buffer.isEmpty() && buffer.peek().time() == t) {
				ChangePoint p = buffer.poll();
				waiting += p.waiting();
				inService += p.inService();
			}
			MinuteAccumulator m = minute(minuteOf(t));
			m.maxWaiting = Math.max(m.maxWaiting, waiting);
			m.waitingAtEnd = waiting;
			maxWaiting = Math.max(maxWaiting, waiting);
			if (stop.waitingAreaCapacity().isPresent()) {
				curve.add(new double[] { t, waiting });
			}
		}

		/**
		 * Splits the waiting people into inside and outside at a stop with a waiting area capacity <i>C</i> (§10.3) and
		 * spreads the outside time over the minutes: {@code outside(t) = max(waiting(t) − C, 0) + walkingIn(t)}, where
		 * {@code walkingIn} counts the people in their walk-in, the {@code walkInSeconds} from their
		 * {@code WALKED_IN} {@code virtualTime} on. They hold a place but are not in the area yet. This is the physical
		 * bound: it also covers people still outside at the end, who have no walk-in event. Without a limit nobody is
		 * outside and the people inside are all who wait. Returns the change points at which more people were walking in
		 * than waiting (a boarding that started before the walk-in ended); the outside count is then cut to those
		 * waiting, and the caller counts them as unmatched events.
		 */
		int integrateOutside(double endTime) {
			if (stop.waitingAreaCapacity().isEmpty()) {
				maxInside = maxWaiting;
				return 0;
			}
			int cap = stop.waitingAreaCapacity().getAsInt();
			TreeMap<Double, Integer> walking = new TreeMap<>();
			for (double[] iv : outside) {
				walking.merge(iv[1], 1, Integer::sum);
				walking.merge(iv[1] + stop.walkInSeconds(), -1, Integer::sum);
			}
			TreeMap<Double, Double> levels = new TreeMap<>();
			for (double[] c : curve) {
				levels.put(c[0], c[1]);
			}
			TreeSet<Double> all = new TreeSet<>(walking.keySet());
			all.addAll(levels.keySet());
			all.add(endTime);
			Double previous = null;
			int walkingNow = 0;
			int outNow = 0;
			int inconsistent = 0;
			for (double t : all.headSet(endTime, true)) {
				if (previous != null && outNow > 0) {
					for (double s = previous; s < t;) {
						int m = minuteOf(s);
						double e = Math.min(t, 60.0 * (m + 1));
						minute(m).outsideSeconds += outNow * (e - s);
						s = e;
					}
				}
				walkingNow += walking.getOrDefault(t, 0);
				Map.Entry<Double, Double> level = levels.floorEntry(t);
				int waitingNow = level == null ? 0 : level.getValue().intValue();
				outNow = Math.max(waitingNow - cap, 0) + walkingNow;
				if (outNow > waitingNow) {
					// a boarding started before the walk-in ended: nobody can be outside who is not waiting
					outNow = waitingNow;
					inconsistent++;
				}
				maxOutside = Math.max(maxOutside, outNow);
				maxInside = Math.max(maxInside, waitingNow - outNow);
				previous = t;
			}
			return inconsistent;
		}

		/** Piecewise-constant integration of the current levels from {@code integrated} to {@code t}, split by minute. */
		private void advanceTo(double t) {
			double s = integrated;
			while (s < t) {
				int m = minuteOf(s);
				double e = Math.min(t, 60.0 * (m + 1));
				MinuteAccumulator acc = minute(m);
				acc.waitingSeconds += waiting * (e - s);
				acc.inServiceSeconds += inService * (e - s);
				acc.maxWaiting = Math.max(acc.maxWaiting, waiting);
				acc.waitingAtEnd = waiting;
				s = e;
			}
			integrated = t;
		}

		StationMeasures measures() {
			List<MinuteStats> stats = new ArrayList<>();
			if (!minutes.isEmpty()) {
				int previousWaitingAtEnd = 0;
				for (int m = minutes.firstKey(); m <= minutes.lastKey(); m++) {
					MinuteAccumulator acc = minutes.get(m);
					if (acc == null) {
						// integration visits every minute between change points; this only guards the dense list
						acc = new MinuteAccumulator();
						acc.maxWaiting = previousWaitingAtEnd;
						acc.waitingAtEnd = previousWaitingAtEnd;
					}
					stats.add(acc.toStats(m));
					previousWaitingAtEnd = acc.waitingAtEnd;
				}
			}
			return new StationMeasures(stop.stationId(), stop.routeId(), stop.facilityId(), boardings, alightings,
					List.copyOf(waits), List.copyOf(waitsUntilBoarded), List.copyOf(waitsUntilDeparture), maxWaiting,
					waitsOfLongTrips, waitsOfOpenTrips, cabinsLeftWithFreeSeatsWhileWaiting, closedBySharingLimit,
					boardingVisits == 0 ? Double.NaN : (double) occupancySum / boardingVisits,
					List.copyOf(censoredMinimumWaits), stats, maxInside, maxOutside,
					outside.stream().map(iv -> iv[1] - iv[0]).toList());
		}
	}
}
