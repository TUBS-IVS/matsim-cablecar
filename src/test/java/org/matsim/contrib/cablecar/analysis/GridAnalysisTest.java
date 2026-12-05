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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.minuteRow;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.readPassengerColumn;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.readPassengers;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.stationsRow;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.PersonStuckEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent.Kind;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryExporter;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.testing.AnalysisFiles.StationRow;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/** Full runs on fixture-6seat: the analysis files reproduce T1 from events (T16) and follow the switches. */
class GridAnalysisTest {

	private static final String[] FILES = { "cablecar_stations.csv", "cablecar_queue_per_minute.csv",
		"cablecar_passengers.csv.gz", "cablecar_trajectories.json", "cablecar_vehicles.json.gz" };

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	/** T16: the T1 setup, 13 travelers waiting at A from 00:00:00; 6 seats, windows 20–28, 32–40, 44–52 s. */
	@Test
	void t16IntegralsOfT1FromEvents() {
		run("t1", config("t1", "fixture-6seat.xml"), 13);

		List<PassengerRow> rows = readPassengers(iterationFile("t1", 0, "cablecar_passengers.csv.gz"));
		assertThat(rows).hasSize(13);
		assertThat(rows.stream().mapToDouble(PassengerRow::waitTime).sum()).isEqualTo(386.0);
		assertThat(rows.stream().mapToDouble(r -> r.serviceEnd() - r.queueEntry()).sum()).isEqualTo(399.0);
		assertThat(rows).allSatisfy(r -> assertThat(r.tripDuration()).isPositive());
		StationRow a = stationsRow(iterationFile("t1", 0, "cablecar_stations.csv"), "A", "AB");
		assertThat(a.boardings()).isEqualTo(13);
		assertThat(a.censored()).isZero();
		assertThat(a.maxWaiting()).isEqualTo(13);
		assertThat(a.requiredArea()).isCloseTo(3.9, within(1e-9));
		assertThat(a.areaPerPersonAtPeak()).isNaN();
		assertThat(a.nominalMu()).isEqualTo(30.0);
		assertThat(minuteRow(iterationFile("t1", 0, "cablecar_queue_per_minute.csv"), "A", "AB", 0).meanWaiting() * 60)
			.isCloseTo(386.0, within(1e-9));
		assertThat(a.peakHourStart()).hasValue(0);
		assertThat(a.queueAtPeakHourEnd()).hasValue(0);
		assertThat(a.drainMinutes()).hasValue(0);
		// B only alights: no queue, so no peak hour
		StationRow b = stationsRow(iterationFile("t1", 0, "cablecar_stations.csv"), "B", "AB");
		assertThat(b.alightings()).isEqualTo(13);
		assertThat(b.peakHourStart()).isEmpty();
		assertThat(b.peakLosA()).isNaN();
		assertThat(b.queueAtPeakHourEnd()).isEmpty();
		assertThat(b.drainMinutes()).isEmpty();
	}

	/** T16: the run ends at 00:00:40, after two cabins; the 8 still waiting are censored, not dropped. */
	@Test
	void t16CensoringAtTheEndOfTheRun() {
		Config config = config("censor", "fixture-6seat.xml");
		config.qsim().setEndTime(Time.parseTime("00:00:40"));
		run("censor", config, 20);

		StationRow a = stationsRow(iterationFile("censor", 0, "cablecar_stations.csv"), "A", "AB");
		assertThat(a.boardings()).isEqualTo(12);
		assertThat(a.censored()).isEqualTo(8);
		assertThat(a.boardings() + a.censored()).isEqualTo(20);
		List<PassengerRow> rows = readPassengers(iterationFile("censor", 0, "cablecar_passengers.csv.gz"));
		assertThat(rows).hasSize(20);
		assertThat(rows).filteredOn(r -> r.state() == PassengerRow.State.WAITING_AT_END).hasSize(8)
			.allSatisfy(r -> assertThat(r.serviceStart()).isNaN());
		// K8: the censored column, true exactly for the people cut off at the end; they enter the LOS
		assertThat(readPassengerColumn(iterationFile("censor", 0, "cablecar_passengers.csv.gz"), "censored"))
			.containsOnly("true", "false").filteredOn("true"::equals).hasSize(8);
		assertThat(rows).filteredOn(PassengerRow::censored).allSatisfy(r -> {
			assertThat(r.los()).isNotNull();
			assertThat(r.waitTime()).isEqualTo(Time.parseTime("00:00:40") - r.queueEntry());
		});
	}

