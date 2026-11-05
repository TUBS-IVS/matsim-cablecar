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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.io.CablecarWriterXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarPresets;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CdfPoint;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Constant;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Empirical;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Gamma;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Geometry;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.PointVertex;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.StationVertex;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Technology;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Triangular;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Truncation;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.QSimConfigGroup;
import org.matsim.testcases.MatsimTestUtils;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import ch.sbb.matsim.routing.pt.raptor.RaptorStaticConfig;

class CablecarScenarioValidatorTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private Config config;
	private CablecarSpecification spec;

	private String file() {
		return ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile();
	}

	private void init() throws MalformedURLException {
		config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml");
		spec = CablecarReaderXMLv1.read(Path.of(file()).toUri().toURL());
	}

	private static CablecarSpecification with(CablecarSpecification s, List<ProfileSpec> profiles, List<SharingRule> rules,
			List<Line> lines) {
		return new CablecarSpecification(s.geoAnchor(), s.cabinTypes(), profiles, rules, s.stations(), lines, s.technologies());
	}

	private static List<ProfileSpec> replaceProfile(CablecarSpecification s, String id, ProfileSpec replacement) {
		return s.profiles().stream().map(p -> p.id().equals(id) ? replacement : p).toList();
	}

	private static CablecarSpecification mapRoute(CablecarSpecification s, String routeId, UnaryOperator<Route> f) {
		List<Line> lines = s.lines().stream().map(l -> new Line(l.id(), l.cabinTypeId(), l.technology(), l.sections(),
				l.routes().stream().map(r -> r.id().equals(routeId) ? f.apply(r) : r).toList())).toList();
		return with(s, s.profiles(), s.sharingRules(), lines);
	}

	private static CablecarSpecification mapStop(CablecarSpecification s, String routeId, String station, UnaryOperator<RouteStop> f) {
		return mapRoute(s, routeId, r -> new Route(r.id(), r.firstDeparture(), r.lastDeparture(), r.headwaySeconds(),
				r.stops().stream().map(st -> st.stationId().equals(station) ? f.apply(st) : st).toList()));
	}

	private static CablecarSpecification mapSection(CablecarSpecification s, String sectionId, UnaryOperator<Section> f) {
		List<Line> lines = s.lines().stream().map(l -> new Line(l.id(), l.cabinTypeId(), l.technology(),
				l.sections().stream().map(x -> x.id().equals(sectionId) ? f.apply(x) : x).toList(), l.routes())).toList();
		return with(s, s.profiles(), s.sharingRules(), lines);
	}

	private static RouteStop stop(RouteStop s, double alightingClose, OptionalDouble open, OptionalDouble close,
			OptionalDouble rope, Optional<String> alightingProfile, Optional<String> boardingProfile,
			Optional<String> sharingRule, OptionalDouble area) {
		return new RouteStop(s.stationId(), alightingClose, open, close, rope, alightingProfile, boardingProfile, sharingRule, area);
	}

	private static RouteStop withoutBoardingProfile(RouteStop s) {
		return stop(s, s.alightingClose(), s.boardingOpen(), s.boardingClose(), s.ropeCoupling(), s.alightingProfile(),
				Optional.empty(), s.sharingRule(), s.waitingAreaSquareMeters());
	}

	private static RouteStop withoutAlightingProfile(RouteStop s) {
		return stop(s, s.alightingClose(), s.boardingOpen(), s.boardingClose(), s.ropeCoupling(), Optional.empty(),
				s.boardingProfile(), s.sharingRule(), s.waitingAreaSquareMeters());
	}

	private static RouteStop withRule(RouteStop s, String rule) {
		return stop(s, s.alightingClose(), s.boardingOpen(), s.boardingClose(), s.ropeCoupling(), s.alightingProfile(),
				s.boardingProfile(), Optional.of(rule), s.waitingAreaSquareMeters());
	}

	private static RouteStop withArea(RouteStop s, double area) {
		return stop(s, s.alightingClose(), s.boardingOpen(), s.boardingClose(), s.ropeCoupling(), s.alightingProfile(),
				s.boardingProfile(), s.sharingRule(), OptionalDouble.of(area));
	}

	private static RouteStop withClose(RouteStop s, double close) {
		return stop(s, s.alightingClose(), s.boardingOpen(), OptionalDouble.of(close), s.ropeCoupling(), s.alightingProfile(),
				s.boardingProfile(), s.sharingRule(), s.waitingAreaSquareMeters());
	}

	private static RouteStop withWindow(RouteStop s, double alightingClose, double open, double close, double rope) {
		return stop(s, alightingClose, OptionalDouble.of(open), OptionalDouble.of(close), OptionalDouble.of(rope),
				s.alightingProfile(), s.boardingProfile(), s.sharingRule(), s.waitingAreaSquareMeters());
	}

	private static RouteStop withBoardingAttributes(RouteStop s) {
		return withWindow(withBoardingProfile(s), s.alightingClose(), 0, 12, 16);
	}

	private static RouteStop withBoardingProfile(RouteStop s) {
		return stop(s, s.alightingClose(), s.boardingOpen(), s.boardingClose(), s.ropeCoupling(), s.alightingProfile(),
				Optional.of("board"), s.sharingRule(), s.waitingAreaSquareMeters());
	}

	/**
	 * Writes the specification to the config's file, calls addCablecars on the base scenario, asserts that it fails
	 * with a validation exception and that the scenario holds no cable car element, and returns the problems.
	 */
	private List<ValidationProblem> problemsOfAddCablecars() {
		CablecarWriterXMLv1.write(spec, file());
		Scenario scenario = CreateCablecarGridExample.createBaseScenario(config);
		CablecarValidationException[] caught = new CablecarValidationException[1];
		assertThatThrownBy(() -> {
			try {
				CablecarSupplyBuilder.addCablecars(scenario);
			} catch (CablecarValidationException e) {
				caught[0] = e;
				throw e;
			}
		}).isInstanceOf(CablecarValidationException.class);
		assertThat(scenario.getNetwork().getLinks().keySet()).noneMatch(id -> id.toString().startsWith("cc_"));
		assertThat(scenario.getNetwork().getNodes().keySet()).noneMatch(id -> id.toString().startsWith("cc_"));
		assertThat(scenario.getTransitSchedule().getTransitLines().keySet()).noneMatch(id -> id.toString().startsWith("cc_"));
		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
		return caught[0].problems();
	}

	private void assertOnly(Code code, String location) {
		List<ValidationProblem> problems = problemsOfAddCablecars();
		assertThat(problems).extracting(ValidationProblem::code).containsOnly(code);
		assertThat(problems).extracting(ValidationProblem::location).contains(location);
	}

	@Test
	void geoTransformIsReportedForAnUnknownCrsWithoutAnchorAndWhileOutputsAreOn() throws Exception {
		init();
		CablecarSpecification noAnchor = new CablecarSpecification(null, spec.cabinTypes(), spec.profiles(),
				spec.sharingRules(), spec.stations(), spec.lines(), spec.technologies());
		config.global().setCoordinateSystem("Atlantis");

		List<ValidationProblem> problems = CablecarScenarioValidator.validate(config, noAnchor);
		assertThat(problems).extracting(ValidationProblem::code).containsExactly(Code.GEO_TRANSFORM);
		assertThat(problems.get(0).message()).contains("geoAnchor").contains("switch the outputs off");

		config.global().setCoordinateSystem(null);
		assertThat(CablecarScenarioValidator.validate(config, noAnchor)).extracting(ValidationProblem::message)
				.singleElement().asString().contains("no coordinate system is set");
		config.global().setCoordinateSystem("Atlantis");

		// an anchor, a known CRS, or both outputs off make it fine
		assertThat(CablecarScenarioValidator.validate(config, spec)).isEmpty();
		config.global().setCoordinateSystem("EPSG:25832");
		assertThat(CablecarScenarioValidator.validate(config, noAnchor)).isEmpty();
		config.global().setCoordinateSystem("Atlantis");
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		group.setWriteGeometry(false);
		group.setWriteAnalysisInterval(0);
		assertThat(CablecarScenarioValidator.validate(config, noAnchor)).isEmpty();
	}

	@Test
	void validGridHasNoProblems() throws Exception {
		init();
		assertThat(CablecarScenarioValidator.validate(config, spec)).isEmpty();
		CablecarScenarioValidator.requireValid(List.of());
	}

	@Test
	void validGridHasNoWarnings() throws Exception {
		init();
		assertThat(CablecarScenarioValidator.warnings(spec)).isEmpty();
	}

	@Test
	void aBoardingWindowTooShortForAFullCabinIsOnlyAWarning() throws Exception {
		init();
		// capacity 10 x longest boarding 2.0 s = 20 s does not fit into a window of 12 s
		spec = mapStop(spec, "AC", "A", s -> withWindow(s, s.alightingClose(), 0, 12, 16));

		assertThat(CablecarScenarioValidator.warnings(spec)).singleElement().satisfies(w -> {
			assertThat(w.code()).isEqualTo(Code.BOARDING_BUDGET);
			assertThat(w.location()).isEqualTo("route AC, stop A");
			assertThat(w.message()).isEqualTo("capacity 10 x longest boarding 2.0 s = 20.0 s exceeds the boarding window of "
					+ "12.0 s, so a full cabin cannot board");
		});
		assertThat(CablecarScenarioValidator.validate(config, spec)).isEmpty();
	}

	@Test
	void aBoardingWindowOfExactlyAFullCabinHasNoWarning() throws Exception {
		init();
		spec = mapStop(spec, "AC", "A", s -> withWindow(s, s.alightingClose(), 0, 20, 24));
		assertThat(CablecarScenarioValidator.warnings(spec)).isEmpty();
	}

	@Test
	void theShortWindowsOfTheS3FixtureAreWarnedAbout() {
		CablecarSpecification s3 = CablecarReaderXMLv1.read(getClass().getResource("/cablecar/fixture-s3.xml"));
		assertThat(CablecarScenarioValidator.warnings(s3)).extracting(ValidationProblem::code, ValidationProblem::location)
				.containsExactly(tuple(Code.BOARDING_BUDGET, "route AB, stop A"));
	}

	@Test
	void anUnboundedBoardingProfileHasNoBudgetWarning() throws Exception {
		init();
		spec = with(spec, replaceProfile(spec, "board", new Gamma("board", 2.0, 0.5, Optional.empty())), spec.sharingRules(),
				spec.lines());
		spec = mapStop(spec, "AC", "A", s -> withWindow(s, s.alightingClose(), 0, 12, 16));
		assertThat(CablecarScenarioValidator.warnings(spec)).isEmpty();
	}

	@Test
	void budgetsAcceptWindowsThatFitWithinTheTolerance() throws Exception {
		init();
		// capacity 10 x constant 0.9 s is 9.000000000000002 s in floating point; the 9 s windows still fit (K1)
		spec = with(spec, replaceProfile(spec, "alight", new Constant("alight", 0.9)), spec.sharingRules(), spec.lines());
		spec = with(spec, replaceProfile(spec, "board", new Constant("board", 0.9)), spec.sharingRules(), spec.lines());
		spec = mapStop(spec, "AC", "B", s -> withWindow(s, 9, 9, 18, 22));

		assertThat(CablecarScenarioValidator.validate(config, spec)).extracting(ValidationProblem::code)
				.doesNotContain(Code.ALIGHTING_BUDGET, Code.BOARDING_BUDGET);
		assertThat(CablecarScenarioValidator.warnings(spec)).extracting(ValidationProblem::code)
				.doesNotContain(Code.BOARDING_BUDGET, Code.BOARDING_SUPPORT);

		// 10 x 0.17 s is 1.7000000000000002 s in floating point, one ulp above the window of 1.7 s
		spec = with(spec, replaceProfile(spec, "alight", new Constant("alight", 0.17)), spec.sharingRules(), spec.lines());
		spec = with(spec, replaceProfile(spec, "board", new Constant("board", 0.17)), spec.sharingRules(), spec.lines());
		spec = mapStop(spec, "AC", "B", s -> withWindow(s, 1.7, 1.7, 3.4, 4));
		assertThat(CablecarScenarioValidator.validate(config, spec)).extracting(ValidationProblem::code)
				.doesNotContain(Code.ALIGHTING_BUDGET, Code.BOARDING_BUDGET);
		assertThat(CablecarScenarioValidator.warnings(spec)).extracting(ValidationProblem::code)
				.doesNotContain(Code.BOARDING_BUDGET, Code.BOARDING_SUPPORT);

		// a window short of the need by 1e-6 s is beyond the tolerance and still fails
		spec = mapStop(spec, "AC", "B", s -> withWindow(s, 1.7 - 1e-6, 1.7 - 1e-6, 3.4, 4));
		assertThat(CablecarScenarioValidator.validate(config, spec)).extracting(ValidationProblem::code)
				.contains(Code.ALIGHTING_BUDGET);
	}

	@Test
	void startTimeAfterTheFirstCabinArrivalIsAProblem() throws Exception {
		init();
		// the routes depart at 06:00:00 and their boardingClose at the first stop is 24 s, so the first arrival is 21576 s
		config.qsim().setStartTime(21576);
		assertThat(CablecarScenarioValidator.validate(config, spec)).isEmpty();

		config.qsim().setStartTime(21577);
		assertThat(CablecarScenarioValidator.validate(config, spec)).singleElement().satisfies(p -> {
			assertThat(p.code()).isEqualTo(Code.START_TIME);
			assertThat(p.location()).isEqualTo("config qsim");
			// both routes arrive at their first stop at 21576 s, so both are named
			assertThat(p.message()).contains("route AC, stop A").contains("route CA, stop C");
		});
	}

	@Test
	void undefinedStartTimeIsAccepted() throws Exception {
		init();
		// the pt-tutorial config defines a start time and setStartTime cannot undefine it, so a fresh qsim group is used
		config.getModules().put(QSimConfigGroup.GROUP_NAME, new QSimConfigGroup());
		assertThat(config.qsim().getStartTime().isUndefined()).isTrue();
		assertThat(CablecarScenarioValidator.validate(config, spec)).isEmpty();
	}

	@Test
	void truncationOutsideTheSupportIsAProblem() throws Exception {
		init();
		spec = with(spec, replaceProfile(spec, "board", new Triangular("board", 1, 1.5, 2, Optional.of(new Truncation(3, 4)))),
				spec.sharingRules(), spec.lines());
		assertThat(CablecarScenarioValidator.validate(config, spec)).singleElement().satisfies(p -> {
			assertThat(p.code()).isEqualTo(Code.TRUNCATION);
			assertThat(p.location()).isEqualTo("profile board");
		});
	}

	@Test
	void truncationInsideTheSupportIsAccepted() throws Exception {
		init();
		spec = with(spec, replaceProfile(spec, "board", new Triangular("board", 1, 1.5, 2, Optional.of(new Truncation(1.2, 1.8)))),
				spec.sharingRules(), spec.lines());
		assertThat(CablecarScenarioValidator.validate(config, spec)).isEmpty();
	}

	@Test
	void empiricalTruncationOutsideItsPointsIsAProblem() throws Exception {
		init();
		// the points span 1..3, so a truncation from 4 to 5 has no probability
		List<CdfPoint> points = List.of(new CdfPoint(1, 0), new CdfPoint(2, 0.5), new CdfPoint(3, 1));
		spec = with(spec, replaceProfile(spec, "board", new Empirical("board", points, Optional.of(new Truncation(4, 5)))),
				spec.sharingRules(), spec.lines());
		assertThat(CablecarScenarioValidator.validate(config, spec)).singleElement().satisfies(p -> {
			assertThat(p.code()).isEqualTo(Code.TRUNCATION);
			assertThat(p.location()).isEqualTo("profile board");
		});
	}

	@Test
	void truncationFarInTheTailIsAProblem() throws Exception {
		init();
		// Gamma(2, 0.1) at 10 and 11 is at x / scale = 100 and 110, where F rounds to 1.0 for both, so the mass is exactly 0
		spec = with(spec, replaceProfile(spec, "board", new Gamma("board", 2.0, 0.1, Optional.of(new Truncation(10, 11)))),
				spec.sharingRules(), spec.lines());
		assertThat(CablecarScenarioValidator.validate(config, spec)).singleElement().satisfies(p -> {
			assertThat(p.code()).isEqualTo(Code.TRUNCATION);
			assertThat(p.location()).isEqualTo("profile board");
		});
	}

	@Test
	void invalidTriangularParametersAreProblemsNotExceptions() throws Exception {
		init();
		// min 2 > mode 1
		spec = with(spec, replaceProfile(spec, "board", new Triangular("board", 2, 1, 3, Optional.empty())), spec.sharingRules(),
				spec.lines());
		assertThat(CablecarScenarioValidator.validate(config, spec)).singleElement().satisfies(p -> {
			assertThat(p.code()).isEqualTo(Code.PROFILE_PARAMETERS);
			assertThat(p.location()).isEqualTo("profile board");
			assertThat(p.message()).contains("mode");
		});
	}

	@Test
	void gammaShapeOfZeroIsAProblemNotAnException() throws Exception {
		init();
		spec = with(spec, replaceProfile(spec, "board", new Gamma("board", 0.0, 1.0, Optional.of(new Truncation(0.5, 5)))),
				spec.sharingRules(), spec.lines());
		assertThat(CablecarScenarioValidator.validate(config, spec)).singleElement().satisfies(p -> {
			assertThat(p.code()).isEqualTo(Code.PROFILE_PARAMETERS);
			assertThat(p.location()).isEqualTo("profile board");
			assertThat(p.message()).contains("shape");
		});
	}

	/**
	 * The validator checks an empirical profile itself, as the reader does for a file: a specification built in code gets
	 * a PROFILE_PARAMETERS problem, not an exception or a silent pass.
	 */
	@Test
	void invalidEmpiricalPointsAreProblemsNotExceptions() throws Exception {
		init();
		CablecarSpecification valid = spec;
		Map<List<CdfPoint>, String> invalid = Map.of(
				List.of(), "at least two points",
				List.of(new CdfPoint(1, 0)), "at least two points",
				List.of(new CdfPoint(1, 0), new CdfPoint(2, 0.9)), "probability 0 and the last probability 1",
				List.of(new CdfPoint(1, 0), new CdfPoint(3, 0.6), new CdfPoint(2, 1)), "increase in value and in probability",
				List.of(new CdfPoint(1, 0), new CdfPoint(2, 0.6), new CdfPoint(3, 0.4), new CdfPoint(4, 1)),
				"increase in value and in probability",
				List.of(new CdfPoint(1, 0), new CdfPoint(Double.NaN, 0.5), new CdfPoint(3, 1)), "finite");
		invalid.forEach((points, message) -> {
			spec = with(valid, replaceProfile(valid, "board", new Empirical("board", points, Optional.empty())), valid.sharingRules(),
					valid.lines());
			assertThat(CablecarScenarioValidator.validate(config, spec)).as("points %s", points).singleElement().satisfies(p -> {
				assertThat(p.code()).isEqualTo(Code.PROFILE_PARAMETERS);
				assertThat(p.location()).isEqualTo("profile board");
				assertThat(p.message()).contains(message);
			});
		});
	}

	@Test
	void missingReferenceFails() throws Exception {
		init();
		spec = mapStop(spec, "AC", "B", CablecarScenarioValidatorTest::withoutBoardingProfile);
		assertOnly(Code.MISSING_REFERENCE, "route AC, stop B");
	}

	@Test
	void missingAlightingProfileFails() throws Exception {
		init();
		spec = mapStop(spec, "AC", "C", CablecarScenarioValidatorTest::withoutAlightingProfile);
		assertOnly(Code.MISSING_REFERENCE, "route AC, stop C");
	}

	@Test
	void alightingBudgetFails() throws Exception {
		init();
		spec = with(spec, replaceProfile(spec, "alight", new Triangular("alight", 0.6, 0.9, 1.5, Optional.empty())),
				spec.sharingRules(), spec.lines());
		assertOnly(Code.ALIGHTING_BUDGET, "route AC, stop B");
	}

	@Test
	void boardingSupportFails() throws Exception {
		init();
		// the boarding windows of the grid are 24 s
		spec = with(spec, replaceProfile(spec, "board", new Triangular("board", 1.0, 1.4, 25.0, Optional.empty())),
				spec.sharingRules(), spec.lines());
		assertOnly(Code.BOARDING_SUPPORT, "route AC, stop B");
	}

	@Test
	void unboundedProfileFails() throws Exception {
		init();
		spec = with(spec, replaceProfile(spec, "alight", new Gamma("alight", 2.0, 0.5, Optional.empty())), spec.sharingRules(),
				spec.lines());
		assertOnly(Code.UNBOUNDED_PROFILE, "profile alight");
	}

	@Test
	void unboundedBoardingProfileReportsOnlyUnbounded() throws Exception {
		init();
		spec = with(spec, replaceProfile(spec, "board", new Gamma("board", 2.0, 0.5, Optional.empty())), spec.sharingRules(),
				spec.lines());
		assertOnly(Code.UNBOUNDED_PROFILE, "profile board");
	}

	@Test
	void nonPositiveDurationFails() throws Exception {
		init();
		spec = with(spec, replaceProfile(spec, "board", new Triangular("board", 0.0, 1.4, 2.0, Optional.empty())),
				spec.sharingRules(), spec.lines());
		assertOnly(Code.NON_POSITIVE_DURATION, "profile board");
	}

	@Test
	void windowOrderFails() throws Exception {
		init();
		spec = mapStop(spec, "AC", "B", s -> withWindow(s, 12, 8, 20, 24));
		assertOnly(Code.WINDOW_ORDER, "route AC, stop B");
	}

	@Test
	void boardingAtTheLastStopFails() throws Exception {
		init();
		spec = mapStop(spec, "AC", "C", CablecarScenarioValidatorTest::withBoardingAttributes);
		assertOnly(Code.WINDOW_ORDER, "route AC, stop C");
	}

	@Test
	void negativeOrFractionalStationTimesAreProblems() throws Exception {
		init();
		List<CablecarSpecification.Station> stations = spec.stations().stream()
				.map(s -> s.id().equals("A") ? new CablecarSpecification.Station("A", s.name(), s.x(), s.y(), s.z(), -5, 2.5) : s)
				.toList();
		CablecarSpecification bad = new CablecarSpecification(spec.geoAnchor(), spec.cabinTypes(), spec.profiles(),
				spec.sharingRules(), stations, spec.lines(), spec.technologies());
		assertThat(CablecarScenarioValidator.validateSpecification(bad)).extracting(ValidationProblem::code, ValidationProblem::location)
				.containsExactly(tuple(Code.ACCESS_TIME, "station A"), tuple(Code.ACCESS_TIME, "station A"));
		assertThat(CablecarScenarioValidator.validateSpecification(spec)).isEmpty();
	}

	@Test
	void fractionalOffsetFails() throws Exception {
		init();
		spec = mapStop(spec, "AC", "A", s -> withClose(s, 12.5));
		assertOnly(Code.WHOLE_SECONDS, "route AC, stop A");
	}

	@Test
	void lastDepartureBeforeFirstFails() throws Exception {
		init();
		spec = mapRoute(spec, "AC", r -> new Route(r.id(), r.lastDeparture(), r.firstDeparture(), r.headwaySeconds(), r.stops()));
		assertOnly(Code.WHOLE_SECONDS, "route AC");
	}

	@Test
	void nonPositiveHeadwayFails() throws Exception {
		init();
		spec = mapRoute(spec, "AC", r -> new Route(r.id(), r.firstDeparture(), r.lastDeparture(), 0, r.stops()));
		assertOnly(Code.HEADWAY, "route AC");
	}

	/** A line runs at one headway all day, as its cabins share one rope: routes with different headways are a HEADWAY problem. */
	@Test
	void routesOfALineAtDifferentHeadwaysFail() throws Exception {
		init();
		spec = mapRoute(spec, "CA", r -> new Route(r.id(), r.firstDeparture(), r.lastDeparture(), 20, r.stops()));
		assertOnly(Code.HEADWAY, "line L1");
		assertThat(problemsOfAddCablecars()).singleElement().satisfies(p -> assertThat(p.message()).contains("one headway")
				.contains("route AC 12 s").contains("route CA 20 s"));
	}

	/** A line has one route per direction, from its first to its last station: a second one is a ROUTE_DIRECTION problem. */
	@Test
	void twoRoutesInOneDirectionFail() throws Exception {
		init();
		Line line = spec.lines().get(0);
		Route ac = line.routes().get(0);
		Route again = new Route("AC2", ac.firstDeparture(), ac.lastDeparture(), ac.headwaySeconds(), ac.stops());
		spec = with(spec, spec.profiles(), spec.sharingRules(), List.of(new Line(line.id(), line.cabinTypeId(), line.technology(),
				line.sections(), List.of(ac, line.routes().get(1), again))));
		assertOnly(Code.ROUTE_DIRECTION, "line L1");
		assertThat(problemsOfAddCablecars()).singleElement().satisfies(p -> assertThat(p.message())
				.contains("one route per direction").contains("AC, AC2").contains("from A to C"));
	}

	@Test
	void nonPositiveTravelTimeFails() throws Exception {
		init();
		spec = mapSection(spec, "BC", s -> new Section(s.id(), s.fromStation(), s.toStation(), 0, s.distanceMeters(), s.geometry()));
		assertOnly(Code.TRAVEL_TIME, "line L1, section BC");
	}

	private static CablecarSpecification withTechnology(CablecarSpecification s, String id) {
		List<Line> lines = s.lines().stream()
				.map(l -> new Line(l.id(), l.cabinTypeId(), Optional.of(id), l.sections(), l.routes())).toList();
		return with(s, s.profiles(), s.sharingRules(), lines);
	}

	/** Spec part 2: a section time that contradicts the rope speed of the line's technology stops the run, naming the fitting time. */
	@Test
	void aTravelTimeThatContradictsTheRopeSpeedOfTheTechnologyFails() throws Exception {
		init();
		// the grid line names no technology, so it is not checked
		assertThat(CablecarPresets.ropeSpeedMps(spec, spec.lines().get(0))).isEmpty();
		assertThat(CablecarScenarioValidator.travelTimeProblems(spec, spec.lines().get(0))).isEmpty();
		// AB: 240 s for 1540 m, at 6 m/s 257 s; BC: 240 s for the beeline of 1486.6 m, at 6 m/s 248 s
		spec = withTechnology(spec, "MDG");
		assertOnly(Code.TRAVEL_TIME, "line L1, section AB");
		assertThat(problemsOfAddCablecars()).filteredOn(p -> p.location().equals("line L1, section AB")).singleElement()
				.satisfies(p -> assertThat(p.message()).contains("travelTimeSeconds 240 ").contains("6.0 m/s").contains("'MDG'")
						.contains("1540 m").contains("257 s"));
	}

	/** Within 1 s of length over rope speed passes, on both sides of it. */
	@Test
	void aTravelTimeWithinOneSecondOfLengthOverRopeSpeedPasses() throws Exception {
		init();
		spec = mapSection(withTechnology(spec, "MDG"), "BC",
				s -> new Section(s.id(), s.fromStation(), s.toStation(), 248, s.distanceMeters(), s.geometry()));
		for (double ab : List.of(256.0, 257.0)) { // 1540 / 6 = 256.7
			CablecarSpecification fitting = mapSection(spec, "AB",
					s -> new Section(s.id(), s.fromStation(), s.toStation(), ab, s.distanceMeters(), s.geometry()));
			assertThat(CablecarScenarioValidator.validateSpecification(fitting)).noneMatch(p -> p.code() == Code.TRAVEL_TIME);
		}
		CablecarSpecification off = mapSection(spec, "AB",
				s -> new Section(s.id(), s.fromStation(), s.toStation(), 258, s.distanceMeters(), s.geometry()));
		assertThat(CablecarScenarioValidator.validateSpecification(off)).extracting(ValidationProblem::location)
				.containsExactly("line L1, section AB");
		// the tolerance is inclusive: 1500 m at 6 m/s are 250 s, and 249 s and 251 s are exactly 1 s off
		for (double exactlyOneOff : List.of(249.0, 251.0)) {
			CablecarSpecification edge = mapSection(spec, "AB",
					s -> new Section(s.id(), s.fromStation(), s.toStation(), exactlyOneOff, OptionalDouble.of(1500), s.geometry()));
			assertThat(CablecarScenarioValidator.validateSpecification(edge)).as("%s s", exactlyOneOff).noneMatch(p -> p.code() == Code.TRAVEL_TIME);
		}
		for (double beyond : List.of(248.0, 252.0)) {
			CablecarSpecification edge = mapSection(spec, "AB",
					s -> new Section(s.id(), s.fromStation(), s.toStation(), beyond, OptionalDouble.of(1500), s.geometry()));
			assertThat(CablecarScenarioValidator.validateSpecification(edge)).as("%s s", beyond).extracting(ValidationProblem::location)
					.containsExactly("line L1, section AB");
		}
	}

	/** A technology rope speed that is not above 0 is the expansion's problem (TECHNOLOGY); the rule does not divide by it. */
	@Test
	void aRopeSpeedThatIsNotPositiveGivesNoTravelTimeProblem() throws Exception {
		init();
		Technology stopped = new Technology("stopped", Optional.empty(), OptionalInt.of(8), OptionalDouble.of(8), OptionalDouble.of(0),
				Optional.empty(), Optional.empty(), OptionalDouble.empty());
		CablecarSpecification onIt = withTechnology(spec, "stopped");
		CablecarSpecification withStopped = new CablecarSpecification(onIt.geoAnchor(), onIt.cabinTypes(), onIt.profiles(),
				onIt.sharingRules(), onIt.stations(), onIt.lines(), List.of(stopped));
		assertThat(CablecarPresets.ropeSpeedMps(withStopped, withStopped.lines().get(0))).hasValue(0.0);
		assertThat(CablecarScenarioValidator.travelTimeProblems(withStopped, withStopped.lines().get(0))).isEmpty();
	}

	/** Review focus 4: a section without distanceMeters is measured along its geometry, as the expansion measures it. */
	@Test
	void aSectionWithOnlyAGeometryIsCheckedAgainstTheGeometryLength() throws Exception {
		init();
		spec = mapSection(withTechnology(spec, "MDG"), "BC",
				s -> new Section(s.id(), s.fromStation(), s.toStation(), 248, s.distanceMeters(), s.geometry()));
		// A (1050, 2000) to (1050, 2500) to B (2500, 2500): 1950 m, 325 s at 6 m/s; the beeline of 1533.8 m would take 256 s
		Geometry bent = new Geometry(List.of(new StationVertex("A"),
				new PointVertex(1050, 2500, OptionalDouble.empty(), OptionalDouble.empty()), new StationVertex("B")));
		CablecarSpecification alongGeometry = mapSection(spec, "AB",
				s -> new Section(s.id(), s.fromStation(), s.toStation(), 325, OptionalDouble.empty(), Optional.of(bent)));
		assertThat(CablecarScenarioValidator.validateSpecification(alongGeometry)).noneMatch(p -> p.code() == Code.TRAVEL_TIME);
		CablecarSpecification beeline = mapSection(spec, "AB",
				s -> new Section(s.id(), s.fromStation(), s.toStation(), 256, OptionalDouble.empty(), Optional.of(bent)));
		assertThat(CablecarScenarioValidator.validateSpecification(beeline)).extracting(ValidationProblem::location)
				.containsExactly("line L1, section AB");
	}

	@Test
	void routeWithOneStopFails() throws Exception {
		init();
		spec = mapRoute(spec, "AC", r -> new Route(r.id(), r.firstDeparture(), r.lastDeparture(), r.headwaySeconds(),
				List.of(r.stops().get(0))));
		List<ValidationProblem> problems = CablecarScenarioValidator.validate(config, spec);
		assertThat(problems).anyMatch(p -> p.code() == Code.WINDOW_ORDER && p.location().equals("route AC"));
	}

	@Test
	void firstDepartureBeforeBoardingCloseFails() throws Exception {
		init();
		spec = mapRoute(spec, "AC", r -> new Route(r.id(), 5, 3605, r.headwaySeconds(), r.stops()));
		// the cabin arrives at -19 s, which is not before a start time of -100 s
		config.qsim().setStartTime(-100);
		assertOnly(Code.WINDOW_ORDER, "route AC, stop A");
	}

	@Test
	void sharingRuleAboveCapacityFails() throws Exception {
		init();
		List<SharingRule> rules = new ArrayList<>(spec.sharingRules());
		rules.add(new SharingRule("big", 12, 5, 20));
		spec = with(spec, spec.profiles(), rules, spec.lines());
		spec = mapStop(spec, "AC", "A", s -> withRule(s, "big"));
		assertOnly(Code.SHARING_RULE, "route AC, stop A");
	}

	@Test
	void sharingRuleThresholdsFail() throws Exception {
		init();
		spec = with(spec, spec.profiles(), List.of(new SharingRule("leisure", 2, 8, 8)), spec.lines());
		assertOnly(Code.SHARING_RULE, "sharingRule leisure");
	}

	@Test
	void sharingRuleOnStopWithoutBoardingFails() throws Exception {
		init();
		spec = mapStop(spec, "AC", "C", s -> withRule(s, "leisure"));
		assertOnly(Code.SHARING_RULE, "route AC, stop C");
	}

	@Test
	void sharingRuleRangesFail() throws Exception {
		init();
		spec = with(spec, spec.profiles(), List.of(new SharingRule("leisure", 0, -1, 20)), spec.lines());
		List<ValidationProblem> problems = problemsOfAddCablecars();
		assertThat(problems).hasSize(2).allMatch(p -> p.code() == Code.SHARING_RULE && p.location().equals("sharingRule leisure"));
	}

	@Test
	void waitingAreaAtTerminusFails() throws Exception {
		init();
		spec = mapStop(spec, "AC", "C", s -> withArea(s, 30));
		assertOnly(Code.WAITING_AREA, "route AC, stop C");
	}

	@Test
	void nonPositiveWaitingAreaFails() throws Exception {
		init();
		spec = mapStop(spec, "AC", "A", s -> withArea(s, 0));
		assertOnly(Code.WAITING_AREA, "route AC, stop A");
	}

	private static RouteStop withWaitingArea(RouteStop s, int capacity, double walkInSeconds) {
		return new RouteStop(s.stationId(), s.alightingClose(), s.boardingOpen(), s.boardingClose(), s.ropeCoupling(),
				s.alightingProfile(), s.boardingProfile(), s.sharingRule(), s.waitingAreaSquareMeters(),
				OptionalInt.of(capacity), walkInSeconds);
	}

	@Test
	void autoWithoutAreaIsAProblemAndASmallCapacityWarns() throws Exception {
		init();
		// auto at stop B, which gives no area: the expansion cannot resolve it
		Path file = Path.of(file());
		String text = Files.readString(file, StandardCharsets.UTF_8);
		String b = "alightingProfile=\"alight\" boardingProfile=\"board\"/>";
		assertThat(text).contains(b);
		Files.writeString(file, text.replace(b, "alightingProfile=\"alight\" boardingProfile=\"board\" waitingAreaCapacity=\"auto\"/>"),
				StandardCharsets.UTF_8);
		URL url = file.toUri().toURL();
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOfSatisfying(CablecarValidationException.class,
				e -> assertThat(e.problems()).extracting(ValidationProblem::code, ValidationProblem::location)
						.containsExactly(tuple(Code.WAITING_AREA, "line L1, route AC, stop B"),
								tuple(Code.WAITING_AREA, "line L1, route CA, stop B")));

		// 5 persons cannot fill a 10-seat cabin: only a warning
		spec = mapStop(spec, "AC", "A", s -> withWaitingArea(s, 5, 10));
		assertThat(CablecarScenarioValidator.warnings(spec)).singleElement().satisfies(w -> {
			assertThat(w.code()).isEqualTo(Code.WAITING_AREA);
			assertThat(w.location()).isEqualTo("route AC, stop A");
			assertThat(w.message()).isEqualTo("waitingAreaCapacity 5 is below the cabin capacity 10, so a cabin can never fill");
		});
		assertThat(CablecarScenarioValidator.validate(config, spec)).isEmpty();
		spec = mapStop(spec, "AC", "A", s -> withWaitingArea(s, 10, 0));
		assertThat(CablecarScenarioValidator.warnings(spec)).isEmpty();
	}

	@Test
	void waitingAreaCapacityAndWalkInRangesFail() throws Exception {
		init();
		spec = mapStop(spec, "AC", "A", s -> withWaitingArea(s, 0, -1));
		spec = mapStop(spec, "AC", "C", s -> withWaitingArea(s, 20, 10));
		List<ValidationProblem> problems = CablecarScenarioValidator.validateSpecification(spec);
		assertThat(problems).extracting(ValidationProblem::code, ValidationProblem::location, ValidationProblem::message)
				.containsExactly(
						tuple(Code.WAITING_AREA, "route AC, stop A", "waitingAreaCapacity must be at least 1, but is 0"),
						tuple(Code.WAITING_AREA, "route AC, stop A", "walkInSeconds must be finite and not negative, but is -1.0"),
						tuple(Code.WAITING_AREA, "route AC, stop C",
								"a waiting area capacity is given, but the stop does not board"));
	}

	@Test
	void walkInSecondsMustBeFinite() throws Exception {
		init();
		for (double walkIn : new double[] { Double.NaN, Double.POSITIVE_INFINITY }) {
			CablecarSpecification s = mapStop(spec, "AC", "A", st -> withWaitingArea(st, 20, walkIn));
			assertThat(CablecarScenarioValidator.validateSpecification(s))
					.extracting(ValidationProblem::code, ValidationProblem::location, ValidationProblem::message)
					.containsExactly(tuple(Code.WAITING_AREA, "route AC, stop A",
							"walkInSeconds must be finite and not negative, but is " + walkIn));
		}
	}

	@Test
	void cablecarNotDeterministicFails() throws Exception {
		init();
		ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class).setDeterministicServiceModes(Set.of());
		assertOnly(Code.NOT_DETERMINISTIC, "config SBBPt");
		assertThat(CablecarScenarioValidator.validateConfig(config).get(0).message()).contains("SBBPt.deterministicServiceModes");
	}

	@Test
	void adaptiveTransferCalculationIsAProblem() throws Exception {
		init();
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class)
				.setTransferCalculation(RaptorStaticConfig.RaptorTransferCalculation.Adaptive);
		assertOnly(Code.TRANSFER_CALCULATION, "config swissRailRaptor");
		assertThat(CablecarScenarioValidator.validateConfig(config).get(0).message()).contains("Initial");
	}

	@Test
	void adaptiveTransferCalculationInAnUntypedGroupIsAProblem() throws Exception {
		init();
		// as read from a config file when SwissRailRaptorConfigGroup is not registered
		ConfigGroup untyped = new ConfigGroup(SwissRailRaptorConfigGroup.GROUP);
		untyped.addParam("transferCalculation", "Adaptive");
		config.addModule(untyped);
		assertThat(config.getModules().get(SwissRailRaptorConfigGroup.GROUP)).isNotInstanceOf(SwissRailRaptorConfigGroup.class);
		assertOnly(Code.TRANSFER_CALCULATION, "config swissRailRaptor");
		assertThat(CablecarScenarioValidator.validateConfig(config).get(0).message()).contains("Adaptive");
	}

	@Test
	void unregisteredSbbGroupFails() {
		Config bare = ConfigUtils.createConfig();
		assertThat(CablecarScenarioValidator.validateConfig(bare)).extracting(ValidationProblem::code)
				.contains(Code.NOT_DETERMINISTIC);
	}

	@Test
	void timeStepOtherThanOneSecondFails() throws Exception {
		init();
		config.qsim().setTimeStepSize(0.5);
		assertOnly(Code.TIME_STEP, "config qsim");
	}

	@Test
	void dsimFails() throws Exception {
		init();
		config.controller().setMobsim("dsim");
		assertOnly(Code.MOBSIM, "config controller");
	}

	@Test
	void threadsFail() throws Exception {
		init();
		config.qsim().setNumberOfThreads(4);
		assertOnly(Code.THREADS, "config qsim");
	}

	/**
	 * §11.2: a cablecar.sampleSize other than qsim.flowCapFactor is a warning, and capacity learning with companions is
	 * refused. The range of the sample size is checked by the config group (CablecarConfigGroupTest).
	 */
	@Test
	void sampleSizeChecks() throws Exception {
		init();
		CablecarConfigGroup cablecar = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		assertThat(cablecar.getSampleSize()).isEqualTo(1.0);
		assertThat(CablecarScenarioValidator.validateConfig(config)).isEmpty();
		assertThat(CablecarScenarioValidator.sampleSizeWarnings(config)).isEmpty();

		// a 10 % qsim without companions runs, with a warning
		config.qsim().setFlowCapFactor(0.1);
		config.qsim().setStorageCapFactor(0.1);
		assertThat(CablecarScenarioValidator.validateConfig(config)).isEmpty();
		assertThat(CablecarScenarioValidator.sampleSizeWarnings(config)).singleElement().satisfies(w -> {
			assertThat(w.code()).isEqualTo(Code.SAMPLE_SIZE);
			assertThat(w.location()).isEqualTo("config cablecar");
		});
		cablecar.setSampleSize(0.1);
		assertThat(CablecarScenarioValidator.validateConfig(config)).isEmpty();
		assertThat(CablecarScenarioValidator.sampleSizeWarnings(config)).isEmpty();

		// OccupancyTracker sees real riders only: no capacity learning with companions
		cablecar.setSampleSize(0.1);
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(true);
		assertOnly(Code.SAMPLE_SIZE, "config cablecar");
		cablecar.setSampleSize(1.0);
		assertThat(CablecarScenarioValidator.validateConfig(config)).isEmpty();
		cablecar.setSampleSize(CablecarConfigGroup.MIN_SAMPLE_SIZE);
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(false);
		assertThat(CablecarScenarioValidator.validateConfig(config)).isEmpty();
	}

	/** Both settings are read by name from groups loaded without their registered classes. */
	@Test
	void sampleSizeChecksReadUntypedGroups() throws Exception {
		init();
		config.removeModule(CablecarConfigGroup.GROUP_NAME);
		config.removeModule(SwissRailRaptorConfigGroup.GROUP);
		ConfigGroup cablecar = new ConfigGroup(CablecarConfigGroup.GROUP_NAME);
		cablecar.addParam("sampleSize", "0.1");
		config.addModule(cablecar);
		ConfigGroup raptor = new ConfigGroup(SwissRailRaptorConfigGroup.GROUP);
		raptor.addParam("useCapacityConstraints", "true");
		config.addModule(raptor);
		assertThat(config.getModules().get(CablecarConfigGroup.GROUP_NAME)).isNotInstanceOf(CablecarConfigGroup.class);

		assertThat(CablecarScenarioValidator.validateConfig(config)).extracting(ValidationProblem::code)
				.containsExactly(Code.SAMPLE_SIZE);
		assertThat(CablecarScenarioValidator.validateConfig(config).get(0).message()).contains("useCapacityConstraints");
		assertThat(CablecarScenarioValidator.sampleSizeWarnings(config)).extracting(ValidationProblem::code)
				.containsExactly(Code.SAMPLE_SIZE);

		raptor.addParam("useCapacityConstraints", "false");
		assertThat(CablecarScenarioValidator.validateConfig(config)).isEmpty();
		// the range is the config group's: once the group is typed, the consistency check refuses the value
		cablecar.addParam("sampleSize", "0.0001");
		assertThat(CablecarScenarioValidator.validateConfig(config)).isEmpty();
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		assertThatThrownBy(config::checkConsistency).hasMessageContaining("cablecar.sampleSize").hasMessageContaining("0.001");
	}

	@Test
	void transitOffFails() throws Exception {
		init();
		config.transit().setUsingTransitInMobsim(false);
		assertOnly(Code.TRANSIT_OFF, "config transit");
	}

	@Test
	void passengerModeFails() throws Exception {
		init();
		config.transit().setTransitModes(Set.of("pt", "cablecar"));
		assertOnly(Code.PASSENGER_MODE, "config transit");
	}

	@Test
	void mainModeFails() throws Exception {
		init();
		config.qsim().setMainModes(Set.of("car", "cablecar"));
		assertOnly(Code.MAIN_MODE, "config qsim");
	}

	@Test
	void allProblemsAreReportedTogether() throws Exception {
		init();
		config.qsim().setTimeStepSize(0.5);
		spec = mapStop(spec, "AC", "B", CablecarScenarioValidatorTest::withoutBoardingProfile);
		List<ValidationProblem> problems = problemsOfAddCablecars();
		assertThat(problems).extracting(ValidationProblem::code).containsExactlyInAnyOrder(Code.TIME_STEP, Code.MISSING_REFERENCE);
		CablecarValidationException e = new CablecarValidationException(problems);
		assertThat(e.getMessage().lines().toList()).hasSize(2).contains(
				"MISSING_REFERENCE at route AC, stop B: a stop that boards needs a boardingProfile");
	}
}
