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
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.api.core.v01.events.handler.PersonLeavesVehicleEventHandler;
import org.matsim.api.core.v01.events.handler.TransitDriverStartsEventHandler;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.api.experimental.events.handler.VehicleArrivesAtFacilityEventHandler;
import org.matsim.core.api.experimental.events.handler.VehicleDepartsAtFacilityEventHandler;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

import com.google.inject.Inject;

/**
 * The pt visits at the feeder stops and their alightings (design sections 5 and 9). It only observes. State is cleared by
 * {@link #startIteration}, not by {@code reset}.
 *
 * <p>A {@link VehicleArrivesAtFacilityEvent} at a feeder stop opens a visit; the vehicle's next
 * {@link VehicleDepartsAtFacilityEvent} at that stop closes it. Every {@link PersonLeavesVehicleEvent} of a non-driver from
 * the vehicle while the visit is open adds one alighting, unscaled. The line and route of a visit come from the vehicle's
 * latest {@link TransitDriverStartsEvent}, else from the schedule's departures; a visit of a vehicle found in neither is
 * dropped and counted. The schedule fallback keeps one line and route per vehicle: for a vehicle whose departures span
 * more than one line or route it is the last departure in schedule order, and the constructor logs how many vehicles
 * that concerns. In MATSim a vehicle departs from a stop before it arrives at the next, so a visit left open by an
 * arrival elsewhere stays open (departure NaN).
 */
