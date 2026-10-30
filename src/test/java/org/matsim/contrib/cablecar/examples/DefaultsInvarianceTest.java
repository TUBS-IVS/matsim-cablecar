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
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.PersonStuckEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.api.core.v01.population.PlanElement;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.config.Config;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.routes.TransitPassengerRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/**
 * Defaults invariance (spec section 16, check 2): a grid run with the default configuration produces the same
 * fingerprint as the recorded one. The fingerprint holds the event counts by type, the cable car boardings of passengers per stop
 * facility and the sum of the executed scores rounded to 1e-4, for two iterations with a fixed seed.
 *
 * <p>A change that alters the defaults on purpose regenerates the file and says why in its commit message:
 * <pre>./mvnw -o -q test -Dtest=DefaultsInvarianceTest -Dcablecar.fingerprint.update=true</pre>
 * rewrites {@code src/test/resources/cablecar/grid-defaults-fingerprint.txt}. The test fails in that mode on purpose, so a stray property cannot hide a change; re-run without it and
 * review the diff of the file before committing it.
 */
class DefaultsInvarianceTest {

	private static final String UPDATE_PROPERTY = "cablecar.fingerprint.update";
	private static final String RESOURCE = "cablecar/grid-defaults-fingerprint.txt";
	/** The recorded file in the source tree; Maven sets basedir for the test JVM, the working directory is the fallback. */
	private static final Path SOURCE_FILE = Path.of(System.getProperty("basedir", "."), "src", "test", "resources", RESOURCE);
	private static final String STUCK_NOTE = "# stuckAndAbort and vehicle aborts: at the end of the qsim (12:00) the pt-tutorial Blue Line buses are still\n"
		+ "# running or waiting to depart, and the engine aborts their drivers and vehicles. They are transit drivers (ids pt_Blue Line_*), not\n"
		+ "# travellers; the test asserts that no traveller is stuck.\n";

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void gridRunMatchesRecordedFingerprint() throws IOException {
		String actual = fingerprint();
		if (Boolean.getBoolean(UPDATE_PROPERTY)) {
			Files.writeString(SOURCE_FILE, actual, StandardCharsets.UTF_8);
			fail("fingerprint updated, re-run without the property");
		}
		String expected;
		try (var in = getClass().getClassLoader().getResourceAsStream(RESOURCE)) {
			assertThat(in).as(RESOURCE + " (create it with -D" + UPDATE_PROPERTY + "=true)").isNotNull();
			expected = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		assertThat(actual.replace("\r\n", "\n")).isEqualTo(expected.replace("\r\n", "\n"));
	}

	private String fingerprint() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml");
		config.global().setRandomSeed(4711);
		config.controller().setLastIteration(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", 15, Time.parseTime("07:00:00"), 4.0, "fixed_");
		CreateCablecarGridExample.addRoutedTravelers(scenario, "ac_", 10, new Coord(1050, 2010), new Coord(3900, 3010),
			Time.parseTime("07:30:00"), 2);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "ca_", 10, new Coord(3900, 3010), new Coord(1050, 2010),
			Time.parseTime("07:30:00"), 2);
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		Map<String, Integer> countsByType = new TreeMap<>();
		Map<Id<Vehicle>, Id<TransitStopFacility>> facilityOfVehicle = new HashMap<>();
		Map<String, Integer> boardingsByFacility = new TreeMap<>();
		Map<String, int[]> visitSumsByFacility = new TreeMap<>();
		Set<Id<Person>> drivers = new HashSet<>();
		for (Event event : events.all()) {
			countsByType.merge(event.getEventType(), 1, Integer::sum);
			if (event instanceof TransitDriverStartsEvent start) {
				drivers.add(start.getDriverId());
			} else if (event instanceof VehicleArrivesAtFacilityEvent arrival) {
				facilityOfVehicle.put(arrival.getVehicleId(), arrival.getFacilityId());
			} else if (event instanceof PersonEntersVehicleEvent enter && enter.getVehicleId().toString().startsWith("cc_")
					&& !drivers.contains(enter.getPersonId())) {
				boardingsByFacility.merge(String.valueOf(facilityOfVehicle.get(enter.getVehicleId())), 1, Integer::sum);
			} else if (event instanceof CablecarStopVisitClosedEvent closed) {
				int[] sums = visitSumsByFacility.computeIfAbsent(closed.getStopId().toString(), k -> new int[2]);
				sums[0] += closed.getBoarded();
				sums[1] += closed.getOccupancy();
			}
		}
		assertThat(events.ofType(PersonStuckEvent.class)).as("only Blue Line drivers are stuck, no traveller")
			.allSatisfy(e -> assertThat(e.getPersonId().toString()).startsWith("pt_Blue Line_"));
		assertThat(boardingsByFacility).as("both directions board").containsKeys("cc_AC_A", "cc_CA_C");

		double scoreSum = 0;
		Map<String, String> planByPerson = new TreeMap<>();
		for (Person person : scenario.getPopulation().getPersons().values()) {
			Plan plan = person.getSelectedPlan();
			assertThat(plan.getScore()).as("executed score of " + person.getId()).isNotNull();
			scoreSum += plan.getScore();
			planByPerson.put(person.getId().toString(), legSequence(plan));
		}

		StringBuilder sb = new StringBuilder("# Defaults fingerprint of the grid run, 2 iterations, seed 4711.\n"
			+ "# Regenerate with -D" + UPDATE_PROPERTY + "=true (see DefaultsInvarianceTest).\n"
			+ STUCK_NOTE);
		sb.append("[eventCountsByType]\n");
		countsByType.forEach((type, n) -> sb.append(type).append('=').append(n).append('\n'));
		sb.append("[cablecarBoardingsByFacility]\n");
		boardingsByFacility.forEach((facility, n) -> sb.append(facility).append('=').append(n).append('\n'));
		sb.append("[stopVisitClosedByFacility] boardedSum;occupancySum\n");
		visitSumsByFacility.forEach((facility, s) -> sb.append(facility).append('=').append(s[0]).append(';').append(s[1]).append('\n'));
		sb.append("[selectedPlanLegsByPerson]\n");
		planByPerson.forEach((person, legs) -> sb.append(person).append('=').append(legs).append('\n'));
		sb.append("[executedScoreSum]\n");
		sb.append(new BigDecimal(scoreSum).setScale(4, RoundingMode.HALF_UP).toPlainString()).append('\n');
		return sb.toString();
	}

	/** The mode of every leg, with line and route for a transit leg, joined by a comma. */
	private static String legSequence(Plan plan) {
		List<String> legs = new ArrayList<>();
		for (PlanElement element : plan.getPlanElements()) {
			if (element instanceof Leg leg) {
				if (leg.getRoute() instanceof TransitPassengerRoute route) {
					legs.add(leg.getMode() + ":" + route.getLineId() + "/" + route.getRouteId());
				} else {
					legs.add(leg.getMode());
				}
			}
		}
		return String.join(",", legs);
	}
}
