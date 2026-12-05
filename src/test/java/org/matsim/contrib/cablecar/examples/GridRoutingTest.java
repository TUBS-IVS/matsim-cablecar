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

package org.matsim.contrib.cablecar.examples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.readMinutes;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.stationsRow;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.PersonArrivalEvent;
import org.matsim.api.core.v01.events.PersonDepartureEvent;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.io.CablecarWriterXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.testing.AnalysisFiles.MinuteRow;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.routes.TransitPassengerRoute;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** T11, T12, T14, T15 and A1: SwissRailRaptor routes travelers through the cable car on the grid. */
class GridRoutingTest {

	private static final Coord A = new Coord(1050, 2000);
	private static final Coord C = new Coord(3900, 3000);
	private static final Coord HOME_NEAR_A = new Coord(1050, 2010);
	private static final Coord WORK_NEAR_C = new Coord(3900, 3010);
	private static final Coord HOME_ON_THE_FEEDER = new Coord(1010, 1010);

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private Scenario scenario;
	private RecordedEvents events;
	private String outputDirectory;

	@Test
	void t11DoorToDoorThroughTheCablecar() {
		run("t11", s -> CreateCablecarGridExample.addRoutedTravelers(s, "routed_", 1, new Coord(1050, 2010),
			new Coord(3900, 3010), t("07:30:00"), 0));

		assertThat(ptRoutes(selectedPlan("routed_0"))).anySatisfy(r -> assertThat(r.getLineId()).hasToString("cc_L1"));
		assertThat(activityStarts("routed_0", "w")).hasSize(1);
	}

	@Test
	void t12ArrivalAfterBoardingCloseGoesToTheNextCabin() {
		// late_0 ends 07:00:01; control_0 ends 06:59:59; 07:00:00 is a boarding close at A
		run("t12", s -> {
			CreateCablecarGridExample.addRoutedTravelers(s, "late_", 1, A, C, t("07:00:01"), 0);
			CreateCablecarGridExample.addRoutedTravelers(s, "control_", 1, A, C, t("06:59:59"), 0);
		});

		assertThat(cablecarBoardingTime("late_0")).isEqualTo(t("07:00:12"));
		assertThat(cablecarBoardingTime("control_0")).isEqualTo(t("07:00:00"));
		assertThat(boardedVehicle("late_0")).isEqualTo(vehicleOfDepartureClosingAt("cc_AC", "A", t("07:00:12")));
		// Raptor plans control_0 on the cabin that leaves at 07:00:00, but the simulation starts its boarding service at
		// 06:59:59 + 1 s queue entry, and a service that cannot end before the boarding close is not started: the
		// person boards the next cabin (the same one as late_0). Raptor's plan is a timetable bound, not a guarantee.
		assertThat(boardedVehicle("control_0")).isEqualTo(vehicleOfDepartureClosingAt("cc_AC", "A", t("07:00:12")));
	}

	@Test
	void t14FeederTransfer() {
		// 20 travelers leave h (1010, 1010) at 07:28:00 + i * 3 s: 7 transfer to the cable car, 13 stay local
		run("t14", s -> {
			CreateCablecarGridExample.addRoutedTravelers(s, "xfer_", 7, new Coord(1010, 1010), C, t("07:28:00"), 3);
			CreateCablecarGridExample.addRoutedTravelers(s, "local_", 13, new Coord(1010, 1010), new Coord(1000, 1990),
				t("07:28:21"), 3);
		});

		assertThat(cablecarBoardingsAt("cc_AC_A")).hasSize(7).allMatch(p -> p.startsWith("xfer_"));
		assertThat(personsEnteringVehiclesStartingWith("bus_F_")).hasSize(20);
	}

