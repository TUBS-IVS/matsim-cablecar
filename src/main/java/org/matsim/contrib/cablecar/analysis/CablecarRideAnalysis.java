/* *********************************************************************** *
 * project: org.matsim.*                                                   *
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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import com.google.inject.Inject;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityEndEvent;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.PersonDepartureEvent;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.api.core.v01.events.handler.ActivityEndEventHandler;
import org.matsim.api.core.v01.events.handler.ActivityStartEventHandler;
import org.matsim.api.core.v01.events.handler.PersonDepartureEventHandler;
import org.matsim.api.core.v01.events.handler.PersonEntersVehicleEventHandler;
import org.matsim.api.core.v01.events.handler.PersonLeavesVehicleEventHandler;
import org.matsim.api.core.v01.events.handler.TransitDriverStartsEventHandler;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEventHandler;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEventHandler;
import org.matsim.contrib.cablecar.qsim.Companions;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.CablecarService;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.RouteTemplate;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.StopTemplate;
import org.matsim.core.api.experimental.events.AgentWaitingForPtEvent;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.handler.AgentWaitingForPtEventHandler;
import org.matsim.core.api.experimental.events.handler.VehicleArrivesAtFacilityEventHandler;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * Turns the live event stream of one iteration into the cable car rides with their trip context (design section 5): the
 * access and egress category of every ride, its OD and passenger-km, and the number of pt trips. It only observes.
 * State is cleared by {@link #startIteration}, not by {@code reset}.
 *
 * <p>A trip opens at the end of an activity that is not a stage activity and closes at the start of the next one; its
 * index is the person's count of such activity ends in the iteration. Every departure adds a leg to the open trip.
 * Entering a vehicle with a known transit line marks the current leg as a transit ride on that line; the line comes
 * from the vehicle's latest {@link TransitDriverStartsEvent}, else from the schedule's departures. A cable car ride is
 * the entry into a cabin by a person whose latest {@link AgentWaitingForPtEvent} was at a facility of the cabin's
 * route, where v1 counts a boarding. It alights at the facility at which the cabin last arrived. The drivers' events
 * and the events of persons without an open trip are ignored.
 *
 * <p>Access and egress are resolved when the trip closes, or in {@link #finish} for the trips still open: the transit
 * line of the nearest transit ride before (after) the ride within the trip, else the leg mode of the leg directly
 * before (after) it, else {@link #UNKNOWN}. An open trip has the egress {@link #UNKNOWN}, and so has a ride with no leg
 * before it.
 *
 * <p>Rides count only inside an open trip, and any entry into a vehicle consumes the stored wait of the person.
 *
 * <p>The feeder of a queue entry (stop chart design, section 5) is recorded at every {@link AgentWaitingForPtEvent} at
 * a cable car facility during an open trip, under the person, the facility and the event time, the fields of a
 * {@link PassengerRow}; so entries that never board have one too. It comes from the same scan as the access category,
 * so for an entry that boards it is the ride's access category: the transit line of the nearest transit ride before the
 * current leg, with the vehicle entered on it and the time of the person's {@link PersonLeavesVehicleEvent} from that
 * vehicle while that ride was the trip's last leg; else the leg mode directly before; else {@link Feeder#NONE}. A
 * {@code COMPANIONS_JOINED} that is not dropped copies the agent's latest queue entry of the trip, if it was at that
 * facility, to each companion {@code <agent>#c<k>} that it accepts, under the agent's entry time, which the companion's
 * passenger row carries. The records are cleared by {@link #startIteration} and kept by {@link #finish}.
 *
 * <p>The mode of a trip is, in this order: {@link #CABLECAR} with a cable car ride, {@link #PT} with a transit ride,
 * {@code walk} if all its legs are walk legs, else the routing mode of its first leg (its leg mode if that is missing),
 * {@link #UNKNOWN} without legs. The mode before of a cable car trip is the mode of the same trip, by person and trip index,
 * in the baseline. By default the baseline holds the mode of every trip of the first iteration {@link #startIteration} is
 * called with, the trips still open at its end included; it is frozen at the next {@link #startIteration} and never cleared.
 * In the first iteration every cable car trip counts as {@link #CABLECAR}. With {@code cablecar.evaluation.modeShiftBaselineTrips}
 * the baseline is instead the {@code main_mode} of the trips of a reference run's {@code output_trips.csv.gz}, by
 * {@code person} and {@code trip_number}, read once, and the first iteration has no exception. A trip missing from the
 * baseline counts as {@link #UNKNOWN}; {@link #finish} logs how many were found.
 *
 * <p>Below a sample size of 100 % the companions of an agent (§11.2) ride too. A group joins at
 * {@code COMPANIONS_JOINED} during the agent's open trip, on the leg on which the agent waits. A companion's ride starts
 * when the visit of the cabin in which its boarding service started closes, at its virtual service end, as in
 * {@link CablecarEventsAnalysis}; it alights at the stop of its alighting service, at that service's virtual end. Its
 * access, egress and mode before are those of its agent's ride on that leg. Companion rides count in the rides,
 * passenger-km, transfers, OD, boardings and alightings. Companions are drawn per leg, so a companion trip is defined
 * by the agent's first cable car leg: an agent's cable car trip of a line weighs 1 + the companions of the first cable
 * car leg of the trip, in {@link LineRides#cablecarTrips()} and in the trips by mode before, with the agent's mode
 * before. The two counts therefore agree. If only the companions rode, because the agent never boarded, their rides
 * count but the trip does not, so the rides can exceed the trips. Companions do not change the mode of the agent's trip
 * or the pt trips, and the pt trip share uses {@link LineRides#agentCablecarTrips()}, a ratio of the sample. Companion
 * events that match nothing are counted in {@link #unmatchedCompanionEvents()} and logged by {@link #finish}.
 */
