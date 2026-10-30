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
import org.matsim.core.controler.OutputDirectoryHierarchy;
import org.matsim.core.controler.events.StartupEvent;
import org.matsim.core.controler.listener.StartupListener;

/**
 * Writes the effective cost parameters of the run as {@value CostParametersWriter#FILE} at startup, like {@code output_cablecar.xml}, so that a
 * run documents what it used and the reanalysis can read it.
 */
final class CostParametersListener implements StartupListener {

	private final CostParameters costs;
	private final OutputDirectoryHierarchy io;

	@Inject
	CostParametersListener(CostParameters costs, OutputDirectoryHierarchy io) {
		this.costs = costs;
		this.io = io;
	}

	@Override
	public void notifyStartup(StartupEvent event) {
		CostParametersWriter.write(costs, io.getOutputFilename(CostParametersWriter.FILE));
	}
}
