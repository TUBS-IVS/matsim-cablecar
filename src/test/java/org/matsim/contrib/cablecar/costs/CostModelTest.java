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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.HourEnergy;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.SectionHourLoad;
import org.matsim.contrib.cablecar.costs.CostModel.CablecarInputs;
import org.matsim.contrib.cablecar.costs.CostModel.CablecarResult;
import org.matsim.contrib.cablecar.costs.CostModel.EnergyRow;
import org.matsim.contrib.cablecar.costs.CostModel.Entry;
import org.matsim.contrib.cablecar.costs.CostModel.LineCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.BusCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis.LineOperation;
import org.matsim.contrib.cablecar.supply.CablecarValidationException;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitScheduleFactory;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;

class CostModelTest {

	/** The NTD operating expense of Sioux Area Metro 2025 and the value the shipped US parameters give (docs/costs.md). */
	private static final double NTD_OPERATING = 7_296_417;
	private static final double NTD_MODEL = 7_272_372;

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private URL file(String name, String xml) throws IOException {
		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		Path path = dir.resolve(name);
		Files.writeString(path, xml);
		return path.toUri().toURL();
	}

	/** NTD 2025 Sioux Area Metro: 48,266 revenue hours, 543,914 revenue miles, 18 buses at peak, US diesel rates. */
	@Test
	void ntdCheckReproducesSiouxAreaMetro() {
		CostParameters costs = CostParametersReader.readDefaults();
		CostModel model = new CostModel(costs);
		LineOperation annual = new LineOperation("bus", "SAM", 543_914 * CostModel.KM_PER_MILE, 48_266, 18, 0, 0);

		LineCosts c = model.bus(annual, costs.busType("diesel40ft_US"), 0);
		double operating = c.total() - c.capital();

		// operations 62.6 per hour, maintenance 2.47 + 1.61 per mile, fuel 42.2 l per 100 km at 0.957 per litre, 30 % overhead
		assertThat(operating).isCloseTo(NTD_MODEL, within(1.0));
		assertThat(Math.abs(operating - NTD_OPERATING) / NTD_OPERATING).as("distance to the NTD value").isLessThan(0.005);
		assertThat(c.staff()).isCloseTo(48_266 * 62.6, within(1e-6));
		assertThat(c.insurance()).isZero();
	}

	/**
	 * Bonn, EU price level, the shipped MDG defaults: 3.8 km, 5 stations, 17 hours a day, 95 cabins, and a load of 864
	 * persons an hour (432 each way, 15,000 a day) on one section. The energy is then the 725 kW of the calibration anchor.
	 * "Operating" is everything but the capital, a year of 365 days. The planning figure of Bonn is 3.9 M EUR = 4.41 M USD; the
	 * shipped defaults give 2,898,338 USD (-34 %), which docs/costs.md records in place of the 4.72 M of Appendix A.
	 */
	@Test
	void bonnCheck() throws IOException {
		CostParameters eu = CostParametersReader.read(file("eu.xml",
				"<costParameters currency=\"USD\" priceYear=\"2025\"><scenario cablecarPriceLevel=\"EU\"/></costParameters>"));
		CostModel model = new CostModel(eu);
		List<SectionHourLoad> loads = new ArrayList<>();
		for (int hour = 6; hour <= 22; hour++) {
			loads.add(new SectionHourLoad("S", hour, 432, 432, 3800));
		}
		CablecarInputs bonn = new CablecarInputs("Bonn", "MDG", 3800, 5, 17, 6, 22, 6.0, loads, Map.of("S", 0.0));

		CablecarResult result = model.cablecar(bonn, new LineOperation("cablecar", "Bonn", 0, 0, 95, 0, 0), 0);
		LineCosts c = result.costs();
		double operatingPerYear = (c.total() - c.capital()) * 365;

		assertThat(c.kWh()).as("kWh a day, 725 kW over 17 hours").isCloseTo(725 * 17, within(5.0));
		assertThat(c.staff() * 365).isCloseTo(17 * 365 * 5 * 1.0 * 33.3, within(1.0));
		assertThat(c.overhead()).as("EU overhead share is 0").isZero();
		assertThat(operatingPerYear).isCloseTo(BONN_OPERATING_PER_YEAR, within(1.0));
		assertThat(c.capital() * 365).as("capital a year, 76 M USD at the blended factor").isCloseTo(76e6 * 0.041676, within(0.002 * 76e6 * 0.041676));
	}

	private static final double BONN_OPERATING_PER_YEAR = 2_898_338;

	@Test
	void blendedAnnuityFactor() {
		CostParameters costs = CostParametersReader.readDefaults();
		CablecarCosts mdg = costs.cablecar("MDG", CostParameters.PriceLevel.EU);

		assertThat(CostModel.blendedAnnuityFactor(mdg, 0.017)).isCloseTo(0.0417, within(0.0001));
		assertThat(CostModel.annuityFactor(0.017, 50)).isCloseTo(0.029849, within(1e-5));
		assertThat(CostModel.annuityFactor(0, 20)).isEqualTo(0.05);
	}

