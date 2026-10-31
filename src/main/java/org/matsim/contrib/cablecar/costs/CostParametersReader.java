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

package org.matsim.contrib.cablecar.costs;

import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Stack;
import java.util.TreeMap;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.Mode;
import org.matsim.contrib.cablecar.costs.CostParameters.BusCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.Finance;
import org.matsim.contrib.cablecar.costs.CostParameters.Param;
import org.matsim.contrib.cablecar.costs.CostParameters.PriceLevel;
import org.matsim.contrib.cablecar.costs.CostParameters.Status;
import org.matsim.contrib.cablecar.io.CablecarFormatException;
import org.matsim.contrib.cablecar.supply.CablecarValidationException;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.utils.io.MatsimXmlParser;
import org.xml.sax.Attributes;
import org.xml.sax.SAXParseException;

/**
 * Reads the cost parameter file of design section 12.1: the defaults shipped as the resource
 * {@value #DEFAULTS_RESOURCE}, and optionally a user file ({@code cablecar.costsFile}) that replaces the defaults key by key.
 * The keys are technology, price level and parameter name for the cable car; bus type and parameter name for a bus; the vehicle
 * type for a {@code lineType}. A key of the user file replaces the whole parameter, value, unit, status and source together.
 * <p>
 * A file that is not well-formed XML or has the wrong root is a {@link CablecarFormatException}. Everything else that is wrong
 * (a missing attribute, an unknown status, a value that is not a number, a missing required parameter, a line type that names
 * an unknown bus type) is a {@link ValidationProblem} with the code {@link Code#COSTS}; the reader collects all of them and
 * throws one {@link CablecarValidationException}.
 * <p>
 * A file that declares {@code <!DOCTYPE costParameters SYSTEM "cablecar_costs_v1.dtd">} is validated against {@value #DTD},
 * which the parser finds on the classpath under {@code /dtd/} ({@link ValidationType#DTD_ONLY}, as the readers of MATSim); an
 * element or attribute the DTD does not know is then a {@link CablecarFormatException} at its line. The DTD makes every
 * attribute optional, so that all other problems are still collected. A file without the DOCTYPE is read unvalidated, and an
 * unknown element or attribute in it is a COSTS problem.
 */
public final class CostParametersReader extends MatsimXmlParser {

	/** The DTD of the format, as the DOCTYPE of a file names it. */
	public static final String DTD = "cablecar_costs_v1.dtd";

	private static final Logger LOG = LogManager.getLogger(CostParametersReader.class);

	/** The classpath location of the default parameters. */
	public static final String DEFAULTS_RESOURCE = "/cablecar/cablecar-costs.xml";

	private static final String DEFAULT_TECHNOLOGY_ATTRIBUTE = "defaultTechnology";
	private static final String DEFAULT_BUS_TYPE_ATTRIBUTE = "defaultBusType";

	private static final double SHARE_TOLERANCE = 1e-6;

	/** The attributes a {@code cablecar} element may have. */
	private static final List<String> CABLECAR_ATTRIBUTES = List.of("technology", "priceLevel", CostParameters.ENERGY_MODE,
			CostParameters.REGENERATION);

	private static final List<String> ROOT_ATTRIBUTES = List.of("currency", "priceYear");
	private static final List<String> FINANCE_ATTRIBUTES = List.of("interestRate", "status", "source", "daysPerYear");
	private static final List<String> BUS_TYPE_ATTRIBUTES = List.of("id");
	private static final List<String> LINE_TYPE_ATTRIBUTES = List.of("vehicleType", "busType");
	private static final List<String> PARAM_ATTRIBUTES = List.of("name", "value", "unit", "status", "source");
	/** The attributes of the {@code scenario} element; the two defaults are optional. */
	private static final List<String> SCENARIO_ATTRIBUTES = List.of("cablecarPriceLevel", DEFAULT_TECHNOLOGY_ATTRIBUTE,
			DEFAULT_BUS_TYPE_ATTRIBUTE);

	/** The open elements while parsing; the first is the root. */
	private final Stack<XmlElement> open = new Stack<>();
	private XmlElement root;

	private CostParametersReader() {
		super(ValidationType.DTD_ONLY);
	}

	/** The shipped defaults. */
	public static CostParameters readDefaults() {
		return read(null);
	}

