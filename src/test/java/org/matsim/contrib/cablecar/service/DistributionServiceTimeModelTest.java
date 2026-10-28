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

package org.matsim.contrib.cablecar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Optional;

import org.apache.commons.statistics.distribution.TriangularDistribution;
import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CdfPoint;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Constant;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Empirical;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Gamma;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Triangular;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Truncation;

class DistributionServiceTimeModelTest {

	private static final Gamma TRUNCATED_GAMMA = new Gamma("g", 4.0, 0.3, Optional.of(new Truncation(0.5, 3.0)));

	@Test
	void constantIgnoresU() {
		DistributionServiceTimeModel m = DistributionServiceTimeModel.of(new Constant("c", 1.4));
		assertThat(m.quantile(0.0)).isEqualTo(1.4);
		assertThat(m.quantile(0.99)).isEqualTo(1.4);
	}

	@Test
	void triangularMatchesCommonsStatistics() {
		DistributionServiceTimeModel m = DistributionServiceTimeModel
				.of(new Triangular("t", 1.0, 1.4, 2.0, Optional.empty()));
		TriangularDistribution d = TriangularDistribution.of(1.0, 1.4, 2.0);
		for (double u : new double[] { 0.1, 0.5, 0.9 }) {
			assertThat(m.quantile(u)).isEqualTo(d.inverseCumulativeProbability(u), within(1e-12));
		}
	}

	@Test
	void truncatedGammaIsConditionalNotClipped() {
		DistributionServiceTimeModel m = DistributionServiceTimeModel.of(TRUNCATED_GAMMA);
		assertThat(m.quantile(0.0)).isEqualTo(0.5, within(1e-9));
		double previous = m.quantile(0.0);
		int nearBound = 0;
		for (int i = 0; i < 1000; i++) {
			double q = m.quantile(i / 1000.0);
			assertThat(q).isGreaterThanOrEqualTo(previous);
			previous = q;
			if (Math.abs(q - 0.5) < 1e-6 || Math.abs(q - 3.0) < 1e-6) {
				nearBound++;
			}
		}
		assertThat(nearBound).isLessThan(5);
	}

	@Test
	void empiricalInterpolatesTheCdf() {
		DistributionServiceTimeModel m = DistributionServiceTimeModel.of(new Empirical("e",
				List.of(new CdfPoint(0.8, 0.0), new CdfPoint(1.2, 0.5), new CdfPoint(2.0, 1.0)), Optional.empty()));
		assertThat(m.quantile(0.25)).isEqualTo(1.0, within(1e-12));
		assertThat(m.quantile(0.75)).isEqualTo(1.6, within(1e-12));
	}

	@Test
	void maxDurationIsTheUpperBound() {
		assertThat(DistributionServiceTimeModel.of(new Triangular("t", 1.0, 1.4, 2.0, Optional.empty()))
				.maxDuration()).isEqualTo(2.0);
		assertThat(DistributionServiceTimeModel.of(TRUNCATED_GAMMA).maxDuration()).isEqualTo(3.0);
		assertThat(DistributionServiceTimeModel.of(new Constant("c", 1.4)).maxDuration()).isEqualTo(1.4);
	}

	@Test
	void truncatedEmpiricalStaysInsideTheBounds() {
		DistributionServiceTimeModel m = DistributionServiceTimeModel.of(new Empirical("e",
				List.of(new CdfPoint(0.8, 0.0), new CdfPoint(1.2, 0.5), new CdfPoint(2.0, 1.0)),
				Optional.of(new Truncation(1.0, 1.6))));
		assertThat(m.quantile(0.0)).isEqualTo(1.0, within(1e-12));
		assertThat(m.quantile(0.999999)).isLessThanOrEqualTo(1.6);
		assertThat(m.quantile(0.999999)).isEqualTo(1.6, within(1e-5));
		assertThat(m.maxDuration()).isEqualTo(1.6);
	}
}
