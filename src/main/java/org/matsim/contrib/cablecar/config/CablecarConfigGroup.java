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

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ReflectiveConfigGroup;

/** The {@code cablecar} config group. */
public final class CablecarConfigGroup extends ReflectiveConfigGroup {

	public static final String GROUP_NAME = "cablecar";

	/**
	 * The smallest sample size, 0.1 %: 999 companions per agent. Below it the groups would grow without a sensible bound.
	 * The validator and the companions of the stop service share it, so it lives with the parameter it bounds.
	 */
	public static final double MIN_SAMPLE_SIZE = 0.001;

	private static final String CABLECAR_FILE = "cablecarFile";
	private static final String WRITE_ANALYSIS_INTERVAL = "writeAnalysisInterval";
	private static final String WRITE_GEOMETRY = "writeGeometry";
	private static final String ANALYSIS = "analysis";
	private static final String RAPTOR_OCCUPANCY_FIX = "raptorOccupancyFix";
	private static final String OUTSIDE_WAITING_UTILS_PER_HOUR = "outsideWaitingUtilsPerHour";
	private static final String SAMPLE_SIZE = "sampleSize";
	private static final String COSTS_FILE = "costsFile";

	private String cablecarFile;
	private int writeAnalysisInterval = 1;
	private boolean writeGeometry = true;
	private boolean analysis = true;
	private boolean raptorOccupancyFix = true;
	private double outsideWaitingUtilsPerHour = 0;
	private double sampleSize = 1.0;
	private String costsFile;

	public CablecarConfigGroup() {
		super(GROUP_NAME);
	}

	@Override
	public Map<String, String> getComments() {
		Map<String, String> comments = super.getComments();
		comments.put(CABLECAR_FILE, "Path to cablecar.xml, relative to the config file. Required to add cable cars with CablecarSupplyBuilder.addCablecars.");
		comments.put(WRITE_ANALYSIS_INTERVAL, "Write the per-iteration analysis files and charts in the first and last iteration "
				+ "and every n-th iteration. 0 switches them off. The over-iteration files (cablecar_stats.csv and others) "
				+ "are written in every iteration. Operation and events are not affected. Default: 1.");
		comments.put(WRITE_GEOMETRY, "Write the geometry once at startup. Default: true.");
		comments.put(ANALYSIS, "Switch the cable car analysis on or off. Off binds no analysis handler, listener or file, "
				+ "including the KPI files; the geometry is still written if writeGeometry is true. Operation and events "
				+ "are not affected. Calibration runs switch it off. Default: true.");
		comments.put(RAPTOR_OCCUPANCY_FIX, "Normalize SwissRailRaptor's occupancy data at the end of each iteration, the local "
				+ "workaround for matsim-org/matsim-libs#5236 on MATSim 2026.0. Only acts with swissRailRaptor.useCapacityConstraints. "
				+ "Default: true.");
		comments.put(OUTSIDE_WAITING_UTILS_PER_HOUR, "Utility per hour of waiting outside a full waiting area (design "
				+ "section 10.2), thrown as a PersonScoreEvent of kind cablecarOutsideWaiting; a disutility is negative. "
				+ "One value for all stations. 0 switches it off. Default: 0.");
		comments.put(SAMPLE_SIZE, "The population sample f in [" + MIN_SAMPLE_SIZE + ", 1] (design section 11). Below 1, "
				+ "every agent who joins a cable car queue brings 1/f - 1 companions (rounded randomly, keyed by person, leg and station), who queue, "
				+ "take seats, ride and alight like persons but are no MATSim agents. Should equal qsim.flowCapFactor. "
				+ "Capacity learning (swissRailRaptor.useCapacityConstraints) is not supported below 1. At least 0.001 (999 companions per agent). Default: 1.");
		comments.put(COSTS_FILE, "Path to the user's cost parameter file, relative to the config file (design section 12.1). It replaces "
				+ "the shipped defaults (cablecar-costs.xml) key by key. Default: none, the shipped defaults.");
		return comments;
	}

	@StringGetter(CABLECAR_FILE)
	public String getCablecarFile() {
		return cablecarFile;
	}

	@StringSetter(CABLECAR_FILE)
	public void setCablecarFile(String cablecarFile) {
		this.cablecarFile = cablecarFile;
	}

	@StringGetter(WRITE_ANALYSIS_INTERVAL)
	public int getWriteAnalysisInterval() {
		return writeAnalysisInterval;
	}

	@StringSetter(WRITE_ANALYSIS_INTERVAL)
	public void setWriteAnalysisInterval(int writeAnalysisInterval) {
		this.writeAnalysisInterval = writeAnalysisInterval;
	}

	@StringGetter(WRITE_GEOMETRY)
	public boolean isWriteGeometry() {
		return writeGeometry;
	}

