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
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;

import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.EnergyInputs;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.EnergyParameters;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.HourEnergy;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.Mode;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.SectionHourLoad;

class CablecarEnergyModelTest {

	/** Plain parameters: no calibration, no auxiliaries, a perfect drive, so that the formula is visible. */
	private static EnergyParameters plain(boolean regen) {
		return new EnergyParameters(Mode.PHYSICS, 0.0096, 0.0052, 1.0, 0.04, 80, 500, 10.0, 0, 1.0, regen, 0.8, 7.0, 150);
	}

	@Test
	void rollingPowerFollowsTheFormula() {
		// mu = 0.0096 + 0.0052 * 5 = 0.0356; m = 10 kg/m * 2 * 1000 m + 10 cabins * 500 kg = 25,000 kg
		// P = 0.0356 * 9.81 * 25,000 * 5 * 1.04 W = 45,400.68 W
		EnergyInputs inputs = new EnergyInputs(1000, 2, 10, 5.0, List.of(), Map.of(), 8, 8);

		HourEnergy h = CablecarEnergyModel.perHour(inputs, plain(false)).get(0);

		assertThat(h.hour()).isEqualTo(8);
		assertThat(h.pRollKw()).isCloseTo(45.40068, within(1e-6));
		assertThat(h.pGravKw()).isZero();
		assertThat(h.pElKw()).isCloseTo(45.40068, within(1e-6));
		assertThat(h.kWh()).isCloseTo(45.40068, within(1e-6));
	}

	@Test
	void gravityUsesNetUpwardFlows() {
		SectionHourLoad up = new SectionHourLoad("s", 8, 100, 0, 1000);
		EnergyInputs inputs = new EnergyInputs(1000, 2, 10, 5.0, List.of(up), Map.of("s", 100.0), 8, 8);

		HourEnergy h = CablecarEnergyModel.perHour(inputs, plain(false)).get(0);

		// 80 kg * 9.81 * 100 m * 100 persons / 3600 s = 2,180 W
		assertThat(h.pGravKw()).isCloseTo(2.18, within(0.005));

		// the factor scales the rolling term only: with an efficiency of 0.9 the same persons, going up instead of half each way, cost 2.18 / 0.9 = 2.42 kW more
		EnergyParameters withDrive = new EnergyParameters(Mode.PHYSICS, 0.0096, 0.0052, 0.9, 0.04, 80, 500, 10.0, 0, 1.0, false, 0.8, 7.0, 150);
		double empty = CablecarEnergyModel.perHour(withLoads(inputs, new SectionHourLoad("s", 8, 50, 50, 1000)), withDrive).get(0).pElKw();
		assertThat(CablecarEnergyModel.perHour(inputs, withDrive).get(0).pElKw() - empty).isCloseTo(2.42, within(0.005));

		// the same persons going down give the same power with the opposite sign; equal flows cancel
		SectionHourLoad down = new SectionHourLoad("s", 8, 0, 100, 1000);
		SectionHourLoad both = new SectionHourLoad("s", 8, 100, 100, 1000);
		assertThat(CablecarEnergyModel.perHour(withLoads(inputs, down), plain(false)).get(0).pGravKw()).isCloseTo(-2.18, within(0.005));
		assertThat(CablecarEnergyModel.perHour(withLoads(inputs, both), plain(false)).get(0).pGravKw()).isZero();
	}

	@Test
	void regenerationOnlyWhenSwitchedOn() {
		// 1,000 persons an hour going down 300 m outweigh the rolling power: P_grav = -80 * 9.81 * 300 * 1000 / 3600 W = -65.4 kW
		SectionHourLoad down = new SectionHourLoad("s", 8, 0, 1000, 1000);
		EnergyInputs inputs = new EnergyInputs(1000, 2, 10, 5.0, List.of(down), Map.of("s", 300.0), 8, 8);

		HourEnergy off = CablecarEnergyModel.perHour(inputs, plain(false)).get(0);
		HourEnergy on = CablecarEnergyModel.perHour(inputs, plain(true)).get(0);

		double mechanical = on.pRollKw() + on.pGravKw();
		assertThat(mechanical).isNegative();
		assertThat(off.regeneratedKw()).isZero();
		assertThat(off.pElKw()).isZero();
		assertThat(on.regeneratedKw()).isCloseTo(0.8 * -mechanical, within(1e-9));
		assertThat(on.pElKw()).isCloseTo(-0.8 * -mechanical, within(1e-9));
		assertThat(on.kWh()).isEqualTo(on.pElKw());
	}

