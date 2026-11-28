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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostModel;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.io.CablecarWriterXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.testing.AnalysisFiles;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/** K2: the files made from the events files of a grid run equal the live files byte for byte. */
class CablecarReanalysisTest {

	private static final List<String> OVER_ITERATION = List.of("cablecar_stats.csv", "cablecar_station_stats.csv",
			"cablecar_mode_shift.csv");

	/**
	 * Per iteration: three v1 files (stations, queue per minute, passengers), trajectories, the vehicle animation, the seven day
	 * CSVs (the feeder arrivals among them) and the two cost files.
	 */
	private static final int FILES_PER_ITERATION = 14;

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void filesFromTheEventsFileEqualTheLiveFiles() throws IOException {
		Path run = liveRun("run", null, ";");
		Path out = Path.of(utils.getOutputDirectory(), "re");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
	}

	@Test
	void aLateArrivalAndAnUnservedQueueReproduceTheLiveDiagnosis() throws IOException {
		Path run = Path.of(utils.getOutputDirectory(), "live");
		Config config = CreateCablecarGridExample.createConfig(run.toString(), "fixture-6seat.xml");
		config.controller().setWriteEventsInterval(1);
		config.qsim().setEndTime(1300);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 20, 0, 0, "early_");
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 1, 60, 0, "late_");
		SimulationRun.run(scenario, new CablecarModule());

		Path out = Path.of(utils.getOutputDirectory(), "reanalysis");
		CablecarReanalysis.reanalyse(run, List.of(0), out);
		Path live = run.resolve("ITERS/it.0");
		var station = AnalysisFiles.stationsRow(live.resolve("0.cablecar_stations.csv").toString(), "A", "AB");
		assertThat(station.lateArrivalAgents()).isOne();
		assertThat(station.censored()).isPositive();
		assertThat(station.waitMax()).isGreaterThanOrEqualTo(1200);
		assertSameBytes(run.resolve("cablecar_stats.csv"), out.resolve("cablecar_stats.csv"));
		for (String name : List.of("stations.csv", "queue_per_minute.csv", "waits.csv", "passengers.csv.gz")) {
			String file = "0.cablecar_" + name;
			assertSameBytes(live.resolve(file), out.resolve("it.0").resolve(file));
		}
	}

	/**
	 * A2: at a sample of 50 % the companions are in the events only, through {@code COMPANIONS_JOINED} and their own
	 * service events, so the re-analysed files must still equal the live files.
	 */
	@Test
	void reanalysisEqualsLiveWithCompanions() throws IOException {
		Path run = liveRun("sampled", null, ";", 6, 0, 0.5);
		assertThat(eventsText(run.resolve("ITERS/it.1/1.events.xml.zst"))).contains("COMPANIONS_JOINED");
		Path out = Path.of(utils.getOutputDirectory(), "re-sampled");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
		assertThat(Files.readString(run.resolve("ITERS/it.1/1.cablecar_stations.csv"))).contains(";12;");
	}

	/**
	 * The reanalysis charges the fares again only for the fare revenue of the cost files: its fare handler's money events go
	 * nowhere, so every file equals the live one, the fare revenue of all lines adds up to the money the run's events
	 * charged (not twice that), and no events or money file is written.
	 */
	@Test
	void theReanalysisChargesTheFaresOnlyForTheRevenue() throws IOException {
		Path run = liveRun("fare", null, ";", 13, 1.5);
		String events = eventsText(run.resolve("ITERS/it.1/1.events.xml.zst"));
		double charged = moneyCharged(events);
		assertThat(charged).as("the run charged fares").isPositive();
		Path out = Path.of(utils.getOutputDirectory(), "re-fare");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
		assertThat(fareRevenueOfAllLines(out.resolve("it.1/1.cablecar_costs.csv"))).isCloseTo(charged, within(1e-9));
		try (Stream<Path> files = Files.walk(out)) {
			assertThat(files.filter(Files::isRegularFile).map(p -> p.getFileName().toString().toLowerCase()))
				.noneMatch(n -> n.contains("event") || n.contains("money"));
		}
	}

	/** The money that the {@code personMoney} events of an events file charged, as a positive amount. */
	private static double moneyCharged(String events) {
		Matcher money = Pattern.compile("<event [^>]*type=\"personMoney\"[^>]*>").matcher(events);
		double charged = 0;
		while (money.find()) {
			Matcher amount = Pattern.compile("amount=\"([^\"]+)\"").matcher(money.group());
			assertThat(amount.find()).isTrue();
			charged -= Double.parseDouble(amount.group(1));
		}
		return charged;
	}

	/** The sum of {@code fareRevenue} over the rows of a {@code ;}-delimited cost file. */
	private static double fareRevenueOfAllLines(Path costs) throws IOException {
		List<String> lines = Files.readAllLines(costs);
		int column = List.of(lines.getFirst().split(";", -1)).indexOf("fareRevenue");
		assertThat(column).isNotNegative();
		return lines.stream().skip(1).mapToDouble(l -> Double.parseDouble(l.split(";", -1)[column])).sum();
	}

	private static String eventsText(Path file) throws IOException {
		try (InputStream in = IOUtils.getInputStream(file.toUri().toURL())) {
			return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		}
	}

	/** A qsim.endTime before the last event cannot end the iteration: the last event does, as in the live run. */
	@Test
	void aQsimEndBeforeTheLastEventIsIgnored() throws IOException {
		Path run = liveRun("early", null, ";", 20); // 7 people wait until the end: their wait shows the end time
		Path config = run.resolve("output_config.xml");
		String xml = Files.readString(config);
		String early = xml.replaceAll("(?<head><module name=\"qsim\"[\\s\\S]*?<param name=\"endTime\" value=\")[^\"]*", "${head}00:00:05");
		assertThat(early).isNotEqualTo(xml);
		Files.writeString(config, early);
		Path out = Path.of(utils.getOutputDirectory(), "re-early");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
	}

	/**
	 * C13: the run writes its effective cost parameters, and the reanalysis reads them instead of resolving the run's
	 * {@code costsFile}, so the cost files equal the live ones, byte for byte, with a user cost file as well.
	 */
	@Test
	void theReanalysisUsesTheCostParametersTheRunWrote() throws IOException {
		Path user = Path.of(utils.getOutputDirectory(), "user-costs.xml");
		Files.createDirectories(user.getParent());
		Files.writeString(user, """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US">
						<param name="staffCostPerHour" value="99.0" unit="USD/h" status="derived" source="test"/>
					</cablecar>
				</costParameters>""");
		Path run = liveRun("usercosts", null, ";", 13, 0, 1.0, user);
		assertThat(Files.readString(run.resolve("output_cablecarCosts.xml"))).contains("name=\"staffCostPerHour\" value=\"99.0\"");
		Path out = Path.of(utils.getOutputDirectory(), "re-usercosts");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
		assertThat(Files.mismatch(run.resolve("ITERS/it.1/1.cablecar_costs.csv"), out.resolve("it.1/1.cablecar_costs.csv"))).isEqualTo(-1L);
		assertThat(Files.mismatch(run.resolve("ITERS/it.1/1.cablecar_energy.csv"), out.resolve("it.1/1.cablecar_energy.csv"))).isEqualTo(-1L);
	}

	/**
	 * A run from before the file existed: the reanalysis falls back to the shipped defaults with a warning, and does not
	 * fail.
	 */
	@Test
	void withoutTheCostParametersFileTheReanalysisUsesTheDefaults() throws IOException {
		Path user = Path.of(utils.getOutputDirectory(), "user-costs2.xml");
		Files.createDirectories(user.getParent());
		Files.writeString(user, """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US">
						<param name="staffCostPerHour" value="99.0" unit="USD/h" status="derived" source="test"/>
					</cablecar>
				</costParameters>""");
		Path run = liveRun("oldrun", null, ";", 13, 0, 1.0, user);
		Files.delete(run.resolve("output_cablecarCosts.xml"));
		Path out = Path.of(utils.getOutputDirectory(), "re-oldrun");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		double liveStaff = staffOfL1(run.resolve("ITERS/it.1/1.cablecar_costs.csv"));
		double reanalysedStaff = staffOfL1(out.resolve("it.1/1.cablecar_costs.csv"));
		assertThat(liveStaff / reanalysedStaff).as("99 USD/h against the default 33.3").isCloseTo(99.0 / 33.3, org.assertj.core.api.Assertions.within(1e-9));
	}

	/**
	 * A run from before v2 may have routes with different headways, which the validator now refuses. The reanalysis builds the
	 * cost model without the validator: it leaves that line's cost and energy rows out, warns once, and writes the other files.
	 */
	@Test
	void aLineWithRoutesOfDifferentHeadwaysIsLeftOutOfTheCostsWithAWarning() throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "mixed", "grid-cablecar.xml");
		config.controller().setWriteEventsInterval(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		SimulationRun.run(scenario, new CablecarModule());
		Path run = Path.of(utils.getOutputDirectory(), "mixed");
		// the run's own copy of the specification, which the reanalysis prefers; its routes get 12 s and 20 s
		Path specification = run.resolve("output_cablecar.xml");
		String xml = Files.readString(specification);
		Matcher second = Pattern.compile("(<route id=\"CA\"[^>]*headwaySeconds=\")12[.]0\"").matcher(xml);
		assertThat(second.find()).as("the route CA of the written specification").isTrue();
		Files.writeString(specification, xml.substring(0, second.end(1)) + "20.0\"" + xml.substring(second.end()));

		Path out = Path.of(utils.getOutputDirectory(), "re-mixed");
		List<String> warnings = new ArrayList<>();
		try (Capture capture = new Capture(warnings)) {
			CablecarReanalysis.reanalyse(run, List.of(0), out);
		}

		assertThat(warnings).filteredOn(m -> m.contains("HEADWAY")).hasSize(1).allSatisfy(m -> assertThat(m).contains("line L1"));
		assertThat(out.resolve("it.0/0.cablecar_stations.csv")).exists();
		assertThat(out.resolve("cablecar_stats.csv")).exists();
		assertThat(Files.readAllLines(out.resolve("it.0/0.cablecar_costs.csv")).stream().filter(l -> l.startsWith("cablecar;")))
				.as("cost rows of the cable car line").isEmpty();
		assertThat(Files.readAllLines(out.resolve("it.0/0.cablecar_energy.csv"))).as("only the header").hasSize(1);
	}

	/** Collects the warnings that {@link CostModel} logs. */
	private static final class Capture extends AbstractAppender implements AutoCloseable {

		private final List<String> messages;
		private final LoggerContext context = (LoggerContext) LogManager.getContext(false);

		Capture(List<String> messages) {
			super("reanalysisCostModelCapture", null, null, true, Property.EMPTY_ARRAY);
			this.messages = messages;
			start();
			context.getConfiguration().addAppender(this);
			context.getConfiguration().getLoggerConfig(CostModel.class.getName()).addAppender(this, Level.WARN, null);
			context.updateLoggers();
		}

		@Override
		public void append(LogEvent event) {
			messages.add(event.getMessage().getFormattedMessage());
		}

		@Override
		public void close() {
			context.getConfiguration().getLoggerConfig(CostModel.class.getName()).removeAppender(getName());
			context.updateLoggers();
			stop();
		}
	}

	private static double staffOfL1(Path costs) throws IOException {
		List<String> lines = Files.readAllLines(costs);
		int column = List.of(lines.getFirst().split(";")).indexOf("staff");
		return lines.stream().skip(1).filter(l -> l.split(";")[1].equals("L1")).mapToDouble(l -> Double.parseDouble(l.split(";")[column])).findFirst().orElseThrow();
	}

	@Test
	void runIdPrefixAndCommaDelimiter() throws IOException {
		Path run = liveRun("prefixed", "r7", ",");
		Path out = Path.of(utils.getOutputDirectory(), "re-prefixed");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		assertThat(compare(run, out, "r7.")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
		assertThat(Files.readAllLines(out.resolve("r7.cablecar_stats.csv")).getFirst()).startsWith("iteration,line,");
	}

	@Test
	void gzipEventsFile() throws IOException {
		Path run = liveRun("gz", null, ";");
		Path zst = run.resolve("ITERS/it.1/1.events.xml.zst");
		try (InputStream in = IOUtils.getInputStream(zst.toUri().toURL());
				OutputStream outStream = IOUtils.getOutputStream(run.resolve("ITERS/it.1/1.events.xml.gz").toUri().toURL(), false)) {
			in.transferTo(outStream);
		}
		Files.delete(zst);
		Path out = Path.of(utils.getOutputDirectory(), "re-gz");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
	}

	@Test
	void missingEventsFileFailsBeforeAnythingIsWritten() throws IOException {
		Path run = liveRun("missing", null, ";");
		Path out = Path.of(utils.getOutputDirectory(), "re-missing");

		assertThatThrownBy(() -> CablecarReanalysis.reanalyse(run, List.of(0, 5), out))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("5.events.xml");
		assertThat(out).doesNotExist();
	}

	@Test
	void iterationsMustBeStrictlyAscending() throws IOException {
		Path run = liveRun("order", null, ";");
		Path out = Path.of(utils.getOutputDirectory(), "re-order");

		assertThatThrownBy(() -> CablecarReanalysis.reanalyse(run, List.of(1, 0), out))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("strictly ascending");
		assertThatThrownBy(() -> CablecarReanalysis.reanalyse(run, List.of(0, 0), out))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("strictly ascending");
		assertThat(out).doesNotExist();
	}

	/**
	 * The settings of the analysis come from the run's output config (here a bin of 30 min), so the files still equal the live
	 * ones; a {@code --config:} argument overrides them.
	 */
	@Test
	void theReanalysisTakesTheSettingsOfTheRunAndTheOverrides() throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "bin30", "fixture-6seat.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getEvaluationParameters().setBinMinutes(30);
		config.controller().setLastIteration(1);
		config.controller().setWriteEventsInterval(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 13, 0.0, 0.0, "fixed_");
		SimulationRun.run(scenario, new CablecarModule());
		Path run = Path.of(utils.getOutputDirectory(), "bin30");

		Path same = Path.of(utils.getOutputDirectory(), "re-same");
		CablecarReanalysis.main(new String[] { "--run", run.toString(), "--iterations", "0,1", "--out", same.toString() });
		assertThat(compare(run, same, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);

		Path other = Path.of(utils.getOutputDirectory(), "re-other");
		CablecarReanalysis.main(new String[] { "--run", run.toString(), "--iterations", "1", "--out", other.toString(),
			"--config:cablecar.evaluation[*=*].binMinutes=60", "--config:cablecar.writePassengerFile=false" });
		assertThat(other.resolve("it.1/1.cablecar_passengers.csv.gz")).doesNotExist();
		List<String> times = Files.readAllLines(other.resolve("it.1/1.cablecar_boardings.csv")).stream().skip(1)
			.map(line -> line.split(";")[4]).distinct().toList();
		assertThat(times).isNotEmpty().allMatch(t -> t.endsWith(":00:00"));
	}

	/** An override that the config refuses (a sample size of 0) fails before anything is written, and the message names it. */
	@Test
	void anInvalidOverrideFailsAndNamesTheParameter() throws IOException {
		Path run = liveRun("badoverride", null, ";");
		Path out = Path.of(utils.getOutputDirectory(), "re-badoverride");
		assertThatThrownBy(() -> CablecarReanalysis.reanalyse(run, List.of(0), out, List.of("--config:cablecar.sampleSize=0")))
				.hasMessageContaining("sampleSize");
		assertThat(out.resolve("it.0")).doesNotExist();
	}

	/**
	 * A relative {@code modeShiftBaselineTrips} is resolved against the directory of the config file, and the config keeps it as
	 * it was given, so the output config holds the same relative path. The reanalysis resolves it against the directory of the
	 * run's {@code output_config.xml}; given there, relative to the run directory, it finds the same baseline and its files
	 * equal the live ones (K2).
	 */
	@Test
	void aRelativeBaselineIsResolvedAndTheReanalysisFindsIt() throws IOException {
		baselineRoundTrip("relative", "reference");
	}

	/** The same with a space in the baseline's path and in the run directory (K2 review). */
	@Test
	void aBaselineWithASpaceInItsPathIsFoundByTheReanalysis() throws IOException {
		baselineRoundTrip("spacey run", "reference trips");
	}

	/**
	 * A baseline that is a URL already, with a plain or an encoded space, is left as written in the config and resolved at the
	 * read site to the same file, which the analysis reads.
	 */
	@Test
	void aBaselineThatIsAUrlAlreadyIsLeftAsWrittenAndRead() throws IOException {
		Path dir = Files.createDirectories(Path.of(utils.getOutputDirectory(), "with space"));
		Path trips = dir.resolve("output_trips.csv");
		Files.writeString(trips, "person;trip_number;main_mode\nfixed_0;1;car\n");
		String encoded = trips.toUri().toURL().toString();
		for (String written : List.of(encoded, encoded.replace("%20", " "))) {
			Config config = ConfigUtils.createConfig();
			config.setContext(Path.of(utils.getOutputDirectory(), "elsewhere", "config.xml").toUri().toURL());
			CablecarConfigGroup.EvaluationParameterSet evaluation = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class)
					.getEvaluationParameters();
			evaluation.setModeShiftBaselineTrips(written);
			AnalysisSettings settings = AnalysisSettings.of(config);
			assertThat(evaluation.getModeShiftBaselineTrips()).as(written).isEqualTo(written);
			assertThat(CablecarRideAnalysis.readReferenceTrips(settings.modeShiftBaselineTrips().orElseThrow())).as(written).hasSize(1);
		}
	}

	private void baselineRoundTrip(String name, String referenceDirectory) throws IOException {
		Path input = Files.createDirectories(Path.of(utils.getOutputDirectory(), name + "-input", referenceDirectory));
		Path trips = input.resolve("output_trips.csv.gz");
		try (java.io.Writer out = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(Files.newOutputStream(trips)),
				java.nio.charset.StandardCharsets.UTF_8)) {
			StringBuilder rows = new StringBuilder("person;trip_number;main_mode\n");
			for (int i = 0; i < 6; i++) {
				rows.append("fixed_").append(i).append(";1;car\n");
			}
			out.write(rows.toString());
		}
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name, "fixture-6seat.xml");
		config.controller().setLastIteration(1);
		config.controller().setWriteEventsInterval(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 13, 0.0, 0.0, "fixed_");
		// the scenario is loaded: from here the config file lies in relative-input
		config.setContext(input.getParent().resolve("config.xml").toUri().toURL());
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getEvaluationParameters()
			.setModeShiftBaselineTrips(referenceDirectory + "/output_trips.csv.gz");
		SimulationRun.run(scenario, new CablecarModule());
		Path run = Path.of(utils.getOutputDirectory(), name);
		List<String> modes = Files.readAllLines(run.resolve("cablecar_mode_shift.csv"));
		assertThat(String.join("\n", modes)).contains(";car;").contains(";unknown;");
		// the config is not rewritten: the output config names the baseline as the config did
		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getEvaluationParameters().getModeShiftBaselineTrips())
			.isEqualTo(referenceDirectory + "/output_trips.csv.gz");
		assertThat(Files.readString(run.resolve("output_config.xml")))
			.contains("value=\"" + referenceDirectory + "/output_trips.csv.gz\"");

		// from the run directory, where output_config.xml lies, the relative path names another file: the reanalysis stops
		Path out = Path.of(utils.getOutputDirectory(), name + "-re");
		assertThatThrownBy(() -> CablecarReanalysis.reanalyse(run, List.of(0, 1), out))
			.hasMessageContaining("modeShiftBaselineTrips").hasMessageContaining("--config:cablecar.evaluation[*=*].modeShiftBaselineTrips");
		assertThat(out.resolve("output_config.xml")).doesNotExist();

		// given relative to the run directory, it is resolved against the context of the output config
		String fromRun = "../" + name + "-input/" + referenceDirectory + "/output_trips.csv.gz";
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out,
			List.of("--config:cablecar.evaluation[*=*].modeShiftBaselineTrips=" + fromRun));

		assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
	}

	/** The feeder arrivals and the passenger rows of a bus feeder come out of the events file as they did live. */
	@Test
	void aBusFeederGivesTheSameFeederArrivals() throws IOException {
		Path run = liveFeederRun("feeder");
		Path out = Path.of(utils.getOutputDirectory(), "re-feeder");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
		assertThat(sumColumn(out.resolve("it.1/1.cablecar_feeder_arrivals.csv").toString(), "transferring")).isEqualTo(7);
	}

	/**
	 * The grid with its bus feeder: the transferring travelers of {@code GridKpiTest.feederTransfersShowTheBusLine}, two
	 * iterations with events in both.
	 */
	private Path liveFeederRun(String name) throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name, "grid-cablecar.xml");
		config.controller().setLastIteration(1);
		config.controller().setWriteEventsInterval(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "xfer_", 7, new Coord(1010, 1010), new Coord(3900, 3000),
			Time.parseTime("07:28:00"), 3);
		SimulationRun.run(scenario, new CablecarModule());
		Path run = Path.of(utils.getOutputDirectory(), name);
		// the run does not write the specification yet; the reanalysis reads it as the run's cablecar.xml
		CablecarWriterXMLv1.write((CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME),
				run.resolve("cablecar.xml").toString());
		return run;
	}

	/** The sum of the integer column {@code column} of a semicolon-separated file. */
	private static int sumColumn(String file, String column) {
		CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(";").setHeader().setSkipHeaderRecord(true).get();
		try (BufferedReader reader = IOUtils.getBufferedReader(file); CSVParser parser = CSVParser.parse(reader, format)) {
			return parser.getRecords().stream().mapToInt(r -> Integer.parseInt(r.get(column))).sum();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** A grid run of two iterations with events in both; returns its directory. */
	private Path liveRun(String name, String runId, String delimiter) throws IOException {
		return liveRun(name, runId, delimiter, 13);
	}

	/** As above with {@code travelers} travelers; the fixture serves 13, so more of them are left waiting. */
	private Path liveRun(String name, String runId, String delimiter, int travelers) throws IOException {
		return liveRun(name, runId, delimiter, travelers, 0);
	}

	/** As above; with a {@code fare} above 0 the run has the fare module, so its events file holds money events. */
	private Path liveRun(String name, String runId, String delimiter, int travelers, double fare) throws IOException {
		return liveRun(name, runId, delimiter, travelers, fare, 1.0);
	}

	/** As above at the sample size {@code sampleSize} (§11.2). */
	private Path liveRun(String name, String runId, String delimiter, int travelers, double fare, double sampleSize)
			throws IOException {
		return liveRun(name, runId, delimiter, travelers, fare, sampleSize, null);
	}

	/** As above with a user cost file ({@code costsFile}, an absolute path) or none. */
	private Path liveRun(String name, String runId, String delimiter, int travelers, double fare, double sampleSize,
			Path costsFile) throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name, "fixture-6seat.xml");
		if (fare > 0) {
			CablecarConfigGroup.FareParameterSet fareSet = new CablecarConfigGroup.FareParameterSet();
			fareSet.setFare(fare);
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fareSet);
		}
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setSampleSize(sampleSize);
		if (costsFile != null) {
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setCostsFile(costsFile.toAbsolutePath().toUri().toString());
		}
		config.controller().setLastIteration(1);
		config.controller().setWriteEventsInterval(1);
		config.controller().setRunId(runId);
		config.global().setDefaultDelimiter(delimiter);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", travelers, 0.0, 0.0, "fixed_");
		// CablecarModule brings the fare module with it
		SimulationRun.run(scenario, new CablecarModule());
		Path run = Path.of(utils.getOutputDirectory(), name);
		// the run does not write the specification yet; the reanalysis reads it as the run's cablecar.xml
		CablecarWriterXMLv1.write((CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME),
				run.resolve("cablecar.xml").toString());
		return run;
	}

	/** Asserts byte equality of the over-iteration files and of the non-chart files of iterations 0 and 1; returns how many. */
	private static int compare(Path run, Path out, String prefix) throws IOException {
		int compared = 0;
		for (String name : OVER_ITERATION) {
			assertSameBytes(run.resolve(prefix + name), out.resolve(prefix + name));
			compared++;
		}
		for (int it = 0; it <= 1; it++) {
			List<Path> files;
			try (Stream<Path> list = Files.list(run.resolve("ITERS/it." + it))) {
				files = list.filter(p -> p.getFileName().toString().contains("cablecar_"))
					.filter(p -> !p.getFileName().toString().endsWith(".png")).toList();
			}
			assertThat(files).hasSize(FILES_PER_ITERATION);
			for (Path file : files) {
				assertSameBytes(file, out.resolve("it." + it).resolve(file.getFileName()));
				compared++;
			}
		}
		return compared;
	}

	private static void assertSameBytes(Path live, Path reanalysed) throws IOException {
		assertThat(reanalysed).as("re-analysed " + live.getFileName()).exists();
		assertThat(Files.mismatch(live, reanalysed)).as("first differing byte of " + live.getFileName()).isEqualTo(-1L);
	}
}
