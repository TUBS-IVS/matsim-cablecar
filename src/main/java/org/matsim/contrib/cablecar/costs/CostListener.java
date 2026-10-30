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

import com.google.inject.Inject;
import org.matsim.contrib.cablecar.analysis.OutputGates;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.OutputDirectoryHierarchy;
import org.matsim.core.controler.events.IterationEndsEvent;
import org.matsim.core.controler.events.IterationStartsEvent;
import org.matsim.core.controler.listener.IterationEndsListener;
import org.matsim.core.controler.listener.IterationStartsListener;

/**
 * Writes {@code cablecar_costs.csv} in a run without a cable car, where there is no cable car analysis listener: the costs
 * of the transit lines (the buses). Like that listener it writes in the iterations that {@code writeAnalysisInterval} selects
 * ({@link OutputGates#isAnalysisIteration}), into {@code ITERS/it.N}, with {@code global.defaultDelimiter}. There is no
 * {@code cablecar_energy.csv}, because there is no cable car line.
 */
final class CostListener implements IterationStartsListener, IterationEndsListener {

	private final CostAnalysis analysis;
	private final OutputDirectoryHierarchy io;
	private final Config config;
	private final CostWriter writer;

	@Inject
	CostListener(CostAnalysis analysis, OutputDirectoryHierarchy io, Config config) {
		this.analysis = analysis;
		this.io = io;
		this.config = config;
		this.writer = new CostWriter(config.global().getDefaultDelimiter());
	}

	@Override
	public void notifyIterationStarts(IterationStartsEvent event) {
		analysis.startIteration(event.getIteration());
	}

	@Override
	public void notifyIterationEnds(IterationEndsEvent event) {
		int iteration = event.getIteration();
		int interval = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getWriteAnalysisInterval();
		if (OutputGates.isAnalysisIteration(iteration, config.controller().getFirstIteration(), event.isLastIteration(), interval)) {
			writer.writeCosts(analysis.finish(null, null).lines(), io.getIterationFilename(iteration, CostWriter.COSTS_FILE));
		}
	}
}