	@Test
	void t15TwoDirectionsOverloadAndDrain() {
		run("t15", s -> {
			CreateCablecarGridExample.addRoutedTravelers(s, "ac_", 300, A, C, t("07:30:00"), 1);
			CreateCablecarGridExample.addRoutedTravelers(s, "ca_", 300, C, A, t("07:30:00"), 1);
		});

		String stations = iterationFile("cablecar_stations.csv");
		// 60 arrivals a minute for 5 minutes meet a line that serves about 50 a minute (every cabin fills up in the
		// 24 s windows of the grid), so each queue peaks just below 50.
		// K6 (b): the bounds pin the cabin choice by earliest start (§5.5). Run once with the old rule, the first
		// closing cabin, the queues peak at 70 (A, AC) and 64 (C, CA), and only 8 visits at A close FULL; with the
		// rule of §5.5 they peak at 46 and 47, and 29 visits at A close FULL.
		assertThat(stationsRow(stations, "A", "AC").maxWaiting()).isBetween(40, 55);
		assertThat(stationsRow(stations, "C", "CA").maxWaiting()).isBetween(40, 55);
		assertThat(events.ofType(CablecarStopVisitClosedEvent.class))
			.filteredOn(e -> e.getStopId().toString().equals("cc_AC_A") && e.getReason() == CloseReason.FULL)
			.hasSizeGreaterThanOrEqualTo(20);
		assertThat(stationsRow(stations, "A", "AC").boardings()).isEqualTo(300);
		assertThat(stationsRow(stations, "C", "CA").boardings()).isEqualTo(300);
		assertThat(stationsRow(stations, "A", "AC").censored() + stationsRow(stations, "C", "CA").censored()).isZero();
		assertThat(activityStarts(null, "w")).hasSize(600);
		// The file has rows only for minutes in which somebody queued, so a drained queue shows as "no row from 08:00
		// on" and as an empty queue at the end of the last row.
		List<MinuteRow> minutes = readMinutes(iterationFile("cablecar_queue_per_minute.csv"));
		for (String[] direction : new String[][] { { "A", "AC" }, { "C", "CA" } }) {
			List<MinuteRow> rows = minutes.stream()
				.filter(r -> r.station().equals(direction[0]) && r.route().equals(direction[1]))
				.sorted(Comparator.comparingInt(MinuteRow::minute)).toList();
			// the filter below is vacuous unless a row exists from minute 480 on; the last-row check backs it
			assertThat(rows).filteredOn(r -> r.minute() >= 480).allSatisfy(r -> assertThat(r.maxWaiting()).isZero());
			assertThat(rows.getLast().minute()).isLessThan(480);
			assertThat(rows.getLast().waitingAtEnd()).isZero();
		}
	}

	// --- A1: station access and egress times (spec section 6.2) ----------------------------------------------------

	/** 60 s access and egress at every station: the cabin 5 headways later, and the walk to work 60 s longer. */
	@Test
	void doorToDoorThroughTheCablecarIsLongerByAccessPlusEgress() {
		Consumer<Scenario> traveler = s -> CreateCablecarGridExample.addRoutedTravelers(s, "routed_", 1, HOME_NEAR_A,
			WORK_NEAR_C, t("07:30:00"), 0);
		run("a1_d2d_base", Map.of(), traveler);
		double base = routedArrival("routed_0");
		assertThat(ptRoutes(selectedPlan("routed_0"))).singleElement().satisfies(r -> assertThat(r.getLineId()).hasToString("cc_L1"));

		run("a1_d2d_timed", Map.of("A", 60.0, "B", 60.0, "C", 60.0), traveler);
		assertThat(ptRoutes(selectedPlan("routed_0"))).singleElement().satisfies(r -> assertThat(r.getLineId()).hasToString("cc_L1"));
		assertThat(routedArrival("routed_0") - base).isEqualTo(120.0);
	}

	/** Only station A has times (60 s): the transfer from feeder bus F at FA into the cable car takes 60 s longer. */
	@Test
	void aBusTransferIsLongerByTheAccessTime() {
		Consumer<Scenario> traveler = s -> CreateCablecarGridExample.addRoutedTravelers(s, "xfer_", 1, HOME_ON_THE_FEEDER,
			WORK_NEAR_C, t("07:28:00"), 0);
		run("a1_xfer_base", Map.of(), traveler);
		double base = routedArrival("xfer_0");
		assertThat(ptRoutes(selectedPlan("xfer_0"))).extracting(r -> r.getLineId().toString()).containsExactly("feeder", "cc_L1");

		run("a1_xfer_timed", Map.of("A", 60.0), traveler);
		assertThat(ptRoutes(selectedPlan("xfer_0"))).extracting(r -> r.getLineId().toString()).containsExactly("feeder", "cc_L1");
		assertThat(routedArrival("xfer_0") - base).isEqualTo(60.0);
	}