	/** The shipped defaults, with the keys of the user file replaced; {@code userFile} may be null for the defaults alone. */
	public static CostParameters read(URL userFile) {
		URL defaults = CostParametersReader.class.getResource(DEFAULTS_RESOURCE);
		if (defaults == null) {
			throw new CablecarFormatException("the default cost parameters " + DEFAULTS_RESOURCE + " are missing from the classpath");
		}
		return read(defaults, userFile);
	}

	/** The parameters of {@code base}, with the keys of {@code userFile} (which may be null) replacing them. */
	public static CostParameters read(URL base, URL userFile) {
		List<ValidationProblem> problems = new ArrayList<>();
		Content merged = parse(base, problems);
		if (userFile != null) {
			Content user = parse(userFile, problems);
			merged.overrideWith(user, label(userFile), problems);
			LOG.info("cost parameters: defaults, replaced by {}", userFile);
		}
		CostParameters result = merged.build(label(userFile != null ? userFile : base), problems);
		if (!problems.isEmpty()) {
			throw new CablecarValidationException(problems);
		}
		return result;
	}

	private static String label(URL url) {
		String path = url.getPath();
		return path.substring(path.lastIndexOf('/') + 1);
	}

	/** The content of one file, before the merge. */
	private static final class Content {
		String currency;
		Integer priceYear;
		Double interestRate;
		Integer daysPerYear;
		Status financeStatus;
		String financeSource;
		final Map<String, Map<String, Param>> cablecar = new LinkedHashMap<>();
		final Map<String, String[]> cablecarKeys = new LinkedHashMap<>();
		/** The energy modes and regeneration switches the blocks give; a block without the attribute has no entry. */
		final Map<String, Mode> energyModes = new LinkedHashMap<>();
		final Map<String, Boolean> regeneration = new LinkedHashMap<>();
		final Map<String, Map<String, Param>> busTypes = new LinkedHashMap<>();
		final Map<String, String> lineTypes = new LinkedHashMap<>();
		PriceLevel level;
		/** The defaults the scenario element names; null if it does not. */
		String defaultTechnology;
		String defaultBusType;

		void overrideWith(Content user, String file, List<ValidationProblem> problems) {
			if (user.currency != null && !user.currency.equals(currency)) {
				problems.add(problem("costs file " + file, "currency " + user.currency + " differs from the defaults' " + currency
						+ "; the reader does not convert, so give the amounts in " + currency));
			}
			if (user.priceYear != null && !user.priceYear.equals(priceYear)) {
				problems.add(problem("costs file " + file, "priceYear " + user.priceYear + " differs from the defaults' " + priceYear
						+ "; the reader does not convert, so give the amounts at price base " + priceYear));
			}
			if (user.interestRate != null) {
				interestRate = user.interestRate;
				financeStatus = user.financeStatus;
				financeSource = user.financeSource;
			}
			if (user.daysPerYear != null) {
				daysPerYear = user.daysPerYear;
			}
			user.cablecar.forEach((k, params) -> {
				cablecar.computeIfAbsent(k, x -> new LinkedHashMap<>()).putAll(params);
				cablecarKeys.putIfAbsent(k, user.cablecarKeys.get(k));
			});
			energyModes.putAll(user.energyModes);
			regeneration.putAll(user.regeneration);
			user.busTypes.forEach((k, params) -> busTypes.computeIfAbsent(k, x -> new LinkedHashMap<>()).putAll(params));
			lineTypes.putAll(user.lineTypes);
			if (user.level != null) {
				level = user.level;
			}
			if (user.defaultTechnology != null) {
				defaultTechnology = user.defaultTechnology;
			}
			if (user.defaultBusType != null) {
				defaultBusType = user.defaultBusType;
			}
		}