	/**
	 * K8: the mobsim ends at 00:30:00, long after the last event. The fixture has three cabin runs of 6 seats, so some
	 * of the 20 travelers are left waiting; their wait is measured up to the mobsim end.
	 */
	@Test
	void theLiveEndIsTheMobsimEndNotTheLastEvent() {
		Config config = config("liveend", "fixture-6seat.xml");
		config.qsim().setEndTime(Time.parseTime("00:30:00"));
		RecordedEvents events = run("liveend", config, 20);

		// the end-of-run stuck events of the people left waiting sit at the mobsim end; the service itself ends early
		double lastCablecarEvent = events.all().stream().filter(e -> !(e instanceof PersonStuckEvent))
			.mapToDouble(e -> e.getTime()).max().orElseThrow();
		List<PassengerRow> rows = readPassengers(iterationFile("liveend", 0, "cablecar_passengers.csv.gz"));
		assertThat(rows).filteredOn(PassengerRow::censored).isNotEmpty().allSatisfy(r ->
			assertThat(r.waitTime()).isEqualTo(1800.0 - r.queueEntry()));
		assertThat(lastCablecarEvent).isLessThan(1800.0);
		StationRow a = stationsRow(iterationFile("liveend", 0, "cablecar_stations.csv"), "A", "AB");
		assertThat(a.waitMax()).isEqualTo(1800.0);
	}

	@Test
	void trajectoriesAreWrittenWithTheAnalysis() throws IOException {
		run("trajectories", config("trajectories", "fixture-6seat.xml"), 13);

		File file = new File(iterationFile("trajectories", 0, "cablecar_trajectories.json"));
		assertThat(file).exists();
		JsonNode features = new ObjectMapper().readTree(file).get("features");
		assertThat(features).hasSize(3); // fixture-6seat has three cabin runs
		assertThat(features).allSatisfy(f -> assertThat(f.get("properties").get("complete").asBoolean()).isTrue());
	}

