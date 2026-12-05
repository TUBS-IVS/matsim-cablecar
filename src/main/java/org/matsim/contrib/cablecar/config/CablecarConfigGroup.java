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
import java.util.Optional;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ReflectiveConfigGroup;

/**
 * The {@code cablecar} config group, with the parameter sets {@code fare} (the pt fare), {@code evaluation} (the settings of
 * the analysis) and {@code dashboard} (the settings of the dashboard). The last two are always there, with today's values as
 * defaults, so that {@code --config:cablecar.evaluation[*=*].<param>} and {@code --config:cablecar.dashboard[*=*].<param>}
 * find them.
 * <p>
 * The parameters are {@code @Parameter} fields, as in the contribs of matsim-libs. The values are checked when the config is
 * checked ({@code Config.checkConsistency}, which the controller calls before it builds the injector): the integer ranges by
 * bean validation, the rest by {@link #checkConsistency} of the group and its parameter sets. Every message names the
 * parameter. Checks that need the scenario stay in {@code CablecarScenarioValidator}.
 */
public final class CablecarConfigGroup extends ReflectiveConfigGroup {

	public static final String GROUP_NAME = "cablecar";

	/**
	 * The smallest sample size, 0.1 %: 999 companions per agent. Below it the groups would grow without a sensible bound.
	 * The validator and the companions of the stop service share it, so it lives with the parameter it bounds.
	 */
	public static final double MIN_SAMPLE_SIZE = 0.001;

	/** The area per waiting person that resolves {@code waitingAreaCapacity="auto"} by default, Flesser's LOS D bound. */
	public static final double DEFAULT_AUTO_AREA_PER_PERSON = 0.30;

	// the defaults of the parameters; compile-time constants, so that the @Comment texts are built from them and cannot
	// drift from the field defaults. A double that is a whole number is cast to long to read "1", not "1.0".
	private static final int DEFAULT_WRITE_ANALYSIS_INTERVAL = 1;
	private static final boolean DEFAULT_WRITE_GEOMETRY = true;
	private static final boolean DEFAULT_ANALYSIS = true;
	private static final boolean DEFAULT_RAPTOR_OCCUPANCY_FIX = true;
	private static final double DEFAULT_OUTSIDE_WAITING_UTILS_PER_HOUR = 0;
	private static final double DEFAULT_SAMPLE_SIZE = 1.0;
	private static final boolean DEFAULT_WRITE_PASSENGER_FILE = true;
	private static final boolean DEFAULT_WRITE_TRAJECTORIES = true;
	private static final boolean DEFAULT_WRITE_VEHICLE_ANIMATION = true;

	private static final String CABLECAR_FILE = "cablecarFile";
	private static final String SAMPLE_SIZE = "sampleSize";
	private static final String OUTSIDE_WAITING_UTILS_PER_HOUR = "outsideWaitingUtilsPerHour";
	private static final String AUTO_AREA_PER_PERSON = "autoAreaPerPersonSquareMeters";

	@Parameter
	@Comment("Path to cablecar.xml, relative to the config file. Required to add cable cars with CablecarSupplyBuilder.addCablecars.")
	private String cablecarFile;

	public enum BoardingModel { stochastic, fifo }

	@Parameter
	@Comment("Boarding at stops without a local sharing rule: stochastic (default) or fifo (capacity only).")
	private BoardingModel boardingModel = BoardingModel.stochastic;

	@Parameter
	@Comment("Write the per-iteration analysis files and charts in the first and last iteration and every n-th iteration. 0 "
			+ "switches them off. The over-iteration files (cablecar_stats.csv and others) are written in every iteration. "
			+ "Operation and events are not affected. Default: " + DEFAULT_WRITE_ANALYSIS_INTERVAL + ".")
	@PositiveOrZero
	private int writeAnalysisInterval = DEFAULT_WRITE_ANALYSIS_INTERVAL;

	@Parameter
	@Comment("Write the geometry once at startup. Default: " + DEFAULT_WRITE_GEOMETRY + ".")
	private boolean writeGeometry = DEFAULT_WRITE_GEOMETRY;

	@Parameter
	@Comment("Switch the cable car analysis on or off. Off binds no analysis handler, listener or file, including the KPI files; "
			+ "the geometry is still written if writeGeometry is true. Operation and events are not affected. Calibration runs "
			+ "switch it off. Default: " + DEFAULT_ANALYSIS + ".")
	private boolean analysis = DEFAULT_ANALYSIS;

