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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.EnergyParameters;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.Mode;
import org.matsim.contrib.cablecar.costs.CostParameters.BusCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.Param;
import org.matsim.contrib.cablecar.costs.CostParameters.PriceLevel;
import org.matsim.contrib.cablecar.costs.CostParameters.Status;
import org.matsim.contrib.cablecar.io.CablecarFormatException;
import org.matsim.contrib.cablecar.supply.CablecarValidationException;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.testcases.MatsimTestUtils;

class CostParametersReaderTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private URL file(String name, String xml) throws IOException {
		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		Path path = dir.resolve(name);
		Files.writeString(path, xml);
		return path.toUri().toURL();
	}

	@Test
	void defaultsLoadAndEveryParameterHasProvenance() {
		CostParameters costs = CostParametersReader.readDefaults();

		assertThat(costs.currency()).isEqualTo("USD");
		assertThat(costs.priceYear()).isEqualTo(2025);
		assertThat(costs.finance().interestRate()).isEqualTo(0.017);
		assertThat(costs.finance().daysPerYear()).isEqualTo(365);
		assertThat(costs.cablecarPriceLevel()).isEqualTo(PriceLevel.US);

		for (String technology : List.of("MDG", "BDG", "TDG", "TDG_TRI")) {
			for (PriceLevel level : PriceLevel.values()) {
				CablecarCosts c = costs.cablecar(technology, level);
				assertThat(c.params().keySet()).containsAll(CostParameters.REQUIRED_CABLECAR);
				assertThat(c.params().values()).allSatisfy(CostParametersReaderTest::hasProvenance);
				assertThat(c.structuresShare().value() + c.electromechanicalShare().value() + c.vehiclesAndRopesShare().value())
						.isEqualTo(1.0);
			}
		}
		assertThat(costs.busTypeIds()).contains("diesel40ft_US", "battery40ft_US", "diesel12m_DE", "battery12m_DE");
		for (String id : costs.busTypeIds()) {
			BusCosts b = costs.busType(id);
			assertThat(b.params().keySet()).containsAll(CostParameters.REQUIRED_BUS);
			assertThat(b.params().values()).allSatisfy(CostParametersReaderTest::hasProvenance);
		}

		assertThat(costs.cablecar("MDG", PriceLevel.EU).capexPerKmAllIn().value()).isEqualTo(20e6);
		assertThat(costs.cablecar("MDG", PriceLevel.US).capexPerKmAllIn().value()).isEqualTo(50e6);
		assertThat(costs.cablecar("BDG", PriceLevel.EU).capexPerKmAllIn().status()).isEqualTo(Status.UNSOURCED);
		assertThat(costs.cablecar("TDG", PriceLevel.US).capexPerKmAllIn().status()).isEqualTo(Status.DERIVED);
		assertThat(costs.cablecar("MDG", PriceLevel.EU).electromechanicalLifetimeYears().status()).isEqualTo(Status.SOURCED);
		BusCosts diesel = costs.busType("diesel40ft_US");
		assertThat(diesel.purchasePrice().value()).isEqualTo(456000);
		assertThat(diesel.param("vehicleOperationsPerRevenueHour").value()).isEqualTo(62.6);
		assertThat(costs.busTypeOfVehicleType("Bus MAN NL323F").id()).isEqualTo("diesel40ft_US");
		assertThat(costs.busTypeOfVehicleType("a vehicle type nobody mapped").id()).isEqualTo("diesel40ft_US");

		// the German presets leave maintenance and operations labour to the scenario (design section 12.1)
		assertThat(costs.busType("diesel40ft_US").missingLabourParameters()).isEmpty();
		assertThat(costs.busType("battery40ft_US").missingLabourParameters()).isEmpty();
		for (String id : List.of("diesel12m_DE", "battery12m_DE")) {
			BusCosts b = costs.busType(id);
			assertThat(b.hasOperations()).isFalse();
			assertThat(b.hasMaintenance()).isFalse();
			assertThat(b.missingLabourParameters()).hasSize(2);
			assertThat(b.has(CostParameters.MAINTENANCE_PER_VEHICLE_YEAR)).isFalse();
			assertThat(b.has(CostParameters.MAINTENANCE_PER_VEHICLE_KM)).isFalse();
			assertThat(b.params().keySet()).containsAll(CostParameters.REQUIRED_BUS);
		}
		assertThat(costs.busType("diesel12m_DE").isDiesel()).isTrue();
	}

	@Test
	void typedAccessorsGiveTheEnergyInputsAndLifetimes() {
		CablecarCosts mdg = CostParametersReader.readDefaults().cablecar("MDG", PriceLevel.EU);
		assertThat(mdg.rollingResistanceBase().value()).isEqualTo(0.0096);
		assertThat(mdg.rollingResistancePerMps().value()).isEqualTo(0.0052);
		assertThat(mdg.driveEfficiency().value()).isEqualTo(0.90);
		assertThat(mdg.airDragShareOfRolling().value()).isEqualTo(0.04);
		assertThat(mdg.paxMassKg().value()).isEqualTo(80);
		assertThat(mdg.cabinMassKg().value()).isEqualTo(500);
		assertThat(mdg.ropeMassKgPerM().value()).isEqualTo(10);
		assertThat(mdg.stationAuxKw().value()).isEqualTo(15);
		assertThat(mdg.kwhPerCabinHour().value()).isEqualTo(7.0);
		assertThat(mdg.kwPerKmOfLine().value()).isEqualTo(150);
		assertThat(mdg.regenEfficiency().status()).isEqualTo(Status.UNSOURCED);
		assertThat(mdg.structuresLifetimeYears().value()).isEqualTo(50);
		assertThat(mdg.vehiclesAndRopesLifetimeYears().value()).isEqualTo(15);
		assertThat(mdg.components()).hasSize(3);
	}

	private static final Pattern ID_TOKEN = Pattern.compile("\\b[A-Z]\\d{1,2}[a-z]?\\b");

	private static List<String> idTokens(String source) {
		List<String> tokens = new java.util.ArrayList<>();
		Matcher m = ID_TOKEN.matcher(source);
		while (m.find()) {
			tokens.add(m.group());
		}
		return tokens;
	}

	/** The register-like tokens of a source (a letter and one or two digits, like C1 or A8a) that the register does not know. */
	private static List<String> unknownIds(String source, Set<String> known) {
		return idTokens(source).stream().filter(t -> !known.contains(t)).toList();
	}

	@Test
	void aSourceWithAnUnknownIdIsCaught() {
		Set<String> known = Set.of("A2", "C1");
		assertThat(unknownIds("A2 pdf p18 / printed p15, with C1", known)).isEmpty();
		assertThat(unknownIds("A2 and Z9", known)).containsExactly("Z9");
		assertThat(unknownIds("NTD RY2025 and B-14 are no ids", known)).isEmpty();
	}

	/** Every sourced or derived parameter names a register id of docs/costs.md; an unsourced one says so. */
	@Test
	void everySourceResolvesToAIdOfTheRegisterInTheDocs() throws IOException {
		Set<String> ids = new TreeSet<>();
		Matcher register = Pattern.compile("(?m)^\\| ([^|]+) \\| [^|]+ \\|").matcher(Files.readString(Path.of("docs/costs.md"))
				.substring(Files.readString(Path.of("docs/costs.md")).indexOf("## Source register")));
		while (register.find()) {
			Matcher id = Pattern.compile("\\b[A-Z]\\d+[a-z]?\\b").matcher(register.group(1));
			while (id.find()) {
				ids.add(id.group());
			}
		}
		assertThat(ids).contains("A2", "A3", "C1", "R1", "R2", "R3", "B25", "N1");
		CostParameters costs = CostParametersReader.readDefaults();
		List<Param> all = new java.util.ArrayList<>();
		for (PriceLevel level : PriceLevel.values()) {
			for (String t : List.of("MDG", "BDG", "TDG", "TDG_TRI")) {
				all.addAll(costs.cablecar(t, level).params().values());
			}
		}
		costs.busTypeIds().forEach(id -> all.addAll(costs.busType(id).params().values()));
		for (Param p : all) {
			if (p.status() == Status.UNSOURCED) {
				assertThat(p.source()).containsIgnoringCase("unsourced");
				continue;
			}
			assertThat(idTokens(p.source())).as("source '%s' names a register id", p.source()).isNotEmpty();
			assertThat(unknownIds(p.source(), ids)).as("source '%s' names only register ids", p.source()).isEmpty();
		}
		assertThat(costs.finance().source()).containsPattern("A3");
	}

	private static void hasProvenance(Param p) {
		assertThat(p.unit()).isNotBlank();
		assertThat(p.source()).isNotBlank();
		assertThat(p.status()).isNotNull();
		assertThat(p.value()).isFinite().isGreaterThanOrEqualTo(0);
	}

	@Test
	void aUserFileReplacesDefaultsKeyByKey() throws IOException {
		URL user = file("user-costs.xml", """
				<costParameters currency="USD" priceYear="2025">
					<finance interestRate="0.03" status="sourced" source="USDOT BCA guidance"/>
					<cablecar technology="MDG" priceLevel="US">
						<param name="capexPerKmAllIn" value="33000000" unit="USD/km" status="sourced" source="my own estimate"/>
					</cablecar>
					<busType id="diesel40ft_US">
						<param name="purchasePrice" value="500000" unit="USD" status="sourced" source="my tender"/>
					</busType>
					<lineType vehicleType="Bus Foo" busType="battery40ft_US"/>
					<scenario cablecarPriceLevel="EU"/>
				</costParameters>
				""");
		CostParameters defaults = CostParametersReader.readDefaults();
		CostParameters costs = CostParametersReader.read(user);

		Param capex = costs.cablecar("MDG", PriceLevel.US).capexPerKmAllIn();
		assertThat(capex).isEqualTo(new Param(33e6, "USD/km", Status.SOURCED, "my own estimate"));
		// the other keys of the same block, the other level and the other technologies keep the defaults
		assertThat(costs.cablecar("MDG", PriceLevel.US).param("staffCostPerHour"))
				.isEqualTo(defaults.cablecar("MDG", PriceLevel.US).param("staffCostPerHour"));
		assertThat(costs.cablecar("MDG", PriceLevel.EU).capexPerKmAllIn())
				.isEqualTo(defaults.cablecar("MDG", PriceLevel.EU).capexPerKmAllIn());
		assertThat(costs.cablecar("TDG", PriceLevel.US).capexPerKmAllIn())
				.isEqualTo(defaults.cablecar("TDG", PriceLevel.US).capexPerKmAllIn());
		assertThat(costs.busType("diesel40ft_US").purchasePrice().value()).isEqualTo(500000);
		assertThat(costs.busType("diesel40ft_US").param("spareRatio"))
				.isEqualTo(defaults.busType("diesel40ft_US").param("spareRatio"));
		assertThat(costs.busType("battery40ft_US").params()).isEqualTo(defaults.busType("battery40ft_US").params());
		// the finance rate is replaced, days per year is kept; the line types are merged by vehicle type
		assertThat(costs.finance().interestRate()).isEqualTo(0.03);
		assertThat(costs.finance().status()).isEqualTo(Status.SOURCED);
		assertThat(costs.finance().daysPerYear()).isEqualTo(365);
		assertThat(costs.busTypeOfVehicleType("Bus Foo").id()).isEqualTo("battery40ft_US");
		assertThat(costs.busTypeOfVehicleType("Bus MAN NL323F").id()).isEqualTo("diesel40ft_US");
		assertThat(costs.cablecarPriceLevel()).isEqualTo(PriceLevel.EU);
	}

	@Test
	void aMissingParameterOrUnknownStatusIsAProblem() throws IOException {
		URL user = file("bad-costs.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US">
						<param name="capexPerKmAllIn" value="33000000" unit="USD/km" status="guessed" source="a hunch"/>
						<param name="staffCostPerHour" value="abc" unit="USD/h" status="derived" source="x"/>
						<param name="insuranceShareOfCapexPerYear" value="0.001" unit="share per year" status="derived"/>
					<param name="staffCostPerHor" value="30" unit="USD/h" status="derived" source="typo"/>
					</cablecar>
					<cablecar technology="XYZ" priceLevel="EU">
						<param name="capexPerKmAllIn" value="1" unit="USD/km" status="derived" source="x"/>
					</cablecar>
					<busType id="my_bus">
						<param name="purchasePrice" value="1" unit="USD" status="derived" source="x"/>
					</busType>
					<lineType vehicleType="Bus Foo" busType="no_such_bus"/>
				</costParameters>
				""");

		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class,
				() -> CostParametersReader.read(user));
		assertThat(e).isNotNull();
		assertThat(e.problems()).extracting(ValidationProblem::code).containsOnly(Code.COSTS);
		List<String> messages = e.problems().stream().map(ValidationProblem::toString).toList();
		assertThat(messages).anyMatch(m -> m.contains("capexPerKmAllIn") && m.contains("status") && m.contains("guessed"));
		assertThat(messages).anyMatch(m -> m.contains("staffCostPerHour") && m.contains("abc"));
		assertThat(messages).anyMatch(m -> m.contains("insuranceShareOfCapexPerYear") && m.contains("source"));
		assertThat(messages).anyMatch(m -> m.contains("XYZ") && m.contains("missing") && m.contains("stationStaffOnDuty"));
		assertThat(messages).anyMatch(m -> m.contains("my_bus") && m.contains("missing") && m.contains("vehicleLifetimeYears"));
		assertThat(messages).anyMatch(m -> m.contains("no_such_bus"));
		assertThat(messages).anyMatch(m -> m.contains("staffCostPerHor") && m.contains("not a known parameter"));
	}

	@Test
	void aBusTypeWithBothMaintenanceSetsIsAProblem() throws IOException {
		URL user = file("both-sets.xml", """
				<costParameters currency="USD" priceYear="2025">
					<busType id="diesel40ft_US">
						<param name="maintenancePerVehicleYear" value="9000" unit="USD/vehicle and year" status="derived" source="x"/>
						<param name="maintenancePerVehicleKm" value="0.5" unit="USD/vehicle-km" status="derived" source="x"/>
					</busType>
				</costParameters>
				""");
		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class, () -> CostParametersReader.read(user));
		assertThat(e).isNotNull();
		assertThat(e.problems()).extracting(ValidationProblem::code).containsOnly(Code.COSTS);
		assertThat(e.problems()).anyMatch(pr -> pr.location().contains("diesel40ft_US") && pr.message().contains("both maintenance sets"));
	}

	@Test
	void sharesThatDoNotAddUpAPriceBaseMismatchAndALifetimeAreProblems() throws IOException {
		URL user = file("odd-costs.xml", """
				<costParameters currency="EUR" priceYear="2016">
					<cablecar technology="TDG" priceLevel="EU">
						<param name="structuresShare" value="0.7" unit="share" status="unsourced" source="unsourced test"/>
						<param name="electromechanicalLifetimeYears" value="0" unit="years" status="unsourced" source="unsourced test"/>
					</cablecar>
				</costParameters>
				""");
		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class, () -> CostParametersReader.read(user));
		assertThat(e).isNotNull();
		assertThat(e.problems()).extracting(ValidationProblem::code).containsOnly(Code.COSTS);
		List<String> messages = e.problems().stream().map(ValidationProblem::toString).toList();
		assertThat(messages).anyMatch(m -> m.contains("TDG/EU") && m.contains("add up to 1"));
		assertThat(messages).anyMatch(m -> m.contains("electromechanicalLifetimeYears") && m.contains("lifetime must be positive"));
		assertThat(messages).anyMatch(m -> m.contains("currency EUR"));
		assertThat(messages).anyMatch(m -> m.contains("priceYear 2016"));
	}

	/** The cabin parameters of the spec table, the same at both price levels. */
	@Test
	void theCabinParametersHaveTheSpecValues() {
		CostParameters costs = CostParametersReader.readDefaults();
		for (PriceLevel level : PriceLevel.values()) {
			List<CablecarCosts> blocks = List.of(costs.cablecar("MDG", level), costs.cablecar("BDG", level),
					costs.cablecar("TDG", level), costs.cablecar("TDG_TRI", level));
			assertThat(blocks).extracting(c -> c.cabinPrice().value()).containsExactly(47_545.0, 183_359.0, 319_173.0, 319_173.0);
			assertThat(blocks).extracting(c -> c.cabinPrice().status())
					.containsExactly(Status.DERIVED, Status.UNSOURCED, Status.DERIVED, Status.DERIVED);
			assertThat(blocks).extracting(c -> c.referenceCabinsPerKm().value()).containsExactly(28.8, 22.4, 16.0, 16.0);
			assertThat(blocks).extracting(c -> c.referenceCabinsPerKm().status())
					.containsExactly(Status.DERIVED, Status.UNSOURCED, Status.DERIVED, Status.DERIVED);
			for (CablecarCosts c : blocks) {
				assertThat(c.cabinSpareRatio().value()).isEqualTo(0.06);
				assertThat(c.cabinSpareRatio().status()).isEqualTo(Status.DERIVED);
				assertThat(c.cabinLifetimeYears().value()).isEqualTo(25.0);
				assertThat(c.cabinLifetimeYears().status()).isEqualTo(Status.SOURCED);
				assertThat(c.cabinMaintenanceShareOfPricePerYear().value()).isEqualTo(0.035);
				assertThat(c.cabinMaintenanceShareOfPricePerYear().status()).isEqualTo(Status.SOURCED);
				// the units of the spec table
				assertThat(c.cabinPrice().unit()).isEqualTo("USD per cabin");
				assertThat(c.referenceCabinsPerKm().unit()).isEqualTo("installed cabins per km of line");
				assertThat(c.cabinSpareRatio().unit()).isEqualTo("share of the cabins in service");
				assertThat(c.cabinLifetimeYears().unit()).isEqualTo("years");
				assertThat(c.cabinMaintenanceShareOfPricePerYear().unit()).isEqualTo("share of the cabin price per year");
			}
		}
	}

	/** The cost parameters every cablecar block gives, for a technology that a user adds. */
	private static final String COSTS_OF_A_TECHNOLOGY = """
			<param name="capexPerKmAllIn" value="40000000" unit="USD/km" status="derived" source="test"/>
			<param name="structuresShare" value="0.6" unit="share" status="unsourced" source="unsourced test"/>
			<param name="structuresLifetimeYears" value="50" unit="years" status="derived" source="test"/>
			<param name="electromechanicalShare" value="0.25" unit="share" status="unsourced" source="unsourced test"/>
			<param name="electromechanicalLifetimeYears" value="25" unit="years" status="derived" source="test"/>
			<param name="vehiclesAndRopesShare" value="0.15" unit="share" status="unsourced" source="unsourced test"/>
			<param name="vehiclesAndRopesLifetimeYears" value="15" unit="years" status="derived" source="test"/>
			<param name="stationStaffOnDuty" value="2" unit="persons per station and operating hour" status="derived" source="test"/>
			<param name="staffCostPerHour" value="33.3" unit="USD/h" status="derived" source="test"/>
			<param name="maintenanceShareOfCapexPerYear" value="0.012" unit="share per year" status="derived" source="test"/>
			<param name="insuranceShareOfCapexPerYear" value="0.002" unit="share per year" status="derived" source="test"/>
			<param name="overheadShareOfDirectCosts" value="0.1" unit="share of direct costs" status="derived" source="test"/>
			<param name="electricityPricePerKWh" value="0.13" unit="USD/kWh" status="derived" source="test"/>
			<param name="cabinPrice" value="47545" unit="USD per cabin" status="derived" source="test"/>
			<param name="referenceCabinsPerKm" value="28.8" unit="installed cabins per km of line" status="derived" source="test"/>
			<param name="cabinSpareRatio" value="0.06" unit="share of the cabins in service" status="derived" source="test"/>
			<param name="cabinLifetimeYears" value="25" unit="years" status="derived" source="test"/>
			<param name="cabinMaintenanceShareOfPricePerYear" value="0.035" unit="share of the cabin price per year" status="derived" source="test"/>
			""";

	/** The inputs of the physics energy model, for a technology that a user adds. */
	private static final String PHYSICS_INPUTS = """
			<param name="rollingResistanceBase" value="0.0096" unit="1" status="sourced" source="test"/>
			<param name="rollingResistancePerMps" value="0.0052" unit="s/m" status="sourced" source="test"/>
			<param name="driveEfficiency" value="0.9" unit="1" status="sourced" source="test"/>
			<param name="airDragShareOfRolling" value="0.04" unit="share" status="sourced" source="test"/>
			<param name="paxMassKg" value="80" unit="kg" status="sourced" source="test"/>
			<param name="cabinMassKg" value="800" unit="kg" status="derived" source="test"/>
			<param name="ropeMassKgPerM" value="9" unit="kg/m" status="derived" source="test"/>
			<param name="stationAuxKw" value="20" unit="kW per station" status="derived" source="test"/>
			<param name="calibrationFactor" value="1.0" unit="1" status="derived" source="test"/>
			""";

	private static final String KWH_PER_CABIN_HOUR = """
			<param name="kwhPerCabinHour" value="9.0" unit="kWh per cabin-hour" status="derived" source="test"/>
			""";

	/** A cost file that adds the technology at the US price level, the scenario's. */
	private URL userTechnology(String name, String technology, String attributes, String params) throws IOException {
		return file(name, "<costParameters currency=\"USD\" priceYear=\"2025\">\n<cablecar technology=\"" + technology
				+ "\" priceLevel=\"US\" " + attributes + ">\n" + params + "</cablecar>\n</costParameters>\n");
	}

	private List<String> problems(URL user) {
		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class, () -> CostParametersReader.read(user));
		assertThat(e).as("a COSTS problem").isNotNull();
		assertThat(e.problems()).extracting(ValidationProblem::code).containsOnly(Code.COSTS);
		return e.problems().stream().map(ValidationProblem::toString).toList();
	}

	/**
	 * I3: a technology that a user adds must give every parameter its costs and its energy mode need, and the reader checks
	 * this when the run starts, before the first iteration. The physics mode needs the physics inputs, perCabinHour
	 * kwhPerCabinHour, kwPerKm kwPerKmOfLine, regeneration regenEfficiency.
	 */
	@Test
	void aUserTechnologyMustBeCompleteForItsEnergyMode() throws IOException {
		CostParameters physics = CostParametersReader.read(userTechnology("x.xml", "X", "", COSTS_OF_A_TECHNOLOGY + PHYSICS_INPUTS));
		assertThat(physics.cablecar("X", PriceLevel.US).energyMode()).isEqualTo(Mode.PHYSICS);
		CostParameters perCabinHour = CostParametersReader.read(userTechnology("y.xml", "Y", "energyMode=\"perCabinHour\"",
				COSTS_OF_A_TECHNOLOGY + KWH_PER_CABIN_HOUR));
		assertThat(perCabinHour.cablecar("Y", PriceLevel.US).has(CostParameters.CABIN_MASS_KG)).isFalse();

		// the 18 cost parameters alone: every physics input is missing, and named
		List<String> noInputs = problems(userTechnology("x-costs-only.xml", "X", "", COSTS_OF_A_TECHNOLOGY));
		assertThat(noInputs).hasSize(9).allMatch(m -> m.contains("cablecar X/US") && m.contains("missing parameter"));
		for (String name : List.of("rollingResistanceBase", "rollingResistancePerMps", "driveEfficiency", "airDragShareOfRolling",
				"paxMassKg", "cabinMassKg", "ropeMassKgPerM", "stationAuxKw", "calibrationFactor")) {
			assertThat(noInputs).anyMatch(m -> m.contains("'" + name + "'") && m.contains("energyMode physics"));
		}
		// kwPerKm needs its rate, not the physics inputs; regeneration needs its efficiency
		assertThat(problems(userTechnology("y-km.xml", "Y", "energyMode=\"kwPerKm\"", COSTS_OF_A_TECHNOLOGY + KWH_PER_CABIN_HOUR)))
				.singleElement().satisfies(m -> assertThat(m).contains("'kwPerKmOfLine'").contains("energyMode kwPerKm"));
		assertThat(problems(userTechnology("x-regen.xml", "X", "regeneration=\"true\"", COSTS_OF_A_TECHNOLOGY + PHYSICS_INPUTS)))
				.singleElement().satisfies(m -> assertThat(m).contains("'regenEfficiency'").contains("regeneration"));
		// review focus 1: each missing cabin parameter is named like any other cost parameter
		for (String name : List.of("cabinPrice", "referenceCabinsPerKm", "cabinSpareRatio", "cabinLifetimeYears",
				"cabinMaintenanceShareOfPricePerYear")) {
			assertThat(problems(userTechnology("y-" + name + ".xml", "Y", "energyMode=\"perCabinHour\"",
					COSTS_OF_A_TECHNOLOGY.replaceAll("(?m)^.*\"" + name + "\".*\\R", "") + KWH_PER_CABIN_HOUR)))
					.singleElement().satisfies(m -> assertThat(m).contains("missing parameter '" + name + "'"));
		}
		// a missing cost parameter is named as before
		assertThat(problems(userTechnology("y-staff.xml", "Y", "energyMode=\"perCabinHour\"",
				COSTS_OF_A_TECHNOLOGY.replaceAll("(?m)^.*staffCostPerHour.*\\R", "") + KWH_PER_CABIN_HOUR)))
				.singleElement().satisfies(m -> assertThat(m).contains("missing parameter 'staffCostPerHour'"));
	}

	/** I3: a complete user technology in the perCabinHour mode costs a line, although it has no physics inputs. */
	@Test
	void aCompleteUserTechnologyCostsALine() throws IOException {
		CostParameters costs = CostParametersReader.read(userTechnology("y-line.xml", "Y", "energyMode=\"perCabinHour\"",
				COSTS_OF_A_TECHNOLOGY + KWH_PER_CABIN_HOUR));
		CostModel.CablecarInputs line = new CostModel.CablecarInputs("L", "Y", 2000, 2, 8 * 3600, 10 * 3600, 6.0, 400, 20,
				List.of(), java.util.Map.of());

		CostModel.LineCosts c = new CostModel(costs).cablecar(line, 0).costs();

		// 9 kWh per cabin-hour: 400 / 20 = 20 cabins for 2 hours
		assertThat(c.kWh()).isCloseTo(9.0 * 20 * 2, within(1e-9));
		// the energy rests on the price and the rate, both derived: only the capital (the unsourced split) is unsourced
		assertThat(c.unsourcedShare()).isEqualTo(c.capital() / c.total());
	}

	/** I4: energyMode and regeneration are optional attributes of a cablecar block; the defaults are physics, off. */
	@Test
	void theEnergyModeAndTheRegenerationAreSetPerBlock() throws IOException {
		CostParameters defaults = CostParametersReader.readDefaults();
		assertThat(defaults.cablecarBlocks()).isNotEmpty().allSatisfy(c -> {
			assertThat(c.energyMode()).isEqualTo(Mode.PHYSICS);
			assertThat(c.regeneration()).isFalse();
		});

		CostParameters costs = CostParametersReader.read(file("modes.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" energyMode="perCabinHour"/>
					<cablecar technology="BDG" priceLevel="US" energyMode="kwPerKm"/>
					<cablecar technology="TDG" priceLevel="US" regeneration="true"/>
				</costParameters>
				"""));

		assertThat(costs.cablecar("MDG", PriceLevel.US).energyMode()).isEqualTo(Mode.PER_CABIN_HOUR);
		assertThat(costs.cablecar("BDG", PriceLevel.US).energyMode()).isEqualTo(Mode.KW_PER_KM);
		assertThat(costs.cablecar("TDG", PriceLevel.US).energyMode()).isEqualTo(Mode.PHYSICS);
		assertThat(costs.cablecar("TDG", PriceLevel.US).regeneration()).isTrue();
		assertThat(costs.cablecar("MDG", PriceLevel.US).regeneration()).isFalse();
		// a block without the attributes, and the other price level, keep the defaults; the parameters stay as they were
		assertThat(costs.cablecar("MDG", PriceLevel.EU).energyMode()).isEqualTo(Mode.PHYSICS);
		assertThat(costs.cablecar("TDG_TRI", PriceLevel.US).regeneration()).isFalse();
		assertThat(costs.cablecar("MDG", PriceLevel.US).params()).isEqualTo(defaults.cablecar("MDG", PriceLevel.US).params());
		// the energy model takes them over
		assertThat(EnergyParameters.of(costs, "MDG").mode()).isEqualTo(Mode.PER_CABIN_HOUR);
		assertThat(EnergyParameters.of(costs, "TDG").regenEnabled()).isTrue();
		assertThat(EnergyParameters.of(defaults, "TDG").regenEnabled()).isFalse();
	}

	@Test
	void anUnknownEnergyModeOrRegenerationValueIsAProblem() throws IOException {
		URL user = file("bad-modes.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" energyMode="fast"/>
					<cablecar technology="BDG" priceLevel="US" regeneration="yes"/>
					<cablecar technology="TDG" priceLevel="US" energymode="kwPerKm"/>
					<cablecar technology="TDG_TRI" priceLevel="US" energyMode="kwPerKm" regeneration="true"/>
				</costParameters>
				""");

		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class, () -> CostParametersReader.read(user));

		assertThat(e).isNotNull();
		assertThat(e.problems()).extracting(ValidationProblem::code).containsOnly(Code.COSTS);
		List<String> messages = e.problems().stream().map(ValidationProblem::toString).toList();
		assertThat(messages).anyMatch(m -> m.contains("MDG/US") && m.contains("energyMode 'fast'") && m.contains("perCabinHour"));
		assertThat(messages).anyMatch(m -> m.contains("BDG/US") && m.contains("regeneration 'yes'"));
		assertThat(messages).anyMatch(m -> m.contains("TDG/US") && m.contains("unknown attribute 'energymode'"));
		assertThat(messages).anyMatch(m -> m.contains("TDG_TRI/US") && m.contains("regeneration") && m.contains("physics"));
	}

	@Test
	void theDefaultBusTypeIsAFallbackWhoseRateIsReported() {
		CostParameters costs = CostParametersReader.readDefaults();
		costs.busTypeOfVehicleType("Bus MAN NL323F");
		costs.busTypeOfVehicleType("unmapped");
		costs.busTypeOfVehicleType("unmapped");
		assertThat(costs.busTypeFallbackSummary()).contains("1 by lineType mapping").contains("2 by default");
	}

	/** The primary path: a mapped vehicle type gets its own bus type, not the default, and counts as a lookup by mapping. */
	@Test
	void aMappedVehicleTypeGivesItsBusTypeAndCountsAsMapped() throws IOException {
		CostParameters costs = CostParametersReader.read(file("mapped.xml", """
				<costParameters currency="USD" priceYear="2025">
					<lineType vehicleType="Bus E" busType="battery40ft_US"/>
				</costParameters>
				"""));

		assertThat(costs.busTypeOfVehicleType("Bus E").id()).isEqualTo("battery40ft_US");
		assertThat(costs.busTypeFallbackSummary()).isEqualTo("bus type lookups: 1 by lineType mapping, 0 by default");
	}

	/** C3 item 12: every element of the cost file rejects an attribute it does not take, and all problems come together. */
	@Test
	void everyElementRejectsUnknownAttributes() throws IOException {
		URL user = file("unknown-attributes.xml", """
				<costParameters currency="USD" priceYear="2025" colour="red">
					<finance interestRate="0.02" status="derived" source="s" daysPerYear="365" rate="1"/>
					<busType id="diesel40ft_US" size="40">
						<param name="spareRatio" value="0.2" unit="share" status="derived" source="s" note="x"/>
					</busType>
					<lineType vehicleType="Bus E" busType="battery40ft_US" extra="1"/>
					<scenario cablecarPriceLevel="US" priceLevl="EU"/>
				</costParameters>
				""");

		List<String> messages = problems(user);

		assertThat(messages).anyMatch(m -> m.contains("costs file unknown-attributes.xml") && m.contains("unknown attribute 'colour'"));
		assertThat(messages).anyMatch(m -> m.contains("finance") && m.contains("unknown attribute 'rate'"));
		assertThat(messages).anyMatch(m -> m.contains("busType diesel40ft_US") && m.contains("unknown attribute 'size'"));
		assertThat(messages).anyMatch(m -> m.contains("param spareRatio") && m.contains("unknown attribute 'note'"));
		assertThat(messages).anyMatch(m -> m.contains("lineType Bus E") && m.contains("unknown attribute 'extra'"));
		assertThat(messages).anyMatch(m -> m.contains("scenario") && m.contains("unknown attribute 'priceLevl'"));
	}

	/** C3 item 13: the defaults are as before, a scenario element names others, the writer keeps them. */
	@Test
	void theScenarioNamesTheDefaultTechnologyAndBusType() throws IOException {
		CostParameters defaults = CostParametersReader.readDefaults();
		assertThat(defaults.defaultTechnology()).isEqualTo("MDG");
		assertThat(defaults.defaultBusType()).isEqualTo("diesel40ft_US");

		CostParameters costs = CostParametersReader.read(file("defaults-named.xml", """
				<costParameters currency="USD" priceYear="2025">
					<scenario cablecarPriceLevel="US" defaultTechnology="TDG" defaultBusType="battery40ft_US"/>
				</costParameters>
				"""));
		assertThat(costs.defaultTechnology()).isEqualTo("TDG");
		assertThat(costs.defaultBusType()).isEqualTo("battery40ft_US");
		assertThat(costs.busTypeOfVehicleType("unmapped").id()).isEqualTo("battery40ft_US");

		Path written = Path.of(utils.getOutputDirectory()).resolve("effective-defaults.xml");
		CostParametersWriter.write(costs, written.toString());
		assertThat(Files.readString(written)).contains("defaultTechnology=\"TDG\"").contains("defaultBusType=\"battery40ft_US\"");
		CostParameters back = CostParametersReader.read(written.toUri().toURL());
		assertThat(back.defaultTechnology()).isEqualTo("TDG");
		assertThat(back.defaultBusType()).isEqualTo("battery40ft_US");
	}

	@Test
	void anUnknownDefaultTechnologyOrBusTypeIsAProblem() throws IOException {
		List<String> messages = problems(file("bad-defaults.xml", """
				<costParameters currency="USD" priceYear="2025">
					<scenario cablecarPriceLevel="US" defaultTechnology="XYZ" defaultBusType="hovercraft"/>
				</costParameters>
				"""));

		assertThat(messages).anyMatch(m -> m.contains("scenario") && m.contains("defaultTechnology 'XYZ'"));
		assertThat(messages).anyMatch(m -> m.contains("scenario") && m.contains("defaultBusType 'hovercraft'"));
	}

	@Test
	void aDefaultTechnologyMustExistAtTheScenarioPriceLevel() throws IOException {
		// the defaults have MDG at EU and US; a new technology only at EU is no default for a US scenario
		List<String> messages = problems(file("other-level.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="EUONLY" priceLevel="EU"/>
					<scenario cablecarPriceLevel="US" defaultTechnology="EUONLY"/>
				</costParameters>
				"""));

		assertThat(messages).anyMatch(m -> m.contains("scenario") && m.contains("defaultTechnology 'EUONLY'") && m.contains("US"));
	}

	@Test
	void aSchemaHeaderOnTheRootIsNotAnUnknownAttribute() throws IOException {
		CostParameters costs = CostParametersReader.read(file("schema-header.xml", """
				<costParameters xmlns="urn:cablecar" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
						xsi:schemaLocation="urn:cablecar costs.xsd" currency="USD" priceYear="2025"/>
				"""));

		assertThat(costs.currency()).isEqualTo("USD");
	}

	@Test
	void aCablecarAndItsParamRejectUnknownAttributes() throws IOException {
		List<String> messages = problems(file("cablecar-unknown.xml", """
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" colour="red">
						<param name="stationAuxKw" value="1" unit="kW" status="derived" source="s" note="x"/>
					</cablecar>
				</costParameters>
				"""));

		assertThat(messages).anyMatch(m -> m.contains("MDG/US") && m.contains("unknown attribute 'colour'"));
		assertThat(messages).anyMatch(m -> m.contains("param stationAuxKw") && m.contains("unknown attribute 'note'"));
	}

	@Test
	void aUserFileThatSetsOneDefaultKeepsTheOther() throws IOException {
		CostParameters onlyBus = CostParametersReader.read(file("only-bus.xml", """
				<costParameters currency="USD" priceYear="2025">
					<scenario cablecarPriceLevel="US" defaultBusType="battery40ft_US"/>
				</costParameters>
				"""));
		CostParameters onlyTechnology = CostParametersReader.read(file("only-technology.xml", """
				<costParameters currency="USD" priceYear="2025">
					<scenario cablecarPriceLevel="US" defaultTechnology="TDG"/>
				</costParameters>
				"""));

		assertThat(onlyBus.defaultTechnology()).isEqualTo("MDG");
		assertThat(onlyBus.defaultBusType()).isEqualTo("battery40ft_US");
		assertThat(onlyTechnology.defaultTechnology()).isEqualTo("TDG");
		assertThat(onlyTechnology.defaultBusType()).isEqualTo("diesel40ft_US");
	}

	/** The DOCTYPE of a version 1 cost parameter file. */
	private static final String DOCTYPE = "<!DOCTYPE costParameters SYSTEM \"cablecar_costs_v1.dtd\">";

	@Test
	void theDefaultsAndTheWrittenFileDeclareTheDtd() throws Exception {
		try (var in = CostParametersReader.class.getResourceAsStream(CostParametersReader.DEFAULTS_RESOURCE)) {
			assertThat(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines().toList().get(1)).isEqualTo(DOCTYPE);
		}
		Path written = Path.of(utils.getOutputDirectory()).resolve("doctype.xml");
		CostParametersWriter.write(CostParametersReader.readDefaults(), written.toString());
		assertThat(Files.readAllLines(written).get(1)).isEqualTo(DOCTYPE);
	}

	@Test
	void aFileWithTheDoctypeStillCollectsItsProblems() throws IOException {
		List<String> messages = problems(file("doctype-problems.xml", """
				<?xml version="1.0" encoding="UTF-8"?>
				%s
				<costParameters currency="USD" priceYear="2025">
					<finance interestRate="2" status="derived" source="s"/>
					<cablecar technology="MDG" priceLevel="US">
						<param name="stationAuxKw" value="-1" unit="kW" status="maybe" source="s"/>
					</cablecar>
				</costParameters>
				""".formatted(DOCTYPE)));

		assertThat(messages).anyMatch(m -> m.contains("interestRate must be in [0, 1)"));
		assertThat(messages).anyMatch(m -> m.contains("status 'maybe'"));
		assertThat(messages).anyMatch(m -> m.contains("must not be negative"));
	}

	@Test
	void theDtdRejectsAnUnknownAttributeOfAFileWithTheDoctype() throws IOException {
		URL url = file("doctype-unknown.xml", """
				<?xml version="1.0" encoding="UTF-8"?>
				%s
				<costParameters currency="USD" priceYear="2025">
					<cablecar technology="MDG" priceLevel="US" colour="red"/>
				</costParameters>
				""".formatted(DOCTYPE));

		assertThatThrownBy(() -> CostParametersReader.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("doctype-unknown.xml").hasMessageContaining("line 4").hasMessageContaining("colour");
	}

	@Test
	void anotherVersionOfTheFormatFails() throws IOException {
		URL url = file("doctype-v2.xml", """
				<?xml version="1.0" encoding="UTF-8"?>
				<!DOCTYPE costParameters SYSTEM "cablecar_costs_v2.dtd">
				<costParameters currency="USD" priceYear="2025"/>
				""");

		assertThatThrownBy(() -> CostParametersReader.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("cablecar_costs_v2.dtd").hasMessageContaining("cablecar_costs_v1.dtd");
	}
}
