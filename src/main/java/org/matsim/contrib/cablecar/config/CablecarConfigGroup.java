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
import java.util.Locale;
import java.util.Map;

import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ReflectiveConfigGroup;

/**
 * The {@code cablecar} config group, with the parameter sets {@code fare} (the pt fare), {@code evaluation} (the settings of
 * the analysis) and {@code dashboard} (the settings of the dashboard). The last two are always there, with today's values as
 * defaults, so that {@code --config:cablecar.evaluation[*=*].<param>} and {@code --config:cablecar.dashboard[*=*].<param>}
 * find them.
 */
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
	private static final String AUTO_AREA_PER_PERSON = "autoAreaPerPersonSquareMeters";
	private static final String WRITE_PASSENGER_FILE = "writePassengerFile";
	private static final String WRITE_TRAJECTORIES = "writeTrajectories";
	private static final String WRITE_VEHICLE_ANIMATION = "writeVehicleAnimation";

	/** The area per waiting person that resolves {@code waitingAreaCapacity="auto"} by default, Flesser's LOS D bound. */
	public static final double DEFAULT_AUTO_AREA_PER_PERSON = 0.30;

	private String cablecarFile;
	private int writeAnalysisInterval = 1;
	private boolean writeGeometry = true;
	private boolean analysis = true;
	private boolean raptorOccupancyFix = true;
	private double outsideWaitingUtilsPerHour = 0;
	private double sampleSize = 1.0;
	private String costsFile;
	private double autoAreaPerPersonSquareMeters = DEFAULT_AUTO_AREA_PER_PERSON;
	private boolean writePassengerFile = true;
	private boolean writeTrajectories = true;
	private boolean writeVehicleAnimation = true;

	public CablecarConfigGroup() {
		super(GROUP_NAME);
		super.addParameterSet(new EvaluationParameterSet());
		super.addParameterSet(new DashboardParameterSet());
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
				+ "Capacity learning (swissRailRaptor.useCapacityConstraints) is not supported below 1. At least " + MIN_SAMPLE_SIZE + " ("
				+ Math.round(1 / MIN_SAMPLE_SIZE - 1) + " companions per agent). Default: 1.");
		comments.put(COSTS_FILE, "Path to the user's cost parameter file, relative to the config file (design section 12.1). It replaces "
				+ "the shipped defaults (cablecar-costs.xml) key by key. Default: none, the shipped defaults.");
		comments.put(AUTO_AREA_PER_PERSON, "Square meters per waiting person that resolve waitingAreaCapacity=\"auto\" of the cable car "
				+ "file: the capacity is floor(waitingAreaSquareMeters / this). Above 0. Default: " + DEFAULT_AUTO_AREA_PER_PERSON
				+ " (Flesser's LOS D bound).");
		comments.put(WRITE_PASSENGER_FILE, "Write cablecar_passengers.csv.gz in the iterations that write the analysis files. "
				+ "Default: true.");
		comments.put(WRITE_TRAJECTORIES, "Write the cabin trajectories (cablecar_trajectories.json) in the iterations that write the "
				+ "analysis files. Default: true.");
		comments.put(WRITE_VEHICLE_ANIMATION, "Write the cabin animation (cablecar_vehicles.json.gz) in the iterations that write the "
				+ "analysis files; the dashboard needs it. Default: true.");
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

	@StringGetter(AUTO_AREA_PER_PERSON)
	public double getAutoAreaPerPersonSquareMeters() {
		return autoAreaPerPersonSquareMeters;
	}

	@StringSetter(AUTO_AREA_PER_PERSON)
	public void setAutoAreaPerPersonSquareMeters(double autoAreaPerPersonSquareMeters) {
		if (!(autoAreaPerPersonSquareMeters > 0) || !Double.isFinite(autoAreaPerPersonSquareMeters)) {
			throw new IllegalArgumentException("config parameter " + GROUP_NAME + "." + AUTO_AREA_PER_PERSON
					+ " must be a finite number above 0, but is " + autoAreaPerPersonSquareMeters);
		}
		this.autoAreaPerPersonSquareMeters = autoAreaPerPersonSquareMeters;
	}

	@StringGetter(WRITE_PASSENGER_FILE)
	public boolean isWritePassengerFile() {
		return writePassengerFile;
	}

	@StringSetter(WRITE_PASSENGER_FILE)
	public void setWritePassengerFile(boolean writePassengerFile) {
		this.writePassengerFile = writePassengerFile;
	}

	@StringGetter(WRITE_TRAJECTORIES)
	public boolean isWriteTrajectories() {
		return writeTrajectories;
	}

	@StringSetter(WRITE_TRAJECTORIES)
	public void setWriteTrajectories(boolean writeTrajectories) {
		this.writeTrajectories = writeTrajectories;
	}

	@StringGetter(WRITE_VEHICLE_ANIMATION)
	public boolean isWriteVehicleAnimation() {
		return writeVehicleAnimation;
	}

	@StringSetter(WRITE_VEHICLE_ANIMATION)
	public void setWriteVehicleAnimation(boolean writeVehicleAnimation) {
		this.writeVehicleAnimation = writeVehicleAnimation;
	}

	@Override
	public ConfigGroup createParameterSet(String type) {
		if (FareParameterSet.TYPE.equals(type)) {
			return new FareParameterSet();
		}
		if (EvaluationParameterSet.TYPE.equals(type)) {
			return new EvaluationParameterSet();
		}
		if (DashboardParameterSet.TYPE.equals(type)) {
			return new DashboardParameterSet();
		}
		throw new IllegalArgumentException("the config group " + GROUP_NAME + " has no parameter set of type " + type);
	}

	/**
	 * Adds the {@code fare} set, of which there may be one, or the {@code evaluation} or {@code dashboard} set, which replaces the one the group has
	 * (the defaults, or one added before).
	 */
	@Override
	public void addParameterSet(ConfigGroup set) {
		if (set instanceof EvaluationParameterSet) {
			clearParameterSetsForType(EvaluationParameterSet.TYPE);
			super.addParameterSet(set);
			return;
		}
		if (set instanceof DashboardParameterSet) {
			clearParameterSetsForType(DashboardParameterSet.TYPE);
			super.addParameterSet(set);
			return;
		}
		if (!(set instanceof FareParameterSet)) {
			throw new IllegalArgumentException("the config group " + GROUP_NAME + " takes parameter sets of type "
					+ FareParameterSet.TYPE + ", " + EvaluationParameterSet.TYPE + " and " + DashboardParameterSet.TYPE
					+ " only, but got " + set.getName());
		}
		if (!getParameterSets(FareParameterSet.TYPE).isEmpty()) {
			throw new IllegalStateException("the config group " + GROUP_NAME + " takes one parameter set of type " + FareParameterSet.TYPE);
		}
		super.addParameterSet(set);
	}

	/** The {@code analysis} parameter set; the group always has one. */
	public EvaluationParameterSet getEvaluationParameters() {
		return (EvaluationParameterSet) getParameterSets(EvaluationParameterSet.TYPE).iterator().next();
	}

	/** The {@code dashboard} parameter set; the group always has one. */
	public DashboardParameterSet getDashboardParameters() {
		return (DashboardParameterSet) getParameterSets(DashboardParameterSet.TYPE).iterator().next();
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
		private static final String CLASS_ATTRIBUTE = "classAttribute";

		/** The person attribute that the fare classes read by default. */
		public static final String DEFAULT_CLASS_ATTRIBUTE = "age";

		private double fare;
		private double cablecarSurcharge;
		private boolean surchargeInRouting = true;
		private String transactionPartner = "pt operator";
		private String classAttribute = DEFAULT_CLASS_ATTRIBUTE;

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
			comments.put(CLASS_ATTRIBUTE, "The person attribute, a whole number, whose value selects the fareClass (minAge to maxAge). "
					+ "Default: " + DEFAULT_CLASS_ATTRIBUTE + ".");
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

		@StringGetter(CLASS_ATTRIBUTE)
		public String getClassAttribute() {
			return classAttribute;
		}

		@StringSetter(CLASS_ATTRIBUTE)
		public void setClassAttribute(String classAttribute) {
			if (classAttribute == null || classAttribute.isBlank()) {
				throw new IllegalArgumentException("config parameter " + GROUP_NAME + "." + TYPE + "." + CLASS_ATTRIBUTE
						+ " must name a person attribute, but is '" + classAttribute + "'");
			}
			this.classAttribute = classAttribute;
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

	/**
	 * A fare by age, the parameter set {@code fareClass} of {@code fare}. The age is the person attribute that
	 * {@code fare.classAttribute} names, {@code age} by default.
	 */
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

	/**
	 * The settings of the analysis, the parameter set {@code evaluation}; the defaults are the values of the analysis before it
	 * had settings, so its files stay the same. {@link AnalysisSettings#of} turns it, with the output switches of the group,
	 * into the settings the analysis classes take. Every setter checks its value and names the parameter if it is wrong.
	 */
	public static final class EvaluationParameterSet extends ReflectiveConfigGroup {

		public static final String TYPE = "evaluation";

		private static final String WAIT_BOUNDS = "waitBoundsMinutes";
		private static final String AREA_BOUNDS = "areaBoundsSquareMeters";
		private static final String PEAK_WINDOW = "peakWindowMinutes";
		private static final String BIN = "binMinutes";
		private static final String MODE_SHIFT_BASELINE_TRIPS = "modeShiftBaselineTrips";

		private List<Double> waitBoundsMinutes = AnalysisSettings.DEFAULTS.waitBoundsMinutes();
		private List<Double> areaBoundsSquareMeters = AnalysisSettings.DEFAULTS.areaBoundsSquareMeters();
		private int peakWindowMinutes = AnalysisSettings.DEFAULTS.peakWindowMinutes();
		private int binMinutes = AnalysisSettings.DEFAULTS.binMinutes();
		private String modeShiftBaselineTrips;

		public EvaluationParameterSet() {
			super(TYPE);
		}

		@Override
		public Map<String, String> getComments() {
			Map<String, String> comments = super.getComments();
			comments.put(WAIT_BOUNDS, "The waits in minutes at which Flesser's waiting time grades B, C, D, E and F begin: 5 values, "
					+ "comma-separated, strictly ascending, above 0. Default: " + format(AnalysisSettings.DEFAULTS.waitBoundsMinutes()) + ".");
			comments.put(AREA_BOUNDS, "The square meters per waiting person down to which Flesser's area grades A, B, C, D and E reach: "
					+ "5 values, comma-separated, strictly descending, above 0. The fourth, the LOS D bound, also gives the required area. "
					+ "Default: " + format(AnalysisSettings.DEFAULTS.areaBoundsSquareMeters()) + ".");
			comments.put(PEAK_WINDOW, "Length in minutes of the peak window of a station, the window with the most queue entries. "
					+ "Above 0. Default: " + AnalysisSettings.DEFAULTS.peakWindowMinutes() + ".");
			comments.put(BIN, "Width in minutes of the bins of cablecar_boardings.csv and cablecar_waits.csv and their charts. A divisor of 60. "
					+ "Default: " + AnalysisSettings.DEFAULTS.binMinutes() + ".");
			comments.put(MODE_SHIFT_BASELINE_TRIPS, "Path, relative to the config file, to the output_trips.csv.gz of a reference run "
					+ "(for example the run without the cable car): the mode before of a cable car trip is then the main_mode of the "
					+ "trip with the same person and trip_number there. Default: none, the trips of the first iteration of the run.");
			return comments;
		}

		@StringGetter(WAIT_BOUNDS)
		public String getWaitBoundsMinutes() {
			return format(waitBoundsMinutes);
		}

		@StringSetter(WAIT_BOUNDS)
		public void setWaitBoundsMinutes(String waitBoundsMinutes) {
			List<Double> values = parse(name(WAIT_BOUNDS), waitBoundsMinutes);
			AnalysisSettings.checkBounds(name(WAIT_BOUNDS), values, true);
			this.waitBoundsMinutes = values;
		}

		@StringGetter(AREA_BOUNDS)
		public String getAreaBoundsSquareMeters() {
			return format(areaBoundsSquareMeters);
		}

		@StringSetter(AREA_BOUNDS)
		public void setAreaBoundsSquareMeters(String areaBoundsSquareMeters) {
			List<Double> values = parse(name(AREA_BOUNDS), areaBoundsSquareMeters);
			AnalysisSettings.checkBounds(name(AREA_BOUNDS), values, false);
			this.areaBoundsSquareMeters = values;
		}

		@StringGetter(PEAK_WINDOW)
		public int getPeakWindowMinutes() {
			return peakWindowMinutes;
		}

		@StringSetter(PEAK_WINDOW)
		public void setPeakWindowMinutes(int peakWindowMinutes) {
			AnalysisSettings.checkPositive(name(PEAK_WINDOW), peakWindowMinutes);
			this.peakWindowMinutes = peakWindowMinutes;
		}

		@StringGetter(BIN)
		public int getBinMinutes() {
			return binMinutes;
		}

		@StringSetter(BIN)
		public void setBinMinutes(int binMinutes) {
			AnalysisSettings.checkBin(name(BIN), binMinutes);
			this.binMinutes = binMinutes;
		}

		@StringGetter(MODE_SHIFT_BASELINE_TRIPS)
		public String getModeShiftBaselineTrips() {
			return modeShiftBaselineTrips;
		}

		/** Blank, {@code null} or the text {@code null} (how a config file writes none) is none. */
		@StringSetter(MODE_SHIFT_BASELINE_TRIPS)
		public void setModeShiftBaselineTrips(String modeShiftBaselineTrips) {
			this.modeShiftBaselineTrips = modeShiftBaselineTrips == null || modeShiftBaselineTrips.isBlank()
					|| modeShiftBaselineTrips.equals("null") ? null : modeShiftBaselineTrips.trim();
		}

		/** Resolves {@code modeShiftBaselineTrips} against the config file's location, or null if there is none. */
		public URL getModeShiftBaselineTripsURL(URL configContext) {
			return modeShiftBaselineTrips == null ? null : getInputFileURL(configContext, modeShiftBaselineTrips);
		}

		List<Double> waitBounds() {
			return waitBoundsMinutes;
		}

		List<Double> areaBounds() {
			return areaBoundsSquareMeters;
		}

		private static String name(String parameter) {
			return GROUP_NAME + "." + TYPE + "." + parameter;
		}

		static List<Double> parse(String fullName, String text) {
			List<Double> values = new ArrayList<>();
			for (String part : (text == null ? "" : text).split(",")) {
				try {
					values.add(Double.parseDouble(part.trim()));
				} catch (NumberFormatException e) {
					throw new IllegalArgumentException("config parameter " + fullName + " must be comma-separated numbers, but is '"
							+ text + "'", e);
				}
			}
			return List.copyOf(values);
		}

		/** The values comma-separated; a whole number without decimals. */
		static String format(List<Double> values) {
			List<String> parts = new ArrayList<>();
			for (double v : values) {
				parts.add(v == Math.rint(v) && Math.abs(v) < 1e15 ? String.format(Locale.ROOT, "%d", (long) v) : Double.toString(v));
			}
			return String.join(",", parts);
		}
	}

	/**
	 * The settings of the dashboard, the parameter set {@code dashboard}; the defaults are the values of the dashboard before it
	 * had settings. {@link DashboardSettings#of} turns it into the settings the dashboard module takes. Every setter checks its
	 * value and names the parameter if it is wrong.
	 */
	public static final class DashboardParameterSet extends ReflectiveConfigGroup {

		public static final String TYPE = "dashboard";

		private static final String ENABLED = "enabled";
		private static final String FLOW_MAP_ZOOM = "flowMapZoom";
		private static final String WAITING_RADIUS = "waitingRadiusMeters";
		private static final String WAITING_BREAKPOINTS = "waitingBreakpoints";
		private static final String CABLECAR_COLOR = "cablecarColor";
		private static final String OTHER_PT_COLOR = "otherPtColor";

		private boolean enabled = DashboardSettings.DEFAULTS.enabled();
		private int flowMapZoom = DashboardSettings.DEFAULTS.flowMapZoom();
		private double waitingRadiusMeters = DashboardSettings.DEFAULTS.waitingRadiusMeters();
		private List<Double> waitingBreakpoints = DashboardSettings.DEFAULTS.waitingBreakpoints();
		private String cablecarColor = DashboardSettings.DEFAULTS.cablecarColor();
		private String otherPtColor = DashboardSettings.DEFAULTS.otherPtColor();

		public DashboardParameterSet() {
			super(TYPE);
		}

		@Override
		public Map<String, String> getComments() {
			Map<String, String> comments = super.getComments();
			comments.put(ENABLED, "Whether a run with SimWrapper gets the cable car dashboard. Default: true.");
			comments.put(FLOW_MAP_ZOOM, "Zoom of the flow map of the Riders tab, " + DashboardSettings.MIN_ZOOM + " to "
					+ DashboardSettings.MAX_ZOOM + ". Default: " + DashboardSettings.DEFAULTS.flowMapZoom() + ".");
			comments.put(WAITING_RADIUS, "Radius in metres of the dots of the waiting points of the Live tab, "
					+ EvaluationParameterSet.format(List.of(DashboardSettings.MIN_RADIUS)) + " to "
					+ EvaluationParameterSet.format(List.of(DashboardSettings.MAX_RADIUS)) + " (the largest the view accepts). Default: "
					+ EvaluationParameterSet.format(List.of(DashboardSettings.DEFAULTS.waitingRadiusMeters())) + ".");
			comments.put(WAITING_BREAKPOINTS, "The numbers of waiting people that separate the four colors of the waiting points: "
					+ DashboardSettings.BREAKPOINTS + " values, comma-separated, strictly ascending, above 0. Default: "
					+ EvaluationParameterSet.format(DashboardSettings.DEFAULTS.waitingBreakpoints()) + ".");
			comments.put(CABLECAR_COLOR, "Color of the cable car in the pt network view, #RRGGBB. Default: "
					+ DashboardSettings.DEFAULTS.cablecarColor() + ".");
			comments.put(OTHER_PT_COLOR, "Color of the other pt lines in the pt network view, #RRGGBB. Default: "
					+ DashboardSettings.DEFAULTS.otherPtColor() + ".");
			return comments;
		}

		@StringGetter(ENABLED)
		public boolean isEnabled() {
			return enabled;
		}

		@StringSetter(ENABLED)
		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		@StringGetter(FLOW_MAP_ZOOM)
		public int getFlowMapZoom() {
			return flowMapZoom;
		}

		@StringSetter(FLOW_MAP_ZOOM)
		public void setFlowMapZoom(int flowMapZoom) {
			DashboardSettings.checkZoom(name(FLOW_MAP_ZOOM), flowMapZoom);
			this.flowMapZoom = flowMapZoom;
		}

		@StringGetter(WAITING_RADIUS)
		public double getWaitingRadiusMeters() {
			return waitingRadiusMeters;
		}

		@StringSetter(WAITING_RADIUS)
		public void setWaitingRadiusMeters(double waitingRadiusMeters) {
			DashboardSettings.checkRadius(name(WAITING_RADIUS), waitingRadiusMeters);
			this.waitingRadiusMeters = waitingRadiusMeters;
		}

		@StringGetter(WAITING_BREAKPOINTS)
		public String getWaitingBreakpoints() {
			return EvaluationParameterSet.format(waitingBreakpoints);
		}

		@StringSetter(WAITING_BREAKPOINTS)
		public void setWaitingBreakpoints(String waitingBreakpoints) {
			List<Double> values = EvaluationParameterSet.parse(name(WAITING_BREAKPOINTS), waitingBreakpoints);
			DashboardSettings.checkBreakpoints(name(WAITING_BREAKPOINTS), values);
			this.waitingBreakpoints = values;
		}

		@StringGetter(CABLECAR_COLOR)
		public String getCablecarColor() {
			return cablecarColor;
		}

		@StringSetter(CABLECAR_COLOR)
		public void setCablecarColor(String cablecarColor) {
			DashboardSettings.checkColor(name(CABLECAR_COLOR), cablecarColor);
			this.cablecarColor = cablecarColor;
		}

		@StringGetter(OTHER_PT_COLOR)
		public String getOtherPtColor() {
			return otherPtColor;
		}

		@StringSetter(OTHER_PT_COLOR)
		public void setOtherPtColor(String otherPtColor) {
			DashboardSettings.checkColor(name(OTHER_PT_COLOR), otherPtColor);
			this.otherPtColor = otherPtColor;
		}

		List<Double> breakpoints() {
			return waitingBreakpoints;
		}

		private static String name(String parameter) {
			return GROUP_NAME + "." + TYPE + "." + parameter;
		}
	}
}
