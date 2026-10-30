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

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.costs.CostParameters.BusCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.Param;
import org.matsim.contrib.cablecar.costs.CostParameters.PriceLevel;
import org.matsim.contrib.cablecar.costs.CostParameters.Status;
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
	}

	@Test
	void theDefaultBusTypeIsAFallbackWhoseRateIsReported() {
		CostParameters costs = CostParametersReader.readDefaults();
		costs.busTypeOfVehicleType("Bus MAN NL323F");
		costs.busTypeOfVehicleType("unmapped");
		costs.busTypeOfVehicleType("unmapped");
		assertThat(costs.busTypeFallbackSummary()).contains("1 by lineType mapping").contains("2 by default");
	}
}
