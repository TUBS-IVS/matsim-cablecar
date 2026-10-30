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

package org.matsim.contrib.cablecar;

import ch.sbb.matsim.mobsim.qsim.SBBTransitModule;
import ch.sbb.matsim.mobsim.qsim.pt.SBBTransitEngineQSimModule;
import org.matsim.contrib.cablecar.qsim.CablecarQSimModule;
import org.matsim.contrib.cablecar.routing.RaptorOccupancyFixModule;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.controler.Controler;

/** The entry point of a runner: {@link #install} puts everything a run with cable cars needs on the controller. */
public final class Cablecar {

	private Cablecar() {
	}

	/**
	 * Installs SBB's transit module, switches the QSim from MATSim's {@code TransitQSimEngine} to SBB's deterministic
	 * transit engine, installs {@link CablecarModule} and {@link RaptorOccupancyFixModule} (the workaround for
	 * matsim-org/matsim-libs#5236, active with capacity constraints only). SwissRailRaptor is MATSim's default pt router and needs no
	 * step of its own. Call it after {@link CablecarSupplyBuilder#addCablecars} and before {@code controler.run()}; the
	 * config needs the {@code SBBPt} and {@code cablecar} groups.
	 */
	public static void install(Controler controler) {
		controler.addOverridingModule(new SBBTransitModule());
		controler.configureQSimComponents(components -> {
			new SBBTransitEngineQSimModule().configure(components);
			components.addNamedComponent(CablecarQSimModule.STOP_HANDLER_LOG);
		});
		controler.addOverridingModule(new CablecarModule());
		controler.addOverridingModule(new RaptorOccupancyFixModule());
	}
}