		CostParameters build(String file, List<ValidationProblem> problems) {
			if (interestRate == null || interestRate < 0 || interestRate >= 1) {
				problems.add(problem("costs file " + file + ", finance", "interestRate must be in [0, 1), but is " + interestRate));
			}
			if (daysPerYear == null || daysPerYear < 1) {
				problems.add(problem("costs file " + file + ", finance", "daysPerYear must be at least 1, but is " + daysPerYear));
			}
			if (level == null) {
				problems.add(problem("costs file " + file, "no scenario element with cablecarPriceLevel"));
			}
			Map<String, CablecarCosts> cablecars = new LinkedHashMap<>();
			cablecar.forEach((k, params) -> {
				String[] tl = cablecarKeys.get(k);
				String where = "cablecar " + k;
				Mode mode = energyModes.getOrDefault(k, Mode.PHYSICS);
				boolean regenerates = regeneration.getOrDefault(k, false);
				checkCablecar(where, params, mode, regenerates, problems);
				if (regenerates && mode != Mode.PHYSICS) {
					problems.add(problem(where, "regeneration is on, but it applies to the energyMode " + Mode.PHYSICS.id()
							+ " only, not to " + mode.id()));
				}
				cablecars.put(k, new CablecarCosts(tl[0], PriceLevel.valueOf(tl[1]), params, mode, regenerates));
			});
			Map<String, BusCosts> buses = new LinkedHashMap<>();
			busTypes.forEach((id, params) -> {
				checkBus("busType " + id, params, problems);
				buses.put(id, new BusCosts(id, params));
			});
			String technologyDefault = defaultTechnology == null ? CostModel.DEFAULT_TECHNOLOGY : defaultTechnology;
			String busTypeDefault = defaultBusType == null ? CostParameters.DEFAULT_BUS_TYPE : defaultBusType;
			boolean technologyKnown = level == null
					? cablecar.keySet().stream().anyMatch(k -> cablecarKeys.get(k)[0].equals(technologyDefault))
					: cablecar.containsKey(CostParameters.key(technologyDefault, level));
			if (!technologyKnown) {
				problems.add(problem("costs file " + file + ", scenario", DEFAULT_TECHNOLOGY_ATTRIBUTE + " '" + technologyDefault
						+ "' has no cablecar element" + (level == null ? "" : " at the price level " + level) + "; known: "
						+ cablecar.keySet().stream().sorted().toList()));
			}
			if (!busTypes.containsKey(busTypeDefault)) {
				problems.add(problem("costs file " + file + ", scenario", DEFAULT_BUS_TYPE_ATTRIBUTE + " '" + busTypeDefault
						+ "' is not a busType id; known: " + sorted(busTypes.keySet())));
			}
			lineTypes.forEach((vehicleType, busType) -> {
				if (!busTypes.containsKey(busType)) {
					problems.add(problem("lineType " + vehicleType, "maps to the unknown bus type '" + busType + "'"));
				}
			});
			Finance finance = new Finance(interestRate == null ? 0 : interestRate, daysPerYear == null ? 365 : daysPerYear,
					financeStatus == null ? Status.UNSOURCED : financeStatus, financeSource == null ? "" : financeSource);
			return new CostParameters(currency, priceYear == null ? 0 : priceYear, finance, cablecars, buses, lineTypes, level,
					technologyDefault, busTypeDefault);
		}
	}

	/**
	 * The parameters a technology needs: the cost parameters of every block, and the inputs of its energy mode (I3), so that a
	 * block a user adds fails here, when the run starts, and not in the cost model at the end of the first iteration.
	 */
	private static void checkCablecar(String where, Map<String, Param> params, Mode mode, boolean regenerates,
			List<ValidationProblem> problems) {
		for (String name : sorted(CostParameters.REQUIRED_CABLECAR)) {
			if (!params.containsKey(name)) {
				problems.add(problem(where, "missing parameter '" + name + "'"));
			}
		}
		for (String name : CostParameters.cablecarEnergyParameters(mode, regenerates)) {
			if (!params.containsKey(name)) {
				problems.add(problem(where, "missing parameter '" + name + "', which energyMode " + mode.id()
						+ (name.equals(CostParameters.REGEN_EFFICIENCY) ? " with regeneration" : "") + " needs"));
			}
		}
		if (params.keySet().containsAll(List.of(CostParameters.STRUCTURES_SHARE, CostParameters.ELECTROMECHANICAL_SHARE,
				CostParameters.VEHICLES_AND_ROPES_SHARE))) {
			double sum = params.get(CostParameters.STRUCTURES_SHARE).value() + params.get(CostParameters.ELECTROMECHANICAL_SHARE).value()
					+ params.get(CostParameters.VEHICLES_AND_ROPES_SHARE).value();
			if (Math.abs(sum - 1) > SHARE_TOLERANCE) {
				problems.add(problem(where, "structuresShare, electromechanicalShare and vehiclesAndRopesShare must add up to 1, but add up to " + sum));
			}
		}
		checkLifetimes(where, params, problems);
	}

	private static void checkBus(String where, Map<String, Param> params, List<ValidationProblem> problems) {
		for (String name : sorted(CostParameters.REQUIRED_BUS)) {
			if (!params.containsKey(name)) {
				problems.add(problem(where, "missing parameter '" + name + "'"));
			}
		}
		long maintenanceSets = CostParameters.MAINTENANCE_SETS.stream().filter(set -> params.keySet().containsAll(set)).count();
		if (maintenanceSets > 1) {
			problems.add(problem(where, "gives both maintenance sets " + CostParameters.MAINTENANCE_SETS + "; give one"));
		}
		requireOneSet(where, "energy", CostParameters.ENERGY_SETS, params, problems);
		checkLifetimes(where, params, problems);
	}

