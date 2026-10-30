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
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostModule;
import org.matsim.contrib.cablecar.fare.FareModule;
import org.matsim.contrib.cablecar.qsim.CablecarQSimModule;
import org.matsim.contrib.cablecar.routing.RaptorOccupancyFixModule;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.Controler;

/** The entry point of a runner: {@link #install} puts everything a run with cable cars needs on the controller. */
public final class Cablecar {

	private Cablecar() {
	}

	/**
	 * Installs SBB's transit module, switches the QSim from MATSim's {@code TransitQSimEngine} to SBB's deterministic
	 * transit engine, installs {@link CablecarModule}, but only if the scenario holds a {@link CablecarSpecification}
	 * (without a cable car there is nothing to operate or analyse), {@link CostModule} in a run without a cable car and with
	 * {@code cablecar.analysis} on (the buses still get their costs; with a cable car {@link CablecarModule} installs it), {@link FareModule} (it binds nothing with the fare
	 * off; with a cable car and a surcharge it also puts the surcharge into SwissRailRaptor's costs, except while capacity
	 * learning is on) and {@link RaptorOccupancyFixModule} (the workaround for matsim-org/matsim-libs#5236, active with capacity
	 * constraints only). SwissRailRaptor is MATSim's default pt router and needs no
	 * step of its own. Call it after {@link CablecarSupplyBuilder#addCablecars} and before {@code controler.run()}; the
	 * config needs the {@code SBBPt} and {@code cablecar} groups.
	 */
	public static void install(Controler controler) {
		controler.addOverridingModule(new SBBTransitModule());
		boolean cablecars = controler.getScenario().getScenarioElement(CablecarSpecification.ELEMENT_NAME) != null;
		controler.configureQSimComponents(components -> {
			new SBBTransitEngineQSimModule().configure(components);
			if (cablecars) {
				components.addNamedComponent(CablecarQSimModule.STOP_HANDLER_LOG);
			}
		});
		if (cablecars) {
			controler.addOverridingModule(new CablecarModule());
		}
		if (!cablecars && ConfigUtils.addOrGetModule(controler.getConfig(), CablecarConfigGroup.class).isAnalysis()) {
			// no cable car analysis here, but the buses still get their costs
			controler.addOverridingModule(new CostModule(true));
		}
		controler.addOverridingModule(new FareModule(cablecars));
		controler.addOverridingModule(new RaptorOccupancyFixModule());
	}
}
