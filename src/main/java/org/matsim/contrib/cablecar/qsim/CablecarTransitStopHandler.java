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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Message;
import org.matsim.api.core.v01.events.PersonScoreEvent;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.config.StochasticSharing;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent.Kind;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.service.PassengerServiceTimeModel;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.service.ServiceTimeRegistry;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.CablecarService;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.StopTemplate;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.mobsim.framework.MobsimAgent;
import org.matsim.core.mobsim.qsim.agents.WithinDayAgentUtils;
import org.matsim.core.mobsim.qsim.pt.PTPassengerAgent;
import org.matsim.core.mobsim.qsim.pt.PassengerAccessEgress;
import org.matsim.core.mobsim.qsim.pt.TransitStopAgentTracker;
import org.matsim.core.mobsim.qsim.pt.TransitStopHandler;
import org.matsim.core.mobsim.qsim.pt.TransitVehicle;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/**
 * Adapter between the SBB driver of one cabin run and the {@link CablecarStopService} of each of its stop visits
 * (§10). It moves passengers only through the engine's {@link PassengerAccessEgress} callbacks, with the real agent
 * objects, and turns the observations of the stop service into the custom events of §7.4. A walk-in from the outside
 * queue (§10.1) becomes a {@code WALKED_IN} event and, with a non-zero {@code cablecar.outsideWaitingUtilsPerHour}, a
 * {@link PersonScoreEvent} of kind {@value #OUTSIDE_WAITING_SCORE_KIND} (§10.2).
 *
 * <p>At a sample size below 1 the handler also holds the companions on board of its cabin (§11.2), by exit stop: the
 * destination stop of the companion's agent at queue entry. The engine knows nothing of them; it counts real
 * passengers only. The handler checks that real passengers and companions together never exceed the capacity, and
 * that no companion is on board past the last stop of the route. Companions appear only in the custom events, as
 * {@code <agentId>#c<k>} with {@code companionOf}; they are never scored.
 */
final class CablecarTransitStopHandler implements TransitStopHandler {

	/** The kind of the score event for the time spent outside the waiting area (§10.2). */
	static final String OUTSIDE_WAITING_SCORE_KIND = "cablecarOutsideWaiting";

	private final CablecarService service;
	private final CablecarStationStates stations;
	private final ServiceTimeRegistry registry;
	private final EventsManager events;
	private final TransitStopAgentTracker tracker;
	private final Function<ProfileSpec, PassengerServiceTimeModel> models;
	private final double outsideWaitingUtilsPerHour;
	private final double sampleSize;
	private final long seed;
	private final StochasticSharing stochasticSharing;
	/** The companions on board, by exit stop, each list in boarding order (§11.2). */
	private final Map<Id<TransitStopFacility>, List<PassengerRef>> companionsByExit = new LinkedHashMap<>();
	private int companionsOnBoard;

	private int nextStop;
	private Visit visit;

	CablecarTransitStopHandler(CablecarService service, CablecarStationStates stations, ServiceTimeRegistry registry,
			EventsManager events, TransitStopAgentTracker tracker,
			Function<ProfileSpec, PassengerServiceTimeModel> models, double outsideWaitingUtilsPerHour,
			double sampleSize, long seed, StochasticSharing stochasticSharing) {
		this.service = service;
		this.stations = stations;
		this.registry = registry;
		this.events = events;
		this.tracker = tracker;
		this.models = models;
		this.outsideWaitingUtilsPerHour = outsideWaitingUtilsPerHour;
		this.sampleSize = sampleSize;
		this.seed = seed;
		this.stochasticSharing = stochasticSharing;
	}

	/**
	 * The score for waiting outside from {@code outsideSince} to {@code virtualTime} (§10.2): {@code utilsPerHour} times
	 * the hours outside, or nothing if the rate is 0.
	 */
	static Optional<PersonScoreEvent> outsideWaitingScore(double time, Id<Person> person, double utilsPerHour,
			double outsideSince, double virtualTime) {
		if (utilsPerHour == 0) {
			return Optional.empty();
		}
		return Optional.of(new PersonScoreEvent(time, person, utilsPerHour * (virtualTime - outsideSince) / 3600,
				OUTSIDE_WAITING_SCORE_KIND));
	}

