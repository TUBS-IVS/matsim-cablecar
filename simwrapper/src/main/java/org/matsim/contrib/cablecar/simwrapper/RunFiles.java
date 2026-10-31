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

package org.matsim.contrib.cablecar.simwrapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.DashboardSettings;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;

/**
 * Where the files of a finished run are: the run directory and the directory with the cable car analysis files (the run
 * itself, or the output of the re-analysis).
 *
 * <p>
 * File names may carry a run id ({@code <runId>.cablecar_stats.csv}); the lookups match the end of the name.
 */
public final class RunFiles {

	private static final Logger LOG = LogManager.getLogger(RunFiles.class);

	private static final Pattern ITERATION = Pattern.compile("it\\.(\\d+)");

	private final Path run;
	private final Path data;
	/** The iteration the dashboard shows, or empty for the last one that has its station file. */
	private final OptionalInt iteration;
	/** Read when first asked, once. */
	private AnalysisSettings settings;
	private DashboardSettings dashboard;

	/**
	 * @param run the run directory (network, schedule, config)
	 * @param data the directory with the cable car analysis files
	 */
	public RunFiles(Path run, Path data) {
		this(run, data, OptionalInt.empty());
	}

	/**
	 * @param run the run directory (network, schedule, config)
	 * @param data the directory with the cable car analysis files
	 * @param iteration the iteration whose files the dashboard shows, or empty for the last one that has its station file
	 */
	public RunFiles(Path run, Path data, OptionalInt iteration) {
		this.run = run.toAbsolutePath().normalize();
		this.data = data.toAbsolutePath().normalize();
		this.iteration = iteration;
	}

	/** The file of the run's own outputs, such as {@code output_network.xml}, with or without {@code .zst} or {@code .gz}. */
	public Optional<Path> runFile(String base) {
		return find(run, base, true);
	}

	/**
	 * The settings of the analysis in the {@code output_config.xml} of the analysis files (a reanalysis writes its own), else
	 * of the run (the parameter set {@code cablecar.evaluation} and the
	 * output switches), or the defaults if the run has none. An output config that cannot be read also gives the defaults,
	 * with a warning.
	 */
	public AnalysisSettings analysisSettings() {
		readSettings();
		return settings;
	}

	/**
	 * The settings of the dashboard (the parameter set {@code cablecar.dashboard}) from the same {@code output_config.xml} as
	 * {@link #analysisSettings}, or the defaults if there is none or it cannot be read, with a log message.
	 */
	public DashboardSettings dashboardSettings() {
		readSettings();
		return dashboard;
	}

	/** Both settings from the effective config, a reanalysis's before the run's; the defaults, logged, if it cannot be read. */
	private void readSettings() {
		if (settings != null) {
			return;
		}
		// a reanalysis writes its effective config next to its files: it wins over the run's
		Optional<Path> config = find(data, "output_config.xml", false).or(() -> runFile("output_config.xml"));
		if (config.isEmpty()) {
			LOG.info("{} has no output_config.xml: the dashboard uses the default settings of the analysis and of the dashboard", run);
			settings = AnalysisSettings.DEFAULTS;
			dashboard = DashboardSettings.DEFAULTS;
			return;
		}
		Path file = config.get();
		try {
			Config loaded = load(file);
			settings = AnalysisSettings.of(loaded);
			dashboard = DashboardSettings.of(loaded);
			return;
		} catch (RuntimeException e) {
			// a wrong value of one parameter set (the setters reject it while the file is read) must not cost the other its values
			LOG.warn("the dashboard cannot read all settings from {}: {}; reading the parameter sets one by one", file, e.toString());
		}
		settings = readOne(file, CablecarConfigGroup.DashboardParameterSet.TYPE, "evaluation (the settings of the analysis)",
			AnalysisSettings::of, AnalysisSettings.DEFAULTS);
		dashboard = readOne(file, CablecarConfigGroup.EvaluationParameterSet.TYPE, "dashboard", DashboardSettings::of,
			DashboardSettings.DEFAULTS);
	}

	private static Config load(Path file) {
		return ConfigUtils.loadConfig(file.toString(), new CablecarConfigGroup());
	}

