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

package org.matsim.contrib.cablecar.supply;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareClassParameterSet;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareParameterSet;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryExporter;
import org.matsim.contrib.cablecar.service.DistributionServiceTimeModel;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CdfPoint;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Constant;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Empirical;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Gamma;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.LogNormal;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Triangular;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.utils.misc.OptionalTime;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import ch.sbb.matsim.routing.pt.raptor.RaptorStaticConfig;

/**
 * All pre-run checks of design sections 5.2, 5.7, 7.3 and 9. Every method reports all problems it finds, each with a
 * code and a location, instead of stopping at the first one.
 */
public final class CablecarScenarioValidator {

	private CablecarScenarioValidator() {
	}

	/** The problems of the configuration and of the specification together. */
	public static List<ValidationProblem> validate(Config config, CablecarSpecification spec) {
		List<ValidationProblem> problems = new ArrayList<>(validateConfig(config));
		problems.addAll(validateSpecification(spec));
		checkGeoTransform(config, spec, problems);
		checkStartTime(config, spec, problems);
		return problems;
	}

	/**
	 * A defined qsim.startTime must not be after the earliest cabin arrival at the first stop of a route. The arrival is
	 * the departure that {@link CablecarSupplyBuilder} schedules: the first departure minus the close of the first stop.
	 */
	private static void checkStartTime(Config config, CablecarSpecification spec, List<ValidationProblem> problems) {
		OptionalTime startTime = config.qsim().getStartTime();
		if (startTime.isUndefined()) {
			return;
		}
		List<String> early = new ArrayList<>();
		for (Line line : spec.lines()) {
			for (Route route : line.routes()) {
				if (route.stops().isEmpty() || route.firstDeparture() > route.lastDeparture()) {
					continue; // no cabin departs; validateSpecification reports the schedule
				}
				RouteStop first = route.stops().get(0);
				double arrival = route.firstDeparture() - CablecarSupplyBuilder.departureClose(first);
				if (arrival < startTime.seconds()) {
					early.add("route " + route.id() + ", stop " + first.stationId() + " at " + arrival + " s");
				}
			}
		}
		if (!early.isEmpty()) {
			problems.add(new ValidationProblem(Code.START_TIME, "config qsim", "qsim.startTime " + startTime.seconds()
					+ " is after the cabin arrival at the first stop of " + (early.size() == 1 ? "a route" : early.size() + " routes")
					+ ": " + String.join("; ", early)));
		}
	}

	/** The outputs need a way to WGS84: a geoAnchor, or a CRS that the TransformationFactory knows. */
	private static void checkGeoTransform(Config config, CablecarSpecification spec, List<ValidationProblem> problems) {
		ConfigGroup group = config.getModules().get(CablecarConfigGroup.GROUP_NAME);
		// without a cablecar group the defaults apply, and both outputs are on by default
		boolean writesOutputs = !(group instanceof CablecarConfigGroup cablecar)
				|| cablecar.isWriteGeometry() || cablecar.getWriteAnalysisInterval() > 0;
		if (!writesOutputs || spec.geoAnchor() != null) {
			return;
		}
		String crs = config.global().getCoordinateSystem();
		try {
			CablecarGeometryExporter.toWgs84(config, spec);
		} catch (RuntimeException e) {
			problems.add(new ValidationProblem(Code.GEO_TRANSFORM, "config global",
					(crs == null ? "no coordinate system is set (global.coordinateSystem)" : "the coordinate system '" + crs + "'")
							+ " cannot be transformed to WGS84 and cablecar.xml has no geoAnchor; add a "
							+ "geoAnchor to cablecar.xml, or switch the outputs off (cablecar.writeGeometry=false and "
							+ "cablecar.writeAnalysisInterval=0)"));
		}
	}

	/** Throws a {@link CablecarValidationException} if the list is not empty. */
	public static void requireValid(List<ValidationProblem> problems) {
		if (!problems.isEmpty()) {
			throw new CablecarValidationException(problems);
		}
	}