	@StringSetter(WRITE_GEOMETRY)
	public void setWriteGeometry(boolean writeGeometry) {
		this.writeGeometry = writeGeometry;
	}

	@StringGetter(ANALYSIS)
	public boolean isAnalysis() {
		return analysis;
	}

	@StringSetter(ANALYSIS)
	public void setAnalysis(boolean analysis) {
		this.analysis = analysis;
	}

	@StringGetter(RAPTOR_OCCUPANCY_FIX)
	public boolean isRaptorOccupancyFix() {
		return raptorOccupancyFix;
	}

	@StringSetter(RAPTOR_OCCUPANCY_FIX)
	public void setRaptorOccupancyFix(boolean raptorOccupancyFix) {
		this.raptorOccupancyFix = raptorOccupancyFix;
	}

	@StringGetter(OUTSIDE_WAITING_UTILS_PER_HOUR)
	public double getOutsideWaitingUtilsPerHour() {
		return outsideWaitingUtilsPerHour;
	}

	@StringSetter(OUTSIDE_WAITING_UTILS_PER_HOUR)
	public void setOutsideWaitingUtilsPerHour(double outsideWaitingUtilsPerHour) {
		this.outsideWaitingUtilsPerHour = outsideWaitingUtilsPerHour;
	}

	@StringGetter(COSTS_FILE)
	public String getCostsFile() {
		return costsFile;
	}

	/** A file with a problem is reported by the cost parameter reader (COSTS). */
	@StringSetter(COSTS_FILE)
	public void setCostsFile(String costsFile) {
		this.costsFile = costsFile;
	}

	@StringGetter(SAMPLE_SIZE)
	public double getSampleSize() {
		return sampleSize;
	}

	/** Whether f lies in [{@value #MIN_SAMPLE_SIZE}, 1]; false for NaN. */
	public static boolean isValidSampleSize(double sampleSize) {
		return sampleSize >= MIN_SAMPLE_SIZE && sampleSize <= 1;
	}

	/** The validator reports a value outside [{@value #MIN_SAMPLE_SIZE}, 1] (SAMPLE_SIZE). */
	@StringSetter(SAMPLE_SIZE)
	public void setSampleSize(double sampleSize) {
		this.sampleSize = sampleSize;
	}

	@Override
	public ConfigGroup createParameterSet(String type) {
		if (FareParameterSet.TYPE.equals(type)) {
			return new FareParameterSet();
		}
		throw new IllegalArgumentException("the config group " + GROUP_NAME + " has no parameter set of type " + type);
	}

	@Override
	public void addParameterSet(ConfigGroup set) {
		if (!(set instanceof FareParameterSet)) {
			throw new IllegalArgumentException("the config group " + GROUP_NAME + " takes parameter sets of type "
					+ FareParameterSet.TYPE + " only, but got " + set.getName());
		}
		if (!getParameterSets(FareParameterSet.TYPE).isEmpty()) {
			throw new IllegalStateException("the config group " + GROUP_NAME + " takes one parameter set of type " + FareParameterSet.TYPE);
		}
		super.addParameterSet(set);
	}

	/** The {@code fare} parameter set, or a default one (fare off) if the config has none. */
	public FareParameterSet getFareParameters() {
		Object[] sets = getParameterSets(FareParameterSet.TYPE).toArray();
		return sets.length == 0 ? new FareParameterSet() : (FareParameterSet) sets[0];
	}

	@Override
	protected void checkConsistency(Config config) {
		super.checkConsistency(config);
		if (writeAnalysisInterval < 0) {
			throw new IllegalStateException("config parameter " + GROUP_NAME + "." + WRITE_ANALYSIS_INTERVAL
					+ " must not be negative, but is " + writeAnalysisInterval);
		}
	}

	/** Resolves {@code cablecarFile} against the config file's location. */
	public URL getCablecarFileURL(URL configContext) {
		if (cablecarFile == null || cablecarFile.isBlank()) {
			throw new IllegalStateException("config parameter " + GROUP_NAME + "." + CABLECAR_FILE + " is required");
		}
		return getInputFileURL(configContext, cablecarFile);
	}

	/** Resolves {@code costsFile} against the config file's location, or null if the config gives none (the shipped defaults). */
	public URL getCostsFileURL(URL configContext) {
		if (costsFile == null || costsFile.isBlank()) {
			return null;
		}
		return getInputFileURL(configContext, costsFile);
	}

	/** The pt fare of design section 9.1, the parameter set {@code fare}; the defaults switch the fare off. */
	public static final class FareParameterSet extends ReflectiveConfigGroup {

		public static final String TYPE = "fare";

		private static final String FARE = "fare";
		private static final String CABLECAR_SURCHARGE = "cablecarSurcharge";
		private static final String SURCHARGE_IN_ROUTING = "surchargeInRouting";
		private static final String TRANSACTION_PARTNER = "transactionPartner";

