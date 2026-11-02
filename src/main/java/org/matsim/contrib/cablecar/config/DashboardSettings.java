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

import java.util.List;
import java.util.regex.Pattern;

import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;

/**
 * The settings of the SimWrapper dashboard, read from the {@code cablecar} group of a config ({@link #of}). They live in the
 * core so that the config group needs no SimWrapper class; the dashboard module reads them. The defaults ({@link #DEFAULTS})
 * are the values the dashboard had before it had settings, so its file stays the same.
 *
 * @param enabled whether a run with SimWrapper gets the dashboard
 * @param flowMapZoom the zoom of the flow map of the Riders tab
 * @param waitingRadiusMeters the radius of the dots of the waiting points in metres, from {@value #MIN_RADIUS} to
 *            {@value #MAX_RADIUS} (the largest the view accepts)
 * @param waitingBreakpoints the numbers of waiting people that separate the four colors of the waiting points; 3 values,
 *            strictly ascending, above 0
 * @param cablecarColor the color of the cable car in the pt network view, {@code #RRGGBB}
 * @param otherPtColor the color of the other pt lines in the pt network view, {@code #RRGGBB}
 */
public record DashboardSettings(boolean enabled, int flowMapZoom, double waitingRadiusMeters, List<Double> waitingBreakpoints,
		String cablecarColor, String otherPtColor) {

	/** The number of waiting breakpoints: the four colors of the waiting points have three borders. */
	public static final int BREAKPOINTS = 3;
	public static final int MIN_ZOOM = 1;
	public static final int MAX_ZOOM = 22;
	public static final double MIN_RADIUS = 5;
	public static final double MAX_RADIUS = 50;

	private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

	/** The defaults of the single parameters; constants, so that the config comments can name them. */
	public static final boolean DEFAULT_ENABLED = true;
	public static final int DEFAULT_FLOW_MAP_ZOOM = 11;
	public static final double DEFAULT_WAITING_RADIUS_METERS = 50.0;
	public static final String DEFAULT_CABLECAR_COLOR = "#00E5FF";
	public static final String DEFAULT_OTHER_PT_COLOR = "#888888";

	/** Today's values: zoom 11, radius 50 m, breakpoints 1, 5 and 20 persons, cyan for the cable car and grey for other pt. */
	public static final DashboardSettings DEFAULTS = new DashboardSettings(DEFAULT_ENABLED, DEFAULT_FLOW_MAP_ZOOM,
			DEFAULT_WAITING_RADIUS_METERS, List.of(1.0, 5.0, 20.0), DEFAULT_CABLECAR_COLOR, DEFAULT_OTHER_PT_COLOR);

	public DashboardSettings {
		String prefix = CablecarConfigGroup.GROUP_NAME + "." + CablecarConfigGroup.DashboardParameterSet.TYPE + ".";
		checkZoom(prefix + "flowMapZoom", flowMapZoom);
		checkRadius(prefix + "waitingRadiusMeters", waitingRadiusMeters);
		checkBreakpoints(prefix + "waitingBreakpoints", waitingBreakpoints);
		checkColor(prefix + "cablecarColor", cablecarColor);
		checkColor(prefix + "otherPtColor", otherPtColor);
		waitingBreakpoints = List.copyOf(waitingBreakpoints);
	}

	/** The settings of the {@code cablecar.dashboard} parameter set of {@code config}. */
	public static DashboardSettings of(Config config) {
		CablecarConfigGroup.DashboardParameterSet set = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class)
				.getDashboardParameters();
		return new DashboardSettings(set.isEnabled(), set.getFlowMapZoom(), set.getWaitingRadiusMeters(), set.breakpoints(),
				set.getCablecarColor(), set.getOtherPtColor());
	}

	static void checkZoom(String name, int value) {
		if (value < MIN_ZOOM || value > MAX_ZOOM) {
			throw new IllegalArgumentException(
					"config parameter " + name + " must be " + MIN_ZOOM + " to " + MAX_ZOOM + ", but is " + value);
		}
	}

	static void checkRadius(String name, double value) {
		if (!(value >= MIN_RADIUS && value <= MAX_RADIUS)) {
			throw new IllegalArgumentException("config parameter " + name + " must be " + MIN_RADIUS + " to " + MAX_RADIUS
					+ " (the largest radius the view accepts), but is " + value);
		}
	}

	/** {@code values} must be {@value #BREAKPOINTS} finite numbers above 0, strictly ascending. */
	static void checkBreakpoints(String name, List<Double> values) {
		String what = "config parameter " + name + " must have " + BREAKPOINTS + " values, strictly ascending and above 0, but is "
				+ values;
		if (values == null || values.size() != BREAKPOINTS) {
			throw new IllegalArgumentException(what + ": not " + BREAKPOINTS + " values");
		}
		for (int i = 0; i < values.size(); i++) {
			double v = values.get(i);
			if (!(v > 0) || !Double.isFinite(v)) {
				throw new IllegalArgumentException(what + ": " + v + " is not a finite number above 0");
			}
			if (i > 0 && v <= values.get(i - 1)) {
				throw new IllegalArgumentException(what + ": not strictly ascending at " + v);
			}
		}
	}

	static void checkColor(String name, String value) {
		if (value == null || !COLOR.matcher(value).matches()) {
			throw new IllegalArgumentException("config parameter " + name + " must be a color #RRGGBB, but is '" + value + "'");
		}
	}
}