	/** Checks the groups that stay in charge (design section 9) for the settings a cable car needs. */
	public static List<ValidationProblem> validateConfig(Config config) {
		List<ValidationProblem> problems = new ArrayList<>();
		String mode = CablecarSupplyBuilder.MODE;

		ConfigGroup sbb = config.getModules().get(SBBTransitConfigGroup.GROUP_NAME);
		if (!(sbb instanceof SBBTransitConfigGroup sbbGroup)) {
			problems.add(new ValidationProblem(Code.NOT_DETERMINISTIC, "config SBBPt", "the config group "
					+ SBBTransitConfigGroup.GROUP_NAME + " is not registered; register SBBTransitConfigGroup and add '" + mode
					+ "' to SBBPt.deterministicServiceModes"));
		} else if (!sbbGroup.getDeterministicServiceModes().contains(mode)) {
			problems.add(new ValidationProblem(Code.NOT_DETERMINISTIC, "config SBBPt", "SBBPt.deterministicServiceModes must contain '"
					+ mode + "', but is " + sbbGroup.getDeterministicServiceModes()));
		}
		if (config.transit().getTransitModes().contains(mode)) {
			problems.add(new ValidationProblem(Code.PASSENGER_MODE, "config transit",
					"'" + mode + "' must not be a transit passenger mode, but is listed in transit.transitModes"));
		}
		if (config.qsim().getMainModes().contains(mode)) {
			problems.add(new ValidationProblem(Code.MAIN_MODE, "config qsim",
					"'" + mode + "' must not be a QSim main mode, but is listed in qsim.mainModes"));
		}
		if (config.qsim().getTimeStepSize() != 1.0) {
			problems.add(new ValidationProblem(Code.TIME_STEP, "config qsim",
					"qsim.timeStepSize must be 1, but is " + config.qsim().getTimeStepSize()));
		}
		String mobsim = config.controller().getMobsim();
		if (mobsim != null && !mobsim.equals("qsim")) {
			problems.add(new ValidationProblem(Code.MOBSIM, "config controller", "controller.mobsim must be qsim, but is " + mobsim));
		}
		if (config.qsim().getNumberOfThreads() != 1) {
			problems.add(new ValidationProblem(Code.THREADS, "config qsim",
					"qsim.numberOfThreads must be 1, but is " + config.qsim().getNumberOfThreads()));
		}
		checkSampleSize(config, problems);
		if (config.getModules().get(CablecarConfigGroup.GROUP_NAME) instanceof CablecarConfigGroup cablecar
				&& !Double.isFinite(cablecar.getOutsideWaitingUtilsPerHour())) {
			// §10.2: the rate scores every walk-in, so NaN or infinity would poison the scores
			problems.add(new ValidationProblem(Code.WAITING_AREA, "config cablecar",
					"cablecar.outsideWaitingUtilsPerHour must be finite, but is " + cablecar.getOutsideWaitingUtilsPerHour()));
		}
		if (!config.transit().isUseTransit() || !config.transit().isUsingTransitInMobsim()) {
			problems.add(new ValidationProblem(Code.TRANSIT_OFF, "config transit",
					"transit.useTransit and transit.usingTransitInMobsim must both be true, but are "
							+ config.transit().isUseTransit() + " and " + config.transit().isUsingTransitInMobsim()));
		}
		ConfigGroup raptor = config.getModules().get(SwissRailRaptorConfigGroup.GROUP);
		// a config file loaded without the registered class leaves a plain ConfigGroup, so read the parameter by name
		String transfers = raptor instanceof SwissRailRaptorConfigGroup raptorGroup
				? String.valueOf(raptorGroup.getTransferCalculation())
				: raptor == null ? null : raptor.getParams().get("transferCalculation");
		if (transfers != null && !transfers.equals(RaptorStaticConfig.RaptorTransferCalculation.Initial.name())) {
			problems.add(new ValidationProblem(Code.TRANSFER_CALCULATION, "config swissRailRaptor",
					"swissRailRaptor.transferCalculation must be Initial, because only then Raptor honours the boarding and "
							+ "alighting flags of the route stops, but is " + transfers));
		}
		problems.addAll(validateFare(config));
		return problems;
	}