	/** The inputs of the Bonn line (Appendix A): 3.8 km, 5 stations, 95 cabins, 6 m/s, 17 h, 1.6 persons per cabin. */
	private static EnergyInputs bonn() {
		// persons on the line = flow / 3600 * length / speed = 1.6 * 95 = 152, so a flow of 864 a hour in both directions
		return new EnergyInputs(3800, 5, 95, 6.0, loads(3800, 6.0, 152, 6, 22), Map.of(), 6, 22);
	}

	/** The inputs of the Wuppertal line: 2.75 km, 3 stations, 44 cabins, 165 m, 7.5 m/s, 16 h, 8 persons per cabin. */
	private static EnergyInputs wuppertal() {
		return new EnergyInputs(2750, 3, 44, 7.5, loads(2750, 7.5, 352, 6, 21), Map.of("line", 165.0), 6, 21);
	}

	/** One section of the whole line, with as many persons going up as down, and the given persons on the line. */
	private static List<SectionHourLoad> loads(double lengthM, double speed, double personsOnLine, int first, int last) {
		double flow = personsOnLine * 3600 * speed / lengthM;
		return java.util.stream.IntStream.rangeClosed(first, last).mapToObj(h -> new SectionHourLoad("line", h, flow / 2, flow / 2, lengthM)).toList();
	}

	private static double average(EnergyInputs inputs, EnergyParameters parameters) {
		return CablecarEnergyModel.perHour(inputs, parameters).stream().mapToDouble(HourEnergy::pElKw).average().orElseThrow();
	}

	/** The factor of the rolling term: (anchor power x efficiency - auxiliaries - gravity) / rolling power, the anchor having no net gravity. */
	private static double factor(double anchorKw, EnergyInputs inputs, EnergyParameters p) {
		HourEnergy h = CablecarEnergyModel.perHour(inputs, p.withCalibrationFactor(1.0)).get(0);
		return (anchorKw * p.driveEfficiency() - h.pAuxKw() - h.pGravKw()) / h.pRollKw();
	}

	@Test
	void calibrationFactorsReproduceTheAnchors() {
		CostParameters costs = CostParametersReader.readDefaults();
		double mdg = factor(725, bonn(), EnergyParameters.of(costs, "MDG"));
		double tdg = factor(377, wuppertal(), EnergyParameters.of(costs, "TDG"));

		// the factors in the defaults are the ones the anchor inputs give
		assertThat(costs.cablecar("MDG").calibrationFactor().value()).isCloseTo(mdg, within(1e-4));
		assertThat(costs.cablecar("TDG").calibrationFactor().value()).isCloseTo(tdg, within(1e-4));
		// BDG and TDG_TRI take the TDG factor, at both price levels
		for (CostParameters.PriceLevel level : CostParameters.PriceLevel.values()) {
			assertThat(costs.cablecar("BDG", level).calibrationFactor().value()).isEqualTo(costs.cablecar("TDG", level).calibrationFactor().value());
			assertThat(costs.cablecar("TDG_TRI", level).calibrationFactor().value()).isEqualTo(costs.cablecar("TDG", level).calibrationFactor().value());
			assertThat(costs.cablecar("TDG", level).calibrationFactor().status()).isEqualTo(CostParameters.Status.DERIVED);
		}

		// and the model with the defaults gives the anchors
		assertThat(average(bonn(), EnergyParameters.of(costs, "MDG"))).isCloseTo(725, within(0.5));
		assertThat(average(wuppertal(), EnergyParameters.of(costs, "TDG"))).isCloseTo(377, within(0.5));
	}

