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

import java.net.URL;
import java.util.Map;

import com.google.inject.Inject;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.Provides;
import com.google.inject.Singleton;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.fare.PtFareHandler;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;

/**
 * Binds the cost analysis (design section 12): the cost parameters of {@code cablecar.costsFile} or the defaults, the
 * {@link TransitOperationAnalysis} as an event handler, the {@link CostModel} and the {@link CostAnalysis}, and the fare
 * revenue (the {@link PtFareHandler} if the fare module charges anything, else none).
 * {@link org.matsim.contrib.cablecar.CablecarModule} installs it with the analysis; a run without a cable car gets it from
 * {@link org.matsim.contrib.cablecar.Cablecar#install}, with {@code standalone} on, which also adds the
 * {@link CostListener} that writes the files, because there is no cable car analysis listener to do it.
 * The model reads the scenario when it is first needed, which is before the first iteration, and fails with the code
 * {@code COSTS} if a transit line is mapped to a bus type that lacks labour parameters.
 */
public final class CostModule extends AbstractModule {

	private static final Logger LOG = LogManager.getLogger(CostModule.class);

	private final boolean standalone;

	/** @param standalone true for a run without a cable car: the module then also writes the cost files */
	public CostModule(boolean standalone) {
		this.standalone = standalone;
	}

	@Override
	public void install() {
		bind(TransitOperationAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(TransitOperationAnalysis.class);
		bind(CostAnalysis.class).in(Singleton.class);
		CablecarConfigGroup.FareParameterSet fare = ConfigUtils.addOrGetModule(getConfig(), CablecarConfigGroup.class)
				.getFareParameters();
		// the condition of FareModule: with it the handler is bound; without it there is nothing to ask
		if (fare.getFare() > 0 || fare.getCablecarSurcharge() > 0) {
			bind(FareRevenue.class).to(PtFareRevenue.class).in(Singleton.class);
		} else {
			bind(FareRevenue.class).toInstance(FareRevenue.NONE);
		}
		addControllerListenerBinding().to(CostParametersListener.class);
		if (standalone) {
			addControllerListenerBinding().to(CostListener.class);
		}
	}

	/**
	 * The revenue of the fare handler that {@code FareModule} binds. The handler is not injected: Guice would then make an
	 * instance of its own that sees no events, and the binding could no longer tell whether {@code FareModule} bound it. The
	 * revenue is the handler's if a module binds it, and empty, with a warning, if none does.
	 */
	static final class PtFareRevenue implements FareRevenue {

		private final PtFareHandler handler;

		@Inject
		PtFareRevenue(Injector injector) {
			if (handlerBound(injector)) {
				this.handler = injector.getInstance(PtFareHandler.class);
			} else {
				this.handler = null;
				LOG.warn("the fare is on, but no FareModule binds the PtFareHandler as an event handler (install Cablecar.install or"
						+ " FareModule): no fare is charged and the fare revenue of the cost files is 0");
			}
		}

		/**
		 * Whether a module binds the fare handler. The check runs before anything asks for the handler, so that only a module
		 * binding makes it true, not the binding Guice would create on demand.
		 */
		static boolean handlerBound(Injector injector) {
			return injector.getExistingBinding(Key.get(PtFareHandler.class)) != null;
		}

		@Override
		public Map<String, Double> byLine() {
			return handler == null ? Map.of() : handler.revenueByLine();
		}
	}

	@Provides
	@Singleton
	CostParameters costParameters(Config config) {
		URL file = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCostsFileURL(config.getContext());
		return CostParametersReader.read(file);
	}

	@Provides
	@Singleton
	CostModel costModel(CostParameters costs, Scenario scenario, Config config) {
		Object spec = scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		double sampleSize = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getSampleSize();
		return new CostModel(costs, (CablecarSpecification) spec, scenario.getNetwork(), scenario.getTransitSchedule(),
				scenario.getTransitVehicles(), sampleSize);
	}
}
