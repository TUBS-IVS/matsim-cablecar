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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Message;
import org.matsim.api.core.v01.events.PersonScoreEvent;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Person;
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

	private int nextStop;
	private Visit visit;

	CablecarTransitStopHandler(CablecarService service, CablecarStationStates stations, ServiceTimeRegistry registry,
			EventsManager events, TransitStopAgentTracker tracker,
			Function<ProfileSpec, PassengerServiceTimeModel> models, double outsideWaitingUtilsPerHour) {
		this.service = service;
		this.stations = stations;
		this.registry = registry;
		this.events = events;
		this.tracker = tracker;
		this.models = models;
		this.outsideWaitingUtilsPerHour = outsideWaitingUtilsPerHour;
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
		return new Visit(template, stop.getLinkId());
	}

	/** One visit of the cabin at a stop and the port its stop service uses. */
	private final class Visit implements StopServicePort {

		private final Id<TransitStopFacility> facilityId;
		/** The link of the stop facility, as core's handler passes it when a passenger leaves. */
		private final Id<Link> linkId;
		private final CablecarStationState station;
		private final CablecarStopService stopService;
		/** Every agent seen during the visit: a person in service can be missing from SBB's truncated candidate list. */
		private final Map<Id<Person>, PTPassengerAgent> agents = new HashMap<>();
		private double now;
		private PassengerAccessEgress accessEgress;
		private TransitVehicle vehicle;

		Visit(StopTemplate template, Id<Link> linkId) {
			this.linkId = linkId;
			this.facilityId = template.facilityId();
			this.station = stations.of(facilityId);
			station.configureWaitingArea(template.waitingAreaCapacity(), template.walkInSeconds());
			double t0 = service.departureTime();
			double alightingClose = t0 + template.alightingCloseOffset();
			boolean boards = template.boardingOpenOffset().isPresent();
			VisitWindows windows = new VisitWindows(t0 + template.arrivalOffset(), alightingClose,
					boards ? t0 + template.boardingOpenOffset().getAsDouble() : alightingClose,
					boards ? t0 + template.boardingCloseOffset().getAsDouble() : alightingClose, boards);
			this.stopService = new CablecarStopService(service.vehicleId(), template.stationId(),
					service.route().capacity(), windows, template.alightingProfile().map(models).orElse(null),
					template.boardingProfile().map(models).orElse(null), template.sharingRule().orElse(null), station,
					registry, this);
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
			return new PassengerRef(agent.getId(), WithinDayAgentUtils.getCurrentPlanElementIndex((MobsimAgent) agent));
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
			PTPassengerAgent agent = agent(p);
			return accessEgress.handlePassengerLeaving(agent, vehicle, linkId, time);
		}

		@Override
		public boolean completeBoarding(PassengerRef p, double time) {
			return accessEgress.handlePassengerEntering(agent(p), vehicle, facilityId, time);
		}

		@Override
		public int onBoard() {
			return vehicle.getPassengers().size();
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
				if (station.isInService(agent.getId()) || vehicle.getPassengers().contains(agent)) {
					continue;
				}
				refs.add(remember(agent));
			}
			return refs;
		}

		@Override
		public void serviceStarted(ServiceRecord r) {
			events.processEvent(new CablecarPassengerServiceEvent(now, Kind.SERVICE_STARTED, r.passenger().personId(),
					r.vehicleId(), facilityId, r.process(), r.virtualStart(), r.virtualEnd(), r.duration()));
		}

		/** Every person is a real MATSim agent here, so every walk-in is scored. */
		@Override
		public void walkedIn(PassengerRef p, double outsideSince, double virtualTime) {
			events.processEvent(CablecarPassengerServiceEvent.walkedIn(now, p.personId(), service.vehicleId(), facilityId,
					outsideSince, virtualTime));
			outsideWaitingScore(now, p.personId(), outsideWaitingUtilsPerHour, outsideSince, virtualTime)
					.ifPresent(events::processEvent);
		}

		@Override
		public void durationAssigned(PassengerRef p, ServiceProcess process, double duration) {
			events.processEvent(new CablecarPassengerServiceEvent(now, Kind.DURATION_ASSIGNED, p.personId(),
					service.vehicleId(), facilityId, process, Double.NaN, Double.NaN, duration));
		}

		@Override
		public void visitClosed(VisitSummary s) {
			events.processEvent(new CablecarStopVisitClosedEvent(now, s.vehicleId(), facilityId, s.boarded(),
					s.alighted(), s.occupancy(), s.stillWaiting(), s.reason()));
		}
	}
}