	@Parameter
	@Comment("Normalize SwissRailRaptor's occupancy data at the end of each iteration, the local workaround for "
			+ "matsim-org/matsim-libs#5236 on MATSim 2026.0. Only acts with swissRailRaptor.useCapacityConstraints. Default: "
			+ DEFAULT_RAPTOR_OCCUPANCY_FIX + ".")
	private boolean raptorOccupancyFix = DEFAULT_RAPTOR_OCCUPANCY_FIX;

	@Parameter
	@Comment("Utility per hour of waiting outside a full waiting area, thrown as a PersonScoreEvent of kind "
			+ "cablecarOutsideWaiting; a disutility is negative. One value for all stations. 0 switches it off. Default: "
			+ (long) DEFAULT_OUTSIDE_WAITING_UTILS_PER_HOUR + ".")
	private double outsideWaitingUtilsPerHour = DEFAULT_OUTSIDE_WAITING_UTILS_PER_HOUR;

	@Parameter
	@Comment("The population sample f in [" + MIN_SAMPLE_SIZE + ", 1]. Below 1, every agent who joins a cable "
			+ "car queue brings 1/f - 1 companions (rounded randomly, keyed by person, leg and station), who queue, take seats, "
			+ "ride and alight like persons but are no MATSim agents. Should equal qsim.flowCapacityFactor. Capacity learning "
			+ "(swissRailRaptor.useCapacityConstraints) is not supported below 1. At least " + MIN_SAMPLE_SIZE
			+ " (999 companions per agent). Default: " + (long) DEFAULT_SAMPLE_SIZE + ".")
	private double sampleSize = DEFAULT_SAMPLE_SIZE;

	@Parameter
	@Comment("Path to the user's cost parameter file, relative to the config file. It replaces the shipped "
			+ "defaults (cablecar-costs.xml) key by key. Default: none, the shipped defaults.")
	private String costsFile;

	@Parameter
	@Comment("Square meters per waiting person that resolve waitingAreaCapacity=\"auto\" of the cable car file: the capacity is "
			+ "floor(waitingAreaSquareMeters / this). Above 0. Default: " + DEFAULT_AUTO_AREA_PER_PERSON
			+ " (Flesser's LOS D bound).")
	private double autoAreaPerPersonSquareMeters = DEFAULT_AUTO_AREA_PER_PERSON;

	@Parameter
	@Comment("Write cablecar_passengers.csv.gz in the iterations that write the analysis files. Default: " + DEFAULT_WRITE_PASSENGER_FILE + ".")
	private boolean writePassengerFile = DEFAULT_WRITE_PASSENGER_FILE;

	@Parameter
	@Comment("Write the cabin trajectories (cablecar_trajectories.json) in the iterations that write the analysis files. "
			+ "Default: " + DEFAULT_WRITE_TRAJECTORIES + ".")
	private boolean writeTrajectories = DEFAULT_WRITE_TRAJECTORIES;

	@Parameter
	@Comment("Write the cabin animation (cablecar_vehicles.json.gz) in the iterations that write the analysis files; the "
			+ "dashboard needs it. Default: " + DEFAULT_WRITE_VEHICLE_ANIMATION + ".")
	private boolean writeVehicleAnimation = DEFAULT_WRITE_VEHICLE_ANIMATION;

	public CablecarConfigGroup() {
		super(GROUP_NAME);
		super.addParameterSet(new EvaluationParameterSet());
		super.addParameterSet(new DashboardParameterSet());
	}

	public String getCablecarFile() {
		return cablecarFile;
	}

	public void setCablecarFile(String cablecarFile) {
		this.cablecarFile = cablecarFile;
	}

	public int getWriteAnalysisInterval() {
		return writeAnalysisInterval;
	}

	public void setWriteAnalysisInterval(int writeAnalysisInterval) {
		this.writeAnalysisInterval = writeAnalysisInterval;
	}

	public boolean isWriteGeometry() {
		return writeGeometry;
	}

	public void setWriteGeometry(boolean writeGeometry) {
		this.writeGeometry = writeGeometry;
	}

	public boolean isAnalysis() {
		return analysis;
	}

	public void setAnalysis(boolean analysis) {
		this.analysis = analysis;
	}

	public boolean isRaptorOccupancyFix() {
		return raptorOccupancyFix;
	}

