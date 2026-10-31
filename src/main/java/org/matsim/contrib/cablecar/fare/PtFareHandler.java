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

package org.matsim.contrib.cablecar.fare;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.inject.Inject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.PersonMoneyEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.api.core.v01.events.handler.ActivityStartEventHandler;
import org.matsim.api.core.v01.events.handler.PersonEntersVehicleEventHandler;
import org.matsim.api.core.v01.events.handler.PersonLeavesVehicleEventHandler;
import org.matsim.api.core.v01.events.handler.TransitDriverStartsEventHandler;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareClassParameterSet;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareParameterSet;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.handler.VehicleArrivesAtFacilityEventHandler;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * Charges one pt fare per trip, with an optional surcharge for a trip with a cable car ride (design section 9.1). It
 * only emits {@link PersonMoneyEvent}s; the score takes them from there. It is independent of the analysis switch and
 * of the cable car module: without a cable car in the scenario no line is a cable car line and there is no surcharge.
 *
 * <p>A trip runs from one real activity to the next; stage activities do not end it. The fare is charged at the first
 * boarding of a transit vehicle of the trip, with the purpose {@code pt fare}, and the surcharge at the first boarding
 * of a cable car, with the purpose {@code cablecar surcharge}. Both carry the reference {@code "trip " + n}, where n
 * counts the trips of the person in the iteration from 1. The fare is the general fare, or that of the
 * {@code fareClass} whose age range holds the person attribute that {@code fare.classAttribute} names ({@code age} by
 * default). An amount of 0 emits no event. Trips
 * without a transit vehicle (walk legs routed as pt) pay nothing, and so do the transit drivers.
 *
 * <p>The revenue of the fare is split over the rides of the trip by passenger-km, the surcharge goes to the line of the
 * ride on which it was charged. The surcharge does not depend on the fare class: a person of a free class pays it. A
 * ride's passenger-km is the sum of the link lengths of the transit route's network route from the link of the boarding
 * stop (excluded) to the link of the alighting stop (included), for cable cars as for buses; for a cable car these are
 * the section links. On a route that visits a stop twice, the ride counts from
 * the visit at which it boarded (the vehicle's arrivals count the visits). A ride still on board counts up to the last
 * facility its vehicle arrived at. A trip without any passenger-km splits its fare equally. The counts of both are logged
 * at the next {@link #reset}. State is cleared by {@link #reset}.
 */
public final class PtFareHandler implements TransitDriverStartsEventHandler, PersonEntersVehicleEventHandler,
		PersonLeavesVehicleEventHandler, VehicleArrivesAtFacilityEventHandler, ActivityStartEventHandler {

	private static final Logger LOG = LogManager.getLogger(PtFareHandler.class);

	/** The purpose of the fare's money event. */
	public static final String PURPOSE_FARE = "pt fare";
	/** The purpose of the surcharge's money event. */
	public static final String PURPOSE_SURCHARGE = "cablecar surcharge";

	private final Scenario scenario;
	private final EventsManager events;
	private final FareParameterSet fare;
	private final Set<Id<TransitLine>> cablecarLines = new HashSet<>();

	// --- state of the iteration ----------------------------------------------------------------------------------
	private final Set<Id<Person>> drivers = new HashSet<>();
	private final Map<Id<Vehicle>, Run> runs = new HashMap<>();
	private final Map<Id<Vehicle>, Id<TransitStopFacility>> lastArrival = new HashMap<>();
	/** The arrivals of each vehicle at each facility in its current run: the visit of a stop that a route passes twice. */
	private final Map<Id<Vehicle>, Map<Id<TransitStopFacility>, Integer>> visits = new HashMap<>();
	private final Map<Id<Person>, Integer> endedTrips = new HashMap<>();
	private final Map<Id<Person>, Trip> trips = new TreeMap<>(); // ordered: revenueByLine sums the open trips in this order
	private final Map<String, Double> closedRevenue = new TreeMap<>();
	private int chargedTrips;
	private int splitByKm;
	private int splitEqually;
	private int ridesWithoutLength;
	private int unreadableAges;

	@Inject
	public PtFareHandler(Scenario scenario, EventsManager events) {
		this.scenario = scenario;
		this.events = events;
		this.fare = ConfigUtils.addOrGetModule(scenario.getConfig(), CablecarConfigGroup.class).getFareParameters();
		Object spec = scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		if (spec instanceof CablecarSpecification specification) {
			specification.lines().forEach(line -> cablecarLines.add(CablecarIds.line(line.id())));
		}
	}

	/** The vehicle's line and route, from its driver's event. */
	private record Run(Id<TransitLine> line, Id<TransitRoute> route) {
	}

	private static final class Ride {
		final Id<TransitLine> line;
		final Id<TransitRoute> route;
		final Id<Vehicle> vehicle;
		final Id<TransitStopFacility> boarding;
		/** The visit of the boarding facility at which the ride boarded, 1 for the first. */
		final int boardingVisit;
		boolean open = true;
		double meters;

		Ride(Run run, Id<Vehicle> vehicle, Id<TransitStopFacility> boarding, int boardingVisit) {
			this.line = run.line;
			this.route = run.route;
			this.vehicle = vehicle;
			this.boarding = boarding;
			this.boardingVisit = boardingVisit;
		}
	}

	private static final class Trip {
		final List<Ride> rides = new ArrayList<>();
		double fare;
		double surcharge;
		Id<TransitLine> surchargeLine;
	}

	@Override
	public void reset(int iteration) {
		if (chargedTrips > 0 || ridesWithoutLength > 0) {
			LOG.info("pt fare of the iteration before: {} trips charged; revenue split by passenger-km for {} trips, "
					+ "equally for {} trips without passenger-km (fallback); {} rides without a route length; {} unreadable ages",
					chargedTrips, splitByKm, splitEqually, ridesWithoutLength, unreadableAges);
		}
		drivers.clear();
		runs.clear();
		lastArrival.clear();
		visits.clear();
		endedTrips.clear();
		trips.clear();
		closedRevenue.clear();
		chargedTrips = 0;
		splitByKm = 0;
		splitEqually = 0;
		ridesWithoutLength = 0;
		unreadableAges = 0;
	}

	/**
	 * The revenue of the iteration by transit line id, in the order of the ids; trips still open count with the rides
	 * they have. It does not change the state.
	 */
	public Map<String, Double> revenueByLine() {
		Map<String, Double> revenue = new TreeMap<>(closedRevenue);
		for (Trip trip : trips.values()) {
			book(trip, revenue, false);
		}
		return revenue;
	}

	@Override
	public void handleEvent(TransitDriverStartsEvent event) {
		drivers.add(event.getDriverId());
		runs.put(event.getVehicleId(), new Run(event.getTransitLineId(), event.getTransitRouteId()));
		visits.remove(event.getVehicleId());
	}

	@Override
	public void handleEvent(VehicleArrivesAtFacilityEvent event) {
		if (runs.containsKey(event.getVehicleId())) {
			lastArrival.put(event.getVehicleId(), event.getFacilityId());
			visits.computeIfAbsent(event.getVehicleId(), v -> new HashMap<>()).merge(event.getFacilityId(), 1, Integer::sum);
		}
	}

	@Override
	public void handleEvent(PersonEntersVehicleEvent event) {
		Run run = runs.get(event.getVehicleId());
		Id<Person> person = event.getPersonId();
		if (run == null || drivers.contains(person)) {
			return;
		}
		Trip trip = trips.computeIfAbsent(person, p -> new Trip());
		int tripIndex = endedTrips.getOrDefault(person, 0) + 1;
		if (trip.rides.isEmpty()) {
			trip.fare = fareOf(person);
			charge(event.getTime(), person, trip.fare, PURPOSE_FARE, tripIndex);
			if (trip.fare > 0) {
				chargedTrips++;
			}
		}
		Id<TransitStopFacility> boarding = lastArrival.get(event.getVehicleId());
		trip.rides.add(new Ride(run, event.getVehicleId(), boarding, visitOf(event.getVehicleId(), boarding)));
		if (cablecarLines.contains(run.line) && trip.surchargeLine == null) {
			trip.surchargeLine = run.line;
			trip.surcharge = fare.getCablecarSurcharge();
			charge(event.getTime(), person, trip.surcharge, PURPOSE_SURCHARGE, tripIndex);
		}
	}

	@Override
	public void handleEvent(PersonLeavesVehicleEvent event) {
		Trip trip = trips.get(event.getPersonId());
		if (trip == null) {
			return;
		}
		for (Ride ride : trip.rides) {
			if (ride.open && ride.vehicle.equals(event.getVehicleId())) {
				ride.open = false;
				ride.meters = metersOf(ride, lastArrival.get(ride.vehicle), true);
			}
		}
	}

	@Override
	public void handleEvent(ActivityStartEvent event) {
		Id<Person> person = event.getPersonId();
		if (TripStructureUtils.isStageActivityType(event.getActType()) || drivers.contains(person)) {
			return;
		}
		endedTrips.merge(person, 1, Integer::sum);
		Trip trip = trips.remove(person);
		if (trip != null) {
			book(trip, closedRevenue, true);
		}
	}

	// --- internals ---------------------------------------------------------------------------------------------

	private void charge(double time, Id<Person> person, double amount, String purpose, int tripIndex) {
		if (amount > 0) {
			events.processEvent(new PersonMoneyEvent(time, person, -amount, purpose, fare.getTransactionPartner(), "trip " + tripIndex));
		}
	}

	/** The general fare, or the fare of the class whose age range holds the person's age. */
	private double fareOf(Id<Person> personId) {
		if (fare.getFareClasses().isEmpty()) {
			return fare.getFare();
		}
		Integer age = ageOf(personId);
		if (age != null) {
			for (FareClassParameterSet fareClass : fare.getFareClasses()) {
				if (age >= fareClass.getMinAge() && age <= fareClass.getMaxAge()) {
					return fareClass.getFare();
				}
			}
		}
		return fare.getFare();
	}

	private Integer ageOf(Id<Person> personId) {
		Person person = scenario.getPopulation().getPersons().get(personId);
		Object age = person == null ? null : person.getAttributes().getAttribute(fare.getClassAttribute());
		if (age instanceof Number number) {
			return number.intValue();
		}
		if (age != null) {
			try {
				return Integer.parseInt(age.toString().trim());
			} catch (NumberFormatException e) {
				if (unreadableAges++ == 0) {
					LOG.warn("the attribute {} '{}' of person {} is not a whole number; the general fare applies", fare.getClassAttribute(),
							age, personId);
				}
			}
		}
		return null;
	}

	/** How often the vehicle has arrived at the facility in its current run: 1 at its first visit, 0 if never. */
	private int visitOf(Id<Vehicle> vehicle, Id<TransitStopFacility> facility) {
		Map<Id<TransitStopFacility>, Integer> v = visits.get(vehicle);
		return v == null || facility == null ? 0 : v.getOrDefault(facility, 0);
	}

	/**
	 * The meters from the boarding stop's link (excluded) to the alighting stop's link (included) along the route. The
	 * stops of the route are placed on the links in order, so a route that passes a link twice is read correctly, and the
	 * vehicle's arrivals count the visits of a facility, so a route that visits a stop twice is too: the boarding stop is
	 * the visit of the boarding facility at which the ride boarded, the alighting stop the visit of the alighting facility
	 * at which the vehicle stands now. {@code count} says whether a ride without a length is counted for the log.
	 */
	private double metersOf(Ride ride, Id<TransitStopFacility> alighting, boolean count) {
		double meters = routeMeters(ride, alighting, visitOf(ride.vehicle, alighting));
		if (meters < 0) {
			if (count) {
				ridesWithoutLength++;
			}
			return 0;
		}
		return meters;
	}

	/** The meters of the ride, or -1 if the route, a stop, a visit or a link is missing. */
	private double routeMeters(Ride ride, Id<TransitStopFacility> alighting, int alightingVisit) {
		TransitLine line = scenario.getTransitSchedule().getTransitLines().get(ride.line);
		TransitRoute route = line == null ? null : line.getRoutes().get(ride.route);
		if (route == null || route.getRoute() == null || ride.boarding == null || alighting == null) {
			return -1;
		}
		NetworkRoute networkRoute = route.getRoute();
		List<Id<Link>> links = new ArrayList<>();
		links.add(networkRoute.getStartLinkId());
		links.addAll(networkRoute.getLinkIds());
		links.add(networkRoute.getEndLinkId());
		// the position of every stop on the links, each searched from the position of the stop before
		int position = 0;
		int boardingPosition = -1;
		Map<Id<TransitStopFacility>, Integer> seen = new HashMap<>();
		for (TransitRouteStop stop : route.getStops()) {
			Id<TransitStopFacility> facility = stop.getStopFacility().getId();
			int visit = seen.merge(facility, 1, Integer::sum);
			Id<Link> stopLink = stop.getStopFacility().getLinkId();
			int at = stopLink == null ? -1 : indexFrom(links, stopLink, position);
			if (at < 0) {
				continue;
			}
			position = at;
			if (boardingPosition < 0) {
				if (facility.equals(ride.boarding) && visit == ride.boardingVisit) {
					boardingPosition = at;
				}
			} else if (facility.equals(alighting) && visit == alightingVisit) {
				double meters = 0;
				for (int i = boardingPosition + 1; i <= at; i++) {
					Link link = scenario.getNetwork().getLinks().get(links.get(i));
					if (link == null) {
						return -1;
					}
					meters += link.getLength();
				}
				return meters;
			}
		}
		return -1;
	}

	private static int indexFrom(List<Id<Link>> links, Id<Link> link, int from) {
		int i = links.subList(from, links.size()).indexOf(link);
		return i < 0 ? -1 : from + i;
	}

	/** Adds the revenue of a trip to the lines; {@code count} says whether the split statistics count it. */
	private void book(Trip trip, Map<String, Double> revenue, boolean count) {
		if (trip.rides.isEmpty()) {
			return;
		}
		// a ride still on board counts up to the last facility its vehicle arrived at
		double[] meters = new double[trip.rides.size()];
		double total = 0;
		for (int i = 0; i < meters.length; i++) {
			Ride ride = trip.rides.get(i);
			meters[i] = ride.open ? metersOf(ride, lastArrival.get(ride.vehicle), false) : ride.meters;
			total += meters[i];
		}
		boolean byKm = total > 0;
		if (count) {
			if (byKm) {
				splitByKm++;
			} else {
				splitEqually++;
			}
		}
		for (int i = 0; i < meters.length; i++) {
			double share = byKm ? meters[i] / total : 1.0 / meters.length;
			revenue.merge(trip.rides.get(i).line.toString(), trip.fare * share, Double::sum);
		}
		if (trip.surchargeLine != null) {
			revenue.merge(trip.surchargeLine.toString(), trip.surcharge, Double::sum);
		}
	}
}
