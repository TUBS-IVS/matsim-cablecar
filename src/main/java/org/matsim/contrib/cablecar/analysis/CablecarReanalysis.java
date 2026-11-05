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

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ch.sbb.matsim.config.SBBTransitConfigGroup;
import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostAnalysis;
import org.matsim.contrib.cablecar.costs.CostModel;
import org.matsim.contrib.cablecar.costs.CostParameters;
import org.matsim.contrib.cablecar.costs.CostParametersReader;
import org.matsim.contrib.cablecar.costs.CostParametersWriter;
import org.matsim.contrib.cablecar.costs.FareRevenue;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis;
import org.matsim.contrib.cablecar.events.CablecarEventsReaders;
import org.matsim.contrib.cablecar.fare.PtFareHandler;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.ConfigWriter;
import org.matsim.core.config.groups.ControllerConfigGroup;
import org.matsim.core.controler.OutputDirectoryHierarchy;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.events.MatsimEventsReader;
import org.matsim.core.network.io.MatsimNetworkReader;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.transitSchedule.api.TransitScheduleReader;
import org.matsim.vehicles.MatsimVehicleReader;

/**
 * Re-analyses a finished run from its events files (K2), without a new simulation. It reads the output config, network,
 * transit schedule and transit vehicles of the run, the cable car specification ({@code output_cablecar.xml}, or for a
 * v1 run {@code cablecar.xml}) and the events file {@code ITERS/it.N/[runId.]N.events.xml[.gz|.zst]} of every iteration
 * asked for. It sends them through the same analyses and the same {@link CablecarIterationWriter} as the live run, so the
 * files equal the live files, the feeder arrivals {@code cablecar_feeder_arrivals.csv} and the stop charts included.
 *
 * <p>
 * Every iteration asked for writes its per-iteration files into {@code it.N} of the output directory, and the
 * over-iteration files of the iterations asked for go into its root. Every iteration asked for gets its full files,
 * whatever {@code writeAnalysisInterval} of the run was. The iterations must be strictly ascending. The history starts
 * at the first iteration given, which is also the baseline of the mode before, unless
 * {@code cablecar.evaluation.modeShiftBaselineTrips} names the trips of a reference run. The charts follow
 * {@code controller.createGraphsInterval} of the run, with the last iteration given as the last one.
 *
 * <p>
 * The settings of the analysis ({@link AnalysisSettings}: the parameter set {@code cablecar.evaluation}, the output switches
 * {@code cablecar.writePassengerFile}, {@code writeTrajectories} and {@code writeVehicleAnimation}, and
 * {@code cablecar.autoAreaPerPersonSquareMeters} for a v1 {@code cablecar.xml}) are those of the run's output config, unless
 * a {@code --config:<module>.<param>=<value>} argument overrides one, as for the runner; for example
 * {@code --config:cablecar.evaluation[*=*].binMinutes=30}. A relative {@code modeShiftBaselineTrips} of the output config is
 * resolved against the run directory. The effective config, overrides included, goes into the output directory as
 * {@code [runId.]output_config.xml}.
 *
 * <p>
 * Command line: {@code --run <dir> --iterations 0,50,100 [--out <dir>] [--config:<module>.<param>=<value> ...]}; the default
 * output directory is {@code <run>/cablecar-reanalysis}.
 */
public final class CablecarReanalysis {

	private static final Logger LOG = LogManager.getLogger(CablecarReanalysis.class);

	public static final String DEFAULT_OUTPUT = "cablecar-reanalysis";
	/** The effective config of the reanalysis, the run's output config with the overrides, in the output directory. */
	public static final String OUTPUT_CONFIG = "output_config.xml";

	/** The per-iteration directory of the output directory, {@code it.N}: MATSim's, but without the {@code ITERS} level. */
	private static final String DIRECTORY_ITERATION = "it.";
	private static final String OVERRIDE_PREFIX = "--config:";
	private static final String USAGE = "usage: --run <dir> --iterations 0,50,100 [--out <dir>]"
			+ " [--config:<module>.<param>=<value> ...]";

	private CablecarReanalysis() {
	}

	public static void main(String[] args) {
		Path run = null;
		Path out = null;
		List<Integer> iterations = null;
		List<String> overrides = new ArrayList<>();
		for (int i = 0; i < args.length; i++) {
			String name = args[i];
			if (name.startsWith(OVERRIDE_PREFIX)) {
				overrides.add(name);
				continue;
			}
			if (!List.of("--run", "--iterations", "--out").contains(name) || i + 1 >= args.length) {
				throw new IllegalArgumentException(USAGE + "; got " + name);
			}
			String value = args[++i];
			switch (name) {
				case "--run" -> run = Path.of(value);
				case "--out" -> out = Path.of(value);
				default -> iterations = parseIterations(value);
			}
		}
		if (run == null || iterations == null) {
			throw new IllegalArgumentException(USAGE);
		}
		reanalyse(run, iterations, out != null ? out : run.resolve(DEFAULT_OUTPUT), overrides);
	}