	/**
	 * Checks the {@code fare} parameter set of the {@code cablecar} group: no negative money, fare classes with
	 * {@code minAge <= maxAge} and no two classes that share an age.
	 */
	public static List<ValidationProblem> validateFare(Config config) {
		List<ValidationProblem> problems = new ArrayList<>();
		ConfigGroup group = config.getModules().get(CablecarConfigGroup.GROUP_NAME);
		if (!(group instanceof CablecarConfigGroup cablecar)) {
			return problems;
		}
		FareParameterSet fare = cablecar.getFareParameters();
		String where = "config cablecar, parameter set fare";
		if (fare.getFare() < 0 || Double.isNaN(fare.getFare())) {
			problems.add(new ValidationProblem(Code.FARE, where, "fare must not be negative, but is " + fare.getFare()));
		}
		if (fare.getCablecarSurcharge() < 0 || Double.isNaN(fare.getCablecarSurcharge())) {
			problems.add(new ValidationProblem(Code.FARE, where,
					"cablecarSurcharge must not be negative, but is " + fare.getCablecarSurcharge()));
		}
		List<FareClassParameterSet> classes = fare.getFareClasses();
		for (int i = 0; i < classes.size(); i++) {
			FareClassParameterSet c = classes.get(i);
			String classWhere = where + ", fareClass " + (i + 1);
			if (c.getFare() < 0 || Double.isNaN(c.getFare())) {
				problems.add(new ValidationProblem(Code.FARE, classWhere, "fare must not be negative, but is " + c.getFare()));
			}
			if (c.getMinAge() > c.getMaxAge()) {
				problems.add(new ValidationProblem(Code.FARE, classWhere,
						"minAge (" + c.getMinAge() + ") must not be above maxAge (" + c.getMaxAge() + ")"));
			}
			for (int j = i + 1; j < classes.size(); j++) {
				FareClassParameterSet other = classes.get(j);
				if (c.getMinAge() <= other.getMaxAge() && other.getMinAge() <= c.getMaxAge()) {
					problems.add(new ValidationProblem(Code.FARE, classWhere, "the ages " + c.getMinAge() + " to " + c.getMaxAge()
							+ " overlap fareClass " + (j + 1) + " with the ages " + other.getMinAge() + " to " + other.getMaxAge()));
				}
			}
		}
		return problems;
	}

	/**
	 * §11.2: a run is allowed at any sample size, but {@code cablecar.sampleSize} must lie in
	 * [{@value CablecarConfigGroup#MIN_SAMPLE_SIZE}, 1], and capacity learning is refused below 1, because SwissRailRaptor's
	 * OccupancyTracker sees real riders only. Groups read from a file without their registered classes are plain
	 * {@link ConfigGroup}s; their parameters are read by name.
	 */
	private static void checkSampleSize(Config config, List<ValidationProblem> problems) {
		double f = sampleSize(config);
		if (!CablecarConfigGroup.isValidSampleSize(f)) {
			problems.add(new ValidationProblem(Code.SAMPLE_SIZE, "config cablecar", "cablecar.sampleSize must lie in ["
					+ CablecarConfigGroup.MIN_SAMPLE_SIZE + ", 1], but is " + f));
			return;
		}
		if (f < 1 && useCapacityConstraints(config)) {
			problems.add(new ValidationProblem(Code.SAMPLE_SIZE, "config cablecar", "cablecar.sampleSize " + f
					+ " is below 1 while swissRailRaptor.useCapacityConstraints is on; capacity learning sees real riders "
					+ "only and does not support companions"));
		}
	}

	/** {@code cablecar.sampleSize}, from a typed or a plain group; 1 without one, NaN if it cannot be read. */
	private static double sampleSize(Config config) {
		ConfigGroup group = config.getModules().get(CablecarConfigGroup.GROUP_NAME);
		if (group instanceof CablecarConfigGroup cablecar) {
			return cablecar.getSampleSize();
		}
		String value = group == null ? null : group.getParams().get("sampleSize");
		if (value == null) {
			return 1.0;
		}
		try {
			return Double.parseDouble(value.trim());
		} catch (NumberFormatException e) {
			return Double.NaN;
		}
	}

	/** {@code swissRailRaptor.useCapacityConstraints}, from a typed or a plain group; false without one. */
	private static boolean useCapacityConstraints(Config config) {
		ConfigGroup raptor = config.getModules().get(SwissRailRaptorConfigGroup.GROUP);
		if (raptor instanceof SwissRailRaptorConfigGroup rr) {
			return rr.isUseCapacityConstraints();
		}
		return raptor != null && Boolean.parseBoolean(raptor.getParams().get("useCapacityConstraints"));
	}

	/**
	 * Advice about the sample size that never stops a run: {@link Code#SAMPLE_SIZE} if {@code cablecar.sampleSize}
	 * differs from {@code qsim.flowCapFactor} (§11.2). The cable car then runs at another scale than the roads.
	 */
	public static List<ValidationProblem> sampleSizeWarnings(Config config) {
		List<ValidationProblem> warnings = new ArrayList<>();
		double f = sampleSize(config);
		if (f != config.qsim().getFlowCapFactor()) {
			warnings.add(new ValidationProblem(Code.SAMPLE_SIZE, "config cablecar", "cablecar.sampleSize " + f
					+ " differs from qsim.flowCapFactor " + config.qsim().getFlowCapFactor()));
		}
		return warnings;
	}

