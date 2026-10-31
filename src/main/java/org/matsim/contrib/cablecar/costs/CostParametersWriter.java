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

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.TreeMap;

import org.matsim.contrib.cablecar.costs.CostParameters.BusCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.Param;
import org.matsim.core.utils.io.IOUtils;

/**
 * Writes the effective cost parameters of a run (the defaults merged with the user file) in the format of the parameter
 * file, so that {@link CostParametersReader#read} reads them back to equal parameters. Every {@code cablecar} block gets its
 * energy mode and regeneration, also where they are the defaults. The run writes them as {@code output_cablecar-costs.xml},
 * and the reanalysis reads that file instead of resolving {@code cablecar.costsFile}.
 */
public final class CostParametersWriter {

	/** The file name in the output directory; a {@code controller.runId} prefixes it as for every output file. */
	public static final String FILE = "output_cablecar-costs.xml";

	private CostParametersWriter() {
	}

	/** Writes {@code costs} to {@code file}. */
	public static void write(CostParameters costs, String file) {
		try (BufferedWriter out = IOUtils.getBufferedWriter(file)) {
			out.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
			out.write("<!-- The effective cost parameters of this run: the defaults merged with cablecar.costsFile. -->\n");
			out.write("<costParameters currency=\"" + escape(costs.currency()) + "\" priceYear=\"" + costs.priceYear() + "\">\n");
			CostParameters.Finance f = costs.finance();
			out.write("\t<finance interestRate=\"" + f.interestRate() + "\" daysPerYear=\"" + f.daysPerYear() + "\" status=\""
					+ f.status().id() + "\" source=\"" + escape(f.source()) + "\"/>\n");
			for (CablecarCosts c : costs.cablecarBlocks()) {
				out.write("\t<cablecar technology=\"" + escape(c.technology()) + "\" priceLevel=\"" + c.level().name() + "\" "
						+ CostParameters.ENERGY_MODE + "=\"" + c.energyMode().id() + "\" " + CostParameters.REGENERATION + "=\""
						+ c.regeneration() + "\">\n");
				params(out, c.params());
				out.write("\t</cablecar>\n");
			}
			for (String id : costs.busTypeIds()) {
				BusCosts b = costs.busType(id);
				out.write("\t<busType id=\"" + escape(id) + "\">\n");
				params(out, b.params());
				out.write("\t</busType>\n");
			}
			for (Map.Entry<String, String> e : costs.lineTypes().entrySet()) {
				out.write("\t<lineType vehicleType=\"" + escape(e.getKey()) + "\" busType=\"" + escape(e.getValue()) + "\"/>\n");
			}
			out.write("\t<scenario cablecarPriceLevel=\"" + costs.cablecarPriceLevel().name()
					+ "\" defaultTechnology=\"" + escape(costs.defaultTechnology()) + "\" defaultBusType=\"" + escape(costs.defaultBusType())
					+ "\"/>\n");
			out.write("</costParameters>\n");
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void params(BufferedWriter out, Map<String, Param> params) throws IOException {
		for (Map.Entry<String, Param> e : new TreeMap<>(params).entrySet()) {
			Param p = e.getValue();
			out.write("\t\t<param name=\"" + escape(e.getKey()) + "\" value=\"" + p.value() + "\" unit=\"" + escape(p.unit())
					+ "\" status=\"" + p.status().id() + "\" source=\"" + escape(p.source()) + "\"/>\n");
		}
	}

	private static String escape(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
				.replace("\n", "&#10;").replace("\r", "&#13;").replace("\t", "&#9;");
	}
}
