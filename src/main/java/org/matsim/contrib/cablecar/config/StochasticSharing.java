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

package org.matsim.contrib.cablecar.config;

import org.matsim.core.config.Config;
import org.matsim.core.config.ReflectiveConfigGroup;

/** Coefficients of the cumulative logistic cabin occupancy model. Presence of this set enables it. */
public final class StochasticSharing extends ReflectiveConfigGroup {
	public static final String TYPE = "stochasticSharing";

	@Parameter
	@Comment("Baseline log odds of sharing an almost empty cabin. Illustrative default: 2.6.")
	private double alpha = 2.6;

	@Parameter
	@Comment("Increase in log odds per cabin capacity of people waiting behind the head. Zero disables pressure. Default: 2.8.")
	private double beta = 2.8;

	@Parameter
	@Comment("Decrease in log odds between the first and last place. Illustrative default: 4.0.")
	private double gamma = 4.0;

	public StochasticSharing() {
		super(TYPE);
	}

	public double getBeta() {
		return beta;
	}

	/** The next place has rank occupancy + 1. The first place is always accepted. */
	public boolean accepts(int occupancy, int capacity, int waitingBehind, double visitLogOdds) {
		if (occupancy == 0) {
			return true;
		}
		double score = alpha - gamma * ((double) occupancy / (capacity - 1))
				+ beta * ((double) waitingBehind / capacity);
		return visitLogOdds < score;
	}

	@Override
	protected void checkConsistency(Config config) {
		super.checkConsistency(config);
		if (!Double.isFinite(alpha)) {
			throw new IllegalArgumentException("cablecar.stochasticSharing.alpha must be finite");
		}
		if (!Double.isFinite(beta) || beta < 0) {
			throw new IllegalArgumentException("cablecar.stochasticSharing.beta must be finite and nonnegative");
		}
		if (!Double.isFinite(gamma) || gamma < 0) {
			throw new IllegalArgumentException("cablecar.stochasticSharing.gamma must be finite and nonnegative");
		}
	}
}
