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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.inject.Inject;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.LineRides;
import org.matsim.contrib.cablecar.costs.CostModel.Rides;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis.LineOperation;

/**
 * The cost analysis of one iteration: the transit operation, the cost model and the fare revenue together. The caller sends
 * the events of the iteration to {@link TransitOperationAnalysis} (the event handler) between {@link #startIteration} and
 * {@link #finish}. It only observes.
 */
public final class CostAnalysis {

	private final TransitOperationAnalysis operation;
	private final CostModel model;
	private final FareRevenue fare;

	@Inject
	public CostAnalysis(TransitOperationAnalysis operation, CostModel model, FareRevenue fare) {
		this.operation = operation;
		this.model = model;
		this.fare = fare;
	}

	/** Clears the transit operation; the events of the iteration follow. */
	public void startIteration(int iteration) {
		operation.startIteration(iteration);
	}

	/**
	 * The costs of the iteration. {@code rides} and {@code cablecarOperation} are the results of the cable car analyses,
	 * {@code null} in a run without a cable car.
	 */
	public CostModel.Result finish(CablecarRideAnalysis.Result rides, CablecarOperationAnalysis.Result cablecarOperation) {
		List<LineOperation> operations = operation.finish();
		Map<String, Rides> cablecarRides = new HashMap<>();
		if (rides != null) {
			for (LineRides l : rides.lines()) {
				cablecarRides.put(l.lineId(), new Rides(l.rides(), l.passengerKm()));
			}
		}
		return model.compute(operations, cablecarRides,
				cablecarOperation == null ? List.of() : cablecarOperation.sectionHours(), fare.byLine());
	}
}