	private static void requireOneSet(String where, String what, List<List<String>> sets, Map<String, Param> params,
			List<ValidationProblem> problems) {
		boolean complete = sets.stream().anyMatch(set -> params.keySet().containsAll(set));
		if (!complete) {
			problems.add(problem(where, "missing parameters: no complete " + what + " set, give one of " + sets));
		}
	}

	private static void checkLifetimes(String where, Map<String, Param> params, List<ValidationProblem> problems) {
		params.forEach((name, p) -> {
			if (name.endsWith("LifetimeYears") && p.value() <= 0) {
				problems.add(problem(where + ", param " + name, "a lifetime must be positive, but is " + p.value()));
			}
		});
	}

	private static List<String> sorted(Set<String> names) {
		String[] a = names.toArray(new String[0]);
		Arrays.sort(a);
		return List.of(a);
	}

	private static ValidationProblem problem(String location, String message) {
		return new ValidationProblem(Code.COSTS, location, message);
	}

	private static Content parse(URL url, List<ValidationProblem> problems) {
		XmlElement root = load(url);
		String file = label(url);
		if (!"costParameters".equals(root.name())) {
			throw new CablecarFormatException("the root element of " + url + " must be costParameters, but is " + root.name());
		}
		Content c = new Content();
		checkAttributes(root, ROOT_ATTRIBUTES, true, "costs file " + file, problems);
		c.currency = attribute(root, "currency");
		c.priceYear = integer(root, "priceYear", "costs file " + file, problems);
		Set<String> seenLineTypes = new HashSet<>();
		for (XmlElement e : root.children()) {
			switch (e.name()) {
				case "finance" -> parseFinance(e, file, c, problems);
				case "cablecar" -> parseCablecar(e, file, c, problems);
				case "busType" -> parseBusType(e, file, c, problems);
				case "lineType" -> parseLineType(e, file, c, seenLineTypes, problems);
				case "scenario" -> {
					checkAttributes(e, SCENARIO_ATTRIBUTES, "costs file " + file + ", scenario", problems);
					c.defaultTechnology = attribute(e, DEFAULT_TECHNOLOGY_ATTRIBUTE);
					c.defaultBusType = attribute(e, DEFAULT_BUS_TYPE_ATTRIBUTE);
					String level = attribute(e, "cablecarPriceLevel");
					c.level = priceLevel(level, "costs file " + file + ", scenario", problems);
				}
				default -> problems.add(problem("costs file " + file, "unknown element <" + e.name() + ">"));
			}
		}
		return c;
	}

	private static void parseFinance(XmlElement e, String file, Content c, List<ValidationProblem> problems) {
		String where = "costs file " + file + ", finance";
		checkAttributes(e, FINANCE_ATTRIBUTES, where, problems);
		String rate = attribute(e, "interestRate");
		if (rate != null) {
			c.interestRate = number(rate, "interestRate", where, problems);
			c.financeStatus = status(attribute(e, "status"), "interestRate", where, problems);
			c.financeSource = source(attribute(e, "source"), "interestRate", where, problems);
		}
		c.daysPerYear = integer(e, "daysPerYear", where, problems);
	}

	private static void parseCablecar(XmlElement e, String file, Content c, List<ValidationProblem> problems) {
		String technology = attribute(e, "technology");
		PriceLevel level = priceLevel(attribute(e, "priceLevel"), "costs file " + file + ", cablecar " + technology, problems);
		if (technology == null || technology.isBlank() || level == null) {
			if (technology == null || technology.isBlank()) {
				problems.add(problem("costs file " + file, "a cablecar element has no technology"));
			}
			return;
		}
		String key = CostParameters.key(technology, level);
		Map<String, Param> params = c.cablecar.computeIfAbsent(key, k -> new LinkedHashMap<>());
		c.cablecarKeys.put(key, new String[] { technology, level.name() });
		String where = "costs file " + file + ", cablecar " + key;
		for (String name : e.attributes().keySet()) {
			if (!CABLECAR_ATTRIBUTES.contains(name)) {
				problems.add(problem(where, "unknown attribute '" + name + "'; a cablecar element takes " + CABLECAR_ATTRIBUTES));
			}
		}
		String mode = attribute(e, CostParameters.ENERGY_MODE);
		if (mode != null) {
			Mode.parse(mode).ifPresentOrElse(m -> c.energyModes.put(key, m), () -> problems.add(problem(where, CostParameters.ENERGY_MODE
					+ " '" + mode + "' is not " + Arrays.stream(Mode.values()).map(Mode::id).toList())));
		}
		String regeneration = attribute(e, CostParameters.REGENERATION);
		if (regeneration != null) {
			if (regeneration.equals("true") || regeneration.equals("false")) {
				c.regeneration.put(key, Boolean.parseBoolean(regeneration));
			} else {
				problems.add(problem(where, CostParameters.REGENERATION + " '" + regeneration + "' is not true or false"));
			}
		}
		parseParams(e, "cablecar " + key, file, params, CostParameters.KNOWN_CABLECAR, problems);
	}

