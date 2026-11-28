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

package org.matsim.contrib.cablecar.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State.BOARDED;
import static org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State.WAITING_AT_END;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.Feeder;
import org.matsim.contrib.cablecar.analysis.FeederStops;
import org.matsim.contrib.cablecar.analysis.FeederVisitAnalysis.Visit;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.ArrivalRow;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.QueueEntry;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.Result;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.StopDay;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.StripTick;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** The grid's queue entries matched to the pt visits at the feeder stops (design sections 5 and 9). */
class FeederArrivalsTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private TransitSchedule schedule;
	private CablecarServiceIndex index;
	private FeederStops stops;
	private final Map<String, Feeder> feeders = new HashMap<>();
	private FeederArrivals arrivals;

	@BeforeEach
	void grid() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		schedule = scenario.getTransitSchedule();
		index = CablecarServiceIndex.build(spec, schedule);
		stops = FeederStops.find(schedule, index, 200);
		arrivals = new FeederArrivals(stops, row -> feeders.getOrDefault(row.person(), Feeder.NONE));
	}

	@Test
	void transferringPersonsCountAtTheVisitOfTheirFeederVehicle() {
		bus("p1", "bus_F_18", 27215);
		bus("p2", "bus_F_18", 27240);
		bus("p3", "bus_F_18", 27220);
		walk("p4");
		bus("p5", "bus_F_19", 27541); // left after the departure
		feeders.put("p6", new Feeder("Line9", true, Id.createVehicleId("bus_X_1"), 27650)); // a stop outside the radius
		arrivals.accept(row("p1", "cc_AC_A", 27300, BOARDED));
		arrivals.accept(row("p2", "cc_AC_A", 27310, BOARDED));
		arrivals.accept(row("p3", "cc_AC_A", 27320, WAITING_AT_END));
		arrivals.accept(row("p4", "cc_AC_A", 27330, BOARDED));
		arrivals.accept(row("p5", "cc_AC_A", 27600, BOARDED));
		arrivals.accept(row("p6", "cc_AC_A", 27700, BOARDED));
		Result r = arrivals.finish(List.of(visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 3),
				visit("DA", "bus_D_6", "direct", "D", 27000, 27000, 0),
				visit("FA", "bus_F_19", "feeder", "F", 27510, 27540, 1),
				visit("DC", "bus_D_9", "direct", "D", 30600, Double.NaN, 2)), 1.0);
		assertThat(r.rows())
				.extracting(ArrivalRow::stopFacility, ArrivalRow::feederStop, ArrivalRow::vehicle, ArrivalRow::transferring)
				.containsExactly(tuple("cc_AC_A", "DA", "bus_D_6", 0), tuple("cc_AC_A", "FA", "bus_F_18", 3),
						tuple("cc_AC_A", "FA", "bus_F_19", 0), tuple("cc_CA_C", "DC", "bus_D_9", 0));
		assertThat(r.rows().get(1).distance()).isEqualTo(Math.sqrt(2900));
		assertThat(r.rows().getLast().departure()).isNaN();
		assertThat(r.rows().getLast().alighting()).isEqualTo(2.0);
		StopDay a = day(r, "cc_AC_A");
		assertThat(a.rows()).containsExactly("feeder", "direct"); // 2 visits, 1 visit
		assertThat(a.ticks()).extracting(StripTick::row, StripTick::transferring)
				.containsExactly(tuple(1, 0), tuple(0, 3), tuple(0, 0));
		assertThat(a.origins()).containsExactly("feeder", "direct", "other lines", "walk");
		assertThat(a.entries()).extracting(QueueEntry::origin)
				.containsExactly("feeder", "feeder", "feeder", "walk", "feeder", "other lines");
		assertThat(a.entries()).extracting(QueueEntry::boarded).containsExactly(true, true, false, true, true, true);
		assertThat(r.stops()).extracting(s -> s.stop().stop().facilityId().toString())
				.containsExactly("cc_AC_A", "cc_AC_B", "cc_CA_C", "cc_CA_B");
		assertThat(day(r, "cc_AC_B").rows()).isEmpty();
	}

	@Test
	void alightingsAreScaledAndCompanionsTransfer() {
		bus("p1", "bus_F_18", 27215);
		bus("p1#c1", "bus_F_18", 27215);
		arrivals.accept(row("p1", "cc_AC_A", 27300, BOARDED));
		arrivals.accept(row("p1#c1", "cc_AC_A", 27300, BOARDED));
		ArrivalRow fa = arrivals.finish(List.of(visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 2)), 0.5).rows()
				.getFirst();
		assertThat(fa.alighting()).isEqualTo(4.0);
		assertThat(fa.transferring()).isEqualTo(2);
		assertThat(new FeederArrivals(stops, row -> Feeder.NONE)
				.finish(List.of(visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 1)), 0.3).rows().getFirst().alighting())
				.isEqualTo(1 / 0.3); // written as it comes
	}

	/** Review focus 1: one stop feeds both directions of the middle station; each boarding stop counts its own entries. */
	@Test
	void aStopThatFeedsBothDirectionsCountsEachApart() {
		FeederArrivals wide = new FeederArrivals(FeederStops.find(schedule, index, 700),
				row -> feeders.getOrDefault(row.person(), Feeder.NONE));
		feeders.put("q1", new Feeder("Blue Line", true, Id.createVehicleId("tr_1"), 25000));
		feeders.put("q2", new Feeder("Blue Line", true, Id.createVehicleId("tr_1"), 25001));
		wide.accept(row("q1", "cc_AC_B", 25100, BOARDED));
		wide.accept(row("q2", "cc_CA_B", 25100, BOARDED));
		Result r = wide.finish(List.of(visit("2a", "tr_1", "Blue Line", "1", 25000, 25010, 2)), 1.0);
		assertThat(r.rows()).filteredOn(x -> x.feederStop().equals("2a"))
				.extracting(ArrivalRow::stopFacility, ArrivalRow::transferring)
				.containsExactly(tuple("cc_AC_B", 1), tuple("cc_CA_B", 1));
	}

	@Test
	void moreThanSixLinesFoldIntoOtherLinesInAStableOrder() {
		// visits at FA: a1 ×3, a2 ×3, a3 ×2, a4 ×2, a5, a6, a7 ×1, each with its own vehicle and arrival; listed and
		// timed against the id order (a7 first, a2 before a1), so only the rule can sort them
		List<Visit> visits = new ArrayList<>();
		visits.addAll(visitsAtFa("a7", 1, 24900));
		visits.addAll(visitsAtFa("a6", 1, 25400));
		visits.addAll(visitsAtFa("a5", 1, 25500));
		visits.addAll(visitsAtFa("a4", 2, 25200));
		visits.addAll(visitsAtFa("a3", 2, 25300));
		visits.addAll(visitsAtFa("a2", 3, 25000));
		visits.addAll(visitsAtFa("a1", 3, 25100));
		// iteration1 and iteration2 are two FeederArrivals on the same FeederStops, as two iterations would build them
		FeederArrivals iteration1 = new FeederArrivals(stops, row -> feeders.getOrDefault(row.person(), Feeder.NONE));
		FeederArrivals iteration2 = new FeederArrivals(stops, row -> feeders.getOrDefault(row.person(), Feeder.NONE));

		// iteration 1: entries from a7 (its vehicle, inside its visit), from line zz (no visit) and on foot, in this order
		feeders.put("r1", new Feeder("a7", true, Id.createVehicleId("a7_0"), 24910));
		feeders.put("r2", new Feeder("zz", true, Id.createVehicleId("zz_0"), 24950));
		walk("r3");
		iteration1.accept(row("r1", "cc_AC_A", 25000, BOARDED));
		iteration1.accept(row("r2", "cc_AC_A", 25010, BOARDED));
		iteration1.accept(row("r3", "cc_AC_A", 25020, BOARDED));
		StopDay first = day(iteration1.finish(visits, 1.0), "cc_AC_A");
		assertThat(first.rows()).containsExactly("a1", "a2", "a3", "a4", "a5", "a6", "other lines");
		assertThat(first.ticks()).filteredOn(t -> t.row() == 6).singleElement()
				.satisfies(t -> assertThat(t.transferring()).isEqualTo(1));
		assertThat(first.entries()).extracting(QueueEntry::origin).containsExactly("other lines", "other lines", "walk");

		// iteration 2: a new FeederArrivals with the same visits and one entry from a1
		feeders.put("s1", new Feeder("a1", true, Id.createVehicleId("a1_0"), 25110));
		iteration2.accept(row("s1", "cc_AC_A", 25200, BOARDED));
		StopDay second = day(iteration2.finish(visits, 1.0), "cc_AC_A");
		assertThat(second.rows()).isEqualTo(first.rows());
		assertThat(second.origins()).containsExactly("a1", "a2", "a3", "a4", "a5", "a6");
	}

	/** Rows and feeders come from two handlers, maybe on two events threads: the feeder is looked up at finish. */
	@Test
	void aFeederRecordedAfterItsRowIsUsed() {
		arrivals.accept(row("p1", "cc_AC_A", 27300, BOARDED));
		bus("p1", "bus_F_18", 27215); // recorded after the row was accepted
		Result r = arrivals.finish(List.of(visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 1)), 1.0);
		assertThat(r.rows()).extracting(ArrivalRow::transferring).containsExactly(1);
		assertThat(day(r, "cc_AC_A").entries()).extracting(QueueEntry::origin).containsExactly("feeder");
	}

	@Test
	void anOpenVisitTakesTheLeavesFromItsArrivalOn() {
		feeders.put("p1", new Feeder("direct", true, Id.createVehicleId("bus_D_9"), 30700));
		feeders.put("p2", new Feeder("direct", true, Id.createVehicleId("bus_D_9"), 30500)); // before the arrival
		arrivals.accept(row("p1", "cc_CA_C", 30800, BOARDED));
		arrivals.accept(row("p2", "cc_CA_C", 30810, WAITING_AT_END));
		Result r = arrivals.finish(List.of(visit("DC", "bus_D_9", "direct", "D", 30600, Double.NaN, 2)), 1.0);
		assertThat(r.rows()).extracting(ArrivalRow::feederStop, ArrivalRow::transferring).containsExactly(tuple("DC", 1));
	}

	/** Departing DA and arriving at FA in the same second: a person leaving then counts once, at the later visit. */
	@Test
	void aLeaveCountsAtOneVisitOnly() {
		feeders.put("p1", new Feeder("direct", true, Id.createVehicleId("bus_X"), 130));
		arrivals.accept(row("p1", "cc_AC_A", 200, BOARDED));
		Result r = arrivals.finish(List.of(visit("DA", "bus_X", "direct", "D", 100, 130, 0),
				visit("FA", "bus_X", "direct", "D", 130, 160, 1)), 1.0);
		assertThat(r.rows()).extracting(ArrivalRow::feederStop, ArrivalRow::transferring)
				.containsExactly(tuple("DA", 0), tuple("FA", 1));
	}

	@Test
	void visitsOfTheBoardingStopsOwnLineAreLeftOut() {
		String own = stops.boardingStops().getFirst().route().transitLineId().toString();
		feeders.put("p1", new Feeder(own, true, Id.createVehicleId("cc_own_1"), 27215));
		bus("p2", "bus_F_18", 27215);
		arrivals.accept(row("p1", "cc_AC_A", 27300, BOARDED));
		arrivals.accept(row("p2", "cc_AC_A", 27310, BOARDED));
		Result r = arrivals.finish(List.of(visit("FA", "cc_own_1", own, "own", 27210, 27240, 4),
				visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 1),
				visit("FA", "cc_L2_1", "cc_L2", "L2", 27400, 27430, 0)), 1.0); // cc_L2: another cable car line, kept
		assertThat(r.rows()).extracting(ArrivalRow::stopFacility, ArrivalRow::transitLine, ArrivalRow::transferring)
				.containsExactly(tuple("cc_AC_A", "feeder", 1), tuple("cc_AC_A", "cc_L2", 0));
		StopDay a = day(r, "cc_AC_A");
		assertThat(a.rows()).containsExactly("cc_L2", "feeder"); // one visit each, ties by line id
		assertThat(a.ticks()).extracting(StripTick::row, StripTick::transferring).containsExactly(tuple(1, 1), tuple(0, 0));
	}

	/** Two visits in one arrival second, the zero-dwell one (FA) after the other (DA) by stop id: DA holds the leave. */
	@Test
	void aLeaveIsMatchedPastAZeroDwellVisitOfTheSameSecond() {
		feeders.put("p1", new Feeder("direct", true, Id.createVehicleId("bus_X"), 120));
		arrivals.accept(row("p1", "cc_AC_A", 200, BOARDED));
		Result r = arrivals.finish(List.of(visit("FA", "bus_X", "direct", "D", 100, 100, 0),
				visit("DA", "bus_X", "direct", "D", 100, 130, 1)), 1.0);
		assertThat(r.rows()).extracting(ArrivalRow::feederStop, ArrivalRow::transferring)
				.containsExactly(tuple("DA", 1), tuple("FA", 0));
	}

	@Test
	void twoVisitsOfOneVehicleAtOneStopTakeTheirOwnLeaves() {
		bus("p1", "bus_F_18", 27240); // the first visit's departure
		bus("p2", "bus_F_18", 27300); // between the visits
		bus("p3", "bus_F_18", 27510); // the second visit's arrival
		bus("p4", "bus_F_18", 27520);
		List.of("p1", "p2", "p3", "p4").forEach(p -> arrivals.accept(row(p, "cc_AC_A", 27600, BOARDED)));
		Result r = arrivals.finish(List.of(visit("FA", "bus_F_18", "feeder", "F", 27510, 27540, 2),
				visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 1)), 1.0);
		assertThat(r.rows()).extracting(ArrivalRow::arrival, ArrivalRow::transferring)
				.containsExactly(tuple(27210.0, 1), tuple(27510.0, 2));
	}

	@Test
	void transitFedEntriesWithoutAVisitAreLoggedInOneLine() {
		bus("p1", "bus_F_18", 27215); // matched
		bus("p2", "bus_F_18", 27250); // after the departure
		feeders.put("p3", new Feeder("direct", true, Id.createVehicleId("bus_D_9"), 30000)); // before the arrival, at C
		walk("p4");
		arrivals.accept(row("p1", "cc_AC_A", 27300, BOARDED));
		arrivals.accept(row("p2", "cc_AC_A", 27310, BOARDED));
		arrivals.accept(row("p3", "cc_CA_C", 30700, BOARDED));
		arrivals.accept(row("p4", "cc_AC_A", 27320, BOARDED));
		List<Visit> visits = List.of(visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 2),
				visit("DC", "bus_D_9", "direct", "D", 30600, Double.NaN, 0));
		assertThat(infoLines(() -> arrivals.finish(visits, 1.0)))
				.containsExactly("Feeder arrivals: 3 transit-fed queue entries, 2 of them without a pt visit at a feeder stop");
	}

	// --- helpers -------------------------------------------------------------------------------------------------

	/** A row at {@code cc_<route>_<station>}: service 60 s after the entry for 2 s, none if waiting at the end; wait 60 s. */
	private static PassengerRow row(String person, String facility, double queueEntry, State state) {
		String[] parts = facility.split("_");
		boolean served = state != WAITING_AT_END;
		double serviceStart = served ? queueEntry + 60 : Double.NaN;
		double serviceEnd = served ? serviceStart + 2 : Double.NaN;
		boolean boarded = state == BOARDED;
		return new PassengerRow(person, parts[2], parts[1], facility, boarded ? "cc_AC_0" : null, queueEntry, serviceStart,
				serviceEnd, boarded ? serviceEnd : Double.NaN, boarded ? serviceEnd : Double.NaN, 60, Double.NaN, "A",
				state, Double.NaN);
	}

	private static Visit visit(String stop, String vehicle, String line, String route, double arrival, double departure,
			int alighting) {
		return new Visit(Id.create(stop, TransitStopFacility.class), Id.create(vehicle, Vehicle.class),
				Id.create(line, TransitLine.class), Id.create(route, TransitRoute.class), arrival, departure, alighting);
	}

	/** {@code count} visits of line {@code line} at FA, 10 min apart, with vehicles {@code <line>_<k>}, 30 s each. */
	private static List<Visit> visitsAtFa(String line, int count, double firstArrival) {
		List<Visit> visits = new ArrayList<>();
		for (int k = 0; k < count; k++) {
			double arrival = firstArrival + k * 600;
			visits.add(visit("FA", line + "_" + k, line, line, arrival, arrival + 30, 1));
		}
		return visits;
	}

	private void bus(String person, String vehicle, double left) {
		feeders.put(person, new Feeder("feeder", true, Id.createVehicleId(vehicle), left));
	}

	private void walk(String person) {
		feeders.put(person, new Feeder("walk", false, null, Double.NaN));
	}

	/** The INFO lines of {@link FeederArrivals} while {@code action} runs. */
	private static List<String> infoLines(Runnable action) {
		String loggerName = FeederArrivals.class.getName();
		List<String> lines = new ArrayList<>();
		LoggerConfig loggerConfig = ((LoggerContext) LogManager.getContext(false)).getConfiguration()
				.getLoggerConfig(loggerName);
		AbstractAppender appender = new AbstractAppender("feederArrivalsTest", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				if (event.getLoggerName().equals(loggerName)) {
					lines.add(event.getMessage().getFormattedMessage());
				}
			}
		};
		appender.start();
		loggerConfig.addAppender(appender, Level.INFO, null);
		try {
			action.run();
		} finally {
			loggerConfig.removeAppender(appender.getName());
			appender.stop();
		}
		return lines;
	}

	private static StopDay day(Result result, String facility) {
		return result.stops().stream().filter(s -> s.stop().stop().facilityId().toString().equals(facility)).findFirst()
				.orElseThrow();
	}
}