	/** B8: the animation file has the shape of SimWrapper's vehicle animation (docs/dashboard.md) and the load of the cabins. */
	@Test
	void vehicleAnimationFileFollowsTheRecordedFormat() throws IOException {
		run("vehicles", config("vehicles", "fixture-6seat.xml"), 13);

		File file = new File(iterationFile("vehicles", 0, "cablecar_vehicles.json.gz"));
		assertThat(file).exists();
		JsonNode root;
		try (InputStream in = new GZIPInputStream(new FileInputStream(file))) {
			root = new ObjectMapper().readTree(in);
		}
		JsonNode features = new ObjectMapper()
			.readTree(new File(iterationFile("vehicles", 0, "cablecar_trajectories.json"))).get("features");
		assertThat(root.get("drtRequests").isArray()).isTrue();
		JsonNode trips = root.get("trips");
		assertThat(trips).hasSize(3); // fixture-6seat has three cabin runs
		int maxOccupancy = 0;
		for (JsonNode trip : trips) {
			assertThat(trip.get("id").asText()).isNotBlank();
			int n = trip.get("path").size();
			assertThat(n).isGreaterThanOrEqualTo(2);
			assertThat(trip.get("timestamps")).hasSize(n);
			assertThat(trip.get("passengers")).hasSize(n);
			assertThat(trip.get("occupancy")).hasSize(n);
			// the points and times are those of the matching run in the trajectories: same order of lon and lat, same transform
			JsonNode coordinates = null;
			for (JsonNode feature : features) {
				if (feature.get("properties").get("vehicle").asText().equals(trip.get("id").asText())) {
					coordinates = feature.get("geometry").get("coordinates");
				}
			}
			assertThat(coordinates).as("trajectory of " + trip.get("id")).isNotNull();
			assertThat(coordinates).hasSize(n);
			for (int i = 0; i < n; i++) {
				assertThat(trip.get("path").get(i).get(0).asDouble()).isCloseTo(coordinates.get(i).get(0).asDouble(), within(1e-6));
				assertThat(trip.get("path").get(i).get(1).asDouble()).isCloseTo(coordinates.get(i).get(1).asDouble(), within(1e-6));
				assertThat(trip.get("timestamps").get(i).asDouble()).isCloseTo(coordinates.get(i).get(3).asDouble(), within(0.05));
			}
			for (JsonNode point : trip.get("path")) {
				assertThat(point).hasSize(2); // [lon, lat]
				assertThat(point.get(0).asDouble()).isBetween(-180.0, 180.0);
				assertThat(point.get(1).asDouble()).isBetween(-90.0, 90.0);
			}
			for (int i = 0; i < n; i++) {
				if (i > 0) {
					assertThat(trip.get("timestamps").get(i).asDouble())
						.isGreaterThanOrEqualTo(trip.get("timestamps").get(i - 1).asDouble());
				}
				int code = trip.get("passengers").get(i).asInt();
				int occupancy = trip.get("occupancy").get(i).asInt();
				assertThat(code).isEqualTo(CablecarVehicleAnimationWriter.colourCode(occupancy, 6));
				maxOccupancy = Math.max(maxOccupancy, occupancy);
			}
		}
		// 13 travelers, 6 seats: a full cabin runs
		assertThat(maxOccupancy).isEqualTo(6);
	}

	@Test
	void theColourCodeMarksEmptyCabinsAndSplitsTheLoadAtHalfTheCapacity() {
		// yellow (2) for an empty cabin, green (1) up to half the capacity, red (3) above
		assertThat(CablecarVehicleAnimationWriter.colourCode(0, 6)).isEqualTo(2);
		assertThat(CablecarVehicleAnimationWriter.colourCode(1, 6)).isEqualTo(1);
		assertThat(CablecarVehicleAnimationWriter.colourCode(3, 6)).isEqualTo(1);
		assertThat(CablecarVehicleAnimationWriter.colourCode(4, 6)).isEqualTo(3);
		assertThat(CablecarVehicleAnimationWriter.colourCode(6, 6)).isEqualTo(3);
		assertThat(CablecarVehicleAnimationWriter.colourCode(9, 6)).isEqualTo(3);
		assertThat(CablecarVehicleAnimationWriter.colourCode(1, 0)).isEqualTo(3);
	}

	@Test
	void analysisSwitchesDoNotChangeOperation() {
		RecordedEvents reference = run("default", config("default", "fixture-6seat.xml"), 13);

		Config off = config("off", "fixture-6seat.xml");
		ConfigUtils.addOrGetModule(off, CablecarConfigGroup.class).setWriteAnalysisInterval(0);
		RecordedEvents withoutAnalysis = run("off", off, 13);

		Config noEvents = config("noevents", "fixture-6seat.xml");
		noEvents.controller().setWriteEventsInterval(0);
		RecordedEvents withoutEventsFile = run("noevents", noEvents, 13);

		for (String file : FILES) {
			assertThat(new File(iterationFile("off", 0, file))).doesNotExist();
			assertThat(new File(iterationFile("noevents", 0, file))).exists();
		}
		assertThat(serviceStarted(withoutAnalysis)).isNotEmpty().isEqualTo(serviceStarted(reference));
		assertThat(serviceStarted(withoutEventsFile)).isEqualTo(serviceStarted(reference));
	}

