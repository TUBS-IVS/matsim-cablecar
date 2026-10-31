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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.cablecar.analysis.CablecarReanalysis;
import org.matsim.contrib.cablecar.analysis.CablecarVehicleAnimationWriter;
import org.matsim.simwrapper.SimWrapper;

/**
 * Writes the cable car dashboard for a finished run: {@code --run <dir> [--out <dir>] [--iteration N] [--no-reanalysis]}. The dashboard file
 * {@code dashboard-cablecar.yaml} goes into {@code --out}, by default the run directory, and shows in SimWrapper next
 * to the run's own files. The dashboard names only files in {@code <out>/analysis/cablecar}, which the command writes
 * there ({@link DashboardData#write}), so an {@code --out} outside the run directory works as well.
 *
 * <p>
 * If the run has no cable car analysis files (a run of v1, or one with {@code cablecar.analysis} off), or none with the cabin
 * animation although its config wrote it (a run from before the animation file existed), the command first runs
 * {@link CablecarReanalysis} over the iterations that have an events file, with the animation on; a run whose config switched
 * the animation off ({@code cablecar.writeVehicleAnimation}) keeps its own files, and the Live view shows a text block instead; the files go to
 * {@code <run>/cablecar-reanalysis}, which the dashboard then reads; {@code --no-reanalysis} fails instead. The dashboard shows the
 * last iteration with analysis files, or the one {@code --iteration} names. The wait bounds and the bin of the dashboard and
 * the settings of {@code cablecar.dashboard} (zoom, radius, breakpoints, colors) are those of the run's {@code output_config.xml}
 * (or of the reanalysis's effective config); {@code cablecar.dashboard.enabled} only decides whether a run adds the dashboard
 * itself, not whether this command writes it.
 */
public final class CablecarDashboardCli {

	private static final Logger LOG = LogManager.getLogger(CablecarDashboardCli.class);

	public static final String DASHBOARD_FILE = "dashboard-cablecar.yaml";

	/** The reanalysis for the dashboard writes the animation, whatever the run's config says. */
	static final String ANIMATION_ON = "--config:cablecar.writeVehicleAnimation=true";

	private static final Pattern EVENTS = Pattern.compile("(?:.*\\.)?(\\d+)\\.events\\.xml(?:\\.gz|\\.zst)?");

	private CablecarDashboardCli() {
	}

	private static final String USAGE = "usage: --run <dir> [--out <dir>] [--iteration N] [--no-reanalysis]";

	public static void main(String[] args) {
		Path run = null;
		Path out = null;
		OptionalInt iteration = OptionalInt.empty();
		boolean reanalysis = true;
		for (int i = 0; i < args.length; i++) {
			if (args[i].equals("--no-reanalysis")) {
				reanalysis = false;
				continue;
			}
			if (!List.of("--run", "--out", "--iteration").contains(args[i]) || i + 1 >= args.length) {
				throw new IllegalArgumentException(USAGE + "; got " + args[i]);
			}
			String name = args[i];
			String value = args[++i];
			switch (name) {
				case "--run" -> run = Path.of(value);
				case "--out" -> out = Path.of(value);
				default -> {
					try {
						iteration = OptionalInt.of(Integer.parseInt(value));
					} catch (NumberFormatException e) {
						throw new IllegalArgumentException(USAGE + "; --iteration takes a whole number, got " + value, e);
					}
				}
			}
		}
		if (run == null) {
			throw new IllegalArgumentException(USAGE);
		}
		Path yaml = write(run, out != null ? out : run, iteration, reanalysis);
		LOG.info("wrote {}", yaml);
	}

	/** Writes the dashboard for {@code run} into {@code out} and returns the dashboard file. */
	public static Path write(Path run, Path out) {
		return write(run, out, OptionalInt.empty(), true);
	}