	private static List<Integer> parseIterations(String value) {
		List<Integer> iterations = new ArrayList<>();
		for (String part : value.split(",")) {
			iterations.add(Integer.parseInt(part.trim()));
		}
		return iterations;
	}

	/**
	 * Re-analyses {@code iterations} of the run in {@code runDirectory} into {@code outputDirectory}. The iterations
	 * must be strictly ascending, without duplicates. Every iteration given gets its full per-iteration files, whatever
	 * {@code writeAnalysisInterval} of the run was. All events files are looked up before anything is written.
	 */
	public static void reanalyse(Path runDirectory, List<Integer> iterations, Path outputDirectory) {
		reanalyse(runDirectory, iterations, outputDirectory, List.of());
	}

	/**
	 * As {@link #reanalyse(Path, List, Path)}, with {@code overrides} ({@code --config:<module>.<param>=<value>}) applied to the
	 * run's output config before the settings of the analysis are read from it.
	 */
	public static void reanalyse(Path runDirectory, List<Integer> iterations, Path outputDirectory, List<String> overrides) {
		if (iterations.isEmpty()) {
			throw new IllegalArgumentException("no iterations given");
		}
		for (int k = 1; k < iterations.size(); k++) {
			if (iterations.get(k) <= iterations.get(k - 1)) {
				throw new IllegalArgumentException("the iterations must be strictly ascending without duplicates, got "
						+ iterations);
			}
		}
		Config config = ConfigUtils.loadConfig(findConfig(runDirectory).toString(), new CablecarConfigGroup(),
				new SBBTransitConfigGroup(), new SwissRailRaptorConfigGroup());
		if (!overrides.isEmpty()) {
			ConfigUtils.applyCommandline(config, overrides.toArray(String[]::new));
			// an override such as cablecar.sampleSize=0.5 on a run at 100 % would silently scale the bus figures: refuse invalid values
			config.checkConsistency();
			LOG.info("the output config of the run with the overrides {}", overrides);
		}
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		// a relative modeShiftBaselineTrips is resolved against the run's output_config.xml, the context of this config
		AnalysisSettings settings = AnalysisSettings.of(config);
		settings.modeShiftBaselineTrips().ifPresent(CablecarReanalysis::requireBaseline);
		String prefix = config.controller().getRunId() == null ? "" : config.controller().getRunId() + ".";
		// the run id prefix of the output files, as MATSim builds it: the hierarchy decides, not this class
		FileNames names = new FileNames(config.controller().getRunId());
		Scenario scenario = ScenarioUtils.createScenario(config);
		new MatsimNetworkReader(scenario.getNetwork()).readFile(find(runDirectory, prefix + "output_network.xml", ".zst", ".gz", "").toString());
		new TransitScheduleReader(scenario).readFile(find(runDirectory, prefix + "output_transitSchedule.xml", ".zst", ".gz", "").toString());
		new MatsimVehicleReader(scenario.getTransitVehicles())
				.readFile(find(runDirectory, prefix + "output_transitVehicles.xml", ".zst", ".gz", "").toString());
		Path specFile = findSpecification(runDirectory, prefix);
		CablecarSpecification spec = CablecarReaderXMLv1.read(toUrl(specFile), group.getAutoAreaPerPersonSquareMeters());
		scenario.addScenarioElement(CablecarSpecification.ELEMENT_NAME, spec);
		List<Path> eventsFiles = new ArrayList<>();
		for (int iteration : iterations) {
			eventsFiles.add(find(runDirectory.resolve("ITERS").resolve("it." + iteration),
					prefix + iteration + ".events.xml", ".zst", ".gz", ""));
		}
		LOG.info("re-analysing iterations {} of {} with the specification {}", iterations, runDirectory, specFile);
		// the effective config, overrides included, so that the dashboard of the reanalysis shows the settings it used
		try {
			Files.createDirectories(outputDirectory);
		} catch (IOException e) {
			throw new UncheckedIOException("cannot create " + outputDirectory, e);
		}
		if (outputDirectory.toAbsolutePath().normalize().equals(runDirectory.toAbsolutePath().normalize())) {
			LOG.warn("the reanalysis writes into the run directory: the run's {} stays as it is", OUTPUT_CONFIG);
		} else {
			new ConfigWriter(config).write(outputDirectory.resolve(prefix + OUTPUT_CONFIG).toString());
		}

		CablecarServiceIndex index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(index, settings);
		CablecarRideAnalysis rides = new CablecarRideAnalysis(index, scenario, settings);
		CablecarOperationAnalysis operation = new CablecarOperationAnalysis(index, spec, scenario.getNetwork());
		CablecarTrajectoryExporter trajectories = new CablecarTrajectoryExporter(index, spec, config);
		FeederVisitAnalysis visits = new FeederVisitAnalysis(index, scenario);
		// the costs: the run's cost file, the fare revenue from a fare handler whose money events go nowhere
		CostParameters costParameters = readCostParameters(runDirectory, prefix);
		TransitOperationAnalysis transit = new TransitOperationAnalysis(scenario);
		CostModel costModel = new CostModel(costParameters, spec, scenario.getNetwork(), scenario.getTransitSchedule(),
				scenario.getTransitVehicles(), group.getSampleSize());
		PtFareHandler fareHandler = null;
		if (group.getFareParameters().chargesAnything()) {
			fareHandler = new PtFareHandler(scenario, EventsUtils.createEventsManager());
			if (!group.getFareParameters().getFareClasses().isEmpty()) {
				LOG.warn("the fare has age classes, but the re-analysis has no population: the general fare is taken for the"
						+ " fare revenue of cablecar_costs.csv, which can therefore differ from the live file");
			}
		}
		PtFareHandler fareHandlerUsed = fareHandler;
		CostAnalysis costs = new CostAnalysis(transit, costModel,
				fareHandler == null ? FareRevenue.NONE : fareHandlerUsed::revenueByLine);
		CablecarIterationWriter writer = new CablecarIterationWriter(analysis, rides, operation, trajectories, visits,
				spec, costs,
				config.global().getDefaultDelimiter(), new CablecarIterationWriter.Files() {
					@Override
					public String output(String name) {
						return outputDirectory.resolve(names.output(name)).toString();
					}

					@Override
					public String iteration(int iteration, String name) {
						return outputDirectory.resolve(DIRECTORY_ITERATION + iteration).resolve(names.iteration(iteration, name)).toString();
					}
				}, settings, group.getSampleSize());

		int graphsInterval = config.controller().getCreateGraphsInterval();
		for (int k = 0; k < iterations.size(); k++) {
			int iteration = iterations.get(k);
			Path eventsFile = eventsFiles.get(k);
			try {
				Files.createDirectories(outputDirectory.resolve(DIRECTORY_ITERATION + iteration));
			} catch (IOException e) {
				throw new UncheckedIOException("cannot create " + outputDirectory, e);
			}
			EventsManager events = EventsUtils.createEventsManager();
			events.addHandler(analysis);
			events.addHandler(rides);
			events.addHandler(operation);
			events.addHandler(trajectories);
			events.addHandler(visits);
			events.addHandler(transit);
			if (fareHandler != null) {
				events.addHandler(fareHandler);
			}
			events.resetHandlers(iteration);
			writer.startIteration(iteration, true);
			events.initProcessing();
			MatsimEventsReader reader = CablecarEventsReaders.createEventsReader(events);
			reader.readFile(eventsFile.toString());
			events.finishProcessing();
			boolean last = k == iterations.size() - 1;
			// no mobsim here: the end is qsim.endTime of the run's output config, if it is defined and not before the
			// last event; otherwise the last event (finishIteration logs that fallback)
			double endTime = Double.NaN;
			if (config.qsim().getEndTime().isDefined()) {
				double qsimEnd = config.qsim().getEndTime().seconds();
				if (qsimEnd >= analysis.lastEventTime()) {
					endTime = qsimEnd;
				} else {
					LOG.warn("iteration {}: qsim.endTime {} s lies before the last event, {} s; the last event ends the iteration.",
							iteration, qsimEnd, analysis.lastEventTime());
				}
			}
			writer.finishIteration(iteration, OutputGates.chartsActive(iteration, last, graphsInterval), endTime);
			LOG.info("iteration {} re-analysed from {}", iteration, eventsFile);
		}
	}