public final class FeederVisitAnalysis implements TransitDriverStartsEventHandler, VehicleArrivesAtFacilityEventHandler,
		VehicleDepartsAtFacilityEventHandler, PersonLeavesVehicleEventHandler {

	private static final Logger LOG = LogManager.getLogger(FeederVisitAnalysis.class);

	/** One stop visit (§5); departure NaN while the visit is open; alighting = persons of the simulation, drivers excluded. */
	public record Visit(Id<TransitStopFacility> stop, Id<Vehicle> vehicle, Id<TransitLine> line, Id<TransitRoute> route,
			double arrival, double departure, int alighting) {
	}

	private record LineRoute(Id<TransitLine> line, Id<TransitRoute> route) {
	}

	/** A visit while the iteration runs; departure and alighting change until it closes. */
	private static final class OpenVisit {
		final Id<TransitStopFacility> stop;
		final Id<Vehicle> vehicle;
		final LineRoute lineRoute;
		final double arrival;
		double departure = Double.NaN;
		int alighting;

		OpenVisit(Id<TransitStopFacility> stop, Id<Vehicle> vehicle, LineRoute lineRoute, double arrival) {
			this.stop = stop;
			this.vehicle = vehicle;
			this.lineRoute = lineRoute;
			this.arrival = arrival;
		}

		Visit toVisit() {
			return new Visit(stop, vehicle, lineRoute.line(), lineRoute.route(), arrival, departure, alighting);
		}
	}

	private static final Comparator<Visit> ORDER = Comparator.comparingDouble(Visit::arrival)
			.thenComparing(v -> v.stop().toString())
			.thenComparing(v -> v.vehicle().toString());

	private final FeederStops feederStops;
	private final Map<Id<Vehicle>, LineRoute> scheduleLines = new HashMap<>();

	private final Set<Id<Person>> drivers = new HashSet<>();
	private final Map<Id<Vehicle>, LineRoute> driverLines = new HashMap<>();
	/** Every visit of the iteration, open or closed, in the order in which they opened. */
	private final List<OpenVisit> visits = new ArrayList<>();
	/** The open visit of each vehicle. */
	private final Map<Id<Vehicle>, OpenVisit> openVisits = new HashMap<>();
	private int linesFromDriverEvents;
	private int linesFromSchedule;
	private int droppedVisits;

	/** Finds the feeder stops with scenario.getConfig().transitRouter().getMaxBeelineWalkConnectionDistance(). */
	@Inject
	public FeederVisitAnalysis(CablecarServiceIndex index, Scenario scenario) {
		this.feederStops = FeederStops.find(scenario.getTransitSchedule(), index,
				scenario.getConfig().transitRouter().getMaxBeelineWalkConnectionDistance());
		Set<Id<Vehicle>> ambiguous = new HashSet<>();
		for (TransitLine line : scenario.getTransitSchedule().getTransitLines().values()) {
			for (TransitRoute route : line.getRoutes().values()) {
				for (Departure departure : route.getDepartures().values()) {
					if (departure.getVehicleId() != null) {
						LineRoute lineRoute = new LineRoute(line.getId(), route.getId());
						LineRoute before = scheduleLines.put(departure.getVehicleId(), lineRoute);
						if (before != null && !before.equals(lineRoute)) {
							ambiguous.add(departure.getVehicleId());
						}
					}
				}
			}
		}
		LOG.info("schedule fallback for the line of a feeder stop visit: {} vehicles, {} of them with departures on more "
				+ "than one line or route (the last departure is kept)", scheduleLines.size(), ambiguous.size());
	}

	/** The feeder stops found at construction, with their radius. */
	public FeederStops feederStops() {
		return feederStops;
	}

	/** Clears all state; the events of the iteration follow. */
	public void startIteration(int iteration) {
		drivers.clear();
		driverLines.clear();
		visits.clear();
		openVisits.clear();
		linesFromDriverEvents = 0;
		linesFromSchedule = 0;
		droppedVisits = 0;
	}

	/** The visits since startIteration, open ones included, by arrival, then stop id, then vehicle id; does not change the state. */
	public List<Visit> finish() {
		LOG.info("transit line of the {} feeder stop visits: {} from driver events, {} from the schedule (fallback); "
				+ "{} dropped, {} still open", visits.size(), linesFromDriverEvents, linesFromSchedule, droppedVisits,
				openVisits.size());
		if (droppedVisits > 0) {
			LOG.warn("{} visits at feeder stops by vehicles without a driver event or a scheduled departure were dropped",
					droppedVisits);
		}
		return visits.stream().map(OpenVisit::toVisit).sorted(ORDER).toList();
	}

	// --- events --------------------------------------------------------------------------------------------------

	@Override
	public void handleEvent(TransitDriverStartsEvent event) {
		drivers.add(event.getDriverId());
		driverLines.put(event.getVehicleId(), new LineRoute(event.getTransitLineId(), event.getTransitRouteId()));
	}

	@Override
	public void handleEvent(VehicleArrivesAtFacilityEvent event) {
		if (!feederStops.isFeederStop(event.getFacilityId())) {
			return;
		}
		LineRoute lineRoute = lineRouteOf(event.getVehicleId());
		if (lineRoute == null) {
			droppedVisits++;
			return;
		}
		OpenVisit visit = new OpenVisit(event.getFacilityId(), event.getVehicleId(), lineRoute, event.getTime());
		visits.add(visit);
		openVisits.put(event.getVehicleId(), visit);
	}

	@Override
	public void handleEvent(VehicleDepartsAtFacilityEvent event) {
		OpenVisit visit = openVisits.get(event.getVehicleId());
		if (visit != null && visit.stop.equals(event.getFacilityId())) {
			visit.departure = event.getTime();
			openVisits.remove(event.getVehicleId());
		}
	}

	@Override
	public void handleEvent(PersonLeavesVehicleEvent event) {
		OpenVisit visit = openVisits.get(event.getVehicleId());
		if (visit == null || drivers.contains(event.getPersonId())) {
			return;
		}
		visit.alighting++;
	}

	private LineRoute lineRouteOf(Id<Vehicle> vehicle) {
		LineRoute lineRoute = driverLines.get(vehicle);
		if (lineRoute != null) {
			linesFromDriverEvents++;
			return lineRoute;
		}
		lineRoute = scheduleLines.get(vehicle);
		if (lineRoute != null) {
			linesFromSchedule++;
		}
		return lineRoute;
	}
}