	/**
	 * As {@link #write(Path, Path)}, showing {@code iteration} if given (it must have its analysis files) instead of the last
	 * one; without {@code reanalysis} a run that has no analysis files is an error and nothing is analysed or written.
	 */
	public static Path write(Path run, Path out, OptionalInt iteration, boolean reanalysis) {
		if (!Files.isDirectory(run)) {
			throw new IllegalArgumentException("not a run directory: " + run);
		}
		iteration.ifPresent(n -> checkIteration(run, n));
		Path data = dataDirectory(run, reanalysis);
		LOG.info("the dashboard reads the cable car files of {}", data);
		RunFiles runFiles = new RunFiles(run, data, iteration);
		if (iteration.isPresent() && runFiles.shownIteration().isEmpty()) {
			throw new IllegalArgumentException("the run " + run + " has no cable car analysis files for iteration "
				+ iteration.getAsInt() + " (--iteration) in " + data);
		}
		try {
			// the dashboard names its extra files as SimWrapper does, analysis/cablecar/<file> next to the dashboard file;
			// a finished run has everything, so they are written now and not by SimWrapper's run command
			DashboardData.write(runFiles, out.resolve("analysis").resolve("cablecar"));
			Files.createDirectories(out);
			Path scratch = Files.createTempDirectory("cablecar-dashboard");
			try {
				SimWrapper simWrapper = SimWrapper.create();
				simWrapper.addDashboard(new CablecarDashboard(DashboardPlan.finished(runFiles,
					data.equals(run) ? "" : run.toAbsolutePath().normalize().relativize(data.toAbsolutePath().normalize()).toString())));
				simWrapper.generate(scratch);
				Path yaml = out.resolve(DASHBOARD_FILE);
				Files.move(generated(scratch), yaml, StandardCopyOption.REPLACE_EXISTING);
				return yaml;
			} finally {
				try (Stream<Path> files = Files.walk(scratch)) {
					files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("cannot write the dashboard to " + out, e);
		}
	}

	/**
	 * Fails if the run has neither an events file nor analysis files of iteration {@code n}, before anything is analysed or written.
	 * The files of that iteration may still be missing after the check (the analysis interval skips iterations); the caller checks that.
	 */
	static void checkIteration(Path run, int n) {
		List<Integer> known = new ArrayList<>(iterationsWithEvents(run));
		for (Path directory : List.of(run, run.resolve(CablecarReanalysis.DEFAULT_OUTPUT))) {
			for (Path dir : iterationDirectories(directory)) {
				try (Stream<Path> files = Files.list(dir)) {
					if (files.anyMatch(p -> p.getFileName().toString().endsWith("cablecar_stations.csv"))) {
						known.add(Integer.parseInt(dir.getFileName().toString().substring("it.".length())));
					}
				} catch (IOException e) {
					throw new UncheckedIOException("cannot list " + dir, e);
				}
			}
		}
		if (!known.contains(n)) {
			throw new IllegalArgumentException("the run " + run + " has no events file and no cable car analysis files for iteration " + n
				+ " (--iteration); the run has " + known.stream().distinct().sorted().toList());
		}
	}

	/** The one dashboard file SimWrapper generated in {@code scratch}; anything else is an error. */
	static Path generated(Path scratch) throws IOException {
		try (Stream<Path> files = Files.list(scratch)) {
			List<Path> yamls = files.filter(p -> p.getFileName().toString().matches("dashboard-.*\\.yaml")).toList();
			if (yamls.size() != 1) {
				throw new IllegalStateException("SimWrapper was expected to generate exactly one dashboard file, but made "
						+ yamls.size() + ": " + yamls);
			}
			return yamls.getFirst();
		}
	}

	/**
	 * The directory with the cable car analysis files of the run: the run itself if it has them, else the output of
	 * {@link CablecarReanalysis}, which is run now unless it is already there; with {@code reanalysis} false the run without
	 * analysis files is an error instead.
	 */
	static Path dataDirectory(Path run, boolean reanalysis) {
		if (hasAnalysisFiles(run)) {
			return run;
		}
		Path reanalysed = run.resolve(CablecarReanalysis.DEFAULT_OUTPUT);
		if (hasAnalysisFiles(reanalysed)) {
			return reanalysed;
		}
		if (!reanalysis) {
			throw new IllegalArgumentException("the run " + run + " has no cable car analysis files with the cabin animation ("
					+ CablecarVehicleAnimationWriter.FILE + ", which the dashboard needs), and --no-reanalysis forbids analysing"
					+ " its events; leave the flag out to analyse them");
		}
		List<Integer> iterations = iterationsWithEvents(run);
		if (iterations.isEmpty()) {
			throw new IllegalArgumentException("the run " + run + " has no cable car analysis files with the cabin animation ("
					+ CablecarVehicleAnimationWriter.FILE + ", which the dashboard needs) and no events file"
					+ " ITERS/it.N/N.events.xml to analyse; run it with the events file written");
		}
		LOG.info("no cable car analysis files with the cabin animation in {}: re-analysing iterations {} with {}", run, iterations,
				ANIMATION_ON);
		CablecarReanalysis.reanalyse(run, iterations, reanalysed, List.of(ANIMATION_ON));
		return reanalysed;
	}

	/**
	 * Whether {@code directory} has the over-iteration KPI file and, in some iteration, the station file and the animation file;
	 * the animation file only if the config of the directory ({@code output_config.xml}, see {@link RunFiles#analysisSettings})
	 * did not switch it off. Analysis files without an animation the config wrote are logged.
	 */
	static boolean hasAnalysisFiles(Path directory) {
		if (!Files.isDirectory(directory)) {
			return false;
		}
		try (Stream<Path> top = Files.list(directory)) {
			if (top.noneMatch(p -> p.getFileName().toString().endsWith("cablecar_stats.csv"))) {
				return false;
			}
		} catch (IOException e) {
			throw new UncheckedIOException("cannot list " + directory, e);
		}
		boolean animationWritten = new RunFiles(directory, directory).analysisSettings().writeVehicleAnimation();
		boolean withoutAnimation = false;
		for (Path dir : iterationDirectories(directory)) {
			try (Stream<Path> files = Files.list(dir)) {
				List<String> names = files.map(p -> p.getFileName().toString()).toList();
				if (names.stream().anyMatch(n -> n.endsWith("cablecar_stations.csv"))) {
					if (!animationWritten || names.stream().anyMatch(n -> n.endsWith(CablecarVehicleAnimationWriter.FILE))) {
						return true;
					}
					withoutAnimation = true;
				}
			} catch (IOException e) {
				throw new UncheckedIOException("cannot list " + dir, e);
			}
		}
		if (withoutAnimation) {
			LOG.warn("{} has cable car analysis files but no cabin animation ({}), although its config writes it: a run from before"
					+ " the file existed; the dashboard needs it", directory, CablecarVehicleAnimationWriter.FILE);
		}
		return false;
	}

	/** The iterations of the run that have an events file, ascending. */
	private static List<Integer> iterationsWithEvents(Path run) {
		List<Integer> iterations = new ArrayList<>();
		for (Path dir : iterationDirectories(run)) {
			try (Stream<Path> files = Files.list(dir)) {
				files.map(p -> EVENTS.matcher(p.getFileName().toString())).filter(Matcher::matches)
						.map(m -> Integer.parseInt(m.group(1))).findFirst().ifPresent(iterations::add);
			} catch (IOException e) {
				throw new UncheckedIOException("cannot list " + dir, e);
			}
		}
		return iterations.stream().sorted().toList();
	}

	/** The {@code ITERS/it.N} directories of a run, or the {@code it.N} directories of a re-analysis output. */
	private static List<Path> iterationDirectories(Path directory) {
		List<Path> result = new ArrayList<>();
		for (Path parent : List.of(directory.resolve("ITERS"), directory)) {
			if (!Files.isDirectory(parent)) {
				continue;
			}
			try (Stream<Path> dirs = Files.list(parent)) {
				dirs.filter(p -> Files.isDirectory(p) && p.getFileName().toString().matches("it\\.\\d+")).forEach(result::add);
			} catch (IOException e) {
				throw new UncheckedIOException("cannot list " + parent, e);
			}
		}
		return result;
	}
}