	/**
	 * Advice about the fare that never stops a run: {@link Code#FARE} if the surcharge is above 0 and
	 * {@code surchargeInRouting} is on while {@code swissRailRaptor.useCapacityConstraints} is on. The surcharge then
	 * stays out of routing, because OccupancyTracker would charge it into the score a second time; the money event stays,
	 * so the revenue is unchanged. {@link #validateFare} does not count it as a problem.
	 */
	public static List<ValidationProblem> fareWarnings(Config config) {
		List<ValidationProblem> warnings = new ArrayList<>();
		ConfigGroup group = config.getModules().get(CablecarConfigGroup.GROUP_NAME);
		ConfigGroup raptor = config.getModules().get(SwissRailRaptorConfigGroup.GROUP);
		if (group instanceof CablecarConfigGroup cablecar) {
			FareParameterSet fare = cablecar.getFareParameters();
			if (fare.getCablecarSurcharge() > 0 && fare.isSurchargeInRouting()
					&& raptor instanceof SwissRailRaptorConfigGroup rr && rr.isUseCapacityConstraints()) {
				warnings.add(new ValidationProblem(Code.FARE, "config cablecar, parameter set fare",
						"the cable car surcharge stays out of routing while capacity learning is on, because OccupancyTracker "
								+ "would charge it into the score a second time"));
			}
		}
		return warnings;
	}

	/** Checks the specification alone. */
	public static List<ValidationProblem> validateSpecification(CablecarSpecification spec) {
		List<ValidationProblem> problems = new ArrayList<>();
		for (ProfileSpec profile : spec.profiles()) {
			checkProfile(profile, problems);
		}
		for (SharingRule rule : spec.sharingRules()) {
			checkSharingRule(rule, problems);
		}
		for (Station station : spec.stations()) {
			checkStationTimes(station, problems);
		}
		for (Line line : spec.lines()) {
			checkLine(spec, line, problems);
		}
		return problems;
	}

	/**
	 * Advice that never stops a run: a station is normally built so that a full cabin can board, so the boarding
	 * window of a stop should last at least the capacity times the longest boarding duration. Reports
	 * {@link Code#BOARDING_BUDGET} for every stop that boards (not the last stop of a route) and has a shorter window,
	 * and {@link Code#WAITING_AREA} for every such stop whose waiting area holds fewer persons than a cabin, because a
	 * cabin could then never fill (§10.3). {@link #validate} does not count these as problems.
	 */
	public static List<ValidationProblem> warnings(CablecarSpecification spec) {
		List<ValidationProblem> warnings = new ArrayList<>();
		for (Line line : spec.lines()) {
			Optional<CabinType> cabin = spec.cabinTypes().stream().filter(c -> c.id().equals(line.cabinTypeId())).findFirst();
			if (cabin.isEmpty()) {
				continue; // validate reports the unknown cabin type
			}
			for (Route route : line.routes()) {
				List<RouteStop> stops = route.stops();
				for (RouteStop stop : stops.subList(0, Math.max(0, stops.size() - 1))) {
					String where = "route " + route.id() + ", stop " + stop.stationId();
					checkBoardingBudget(spec, cabin.get().capacity(), stop, where, warnings);
					int capacity = cabin.get().capacity();
					stop.waitingAreaCapacity().ifPresent(persons -> {
						if (persons >= 1 && persons < capacity) {
							warnings.add(new ValidationProblem(Code.WAITING_AREA, where, "waitingAreaCapacity " + persons
									+ " is below the cabin capacity " + capacity + ", so a cabin can never fill"));
						}
					});
				}
			}
		}
		return warnings;
	}

	private static void checkBoardingBudget(CablecarSpecification spec, int capacity, RouteStop stop, String where,
			List<ValidationProblem> warnings) {
		if (stop.boardingOpen().isEmpty() || stop.boardingClose().isEmpty() || stop.boardingProfile().isEmpty()) {
			return;
		}
		Optional<ProfileSpec> profile = spec.profiles().stream().filter(p -> p.id().equals(stop.boardingProfile().get())).findFirst();
		if (profile.isEmpty() || !Double.isFinite(profile.get().supportMax())) {
			return; // validate reports an unknown or unbounded profile
		}
		double needed = capacity * profile.get().supportMax();
		double window = stop.boardingClose().getAsDouble() - stop.boardingOpen().getAsDouble();
		if (needed > window + CablecarSpecification.END_TOLERANCE) {
			warnings.add(new ValidationProblem(Code.BOARDING_BUDGET, where, "capacity " + capacity + " x longest boarding "
					+ profile.get().supportMax() + " s = " + needed + " s exceeds the boarding window of " + window
					+ " s, so a full cabin cannot board"));
		}
	}