	public void setRaptorOccupancyFix(boolean raptorOccupancyFix) {
		this.raptorOccupancyFix = raptorOccupancyFix;
	}

	public double getOutsideWaitingUtilsPerHour() {
		return outsideWaitingUtilsPerHour;
	}

	public void setOutsideWaitingUtilsPerHour(double outsideWaitingUtilsPerHour) {
		this.outsideWaitingUtilsPerHour = outsideWaitingUtilsPerHour;
	}

	public String getCostsFile() {
		return costsFile;
	}

	/** A file with a problem is reported by the cost parameter reader (COSTS). */
	public void setCostsFile(String costsFile) {
		this.costsFile = costsFile;
	}

	public double getSampleSize() {
		return sampleSize;
	}

	/** Whether f lies in [{@value #MIN_SAMPLE_SIZE}, 1]; false for NaN. */
	public static boolean isValidSampleSize(double sampleSize) {
		return sampleSize >= MIN_SAMPLE_SIZE && sampleSize <= 1;
	}

	/** {@link #checkConsistency} refuses a value outside [{@value #MIN_SAMPLE_SIZE}, 1]. */
	public void setSampleSize(double sampleSize) {
		this.sampleSize = sampleSize;
	}

	public double getAutoAreaPerPersonSquareMeters() {
		return autoAreaPerPersonSquareMeters;
	}

	/** {@link #checkConsistency} refuses a value that is not a finite number above 0. */
	public void setAutoAreaPerPersonSquareMeters(double autoAreaPerPersonSquareMeters) {
		this.autoAreaPerPersonSquareMeters = autoAreaPerPersonSquareMeters;
	}

	public boolean isWritePassengerFile() {
		return writePassengerFile;
	}

	public void setWritePassengerFile(boolean writePassengerFile) {
		this.writePassengerFile = writePassengerFile;
	}

	public boolean isWriteTrajectories() {
		return writeTrajectories;
	}

	public void setWriteTrajectories(boolean writeTrajectories) {
		this.writeTrajectories = writeTrajectories;
	}

	public boolean isWriteVehicleAnimation() {
		return writeVehicleAnimation;
	}

	public void setWriteVehicleAnimation(boolean writeVehicleAnimation) {
		this.writeVehicleAnimation = writeVehicleAnimation;
	}

	@Override
	public ConfigGroup createParameterSet(String type) {
		if (StochasticSharing.TYPE.equals(type)) {
			return new StochasticSharing();
		}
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
	 * Adds an optional singleton (fare or stochastic sharing), or replaces the built-in evaluation or dashboard set.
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
		if (!(set instanceof FareParameterSet || set instanceof StochasticSharing)) {
			throw new IllegalArgumentException("the config group " + GROUP_NAME + " takes parameter sets of type "
					+ FareParameterSet.TYPE + ", " + EvaluationParameterSet.TYPE + ", " + StochasticSharing.TYPE
					+ " and " + DashboardParameterSet.TYPE + " only, but got " + set.getName());
		}
		if (!getParameterSets(set.getName()).isEmpty()) {
			throw new IllegalStateException("the config group " + GROUP_NAME + " takes one parameter set of type " + set.getName());
		}
		super.addParameterSet(set);
	}

	/** Effective stochastic coefficients at stops without a local rule, or empty for capacity-only FIFO. */
	public Optional<StochasticSharing> getStochasticSharing() {
		if (boardingModel == BoardingModel.fifo) {
			return Optional.empty();
		}
		return getParameterSets(StochasticSharing.TYPE).stream().map(StochasticSharing.class::cast).findFirst()
				.or(() -> Optional.of(new StochasticSharing()));
	}

	/** The {@code evaluation} parameter set; the group always has one. */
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