	private static void parseBusType(XmlElement e, String file, Content c, List<ValidationProblem> problems) {
		String id = attribute(e, "id");
		if (id == null || id.isBlank()) {
			problems.add(problem("costs file " + file, "a busType element has no id"));
			return;
		}
		checkAttributes(e, BUS_TYPE_ATTRIBUTES, "costs file " + file + ", busType " + id, problems);
		parseParams(e, "busType " + id, file, c.busTypes.computeIfAbsent(id, k -> new LinkedHashMap<>()),
				CostParameters.KNOWN_BUS, problems);
	}

	private static void parseLineType(XmlElement e, String file, Content c, Set<String> seen, List<ValidationProblem> problems) {
		String vehicleType = attribute(e, "vehicleType");
		String busType = attribute(e, "busType");
		if (vehicleType == null || busType == null) {
			problems.add(problem("costs file " + file + ", lineType", "needs the attributes vehicleType and busType"));
			return;
		}
		checkAttributes(e, LINE_TYPE_ATTRIBUTES, "costs file " + file + ", lineType " + vehicleType, problems);
		if (!seen.add(vehicleType)) {
			problems.add(problem("costs file " + file + ", lineType " + vehicleType, "is given twice"));
		}
		c.lineTypes.put(vehicleType, busType);
	}

	private static void parseParams(XmlElement block, String blockName, String file, Map<String, Param> params, Set<String> known,
			List<ValidationProblem> problems) {
		Set<String> seen = new HashSet<>();
		for (XmlElement e : block.children()) {
			if (!"param".equals(e.name())) {
				problems.add(problem("costs file " + file + ", " + blockName, "unknown element <" + e.name() + ">"));
				continue;
			}
			String name = attribute(e, "name");
			String where = "costs file " + file + ", " + blockName + ", param " + name;
			checkAttributes(e, PARAM_ATTRIBUTES, where, problems);
			if (name == null || name.isBlank()) {
				problems.add(problem("costs file " + file + ", " + blockName, "a param has no name"));
				continue;
			}
			if (!known.contains(name)) {
				problems.add(problem(where, "is not a known parameter of a " + blockName.split(" ")[0] + " block; known: " + sorted(known)));
				continue;
			}
			if (!seen.add(name)) {
				problems.add(problem(where, "is given twice in one block"));
				continue;
			}
			String valueText = attribute(e, "value");
			String unit = attribute(e, "unit");
			Double value = valueText == null ? null : number(valueText, "value", where, problems);
			if (valueText == null) {
				problems.add(problem(where, "has no value"));
			}
			if (unit == null || unit.isBlank()) {
				problems.add(problem(where, "has no unit"));
			}
			Status status = status(attribute(e, "status"), name, where, problems);
			String source = source(attribute(e, "source"), name, where, problems);
			if (value != null && value < 0) {
				problems.add(problem(where, "value must not be negative, but is " + value));
				value = null;
			}
			if (value != null && unit != null && !unit.isBlank() && status != null && source != null) {
				params.put(name, new Param(value, unit, status, source));
			}
		}
	}

	private static Double number(String text, String what, String where, List<ValidationProblem> problems) {
		try {
			double v = Double.parseDouble(text.trim());
			if (Double.isNaN(v) || Double.isInfinite(v)) {
				problems.add(problem(where, what + " '" + text + "' is not a finite number"));
				return null;
			}
			return v;
		} catch (NumberFormatException ex) {
			problems.add(problem(where, what + " '" + text + "' is not a number"));
			return null;
		}
	}

