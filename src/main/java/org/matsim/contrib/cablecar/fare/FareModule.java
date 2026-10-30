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
 */
public final class FareModule extends AbstractModule {

	@Override
	public void install() {
		CablecarScenarioValidator.requireValid(CablecarScenarioValidator.validateFare(getConfig()));
		FareParameterSet fare = ConfigUtils.addOrGetModule(getConfig(), CablecarConfigGroup.class).getFareParameters();
		if (fare.getFare() > 0 || fare.getCablecarSurcharge() > 0) {
			bind(PtFareHandler.class).in(Singleton.class);
			addEventHandlerBinding().to(PtFareHandler.class);
		}
	}
}