	private static void checkProfile(ProfileSpec profile, List<ValidationProblem> problems) {
		String where = "profile " + profile.id();
		Optional<String> parameters = parameterProblem(profile);
		if (profile instanceof Empirical && parameters.isPresent()) {
			// the points give the support of an empirical profile, so nothing else can be checked without valid points
			problems.add(new ValidationProblem(Code.PROFILE_PARAMETERS, where, parameters.get()));
			return;
		}
		if (!profile.bounded()) {
			problems.add(new ValidationProblem(Code.UNBOUNDED_PROFILE, where,
					"the distribution is unbounded; give it a truncation (design section 5.2)"));
		} else if (!(profile.supportMin() > 0)) {
			problems.add(new ValidationProblem(Code.NON_POSITIVE_DURATION, where,
					"service times must be positive, but the smallest possible value is " + profile.supportMin()));
		}
		if (parameters.isPresent()) {
			problems.add(new ValidationProblem(Code.PROFILE_PARAMETERS, where, parameters.get()));
			return; // the distribution cannot be built, so there is no truncation to check
		}
		// a constant has no distribution to truncate; the others need probability between the bounds (design section 5.2)
		if (!(profile instanceof Constant)) {
			double mass = DistributionServiceTimeModel.of(profile).massWithinSupport();
			if (!(mass > 0)) {
				problems.add(new ValidationProblem(Code.TRUNCATION, where, "the truncation [" + profile.supportMin() + ", "
						+ profile.supportMax() + "] has no probability under the distribution: F(max) - F(min) = " + mass));
			}
		}
	}

	/**
	 * The first parameter of the profile that the distribution cannot take, or empty if they are all valid. An empirical
	 * profile is checked here as the reader checks one from a file, so that a specification built in code gets a problem
	 * instead of an exception.
	 */
	private static Optional<String> parameterProblem(ProfileSpec profile) {
		if (profile instanceof Empirical e) {
			return empiricalProblem(e.points());
		}
		if (profile instanceof Triangular t) {
			if (!(Double.isFinite(t.min()) && Double.isFinite(t.mode()) && Double.isFinite(t.max()))) {
				return Optional.of("triangular min, mode and max must be finite, but are " + t.min() + ", " + t.mode() + " and " + t.max());
			}
			if (!(t.min() < t.max() && t.min() <= t.mode() && t.mode() <= t.max())) {
				return Optional.of("triangular parameters must satisfy min < max and min <= mode <= max, but are min " + t.min()
						+ ", mode " + t.mode() + " and max " + t.max());
			}
		} else if (profile instanceof Gamma g) {
			if (!isPositiveFinite(g.shape())) {
				return Optional.of("gamma shape must be positive and finite, but is " + g.shape());
			}
			if (!isPositiveFinite(g.scale())) {
				return Optional.of("gamma scale must be positive and finite, but is " + g.scale());
			}
		} else if (profile instanceof LogNormal l) {
			if (!Double.isFinite(l.mu())) {
				return Optional.of("lognormal mu must be finite, but is " + l.mu());
			}
			if (!isPositiveFinite(l.sigma())) {
				return Optional.of("lognormal sigma must be positive and finite, but is " + l.sigma());
			}
		}
		return Optional.empty();
	}

	/** At least two finite points, from probability 0 to 1, increasing in value and in probability. */
	private static Optional<String> empiricalProblem(List<CdfPoint> points) {
		if (points.size() < 2) {
			return Optional.of("an empirical profile needs at least two points, but has " + points.size());
		}
		for (CdfPoint p : points) {
			if (!(Double.isFinite(p.value()) && Double.isFinite(p.cumulativeProbability()))) {
				return Optional.of("empirical points must be finite, but one is (" + p.value() + ", " + p.cumulativeProbability() + ")");
			}
		}
		double first = points.getFirst().cumulativeProbability();
		double last = points.getLast().cumulativeProbability();
		if (first != 0.0 || last != 1.0) {
			return Optional.of("the first empirical point must have probability 0 and the last probability 1, but they have "
					+ first + " and " + last);
		}
		for (int i = 1; i < points.size(); i++) {
			CdfPoint before = points.get(i - 1);
			CdfPoint p = points.get(i);
			if (!(p.value() > before.value() && p.cumulativeProbability() > before.cumulativeProbability())) {
				return Optional.of("empirical points must increase in value and in probability, but (" + p.value() + ", "
						+ p.cumulativeProbability() + ") follows (" + before.value() + ", " + before.cumulativeProbability() + ")");
			}
		}
		return Optional.empty();
	}

	private static boolean isPositiveFinite(double value) {
		return value > 0 && Double.isFinite(value);
	}

	private static void checkStationTimes(Station station, List<ValidationProblem> problems) {
		String where = "station " + station.id();
		checkStationTime("accessSeconds", station.accessSeconds(), where, problems);
		checkStationTime("egressSeconds", station.egressSeconds(), where, problems);
	}