	/**
	 * The effective cost parameters the run wrote ({@code output_cablecarCosts.xml}). A run from before that file existed has
	 * none: the shipped defaults then stand in, which is logged, and the costs can differ from the live ones if the run had a
	 * cost file of its own.
	 */
	static CostParameters readCostParameters(Path runDirectory, String prefix) {
		Path file = runDirectory.resolve(prefix + CostParametersWriter.FILE);
		if (Files.isRegularFile(file)) {
			return CostParametersReader.read(toUrl(file));
		}
		LOG.warn("no {} in {} (a run from before it was written): the cost files use the shipped default parameters, not the run's"
				+ " cablecar.costsFile, if it had one (fallback: defaults)", file.getFileName(), runDirectory);
		return CostParametersReader.readDefaults();
	}

	/**
	 * Fails before anything is written if the baseline trips are a file that does not exist. The output config holds
	 * {@code modeShiftBaselineTrips} as the run's config gave it; a path relative to the run's config file then usually
	 * points elsewhere from the run directory, so the message names the override.
	 */
	private static void requireBaseline(URL trips) {
		if (!"file".equals(trips.getProtocol())) {
			return;
		}
		// the path of a resolved URL may mix %20 (from the config's location) and plain spaces (from the relative path)
		File file = new File(URLDecoder.decode(trips.getPath().replace("+", "%2B"), StandardCharsets.UTF_8));
		if (!file.isFile()) {
			throw new IllegalArgumentException("the baseline trips " + file + " of cablecar.evaluation.modeShiftBaselineTrips do not "
					+ "exist; a relative path is resolved against the directory of " + OUTPUT_CONFIG + " of the run. Give the file "
					+ "with --config:cablecar.evaluation[*=*].modeShiftBaselineTrips=<path>");
		}
	}