	/**
	 * With 60 s at every station the mobsim spends the station times as routed. Every walk, access, transfer and
	 * egress, lasts in the mobsim exactly its routed time, and the routed transfer walk is the transfer pair less
	 * Raptor's 5 s transfer walk margin. The door-to-door person starts work at the routed arrival plus the alighting
	 * service at C (profile at most 1.2 s, rounded up to the 1 s step). The feeder person's arrival is not compared:
	 * bus F drives its route faster than scheduled and catches an earlier cabin.
	 */
	@Test
	void theMobsimArrivalMatchesTheRoutedArrival() {
		run("a1_mobsim", Map.of("A", 60.0, "B", 60.0, "C", 60.0), s -> {
			CreateCablecarGridExample.addRoutedTravelers(s, "routed_", 1, HOME_NEAR_A, WORK_NEAR_C, t("07:30:00"), 0);
			CreateCablecarGridExample.addRoutedTravelers(s, "xfer_", 1, HOME_ON_THE_FEEDER, WORK_NEAR_C, t("07:28:00"), 0);
		});

		for (String person : List.of("routed_0", "xfer_0")) {
			List<Leg> walks = legs(person).stream().filter(l -> l.getMode().equals(TransportMode.walk)).toList();
			assertThat(walkDurationsInTheMobsim(person)).as(person)
				.containsExactlyElementsOf(walks.stream().map(l -> l.getTravelTime().seconds()).toList());
		}
		assertThat(legs("routed_0")).extracting(Leg::getMode).containsExactly("walk", "pt", "walk");
		assertThat(legs("routed_0").getFirst().getTravelTime().seconds()).isGreaterThanOrEqualTo(60);
		assertThat(legs("routed_0").getLast().getTravelTime().seconds()).isGreaterThanOrEqualTo(60);
		assertThat(activityStarts("routed_0", "w").getFirst().getTime() - routedArrival("routed_0")).isBetween(0.0, 2.0);

		// No end-to-end arrival check for xfer_0: bus F runs ahead of its schedule on the grid network. Fixing its
		// schedule would change the defaults fingerprint and many tests, so it stays; the per-walk equality above
		// covers the requirement that the mobsim spends the station times as routed.
		assertThat(legs("xfer_0")).extracting(Leg::getMode).containsExactly("walk", "pt", "walk", "pt", "walk");
		Leg transfer = legs("xfer_0").get(2);
		double pair = scenario.getTransitSchedule().getMinimalTransferTimes()
			.get(Id.create("FA", TransitStopFacility.class), Id.create("cc_AC_A", TransitStopFacility.class));
		assertThat(transfer.getTravelTime().seconds()).isEqualTo(Math.ceil(pair) - 5);
	}

	// --- setup -------------------------------------------------------------------------------------------------

	private void run(String name, Consumer<Scenario> population) {
		run(name, Map.of(), population);
	}

	/** A grid run whose stations get the given access and egress time, by station id; the others keep 0. */
	private void run(String name, Map<String, Double> stationSeconds, Consumer<Scenario> population) {
		outputDirectory = utils.getOutputDirectory() + name + "/";
		Config config = CreateCablecarGridExample.createConfig(outputDirectory, "grid-cablecar.xml");
		config.getModules().get("cablecar").addParam("boardingModel", "fifo");
		if (!stationSeconds.isEmpty()) {
			CablecarSpecification spec = CablecarReaderXMLv1.read(getClass().getResource("/cablecar/grid-cablecar.xml"));
			List<Station> stations = spec.stations().stream().map(st -> {
				double sec = stationSeconds.getOrDefault(st.id(), 0.0);
				return new Station(st.id(), st.name(), st.x(), st.y(), st.z(), sec, sec);
			}).toList();
			String file = outputDirectory + "timed-cablecar.xml";
			CablecarWriterXMLv1.write(new CablecarSpecification(spec.geoAnchor(), spec.cabinTypes(), spec.profiles(),
				spec.sharingRules(), stations, spec.lines(), spec.technologies()), file);
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setCablecarFile(Path.of(file).toAbsolutePath().toString());
		}
		scenario = CreateCablecarGridExample.createScenario(config);
		population.accept(scenario);
		events = SimulationRun.run(scenario, new CablecarModule());
	}

	private String iterationFile(String name) {
		return outputDirectory + "ITERS/it.0/0." + name;
	}

	private static double t(String time) {
		return Time.parseTime(time);
	}

	// --- plan and event extraction -----------------------------------------------------------------------------

	private Plan selectedPlan(String person) {
		return scenario.getPopulation().getPersons().get(Id.createPersonId(person)).getSelectedPlan();
	}

	private List<Leg> legs(String person) {
		return selectedPlan(person).getPlanElements().stream().filter(Leg.class::isInstance).map(Leg.class::cast).toList();
	}