	private static void checkStationTime(String name, double value, String where, List<ValidationProblem> problems) {
		if (!(value >= 0) || !isWhole(value)) {
			problems.add(new ValidationProblem(Code.ACCESS_TIME, where,
					name + " must be a non-negative whole second, but is " + value));
		}
	}

	private static void checkSharingRule(SharingRule rule, List<ValidationProblem> problems) {
		String where = "sharingRule " + rule.id();
		if (rule.partySize() < 1) {
			problems.add(new ValidationProblem(Code.SHARING_RULE, where, "partySize must be at least 1, but is " + rule.partySize()));
		}
		if (rule.aloneUpToQueue() < 0) {
			problems.add(new ValidationProblem(Code.SHARING_RULE, where,
					"aloneUpToQueue must not be negative, but is " + rule.aloneUpToQueue()));
		}
		if (rule.fullFromQueue() <= rule.aloneUpToQueue()) {
			problems.add(new ValidationProblem(Code.SHARING_RULE, where, "fullFromQueue (" + rule.fullFromQueue()
					+ ") must be greater than aloneUpToQueue (" + rule.aloneUpToQueue() + ")"));
		}
	}

	private static void checkLine(CablecarSpecification spec, Line line, List<ValidationProblem> problems) {
		for (Section section : line.sections()) {
			String where = "line " + line.id() + ", section " + section.id();
			double time = section.travelTimeSeconds();
			if (!(time > 0)) {
				problems.add(new ValidationProblem(Code.TRAVEL_TIME, where, "travelTimeSeconds must be positive, but is " + time));
			} else if (!isWhole(time)) {
				problems.add(new ValidationProblem(Code.WHOLE_SECONDS, where, "travelTimeSeconds must be a whole second, but is " + time));
			}
		}
		Optional<CabinType> cabin = spec.cabinTypes().stream().filter(c -> c.id().equals(line.cabinTypeId())).findFirst();
		if (cabin.isEmpty()) {
			problems.add(new ValidationProblem(Code.MISSING_REFERENCE, "line " + line.id(),
					"unknown cabin type '" + line.cabinTypeId() + "'"));
		}
		for (Route route : line.routes()) {
			checkRoute(spec, line, cabin.map(CabinType::capacity), route, problems);
		}
		checkOneHeadway(line, problems);
		checkOneRoutePerDirection(line, problems);
	}

	/**
	 * A line runs at one headway all day, as a cable car runs in daily operation: its cabins share one rope. The routes
	 * whose headway is positive are compared (a headway of 0 or less is reported on its route). The check sees the
	 * headways after the expansion of technologies and {@code cabins}.
	 */
	private static void checkOneHeadway(Line line, List<ValidationProblem> problems) {
		List<Route> timed = line.routes().stream().filter(r -> r.headwaySeconds() > 0).toList();
		if (timed.stream().mapToDouble(Route::headwaySeconds).distinct().count() > 1) {
			problems.add(new ValidationProblem(Code.HEADWAY, "line " + line.id(), "a line runs at one headway all day, as its "
					+ "cabins share one rope, but its routes have " + String.join(", ", timed.stream()
							.map(r -> "route " + r.id() + " " + seconds(r.headwaySeconds()) + " s").toList())));
		}
	}

	/** A line has one route per direction, the direction being the first and the last station of the route. */
	private static void checkOneRoutePerDirection(Line line, List<ValidationProblem> problems) {
		Map<String, List<String>> byDirection = new LinkedHashMap<>();
		for (Route route : line.routes()) {
			if (route.stops().isEmpty()) {
				continue;
			}
			String direction = "from " + route.stops().getFirst().stationId() + " to " + route.stops().getLast().stationId();
			byDirection.computeIfAbsent(direction, d -> new ArrayList<>()).add(route.id());
		}
		byDirection.forEach((direction, routes) -> {
			if (routes.size() > 1) {
				problems.add(new ValidationProblem(Code.ROUTE_DIRECTION, "line " + line.id(), "a line has one route per "
						+ "direction, but the routes " + String.join(", ", routes) + " all run " + direction));
			}
		});
	}

	/** Seconds without a fraction for a whole number, as the file writes them. */
	private static String seconds(double value) {
		return value == Math.rint(value) && Math.abs(value) < 1e15 ? Long.toString((long) value) : Double.toString(value);
	}

