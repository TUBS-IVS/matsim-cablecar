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

package org.matsim.contrib.cablecar.testing;

import ch.sbb.matsim.mobsim.qsim.SBBTransitModule;
import ch.sbb.matsim.mobsim.qsim.pt.SBBTransitEngineQSimModule;
import org.matsim.api.core.v01.Scenario;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Controler;

/**
 * Runs a scenario with the stock SBB transit engine and records its events. {@code SBBTransitModule} only installs
 * the engine; the QSim components must also be configured, otherwise the core {@code TransitQSimEngine} drives the
 * transit vehicles on the network.
 */
public final class SimulationRun {

	private SimulationRun() {
	}

	public static RecordedEvents run(Scenario scenario, AbstractModule... modules) {
		RecordedEvents events = new RecordedEvents();
		Controler controler = new Controler(scenario);
		controler.addOverridingModule(new SBBTransitModule());
		controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components));
		for (AbstractModule module : modules) {
			controler.addOverridingModule(module);
		}
		controler.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				addEventHandlerBinding().toInstance(events);
			}
		});
		controler.run();
		return events;
	}
}