	/**
	 * The settings {@code reader} makes from {@code file} with the parameter set {@code without} left out of it (the other set's
	 * values must not matter), or {@code defaults} with a warning that names the set that fell back.
	 */
	private static <T> T readOne(Path file, String without, String what, java.util.function.Function<Config, T> reader, T defaults) {
		Path copy = null;
		try {
			String text = Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
			copy = Files.createTempFile("cablecar-config", ".xml");
			Files.writeString(copy, text.replaceAll("(?s)<parameterset\\s+type=\"" + without + "\"[^>]*>.*?</parameterset>", ""),
				java.nio.charset.StandardCharsets.UTF_8);
			return reader.apply(load(copy));
		} catch (IOException | RuntimeException e) {
			LOG.warn("the dashboard cannot read the {} settings from {}, it uses the defaults of that set (fallback): {}", what, file,
				e.toString());
			return defaults;
		} finally {
			if (copy != null) {
				try {
					Files.deleteIfExists(copy);
				} catch (IOException e) {
					LOG.warn("cannot delete {}", copy);
				}
			}
		}
	}

	/** An over-iteration file of the analysis files, such as {@code cablecar_stats.csv}. */
	public Optional<Path> overFile(String name) {
		return find(data, name, false);
	}

	/** The highest iteration that has its station file, or empty if there is none: the run's last, whatever iteration is shown. */
	public Optional<Integer> lastIteration() {
		int best = -1;
		for (Path dir : iterationDirectories()) {
			Matcher m = ITERATION.matcher(dir.getFileName().toString());
			if (m.matches() && find(dir, "cablecar_stations.csv", false).isPresent()) {
				best = Math.max(best, Integer.parseInt(m.group(1)));
			}
		}
		return best < 0 ? Optional.empty() : Optional.of(best);
	}

	/**
	 * The iteration the dashboard shows: the one this object was made with if it has its station file, else (if none was given)
	 * {@link #lastIteration()}; empty if there is none.
	 */
	public Optional<Integer> shownIteration() {
		if (iteration.isEmpty()) {
			return lastIteration();
		}
		for (Path dir : iterationDirectories()) {
			if (dir.getFileName().toString().equals("it." + iteration.getAsInt()) && find(dir, "cablecar_stations.csv", false).isPresent()) {
				return Optional.of(iteration.getAsInt());
			}
		}
		return Optional.empty();
	}

	/** A file of the shown iteration ({@link #shownIteration()}), such as {@code cablecar_stations.csv}. */
	public Optional<Path> iterationFile(String name) {
		return shownIteration().flatMap(it -> iterationDirectories().stream()
			.filter(d -> d.getFileName().toString().equals("it." + it)).findFirst()
			.flatMap(d -> find(d, name, false)));
	}

	private List<Path> iterationDirectories() {
		List<Path> result = new ArrayList<>();
		for (Path parent : List.of(data.resolve("ITERS"), data)) {
			if (!Files.isDirectory(parent)) {
				continue;
			}
			try (Stream<Path> dirs = Files.list(parent)) {
				dirs.filter(p -> Files.isDirectory(p) && ITERATION.matcher(p.getFileName().toString()).matches())
					.forEach(result::add);
			} catch (IOException e) {
				throw new UncheckedIOException("cannot list " + parent, e);
			}
		}
		return result;
	}

	/** A regular file whose name is {@code name}, or ends in {@code .name} (a run id or an iteration number in front). */
	private static Optional<Path> find(Path directory, String name, boolean compressionAllowed) {
		if (!Files.isDirectory(directory)) {
			return Optional.empty();
		}
		try (Stream<Path> files = Files.list(directory)) {
			return files.filter(Files::isRegularFile).filter(p -> matches(p.getFileName().toString(), name, compressionAllowed))
				.sorted().findFirst();
		} catch (IOException e) {
			throw new UncheckedIOException("cannot list " + directory, e);
		}
	}

	private static boolean matches(String file, String name, boolean compressionAllowed) {
		for (String suffix : compressionAllowed ? List.of("", ".zst", ".gz") : List.of("")) {
			String full = name + suffix;
			if (file.equals(full) || file.endsWith("." + full)) {
				return true;
			}
		}
		return false;
	}
}