	@Override
	public double handleTransitStop(TransitStopFacility stop, double now, List<PTPassengerAgent> leaving,
			List<PTPassengerAgent> entering, List<PTPassengerAgent> relocating, PassengerAccessEgress accessEgress,
			TransitVehicle vehicle) {
		if (!relocating.isEmpty()) {
			throw new IllegalStateException("cable car " + service.vehicleId() + " got " + relocating.size()
					+ " relocating passengers at " + stop.getId() + "; cable cars do not chain departures");
		}
		if (visit == null || !visit.facilityId.equals(stop.getId())) {
			visit = openVisit(stop);
		}
		visit.now = now;
		visit.accessEgress = accessEgress;
		visit.vehicle = vehicle;
		return visit.stopService.handle(now, visit.refs(leaving), visit.refs(entering));
	}

	@Override
	public Message toMessage() {
		throw new UnsupportedOperationException("cable car stop handlers do not support DSim");
	}

	private Visit openVisit(TransitStopFacility stop) {
		List<StopTemplate> stops = service.route().stops();
		if (nextStop >= stops.size()) {
			throw new IllegalStateException("cable car " + service.vehicleId() + " called at " + stop.getId()
					+ " after the last stop of route " + service.route().routeId());
		}
		StopTemplate template = stops.get(nextStop++);
		if (!template.facilityId().equals(stop.getId())) {
			throw new IllegalStateException("cable car " + service.vehicleId() + " called at " + stop.getId()
					+ " but the next stop of route " + service.route().routeId() + " is " + template.facilityId());
		}
		Set<Id<TransitStopFacility>> downstream = new HashSet<>();
		stops.subList(nextStop, stops.size()).forEach(s -> downstream.add(s.facilityId()));
		return new Visit(template, stop.getLinkId(), nextStop == stops.size(), downstream);
	}

	/** Real passengers and companions together within the capacity (§11.2); the engine cannot see a violation. */
	private void checkCapacity(TransitVehicle vehicle, Id<TransitStopFacility> facility) {
		int real = vehicle.getPassengers().size();
		if (real + companionsOnBoard > service.route().capacity()) {
			throw new IllegalStateException("cable car " + service.vehicleId() + " at " + facility + " holds " + real
					+ " passengers and " + companionsOnBoard + " companions, above its capacity "
					+ service.route().capacity());
		}
	}

	/** One visit of the cabin at a stop and the port its stop service uses. */
	private final class Visit implements StopServicePort {

		private final Id<TransitStopFacility> facilityId;
		/** The link of the stop facility, as core's handler passes it when a passenger leaves. */
		private final Id<Link> linkId;
		private final CablecarStationState station;
		private final CablecarStopService stopService;
		/** The last stop of the route: every companion still on board must get off here. */
		private final boolean lastStop;
		/** Whether the stop boards, and the later stops of the route: where the people waiting here may go. */
		private final boolean boards;
		private final Set<Id<TransitStopFacility>> downstream;
		/** Every agent seen during the visit: a person in service can be missing from SBB's truncated candidate list. */
		private final Map<Id<Person>, PTPassengerAgent> agents = new HashMap<>();
		private double now;
		private PassengerAccessEgress accessEgress;
		private TransitVehicle vehicle;

