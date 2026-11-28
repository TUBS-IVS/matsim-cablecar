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

import org.apache.commons.csv.CSVPrinter;
import org.matsim.contrib.cablecar.costs.CostModel.EnergyRow;
import org.matsim.contrib.cablecar.costs.CostModel.Entry;
import org.matsim.contrib.cablecar.costs.CostModel.LineCosts;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.HourEnergy;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis.LineOperation;
import org.matsim.contrib.cablecar.evaluation.Csv;

/**
 * Writes {@code cablecar_costs.csv} (one row per line) and {@code cablecar_energy.csv} (one row per cable car line and clock
 * hour) of one iteration (design section 12.5). Cells are separated by the given delimiter, the global one; unknown values
 * (a ratio with a zero denominator, the kWh of a diesel bus) are empty cells.
 */
public final class CostWriter {

	public static final String COSTS_FILE = "cablecar_costs.csv";
	public static final String ENERGY_FILE = "cablecar_energy.csv";

	static final String[] COSTS_COLUMNS = { "mode", "line", "capital", "staff", "maintenance", "insurance", "energy", "overhead",
			"total", "vehicleKm", "vehicleHours", "passengers", "passengerKm", "costPerPassenger", "costPerPassengerKm", "kWh",
			"kWhPerPassengerKm", "fareRevenue", "unsourcedShare", "fleet" };

	static final String[] ENERGY_COLUMNS = { "line", "hour", "P_roll", "P_grav", "P_aux", "P_el", "regenerated", "kWh" };

	private final String delimiter;

	public CostWriter(String delimiter) {
		this.delimiter = delimiter;
	}

	/** One row per entry, in the order given. */
	public void writeCosts(List<Entry> entries, String file) {
		try (CSVPrinter out = Csv.printer(file, delimiter, COSTS_COLUMNS)) {
			for (Entry entry : entries) {
				LineCosts c = entry.costs();
				LineOperation op = entry.operation();
				List<Object> row = new ArrayList<>();
				row.add(c.mode());
				row.add(c.lineId());
				row.add(Csv.number(c.capital()));
				row.add(Csv.number(c.staff()));
				row.add(Csv.number(c.maintenance()));
				row.add(Csv.number(c.insurance()));
				row.add(Csv.number(c.energy()));
				row.add(Csv.number(c.overhead()));
				row.add(Csv.number(c.total()));
				row.add(Csv.number(op.vehicleKm()));
				row.add(Csv.number(op.vehicleHours()));
				row.add(op.passengers());
				row.add(Csv.number(op.passengerKm()));
				row.add(Csv.number(ratio(c.total(), op.passengers())));
				row.add(Csv.number(ratio(c.total(), op.passengerKm())));
				row.add(Csv.number(c.kWh()));
				row.add(Csv.number(ratio(c.kWh(), op.passengerKm())));
				row.add(Csv.number(c.fareRevenue()));
				row.add(Csv.number(c.unsourcedShare()));
				row.add(Csv.number(c.fleet()));
				out.printRecord(row);
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/** One row per cable car line and clock hour, in the order given. */
	public void writeEnergy(List<EnergyRow> rows, String file) {
		try (CSVPrinter out = Csv.printer(file, delimiter, ENERGY_COLUMNS)) {
			for (EnergyRow r : rows) {
				HourEnergy h = r.hour();
				out.printRecord(r.line(), h.hour(), Csv.number(h.pRollKw()), Csv.number(h.pGravKw()), Csv.number(h.pAuxKw()),
						Csv.number(h.pElKw()), Csv.number(h.regeneratedKw()), Csv.number(h.kWh()));
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static double ratio(double numerator, double denominator) {
		return denominator == 0 ? Double.NaN : numerator / denominator;
	}
}
