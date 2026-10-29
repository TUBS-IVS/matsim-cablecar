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

package org.matsim.contrib.cablecar.qsim;

import ch.sbb.matsim.mobsim.qsim.pt.SBBTransitEngineQSimModule;
import com.google.inject.Provides;
import com.google.inject.Singleton;
import com.google.inject.name.Names;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.service.ServiceTimeRegistry;
import org.matsim.core.mobsim.qsim.AbstractQSimModule;
import org.matsim.core.mobsim.qsim.components.QSimComponentsConfig;
import org.matsim.core.mobsim.qsim.pt.ComplexTransitStopHandlerFactory;
import org.matsim.core.mobsim.qsim.pt.TransitStopHandlerFactory;

/**
 * Replaces the transit stop handler factory of the QSim by {@link CablecarTransitStopHandlerFactory} and keeps the
 * core default, {@link ComplexTransitStopHandlerFactory}, as its delegate for all other vehicles. Installed by the
 * cable car module as an overriding QSim module.
 *
 * <p>The station states and the service time registry are singletons of the QSim scope. Every iteration builds a
 * new QSim injector, so both start empty in every iteration (§10).
 *
 * <p>The stop service relies on the SBB engine's timing (§4). If the QSim components do not include the SBB transit
 * engine, the core transit engine would drive the cabins on the network, so the factory fails instead.
 */
public final class CablecarQSimModule extends AbstractQSimModule {

	@Override
	protected void configureQSim() {
		bind(TransitStopHandlerFactory.class).annotatedWith(Names.named(CablecarTransitStopHandlerFactory.DELEGATE))
				.to(ComplexTransitStopHandlerFactory.class);
		bind(CablecarTransitStopHandlerFactory.class);
	}

	/** One factory per QSim, so all cabins of an iteration share its model cache. */
	@Provides
	@Singleton
	TransitStopHandlerFactory stopHandlerFactory(CablecarTransitStopHandlerFactory factory,
			QSimComponentsConfig components) {
		if (!components.hasNamedComponent(SBBTransitEngineQSimModule.COMPONENT_NAME)) {
			throw new IllegalStateException("cable cars need the SBB transit engine in the QSim: use Cablecar.install"
					+ "(controler), or call controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule()"
					+ ".configure(components))");
		}
		return factory;
	}

	@Provides
	@Singleton
	CablecarStationStates stationStates() {
		return new CablecarStationStates();
	}

	@Provides
	@Singleton
	ServiceTimeRegistry serviceTimeRegistry(ServiceDurationSource source) {
		return new ServiceTimeRegistry(source);
	}
}