		private double fare;
		private double cablecarSurcharge;
		private boolean surchargeInRouting = true;
		private String transactionPartner = "pt operator";

		public FareParameterSet() {
			super(TYPE);
		}

		@Override
		public Map<String, String> getComments() {
			Map<String, String> comments = super.getComments();
			comments.put(FARE, "Money per pt trip, charged once whatever the number of transfers. 0 switches the fare off. Default: 0.");
			comments.put(CABLECAR_SURCHARGE, "Extra money per pt trip with at least one cable car ride. Default: 0.");
			comments.put(SURCHARGE_IN_ROUTING, "Whether the pt router sees the surcharge. Default: true.");
			comments.put(TRANSACTION_PARTNER, "The transaction partner written into the money events. Default: pt operator.");
			return comments;
		}

		@StringGetter(FARE)
		public double getFare() {
			return fare;
		}

		@StringSetter(FARE)
		public void setFare(double fare) {
			this.fare = fare;
		}

		@StringGetter(CABLECAR_SURCHARGE)
		public double getCablecarSurcharge() {
			return cablecarSurcharge;
		}

		@StringSetter(CABLECAR_SURCHARGE)
		public void setCablecarSurcharge(double cablecarSurcharge) {
			this.cablecarSurcharge = cablecarSurcharge;
		}

		@StringGetter(SURCHARGE_IN_ROUTING)
		public boolean isSurchargeInRouting() {
			return surchargeInRouting;
		}

		@StringSetter(SURCHARGE_IN_ROUTING)
		public void setSurchargeInRouting(boolean surchargeInRouting) {
			this.surchargeInRouting = surchargeInRouting;
		}

		@StringGetter(TRANSACTION_PARTNER)
		public String getTransactionPartner() {
			return transactionPartner;
		}

		@StringSetter(TRANSACTION_PARTNER)
		public void setTransactionPartner(String transactionPartner) {
			this.transactionPartner = transactionPartner;
		}

		/**
		 * True if the fare, the cable car surcharge or the fare of a {@code fareClass} is above 0: only then is a fare handler
		 * needed. A general fare of 0 with a class that pays (say, adults only) charges that class.
		 */
		public boolean chargesAnything() {
			return fare > 0 || cablecarSurcharge > 0 || getFareClasses().stream().anyMatch(c -> c.getFare() > 0);
		}

		/** The fare classes in the order of the config. */
		public List<FareClassParameterSet> getFareClasses() {
			List<FareClassParameterSet> classes = new ArrayList<>();
			for (ConfigGroup set : getParameterSets(FareClassParameterSet.TYPE)) {
				classes.add((FareClassParameterSet) set);
			}
			return classes;
		}

		@Override
		public ConfigGroup createParameterSet(String type) {
			if (FareClassParameterSet.TYPE.equals(type)) {
				return new FareClassParameterSet();
			}
			throw new IllegalArgumentException("the parameter set " + TYPE + " has no parameter set of type " + type);
		}

		@Override
		public void addParameterSet(ConfigGroup set) {
			if (!(set instanceof FareClassParameterSet)) {
				throw new IllegalArgumentException("the parameter set " + TYPE + " takes parameter sets of type "
						+ FareClassParameterSet.TYPE + " only, but got " + set.getName());
			}
			super.addParameterSet(set);
		}
	}

	/** A fare by age, the parameter set {@code fareClass} of {@code fare}. The age is the person attribute {@code age}. */
	public static final class FareClassParameterSet extends ReflectiveConfigGroup {

		public static final String TYPE = "fareClass";

		private static final String MIN_AGE = "minAge";
		private static final String MAX_AGE = "maxAge";
		private static final String FARE = "fare";

		private int minAge;
		private int maxAge = Integer.MAX_VALUE;
		private double fare;

		public FareClassParameterSet() {
			super(TYPE);
		}

		@Override
		public Map<String, String> getComments() {
			Map<String, String> comments = super.getComments();
			comments.put(MIN_AGE, "Youngest age of the class, inclusive. Default: 0.");
			comments.put(MAX_AGE, "Oldest age of the class, inclusive. Default: no limit.");
			comments.put(FARE, "Money per pt trip for the persons of the class, instead of the general fare. Default: 0.");
			return comments;
		}

		@StringGetter(MIN_AGE)
		public int getMinAge() {
			return minAge;
		}

		@StringSetter(MIN_AGE)
		public void setMinAge(int minAge) {
			this.minAge = minAge;
		}

		@StringGetter(MAX_AGE)
		public int getMaxAge() {
			return maxAge;
		}

		@StringSetter(MAX_AGE)
		public void setMaxAge(int maxAge) {
			this.maxAge = maxAge;
		}

		@StringGetter(FARE)
		public double getFare() {
			return fare;
		}

		@StringSetter(FARE)
		public void setFare(double fare) {
			this.fare = fare;
		}
	}
}
