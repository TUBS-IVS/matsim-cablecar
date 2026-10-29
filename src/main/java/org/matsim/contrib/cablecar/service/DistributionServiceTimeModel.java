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

import java.util.List;
import java.util.function.DoubleUnaryOperator;

import org.apache.commons.statistics.distribution.ContinuousDistribution;
import org.apache.commons.statistics.distribution.GammaDistribution;
import org.apache.commons.statistics.distribution.LogNormalDistribution;
import org.apache.commons.statistics.distribution.TriangularDistribution;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CdfPoint;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Constant;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Empirical;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Gamma;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.LogNormal;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Triangular;

/**
 * Service time model backed by a profile of the specification. A truncated profile is a
 * conditional distribution, not a clipped one: {@code quantile(u) = F^-1(F(lo) + u (F(hi) - F(lo)))}.
 */
public final class DistributionServiceTimeModel implements PassengerServiceTimeModel {

	private final DoubleUnaryOperator inverseCdf;
	private final double lo;
	private final double hi;
	private final double cdfLo;
	private final double cdfHi;

	private DistributionServiceTimeModel(DoubleUnaryOperator cdf, DoubleUnaryOperator inverseCdf, double lo,
			double hi) {
		this.inverseCdf = inverseCdf;
		this.lo = lo;
		this.hi = hi;
		this.cdfLo = Double.isInfinite(lo) ? 0.0 : cdf.applyAsDouble(lo);
		this.cdfHi = Double.isInfinite(hi) ? 1.0 : cdf.applyAsDouble(hi);
	}

	public static DistributionServiceTimeModel of(ProfileSpec profile) {
		double lo = profile.supportMin();
		double hi = profile.supportMax();
		return switch (profile) {
			case Constant c -> new DistributionServiceTimeModel(x -> x < c.value() ? 0.0 : 1.0, p -> c.value(), lo,
					hi);
			case Triangular t -> fromDistribution(TriangularDistribution.of(t.min(), t.mode(), t.max()), lo, hi);
			case Gamma g -> fromDistribution(GammaDistribution.of(g.shape(), g.scale()), lo, hi);
			case LogNormal l -> fromDistribution(LogNormalDistribution.of(l.mu(), l.sigma()), lo, hi);
			case Empirical e -> new DistributionServiceTimeModel(x -> empiricalCdf(e.points(), x),
					p -> empiricalInverse(e.points(), p), lo, hi);
		};
	}

	private static DistributionServiceTimeModel fromDistribution(ContinuousDistribution d, double lo, double hi) {
		return new DistributionServiceTimeModel(d::cumulativeProbability, d::inverseCumulativeProbability, lo, hi);
	}

	@Override
	public double quantile(double u) {
		double p = cdfLo + u * (cdfHi - cdfLo);
		double x = inverseCdf.applyAsDouble(p);
		return Math.min(hi, Math.max(lo, x));
	}

	@Override
	public double maxDuration() {
		return hi;
	}

	/** The probability between the bounds of the support, {@code F(hi) - F(lo)}; a truncation with none is empty. */
	public double massWithinSupport() {
		return cdfHi - cdfLo;
	}

	private static double empiricalCdf(List<CdfPoint> pts, double x) {
		if (x <= pts.get(0).value()) {
			return pts.get(0).cumulativeProbability();
		}
		for (int i = 1; i < pts.size(); i++) {
			CdfPoint a = pts.get(i - 1);
			CdfPoint b = pts.get(i);
			if (x <= b.value()) {
				double w = (x - a.value()) / (b.value() - a.value());
				return a.cumulativeProbability() + w * (b.cumulativeProbability() - a.cumulativeProbability());
			}
		}
		return pts.get(pts.size() - 1).cumulativeProbability();
	}

	private static double empiricalInverse(List<CdfPoint> pts, double p) {
		if (p <= pts.get(0).cumulativeProbability()) {
			return pts.get(0).value();
		}
		for (int i = 1; i < pts.size(); i++) {
			CdfPoint a = pts.get(i - 1);
			CdfPoint b = pts.get(i);
			if (p <= b.cumulativeProbability()) {
				double span = b.cumulativeProbability() - a.cumulativeProbability();
				double w = span == 0.0 ? 1.0 : (p - a.cumulativeProbability()) / span;
				return a.value() + w * (b.value() - a.value());
			}
		}
		return pts.get(pts.size() - 1).value();
	}
}