		Visit(StopTemplate template, Id<Link> linkId, boolean lastStop, Set<Id<TransitStopFacility>> downstream) {
			this.downstream = downstream;
			this.linkId = linkId;
			this.lastStop = lastStop;
			this.facilityId = template.facilityId();
			this.station = stations.of(facilityId);
			station.configureWaitingArea(template.waitingAreaCapacity(), template.walkInSeconds());
			station.configureCompanions(sampleSize, seed, template.stationId());
			double t0 = service.departureTime();
			double alightingClose = t0 + template.alightingCloseOffset();
			this.boards = template.boardingOpenOffset().isPresent();
			VisitWindows windows = new VisitWindows(t0 + template.arrivalOffset(), alightingClose,
					boards ? t0 + template.boardingOpenOffset().getAsDouble() : alightingClose,
					boards ? t0 + template.boardingCloseOffset().getAsDouble() : alightingClose, boards);
			this.stopService = new CablecarStopService(service.vehicleId(), template.stationId(),
					service.route().capacity(), windows, template.alightingProfile().map(models).orElse(null),
					template.boardingProfile().map(models).orElse(null), template.sharingRule().orElse(null), station,
					registry, this, stochasticSharing, seed);
		}

		List<PassengerRef> refs(List<PTPassengerAgent> list) {
			List<PassengerRef> refs = new ArrayList<>(list.size());
			for (PTPassengerAgent agent : list) {
				refs.add(remember(agent));
			}
			return refs;
		}

		private PassengerRef remember(PTPassengerAgent agent) {
			agents.put(agent.getId(), agent);
			return PassengerRef.agent(agent.getId(), WithinDayAgentUtils.getCurrentPlanElementIndex((MobsimAgent) agent));
		}

		private PTPassengerAgent agent(PassengerRef p) {
			PTPassengerAgent agent = agents.get(p.personId());
			if (agent == null) {
				throw new IllegalStateException("person " + p.personId() + " was not seen during the visit of "
						+ service.vehicleId() + " at " + facilityId);
			}
			return agent;
		}

		@Override
		public boolean completeAlighting(PassengerRef p, double time) {
			if (p.isCompanion()) {
				List<PassengerRef> leaving = companionsByExit.get(facilityId);
				if (leaving == null || !leaving.remove(p)) {
					return false;
				}
				if (leaving.isEmpty()) {
					companionsByExit.remove(facilityId);
				}
				companionsOnBoard--;
				return true;
			}
			PTPassengerAgent agent = agent(p);
			return accessEgress.handlePassengerLeaving(agent, vehicle, linkId, time);
		}

		@Override
		public boolean completeBoarding(PassengerRef p, double time) {
			if (p.isCompanion()) {
				if (vehicle.getPassengers().size() + companionsOnBoard >= service.route().capacity()) {
					return false;
				}
				companionsByExit.computeIfAbsent(station.exitOf(p), f -> new ArrayList<>()).add(p);
				companionsOnBoard++;
				return true;
			}
			boolean entered = accessEgress.handlePassengerEntering(agent(p), vehicle, facilityId, time);
			checkCapacity(vehicle, facilityId);
			return entered;
		}

		@Override
		public int onBoard() {
			return vehicle.getPassengers().size();
		}

		@Override
		public int companionsOnBoard() {
			return companionsOnBoard;
		}

		/**
		 * The companions whose exit is this stop. At the last stop of the route that must be everyone on board: a
		 * companion is never carried past the terminus.
		 */
		@Override
		public List<PassengerRef> companionsLeaving() {
			if (lastStop && companionsByExit.keySet().stream().anyMatch(exit -> !exit.equals(facilityId))) {
				throw new IllegalStateException("cable car " + service.vehicleId() + " reaches the last stop " + facilityId
						+ " with companions for " + companionsByExit.keySet());
			}
			return List.copyOf(companionsByExit.getOrDefault(facilityId, List.of()));
		}

		/** Records the exit of the agent's companions: the agent's destination stop at queue entry (§11.2). */
		@Override
		public void companionsJoined(PassengerRef agent, int count, int position) {
			station.recordExit(agent, agent(agent).getDesiredDestinationStopId());
			events.processEvent(CablecarPassengerServiceEvent.companionsJoined(now, agent.personId(), service.vehicleId(),
					facilityId, count, position, agent.legIndex()));
		}

