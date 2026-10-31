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
package org.matsim.contrib.cablecar.io;

import com.google.inject.Inject;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.controler.OutputDirectoryHierarchy;
import org.matsim.core.controler.events.StartupEvent;
import org.matsim.core.controler.listener.StartupListener;

/**
 * Writes the expanded specification once at startup as {@value #FILE}, so that every run documents the technologies,
 * windows and headways it used. The cable car module binds it whatever {@code cablecar.analysis} says.
 */
public final class CablecarSpecificationListener implements StartupListener {

	/** Name of the file in the output directory. */
	public static final String FILE = "output_cablecar.xml";

	private final CablecarSpecification spec;
	private final OutputDirectoryHierarchy io;

	@Inject
	CablecarSpecificationListener(CablecarSpecification spec, OutputDirectoryHierarchy io) {
		this.spec = spec;
		this.io = io;
	}

	@Override
	public void notifyStartup(StartupEvent event) {
		CablecarWriterXMLv1.write(spec, io.getOutputFilename(FILE));
	}
}
