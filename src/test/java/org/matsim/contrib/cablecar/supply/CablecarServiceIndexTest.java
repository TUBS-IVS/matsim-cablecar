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

package org.matsim.contrib.cablecar.supply;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.CablecarService;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.StopTemplate;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

class CablecarServiceIndexTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void vehicleMapsToItsServiceAndWindows() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		CablecarServiceIndex index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());

		CablecarService s = index.forVehicle(Id.createVehicleId("cc_AC_0")).orElseThrow();
		assertThat(s.departureTime()).isEqualTo(Time.parseTime("05:59:48"));
		StopTemplate b = s.route().stops().get(1);
		assertThat(b.arrivalOffset()).isEqualTo(256.0);
		assertThat(b.alightingCloseOffset()).isEqualTo(268.0);
		assertThat(b.boardingOpenOffset()).hasValue(268.0);
		assertThat(b.boardingCloseOffset()).hasValue(276.0);
		assertThat(b.sharingRule()).isEmpty();
		assertThat(s.route().stops().get(0).waitingAreaSquareMeters()).hasValue(60.0);
		assertThat(s.route().capacity()).isEqualTo(10);
		assertThat(index.forVehicle(Id.createVehicleId("bus_F_0"))).isEmpty();
		assertThat(index.isCablecarVehicle(Id.createVehicleId("cc_CA_5"))).isTrue();
		assertThat(index.isCablecarVehicle(Id.createVehicleId("bus_F_0"))).isFalse();
		assertThat(index.maxBoardingWindow()).isEqualTo(12.0);
		assertThat(index.routes()).hasSize(2);
		assertThat(index.stopFor(Id.create("cc_AC_B", TransitStopFacility.class))).isPresent();
		assertThat(index.stopFor(Id.create("F0", TransitStopFacility.class))).isEmpty();
	}
}