	private static void checkRoute(CablecarSpecification spec, Line line, Optional<Integer> capacity, Route route,
			List<ValidationProblem> problems) {
		String where = "route " + route.id();
		double headway = route.headwaySeconds();
		if (!(headway > 0)) {
			problems.add(new ValidationProblem(Code.HEADWAY, where, "headwaySeconds must be positive, but is " + headway));
		} else if (!isWhole(headway)) {
			problems.add(new ValidationProblem(Code.WHOLE_SECONDS, where, "headwaySeconds must be a whole second, but is " + headway));
		}
		checkWhole("firstDeparture", route.firstDeparture(), where, problems);
		checkWhole("lastDeparture", route.lastDeparture(), where, problems);
		if (route.lastDeparture() < route.firstDeparture()) {
			problems.add(new ValidationProblem(Code.WHOLE_SECONDS, where, "lastDeparture (" + route.lastDeparture()
					+ ") is before firstDeparture (" + route.firstDeparture() + ")"));
		}

		List<RouteStop> stops = route.stops();
		if (stops.size() < 2) {
			problems.add(new ValidationProblem(Code.WINDOW_ORDER, where, "a route needs at least two stops, but has " + stops.size()));
		}
		for (int i = 0; i < stops.size(); i++) {
			RouteStop stop = stops.get(i);
			String stopWhere = where + ", stop " + stop.stationId();
			if (i > 0 && !hasSection(line, stops.get(i - 1).stationId(), stop.stationId())) {
				problems.add(new ValidationProblem(Code.MISSING_REFERENCE, stopWhere, "line " + line.id()
						+ " has no section between " + stops.get(i - 1).stationId() + " and " + stop.stationId()));
			}
			checkStop(spec, capacity, stop, i, i == stops.size() - 1, stopWhere, problems);
			if (i == 0 && stop.boardingClose().isPresent() && route.firstDeparture() < stop.boardingClose().getAsDouble()) {
				problems.add(new ValidationProblem(Code.WINDOW_ORDER, stopWhere, "firstDeparture (" + route.firstDeparture()
						+ ") is before boardingClose (" + stop.boardingClose().getAsDouble()
						+ "), so the cabin would arrive before time 0"));
			}
		}
	}

