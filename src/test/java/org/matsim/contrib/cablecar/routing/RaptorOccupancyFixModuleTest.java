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

package org.matsim.contrib.cablecar.routing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import ch.sbb.matsim.routing.pt.raptor.CablecarOccupancyNormalizer;
import ch.sbb.matsim.routing.pt.raptor.OccupancyData;
import com.google.inject.Key;
import com.google.inject.TypeLiteral;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Injector;
import org.matsim.core.controler.listener.ControllerListener;

class RaptorOccupancyFixModuleTest {

	@ParameterizedTest
	@CsvSource({ "true, true, true", "true, false, false", "false, true, false", "false, false, false" })
	void bindsOnlyWithCapacityConstraintsAndTheSwitch(boolean capacityConstraints, boolean fix, boolean bound) {
		Config config = ConfigUtils.createConfig();
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(capacityConstraints);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setRaptorOccupancyFix(fix);

		com.google.inject.Injector injector = Injector.createInjector(config, new RaptorOccupancyFixModule(), new AbstractModule() {
			@Override
			public void install() {
				bind(OccupancyData.class).toInstance(new OccupancyData());
			}
		});

		Set<ControllerListener> listeners = injector.getInstance(Key.get(new TypeLiteral<Set<ControllerListener>>() {
		}));
		assertThat(listeners.stream().anyMatch(CablecarOccupancyNormalizer.class::isInstance)).isEqualTo(bound);
	}
}
