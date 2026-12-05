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

package org.matsim.contrib.cablecar.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.matsim.core.config.ReflectiveConfigGroup;

/**
 * Pins {@code docs/configuration.md} to the config group: every parameter of the {@code cablecar} group and of its parameter
 * sets has a row in the table of its section, with its default in the third cell, and every row of those tables names a
 * parameter that exists. A parameter that is added, renamed or given another default without the page fails here.
 * <p>
 * The tables have four cells: {@code | `parameter` | type | `default` | meaning |}. A default is shown as the config file
 * writes it, but a whole double without {@code .0} ({@code 1}, not {@code 1.0}); no value is {@code none}, and no upper limit
 * of an age is {@code no limit}.
 */
class ConfigurationDocsTest {

	private static final Path DOC = Path.of("docs", "configuration.md");

	@Test
	void groupCablecar() throws IOException {
		assertSection("## Config group `cablecar`", new CablecarConfigGroup());
	}

	@Test
	void stochasticSharingParameters() throws IOException {
		assertSection("## Parameter set `stochasticSharing`", new StochasticSharing());
	}

	@Test
	void parameterSetEvaluation() throws IOException {
		assertSection("## Parameter set `evaluation`", new CablecarConfigGroup().getEvaluationParameters());
	}

	@Test
	void parameterSetDashboard() throws IOException {
		assertSection("## Parameter set `dashboard`", new CablecarConfigGroup().getDashboardParameters());
	}

	@Test
	void parameterSetFare() throws IOException {
		assertSection("## Pt fare", new CablecarConfigGroup.FareParameterSet());
	}

	@Test
	void parameterSetFareClass() throws IOException {
		assertSection("### Fare classes", new CablecarConfigGroup.FareClassParameterSet());
	}

	@Test
	void checkFindsAMissingAndAWrongDefault() {
		List<String> section = List.of("| Parameter | Type | Default | Meaning |", "|---|---|---|---|",
				"| `a` | int | `1` | One. |", "| `b` | int | `3` | Two. |", "| `ghost` | int | `0` | Not a parameter. |");
		assertThat(problems(section, Map.of("a", "1.0", "b", "2", "c", "x"))).containsExactly(
				"b: the page says 3, the config group says 2", "c: no row", "ghost: the row is not a parameter");
	}

	private static void assertSection(String heading, ReflectiveConfigGroup group) throws IOException {
		List<String> section = section(Files.readAllLines(DOC), heading);
		assertThat(problems(section, group.getParams())).as(heading + " of " + DOC).isEmpty();
	}

	/** The lines after {@code heading} up to the next heading; fails if there is no such heading. */
	private static List<String> section(List<String> lines, String heading) {
		int start = lines.indexOf(heading);
		assertThat(start).as("the heading " + heading + " in " + DOC).isGreaterThanOrEqualTo(0);
		List<String> section = new ArrayList<>();
		for (int i = start + 1; i < lines.size() && !lines.get(i).startsWith("#"); i++) {
			section.add(lines.get(i));
		}
		return section;
	}

	/** What is wrong with the table rows of {@code section} against the parameters (name to the value the group gives). */
	private static List<String> problems(List<String> section, Map<String, String> parameters) {
		Map<String, String> documented = new TreeMap<>();
		for (String line : section) {
			if (!line.startsWith("| `")) {
				continue;
			}
			// cells[0] is empty (before the first bar); then the name, the type, the default and the meaning
			String[] cells = line.split("[|]");
			documented.put(unquote(cells[1].trim()), cells[3].trim());
		}
		List<String> problems = new ArrayList<>();
		for (Map.Entry<String, String> parameter : new TreeMap<>(parameters).entrySet()) {
			String cell = documented.get(parameter.getKey());
			String expected = shown(parameter.getValue());
			if (cell == null) {
				problems.add(parameter.getKey() + ": no row");
			} else if (!cell.equals("`" + expected + "`")) {
				problems.add(parameter.getKey() + ": the page says " + unquote(cell) + ", the config group says " + expected);
			}
		}
		for (String name : documented.keySet()) {
			if (!parameters.containsKey(name)) {
				problems.add(name + ": the row is not a parameter");
			}
		}
		return problems;
	}

	private static String unquote(String cell) {
		return cell.startsWith("`") && cell.endsWith("`") && cell.length() >= 2 ? cell.substring(1, cell.length() - 1) : cell;
	}

	/** A default as the page shows it. */
	private static String shown(String value) {
		if (value == null || value.isBlank() || value.equals("null")) {
			return "none";
		}
		if (value.equals(String.valueOf(Integer.MAX_VALUE))) {
			return "no limit";
		}
		return value.matches("-?[0-9]+[.]0") ? value.substring(0, value.length() - 2) : value;
	}
}