	/** K9c: with {@code cablecar.analysis} off, no analysis file is written anywhere, but the geometry still is. */
	@Test
	void analysisFalseWritesNoCablecarAnalysisFiles() throws IOException {
		Config config = config("noanalysis", "fixture-6seat.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setAnalysis(false);
		run("noanalysis", config, 13);

		Path dir = Path.of(utils.getOutputDirectory(), "noanalysis");
		try (Stream<Path> files = Files.walk(dir)) {
			assertThat(files.map(p -> p.getFileName().toString())
					.filter(n -> n.startsWith("cablecar_") && !n.equals(CablecarGeometryExporter.FILE)).toList()).isEmpty();
		}
		assertThat(dir.resolve(CablecarGeometryExporter.FILE)).exists();
		assertThat(dir.resolve("output_cablecar.xml")).exists();
	}

	@Test
	void filesAreWrittenInFirstLastAndEveryNthIteration() {
		Config config = config("interval", "fixture-6seat.xml");
		config.controller().setLastIteration(4);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteAnalysisInterval(3);
		run("interval", config, 13);

		for (int it = 0; it <= 4; it++) {
			boolean expected = it == 0 || it == 3 || it == 4;
			for (String file : FILES) {
				assertThat(new File(iterationFile("interval", it, file)).exists()).as("it.%d %s", it, file).isEqualTo(expected);
			}
		}
	}

	@Test
	void sharingCountsFromEvents() {
		Scenario scenario = CreateCablecarGridExample.createScenario(config("sharing", "fixture-sharing.xml"));
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 3, 0.0, 1.0, "fixed_");
		SimulationRun.run(scenario, new CablecarModule());

		StationRow a = stationsRow(iterationFile("sharing", 0, "cablecar_stations.csv"), "A", "AB");
		assertThat(a.closedBySharingLimit()).isGreaterThanOrEqualTo(1);
		assertThat(a.meanOccupancyAtDeparture()).isPositive();
		assertThat(a.cabinsLeftWithFreeSeatsWhileWaiting()).isGreaterThanOrEqualTo(1);
		assertThat(a.boardings()).isEqualTo(3);
	}

	/** The cabin drivers enter their vehicles and a normal run has no duplicate queue entries: nothing is unmatched. */
	@Test
	void aNormalRunHasNoLateAndNoUnmatchedEvents() {
		Scenario scenario = CreateCablecarGridExample.createScenario(config("clean", "fixture-6seat.xml"));
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 13, 0.0, 0.0, "fixed_");
		CablecarServiceIndex index = CablecarServiceIndex.build(
			(CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME), scenario.getTransitSchedule());
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(index, AnalysisSettings.DEFAULTS);
		analysis.startIteration(0, row -> {
		});
		EventsManager manager = EventsUtils.createEventsManager();
		manager.addHandler(analysis);
		manager.initProcessing();
		events.iteration(0).forEach(manager::processEvent);
		manager.finishProcessing();

		assertThat(events.ofType(TransitDriverStartsEvent.class)).isNotEmpty();
		assertThat(analysis.unmatchedEvents()).isZero();
		assertThat(analysis.lateEvents()).isZero();
		assertThat(analysis.shiftedChangePoints()).isZero();
		assertThat(analysis.checkedEvents()).isPositive();
	}

	// --- setup -------------------------------------------------------------------------------------------------

	private Config config(String run, String cablecarResource) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + run, cablecarResource);
		config.getModules().get("cablecar").addParam("boardingModel", "fifo");
		return config;
	}

	/** {@code count} travelers from A to B whose home activities all end at 00:00:00. */
	private static RecordedEvents run(String run, Config config, int count) {
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", count, 0.0, 0.0, "fixed_");
		return SimulationRun.run(scenario, new CablecarModule());
	}

	private String iterationFile(String run, int iteration, String name) {
		return utils.getOutputDirectory() + run + "/ITERS/it." + iteration + "/" + iteration + "." + name;
	}

	private static List<Map<String, String>> serviceStarted(RecordedEvents events) {
		return events.ofType(CablecarPassengerServiceEvent.class).stream().filter(e -> e.getKind() == Kind.SERVICE_STARTED)
			.map(CablecarPassengerServiceEvent::getAttributes).toList();
	}
}
