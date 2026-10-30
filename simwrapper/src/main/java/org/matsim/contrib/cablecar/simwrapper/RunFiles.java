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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Where the files of a finished run are: the run directory, the directory with the cable car analysis files (the run
 * itself, or the output of the re-analysis) and the directory of the dashboard file, relative to which the dashboard
 * names every file.
 *
 * <p>
 * File names may carry a run id ({@code <runId>.cablecar_stats.csv}); the lookups match the end of the name.
 */
public final class RunFiles {

	private static final Pattern ITERATION = Pattern.compile("it\\.(\\d+)");

	private final Path run;
	private final Path data;
	private final Path out;

	/**
	 * @param run the run directory (network, schedule, config)
	 * @param data the directory with the cable car analysis files; the extra files of the dashboard are written here
	 * @param out the directory of the dashboard file
	 */
	public RunFiles(Path run, Path data, Path out) {
		this.run = run.toAbsolutePath().normalize();
		this.data = data.toAbsolutePath().normalize();
		this.out = out.toAbsolutePath().normalize();
	}

	public Path data() {
		return data;
	}

	/** The reference to {@code file} as the dashboard names it: relative to the dashboard file, with slashes. */
	public String ref(Path file) {
		return out.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
	}

	/** The file of the run's own outputs, such as {@code output_network.xml}, with or without {@code .zst} or {@code .gz}. */
	public Optional<Path> runFile(String base) {
		return find(run, base, true);
	}

	/** An over-iteration file of the analysis files, such as {@code cablecar_stats.csv}. */
	public Optional<Path> overFile(String name) {
		return find(data, name, false);
	}

	/** The highest iteration that has its station file, or empty if there is none. */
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

	/** A file of the last iteration, such as {@code cablecar_stations.csv}. */
	public Optional<Path> iterationFile(String name) {
		return lastIteration().flatMap(it -> iterationDirectories().stream()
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