	/** {@code output_config.xml}, or with a run id {@code <runId>.output_config.xml}, which must then be the only one. */
	private static Path findConfig(Path runDirectory) {
		Path plain = runDirectory.resolve("output_config.xml");
		if (Files.isRegularFile(plain)) {
			return plain;
		}
		try (Stream<Path> files = Files.list(runDirectory)) {
			List<Path> prefixed = files.filter(p -> p.getFileName().toString().endsWith(".output_config.xml")).toList();
			if (prefixed.size() != 1) {
				throw new IllegalArgumentException("expected output_config.xml or exactly one <runId>.output_config.xml in "
						+ runDirectory + ", found " + prefixed.size());
			}
			return prefixed.getFirst();
		} catch (IOException e) {
			throw new UncheckedIOException("cannot list " + runDirectory, e);
		}
	}

	private static Path findSpecification(Path runDirectory, String prefix) {
		for (String name : List.of(prefix + "output_cablecar.xml", "output_cablecar.xml", prefix + "cablecar.xml",
				"cablecar.xml")) {
			Path file = runDirectory.resolve(name);
			if (Files.isRegularFile(file)) {
				return file;
			}
		}
		throw new IllegalArgumentException("no output_cablecar.xml and no cablecar.xml in " + runDirectory);
	}

	/** The file {@code base} followed by one of {@code extensions} ("" for none), or an exception. */
	private static Path find(Path directory, String base, String... extensions) {
		for (String extension : extensions) {
			Path file = directory.resolve(base + extension);
			if (Files.isRegularFile(file)) {
				return file;
			}
		}
		throw new IllegalArgumentException("no " + base + "[" + String.join("|", extensions) + "] in " + directory);
	}

	/**
	 * The file names of the output: a real {@link OutputDirectoryHierarchy} builds them, so the run id prefix and the
	 * iteration number are placed as MATSim places them. The hierarchy lives in a scratch directory that is removed at once,
	 * because it would create {@code ITERS} and {@code tmp} where the reanalysis writes {@code it.N} directly; only the
	 * file name part is used.
	 */
	private static final class FileNames {

		private final OutputDirectoryHierarchy hierarchy;

		FileNames(String runId) {
			Path scratch;
			try {
				scratch = Files.createTempDirectory("cablecar-reanalysis-names");
			} catch (IOException e) {
				throw new UncheckedIOException("cannot create a scratch directory", e);
			}
			try {
				this.hierarchy = new OutputDirectoryHierarchy(scratch.resolve("out").toString(), runId,
						OutputDirectoryHierarchy.OverwriteFileSetting.overwriteExistingFiles,
						ControllerConfigGroup.CompressionType.none);
			} finally {
				deleteRecursively(scratch);
			}
		}

		String output(String name) {
			return Path.of(hierarchy.getOutputFilename(name)).getFileName().toString();
		}

		String iteration(int iteration, String name) {
			return Path.of(hierarchy.getIterationFilename(iteration, name)).getFileName().toString();
		}

		private static void deleteRecursively(Path directory) {
			try (Stream<Path> tree = Files.walk(directory)) {
				for (Path path : tree.sorted(Comparator.reverseOrder()).toList()) {
					Files.delete(path);
				}
			} catch (IOException e) {
				LOG.warn("cannot remove the scratch directory {}", directory, e);
			}
		}
	}

	private static URL toUrl(Path file) {
		try {
			return file.toUri().toURL();
		} catch (MalformedURLException e) {
			throw new IllegalArgumentException("not a file: " + file, e);
		}
	}
}
