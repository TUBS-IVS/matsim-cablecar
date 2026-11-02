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

package org.matsim.contrib.cablecar.costs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.inject.Inject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.api.core.v01.events.handler.PersonEntersVehicleEventHandler;
import org.matsim.api.core.v01.events.handler.PersonLeavesVehicleEventHandler;
import org.matsim.api.core.v01.events.handler.TransitDriverStartsEventHandler;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.api.core.v01.population.Person;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.api.experimental.events.handler.VehicleArrivesAtFacilityEventHandler;
import org.matsim.core.api.experimental.events.handler.VehicleDepartsAtFacilityEventHandler;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * Turns the events of one iteration into the operation of every transit line, cable car or bus (design section 12.4):
 * vehicle-km, vehicle-hours, the peak number of vehicles in service at once, passengers and passenger-km. It only
 * observes. State is cleared by {@link #startIteration}, not by {@code reset}.
 *
 * <p>A run starts with the {@link TransitDriverStartsEvent} of a vehicle. Its position is the stop it arrived at last. Its
 * distance is the length of the route's network links from its first stop to that stop, counted like the fare handler counts
 * a ride (the first stop's link excluded, the last stop's link included); no link events are needed, and a deterministic
 * engine may not send them. Its hours are the last arrival after its first departure minus that departure, the same
 * definition as the cabin-hours of {@code CablecarOperationAnalysis}, and its time in service is the same interval, so the
 * peak is the largest number of such intervals that overlap. A passenger is a person who enters the vehicle and is not its
 * driver; the passenger-km of a ride run from the stop where the person boarded to the stop where they left, or to the last
 * stop the vehicle reached if they are still on board when the iteration ends. Passengers are persons of the simulation:
 * companions of a sample below 100 % are not in the events of a bus, and the cost model scales the numbers of a bus line
 * with the sample size.
 */
public final class TransitOperationAnalysis implements TransitDriverStartsEventHandler, VehicleArrivesAtFacilityEventHandler,
		VehicleDepartsAtFacilityEventHandler, PersonEntersVehicleEventHandler, PersonLeavesVehicleEventHandler {

	private static final Logger LOG = LogManager.getLogger(TransitOperationAnalysis.class);

	private static final double SECONDS_PER_HOUR = 3600.0;

	/**
	 * The operation of one transit line in one iteration.
	 *
	 * @param mode the transport mode of the line's first run summary
	 * @param lineId the id of the transit line
	 * @param vehicleKm sum over the runs of the distance from the first stop to the last stop reached
	 * @param vehicleHours sum over the runs of the last arrival after the first departure minus the first departure
	 * @param peakVehicles the most runs in service at once
	 * @param passengers persons who boarded, drivers excluded
	 * @param passengerKm sum over the rides of the distance ridden
	 */
	public record LineOperation(String mode, String lineId, double vehicleKm, double vehicleHours, int peakVehicles,
			int passengers, double passengerKm) {
	}

	/** The stops of a route with their distance from the first stop. */
	private record RouteGeometry(String mode, List<Id<TransitStopFacility>> facilities, double[] cumulativeMeters) {
	}

	/** A run that is over or still going: what the line sums need. */
	private record Summary(String lineId, String mode, double km, double hours, double start, double end, int passengers,
			double passengerKm) {
	}

	private final Scenario scenario;
	private final Map<String, RouteGeometry> geometries = new HashMap<>();
	private final Map<Id<Vehicle>, Run> runs = new TreeMap<>(); // ordered by vehicle id: the float sums are then the same live and in a re-analysis
	private final List<Summary> finished = new ArrayList<>();
	private int unmatchedArrivals;
	private int stopsWithoutPosition;
	private int routesWithoutNetworkRoute;

	@Inject
	public TransitOperationAnalysis(Scenario scenario) {
		this.scenario = scenario;
	}

	/** Clears all state; the events of the iteration follow. */
	public void startIteration(int iteration) {
		runs.clear();
		finished.clear();
		unmatchedArrivals = 0;
	}

	/** The operation of the events since {@link #startIteration}, lines in the order of their ids. It does not change the state. */
	public List<LineOperation> finish() {
		List<Summary> all = new ArrayList<>(finished);
		runs.values().forEach(run -> all.add(run.summary()));
		if (unmatchedArrivals > 0) {
			LOG.warn("transit operation analysis: {} arrivals at a facility that is not ahead on the route of the vehicle were ignored",
					unmatchedArrivals);
		}
		Map<String, List<Summary>> byLine = new TreeMap<>();
		for (Summary s : all) {
			byLine.computeIfAbsent(s.lineId(), l -> new ArrayList<>()).add(s);
		}
		List<LineOperation> result = new ArrayList<>();
		byLine.forEach((line, list) -> {
			double km = 0;
			double hours = 0;
			int passengers = 0;
			double passengerKm = 0;
			for (Summary s : list) {
				km += s.km();
				hours += s.hours();
				passengers += s.passengers();
				passengerKm += s.passengerKm();
			}
			result.add(new LineOperation(list.getFirst().mode(), line, km, hours, peak(list), passengers, passengerKm));
		});
		return result;
	}

	/** The largest number of intervals that overlap; an interval that ends at a time is over when another starts then. */
	private static int peak(List<Summary> runs) {
		List<double[]> points = new ArrayList<>();
		for (Summary s : runs) {
			if (!Double.isNaN(s.start()) && !Double.isNaN(s.end())) {
				points.add(new double[] { s.start(), 1 });
				points.add(new double[] { s.end(), -1 });
			}
		}
		points.sort(Comparator.<double[]>comparingDouble(p -> p[0]).thenComparingDouble(p -> p[1]));
		int now = 0;
		int peak = 0;
		for (double[] p : points) {
			now += (int) p[1];
			peak = Math.max(peak, now);
		}
		return peak;
	}

	// --- events --------------------------------------------------------------------------------------------------

	@Override
	public void handleEvent(TransitDriverStartsEvent event) {
		Run old = runs.remove(event.getVehicleId());
		if (old != null) {
			finished.add(old.summary());
		}
		TransitLine line = scenario.getTransitSchedule().getTransitLines().get(event.getTransitLineId());
		TransitRoute route = line == null ? null : line.getRoutes().get(event.getTransitRouteId());
		if (route == null) {
			LOG.warn("transit operation analysis: the vehicle {} drives the unknown route {} of line {}; it is ignored",
					event.getVehicleId(), event.getTransitRouteId(), event.getTransitLineId());
			return;
		}
		String lineId = event.getTransitLineId().toString();
		runs.put(event.getVehicleId(), new Run(lineId, event.getDriverId(),
				geometries.computeIfAbsent(lineId + "/" + route.getId(), k -> buildGeometry(route))));
	}

	@Override
	public void handleEvent(VehicleArrivesAtFacilityEvent event) {
		Run run = runs.get(event.getVehicleId());
		if (run == null) {
			return;
		}
		int next = run.nextStopOf(event.getFacilityId());
		if (next < 0) {
			unmatchedArrivals++;
			return;
		}
		run.stop = next;
		if (!Double.isNaN(run.firstDeparture)) {
			run.lastArrival = event.getTime();
		}
	}

	@Override
	public void handleEvent(VehicleDepartsAtFacilityEvent event) {
		Run run = runs.get(event.getVehicleId());
		if (run != null && Double.isNaN(run.firstDeparture)) {
			run.firstDeparture = event.getTime();
		}
	}

	@Override
	public void handleEvent(PersonEntersVehicleEvent event) {
		Run run = runs.get(event.getVehicleId());
		if (run != null && !run.driver.equals(event.getPersonId())) {
			run.aboard.put(event.getPersonId(), Math.max(run.stop, 0));
			run.passengers++;
		}
	}

	@Override
	public void handleEvent(PersonLeavesVehicleEvent event) {
		Run run = runs.get(event.getVehicleId());
		Integer boarded = run == null ? null : run.aboard.remove(event.getPersonId());
		if (run != null && boarded != null) {
			run.passengerMeters += run.metersBetween(boarded, Math.max(run.stop, 0));
		}
	}

	// --- internals ---------------------------------------------------------------------------------------------

	/** The positions of the stops on the links of the network route, found in order, as the fare handler finds them. */
	private RouteGeometry buildGeometry(TransitRoute route) {
		List<TransitRouteStop> stops = route.getStops();
		List<Id<TransitStopFacility>> facilities = new ArrayList<>();
		double[] cumulative = new double[stops.size()];
		stops.forEach(s -> facilities.add(s.getStopFacility().getId()));
		NetworkRoute networkRoute = route.getRoute();
		if (networkRoute == null) {
			routesWithoutNetworkRoute++;
			LOG.warn("transit operation analysis: route {} has no network route, so its vehicle-km are 0 ({} such routes so far)",
					route.getId(), routesWithoutNetworkRoute);
			return new RouteGeometry(route.getTransportMode(), facilities, cumulative);
		}
		Network network = scenario.getNetwork();
		List<Id<Link>> links = new ArrayList<>();
		links.add(networkRoute.getStartLinkId());
		links.addAll(networkRoute.getLinkIds());
		links.add(networkRoute.getEndLinkId());
		double[] along = new double[links.size()];
		for (int j = 1; j < links.size(); j++) {
			Link link = network.getLinks().get(links.get(j));
			along[j] = along[j - 1] + (link == null ? 0 : link.getLength());
		}
		int position = 0;
		double origin = Double.NaN;
		double last = 0;
		for (int i = 0; i < stops.size(); i++) {
			Id<Link> stopLink = stops.get(i).getStopFacility().getLinkId();
			int at = stopLink == null ? -1 : links.subList(position, links.size()).indexOf(stopLink);
			if (at < 0) {
				stopsWithoutPosition++;
				if (stopsWithoutPosition == 1) {
					LOG.warn("transit operation analysis: stop {} of route {} is not on the route's links; its distance is taken from the stop before",
							i, route.getId());
				}
				cumulative[i] = last;
				continue;
			}
			position += at;
			if (Double.isNaN(origin)) {
				origin = along[position];
			}
			last = along[position] - origin;
			cumulative[i] = last;
		}
		return new RouteGeometry(route.getTransportMode(), facilities, cumulative);
	}

	/** One vehicle on one departure. */
	private static final class Run {
		final String lineId;
		final Id<Person> driver;
		final RouteGeometry geometry;
		final Map<Id<Person>, Integer> aboard = new TreeMap<>(); // ordered: the float sum in summary() is the same live and re-analysed
		int stop = -1;
		double firstDeparture = Double.NaN;
		double lastArrival = Double.NaN;
		int passengers;
		double passengerMeters;

		Run(String lineId, Id<Person> driver, RouteGeometry geometry) {
			this.lineId = lineId;
			this.driver = driver;
			this.geometry = geometry;
		}

		/** The first stop after the current one that is this facility, or -1. */
		int nextStopOf(Id<TransitStopFacility> facility) {
			for (int i = stop + 1; i < geometry.facilities().size(); i++) {
				if (geometry.facilities().get(i).equals(facility)) {
					return i;
				}
			}
			return -1;
		}

		double metersBetween(int from, int to) {
			double[] c = geometry.cumulativeMeters();
			return to < from || to >= c.length ? 0 : c[to] - c[from];
		}

		Summary summary() {
			double meters = stop < 0 ? 0 : geometry.cumulativeMeters()[stop];
			double rideMeters = passengerMeters;
			for (int boarded : aboard.values()) {
				rideMeters += metersBetween(boarded, Math.max(stop, 0));
			}
			boolean timed = !Double.isNaN(firstDeparture) && !Double.isNaN(lastArrival);
			return new Summary(lineId, geometry.mode(), meters / 1000.0,
					timed ? (lastArrival - firstDeparture) / SECONDS_PER_HOUR : 0, timed ? firstDeparture : Double.NaN,
					timed ? lastArrival : Double.NaN, passengers, rideMeters / 1000.0);
		}
	}
}
