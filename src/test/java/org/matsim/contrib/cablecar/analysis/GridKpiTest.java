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
import static org.assertj.core.api.Assertions.tuple;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.stationsRow;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.testing.AnalysisFiles;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.TerminationCriterion;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/** Full grid runs: the over-iteration and per-iteration KPI files and charts appear as the gates of design §7 say. */
class GridKpiTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void overIterationAndDayOutputs() throws IOException {
		Config config = config("kpi", "fixture-6seat.xml");
		config.controller().setLastIteration(1);
		RecordedEvents events = run("kpi", config, 13);
		List<CSVRecord> stats = parse(outputFile("kpi", "cablecar_stats.csv"), ";");
		assertThat(stats).extracting(r -> r.get("iteration"), r -> r.get("rides")).containsExactly(tuple("0", "13"), tuple("1", "13"));
		assertThat(stats.getFirst().get("ptTripShare")).isEqualTo("1");
		assertThat(stats.getFirst().get("transferShare")).isEqualTo("0");
		assertThat(parse(outputFile("kpi", "cablecar_mode_shift.csv"), ";"))
			.extracting(r -> r.get("modeBefore"), r -> r.get("cablecarTrips")).containsOnly(tuple("cablecar", "13"));
		for (String kpi : List.of("rides", "waits", "los", "queue", "transfers", "load")) {
			assertThat(new File(outputFile("kpi", "cablecar_stats_" + kpi + "_L1.png"))).exists();
		}
		for (int it = 0; it <= 1; it++) {
			for (String f : List.of("boardings", "waits", "section_loads", "transfers", "od", "operation")) {
				assertThat(new File(iterationFile("kpi", it, "cablecar_" + f + ".csv"))).exists();
			}
			for (String c : List.of("boardings", "queue", "waits", "section_loads", "transfers", "los")) {
				assertThat(new File(iterationFile("kpi", it, "cablecar_" + c + "_L1.png"))).exists();
			}
		}
		int boardings = stationsRow(iterationFile("kpi", 1, "cablecar_stations.csv"), "A", "AB").boardings();
		assertThat(sum(iterationFile("kpi", 1, "cablecar_transfers.csv"), "access")).isEqualTo(boardings);
		assertThat(sumColumn(iterationFile("kpi", 1, "cablecar_od.csv"), "rides")).isEqualTo(boardings);
		assertThat(events.ofType(TransitDriverStartsEvent.class))
			.anySatisfy(e -> assertThat(e.getVehicleId().toString()).startsWith("cc_"));
	}

	/** C11: with a waiting area of one person at A, people wait outside, and every file reports them the same way. */
	@Test
	void kpiConsistencyRulesHoldWithAWaitingAreaLimit() throws IOException {
		Config config = config("limit", "fixture-6seat.xml");
		Path file = Path.of(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile());
		String text = Files.readString(file, StandardCharsets.UTF_8);
		assertThat(text).contains("boardingProfile=\"one\"/>");
		Files.writeString(file, text.replace("boardingProfile=\"one\"/>",
			"boardingProfile=\"one\" waitingAreaSquareMeters=\"60\" waitingAreaCapacity=\"1\" walkInSeconds=\"2\"/>"), StandardCharsets.UTF_8);
		run("limit", config, 13);

		String stations = iterationFile("limit", 0, "cablecar_stations.csv");
		CSVRecord a = parse(stations, ";").stream().filter(r -> r.get("station").equals("A")).findFirst().orElseThrow();
		int walkIns = Integer.parseInt(a.get("walkIns"));
		assertThat(walkIns).isPositive();
		// one place inside: everybody waiting beyond it is outside, so the most outside is one less than the most waiting
		int maxWaiting = Integer.parseInt(a.get("maxWaiting"));
		assertThat(Integer.parseInt(a.get("maxOutside"))).isBetween(maxWaiting - 1, maxWaiting);
		// at most one person stands inside on the 60 m²
		assertThat(Double.parseDouble(a.get("areaPerPersonAtPeak"))).isEqualTo(60.0);
		assertThat(a.get("areaLos")).isEqualTo("A");
		assertThat(Double.parseDouble(a.get("outsideWaitMean"))).isPositive()
			.isLessThanOrEqualTo(Double.parseDouble(a.get("outsideWaitMax")));
		// the stop at B has no queue: nobody waits outside there
		CSVRecord b = parse(stations, ";").stream().filter(r -> r.get("station").equals("B")).findFirst().orElseThrow();
		assertThat(b.get("walkIns")).isEqualTo("0");
		assertThat(b.get("maxOutside")).isEqualTo("0");
		assertThat(b.get("outsideWaitMean")).isEmpty();

		// the line KPI is the largest station value, and the boardings do not change
		List<CSVRecord> stats = parse(outputFile("limit", "cablecar_stats.csv"), ";");
		assertThat(stats.getFirst().get("maxOutside")).isEqualTo(a.get("maxOutside"));
		assertThat(stats.getFirst().get("rides")).isEqualTo(a.get("boardings"));

		// per minute: inside and outside add up to the mean waiting, and somebody waits outside
		List<CSVRecord> minutes = parse(iterationFile("limit", 0, "cablecar_queue_per_minute.csv"), ";").stream()
			.filter(r -> r.get("station").equals("A")).toList();
		assertThat(minutes).allSatisfy(r -> assertThat(Double.parseDouble(r.get("waitingInside"))
			+ Double.parseDouble(r.get("waitingOutside"))).isCloseTo(Double.parseDouble(r.get("meanWaiting")),
				org.assertj.core.api.Assertions.within(1e-9)));
		assertThat(minutes).anySatisfy(r -> assertThat(Double.parseDouble(r.get("waitingOutside"))).isPositive());

		// the operation file counts the cabins that left because a head was walking in
		assertThat(parse(iterationFile("limit", 0, "cablecar_operation.csv"), ";").stream()
			.mapToInt(r -> Integer.parseInt(r.get("walkIn"))).sum()).isEqualTo(2);
		assertThat(new File(iterationFile("limit", 0, "cablecar_queue_L1.png"))).exists();
	}

	/**
	 * A2 (§11.2): at a sample of 50 % each of the six agents brings one companion. Every file counts the companions as
	 * persons, and the consistency rules of the KPI design (§9) hold with them; the pt trip share stays per agent.
	 */
	@Test
	void kpiConsistencyRulesHoldWithCompanions() throws IOException {
		Config config = config("sampled", "fixture-6seat.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setSampleSize(0.5);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 6, 0.0, 0.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		// KPI design §9: the rides equal the boardings, the transfer sides and the OD sum to the rides, and the
		// mode-shift total equals the line's cable car trips
		String stations = iterationFile("sampled", 0, "cablecar_stations.csv");
		int boardings = AnalysisFiles.readStations(stations).stream().mapToInt(AnalysisFiles.StationRow::boardings).sum();
		int alightings = AnalysisFiles.readStations(stations).stream().mapToInt(AnalysisFiles.StationRow::alightings).sum();
		CSVRecord stats = parse(outputFile("sampled", "cablecar_stats.csv"), ";").getFirst();
		int rides = Integer.parseInt(stats.get("rides"));
		assertThat(rides).isEqualTo(boardings);
		assertThat(sum(iterationFile("sampled", 0, "cablecar_transfers.csv"), "access")).isEqualTo(rides);
		assertThat(sum(iterationFile("sampled", 0, "cablecar_transfers.csv"), "egress")).isEqualTo(alightings);
		assertThat(sumColumn(iterationFile("sampled", 0, "cablecar_od.csv"), "rides")).isEqualTo(rides);
		assertThat(sumColumn(iterationFile("sampled", 0, "cablecar_boardings.csv"), "boardings")).isEqualTo(boardings);
		assertThat(sumColumn(iterationFile("sampled", 0, "cablecar_boardings.csv"), "alightings")).isEqualTo(alightings);
		assertThat(sumColumn(iterationFile("sampled", 0, "cablecar_waits.csv"), "boarded")).isEqualTo(boardings);
		int queueEntries = sumColumn(iterationFile("sampled", 0, "cablecar_queue_per_minute.csv"), "queueEntries");
		assertThat(sumColumn(iterationFile("sampled", 0, "cablecar_waits.csv"), "queueEntries")).isEqualTo(queueEntries);
		CablecarRideAnalysis rideAnalysis = new CablecarRideAnalysis(CablecarServiceIndex.build(
			(CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME),
			scenario.getTransitSchedule()), scenario, AnalysisSettings.DEFAULTS);
		rideAnalysis.startIteration(0);
		EventsManager manager = EventsUtils.createEventsManager();
		manager.addHandler(rideAnalysis);
		manager.initProcessing();
		events.iteration(0).forEach(manager::processEvent);
		manager.finishProcessing();
		CablecarRideAnalysis.LineRides line = rideAnalysis.finish().lines().getFirst();
		assertThat(rideAnalysis.unmatchedCompanionEvents()).isZero();
		assertThat(line.rides()).isEqualTo(rides);
		assertThat(sumColumn(outputFile("sampled", "cablecar_mode_shift.csv"), "cablecarTrips"))
			.isEqualTo(line.cablecarTrips());

		// and the scale: six agents with one companion each, all served; the pt trip share stays per agent
		int persons = 12;
		assertThat(boardings).isEqualTo(persons);
		assertThat(alightings).isEqualTo(persons);
		assertThat(queueEntries).isEqualTo(persons);
		assertThat(line.cablecarTrips()).isEqualTo(persons);
		assertThat(line.agentCablecarTrips()).isEqualTo(persons / 2);
		assertThat(stats.get("ptTripShare")).isEqualTo("1");
		assertThat(stats.get("censored")).isEqualTo("0");
		List<String> passengers = AnalysisFiles.readPassengerColumn(
			iterationFile("sampled", 0, "cablecar_passengers.csv.gz"), "person");
		assertThat(passengers).hasSize(persons).filteredOn(p -> p.endsWith("#c1")).hasSize(persons / 2);
	}

	/** grid-cablecar.xml with GridRoutingTest.t14's transferring travelers: 7 "xfer_" travelers come by bus F. */
	@Test
	void feederTransfersShowTheBusLine() {
		Config config = config("t14", "grid-cablecar.xml");
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "xfer_", 7, new Coord(1010, 1010), new Coord(3900, 3000),
			Time.parseTime("07:28:00"), 3);
		SimulationRun.run(scenario, new CablecarModule());

		List<CSVRecord> access = parse(iterationFile("t14", 0, "cablecar_transfers.csv"), ";").stream()
			.filter(r -> r.get("stopFacility").equals("cc_AC_A") && r.get("side").equals("access")).toList();
		assertThat(access).extracting(r -> r.get("category"), r -> r.get("rides")).containsExactly(tuple("feeder", "7"));
	}

	@Test
	void graphsOffWritesCsvsButNoCharts() {
		Config config = config("nographs", "fixture-6seat.xml");
		config.controller().setCreateGraphsInterval(0);
		config.controller().setLastIteration(1); // a history of two iterations would draw the over-iteration charts
		run("nographs", config, 13);

		assertThat(cablecarFiles("nographs")).contains("cablecar_stats.csv").noneMatch(n -> n.endsWith(".png"));
		for (int it = 0; it <= 1; it++) {
			for (String f : List.of("boardings", "waits", "section_loads", "transfers", "od", "operation")) {
				assertThat(new File(iterationFile("nographs", it, "cablecar_" + f + ".csv"))).exists();
			}
			assertThat(cablecarFiles("nographs/ITERS/it." + it)).isNotEmpty().noneMatch(n -> n.endsWith(".png"));
		}
	}

	/** cablecar.writePassengerFile, writeTrajectories and writeVehicleAnimation switch their files off one by one. */
	@Test
	void outputSwitchesLeaveTheirFilesOut() {
		Config config = config("switches", "fixture-6seat.xml");
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		group.setWritePassengerFile(false);
		group.setWriteTrajectories(false);
		group.setWriteVehicleAnimation(false);
		run("switches", config, 13);

		assertThat(cablecarFiles("switches/ITERS/it.0"))
			.contains("0.cablecar_stations.csv", "0.cablecar_waits.csv", "0.cablecar_feeder_arrivals.csv")
			.doesNotContain("0.cablecar_passengers.csv.gz", "0.cablecar_trajectories.json", "0.cablecar_vehicles.json.gz");
		assertThat(parse(iterationFile("switches", 0, "cablecar_waits.csv"), ";"))
			.extracting(r -> Integer.parseInt(r.get("queueEntries"))).contains(13);
	}

	@Test
	void writeAnalysisIntervalZeroWritesTheHistoryButNoAnalysisFiles() {
		Config config = config("noanalysis", "fixture-6seat.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteAnalysisInterval(0);
		run("noanalysis", config, 13);

		assertThat(parse(outputFile("noanalysis", "cablecar_stats.csv"), ";"))
			.extracting(r -> r.get("iteration"), r -> r.get("rides")).containsExactly(tuple("0", "13"));
		assertThat(cablecarFiles("noanalysis/ITERS/it.0")).isEmpty();
	}

	/** Spec §12: the new files and the v1 files follow a non-default delimiter. */
	@Test
	void commaDelimiterReachesEveryFile() {
		Config config = config("comma", "fixture-6seat.xml");
		config.global().setDefaultDelimiter(",");
		run("comma", config, 13);

		assertThat(parse(outputFile("comma", "cablecar_stats.csv"), ","))
			.extracting(r -> r.get("iteration"), r -> r.get("line"), r -> r.get("rides"))
			.containsExactly(tuple("0", "L1", "13"));
		assertThat(sumColumn(iterationFile("comma", 0, "cablecar_od.csv"), "rides", ",")).isEqualTo(13);
		assertThat(firstLine(iterationFile("comma", 0, "cablecar_stations.csv"))).startsWith("station,route,stopFacility,");
	}

	/**
	 * Spec §7 and §12: a termination criterion ends the run after iteration 2 of 4. Iteration 2 writes its files only
	 * because it is the last one (interval 3), and the history holds iterations 0 to 2.
	 */
	@Test
	void earlyEndThroughTheTerminationCriterion() {
		Config config = config("early", "fixture-6seat.xml");
		config.controller().setLastIteration(4);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteAnalysisInterval(3);
		run("early", config, 13, new AbstractModule() {
			@Override
			public void install() {
				bind(TerminationCriterion.class).toInstance(new TerminationCriterion() {
					@Override
					public boolean mayTerminateAfterIteration(int iteration) {
						return iteration >= 2;
					}

					@Override
					public boolean doTerminate(int iteration) {
						return iteration >= 2;
					}
				});
			}
		});

		assertThat(new File(utils.getOutputDirectory() + "early/ITERS/it.3")).doesNotExist();
		assertThat(parse(outputFile("early", "cablecar_stats.csv"), ";")).extracting(r -> r.get("iteration"))
			.containsExactly("0", "1", "2");
		for (String f : List.of("stations", "boardings", "waits", "section_loads", "transfers", "od", "operation")) {
			assertThat(new File(iterationFile("early", 0, "cablecar_" + f + ".csv"))).exists();
			assertThat(new File(iterationFile("early", 1, "cablecar_" + f + ".csv"))).doesNotExist();
			assertThat(new File(iterationFile("early", 2, "cablecar_" + f + ".csv"))).exists();
		}
		assertThat(new File(iterationFile("early", 2, "cablecar_waits_L1.png"))).exists();
		assertThat(new File(outputFile("early", "cablecar_stats_waits_L1.png"))).exists();
	}

	/**
	 * C13: the cost file counts the cabin-km and cabin-hours of the line as the KPIs do, the energy file adds up to the kWh
	 * of the costs, and the stats file has {@code costPerDay} and {@code kWh} at its end.
	 */
	@Test
	void cablecarCabinKmAndHoursEqualTheKpis() throws IOException {
		Config config = config("costs", "fixture-6seat.xml");
		config.controller().setLastIteration(1);
		run("costs", config, 13);

		List<CSVRecord> stats = parse(outputFile("costs", "cablecar_stats.csv"), ";");
		String header = firstLine(outputFile("costs", "cablecar_stats.csv"));
		assertThat(header).contains(";censored;maxOutside;costPerDay;kWh;");
		for (int iteration = 0; iteration <= 1; iteration++) {
			int it = iteration;
			CSVRecord kpi = stats.get(it);
			List<CSVRecord> costs = parse(iterationFile("costs", it, "cablecar_costs.csv"), ";");
			// the grid also runs the buses of the pt tutorial; they are costed in the same file
			assertThat(costs).extracting(r -> r.get("line")).contains("L1", "Blue Line", "direct", "feeder");
			assertThat(costs).filteredOn(r -> r.get("line").equals("L1")).singleElement().satisfies(row -> {
				assertThat(row.get("mode")).isEqualTo("cablecar");
				assertThat(Double.parseDouble(row.get("vehicleKm"))).isEqualTo(Double.parseDouble(kpi.get("cabinKm")));
				assertThat(Double.parseDouble(row.get("vehicleHours"))).isEqualTo(Double.parseDouble(kpi.get("cabinHours")));
				assertThat(Double.parseDouble(row.get("passengerKm"))).isEqualTo(Double.parseDouble(kpi.get("passengerKm")));
				assertThat(row.get("passengers")).isEqualTo(kpi.get("rides"));
				assertThat(Double.parseDouble(row.get("vehicleKm"))).isPositive();
				assertThat(Double.parseDouble(row.get("total"))).isEqualTo(Double.parseDouble(kpi.get("costPerDay"))).isPositive();
				assertThat(Double.parseDouble(row.get("kWh"))).isEqualTo(Double.parseDouble(kpi.get("kWh")));
				double parts = 0;
				for (String column : List.of("capital", "staff", "maintenance", "insurance", "energy", "overhead")) {
					parts += Double.parseDouble(row.get(column));
				}
				assertThat(parts).isCloseTo(Double.parseDouble(row.get("total")), org.assertj.core.api.Assertions.within(1e-6));
				double energySum = parse(iterationFile("costs", it, "cablecar_energy.csv"), ";").stream()
					.mapToDouble(r -> Double.parseDouble(r.get("kWh"))).sum();
				assertThat(energySum).isCloseTo(Double.parseDouble(row.get("kWh")), org.assertj.core.api.Assertions.within(1e-6));
			});
			assertThat(firstLine(iterationFile("costs", it, "cablecar_energy.csv"))).isEqualTo("line;hour;P_roll;P_grav;P_aux;P_el;regenerated;kWh");
		}
	}

	/** With {@code cablecar.analysis} off nothing is written, the cost files included. */
	@Test
	void noCostFilesWithTheAnalysisOff() {
		Config config = config("costsoff", "fixture-6seat.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setAnalysis(false);
		run("costsoff", config, 13);

		assertThat(new File(outputFile("costsoff", "cablecar_stats.csv"))).doesNotExist();
		assertThat(cablecarFiles("costsoff/ITERS/it.0")).noneMatch(n -> n.contains("cost") || n.contains("energy"));
	}

	// --- setup -------------------------------------------------------------------------------------------------

	private Config config(String run, String cablecarResource) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + run, cablecarResource);
		config.getModules().get("cablecar").addParam("boardingModel", "fifo");
		return config;
	}

	/** {@code count} travelers from A to B whose home activities all end at 00:00:00. */
	private static RecordedEvents run(String run, Config config, int count, AbstractModule... extra) {
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", count, 0.0, 0.0, "fixed_");
		AbstractModule[] modules = new AbstractModule[extra.length + 1];
		modules[0] = new CablecarModule();
		System.arraycopy(extra, 0, modules, 1, extra.length);
		return SimulationRun.run(scenario, modules);
	}

	private String iterationFile(String run, int iteration, String name) {
		return utils.getOutputDirectory() + run + "/ITERS/it." + iteration + "/" + iteration + "." + name;
	}

	private String outputFile(String run, String name) {
		return utils.getOutputDirectory() + run + "/" + name;
	}

	/** The names of the cable car files in {@code directory}, relative to the test output directory. */
	private List<String> cablecarFiles(String directory) {
		String[] names = new File(utils.getOutputDirectory() + directory).list();
		assertThat(names).as("directory " + directory).isNotNull();
		return Arrays.stream(names).filter(n -> n.contains("cablecar_")).toList();
	}

	private static List<CSVRecord> parse(String file, String delimiter) {
		CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setHeader().setSkipHeaderRecord(true).get();
		try (BufferedReader reader = IOUtils.getBufferedReader(file);
				CSVParser parser = CSVParser.parse(reader, format)) {
			return parser.getRecords();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String firstLine(String file) {
		try (BufferedReader reader = IOUtils.getBufferedReader(file)) {
			return reader.readLine();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The sum of {@code rides} over the rows of a {@code cablecar_transfers.csv} with that {@code side}. */
	private static int sum(String file, String side) {
		return parse(file, ";").stream().filter(r -> r.get("side").equals(side))
			.mapToInt(r -> Integer.parseInt(r.get("rides"))).sum();
	}

	private static int sumColumn(String file, String column) {
		return sumColumn(file, column, ";");
	}

	private static int sumColumn(String file, String column, String delimiter) {
		return parse(file, delimiter).stream().mapToInt(r -> Integer.parseInt(r.get(column))).sum();
	}
}
