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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.EnergyInputs;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.EnergyParameters;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.HourEnergy;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.Mode;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.SectionHourLoad;
import org.matsim.contrib.cablecar.costs.CostModel.CablecarInputs;
import org.matsim.contrib.cablecar.costs.CostModel.CablecarResult;
import org.matsim.contrib.cablecar.costs.CostModel.EnergyRow;
import org.matsim.contrib.cablecar.costs.CostModel.Entry;
import org.matsim.contrib.cablecar.costs.CostModel.LineCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.BusCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis.LineOperation;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.contrib.cablecar.supply.CablecarValidationException;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.config.Config;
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
		assertThat(c.fleet()).isCloseTo(18 * (1 + costs.busType("diesel40ft_US").spareRatio().value()), within(1e-9));
	}

	/**
	 * Bonn, EU price level, the shipped MDG defaults except the capex: Bonn's own 155 M EUR x 1.1299 = 175,134,500 USD on
	 * 3.8 km, and Bonn's own 26.5 installed cabins per km, so the cabin term is 0. 5 stations, 17 hours a day (06:00 to
	 * 23:00), 95 cabins, and a load of 864 persons an hour (432 each way, 15,000 a day) on one section, which gives the 725 kW
	 * of the calibration anchor. "Operating" is everything but the capital, a year of 365 days. Bonn's planning figure is
	 * 3.9 M EUR = 4,406,610 USD; the model is 2.7 % below it.
	 */
	@Test
	void bonnCheck() throws IOException {
		CostParameters bonnCapex = CostParametersReader.read(file("eu.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="EU">
						<param name="capexPerKmAllIn" value="46088026.31578947" unit="USD/km" status="derived" source="test: Bonn 155 M EUR x 1.1299 over 3.8 km"/>
						<param name="referenceCabinsPerKm" value="26.5" unit="installed cabins per km of line" status="derived" source="test: Bonn 95 cabins x 1.06 over 3.8 km, so the cabin term is 0"/>
					</cablecar>
					<scenario cablecarPriceLevel="EU"/>
				</costParameters>"""));
		CablecarResult bonn = new CostModel(bonnCapex).cablecar(bonnInputs(), 0);
		LineCosts c = bonn.costs();
		double operatingPerYear = (c.total() - c.capital()) * 365;

		assertThat(c.kWh()).as("kWh a day, 725 kW over 17 hours").isCloseTo(725 * 17, within(5.0));
		assertThat(c.staff() * 365).isCloseTo(17 * 365 * 5 * 1.0 * 33.3, within(1.0));
		assertThat(c.maintenance() * 365).as("1.2 % of the capex").isCloseTo(0.012 * 175_134_500, within(1.0));
		assertThat(c.insurance() * 365).as("0.2 % of the capex").isCloseTo(0.002 * 175_134_500, within(1.0));
		assertThat(c.overhead()).as("EU overhead share is 0").isZero();
		assertThat(operatingPerYear).isCloseTo(BONN_OPERATING_PER_YEAR, within(1.0));
		assertThat(operatingPerYear / (3.9e6 * 1.1299) - 1).as("against the planning figure").isCloseTo(-0.027, within(0.001));
		assertThat(c.capital() * 365).as("capital a year at the blended factor").isCloseTo(175_134_500 * 0.041681, within(0.0005 * 175_134_500 * 0.041681));
	}

	/** The side figure: the generic MDG capex (20 M USD per km) on a line of Bonn's size, which is far below Bonn's own capex. */
	@Test
	void genericMdgCapexOnALineOfBonnsSize() throws IOException {
		CostParameters eu = CostParametersReader.read(file("eu-generic.xml",
				"<costParameters currency=\"USD\" priceYear=\"2025\"><scenario cablecarPriceLevel=\"EU\"/></costParameters>"));
		LineCosts c = new CostModel(eu).cablecar(bonnInputs(), 0).costs();

		// 95 x 1.06 = 100.7 installed cabins against 28.8 x 3.8 = 109.44 typical ones, so -8.74 cabins x 47,545 USD at 3.5 %
		// maintenance and 0.2 % insurance a year, -15,375 USD
		assertThat((c.total() - c.capital()) * 365).isCloseTo(2_882_963, within(1.5));
	}

	/**
	 * The Bonn line runs 95 cabins in each of its 17 hours, as the calibration anchor assumes. The route times are
	 * constructed, not Bonn data (Bonn's own headway is about 13 s): two directions of 760 s at a headway of 16 s, a round
	 * trip of 1,520 s, so 1,520 / 16 = 95 cabins.
	 */
	private static CablecarInputs bonnInputs() {
		List<SectionHourLoad> loads = new ArrayList<>();
		for (int hour = 6; hour <= 22; hour++) {
			loads.add(new SectionHourLoad("S", hour, 432, 432, 3800));
		}
		return new CablecarInputs("Bonn", "MDG", 3800, 5, 6 * 3600, 23 * 3600, 6.0, 2 * 760, 16, loads, Map.of("S", 0.0));
	}

	/** The cabin-hours of the clock hours {@code from} to {@code to}: the cabins in service times the operating time. */
	private static double cabinHours(CablecarInputs in, int from, int to) {
		double operatingSeconds = 0;
		for (int hour = from; hour <= to; hour++) {
			operatingSeconds += in.operatingSeconds(hour);
		}
		return in.cabinsInService() * operatingSeconds / 3600;
	}

	/**
	 * I4, design section 12.3: the energyMode of the cost file selects the model of a technology. On the Bonn line (95 cabins,
	 * 3.8 km, 17 hours) perCabinHour gives 7.0 kWh per cabin-hour, kwPerKm 150 kW per km, and physics the 725 kW of the
	 * calibration anchor.
	 */
	@Test
	void eachEnergyModeGivesItsEnergy() throws IOException {
		CostParameters perCabinHour = CostParametersReader.read(file("per-cabin-hour.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" energyMode="perCabinHour"/>
				</costParameters>"""));
		CostParameters kwPerKm = CostParametersReader.read(file("kw-per-km.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" energyMode="kwPerKm"/>
				</costParameters>"""));
		CostParameters physics = CostParametersReader.read(file("physics.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" energyMode="physics"/>
				</costParameters>"""));

		LineCosts c1 = new CostModel(perCabinHour).cablecar(bonnInputs(), 0).costs();
		LineCosts c2 = new CostModel(kwPerKm).cablecar(bonnInputs(), 0).costs();
		LineCosts c3 = new CostModel(physics).cablecar(bonnInputs(), 0).costs();

		assertThat(c1.kWh()).isCloseTo(7.0 * 95 * 17, within(1e-6));
		assertThat(c2.kWh()).isCloseTo(150 * 3.8 * 17, within(1e-6));
		assertThat(c3.kWh()).isCloseTo(725 * 17, within(5.0));
		assertThat(c1.energy()).isCloseTo(c1.kWh() * perCabinHour.cablecar("MDG").electricityPricePerKWh().value(), within(1e-6));
		// the default is the physics mode
		assertThat(new CostModel(CostParametersReader.readDefaults()).cablecar(bonnInputs(), 0).costs().kWh()).isEqualTo(c3.kWh());
	}

	/**
	 * I4: with regeneration on, an hour in which the passengers going down outweigh the rolling power feeds the surplus back,
	 * times the regeneration efficiency; with it off (the default) nothing is fed back and the power is the auxiliaries over the
	 * drive efficiency. 6,000 persons an hour ride 300 m down a 1 km line with 20 cabins.
	 */
	@Test
	void regenerationFeedsBackOnADownhillHour() throws IOException {
		CostParameters on = CostParametersReader.read(file("regeneration.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" regeneration="true"/>
				</costParameters>"""));
		CostParameters off = CostParametersReader.readDefaults();
		CablecarInputs downhill = new CablecarInputs("L", "MDG", 1000, 2, 8 * 3600, 9 * 3600, 6.0, 200, 10,
				List.of(new SectionHourLoad("S", 8, 0, 6000, 1000)), Map.of("S", 300.0));

		HourEnergy withRegeneration = new CostModel(on).cablecar(downhill, 0).energy().getFirst();
		HourEnergy without = new CostModel(off).cablecar(downhill, 0).energy().getFirst();

		CablecarCosts mdg = off.cablecar("MDG");
		double auxiliaries = 2 * mdg.stationAuxKw().value() / mdg.driveEfficiency().value();
		double mechanical = mdg.calibrationFactor().value() * without.pRollKw() + without.pGravKw();
		assertThat(mechanical).as("the hour is downhill-heavy").isNegative();
		assertThat(without.regeneratedKw()).isZero();
		assertThat(without.pElKw()).isCloseTo(auxiliaries, within(1e-9));
		assertThat(withRegeneration.regeneratedKw()).isCloseTo(mdg.regenEfficiency().value() * -mechanical, within(1e-9));
		assertThat(withRegeneration.pElKw()).isCloseTo(auxiliaries - withRegeneration.regeneratedKw(), within(1e-9)).isNegative();
		assertThat(new CostModel(on).cablecar(downhill, 0).costs().energy()).as("a net feed-in is a credit").isNegative();
	}

	/**
	 * I4: the defaults keep the results of the runs before the setting existed: every technology computes in the physics mode
	 * without regeneration, so no hour feeds back and no hour draws less than the auxiliaries over the drive efficiency.
	 */
	@Test
	void theDefaultsArePhysicsWithoutRegeneration() {
		CostParameters defaults = CostParametersReader.readDefaults();
		for (CablecarCosts block : defaults.cablecarBlocks()) {
			EnergyParameters p = EnergyParameters.of(defaults, block.technology(), block.level());
			assertThat(p.mode()).as(block.technology() + "/" + block.level()).isEqualTo(Mode.PHYSICS);
			assertThat(p.regenEnabled()).as(block.technology() + "/" + block.level()).isFalse();
		}
		CablecarInputs downhill = new CablecarInputs("L", "MDG", 1000, 2, 8 * 3600, 9 * 3600, 6.0, 200, 10,
				List.of(new SectionHourLoad("S", 8, 0, 6000, 1000)), Map.of("S", 300.0));
		HourEnergy h = new CostModel(defaults).cablecar(downhill, 0).energy().getFirst();
		CablecarCosts mdg = defaults.cablecar("MDG");
		assertThat(h.regeneratedKw()).isZero();
		assertThat(h.pElKw()).isGreaterThanOrEqualTo(2 * mdg.stationAuxKw().value() / mdg.driveEfficiency().value());
	}

	/**
	 * Design sections 7.1 and 12.3: the cabins in service are the round-trip time over the headway of the line, the same in
	 * every hour of the operation, as a line runs at one headway all day. The cabins are put on the rope before the first
	 * departure and taken off after the last run, so the first and the last hour have them all, over their operating time.
	 * Their price enters the capital, maintenance and insurance, see
	 * {@link #aSlowerRopeAtTheSameHeadwayPaysItsExtraCabinsAtTheCabinRates()}.
	 */
	@Test
	void cabinsInServiceAreTheRoundTripOverTheHeadwayAllDay() {
		// the Sioux Falls reference line: two directions of 710 s at 12 s from 06:00, last departure 20:00, last arrival 20:11:50
		CablecarInputs reference = new CablecarInputs("L1", "MDG", 3847, 3, 6 * 3600, 20 * 3600 + 710, 6.0, 2 * 710, 12,
				List.of(), Map.of());
		assertThat(reference.cabinsInService()).isCloseTo(1420 / 12.0, within(1e-9));
		assertThat(reference.operatingSeconds(6)).isEqualTo(3600.0);
		assertThat(reference.operatingSeconds(20)).isEqualTo(710.0);
		assertThat(reference.operatingSeconds(21)).isZero();
		assertThat(cabinHours(reference, 5, 21)).isCloseTo(1420 / 12.0 * (14 * 3600 + 710) / 3600, within(1e-6));

		// the energy: without passengers every hour has the same power, the first and the last included; the last hour has
		// the energy of its 710 s
		List<HourEnergy> hours = new CostModel(CostParametersReader.readDefaults()).cablecar(reference, 0).energy();
		assertThat(hours).extracting(HourEnergy::hour).containsExactly(6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20);
		assertThat(hours).extracting(HourEnergy::pElKw).containsOnly(hours.getFirst().pElKw());
		assertThat(hours.getFirst().kWh()).isEqualTo(hours.getFirst().pElKw());
		assertThat(hours.getLast().kWh()).isCloseTo(hours.getLast().pElKw() * 710 / 3600, within(1e-9));
	}

	/** Spec part 1: at one headway a slower rope needs more cabins, and they cost their price at the cabin rates. */
	@Test
	void aSlowerRopeAtTheSameHeadwayPaysItsExtraCabinsAtTheCabinRates() {
		CostParameters costs = CostParametersReader.readDefaults();
		CablecarCosts mdg = costs.cablecar("MDG");
		// 3 km, two directions, 60 s headway: one way 500 s at 6 m/s or 750 s at 4 m/s; the same span, so the staff is equal
		CablecarInputs fast = new CablecarInputs("L", "MDG", 3000, 3, 6 * 3600, 20 * 3600, 6.0, 1000, 60, List.of(), Map.of());
		CablecarInputs slow = new CablecarInputs("L", "MDG", 3000, 3, 6 * 3600, 20 * 3600, 4.0, 1500, 60, List.of(), Map.of());
		LineCosts f = new CostModel(costs).cablecar(fast, 0).costs();
		LineCosts s = new CostModel(costs).cablecar(slow, 0).costs();

		double spare = 1 + mdg.cabinSpareRatio().value();
		double extraCapex = (1500 / 60.0 - 1000 / 60.0) * spare * mdg.cabinPrice().value();
		int days = costs.finance().daysPerYear();
		double interest = costs.finance().interestRate();
		assertThat(f.fleet()).isCloseTo(1000 / 60.0 * spare, within(1e-9));
		assertThat(s.fleet()).isCloseTo(1500 / 60.0 * spare, within(1e-9));
		// the whole capital of the fast line: the capex at the blended factor plus the signed cabin term, 16.67 x 1.06 = 17.67
		// installed cabins against 28.8 x 3 = 86.4 typical ones, at the cabin lifetime
		double capex = mdg.capexPerKmAllIn().value() * 3;
		double cabinCapex = mdg.cabinPrice().value() * (f.fleet() - mdg.referenceCabinsPerKm().value() * 3);
		assertThat(cabinCapex).isNegative();
		assertThat(f.capital()).isCloseTo((CostModel.blendedAnnuityFactor(mdg, interest) * capex
				+ CostModel.annuityFactor(interest, mdg.cabinLifetimeYears().value()) * cabinCapex) / days, within(1e-6));
		assertThat(s.capital() - f.capital()).isCloseTo(
				CostModel.annuityFactor(costs.finance().interestRate(), mdg.cabinLifetimeYears().value()) * extraCapex / days, within(1e-6));
		assertThat(s.maintenance() - f.maintenance())
				.isCloseTo(mdg.cabinMaintenanceShareOfPricePerYear().value() * extraCapex / days, within(1e-6));
		assertThat(s.insurance() - f.insurance()).isCloseTo(mdg.insuranceShareOfCapexPerYear().value() * extraCapex / days, within(1e-6));
		assertThat(s.staff()).isEqualTo(f.staff());
	}

	/** Spec part 1: the cabin term is the fleet against the reference density; at that density the capex formulas hold alone. */
	@Test
	void theCabinTermIsTheFleetAgainstTheReferenceDensity() throws IOException {
		CostParameters costs = CostParametersReader.read(file("reference.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US">
						<param name="cabinSpareRatio" value="0" unit="share of the cabins in service" status="derived" source="test"/>
						<param name="referenceCabinsPerKm" value="20" unit="installed cabins per km of line" status="derived" source="test"/>
					</cablecar>
				</costParameters>"""));
		CablecarCosts mdg = costs.cablecar("MDG", CostParameters.PriceLevel.US);
		int days = costs.finance().daysPerYear();
		double capex = mdg.capexPerKmAllIn().value(); // a line of 1 km
		// a round trip of 400 s at 20 s: 20 cabins, the reference fleet of 1 km
		LineCosts typical = new CostModel(costs).cablecar(
				new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 16 * 3600, 6.0, 400, 20, List.of(), Map.of()), 0).costs();
		assertThat(typical.capital()).isCloseTo(
				CostModel.blendedAnnuityFactor(mdg, costs.finance().interestRate()) * capex / days, within(1e-6));
		assertThat(typical.maintenance()).isCloseTo(mdg.maintenanceShareOfCapexPerYear().value() * capex / days, within(1e-9));
		assertThat(typical.insurance()).isCloseTo(mdg.insuranceShareOfCapexPerYear().value() * capex / days, within(1e-9));
		// a round trip of 200 s: 10 cabins, 10 below the reference
		LineCosts sparse = new CostModel(costs).cablecar(
				new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 16 * 3600, 6.0, 200, 20, List.of(), Map.of()), 0).costs();
		double cabinCapex = -10 * mdg.cabinPrice().value();
		assertThat(sparse.capital()).isCloseTo((CostModel.blendedAnnuityFactor(mdg, costs.finance().interestRate()) * capex
				+ CostModel.annuityFactor(costs.finance().interestRate(), mdg.cabinLifetimeYears().value()) * cabinCapex) / days,
				within(1e-6));
		assertThat(sparse.capital()).isLessThan(typical.capital());
		assertThat(sparse.maintenance()).isCloseTo((mdg.maintenanceShareOfCapexPerYear().value() * capex
				+ mdg.cabinMaintenanceShareOfPricePerYear().value() * cabinCapex) / days, within(1e-9));
		assertThat(sparse.insurance()).isCloseTo(mdg.insuranceShareOfCapexPerYear().value() * (capex + cabinCapex) / days, within(1e-9));
	}

	/**
	 * Review focus 2: a line without cabins has a negative cabin term, but its capital, maintenance and insurance stay
	 * positive, in each of the eight shipped blocks.
	 */
	@Test
	void aLineWithoutCabinsKeepsPositiveCapitalMaintenanceAndInsurance() throws IOException {
		CostParameters us = CostParametersReader.readDefaults();
		CostParameters eu = CostParametersReader.read(file("eu-defaults.xml",
				"<costParameters currency=\"USD\" priceYear=\"2025\"><scenario cablecarPriceLevel=\"EU\"/></costParameters>"));
		for (CostParameters costs : List.of(us, eu)) {
			for (String technology : List.of("MDG", "BDG", "TDG", "TDG_TRI")) {
				LineCosts l = new CostModel(costs).cablecar(
						new CablecarInputs("L", technology, 1000, 2, 6 * 3600, 16 * 3600, 6.0, 0, 0, List.of(), Map.of()), 0).costs();
				assertThat(l.fleet()).as(technology).isZero();
				assertThat(l.capital()).as(technology).isPositive();
				assertThat(l.maintenance()).as(technology).isPositive();
				assertThat(l.insurance()).as(technology).isPositive();
			}
		}
	}

	/**
	 * The spec's parameter sets: an unsourced cabin price, density or spare ratio makes capital, maintenance and insurance
	 * unsourced; the cabin lifetime only capital; the cabin maintenance rate only maintenance. The overhead follows
	 * maintenance and insurance.
	 */
	@Test
	void anUnsourcedCabinPriceMakesCapitalMaintenanceAndInsuranceUnsourced() throws IOException {
		// the US MDG block with its unsourced capex split and station auxiliaries marked derived, so that nothing but the
		// flipped cabin parameter is unsourced
		String sourcedBlock = """
				<param name="structuresShare" value="0.6" unit="share" status="derived" source="test"/>
				<param name="electromechanicalShare" value="0.25" unit="share" status="derived" source="test"/>
				<param name="vehiclesAndRopesShare" value="0.15" unit="share" status="derived" source="test"/>
				<param name="vehiclesAndRopesLifetimeYears" value="15" unit="years" status="derived" source="test"/>
				<param name="stationAuxKw" value="15" unit="kW per station" status="derived" source="test"/>
				""";
		CablecarInputs in = new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 16 * 3600, 6.0, 400, 20, List.of(), Map.of());
		LineCosts sourced = new CostModel(CostParametersReader.read(file("sourced-cabins.xml", usMdg(sourcedBlock)))).cablecar(in, 0).costs();
		assertThat(sourced.unsourcedShare()).isZero();

		record Flip(String name, String value, String unit, boolean capital, boolean maintenance, boolean insurance) {
		}
		List<Flip> flips = List.of(new Flip("cabinPrice", "47545", "USD per cabin", true, true, true),
				new Flip("referenceCabinsPerKm", "28.8", "installed cabins per km of line", true, true, true),
				new Flip("cabinSpareRatio", "0.06", "share of the cabins in service", true, true, true),
				new Flip("cabinLifetimeYears", "25", "years", true, false, false),
				new Flip("cabinMaintenanceShareOfPricePerYear", "0.035", "share of the cabin price per year", false, true, false));
		for (Flip flip : flips) {
			String unsourcedParam = "<param name=\"" + flip.name() + "\" value=\"" + flip.value() + "\" unit=\"" + flip.unit()
					+ "\" status=\"unsourced\" source=\"Unsourced: test\"/>\n";
			LineCosts l = new CostModel(CostParametersReader.read(file("unsourced-" + flip.name() + ".xml",
					usMdg(sourcedBlock + unsourcedParam)))).cablecar(in, 0).costs();
			double expected = (flip.capital() ? l.capital() : 0) + (flip.maintenance() ? l.maintenance() : 0)
					+ (flip.insurance() ? l.insurance() : 0) + (flip.maintenance() || flip.insurance() ? l.overhead() : 0);
			assertThat(l.unsourcedShare()).as(flip.name()).isCloseTo(expected / l.total(), within(1e-12));
		}
	}

	/** A cost file that overrides parameters of the US MDG block. */
	private static String usMdg(String params) {
		return "<costParameters currency=\"USD\" priceYear=\"2025\">\n<cablecar technology=\"MDG\" priceLevel=\"US\">\n" + params
				+ "</cablecar>\n</costParameters>\n";
	}

	/**
	 * Re-review 6: in an hour that the operation covers only partly, the powers are those of the operating part and the kWh
	 * that power times the operating time, so the passengers of the hour count once: 360 persons who ride a 1 km section
	 * 100 m up add the same energy whether the line runs all of 08:00 to 09:00 or only from 08:30.
	 */
	@Test
	void aPartlyCoveredHourCountsItsPassengersOnce() {
		CostParameters costs = CostParametersReader.readDefaults();
		CablecarCosts mdg = costs.cablecar("MDG");
		double mu = mdg.rollingResistanceBase().value() + mdg.rollingResistancePerMps().value() * 5.0;
		double rollingJ = mdg.calibrationFactor().value() * mu * 9.81 * (1 + mdg.airDragShareOfRolling().value())
				* mdg.paxMassKg().value() * 360 * 1000;
		double liftJ = 9.81 * mdg.paxMassKg().value() * 360 * 100;
		double expectedKWh = (rollingJ + liftJ) / mdg.driveEfficiency().value() / 3.6e6;

		assertThat(passengerKWh(costs, 8 * 3600)).isCloseTo(expectedKWh, within(1e-9));
		assertThat(passengerKWh(costs, 8.5 * 3600)).isCloseTo(expectedKWh, within(1e-9));
	}

	/** The kWh that 360 persons going up in hour 8 add to a line that runs from {@code start} to 09:00. */
	private static double passengerKWh(CostParameters costs, double start) {
		CablecarInputs empty = new CablecarInputs("L", "MDG", 1000, 2, start, 9 * 3600, 5.0, 200, 10, List.of(),
				Map.of("S", 100.0));
		CablecarInputs riding = new CablecarInputs("L", "MDG", 1000, 2, start, 9 * 3600, 5.0, 200, 10,
				List.of(new SectionHourLoad("S", 8, 360, 0, 1000)), Map.of("S", 100.0));
		CostModel model = new CostModel(costs);
		return model.cablecar(riding, 0).costs().kWh() - model.cablecar(empty, 0).costs().kWh();
	}

	/**
	 * The line runs through its whole span, from the first departure to the last arrival: the rope, the cabins, the station
	 * auxiliaries and the staff. A line whose two directions run at different times (here a 600 s route from 06:00 to 08:00
	 * and the other one from 16:00 to 18:00, both at 20 s) therefore has its 60 cabins on the rope at noon too.
	 */
	@Test
	void theRopeTheCabinsTheStationsAndTheStaffRunThroughTheSpan() {
		CostParameters costs = CostParametersReader.readDefaults();
		CablecarCosts mdg = costs.cablecar("MDG");
		CablecarInputs in = new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 18 * 3600 + 600, 6.0, 600 + 600, 20, List.of(),
				Map.of());

		CablecarResult r = new CostModel(costs).cablecar(in, 0);

		HourEnergy noon = r.energy().stream().filter(h -> h.hour() == 12).findFirst().orElseThrow();
		double mu = mdg.rollingResistanceBase().value() + mdg.rollingResistancePerMps().value() * 6.0;
		double massKg = mdg.ropeMassKgPerM().value() * 2 * 1000 + 60 * mdg.cabinMassKg().value();
		assertThat(in.cabinsInService()).isEqualTo(60.0);
		assertThat(noon.pRollKw()).isCloseTo(mu * 9.81 * massKg * 6.0 * (1 + mdg.airDragShareOfRolling().value()) / 1000,
				within(1e-9));
		assertThat(noon.pAuxKw()).isEqualTo(2 * mdg.stationAuxKw().value());
		assertThat(noon.kWh()).isEqualTo(noon.pElKw()).isPositive();
		assertThat(r.costs().staff()).isCloseTo((12 * 3600 + 600) / 3600.0 * 2 * mdg.stationStaffOnDuty().value()
				* mdg.staffCostPerHour().value(), within(1e-6));
	}

	/**
	 * The cost model takes the cabins in service from the specification and the schedule, not from the events: route AB of
	 * fixture-6seat arrives at its last stop 68 s after the cabin's arrival at the first (8 s rope coupling and 60 s travel)
	 * and runs every 12 s. The line has a single route, so its cabins come back on the same rope: the round trip is twice the
	 * one-way time, 136 s, and 136 / 12 cabins are in service, whatever peak of cabins the operation reports. The operation runs from 28 to
	 * 120 s; the powers are those of these 92 s.
	 */
	@Test
	void theCostModelTakesTheCabinsInServiceFromTheScheduleAndASingleRouteLineRoundTripIsTwiceItsOneWayTime() throws IOException {
		Scenario scenario = fixtureScenario("schedule", false);
		CostModel model = costModel(scenario);
		double lengthM = scenario.getNetwork().getLinks().get(Id.createLinkId("cc_AB_1")).getLength();
		LineOperation reportedPeak = new LineOperation("cablecar", "cc_L1", 1, 1, 99, 0, 0);

		HourEnergy h = model.compute(List.of(reportedPeak), Map.of(), List.of(), Map.of()).energy().getFirst().hour();

		EnergyInputs expected = new EnergyInputs(lengthM, 2, 2 * 68 / 12.0, lengthM / 60, List.of(), Map.of(), 0, 0);
		HourEnergy e = CablecarEnergyModel.perHour(expected, EnergyParameters.of(CostParametersReader.readDefaults(), "MDG")).getFirst();
		assertThat(h.hour()).isZero();
		assertThat(h.pRollKw()).isCloseTo(e.pRollKw(), within(1e-9));
		assertThat(h.pElKw()).isCloseTo(e.pElKw(), within(1e-9));
	}

	private static final double BONN_OPERATING_PER_YEAR = 4_286_221;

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
				new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 16 * 3600, 6.0, 0, 0, List.of(), Map.of()), 0);
		LineCosts l = line.costs();
		assertThat(l.staff()).isPositive();
		assertThat(l.unsourcedShare()).isCloseTo((l.capital() + l.energy() + l.overhead()) / l.total(), within(1e-12));
	}

	/**
	 * The unsourced share stays in [0, 1] when the energy is a credit: it is the unsourced cost over the sum of the positive
	 * components, and a credit is in neither. Here the energy price is high and unsourced, and the net feed-in of a downhill
	 * hour is a credit larger than the unsourced capital.
	 */
	@Test
	void theUnsourcedShareStaysInTheUnitIntervalWithAnEnergyCredit() throws IOException {
		CostParameters creditPrice = CostParametersReader.read(file("credit.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" regeneration="true">
						<param name="electricityPricePerKWh" value="500" unit="USD/kWh" status="unsourced" source="test"/>
					</cablecar>
				</costParameters>"""));
		CablecarInputs downhill = new CablecarInputs("L", "MDG", 1000, 2, 8 * 3600, 9 * 3600, 6.0, 200, 10,
				List.of(new SectionHourLoad("S", 8, 0, 6000, 1000)), Map.of("S", 300.0));

		LineCosts l = new CostModel(creditPrice).cablecar(downhill, 0).costs();

		assertThat(l.energy()).as("a net feed-in is a credit").isNegative();
		double positive = l.capital() + l.staff() + l.maintenance() + l.insurance() + Math.max(0, l.energy())
				+ Math.max(0, l.overhead());
		assertThat(l.unsourcedShare()).isBetween(0.0, 1.0);
		assertThat(l.unsourcedShare()).isCloseTo((l.capital() + Math.max(0, l.overhead())) / positive, within(1e-12));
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

	/**
	 * An hour that the operation covers only partly has the powers of its operating part, and the energy of that time; here
	 * the line runs without cabins or passengers, so every hour has the same power.
	 */
	@Test
	void aPartlyUsedHourCountsWithItsFraction() {
		CostParameters costs = CostParametersReader.readDefaults();
		// 06:30 to 08:15: a half hour, a whole hour, a quarter hour
		CablecarInputs in = new CablecarInputs("L", "MDG", 1000, 2, 6.5 * 3600, 8.25 * 3600, 6.0, 0, 0, List.of(), Map.of());

		List<HourEnergy> hours = new CostModel(costs).cablecar(in, 0).energy();

		assertThat(hours).extracting(HourEnergy::hour).containsExactly(6, 7, 8);
		assertThat(hours).extracting(HourEnergy::pElKw).containsOnly(hours.get(1).pElKw());
		assertThat(in.operatingSeconds(6)).isEqualTo(1800.0);
		assertThat(in.operatingSeconds(8)).isEqualTo(900.0);
		double p = hours.get(1).pElKw();
		assertThat(hours.get(1).kWh()).isCloseTo(p, within(1e-9));
		assertThat(hours.get(0).kWh()).isCloseTo(0.5 * hours.get(0).pElKw(), within(1e-9));
		assertThat(hours.get(2).kWh()).isCloseTo(0.25 * hours.get(2).pElKw(), within(1e-9));
		assertThat(in.operatingHours()).isEqualTo(1.75);
	}

	/** At a sample of 50 % each agent stands for two people: the passengers, passenger-km and revenue of a bus line double. */
	@Test
	void busPassengersPassengerKmAndRevenueAreScaledWithTheSample() {
		CostParameters costs = CostParametersReader.readDefaults();
		Scenario scenario = busScenario("Bus X");
		LineOperation op = new LineOperation("bus", "L", 20, 2, 1, 10, 25);

		CostModel.Result half = new CostModel(costs, null, scenario.getNetwork(), scenario.getTransitSchedule(),
				scenario.getTransitVehicles(), 0.5).compute(List.of(op), Map.of(), List.of(), Map.of("L", 6.0));
		CostModel.Result full = new CostModel(costs, null, scenario.getNetwork(), scenario.getTransitSchedule(),
				scenario.getTransitVehicles(), 1.0).compute(List.of(op), Map.of(), List.of(), Map.of("L", 6.0));

		assertThat(half.lines()).singleElement().satisfies(e -> {
			assertThat(e.operation().passengers()).isEqualTo(20);
			assertThat(e.operation().passengerKm()).isEqualTo(50.0);
			assertThat(e.costs().fareRevenue()).isEqualTo(12.0);
			assertThat(e.operation().vehicleKm()).as("service does not scale").isEqualTo(20.0);
			assertThat(e.costs().total()).isEqualTo(full.lines().getFirst().costs().total());
		});
		assertThat(full.lines().getFirst().operation().passengers()).isEqualTo(10);
		assertThat(full.lines().getFirst().costs().fareRevenue()).isEqualTo(6.0);
	}

	/**
	 * Two stations, A at 0 m and B at 100 m (z from the specification): the loads of the two directions merge into one
	 * load per section and hour, "up" being towards B. 10 persons up and 4 down give a net 6 against the slope; the same
	 * flows the other way round give the negative power; without z the line is flat. The fixture runs from 28 to 120 s, so
	 * the power is that of those 92 s, and its energy the lift of the 6 persons.
	 */
	@Test
	void stationHeightsGiveTheUpDirectionOfTheMergedLoads() throws IOException {
		CostModel withHeights = fixtureModel("heights", true);
		double expected = 9.81 * 80 * 100 * (10 - 4) / 92 / 1000;

		CostModel.Result up = withHeights.compute(List.of(), Map.of(), List.of(hour("A", "B", 10), hour("B", "A", 4)), Map.of());
		CostModel.Result down = withHeights.compute(List.of(), Map.of(), List.of(hour("A", "B", 4), hour("B", "A", 10)), Map.of());
		CostModel.Result flat = fixtureModel("flat", false).compute(List.of(), Map.of(), List.of(hour("A", "B", 10), hour("B", "A", 4)), Map.of());

		assertThat(up.energy()).singleElement().satisfies(r -> assertThat(r.hour().pGravKw()).isCloseTo(expected, within(1e-9)));
		assertThat(down.energy()).singleElement().satisfies(r -> assertThat(r.hour().pGravKw()).isCloseTo(-expected, within(1e-9)));
		assertThat(flat.energy()).singleElement().satisfies(r -> assertThat(r.hour().pGravKw()).isZero());
	}

	/** A reanalysis does not run the validator: a contradicting time is a warning, and the energy takes the technology's rope speed. */
	@Test
	void aTravelTimeThatContradictsTheTechnologyIsAWarningInTheCostModel() throws IOException {
		Scenario scenario = fixtureScenario("contradiction", false);
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		Line l = spec.lines().get(0);
		CablecarSpecification mdg = new CablecarSpecification(spec.geoAnchor(), spec.cabinTypes(), spec.profiles(),
				spec.sharingRules(), spec.stations(),
				List.of(new Line(l.id(), l.cabinTypeId(), Optional.of("MDG"), l.sections(), l.routes())), spec.technologies());
		assertThat(CablecarScenarioValidator.travelTimeProblems(mdg, mdg.lines().get(0))).isNotEmpty();

		List<String> warnings = new ArrayList<>();
		CostModel model = LoggedWarnings.collect(CostModel.class, warnings, () -> new CostModel(CostParametersReader.readDefaults(),
				mdg, scenario.getNetwork(), scenario.getTransitSchedule(), scenario.getTransitVehicles(), 1.0));
		// the warning names the section and the rule, as the validator would
		assertThat(warnings).filteredOn(m -> m.contains("TRAVEL_TIME")).singleElement().satisfies(m -> assertThat(m)
				.contains("line L1, section AB").contains("travelTimeSeconds 60 ").contains("rope speed 6.0 m/s").contains("'MDG'"));
		HourEnergy h = model.compute(List.of(new LineOperation("cablecar", "cc_L1", 1, 1, 99, 0, 0)), Map.of(), List.of(),
				Map.of()).energy().getFirst().hour();

		double lengthM = scenario.getNetwork().getLinks().get(Id.createLinkId("cc_AB_1")).getLength();
		EnergyInputs atSixMps = new EnergyInputs(lengthM, 2, 2 * 68 / 12.0, 6.0, List.of(), Map.of(), 0, 0);
		HourEnergy e = CablecarEnergyModel.perHour(atSixMps, EnergyParameters.of(CostParametersReader.readDefaults(), "MDG")).getFirst();
		assertThat(h.pRollKw()).isCloseTo(e.pRollKw(), within(1e-9));
	}

	private static SectionHour hour(String from, String to, int passengers) {
		return new SectionHour("L1", "AB", "AB", from, to, 0, passengers, 1, 6, 300);
	}

	private CostModel fixtureModel(String name, boolean heights) throws IOException {
		return costModel(fixtureScenario(name, heights));
	}

	private Scenario fixtureScenario(String name, boolean heights) throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name, "fixture-6seat.xml");
		if (heights) {
			Path file = Path.of(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile());
			String text = Files.readString(file, StandardCharsets.UTF_8);
			assertThat(text).contains("y=\"2000\"/>").contains("y=\"2500\"/>");
			Files.writeString(file, text.replace("y=\"2000\"/>", "y=\"2000\" z=\"0\"/>").replace("y=\"2500\"/>", "y=\"2500\" z=\"100\"/>"),
					StandardCharsets.UTF_8);
		}
		return CreateCablecarGridExample.createScenario(config);
	}

	private static CostModel costModel(Scenario scenario) {
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		return new CostModel(CostParametersReader.readDefaults(), spec, scenario.getNetwork(), scenario.getTransitSchedule(),
				scenario.getTransitVehicles(), 1.0);
	}

	private static Scenario busScenario(String vehicleType) {
		Scenario scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
		TransitScheduleFactory f = scenario.getTransitSchedule().getFactory();
		TransitLine line = f.createTransitLine(Id.create("L", TransitLine.class));
		TransitRoute route = f.createTransitRoute(Id.create("R", TransitRoute.class), null, List.of(), "bus");
		Departure departure = f.createDeparture(Id.create("d", Departure.class), 3600);
		VehicleType type = VehicleUtils.createVehicleType(Id.create(vehicleType, VehicleType.class));
		scenario.getTransitVehicles().addVehicleType(type);
		Vehicle vehicle = VehicleUtils.createVehicle(Id.createVehicleId("v"), type);
		scenario.getTransitVehicles().addVehicle(vehicle);
		departure.setVehicleId(vehicle.getId());
		route.addDeparture(departure);
		line.addRoute(route);
		scenario.getTransitSchedule().addTransitLine(line);
		return scenario;
	}

	/** The effective parameters a run writes read back to the same parameters: every value, unit, status and source. */
	@Test
	void writtenParametersReadBackEqual() throws IOException {
		CostParameters original = CostParametersReader.readDefaults();
		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		Path written = dir.resolve("effective-costs.xml");
		CostParametersWriter.write(original, written.toString());

		CostParameters back = CostParametersReader.read(written.toUri().toURL());

		assertThat(back.currency()).isEqualTo(original.currency());
		assertThat(back.priceYear()).isEqualTo(original.priceYear());
		assertThat(back.finance()).isEqualTo(original.finance());
		assertThat(back.cablecarPriceLevel()).isEqualTo(original.cablecarPriceLevel());
		assertThat(back.lineTypes()).isEqualTo(original.lineTypes());
		assertThat(back.cablecarBlocks()).hasSameSizeAs(original.cablecarBlocks()).isNotEmpty();
		for (CablecarCosts block : original.cablecarBlocks()) {
			CablecarCosts other = back.cablecar(block.technology(), block.level());
			assertThat(other).as(block.technology() + "/" + block.level()).isEqualTo(block);
		}
		assertThat(back.busTypeIds()).isEqualTo(original.busTypeIds());
		for (String id : original.busTypeIds()) {
			assertThat(back.busType(id).params()).as(id).isEqualTo(original.busType(id).params());
		}
	}

	/** I4: the energy mode and the regeneration of every block are written too, so that a reanalysis computes as the run did. */
	@Test
	void writtenEnergyModesAndRegenerationReadBackEqual() throws IOException {
		CostParameters original = CostParametersReader.read(file("modes.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" energyMode="perCabinHour"/>
					<cablecar technology="TDG" priceLevel="EU" regeneration="true"/>
				</costParameters>"""));
		Path written = Path.of(utils.getOutputDirectory()).resolve("effective-modes.xml");
		CostParametersWriter.write(original, written.toString());

		CostParameters back = CostParametersReader.read(written.toUri().toURL());

		assertThat(Files.readString(written)).contains("energyMode=\"perCabinHour\"").contains("regeneration=\"true\"");
		assertThat(back.cablecar("MDG", CostParameters.PriceLevel.US).energyMode()).isEqualTo(Mode.PER_CABIN_HOUR);
		assertThat(back.cablecar("TDG", CostParameters.PriceLevel.EU).regeneration()).isTrue();
		for (CablecarCosts block : original.cablecarBlocks()) {
			assertThat(back.cablecar(block.technology(), block.level())).as(block.technology() + "/" + block.level()).isEqualTo(block);
		}
	}

	@Test
	void fileHeadersAreThePinnedOnes() throws IOException {
		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		CostWriter writer = new CostWriter(";");
		LineCosts costs = new LineCosts("cablecar", "L1", 1, 2, 3, 4, 5, 6, 21, 100, 7, 0.5, 12.5);
		writer.writeCosts(List.of(new Entry(new LineOperation("cablecar", "L1", 10, 2, 1, 20, 40), costs)),
				dir.resolve("costs.csv").toString());
		writer.writeEnergy(List.of(new EnergyRow("L1", new HourEnergy(7, 1, 2, 3, 4, 5, 4))), dir.resolve("energy.csv").toString());

		List<String> c = Files.readAllLines(dir.resolve("costs.csv"));
		assertThat(c.getFirst()).isEqualTo("mode;line;capital;staff;maintenance;insurance;energy;overhead;total;vehicleKm;"
				+ "vehicleHours;passengers;passengerKm;costPerPassenger;costPerPassengerKm;kWh;kWhPerPassengerKm;fareRevenue;unsourcedShare;fleet");
		assertThat(c.get(1)).isEqualTo("cablecar;L1;1;2;3;4;5;6;21;10;2;20;40;1.05;0.525;100;2.5;7;0.5;12.5");
		List<String> e = Files.readAllLines(dir.resolve("energy.csv"));
		assertThat(e.getFirst()).isEqualTo("line;hour;P_roll;P_grav;P_aux;P_el;regenerated;kWh");
		assertThat(e.get(1)).isEqualTo("L1;7;1;2;3;4;5;4");
	}
}