	@Test
	void theEmpiricalModesUseTheirRates() {
		EnergyInputs inputs = new EnergyInputs(2000, 3, 20, 6.0, List.of(), Map.of(), 7, 9);
		EnergyParameters p = plain(false);

		List<HourEnergy> perCabin = CablecarEnergyModel.perHour(inputs, p.withMode(Mode.PER_CABIN_HOUR));
		List<HourEnergy> perKm = CablecarEnergyModel.perHour(inputs, p.withMode(Mode.KW_PER_KM));

		assertThat(perCabin).hasSize(3);
		assertThat(perCabin).allSatisfy(h -> assertThat(h.kWh()).isCloseTo(7.0 * 20, within(1e-9)));
		assertThat(perKm).allSatisfy(h -> assertThat(h.kWh()).isCloseTo(150 * 2.0, within(1e-9)));
		assertThat(perKm.get(0).hour()).isEqualTo(7);
		assertThat(perKm.get(2).hour()).isEqualTo(9);
	}

	@Test
	void inputsAreChecked() {
		assertThatThrownBy(() -> new EnergyInputs(1000, 2, 10, 0.0, List.of(), Map.of(), 8, 8)).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("rope speed");
		assertThatThrownBy(() -> new EnergyInputs(1000, 2, 10, 5.0, List.of(), Map.of(), 9, 8)).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("first hour");
	}

	@Test
	void loadsOutsideTheHoursAreIgnoredAndSectionsWithoutHeightAreFlat() {
		SectionHourLoad outside = new SectionHourLoad("s", 3, 500, 0, 1000);
		SectionHourLoad noHeight = new SectionHourLoad("other", 8, 500, 0, 1000);
		EnergyInputs inputs = new EnergyInputs(1000, 2, 10, 5.0, List.of(outside, noHeight), Map.of("s", 100.0), 8, 8);
		List<String> warnings = new ArrayList<>();

		List<HourEnergy> hours = withWarnings(warnings, () -> CablecarEnergyModel.perHour(inputs, plain(false)));

		assertThat(hours).singleElement().satisfies(h -> assertThat(h.pGravKw()).isZero());
		assertThat(warnings).hasSize(2);
		assertThat(warnings).anySatisfy(w -> assertThat(w).contains("no height difference").contains("other"));
		assertThat(warnings).anySatisfy(w -> assertThat(w).contains("1 section loads lie outside the hours 8 to 8"));
	}

	@Test
	void aCleanRunWarnsAboutNothing() {
		EnergyInputs inputs = new EnergyInputs(1000, 2, 10, 5.0, List.of(new SectionHourLoad("s", 8, 10, 10, 1000)), Map.of("s", 100.0), 8, 8);
		List<String> warnings = new ArrayList<>();

		withWarnings(warnings, () -> CablecarEnergyModel.perHour(inputs, plain(false)));

		assertThat(warnings).isEmpty();
	}

	/** Runs the action and collects the warnings of the energy model's logger. */
	private static <T> T withWarnings(List<String> warnings, Supplier<T> action) {
		String loggerName = CablecarEnergyModel.class.getName();
		LoggerContext context = (LoggerContext) LogManager.getContext(false);
		LoggerConfig loggerConfig = context.getConfiguration().getLoggerConfig(loggerName);
		AbstractAppender appender = new AbstractAppender("cablecarEnergyWarnings", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				if (event.getLoggerName().equals(loggerName) && event.getLevel() == Level.WARN) {
					warnings.add(event.getMessage().getFormattedMessage());
				}
			}
		};
		appender.start();
		loggerConfig.addAppender(appender, Level.WARN, null);
		context.updateLoggers();
		try {
			return action.get();
		} finally {
			loggerConfig.removeAppender(appender.getName());
			context.updateLoggers();
			appender.stop();
		}
	}

	private static EnergyInputs withLoads(EnergyInputs in, SectionHourLoad load) {
		return new EnergyInputs(in.lineLengthM(), in.stations(), in.cabinsInService(), in.operatingSeconds(), in.ropeSpeedMps(),
				List.of(load), in.sectionHeightDifferenceM(), in.firstHour(), in.lastHour());
	}
}
