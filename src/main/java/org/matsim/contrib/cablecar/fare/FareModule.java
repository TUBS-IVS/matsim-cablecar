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

package org.matsim.contrib.cablecar.fare;

import ch.sbb.matsim.routing.pt.raptor.RaptorInVehicleCostCalculator;
import com.google.inject.Singleton;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareParameterSet;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;

/**
 * Binds {@link PtFareHandler} as a singleton event handler if the {@code fare} parameter set of the {@code cablecar}
 * group charges anything: a fare or a cable car surcharge above 0. With the fare off (the default) it binds nothing.
 * It checks the fare settings first and fails with the code {@code FARE} if they are wrong.
 * {@link org.matsim.contrib.cablecar.Cablecar#install} installs it, with or without a cable car in the scenario.
 * <p>
 * If the scenario holds a cable car, the surcharge is above 0 and {@code surchargeInRouting} is on, it also binds
 * {@link CablecarFareInVehicleCostCalculator} over SwissRailRaptor's default in-vehicle cost, so that the router sees
 * the surcharge. It must be installed as an overriding module for that.
 */
public final class FareModule extends AbstractModule {

	private final boolean cablecars;

	/** A module for a scenario without a cable car: the surcharge stays out of routing. */
	public FareModule() {
		this(false);
	}

	/** @param cablecars whether the scenario holds a cable car; only then can the surcharge enter routing */
	public FareModule(boolean cablecars) {
		this.cablecars = cablecars;
	}

	@Override
	public void install() {
		CablecarScenarioValidator.requireValid(CablecarScenarioValidator.validateFare(getConfig()));
		FareParameterSet fare = ConfigUtils.addOrGetModule(getConfig(), CablecarConfigGroup.class).getFareParameters();
		if (fare.getFare() > 0 || fare.getCablecarSurcharge() > 0) {
			bind(PtFareHandler.class).in(Singleton.class);
			addEventHandlerBinding().to(PtFareHandler.class);
			if (cablecars && fare.getCablecarSurcharge() > 0 && fare.isSurchargeInRouting()) {
				bind(RaptorInVehicleCostCalculator.class).to(CablecarFareInVehicleCostCalculator.class);
			}
		}
	}
}
