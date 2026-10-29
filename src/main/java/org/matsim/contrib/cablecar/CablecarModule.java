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

import com.google.inject.Provides;
import com.google.inject.Singleton;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.analysis.CablecarAnalysisListener;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarTrajectoryExporter;
import org.matsim.contrib.cablecar.qsim.CablecarQSimModule;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.controler.AbstractModule;

/**
 * Activates cable car operations: binds the specification, the service index and the keyed service time draws, and
 * installs {@link CablecarQSimModule} as an overriding QSim module. It also binds the events analysis as a singleton
 * event handler, likewise the trajectory exporter, and {@link CablecarAnalysisListener}, which writes the analysis files and the trajectories. It installs neither SBB's
 * transit module nor SBB's engine in the QSim; {@link Cablecar#install} installs all three. The runner calls
 * {@code CablecarSupplyBuilder.addCablecars(scenario)} before it creates the {@code Controler}.
 */
public final class CablecarModule extends AbstractModule {

	@Override
	public void install() {
		CablecarScenarioValidator.requireValid(CablecarScenarioValidator.validateConfig(getConfig()));
		bind(ServiceDurationSource.class).toInstance(new KeyedRandomDurationSource(getConfig().global().getRandomSeed()));
		installOverridingQSimModule(new CablecarQSimModule());
		bind(CablecarEventsAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarEventsAnalysis.class);
		bind(CablecarTrajectoryExporter.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarTrajectoryExporter.class);
		addControllerListenerBinding().to(CablecarAnalysisListener.class);
	}

	@Provides
	@Singleton
	CablecarSpecification specification(Scenario scenario) {
		Object spec = scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		if (spec == null) {
			throw new IllegalStateException("call CablecarSupplyBuilder.addCablecars(scenario) before creating the Controler");
		}
		return (CablecarSpecification) spec;
	}

	@Provides
	@Singleton
	CablecarServiceIndex serviceIndex(CablecarSpecification spec, Scenario scenario) {
		return CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
	}
}