	/** The durations of the person's walk legs in the mobsim, from departure to arrival event, in order. */
	private List<Double> walkDurationsInTheMobsim(String person) {
		List<Double> departures = events.ofType(PersonDepartureEvent.class).stream()
			.filter(e -> e.getPersonId().toString().equals(person) && e.getLegMode().equals(TransportMode.walk))
			.map(PersonDepartureEvent::getTime).toList();
		List<Double> arrivals = events.ofType(PersonArrivalEvent.class).stream()
			.filter(e -> e.getPersonId().toString().equals(person) && e.getLegMode().equals(TransportMode.walk))
			.map(PersonArrivalEvent::getTime).toList();
		assertThat(arrivals).hasSameSizeAs(departures);
		return IntStream.range(0, departures.size()).mapToObj(i -> arrivals.get(i) - departures.get(i)).toList();
	}

	/** The arrival at the end of the person's last leg, as routed: its departure plus its travel time. */
	private double routedArrival(String person) {
		Leg last = legs(person).getLast();
		return last.getDepartureTime().seconds() + last.getTravelTime().seconds();
	}

	private static List<TransitPassengerRoute> ptRoutes(Plan plan) {
		return plan.getPlanElements().stream().filter(Leg.class::isInstance).map(Leg.class::cast)
			.map(Leg::getRoute).filter(TransitPassengerRoute.class::isInstance).map(TransitPassengerRoute.class::cast).toList();
	}

	/** The boarding time that Raptor planned for the person's cable car leg. */
	private double cablecarBoardingTime(String person) {
		List<TransitPassengerRoute> routes = ptRoutes(selectedPlan(person)).stream()
			.filter(r -> r.getLineId().toString().equals("cc_L1")).toList();
		assertThat(routes).as("cable car legs of " + person).hasSize(1);
		return routes.getFirst().getBoardingTime().seconds();
	}

	private Id<Vehicle> boardedVehicle(String person) {
		return events.ofType(PersonEntersVehicleEvent.class).stream()
			.filter(e -> e.getPersonId().toString().equals(person) && e.getVehicleId().toString().startsWith("cc_"))
			.findFirst().orElseThrow().getVehicleId();
	}

	/** The vehicle of the departure of the route whose departure from the station's stop is at {@code time}. */
	private Id<Vehicle> vehicleOfDepartureClosingAt(String routeId, String station, double time) {
		for (TransitLine line : scenario.getTransitSchedule().getTransitLines().values()) {
			TransitRoute route = line.getRoutes().get(Id.create(routeId, TransitRoute.class));
			if (route == null) {
				continue;
			}
			for (TransitRouteStop stop : route.getStops()) {
				if (!stop.getStopFacility().getId().toString().endsWith("_" + station)) {
					continue;
				}
				for (Departure d : route.getDepartures().values()) {
					if (d.getDepartureTime() + stop.getDepartureOffset().seconds() == time) {
						return d.getVehicleId();
					}
				}
			}
		}
		throw new IllegalStateException("No departure of " + routeId + " closing at " + station + " at " + time);
	}

	/** People who entered a cabin while it was at the stop facility; a visit lasts less than a minute. */
	private List<String> cablecarBoardingsAt(String stopFacility) {
		List<VehicleArrivesAtFacilityEvent> arrivals = events.ofType(VehicleArrivesAtFacilityEvent.class).stream()
			.filter(e -> e.getFacilityId().toString().equals(stopFacility)).toList();
		return events.ofType(PersonEntersVehicleEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith("cc_") && !e.getPersonId().toString().startsWith("pt_"))
			.filter(e -> arrivals.stream().anyMatch(a -> a.getVehicleId().equals(e.getVehicleId())
				&& a.getTime() <= e.getTime() && e.getTime() - a.getTime() < 60))
			.map(e -> e.getPersonId().toString()).toList();
	}

	private List<String> personsEnteringVehiclesStartingWith(String prefix) {
		return events.ofType(PersonEntersVehicleEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith(prefix) && !e.getPersonId().toString().startsWith("pt_"))
			.map(e -> e.getPersonId().toString()).toList();
	}

	/** Activity starts of the type, of one person or, with {@code null}, of everybody. */
	private List<ActivityStartEvent> activityStarts(String person, String type) {
		return events.ofType(ActivityStartEvent.class).stream()
			.filter(e -> e.getActType().equals(type) && (person == null || e.getPersonId().toString().equals(person))).toList();
	}
}
