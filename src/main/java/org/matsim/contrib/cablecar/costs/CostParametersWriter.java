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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.matsim.contrib.cablecar.costs.CostParameters.BusCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.Param;
import org.matsim.core.utils.collections.Tuple;
import org.matsim.core.utils.io.MatsimXmlWriter;

/**
 * Writes the effective cost parameters of a run (the defaults merged with the user file) in the format of the parameter
 * file, with the DOCTYPE of {@value CostParametersReader#DTD}, so that {@link CostParametersReader#read} reads them back to
 * equal parameters. Every {@code cablecar} block gets its energy mode and regeneration, also where they are the defaults. The
 * run writes them as {@code output_cablecar-costs.xml}, and the reanalysis reads that file instead of resolving
 * {@code cablecar.costsFile}.
 */
public final class CostParametersWriter extends MatsimXmlWriter {

	/** The file name in the output directory; a {@code controller.runId} prefixes it as for every output file. */
	public static final String FILE = "output_cablecar-costs.xml";

	private static final String ROOT = "costParameters";

	private final CostParameters costs;

	private CostParametersWriter(CostParameters costs) {
		this.costs = costs;
	}

	/** Writes {@code costs} to {@code file}. */
	public static void write(CostParameters costs, String file) {
		new CostParametersWriter(costs).writeFile(file);
	}

	private void writeFile(String file) {
		openFile(file);
		try {
			writeXmlHead();
			writeDoctype(ROOT, CostParametersReader.DTD);
			writeComment("The effective cost parameters of this run: the defaults merged with cablecar.costsFile.");
			writeStartTag(ROOT, List.of(createTuple("currency", costs.currency()), createTuple("priceYear", costs.priceYear())));
			CostParameters.Finance f = costs.finance();
			writeStartTag("finance", List.of(createTuple("interestRate", f.interestRate()), createTuple("daysPerYear", f.daysPerYear()),
					createTuple("status", f.status().id()), createTuple("source", f.source())), true);
			for (CablecarCosts c : costs.cablecarBlocks()) {
				writeStartTag("cablecar", List.of(createTuple("technology", c.technology()), createTuple("priceLevel", c.level().name()),
						createTuple(CostParameters.ENERGY_MODE, c.energyMode().id()),
						createTuple(CostParameters.REGENERATION, c.regeneration())));
				params(c.params());
				writeEndTag("cablecar");
			}
			for (String id : costs.busTypeIds()) {
				BusCosts b = costs.busType(id);
				writeStartTag("busType", List.of(createTuple("id", id)));
				params(b.params());
				writeEndTag("busType");
			}
			for (Map.Entry<String, String> e : costs.lineTypes().entrySet()) {
				writeStartTag("lineType", List.of(createTuple("vehicleType", e.getKey()), createTuple("busType", e.getValue())), true);
			}
			writeStartTag("scenario", List.of(createTuple("cablecarPriceLevel", costs.cablecarPriceLevel().name()),
					createTuple("defaultTechnology", costs.defaultTechnology()), createTuple("defaultBusType", costs.defaultBusType())),
					true);
			writeEndTag(ROOT);
			this.writer.write(NL);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} finally {
			close();
		}
	}

	private void writeComment(String text) throws IOException {
		this.writer.write("<!-- " + text + " -->" + NL);
	}

	private void params(Map<String, Param> params) {
		for (Map.Entry<String, Param> e : new TreeMap<>(params).entrySet()) {
			Param p = e.getValue();
			List<Tuple<String, String>> a = new ArrayList<>();
			a.add(createTuple("name", e.getKey()));
			a.add(createTuple("value", p.value()));
			a.add(createTuple("unit", p.unit()));
			a.add(createTuple("status", p.status().id()));
			a.add(createTuple("source", p.source()));
			writeStartTag("param", a, true);
		}
	}
}
