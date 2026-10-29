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

package org.matsim.contrib.cablecar.geometry;

import com.google.inject.Inject;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.OutputDirectoryHierarchy;
import org.matsim.core.controler.events.StartupEvent;
import org.matsim.core.controler.listener.StartupListener;

/**
 * Writes the geometry once at startup if {@code writeGeometry} is on. The cable car module binds it whatever
 * {@code cablecar.analysis} says, so the geometry is written with the analysis switched off too.
 */
public final class CablecarGeometryListener implements StartupListener {

	private final CablecarSpecification spec;
	private final OutputDirectoryHierarchy io;
	private final Config config;

	@Inject
	CablecarGeometryListener(CablecarSpecification spec, OutputDirectoryHierarchy io, Config config) {
		this.spec = spec;
		this.io = io;
		this.config = config;
	}

	@Override
	public void notifyStartup(StartupEvent event) {
		if (ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).isWriteGeometry()) {
			CablecarGeometryExporter.write(spec, CablecarGeometryExporter.toWgs84(config, spec),
					io.getOutputFilename(CablecarGeometryExporter.FILE));
		}
	}
}