		@Override
		public int waitingAtStop() {
			return tracker.getAgentsAtFacility(facilityId).size();
		}

		/**
		 * The facility's waiting list in FIFO order, without the people whose boarding has started: SBB keeps a person
		 * in the list until {@code handlePassengerEntering} has run. The check against the vehicle's passengers is
		 * defensive; {@code handlePassengerEntering} removes the person from the list in the same call.
		 */
		@Override
		public List<PassengerRef> waitingList() {
			List<PassengerRef> refs = new ArrayList<>();
			for (PTPassengerAgent agent : tracker.getAgentsAtFacility(facilityId)) {
				PassengerRef ref = remember(agent);
				if (station.isInService(ref) || vehicle.getPassengers().contains(agent)) {
					continue;
				}
				checkWaitsForThisRoute(agent);
				refs.add(ref);
			}
			return refs;
		}

		/**
		 * The queue head comes from this list, not from the engine's candidate list, so the engine must accept every
		 * person in it. A stop facility {@code cc_<route>_<station>} belongs to one route by construction, so everyone
		 * waiting at a stop that boards wants a later stop of this route; the check makes a broken assumption loud.
		 */
		private void checkWaitsForThisRoute(PTPassengerAgent agent) {
			if (boards && !downstream.contains(agent.getDesiredDestinationStopId())) {
				throw new IllegalStateException("person " + agent.getId() + " waits at " + facilityId + " for "
						+ agent.getDesiredDestinationStopId() + ", which is not a later stop of route "
						+ service.route().routeId() + " - another transit route seems to use this cable car stop "
						+ "facility; a cable car stop facility (cc_<route>_<station>) must serve only its own route, so "
						+ "give the other route a stop facility of its own");
			}
		}

		@Override
		public void serviceStarted(ServiceRecord r) {
			events.processEvent(forPassenger(new CablecarPassengerServiceEvent(now, Kind.SERVICE_STARTED,
					r.passenger().id(), r.vehicleId(), facilityId, r.process(), r.virtualStart(), r.virtualEnd(),
					r.duration()), r.passenger()));
		}

		/** Walk-ins of real persons are scored; companions are not MATSim agents and have no score. */
		@Override
		public void walkedIn(PassengerRef p, double outsideSince, double virtualTime) {
			events.processEvent(forPassenger(CablecarPassengerServiceEvent.walkedIn(now, p.id(), service.vehicleId(),
					facilityId, outsideSince, virtualTime), p));
			if (!p.isCompanion()) {
				outsideWaitingScore(now, p.personId(), outsideWaitingUtilsPerHour, outsideSince, virtualTime)
						.ifPresent(events::processEvent);
			}
		}

		@Override
		public void durationAssigned(PassengerRef p, ServiceProcess process, double duration) {
			events.processEvent(forPassenger(new CablecarPassengerServiceEvent(now, Kind.DURATION_ASSIGNED, p.id(),
					service.vehicleId(), facilityId, process, Double.NaN, Double.NaN, duration), p));
		}

		/** A companion's event names its agent in {@code companionOf}. */
		private CablecarPassengerServiceEvent forPassenger(CablecarPassengerServiceEvent event, PassengerRef p) {
			return p.isCompanion() ? event.withCompanionOf(p.personId(), p.legIndex()) : event;
		}

		@Override
		public void visitClosed(VisitSummary s) {
			// companionsOnBoard only below 100 %, so the events of a full run keep the attributes of v1
			events.processEvent(sampleSize < 1
					? new CablecarStopVisitClosedEvent(now, s.vehicleId(), facilityId, s.boarded(), s.alighted(),
							s.occupancy(), s.stillWaiting(), s.reason(), s.companionsOnBoard())
					: new CablecarStopVisitClosedEvent(now, s.vehicleId(), facilityId, s.boarded(), s.alighted(),
							s.occupancy(), s.stillWaiting(), s.reason()));
		}
	}
}