	/**
	 * The checks of the values of the group (the sample size, that {@code outsideWaitingUtilsPerHour} is finite, and the area per person) and, through the
	 * parameter sets, of the fare, the analysis and the dashboard. {@code writeAnalysisInterval} is checked by bean validation.
	 */
	@Override
	protected void checkConsistency(Config config) {
		super.checkConsistency(config);
		if (!isValidSampleSize(sampleSize)) {
			throw new IllegalArgumentException("config parameter " + GROUP_NAME + "." + SAMPLE_SIZE + " must lie in ["
					+ MIN_SAMPLE_SIZE + ", 1], but is " + sampleSize);
		}
		if (!Double.isFinite(outsideWaitingUtilsPerHour)) {
			// §10.2: the rate scores every walk-in, so NaN or infinity would poison the scores
			throw new IllegalArgumentException("config parameter " + GROUP_NAME + "." + OUTSIDE_WAITING_UTILS_PER_HOUR
					+ " must be finite, but is " + outsideWaitingUtilsPerHour);
		}
		if (!(autoAreaPerPersonSquareMeters > 0) || !Double.isFinite(autoAreaPerPersonSquareMeters)) {
			throw new IllegalArgumentException("config parameter " + GROUP_NAME + "." + AUTO_AREA_PER_PERSON
					+ " must be a finite number above 0, but is " + autoAreaPerPersonSquareMeters);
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

	/** {@code value} must not be negative or NaN; {@code name} is the full name of the parameter. */
	private static void checkNotNegative(String name, double value) {
		if (value < 0 || Double.isNaN(value)) {
			throw new IllegalArgumentException("config parameter " + name + " must not be negative, but is " + value);
		}
	}

	/** The pt fare, the parameter set {@code fare}; the defaults switch the fare off. */
	public static final class FareParameterSet extends ReflectiveConfigGroup {

		public static final String TYPE = "fare";

		/** The person attribute that the fare classes read by default. */
		public static final String DEFAULT_CLASS_ATTRIBUTE = "age";

		private static final double DEFAULT_FARE = 0;
		private static final double DEFAULT_CABLECAR_SURCHARGE = 0;
		private static final boolean DEFAULT_SURCHARGE_IN_ROUTING = true;
		private static final String DEFAULT_TRANSACTION_PARTNER = "pt operator";

		@Parameter
		@Comment("Money per pt trip, charged once whatever the number of transfers. 0 switches the fare off. Default: "
				+ (long) DEFAULT_FARE + ".")
		private double fare = DEFAULT_FARE;

		@Parameter
		@Comment("Extra money per pt trip with at least one cable car ride. Default: "
				+ (long) DEFAULT_CABLECAR_SURCHARGE + ".")
		private double cablecarSurcharge = DEFAULT_CABLECAR_SURCHARGE;

		@Parameter
		@Comment("Whether the pt router sees the surcharge. Default: " + DEFAULT_SURCHARGE_IN_ROUTING + ".")
		private boolean surchargeInRouting = DEFAULT_SURCHARGE_IN_ROUTING;

		@Parameter
		@Comment("The transaction partner written into the money events. Default: " + DEFAULT_TRANSACTION_PARTNER + ".")
		private String transactionPartner = DEFAULT_TRANSACTION_PARTNER;

		@Parameter
		@Comment("The person attribute, a whole number, whose value selects the fareClass (minAge to maxAge). Default: "
				+ DEFAULT_CLASS_ATTRIBUTE + ".")
		private String classAttribute = DEFAULT_CLASS_ATTRIBUTE;

		public FareParameterSet() {
			super(TYPE);
		}

		public double getFare() {
			return fare;
		}

		public void setFare(double fare) {
			this.fare = fare;
		}

		public double getCablecarSurcharge() {
			return cablecarSurcharge;
		}

		public void setCablecarSurcharge(double cablecarSurcharge) {
			this.cablecarSurcharge = cablecarSurcharge;
		}

		public boolean isSurchargeInRouting() {
			return surchargeInRouting;
		}

		public void setSurchargeInRouting(boolean surchargeInRouting) {
			this.surchargeInRouting = surchargeInRouting;
		}

		public String getTransactionPartner() {
			return transactionPartner;
		}

		public void setTransactionPartner(String transactionPartner) {
			this.transactionPartner = transactionPartner;
		}

		public String getClassAttribute() {
			return classAttribute;
		}

		public void setClassAttribute(String classAttribute) {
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

		/** No negative money, a class attribute, and fare classes (each checked by itself) that share no age. */
		@Override
		protected void checkConsistency(Config config) {
			super.checkConsistency(config);
			checkNotNegative(name("fare"), fare);
			checkNotNegative(name("cablecarSurcharge"), cablecarSurcharge);
			if (classAttribute == null || classAttribute.isBlank()) {
				throw new IllegalArgumentException("config parameter " + name("classAttribute")
						+ " must name a person attribute, but is '" + classAttribute + "'");
			}
			List<FareClassParameterSet> classes = getFareClasses();
			for (int i = 0; i < classes.size(); i++) {
				FareClassParameterSet c = classes.get(i);
				for (int j = i + 1; j < classes.size(); j++) {
					FareClassParameterSet other = classes.get(j);
					if (c.getMinAge() <= other.getMaxAge() && other.getMinAge() <= c.getMaxAge()) {
						throw new IllegalArgumentException("config parameter set " + GROUP_NAME + "." + TYPE + "."
								+ FareClassParameterSet.TYPE + " " + (i + 1) + ": the ages " + c.getMinAge() + " to " + c.getMaxAge()
								+ " overlap fareClass " + (j + 1) + " with the ages " + other.getMinAge() + " to " + other.getMaxAge());
					}
				}
			}
		}

		private static String name(String parameter) {
			return GROUP_NAME + "." + TYPE + "." + parameter;
		}
	}

	/**
	 * A fare by age, the parameter set {@code fareClass} of {@code fare}. The age is the person attribute that
	 * {@code fare.classAttribute} names, {@code age} by default.
	 */
	public static final class FareClassParameterSet extends ReflectiveConfigGroup {

		public static final String TYPE = "fareClass";

		@Parameter
		@Comment("Youngest age of the class, inclusive. Default: 0.")
		private int minAge;

		@Parameter
		@Comment("Oldest age of the class, inclusive. Default: no limit.")
		private int maxAge = Integer.MAX_VALUE;

		@Parameter
		@Comment("Money per pt trip for the persons of the class, instead of the general fare. Default: 0.")
		private double fare;

		public FareClassParameterSet() {
			super(TYPE);
		}

		public int getMinAge() {
			return minAge;
		}

		public void setMinAge(int minAge) {
			this.minAge = minAge;
		}

		public int getMaxAge() {
			return maxAge;
		}

		public void setMaxAge(int maxAge) {
			this.maxAge = maxAge;
		}

		public double getFare() {
			return fare;
		}

		public void setFare(double fare) {
			this.fare = fare;
		}

		/** No negative fare and {@code minAge <= maxAge}. */
		@Override
		protected void checkConsistency(Config config) {
			super.checkConsistency(config);
			String prefix = GROUP_NAME + "." + FareParameterSet.TYPE + "." + TYPE + ".";
			checkNotNegative(prefix + "fare", fare);
			if (minAge > maxAge) {
				throw new IllegalArgumentException("config parameter " + prefix + "minAge (" + minAge + ") must not be above "
						+ prefix + "maxAge (" + maxAge + ")");
			}
		}
	}

	/**
	 * The settings of the analysis, the parameter set {@code evaluation}; the defaults are the values of the analysis before it
	 * had settings, so its files stay the same. {@link AnalysisSettings#of} turns it, with the output switches of the group,
	 * into the settings the analysis classes take. {@link #checkConsistency} checks the values and names the parameter if one
	 * is wrong.
	 * <p>
	 * The two lists of bounds keep {@code @StringGetter}/{@code @StringSetter} methods instead of {@code @Parameter} fields:
	 * {@code ReflectiveConfigGroup} would write a {@code List<Double>} as {@code 5.0, 10.0, 15.0, 20.0, 30.0}, but the config
	 * files have {@code 5,10,15,20,30}, which must stay as it is.
	 */
	public static final class EvaluationParameterSet extends ReflectiveConfigGroup {

		public static final String TYPE = "evaluation";

		private static final String WAIT_BOUNDS = "waitBoundsMinutes";
		private static final String AREA_BOUNDS = "areaBoundsSquareMeters";

		private List<Double> waitBoundsMinutes = AnalysisSettings.DEFAULTS.waitBoundsMinutes();
		private List<Double> areaBoundsSquareMeters = AnalysisSettings.DEFAULTS.areaBoundsSquareMeters();

		@Parameter
		@Comment("Length in minutes of the peak window of a station, the window with the most queue entries. Above 0. Default: "
				+ AnalysisSettings.DEFAULT_PEAK_WINDOW_MINUTES + ".")
		@Positive
		private int peakWindowMinutes = AnalysisSettings.DEFAULTS.peakWindowMinutes();

		@Parameter
		@Comment("Width in minutes of the bins of cablecar_boardings.csv and cablecar_waits.csv and their charts. A divisor of 60. "
				+ "Default: " + AnalysisSettings.DEFAULT_BIN_MINUTES + ".")
		private int binMinutes = AnalysisSettings.DEFAULTS.binMinutes();

		@Parameter
		@Comment("Path, relative to the config file, to the output_trips.csv.gz of a reference run (for example the run without the "
				+ "cable car): the mode before of a cable car trip is then the main_mode of the trip with the same person and "
				+ "trip_number there. Default: none, the trips of the first iteration of the run.")
		private String modeShiftBaselineTrips;

		public EvaluationParameterSet() {
			super(TYPE);
		}

		/** The comments of the two lists; the other parameters have theirs in {@code @Comment}. */
		@Override
		public Map<String, String> getComments() {
			Map<String, String> comments = super.getComments();
			comments.put(WAIT_BOUNDS, "The waits in minutes at which Flesser's waiting time grades B, C, D, E and F begin: 5 values, "
					+ "comma-separated, strictly ascending, above 0. Default: " + format(AnalysisSettings.DEFAULTS.waitBoundsMinutes()) + ".");
			comments.put(AREA_BOUNDS, "The square meters per waiting person down to which Flesser's area grades A, B, C, D and E reach: "
					+ "5 values, comma-separated, strictly descending, above 0. The fourth, the LOS D bound, also gives the required area. "
					+ "Default: " + format(AnalysisSettings.DEFAULTS.areaBoundsSquareMeters()) + ".");
			return comments;
		}

		@StringGetter(WAIT_BOUNDS)
		public String getWaitBoundsMinutes() {
			return format(waitBoundsMinutes);
		}

		/** Takes comma-separated numbers; {@link #checkConsistency} checks their count and order. */
		@StringSetter(WAIT_BOUNDS)
		public void setWaitBoundsMinutes(String waitBoundsMinutes) {
			this.waitBoundsMinutes = parse(name(WAIT_BOUNDS), waitBoundsMinutes);
		}

		@StringGetter(AREA_BOUNDS)
		public String getAreaBoundsSquareMeters() {
			return format(areaBoundsSquareMeters);
		}

		/** Takes comma-separated numbers; {@link #checkConsistency} checks their count and order. */
		@StringSetter(AREA_BOUNDS)
		public void setAreaBoundsSquareMeters(String areaBoundsSquareMeters) {
			this.areaBoundsSquareMeters = parse(name(AREA_BOUNDS), areaBoundsSquareMeters);
		}

		public int getPeakWindowMinutes() {
			return peakWindowMinutes;
		}

		public void setPeakWindowMinutes(int peakWindowMinutes) {
			this.peakWindowMinutes = peakWindowMinutes;
		}

		public int getBinMinutes() {
			return binMinutes;
		}

		public void setBinMinutes(int binMinutes) {
			this.binMinutes = binMinutes;
		}

		public String getModeShiftBaselineTrips() {
			return modeShiftBaselineTrips;
		}

		public void setModeShiftBaselineTrips(String modeShiftBaselineTrips) {
			this.modeShiftBaselineTrips = modeShiftBaselineTrips;
		}

		/**
		 * Resolves {@code modeShiftBaselineTrips} against {@code configContext}, the location of the config file, or null if
		 * there is none (blank is none).
		 */
		public URL getModeShiftBaselineTripsURL(URL configContext) {
			return modeShiftBaselineTrips == null || modeShiftBaselineTrips.isBlank() ? null
					: getInputFileURL(configContext, modeShiftBaselineTrips.trim());
		}

		/** The bounds (5, strictly ascending or descending, above 0) and the bin (a divisor of 60); bean validation checks the peak window. */
		@Override
		protected void checkConsistency(Config config) {
			super.checkConsistency(config);
			AnalysisSettings.checkBounds(name(WAIT_BOUNDS), waitBoundsMinutes, true);
			AnalysisSettings.checkBounds(name(AREA_BOUNDS), areaBoundsSquareMeters, false);
			AnalysisSettings.checkBin(name("binMinutes"), binMinutes);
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
	 * had settings. {@link DashboardSettings#of} turns it into the settings the dashboard module takes. {@link #checkConsistency}
	 * checks the values and names the parameter if one is wrong. The breakpoints keep {@code @StringGetter}/{@code @StringSetter}
	 * methods for the reason given at {@link EvaluationParameterSet}.
	 */
	public static final class DashboardParameterSet extends ReflectiveConfigGroup {

		public static final String TYPE = "dashboard";

		private static final String WAITING_BREAKPOINTS = "waitingBreakpoints";

		@Parameter
		@Comment("Whether a run with SimWrapper gets the cable car dashboard. Default: " + DashboardSettings.DEFAULT_ENABLED + ".")
		private boolean enabled = DashboardSettings.DEFAULTS.enabled();

		@Parameter
		@Comment("Zoom of the flow map of the Riders tab, " + DashboardSettings.MIN_ZOOM + " to " + DashboardSettings.MAX_ZOOM
				+ ". Default: " + DashboardSettings.DEFAULT_FLOW_MAP_ZOOM + ".")
		@Min(DashboardSettings.MIN_ZOOM)
		@Max(DashboardSettings.MAX_ZOOM)
		private int flowMapZoom = DashboardSettings.DEFAULTS.flowMapZoom();

		@Parameter
		@Comment("Radius in metres of the dots of the waiting points of the Live tab, " + (long) DashboardSettings.MIN_RADIUS + " to "
				+ (long) DashboardSettings.MAX_RADIUS + " (the largest the view accepts). Default: "
				+ (long) DashboardSettings.DEFAULT_WAITING_RADIUS_METERS + ".")
		private double waitingRadiusMeters = DashboardSettings.DEFAULTS.waitingRadiusMeters();

		private List<Double> waitingBreakpoints = DashboardSettings.DEFAULTS.waitingBreakpoints();

		@Parameter
		@Comment("Color of the cable car in the pt network view, #RRGGBB. Default: " + DashboardSettings.DEFAULT_CABLECAR_COLOR + ".")
		private String cablecarColor = DashboardSettings.DEFAULTS.cablecarColor();

		@Parameter
		@Comment("Color of the other pt lines in the pt network view, #RRGGBB. Default: " + DashboardSettings.DEFAULT_OTHER_PT_COLOR + ".")
		private String otherPtColor = DashboardSettings.DEFAULTS.otherPtColor();

		public DashboardParameterSet() {
			super(TYPE);
		}

		/** The comment of the breakpoints; the other parameters have theirs in {@code @Comment}. */
		@Override
		public Map<String, String> getComments() {
			Map<String, String> comments = super.getComments();
			comments.put(WAITING_BREAKPOINTS, "The numbers of waiting people that separate the four colors of the waiting points: "
					+ DashboardSettings.BREAKPOINTS + " values, comma-separated, strictly ascending, above 0. Default: "
					+ EvaluationParameterSet.format(DashboardSettings.DEFAULTS.waitingBreakpoints()) + ".");
			return comments;
		}

		public boolean isEnabled() {
			return enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		public int getFlowMapZoom() {
			return flowMapZoom;
		}

		public void setFlowMapZoom(int flowMapZoom) {
			this.flowMapZoom = flowMapZoom;
		}

		public double getWaitingRadiusMeters() {
			return waitingRadiusMeters;
		}

		public void setWaitingRadiusMeters(double waitingRadiusMeters) {
			this.waitingRadiusMeters = waitingRadiusMeters;
		}

		@StringGetter(WAITING_BREAKPOINTS)
		public String getWaitingBreakpoints() {
			return EvaluationParameterSet.format(waitingBreakpoints);
		}

		/** Takes comma-separated numbers; {@link #checkConsistency} checks their count and order. */
		@StringSetter(WAITING_BREAKPOINTS)
		public void setWaitingBreakpoints(String waitingBreakpoints) {
			this.waitingBreakpoints = EvaluationParameterSet.parse(name(WAITING_BREAKPOINTS), waitingBreakpoints);
		}

		public String getCablecarColor() {
			return cablecarColor;
		}

		public void setCablecarColor(String cablecarColor) {
			this.cablecarColor = cablecarColor;
		}

		public String getOtherPtColor() {
			return otherPtColor;
		}

		public void setOtherPtColor(String otherPtColor) {
			this.otherPtColor = otherPtColor;
		}

		/** The radius, the breakpoints and the colors; bean validation checks the zoom. */
		@Override
		protected void checkConsistency(Config config) {
			super.checkConsistency(config);
			DashboardSettings.checkRadius(name("waitingRadiusMeters"), waitingRadiusMeters);
			DashboardSettings.checkBreakpoints(name(WAITING_BREAKPOINTS), waitingBreakpoints);
			DashboardSettings.checkColor(name("cablecarColor"), cablecarColor);
			DashboardSettings.checkColor(name("otherPtColor"), otherPtColor);
		}

		List<Double> breakpoints() {
			return waitingBreakpoints;
		}

		private static String name(String parameter) {
			return GROUP_NAME + "." + TYPE + "." + parameter;
		}
	}
}