	private static void checkStop(CablecarSpecification spec, Optional<Integer> capacity, RouteStop stop, int index,
			boolean last, String where, List<ValidationProblem> problems) {
		boolean boardingAttributes = stop.boardingOpen().isPresent() || stop.boardingClose().isPresent()
				|| stop.ropeCoupling().isPresent() || stop.boardingProfile().isPresent();
		boolean boards = boardingAttributes && !last;

		checkWhole("alightingClose", stop.alightingClose(), where, problems);
		checkWhole(stop.boardingOpen(), "boardingOpen", where, problems);
		checkWhole(stop.boardingClose(), "boardingClose", where, problems);
		checkWhole(stop.ropeCoupling(), "ropeCoupling", where, problems);

		if (last && boardingAttributes) {
			problems.add(new ValidationProblem(Code.WINDOW_ORDER, where, "the last stop only alights, but has boarding attributes"));
		}
		if (stop.alightingClose() < 0) {
			problems.add(new ValidationProblem(Code.WINDOW_ORDER, where,
					"alightingClose must not be negative, but is " + stop.alightingClose()));
		}
		if (boards) {
			if (stop.boardingOpen().isEmpty() || stop.boardingClose().isEmpty()) {
				problems.add(new ValidationProblem(Code.WINDOW_ORDER, where, "a stop that boards needs boardingOpen and boardingClose"));
			} else {
				double alightingClose = stop.alightingClose();
				double open = stop.boardingOpen().getAsDouble();
				double close = stop.boardingClose().getAsDouble();
				double rope = stop.ropeCoupling().orElse(close);
				if (!(0 <= alightingClose && alightingClose <= open && open < close && close <= rope)) {
					problems.add(new ValidationProblem(Code.WINDOW_ORDER, where,
							"0 <= alightingClose <= boardingOpen < boardingClose <= ropeCoupling is violated: alightingClose="
									+ alightingClose + ", boardingOpen=" + open + ", boardingClose=" + close + ", ropeCoupling=" + rope));
				}
			}
			if (stop.boardingProfile().isEmpty()) {
				problems.add(new ValidationProblem(Code.MISSING_REFERENCE, where, "a stop that boards needs a boardingProfile"));
			}
		}

		Optional<ProfileSpec> alighting = profile(spec, stop.alightingProfile(), where, problems);
		Optional<ProfileSpec> boarding = profile(spec, stop.boardingProfile(), where, problems);
		if (index > 0 && stop.alightingProfile().isEmpty()) {
			problems.add(new ValidationProblem(Code.MISSING_REFERENCE, where, "a stop after the first needs an alightingProfile"));
		}
		if (index > 0 && alighting.isPresent() && capacity.isPresent() && Double.isFinite(alighting.get().supportMax())) {
			double needed = capacity.get() * alighting.get().supportMax();
			if (needed > stop.alightingClose() + CablecarSpecification.END_TOLERANCE) {
				problems.add(new ValidationProblem(Code.ALIGHTING_BUDGET, where, "capacity " + capacity.get() + " x longest alighting "
						+ alighting.get().supportMax() + " s = " + needed + " s exceeds alightingClose " + stop.alightingClose()));
			}
		}
		if (boards && boarding.isPresent() && Double.isFinite(boarding.get().supportMax()) && stop.boardingOpen().isPresent() && stop.boardingClose().isPresent()) {
			double window = stop.boardingClose().getAsDouble() - stop.boardingOpen().getAsDouble();
			if (boarding.get().supportMax() > window + CablecarSpecification.END_TOLERANCE) {
				problems.add(new ValidationProblem(Code.BOARDING_SUPPORT, where, "longest boarding " + boarding.get().supportMax()
						+ " s exceeds the boarding window of " + window + " s"));
			}
		}

		if (stop.sharingRule().isPresent()) {
			String ruleId = stop.sharingRule().get();
			Optional<SharingRule> rule = spec.sharingRules().stream().filter(r -> r.id().equals(ruleId)).findFirst();
			if (rule.isEmpty()) {
				problems.add(new ValidationProblem(Code.MISSING_REFERENCE, where, "unknown sharing rule '" + ruleId + "'"));
			} else {
				if (!boards) {
					problems.add(new ValidationProblem(Code.SHARING_RULE, where,
							"sharing rule '" + ruleId + "' is given, but the stop does not board"));
				}
				if (capacity.isPresent() && rule.get().partySize() > capacity.get()) {
					problems.add(new ValidationProblem(Code.SHARING_RULE, where, "partySize " + rule.get().partySize()
							+ " of sharing rule '" + ruleId + "' exceeds the cabin capacity " + capacity.get()));
				}
			}
		}
		if (stop.waitingAreaSquareMeters().isPresent()) {
			double area = stop.waitingAreaSquareMeters().getAsDouble();
			if (!boards) {
				problems.add(new ValidationProblem(Code.WAITING_AREA, where, "a waiting area is given, but the stop does not board"));
			} else if (!(area > 0)) {
				problems.add(new ValidationProblem(Code.WAITING_AREA, where, "waitingAreaSquareMeters must be positive, but is " + area));
			}
		}
		if (stop.waitingAreaCapacity().isPresent()) {
			int persons = stop.waitingAreaCapacity().getAsInt();
			if (!boards) {
				problems.add(new ValidationProblem(Code.WAITING_AREA, where, "a waiting area capacity is given, but the stop does not board"));
			} else if (persons < 1) {
				problems.add(new ValidationProblem(Code.WAITING_AREA, where, "waitingAreaCapacity must be at least 1, but is " + persons));
			}
		}
		if (!(stop.walkInSeconds() >= 0) || Double.isInfinite(stop.walkInSeconds())) {
			problems.add(new ValidationProblem(Code.WAITING_AREA, where,
					"walkInSeconds must be finite and not negative, but is " + stop.walkInSeconds()));
		}
	}

	private static Optional<ProfileSpec> profile(CablecarSpecification spec, Optional<String> id, String where,
			List<ValidationProblem> problems) {
		if (id.isEmpty()) {
			return Optional.empty();
		}
		Optional<ProfileSpec> profile = spec.profiles().stream().filter(p -> p.id().equals(id.get())).findFirst();
		if (profile.isEmpty()) {
			problems.add(new ValidationProblem(Code.MISSING_REFERENCE, where, "unknown profile '" + id.get() + "'"));
		}
		return profile;
	}

	private static boolean hasSection(Line line, String a, String b) {
		return line.sections().stream().anyMatch(s -> s.fromStation().equals(a) && s.toStation().equals(b)
				|| s.fromStation().equals(b) && s.toStation().equals(a));
	}

	private static void checkWhole(OptionalDouble value, String name, String where, List<ValidationProblem> problems) {
		if (value.isPresent()) {
			checkWhole(name, value.getAsDouble(), where, problems);
		}
	}

	private static void checkWhole(String name, double value, String where, List<ValidationProblem> problems) {
		if (!isWhole(value)) {
			problems.add(new ValidationProblem(Code.WHOLE_SECONDS, where, name + " must be a whole second, but is " + value));
		}
	}

	private static boolean isWhole(double value) {
		return Double.isFinite(value) && value == Math.rint(value);
	}
}