	/**
	 * A component is unsourced if one of its parameters is. The diesel 40 ft bus has one unsourced parameter, the spare ratio,
	 * which only the capital uses, so the unsourced share is the capital's share of the total; with the spare ratio sourced it is 0.
	 */
	@Test
	void unsourcedShareCountsUnsourcedParameters() throws IOException {
		LineOperation op = new LineOperation("bus", "L", 800, 40, 3, 0, 0);
		CostParameters defaults = CostParametersReader.readDefaults();
		LineCosts c = new CostModel(defaults).bus(op, defaults.busType("diesel40ft_US"), 0);

		assertThat(c.capital()).isPositive();
		assertThat(c.unsourcedShare()).isCloseTo(c.capital() / c.total(), within(1e-12));

		CostParameters sourced = CostParametersReader.read(file("sourced.xml", """
				<costParameters currency="USD" priceYear="2025">
					<busType id="diesel40ft_US">
						<param name="spareRatio" value="0.2" unit="share of the peak fleet" status="sourced" source="test"/>
					</busType>
				</costParameters>"""));
		assertThat(new CostModel(sourced).bus(op, sourced.busType("diesel40ft_US"), 0).unsourcedShare()).isZero();

		// the battery bus has an unsourced operations rate, so its overhead and operations count as well
		LineCosts battery = new CostModel(defaults).bus(op, defaults.busType("battery40ft_US"), 0);
		assertThat(battery.unsourcedShare()).isCloseTo(1.0, within(1e-12));

		// a cable car at the US level: the capital (the split of the capex, the blend of the lifetimes) and the energy (the
		// station auxiliaries) rest on unsourced values, so does the overhead that is charged on the energy; staff,
		// maintenance and insurance do not
		CablecarResult line = new CostModel(defaults).cablecar(
				new CablecarInputs("L", "MDG", 1000, 2, 10, 6, 15, 6.0, List.of(), Map.of()), null, 0);
		LineCosts l = line.costs();
		assertThat(l.staff()).isPositive();
		assertThat(l.unsourcedShare()).isCloseTo((l.capital() + l.energy() + l.overhead()) / l.total(), within(1e-12));
	}

	@Test
	void aLineMappedToABusTypeWithoutLabourIsACostsProblem() throws IOException {
		CostParameters german = CostParametersReader.read(file("german.xml", """
				<costParameters currency="USD" priceYear="2025">
					<lineType vehicleType="Bus DE" busType="diesel12m_DE"/>
				</costParameters>"""));
		Scenario scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
		TransitScheduleFactory f = scenario.getTransitSchedule().getFactory();
		TransitLine line = f.createTransitLine(Id.create("L", TransitLine.class));
		TransitRoute route = f.createTransitRoute(Id.create("R", TransitRoute.class), null, List.of(), "bus");
		Departure departure = f.createDeparture(Id.create("d", Departure.class), 3600);
		VehicleType type = VehicleUtils.createVehicleType(Id.create("Bus DE", VehicleType.class));
		scenario.getTransitVehicles().addVehicleType(type);
		Vehicle vehicle = VehicleUtils.createVehicle(Id.createVehicleId("v"), type);
		scenario.getTransitVehicles().addVehicle(vehicle);
		departure.setVehicleId(vehicle.getId());
		route.addDeparture(departure);
		line.addRoute(route);
		scenario.getTransitSchedule().addTransitLine(line);

		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class,
				() -> new CostModel(german, null, scenario.getNetwork(), scenario.getTransitSchedule(),
						scenario.getTransitVehicles(), 1.0));

		assertThat(e).isNotNull();
		assertThat(e.problems()).singleElement().satisfies(p -> {
			assertThat(p.code()).isEqualTo(Code.COSTS);
			assertThat(p.location()).contains("L");
			assertThat(p.message()).contains("diesel12m_DE").contains("vehicleOperationsPerRevenueHour");
		});
		BusCosts type2 = german.busType("diesel12m_DE");
		assertThat(type2.missingLabourParameters()).isNotEmpty();
		// the formulas refuse it as well, instead of costing the labour at 0
		assertThat(catchThrowableOfType(CablecarValidationException.class,
				() -> new CostModel(german).bus(new LineOperation("bus", "L", 10, 1, 1, 0, 0), type2, 0))).isNotNull();
	}

	@Test
	void fileHeadersAreThePinnedOnes() throws IOException {
		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		CostWriter writer = new CostWriter(";");
		LineCosts costs = new LineCosts("cablecar", "L1", 1, 2, 3, 4, 5, 6, 21, 100, 7, 0.5);
		writer.writeCosts(List.of(new Entry(new LineOperation("cablecar", "L1", 10, 2, 1, 20, 40), costs)),
				dir.resolve("costs.csv").toString());
		writer.writeEnergy(List.of(new EnergyRow("L1", new HourEnergy(7, 1, 2, 3, 4, 5, 4))), dir.resolve("energy.csv").toString());

		List<String> c = Files.readAllLines(dir.resolve("costs.csv"));
		assertThat(c.getFirst()).isEqualTo("mode;line;capital;staff;maintenance;insurance;energy;overhead;total;vehicleKm;"
				+ "vehicleHours;passengers;passengerKm;costPerPassenger;costPerPassengerKm;kWh;kWhPerPassengerKm;fareRevenue;unsourcedShare");
		assertThat(c.get(1)).isEqualTo("cablecar;L1;1;2;3;4;5;6;21;10;2;20;40;1.05;0.525;100;2.5;7;0.5");
		List<String> e = Files.readAllLines(dir.resolve("energy.csv"));
		assertThat(e.getFirst()).isEqualTo("line;hour;P_roll;P_grav;P_aux;P_el;regenerated;kWh");
		assertThat(e.get(1)).isEqualTo("L1;7;1;2;3;4;5;4");
	}
}