	private static Integer integer(XmlElement e, String name, String where, List<ValidationProblem> problems) {
		String text = attribute(e, name);
		if (text == null) {
			return null;
		}
		try {
			return Integer.parseInt(text.trim());
		} catch (NumberFormatException ex) {
			problems.add(problem(where, name + " '" + text + "' is not a whole number"));
			return null;
		}
	}

	private static Status status(String text, String name, String where, List<ValidationProblem> problems) {
		if (text == null) {
			problems.add(problem(where, name + " has no status; give sourced, derived or unsourced"));
			return null;
		}
		Optional<Status> status = Status.parse(text);
		if (status.isEmpty()) {
			problems.add(problem(where, "status '" + text + "' of " + name + " is not sourced, derived or unsourced"));
			return null;
		}
		return status.get();
	}

	private static String source(String text, String name, String where, List<ValidationProblem> problems) {
		if (text == null || text.isBlank()) {
			problems.add(problem(where, name + " has no source; an unsourced value says so in its source"));
			return null;
		}
		return text;
	}

	private static PriceLevel priceLevel(String text, String where, List<ValidationProblem> problems) {
		if (text == null) {
			problems.add(problem(where, "has no price level; give EU or US"));
			return null;
		}
		try {
			return PriceLevel.valueOf(text);
		} catch (IllegalArgumentException ex) {
			problems.add(problem(where, "price level '" + text + "' is not EU or US"));
			return null;
		}
	}

	/** A COSTS problem for every attribute of {@code e} that is not in {@code allowed}. */
	private static void checkAttributes(XmlElement e, List<String> allowed, String where, List<ValidationProblem> problems) {
		checkAttributes(e, allowed, false, where, problems);
	}

	/** As above; {@code schemaHeader} lets the {@code xmlns}, {@code xmlns:*} and {@code xsi:*} attributes of a schema header pass. */
	private static void checkAttributes(XmlElement e, List<String> allowed, boolean schemaHeader, String where,
			List<ValidationProblem> problems) {
		for (String name : e.attributes().keySet()) {
			if (schemaHeader && (name.equals("xmlns") || name.startsWith("xmlns:") || name.startsWith("xsi:"))) {
				continue;
			}
			if (!allowed.contains(name)) {
				problems.add(problem(where, "unknown attribute '" + name + "'; a " + e.name() + " element takes " + allowed));
			}
		}
	}

	/** The attribute, or null if it is absent. */
	private static String attribute(XmlElement e, String name) {
		return e.attributes().get(name);
	}

	// ---------------------------------------------------------------------------------------------------------
	// parsing

	/** An element of the file: its name, its attributes by name, its child elements in file order. */
	private record XmlElement(String name, Map<String, String> attributes, List<XmlElement> children) {
	}

	/** The root element of {@code url}; a file that is not well-formed, or not valid against its DTD, cannot be read. */
	private static XmlElement load(URL url) {
		CostParametersReader reader = new CostParametersReader();
		try {
			reader.parse(url);
		} catch (RuntimeException e) {
			for (Throwable t = e; t != null; t = t.getCause()) {
				if (t instanceof CablecarFormatException format) {
					throw format;
				}
			}
			String message = e.getMessage();
			for (Throwable t = e; t != null; t = t.getCause()) {
				if (t instanceof SAXParseException sax) {
					message = "line " + sax.getLineNumber() + ", column " + sax.getColumnNumber() + ": " + sax.getMessage();
					break;
				}
			}
			throw new CablecarFormatException("cannot read the cost parameters " + url + ": " + message, e);
		}
		return reader.root;
	}

	/** Called with the DTD a DOCTYPE names; a file of another version of the format is rejected. */
	@Override
	protected void setDoctype(String doctype) {
		super.setDoctype(doctype);
		if (!DTD.equals(doctype)) {
			throw new CablecarFormatException("the cost parameter file declares the DTD '" + doctype + "', but this reader reads " + DTD);
		}
	}

	@Override
	public void startTag(String name, Attributes atts, Stack<String> context) {
		// sorted by name, in the order the DOM parser of the earlier reader gave them
		Map<String, String> attributes = new TreeMap<>();
		for (int i = 0; i < atts.getLength(); i++) {
			attributes.put(atts.getQName(i), atts.getValue(i));
		}
		XmlElement element = new XmlElement(name, attributes, new ArrayList<>());
		if (open.isEmpty()) {
			root = element;
		} else {
			open.peek().children().add(element);
		}
		open.push(element);
	}

	@Override
	public void endTag(String name, String content, Stack<String> context) {
		open.pop();
	}
}