public final class CablecarRideAnalysis implements TransitDriverStartsEventHandler, AgentWaitingForPtEventHandler,
		PersonDepartureEventHandler, PersonEntersVehicleEventHandler, PersonLeavesVehicleEventHandler,
		VehicleArrivesAtFacilityEventHandler, ActivityEndEventHandler, ActivityStartEventHandler,
		CablecarPassengerServiceEventHandler, CablecarStopVisitClosedEventHandler {

	private static final Logger LOG = LogManager.getLogger(CablecarRideAnalysis.class);

	/** The category of an access or egress that is not known, and the OD station of a ride still on board. */
	public static final String UNKNOWN = "unknown";
	/** The mode of a trip with a ride on a cable car line. */
	public static final String CABLECAR = "cablecar";
	/** The mode of a trip with transit rides but none on a cable car line. */
	public static final String PT = "pt";
	private static final String WALK = "walk";
	private static final String NON_NETWORK_WALK = "non_network_walk";

	/**
	 * The rides of one iteration. Lines come in the order of their first route in the service index, facilities in the
	 * order of the index (every facility, zeros included), OD by route, boarding stop and alighting stop, with the
	 * alighting station {@link #UNKNOWN} last.
	 *
	 * @param ptTrips trips with at least one transit ride, cable car rides included
	 */
	public record Result(int ptTrips, List<LineRides> lines, List<FacilityRides> facilities, List<OdRides> od) {
	}

	/**
	 * The rides of one cable car line.
	 *
	 * @param rides persons entering a cabin of the line at one of its facilities, companions included
	 * @param passengerKm sum over the rides of the length between boarding and alighting stop; 0 for rides still on board
	 * @param ridesWithTransfer rides whose access or egress category is a transit line
	 * @param cablecarTrips trips with at least one ride on this line; below a sample size of 1 each agent trip weighs
	 *            1 + the companions of its first cable car leg (§11.2)
	 * @param tripsByModeBefore the cable car trips, weighted as {@code cablecarTrips}, by the mode of the same trip in
	 *            the baseline (the first iteration of the run, or the reference run's trips); they sum to
	 *            {@code cablecarTrips}
	 * @param agentCablecarTrips the agents' trips with at least one ride on this line, unweighted: the numerator of the
	 *            pt trip share, whose denominator counts agents only
	 */
	public record LineRides(String lineId, int rides, double passengerKm, int ridesWithTransfer, int cablecarTrips,
			Map<String, Integer> tripsByModeBefore, int agentCablecarTrips) {
	}

	/**
	 * The rides at one stop facility, that is one station and direction.
	 *
	 * @param accessByCategory the boardings here by access category, a {@link TreeMap}
	 * @param egressByCategory the alightings here by egress category, a {@link TreeMap}
	 * @param boardingsPerBin boardings by {@code floor(time / binSeconds)} ({@code cablecar.evaluation.binMinutes})
	 * @param alightingsPerBin alightings by {@code floor(time / binSeconds)}
	 */
	public record FacilityRides(String lineId, String routeId, String stationId, Id<TransitStopFacility> facilityId,
			int boardings, int alightings, int boardingsWithTransitAccess, int alightingsWithTransitEgress,
			Map<String, Integer> accessByCategory, Map<String, Integer> egressByCategory,
			SortedMap<Integer, Integer> boardingsPerBin, SortedMap<Integer, Integer> alightingsPerBin) {
	}

	/** The rides between two stations of a route; {@code toStation} is {@link #UNKNOWN} for rides still on board. */
	public record OdRides(String lineId, String routeId, String fromStation, String toStation, int rides, double passengerKm) {
	}

	/**
	 * The feeder of a queue entry (stop chart design §5): a transit line with its vehicle and leaving time, or a leg mode.
	 *
	 * @param category the transit line id, else the leg mode, else {@link #UNKNOWN}
	 * @param transit whether {@code category} is a transit line
	 * @param vehicle the vehicle of the transit line's ride, {@code null} for a mode
	 * @param left the time the person left that vehicle; {@code NaN} for a mode, and for a transit line whose
	 *            {@link PersonLeavesVehicleEvent} was not seen
	 */
	public record Feeder(String category, boolean transit, Id<Vehicle> vehicle, double left) {
		/** No record: category UNKNOWN, no vehicle, left NaN. */
		public static final Feeder NONE = new Feeder(CablecarRideAnalysis.UNKNOWN, false, null, Double.NaN);
	}

	private final CablecarServiceIndex index;
	/** Width of the boarding and alighting bins, in seconds. */
	private final int binSeconds;
	/** Route templates by route id, in the order of the index. */
	private final Map<String, RouteTemplate> routes = new LinkedHashMap<>();
	/** Per route id: element k is the length in meters from stop 0 to stop k along the route. */
	private final Map<String, double[]> metersFromFirstStop = new HashMap<>();
	/** The schedule's departure-to-vehicle mapping, the fallback for the line of a vehicle. */
	private final Map<Id<Vehicle>, Id<TransitLine>> scheduleLines = new HashMap<>();

	// --- state of the iteration ----------------------------------------------------------------------------------
	private final Set<Id<Person>> drivers = new HashSet<>();
	private final Map<Id<Vehicle>, Id<TransitLine>> driverLines = new HashMap<>();
	private final Map<Id<Vehicle>, Id<TransitStopFacility>> lastCabinArrival = new HashMap<>();
	/** Companions who joined and have not started boarding, by id, leg and facility (§11.2). */
	private final Map<CompanionAtStop, CompanionBoarding> companionsWaiting = new HashMap<>();
	/** Companions in boarding service, by cabin visit, in the order in which they started. */
	private final Map<CabinVisit, List<CompanionBoarding>> companionsInService = new HashMap<>();
	/** Companion rides on board, by companion id, leg and cabin. */
	private final Map<CompanionInCabin, Ride> companionsOnBoard = new HashMap<>();
	private final Map<Id<Person>, Integer> tripCounts = new HashMap<>();
	/** In the order in which they opened, so that the sums do not depend on hashing. */
	private final Map<Id<Person>, Trip> openTrips = new LinkedHashMap<>();
	/** Closed trips with at least one cable car ride, in the order in which they closed. */
	private final List<Trip> closedCablecarTrips = new ArrayList<>();
	private int closedPtTrips;
	/**
	 * The feeder of every queue entry at a cable car facility, companions included. Concurrent, because
	 * {@link #feederOf} is read from other event handlers, which a parallel events manager may run on other threads.
	 */
	private final Map<QueueEntry, Feeder> feeders = new ConcurrentHashMap<>();
	/** Feeders recorded at the agents' queue entries and copied to companions. */
	private int agentFeeders;
	private int companionFeeders;
	/** Companions of an accepted group whose agent had no queue entry at that stop in the trip: no feeder. */
	private int companionsWithoutFeeder;
	/** Waits at a cable car facility outside an open trip, which record no feeder. */
	private int queueEntriesWithoutTrip;
	/**
	 * Mode of every trip of the first iteration, by person and trip index, filled while that iteration runs; or the modes of
	 * the reference run's trips.
	 */
	private final Map<TripKey, String> baseline = new HashMap<>();
	private boolean baselineStarted;
	private boolean buildingBaseline;
	/** Cable car trips of {@link #finish} whose mode before the baseline has, and those it lacks. */
	private int baselineFound;
	private int baselineMissing;
	private int linesFromDriverEvents;
	private int linesFromSchedule;
	private int unmatchedCompanionEvents;

	@Inject
	public CablecarRideAnalysis(CablecarServiceIndex index, Scenario scenario, AnalysisSettings settings) {
		this.index = index;
		this.binSeconds = settings.binSeconds();
		settings.modeShiftBaselineTrips().ifPresent(trips -> {
			baseline.putAll(readReferenceTrips(trips));
			baselineStarted = true;
			LOG.info("the mode before comes from the {} trips of the reference run {}", baseline.size(), trips);
		});
		for (RouteTemplate route : index.routes()) {
			routes.put(route.routeId(), route);
			List<StopTemplate> stops = route.stops();
			double[] meters = new double[stops.size()];
			for (int k = 1; k < stops.size(); k++) {
				Id<Link> linkId = CablecarIds.link(route.routeId(), k);
				Link link = scenario.getNetwork().getLinks().get(linkId);
				if (link == null) {
					throw new IllegalStateException("network has no link " + linkId + " for the section from "
							+ stops.get(k - 1).stationId() + " to " + stops.get(k).stationId() + " of route " + route.routeId());
				}
				meters[k] = meters[k - 1] + link.getLength();
			}
			metersFromFirstStop.put(route.routeId(), meters);
		}
		for (TransitLine line : scenario.getTransitSchedule().getTransitLines().values()) {
			for (TransitRoute route : line.getRoutes().values()) {
				for (Departure departure : route.getDepartures().values()) {
					if (departure.getVehicleId() != null) {
						scheduleLines.put(departure.getVehicleId(), line.getId());
					}
				}
			}
		}
	}

	/** Clears all state; the events of the iteration follow. */
	public void startIteration(int iteration) {
		if (buildingBaseline) {
			for (Trip trip : openTrips.values()) {
				baseline.put(new TripKey(trip.person, trip.index), trip.mode());
			}
			buildingBaseline = false;
			LOG.info("mode baseline of {} trips frozen", baseline.size());
		}
		if (!baselineStarted) {
			baselineStarted = true;
			buildingBaseline = true;
			LOG.info("the first iteration of the run is {}: its trips are the baseline of the mode before", iteration);
		}
		drivers.clear();
		driverLines.clear();
		lastCabinArrival.clear();
		companionsWaiting.clear();
		companionsInService.clear();
		companionsOnBoard.clear();
		tripCounts.clear();
		openTrips.clear();
		closedCablecarTrips.clear();
		closedPtTrips = 0;
		feeders.clear();
		agentFeeders = 0;
		companionFeeders = 0;
		companionsWithoutFeeder = 0;
		queueEntriesWithoutTrip = 0;
		linesFromDriverEvents = 0;
		linesFromSchedule = 0;
		unmatchedCompanionEvents = 0;
	}

	/**
	 * Companion events since {@link #startIteration} that match nothing and are dropped (§11.2): a
	 * {@code COMPANIONS_JOINED} without an open trip of the agent or at a stop that is not a cable car facility, a
	 * companion who joined twice at one stop, a companion boarding without a group, a companion whose boarding visit
	 * belongs to another route, and a companion alighting that is not on board or not at a stop of its route.
	 */
	public int unmatchedCompanionEvents() {
		return unmatchedCompanionEvents;
	}

	/**
	 * The rides of the events since {@link #startIteration}. The trips still open count with the egress
	 * {@link #UNKNOWN}. It does not change the state.
	 */
	public Result finish() {
		LOG.info("transit line of the vehicles entered: {} from driver events, {} from the schedule (fallback); "
				+ "{} unmatched companion events (dropped)", linesFromDriverEvents, linesFromSchedule,
				unmatchedCompanionEvents);
		if (unmatchedCompanionEvents > 0) {
			LOG.warn("{} companion events matched no agent trip or companion and were dropped", unmatchedCompanionEvents);
		}
		LOG.info("feeders recorded at {} queue entries of agents and copied to {} companions; no feeder ({}) for {} "
				+ "companions whose agent had no queue entry at that stop in the trip and for {} queue entries outside a "
				+ "trip", agentFeeders, companionFeeders, UNKNOWN, companionsWithoutFeeder, queueEntriesWithoutTrip);
		Accumulator acc = new Accumulator();
		baselineFound = 0;
		baselineMissing = 0;
		int ptTrips = closedPtTrips;
		for (Trip trip : closedCablecarTrips) {
			acc.add(trip);
		}
		for (Trip trip : openTrips.values()) {
			acc.add(trip);
			if (trip.hasTransitRide()) {
				ptTrips++;
			}
		}
		if (!buildingBaseline) {
			LOG.info("mode before of {} agent cable car trips: {} found in the baseline, {} not in it (counted as {})",
					baselineFound + baselineMissing, baselineFound, baselineMissing, UNKNOWN);
		}
		return acc.result(ptTrips);
	}

	/**
	 * The feeder recorded when the person, a companion included, entered the queue at the stop facility at that time
	 * since {@link #startIteration}; {@link Feeder#NONE} if none was recorded.
	 *
	 * <p>Another event handler may call it during the mobsim for queue entries of earlier sim steps if the events
	 * manager synchronises its handlers at every sim step, as MATSim's default {@code SimStepParallelEventsManagerImpl}
	 * does. A reader that needs it under every events manager looks it up after the mobsim.
	 */
	public Feeder feederOf(String person, String stopFacility, double queueEntry) {
		return feeders.getOrDefault(new QueueEntry(person, stopFacility, queueEntry), Feeder.NONE);
	}

	/** The feeder of a passenger row, by its person, stop facility and queue entry; {@link Feeder#NONE} if none. */
	public Feeder feederOf(PassengerRow row) {
		return feederOf(row.person(), row.stopFacility(), row.queueEntry());
	}

	/**
	 * The {@code main_mode} of every trip of a MATSim {@code output_trips.csv[.gz]}, by {@code person} and {@code trip_number};
	 * an empty {@code main_mode} is {@link #UNKNOWN}. The delimiter is the first of {@code ;}, {@code ,} and tab that splits the
	 * header into these three columns.
	 */
	static Map<TripKey, String> readReferenceTrips(URL trips) {
		Map<TripKey, String> modes = new HashMap<>();
		try (BufferedReader reader = IOUtils.getBufferedReader(trips)) {
			String header = reader.readLine();
			if (header == null) {
				throw new IllegalArgumentException("the reference trips " + trips + " are empty");
			}
			char delimiter = 0;
			for (char candidate : new char[] { ';', ',', '\t' }) {
				List<String> columns = List.of(header.split(java.util.regex.Pattern.quote(String.valueOf(candidate)), -1));
				if (columns.containsAll(List.of("person", "trip_number", "main_mode"))) {
					delimiter = candidate;
					break;
				}
			}
			if (delimiter == 0) {
				throw new IllegalArgumentException("the reference trips " + trips + " are no MATSim output_trips.csv: the header has"
						+ " no columns person, trip_number and main_mode separated by ';', ',' or a tab");
			}
			CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setHeader(header.split(
					java.util.regex.Pattern.quote(String.valueOf(delimiter)), -1)).build();
			try (CSVParser parser = CSVParser.parse(reader, format)) {
				for (CSVRecord row : parser) {
					String mode = row.get("main_mode");
					modes.put(new TripKey(Id.createPersonId(row.get("person")), Integer.parseInt(row.get("trip_number").trim())),
							mode == null || mode.isBlank() ? UNKNOWN : mode);
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("cannot read the reference trips " + trips, e);
		}
		return modes;
	}

	// --- events --------------------------------------------------------------------------------------------------

	@Override
	public void handleEvent(TransitDriverStartsEvent event) {
		drivers.add(event.getDriverId());
		driverLines.put(event.getVehicleId(), event.getTransitLineId());
	}

	@Override
	public void handleEvent(ActivityEndEvent event) {
		Id<Person> person = event.getPersonId();
		if (drivers.contains(person) || TripStructureUtils.isStageActivityType(event.getActType())) {
			return;
		}
		Trip previous = openTrips.remove(person);
		if (previous != null) {
			// no activity start closed it: it stays open, so its egress is unknown
			close(previous);
		}
		int tripIndex = tripCounts.merge(person, 1, Integer::sum);
		openTrips.put(person, new Trip(person, tripIndex));
	}

	@Override
	public void handleEvent(ActivityStartEvent event) {
		if (TripStructureUtils.isStageActivityType(event.getActType())) {
			return;
		}
		Trip trip = openTrips.remove(event.getPersonId());
		if (trip != null) {
			trip.open = false;
			close(trip);
		}
	}

	@Override
	public void handleEvent(PersonDepartureEvent event) {
		Trip trip = tripOf(event.getPersonId());
		if (trip != null) {
			trip.legs.add(new Leg(event.getLegMode(), event.getRoutingMode()));
		}
	}

	@Override
	public void handleEvent(AgentWaitingForPtEvent event) {
		Trip trip = tripOf(event.getPersonId());
		if (trip == null) {
			if (index.stopFor(event.getWaitingAtStopId()).isPresent()) {
				queueEntriesWithoutTrip++;
			}
			return;
		}
		trip.waitingAt = index.stopFor(event.getWaitingAtStopId()).orElse(null);
		if (trip.waitingAt != null) {
			trip.lastEntry = new QueueEntry(event.getPersonId().toString(), event.getWaitingAtStopId().toString(),
					event.getTime());
			trip.lastFeeder = trip.feeder();
			feeders.put(trip.lastEntry, trip.lastFeeder);
			agentFeeders++;
		}
	}

	@Override
	public void handleEvent(PersonEntersVehicleEvent event) {
		Trip trip = tripOf(event.getPersonId());
		if (trip == null) {
			return;
		}
		Id<Vehicle> vehicle = event.getVehicleId();
		Id<TransitLine> line = lineOf(vehicle);
		if (line != null && !trip.legs.isEmpty()) {
			Leg last = trip.legs.getLast();
			last.transitLine = line;
			last.vehicle = vehicle;
			last.left = Double.NaN;   // a leaving time belongs to the vehicle entered
		}
		StopTemplate boarding = trip.waitingAt;
		trip.waitingAt = null;
		CablecarService service = index.forVehicle(vehicle).orElse(null);
		if (boarding == null || service == null || !service.route().routeId().equals(boarding.routeId())) {
			return;
		}
		Ride ride = new Ride(service.route(), boarding, trip.legs.size() - 1, event.getTime(), vehicle);
		trip.rides.add(ride);
		trip.onBoard = ride;
	}

	@Override
	public void handleEvent(PersonLeavesVehicleEvent event) {
		Trip trip = tripOf(event.getPersonId());
		if (trip == null) {
			return;
		}
		if (!trip.legs.isEmpty() && event.getVehicleId().equals(trip.legs.getLast().vehicle)) {
			trip.legs.getLast().left = event.getTime();
		}
		if (trip.onBoard == null || !trip.onBoard.vehicle.equals(event.getVehicleId())) {
			return;
		}
		Ride ride = trip.onBoard;
		trip.onBoard = null;
		Id<TransitStopFacility> at = lastCabinArrival.get(event.getVehicleId());
		StopTemplate stop = at == null ? null : index.stopFor(at).orElse(null);
		if (stop != null && stop.routeId().equals(ride.route.routeId())) {
			ride.alighting = stop;
			ride.alightingTime = event.getTime();
		}
	}

	@Override
	public void handleEvent(VehicleArrivesAtFacilityEvent event) {
		if (index.isCablecarVehicle(event.getVehicleId())) {
			lastCabinArrival.put(event.getVehicleId(), event.getFacilityId());
		}
	}

	@Override
	public void handleEvent(CablecarPassengerServiceEvent event) {
		if (event.getKind() == CablecarPassengerServiceEvent.Kind.COMPANIONS_JOINED) {
			Trip trip = tripOf(event.getPersonId());
			StopTemplate stop = index.stopFor(event.getStopId()).orElse(null);
			if (trip == null || stop == null) {
				unmatchedCompanionEvents++;
				return;
			}
			trip.companionsByLeg.merge(trip.legs.size() - 1, event.getCount(), Integer::sum);
			// the agent's latest queue entry in this trip, if it was at this stop
			QueueEntry agentEntry = trip.lastEntry != null
					&& trip.lastEntry.stopFacility().equals(event.getStopId().toString()) ? trip.lastEntry : null;
			for (int k = 1; k <= event.getCount(); k++) {
				Id<Person> companion = Companions.companionId(event.getPersonId(), k);
				if (companionsWaiting.putIfAbsent(new CompanionAtStop(companion, event.getLeg(), event.getStopId()),
						new CompanionBoarding(companion, event.getLeg(), trip, stop, trip.legs.size() - 1)) != null) {
					unmatchedCompanionEvents++;
				} else if (agentEntry != null) {
					feeders.put(new QueueEntry(companion.toString(), agentEntry.stopFacility(), agentEntry.time()),
							trip.lastFeeder);
					companionFeeders++;
				} else {
					companionsWithoutFeeder++;
				}
			}
			return;
		}
		if (event.getCompanionOf() == null || event.getKind() != CablecarPassengerServiceEvent.Kind.SERVICE_STARTED) {
			return;
		}
		if (event.getProcess() == ServiceProcess.BOARDING) {
			CompanionBoarding boarding = companionsWaiting.remove(new CompanionAtStop(event.getPersonId(),
					event.getLeg(), event.getStopId()));
			if (boarding == null) {
				unmatchedCompanionEvents++;
				return;
			}
			boarding.vehicle = event.getVehicleId();
			boarding.boardingTime = event.getVirtualEnd();
			companionsInService.computeIfAbsent(new CabinVisit(event.getVehicleId(), event.getStopId()),
					v -> new ArrayList<>()).add(boarding);
			return;
		}
		Ride ride = companionsOnBoard.remove(new CompanionInCabin(event.getPersonId(), event.getLeg(),
				event.getVehicleId()));
		StopTemplate stop = index.stopFor(event.getStopId()).orElse(null);
		if (ride == null || stop == null || !stop.routeId().equals(ride.route.routeId())) {
			unmatchedCompanionEvents++;
			return;
		}
		ride.alighting = stop;
		ride.alightingTime = event.getVirtualEnd();
	}

	/** The companions whose boarding service started in this cabin visit are in the cabin when it closes. */
	@Override
	public void handleEvent(CablecarStopVisitClosedEvent event) {
		List<CompanionBoarding> boarded = companionsInService.remove(new CabinVisit(event.getVehicleId(),
				event.getStopId()));
		if (boarded == null) {
			return;
		}
		CablecarService service = index.forVehicle(event.getVehicleId()).orElse(null);
		for (CompanionBoarding b : boarded) {
			if (service == null || !service.route().routeId().equals(b.stop.routeId())) {
				unmatchedCompanionEvents++;
				continue;
			}
			Ride ride = new Ride(service.route(), b.stop, b.leg, b.boardingTime, b.vehicle);
			b.trip.companionRides.add(ride);
			if (!b.trip.open && !b.trip.booked) {
				// the agent's trip ended before its companion's ride began
				closedCablecarTrips.add(b.trip);
				b.trip.booked = true;
			}
			companionsOnBoard.put(new CompanionInCabin(b.companion, b.agentLeg, b.vehicle), ride);
		}
	}

	// --- internals ---------------------------------------------------------------------------------------------

	/** The open trip of a person who is not a driver, otherwise {@code null}. */
	private Trip tripOf(Id<Person> person) {
		return drivers.contains(person) ? null : openTrips.get(person);
	}

	/** The line of the vehicle's latest driver event, else of its departure in the schedule, else {@code null}. */
	private Id<TransitLine> lineOf(Id<Vehicle> vehicle) {
		Id<TransitLine> line = driverLines.get(vehicle);
		if (line != null) {
			linesFromDriverEvents++;
			return line;
		}
		line = scheduleLines.get(vehicle);
		if (line != null) {
			linesFromSchedule++;
		}
		return line;
	}

	/** Books a trip that ended (or that a new trip replaced while still open). */
	private void close(Trip trip) {
		if (buildingBaseline) {
			baseline.put(new TripKey(trip.person, trip.index), trip.mode());
		}
		if (trip.hasTransitRide()) {
			closedPtTrips++;
		}
		if (!trip.rides.isEmpty() || !trip.companionRides.isEmpty()) {
			closedCablecarTrips.add(trip);
			trip.booked = true;
		}
	}

	/**
	 * The mode of the same trip in the baseline; while the first iteration builds it, every cable car trip of that iteration
	 * itself.
	 */
	private String modeBefore(Trip trip) {
		if (buildingBaseline) {
			return CABLECAR;
		}
		String mode = baseline.get(new TripKey(trip.person, trip.index));
		if (mode == null) {
			baselineMissing++;
			return UNKNOWN;
		}
		baselineFound++;
		return mode;
	}

	/** A trip by person and trip index, the {@code trip_number} of MATSim's trips file. */
	record TripKey(Id<Person> person, int index) {
	}

	/**
	 * A companion, with its agent's leg index from the events (-1 if none), at a stop facility; its id recurs at every
	 * station of its agent, and on every leg.
	 */
	private record CompanionAtStop(Id<Person> companion, int agentLeg, Id<TransitStopFacility> stop) {
	}

	private record CompanionInCabin(Id<Person> companion, int agentLeg, Id<Vehicle> vehicle) {
	}

	private record CabinVisit(Id<Vehicle> vehicle, Id<TransitStopFacility> stop) {
	}

	/** A queue entry by the fields of a {@link PassengerRow}: person, stop facility and entry time. */
	private record QueueEntry(String person, String stopFacility, double time) {
	}

	/** A companion between {@code COMPANIONS_JOINED} and the close of the visit in which it boarded. */
	private static final class CompanionBoarding {
		final Id<Person> companion;
		/** The agent's leg index from the events, -1 if none. */
		final int agentLeg;
		final Trip trip;
		final StopTemplate stop;
		/** The leg of the agent's trip, counted by the analysis. */
		final int leg;
		Id<Vehicle> vehicle;
		double boardingTime = Double.NaN;

		CompanionBoarding(Id<Person> companion, int agentLeg, Trip trip, StopTemplate stop, int leg) {
			this.companion = companion;
			this.agentLeg = agentLeg;
			this.trip = trip;
			this.stop = stop;
			this.leg = leg;
		}
	}

	private int binOf(double time) {
		return (int) Math.floor(time / binSeconds);
	}

	/** One leg of a trip. */
	private static final class Leg {
		final String mode;
		final String routingMode;
		/** The line of the transit vehicle entered on this leg, {@code null} if none. */
		Id<TransitLine> transitLine;
		/** That transit vehicle, {@code null} if none. */
		Id<Vehicle> vehicle;
		/** The time the person left that vehicle while this was the trip's last leg, {@code NaN} until then. */
		double left = Double.NaN;

		Leg(String mode, String routingMode) {
			this.mode = mode;
			this.routingMode = routingMode;
		}
	}

	/** One cable car ride within a trip. */
	private static final class Ride {
		final RouteTemplate route;
		final StopTemplate boarding;
		/** The leg on which the ride took place; -1 if the trip had no leg yet. */
		final int leg;
		final double boardingTime;
		final Id<Vehicle> vehicle;
		/** {@code null} while on board, or if the cabin's last arrival was not at a stop of the route. */
		StopTemplate alighting;
		double alightingTime = Double.NaN;

		Ride(RouteTemplate route, StopTemplate boarding, int leg, double boardingTime, Id<Vehicle> vehicle) {
			this.route = route;
			this.boarding = boarding;
			this.leg = leg;
			this.boardingTime = boardingTime;
			this.vehicle = vehicle;
		}
	}

	/** One trip of a person: its legs and its cable car rides. */
	private static final class Trip {
		final Id<Person> person;
		/** The person's count of non-stage activity ends in the iteration, 1 for the first trip. */
		final int index;
		final List<Leg> legs = new ArrayList<>();
		final List<Ride> rides = new ArrayList<>();
		/** The rides of the agent's companions (§11.2); they do not change the mode of the trip. */
		final List<Ride> companionRides = new ArrayList<>();
		/** The companions who joined the agent, by the leg on which it waited (§11.2). */
		final Map<Integer, Integer> companionsByLeg = new HashMap<>();
		/** The cable car stop of the person's latest wait, {@code null} if it was elsewhere or consumed by an entry. */
		StopTemplate waitingAt;
		/** The person's latest queue entry at a cable car stop in this trip and its feeder, {@code null} before one. */
		QueueEntry lastEntry;
		Feeder lastFeeder;
		Ride onBoard;
		boolean open = true;
		/** Whether the closed trip is in the list of closed cable car trips. */
		boolean booked;

		Trip(Id<Person> person, int index) {
			this.person = person;
			this.index = index;
		}

		/** The mode of the trip, see the class comment. */
		String mode() {
			if (!rides.isEmpty()) {
				return CABLECAR;
			}
			if (hasTransitRide()) {
				return PT;
			}
			if (legs.isEmpty()) {
				return UNKNOWN;
			}
			if (legs.stream().allMatch(l -> WALK.equals(l.mode) || NON_NETWORK_WALK.equals(l.mode))) {
				return WALK;
			}
			Leg first = legs.getFirst();
			return first.routingMode != null ? first.routingMode : first.mode;
		}

		boolean hasTransitRide() {
			return legs.stream().anyMatch(l -> l.transitLine != null);
		}

		/**
		 * The category before ({@code step} -1) or after ({@code step} +1) the leg of a ride: the line of the nearest
		 * transit leg in that direction, else the mode of the adjacent leg, else {@link #UNKNOWN}.
		 */
		Category category(int leg, int step) {
			Feeder found = nearest(leg, step);
			return new Category(found.category(), found.transit());
		}

		/** The feeder of the leg under way: {@link #nearest} before the trip's last leg. */
		Feeder feeder() {
			return nearest(legs.size() - 1, -1);
		}

		/**
		 * The one scan behind {@link #category} and {@link #feeder}: the nearest transit leg before ({@code step} -1)
		 * or after ({@code step} +1) the leg, with its line, vehicle and leaving time; else the mode of the adjacent
		 * leg; else {@link Feeder#NONE}.
		 */
		private Feeder nearest(int leg, int step) {
			if (leg < 0) {
				return Feeder.NONE;
			}
			for (int j = leg + step; j >= 0 && j < legs.size(); j += step) {
				Leg l = legs.get(j);
				if (l.transitLine != null) {
					return new Feeder(l.transitLine.toString(), true, l.vehicle, l.left);
				}
			}
			int next = leg + step;
			return next >= 0 && next < legs.size() ? new Feeder(legs.get(next).mode, false, null, Double.NaN) : Feeder.NONE;
		}
	}

	/** An access or egress category; {@code transit} if it is a transit line. */
	private record Category(String name, boolean transit) {
		static final Category NONE = new Category(UNKNOWN, false);
	}

	private record OdKey(int route, int from, int to) {
		static final Comparator<OdKey> ORDER = Comparator.comparingInt(OdKey::route).thenComparingInt(OdKey::from)
				.thenComparingInt(OdKey::to);
	}

	private static final class LineAcc {
		int rides;
		double passengerMeters;
		int ridesWithTransfer;
		int cablecarTrips;
		int agentCablecarTrips;
		final TreeMap<String, Integer> modeBefore = new TreeMap<>();
	}

	private static final class FacilityAcc {
		final RouteTemplate route;
		final StopTemplate stop;
		int boardings;
		int alightings;
		int boardingsWithTransitAccess;
		int alightingsWithTransitEgress;
		final TreeMap<String, Integer> access = new TreeMap<>();
		final TreeMap<String, Integer> egress = new TreeMap<>();
		final TreeMap<Integer, Integer> boardingBins = new TreeMap<>();
		final TreeMap<Integer, Integer> alightingBins = new TreeMap<>();

		FacilityAcc(RouteTemplate route, StopTemplate stop) {
			this.route = route;
			this.stop = stop;
		}
	}

	private static final class OdAcc {
		int rides;
		double passengerMeters;
	}

	/** The counts of one {@link #finish}, built from the trips without changing them. */
	private final class Accumulator {
		final Map<String, LineAcc> lines = new LinkedHashMap<>();
		final Map<Id<TransitStopFacility>, FacilityAcc> facilities = new LinkedHashMap<>();
		final List<String> routeOrder = new ArrayList<>(routes.keySet());
		final TreeMap<OdKey, OdAcc> od = new TreeMap<>(OdKey.ORDER);

		Accumulator() {
			for (RouteTemplate route : routes.values()) {
				lines.putIfAbsent(route.lineId(), new LineAcc());
				for (StopTemplate stop : route.stops()) {
					facilities.put(stop.facilityId(), new FacilityAcc(route, stop));
				}
			}
		}

		void add(Trip trip) {
			Set<String> ridden = new LinkedHashSet<>();
			for (Ride ride : trip.rides) {
				ridden.add(ride.route.lineId());
				addRide(trip, ride);
			}
			for (Ride ride : trip.companionRides) {
				addRide(trip, ride);
			}
			if (ridden.isEmpty()) {
				return;
			}
			// companions are drawn per leg, so a companion trip is defined by the first cable car leg (§11.2)
			int weight = 1 + trip.companionsByLeg.getOrDefault(trip.rides.getFirst().leg, 0);
			String modeBefore = modeBefore(trip);
			for (String lineId : ridden) {
				LineAcc line = lines.get(lineId);
				line.cablecarTrips += weight;
				line.agentCablecarTrips++;
				line.modeBefore.merge(modeBefore, weight, Integer::sum);
			}
		}

		/** Books one ride, of the agent or of a companion, with the access and egress of the agent's leg. */
		private void addRide(Trip trip, Ride ride) {
			Category accessCategory = trip.category(ride.leg, -1);
			Category egressCategory = trip.open ? Category.NONE : trip.category(ride.leg, +1);
			String access = accessCategory.name();
			String egress = egressCategory.name();
			boolean transitAccess = accessCategory.transit();
			boolean transitEgress = egressCategory.transit();
			LineAcc line = lines.get(ride.route.lineId());
			line.rides++;
			if (transitAccess || transitEgress) {
				line.ridesWithTransfer++;
			}
			FacilityAcc from = facilities.get(ride.boarding.facilityId());
			from.boardings++;
			if (transitAccess) {
				from.boardingsWithTransitAccess++;
			}
			from.access.merge(access, 1, Integer::sum);
			from.boardingBins.merge(binOf(ride.boardingTime), 1, Integer::sum);
			double meters = 0;
			int to = Integer.MAX_VALUE;
			if (ride.alighting != null) {
				to = ride.alighting.index();
				double[] along = metersFromFirstStop.get(ride.route.routeId());
				meters = Math.max(0, along[to] - along[ride.boarding.index()]);
				FacilityAcc at = facilities.get(ride.alighting.facilityId());
				at.alightings++;
				if (transitEgress) {
					at.alightingsWithTransitEgress++;
				}
				at.egress.merge(egress, 1, Integer::sum);
				at.alightingBins.merge(binOf(ride.alightingTime), 1, Integer::sum);
			}
			line.passengerMeters += meters;
			OdAcc pair = od.computeIfAbsent(
					new OdKey(routeOrder.indexOf(ride.route.routeId()), ride.boarding.index(), to), k -> new OdAcc());
			pair.rides++;
			pair.passengerMeters += meters;
		}

		Result result(int ptTrips) {
			List<LineRides> lineRides = new ArrayList<>();
			lines.forEach((id, l) -> lineRides.add(new LineRides(id, l.rides, l.passengerMeters / 1000.0,
					l.ridesWithTransfer, l.cablecarTrips, l.modeBefore, l.agentCablecarTrips)));
			List<FacilityRides> facilityRides = new ArrayList<>();
			for (FacilityAcc f : facilities.values()) {
				facilityRides.add(new FacilityRides(f.route.lineId(), f.route.routeId(), f.stop.stationId(),
						f.stop.facilityId(), f.boardings, f.alightings, f.boardingsWithTransitAccess,
						f.alightingsWithTransitEgress, f.access, f.egress, f.boardingBins, f.alightingBins));
			}
			List<OdRides> odRides = new ArrayList<>();
			od.forEach((key, pair) -> {
				RouteTemplate route = routes.get(routeOrder.get(key.route()));
				String toStation = key.to() == Integer.MAX_VALUE ? UNKNOWN : route.stops().get(key.to()).stationId();
				odRides.add(new OdRides(route.lineId(), route.routeId(), route.stops().get(key.from()).stationId(),
						toStation, pair.rides, pair.passengerMeters / 1000.0));
			});
			return new Result(ptTrips, lineRides, facilityRides, odRides);
		}
	}
}
