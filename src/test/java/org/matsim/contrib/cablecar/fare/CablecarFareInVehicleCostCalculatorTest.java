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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareParameterSet;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;

import ch.sbb.matsim.routing.pt.raptor.DefaultRaptorInVehicleCostCalculator;

/** The surcharge of {@link CablecarFareInVehicleCostCalculator}: exactly once, only for cabins. */
class CablecarFareInVehicleCostCalculatorTest {

	private static final double SURCHARGE = 20;
	private static final double IN_VEHICLE_TIME = 600;
	private static final double BETA = -6.0 / 3600;

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private CablecarFareInVehicleCostCalculator calculator;
	private Vehicle cabin;
	private Vehicle bus;
	private double marginalUtilityOfMoney;

	@BeforeEach
	void setUp() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml");
		FareParameterSet fare = new FareParameterSet();
		fare.setCablecarSurcharge(SURCHARGE);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		config.scoring().setMarginalUtilityOfMoney(0.5);
		marginalUtilityOfMoney = 0.5;
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CablecarServiceIndex index = CablecarServiceIndex.build(
			(CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME), scenario.getTransitSchedule());
		calculator = new CablecarFareInVehicleCostCalculator(index, config);
		cabin = vehicleOf(scenario, "cc_L1");
		bus = vehicleOf(scenario, "direct");
		assertThat(index.isCablecarVehicle(cabin.getId())).isTrue();
		assertThat(index.isCablecarVehicle(bus.getId())).isFalse();
	}

	private static Vehicle vehicleOf(Scenario scenario, String line) {
		Id<Vehicle> id = scenario.getTransitSchedule().getTransitLines().get(Id.create(line, TransitLine.class)).getRoutes()
			.values().iterator().next().getDepartures().values().iterator().next().getVehicleId();
		return scenario.getTransitVehicles().getVehicles().get(id);
	}

	private double defaultCost(Vehicle vehicle) {
		return new DefaultRaptorInVehicleCostCalculator().getInVehicleCost(IN_VEHICLE_TIME, BETA, null, vehicle, null, null);
	}

	@Test
	void aCabinCostsTheDefaultPlusSurchargeTimesMarginalUtilityOfMoney() {
		double cost = calculator.getInVehicleCost(IN_VEHICLE_TIME, BETA, null, cabin, null, null);

		assertThat(cost - defaultCost(cabin)).isCloseTo(SURCHARGE * marginalUtilityOfMoney, within(1e-9));
	}

	@Test
	void aBusCostsWhatTheDefaultSays() {
		assertThat(calculator.getInVehicleCost(IN_VEHICLE_TIME, BETA, null, bus, null, null)).isEqualTo(defaultCost(bus));
	}

	@Test
	void aMissingVehicleCostsWhatTheDefaultSays() {
		assertThat(calculator.getInVehicleCost(IN_VEHICLE_TIME, BETA, null, null, null, null)).isEqualTo(defaultCost(null));
	}
}
