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

package org.matsim.contrib.cablecar.specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.io.CablecarWriterXMLv1;
import org.matsim.contrib.cablecar.io.RawCablecarFile;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Technology;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.contrib.cablecar.supply.CablecarValidationException;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.testcases.MatsimTestUtils;

/** The expansion of technologies into an explicit specification (design section 7, B6). */
class CablecarPresetsTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private static final String STATIONS = """
			<station id="S" name="South" x="0" y="0"/>
			<station id="M" name="Middle" x="0" y="1606"/>
			<station id="N" name="North" x="0" y="3847"/>
			""";

	/** The line of design section 7.1: a technology and distances only. */
	private static String line(String lineAttributes, String routeAttributes) {
		return """
				<line id="L1" %s>
					<section id="SM" from="S" to="M" distanceMeters="1606"/>
					<section id="MN" from="M" to="N" distanceMeters="2241"/>
					<route id="SN" firstDeparture="06:00:00" lastDeparture="20:00:00"%s>
						<stop station="S"/>
						<stop station="M"/>
						<stop station="N"/>
					</route>
					<route id="NS" firstDeparture="06:00:00" lastDeparture="20:00:00"%s>
						<stop station="N"/>
						<stop station="M"/>
						<stop station="S"/>
					</route>
				</line>
				""".formatted(lineAttributes, routeAttributes, routeAttributes);
	}

	private RawCablecarFile raw(String name, String definitions, String line) throws IOException {
		String text = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<cablecar>\n" + definitions + STATIONS + line
				+ "</cablecar>\n";
		File file = new File(utils.getOutputDirectory() + name);
		Files.writeString(file.toPath(), text, StandardCharsets.UTF_8);
		return CablecarReaderXMLv1.readRaw(url(file));
	}

	private static URL url(File file) {
		try {
			return file.toURI().toURL();
		} catch (MalformedURLException e) {
			throw new IllegalStateException(e);
		}
	}

	private CablecarSpecification mdg() throws IOException {
		return CablecarPresets.expand(raw("mdg.xml", "", line("technology=\"MDG\"", "")));
	}

	@Test
	void builtInsHaveTheTableValues() {
		Map<String, Technology> b = CablecarPresets.builtIns();
		assertThat(b.keySet()).containsExactly("MDG", "BDG", "TDG", "TDG_TRI");
		int[] capacity = { 8, 15, 35, 20 };
		double[] headway = { 8, 12, 21, 9 };
		double[] speed = { 6.0, 7.0, 7.5, 7.5 };
		int i = 0;
		for (Technology t : b.values()) {
			assertThat(t.capacity()).hasValue(capacity[i]);
			assertThat(t.headwaySeconds()).hasValue(headway[i]);
			assertThat(t.ropeSpeedMps()).hasValue(speed[i]);
			assertThat(t.ropeCouplingSeconds()).hasValue(4.0);
			i++;
		}
	}

	@Test
	void mdgLineExpandsToTheTableValues() throws IOException {
		CablecarSpecification spec = mdg();
		Line line = spec.lines().get(0);
		assertThat(line.technology()).contains("MDG");
		assertThat(line.cabinTypeId()).isEqualTo("MDG");
		assertThat(spec.cabinType("MDG").capacity()).isEqualTo(8);
		assertThat(line.sections().get(0).travelTimeSeconds()).isEqualTo(268.0); // ceil(1606 / 6)
		assertThat(line.sections().get(1).travelTimeSeconds()).isEqualTo(374.0); // ceil(2241 / 6)
		for (Route route : line.routes()) {
			assertThat(route.headwaySeconds()).isEqualTo(8.0);
			RouteStop first = route.stops().get(0);
			assertThat(first.alightingClose()).isZero();
			assertThat(first.boardingOpen()).hasValue(0.0);
			assertThat(first.boardingClose()).hasValue(16.0);
			assertThat(first.ropeCoupling()).hasValue(20.0);
			assertThat(first.boardingProfile()).contains("v1-board");
			assertThat(first.alightingProfile()).isEmpty();
			RouteStop middle = route.stops().get(1);
			assertThat(middle.alightingClose()).isEqualTo(10.0);
			assertThat(middle.boardingOpen()).hasValue(10.0);
			assertThat(middle.boardingClose()).hasValue(26.0);
			assertThat(middle.ropeCoupling()).hasValue(30.0);
			assertThat(middle.alightingProfile()).contains("v1-alight");
			assertThat(middle.boardingProfile()).contains("v1-board");
			RouteStop last = route.stops().get(2);
			assertThat(last.alightingClose()).isEqualTo(10.0);
			assertThat(last.boardingOpen()).isEmpty();
			assertThat(last.boardingClose()).isEmpty();
			assertThat(last.ropeCoupling()).isEmpty();
			assertThat(last.alightingProfile()).contains("v1-alight");
			assertThat(last.boardingProfile()).isEmpty();
		}
		assertThat(spec.profile("v1-board")).isEqualTo(
				new CablecarSpecification.Triangular("v1-board", 1.0, 1.4, 2.0, Optional.empty()));
		assertThat(spec.profile("v1-alight")).isEqualTo(
				new CablecarSpecification.Triangular("v1-alight", 0.6, 0.9, 1.2, Optional.empty()));
		assertThat(spec.technologies()).containsExactly(CablecarPresets.builtIns().get("MDG"));
	}

	@Test
	void explicitAttributesWin() throws IOException {
		String line = """
				<line id="L1" technology="MDG">
					<section id="SM" from="S" to="M" travelTimeSeconds="100" distanceMeters="1606"/>
					<section id="MN" from="M" to="N" distanceMeters="2241"/>
					<route id="SN" firstDeparture="06:00:00" lastDeparture="20:00:00" headwaySeconds="12">
						<stop station="S"/>
						<stop station="M" boardingClose="24"/>
						<stop station="N" alightingClose="14"/>
					</route>
				</line>
				""";
		Line l = CablecarPresets.expand(raw("explicit.xml", "", line)).lines().get(0);
		Route route = l.routes().get(0);
		assertThat(route.headwaySeconds()).isEqualTo(12.0);
		assertThat(l.sections().get(0).travelTimeSeconds()).isEqualTo(100.0);
		assertThat(l.sections().get(1).travelTimeSeconds()).isEqualTo(374.0);
		RouteStop middle = route.stops().get(1);
		assertThat(middle.boardingClose()).hasValue(24.0);
		assertThat(middle.boardingOpen()).hasValue(10.0);
		assertThat(middle.ropeCoupling()).hasValue(28.0); // the boarding close plus the 4 s coupling
		assertThat(route.stops().get(2).alightingClose()).isEqualTo(14.0);
	}

	@Test
	void windowsFollowTheEffectiveCapacity() throws IOException {
		CablecarSpecification spec = CablecarPresets.expand(raw("six.xml", "<cabinType id=\"cabin6\" capacity=\"6\"/>\n",
				line("technology=\"MDG\" cabinType=\"cabin6\"", "")));
		Line line = spec.lines().get(0);
		assertThat(line.cabinTypeId()).isEqualTo("cabin6");
		assertThat(spec.cabinTypes()).extracting(CablecarSpecification.CabinType::id).containsExactly("cabin6");
		RouteStop first = line.routes().get(0).stops().get(0);
		RouteStop middle = line.routes().get(0).stops().get(1);
		assertThat(first.boardingClose()).hasValue(12.0); // ceil(6 x 2.0)
		assertThat(middle.alightingClose()).isEqualTo(8.0); // ceil(6 x 1.2) = ceil(7.2)
		assertThat(middle.boardingClose()).hasValue(20.0);
	}

	@Test
	void basedOnInheritsAndOverrides() throws IOException {
		String technology = "<technology id=\"small\" basedOn=\"MDG\" capacity=\"4\" headwaySeconds=\"6\"/>\n";
		CablecarSpecification spec = CablecarPresets.expand(raw("based.xml", technology, line("technology=\"small\"", "")));
		Line line = spec.lines().get(0);
		assertThat(spec.cabinType("small").capacity()).isEqualTo(4);
		assertThat(line.routes().get(0).headwaySeconds()).isEqualTo(6.0);
		assertThat(line.sections().get(0).travelTimeSeconds()).isEqualTo(268.0); // the rope speed of MDG
		assertThat(line.routes().get(0).stops().get(0).boardingClose()).hasValue(8.0); // ceil(4 x 2.0)
		assertThat(line.routes().get(0).stops().get(0).ropeCoupling()).hasValue(12.0);
		assertThat(spec.technologies()).extracting(Technology::id).containsExactly("small", "MDG");
	}

	@Test
	void aFileTechnologyReplacesTheBuiltIn() throws IOException {
		String definitions = """
				<serviceTimeProfile id="b" type="constant" value="1.0"/>
				<serviceTimeProfile id="a" type="constant" value="0.5"/>
				<technology id="MDG" capacity="10" headwaySeconds="10" ropeSpeedMps="5" boardingProfile="b"
					alightingProfile="a" ropeCouplingSeconds="2"/>
				""";
		CablecarSpecification spec = CablecarPresets.expand(raw("replace.xml", definitions, line("technology=\"MDG\"", "")));
		Line line = spec.lines().get(0);
		assertThat(spec.cabinType("MDG").capacity()).isEqualTo(10);
		assertThat(line.routes().get(0).headwaySeconds()).isEqualTo(10.0);
		assertThat(line.sections().get(0).travelTimeSeconds()).isEqualTo(322.0); // ceil(1606 / 5)
		RouteStop first = line.routes().get(0).stops().get(0);
		assertThat(first.boardingClose()).hasValue(10.0);
		assertThat(first.ropeCoupling()).hasValue(12.0);
		assertThat(line.routes().get(0).stops().get(1).alightingClose()).isEqualTo(5.0);
		assertThat(spec.technologies()).extracting(Technology::id).containsExactly("MDG");
		assertThat(spec.profiles()).extracting(CablecarSpecification.ProfileSpec::id).containsExactly("b", "a");
	}

	@Test
	void aProfileOfTheFileWithABuiltInIdIsKept() throws IOException {
		String definitions = "<serviceTimeProfile id=\"v1-board\" type=\"constant\" value=\"1.5\"/>\n";
		CablecarSpecification spec = CablecarPresets.expand(raw("own-profile.xml", definitions, line("technology=\"MDG\"", "")));
		assertThat(spec.profile("v1-board")).isEqualTo(new CablecarSpecification.Constant("v1-board", 1.5));
		assertThat(spec.profile("v1-alight")).isNotNull();
		assertThat(spec.profiles()).hasSize(2);
		assertThat(spec.lines().get(0).routes().get(0).stops().get(0).boardingClose()).hasValue(12.0); // ceil(8 x 1.5)
	}

	@Test
	void cabinsGiveTheHeadway() throws IOException {
		CablecarSpecification spec = CablecarPresets.expand(raw("cabins.xml", "", line("technology=\"MDG\" cabins=\"5\"", "")));
		// per route: arrival at M = 20 + 268, arrival at the last stop = 288 + 30 + 374 = 692; two routes give 1384;
		// 1384 / 5 = 276.8
		for (Route route : spec.lines().get(0).routes()) {
			assertThat(route.headwaySeconds()).isEqualTo(277.0);
		}
	}

	@Test
	void aSingleRouteLineCountsItsRouteTwice() throws IOException {
		String oneRoute = """
				<line id="L1" technology="MDG" cabins="5">
					<section id="SM" from="S" to="M" distanceMeters="1606"/>
					<section id="MN" from="M" to="N" distanceMeters="2241"/>
					<route id="SN" firstDeparture="06:00:00" lastDeparture="20:00:00">
						<stop station="S"/>
						<stop station="M"/>
						<stop station="N"/>
					</route>
				</line>
				""";
		CablecarSpecification spec = CablecarPresets.expand(raw("single.xml", "", oneRoute));
		// the route arrives at its last stop 692 s after the first (see cabinsGiveTheHeadway); its cabins come back on the
		// same rope, so the round trip is 2 x 692 = 1384 and the headway is ceil(1384 / 5) = 277
		assertThat(spec.lines().get(0).routes().get(0).headwaySeconds()).isEqualTo(277.0);
	}

	@Test
	void cabinsAndHeadwayTogetherAreAProblem() throws IOException {
		RawCablecarFile raw = raw("both.xml", "", line("technology=\"MDG\" cabins=\"5\"", " headwaySeconds=\"12\""));
		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class,
				() -> CablecarPresets.expand(raw));
		assertThat(e).isNotNull();
		assertThat(e.problems()).isNotEmpty().allSatisfy(p -> assertThat(p.code()).isEqualTo(Code.TECHNOLOGY));
		assertThat(e.problems().get(0).location()).isEqualTo("line L1");
		assertThat(e.problems().get(0).message()).contains("cabins together with headwaySeconds");
	}

	@Test
	void unknownTechnologyCycleOrMissingValueIsAProblem() throws IOException {
		CablecarValidationException unknown = catchThrowableOfType(CablecarValidationException.class,
				() -> CablecarPresets.expand(raw("unknown.xml", "", line("technology=\"XYZ\"", ""))));
		assertThat(unknown.problems()).singleElement().satisfies(p -> {
			assertThat(p.code()).isEqualTo(Code.TECHNOLOGY);
			assertThat(p.location()).isEqualTo("line L1");
			assertThat(p.message()).contains("unknown technology 'XYZ'");
		});

		String cycle = "<technology id=\"a\" basedOn=\"b\"/>\n<technology id=\"b\" basedOn=\"a\"/>\n";
		CablecarValidationException cyclic = catchThrowableOfType(CablecarValidationException.class,
				() -> CablecarPresets.expand(raw("cycle.xml", cycle, line("technology=\"a\"", ""))));
		assertThat(cyclic.problems()).extracting(ValidationProblem::code).containsOnly(Code.TECHNOLOGY);
		assertThat(cyclic.problems()).anyMatch(p -> p.message().contains("technology cycle"));

		String bare = "<technology id=\"bare\"/>\n";
		CablecarValidationException missing = catchThrowableOfType(CablecarValidationException.class,
				() -> CablecarPresets.expand(raw("bare.xml", bare, line("technology=\"bare\"", ""))));
		assertThat(missing.problems()).extracting(ValidationProblem::code).containsOnly(Code.TECHNOLOGY);
		assertThat(missing.problems()).anyMatch(p -> p.message().contains("gives no capacity"));
		assertThat(missing.problems()).anyMatch(p -> p.message().contains("gives no ropeSpeedMps"));
		assertThat(missing.problems()).anyMatch(p -> p.message().contains("gives none"));

		// a rope speed that is not above 0 would be divided by: the computed times and the TRAVEL_TIME rule
		for (String speed : List.of("0", "-6")) {
			String stopped = "<technology id=\"stopped\" basedOn=\"MDG\" ropeSpeedMps=\"" + speed + "\"/>\n";
			CablecarValidationException zero = catchThrowableOfType(CablecarValidationException.class,
					() -> CablecarPresets.expand(raw("stopped" + speed + ".xml", stopped, line("technology=\"stopped\"", ""))));
			assertThat(zero.problems()).extracting(ValidationProblem::code).containsOnly(Code.TECHNOLOGY);
			assertThat(zero.problems()).filteredOn(p -> p.location().equals("technology stopped")).singleElement()
					.satisfies(p -> assertThat(p.message()).contains("ropeSpeedMps " + speed + ".0").contains("must be above 0"));
		}
	}

	/** The rope speed helper is empty, and ends, where the expansion reports the chain: a cycle or an unknown id. */
	@Test
	void theRopeSpeedOfABrokenChainIsEmpty() throws IOException {
		CablecarSpecification base = mdg();
		Line l = base.lines().get(0);
		Technology a = new Technology("a", Optional.of("b"), OptionalInt.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
				Optional.empty(), Optional.empty(), OptionalDouble.empty());
		Technology b = new Technology("b", Optional.of("a"), OptionalInt.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
				Optional.empty(), Optional.empty(), OptionalDouble.empty());
		for (String technology : List.of("a", "unknown")) {
			Line onIt = new Line(l.id(), l.cabinTypeId(), Optional.of(technology), l.sections(), l.routes());
			CablecarSpecification spec = new CablecarSpecification(base.geoAnchor(), base.cabinTypes(), base.profiles(),
					base.sharingRules(), base.stations(), List.of(onIt), List.of(a, b));
			assertThat(CablecarPresets.ropeSpeedMps(spec, onIt)).as(technology).isEmpty();
		}
		// a file technology based on itself that is no built-in is a cycle, not a continuation
		Technology self = new Technology("own", Optional.of("own"), OptionalInt.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
				Optional.empty(), Optional.empty(), OptionalDouble.empty());
		Line onSelf = new Line(l.id(), l.cabinTypeId(), Optional.of("own"), l.sections(), l.routes());
		assertThat(CablecarPresets.ropeSpeedMps(new CablecarSpecification(base.geoAnchor(), base.cabinTypes(), base.profiles(),
				base.sharingRules(), base.stations(), List.of(onSelf), List.of(self)), onSelf)).isEmpty();
	}

	@Test
	void outputCablecarXmlReadsBackToTheSameSpecification() throws IOException {
		CablecarSpecification spec = CablecarPresets.expand(raw("round.xml", "", line("technology=\"MDG\" cabins=\"5\"", "")));
		String file = utils.getOutputDirectory() + "output_cablecar.xml";
		CablecarWriterXMLv1.write(spec, file);
		assertThat(CablecarReaderXMLv1.read(url(new File(file)))).isEqualTo(spec);
		assertThat(Files.readString(new File(file).toPath())).contains("technology=\"MDG\"").contains("cabinType=\"MDG\"")
				.doesNotContain("cabins=");
	}

	@Test
	void v1FilesExpandToTheirV1Specification() {
		// literal values of the files as committed before the technologies (fefdf18)
		CablecarSpecification grid = CablecarPresets
				.expand(CablecarReaderXMLv1.readRaw(CablecarPresetsTest.class.getResource("/cablecar/grid-cablecar.xml")));
		assertThat(grid.technologies()).isEmpty();
		assertThat(grid.cabinTypes()).containsExactly(new CablecarSpecification.CabinType("cabin10", 10));
		assertThat(grid.profile("board"))
				.isEqualTo(new CablecarSpecification.Triangular("board", 1.0, 1.4, 2.0, Optional.empty()));
		Line gl = grid.lines().get(0);
		assertThat(gl.technology()).isEmpty();
		assertThat(gl.cabinTypeId()).isEqualTo("cabin10");
		assertThat(gl.sections().get(0).travelTimeSeconds()).isEqualTo(240.0);
		Route ac = gl.routes().get(0);
		assertThat(ac.headwaySeconds()).isEqualTo(12.0);
		assertThat(ac.stops().get(0).boardingClose()).hasValue(24.0);
		assertThat(ac.stops().get(0).ropeCoupling()).hasValue(28.0);
		assertThat(ac.stops().get(1).alightingClose()).isEqualTo(12.0);
		assertThat(ac.stops().get(1).ropeCoupling()).hasValue(40.0);
		assertThat(ac.stops().get(2).alightingClose()).isEqualTo(12.0);
		assertThat(ac.stops().get(2).boardingClose()).isEmpty();
		assertThat(ac.stops().get(2).ropeCoupling()).isEmpty();

		CablecarSpecification sioux = CablecarPresets
				.expand(CablecarReaderXMLv1.readRaw(CablecarPresetsTest.class.getResource("/cablecar/siouxfalls-line.xml")));
		assertThat(sioux.technologies()).isEmpty();
		assertThat(sioux.cabinTypes()).containsExactly(new CablecarSpecification.CabinType("cabin10", 10));
		assertThat(sioux.profile("alight"))
				.isEqualTo(new CablecarSpecification.Triangular("alight", 0.6, 0.9, 1.2, Optional.empty()));
		Line sl = sioux.lines().get(0);
		assertThat(sl.technology()).isEmpty();
		assertThat(sl.sections()).extracting(CablecarSpecification.Section::travelTimeSeconds).containsExactly(268.0, 374.0);
		Route sn = sl.routes().get(0);
		assertThat(sn.headwaySeconds()).isEqualTo(12.0);
		assertThat(sn.stops().get(0).boardingClose()).hasValue(24.0);
		assertThat(sn.stops().get(0).ropeCoupling()).hasValue(28.0);
		assertThat(sn.stops().get(1).boardingClose()).hasValue(36.0);
		assertThat(sn.stops().get(1).ropeCoupling()).hasValue(40.0);
		assertThat(sn.stops().get(2).alightingClose()).isEqualTo(12.0);
	}

	/** A line whose sections give no travel time; SM has a bent geometry, MN neither distance nor geometry. */
	private CablecarSpecification fallbackLine() throws IOException {
		String line = """
				<line id="L1" technology="MDG">
					<section id="SM" from="S" to="M">
						<geometry>
							<vertex station="S"/>
							<vertex x="300" y="400"/>
							<vertex x="300" y="1000" z="50"/>
							<vertex station="M"/>
						</geometry>
					</section>
					<section id="MN" from="M" to="N"/>
					<route id="SN" firstDeparture="06:00:00" lastDeparture="20:00:00">
						<stop station="S"/>
						<stop station="M"/>
						<stop station="N"/>
					</route>
				</line>
				""";
		return CablecarPresets.expand(raw("fallback.xml", "", line));
	}

	@Test
	void theDistanceFallsBackToTheLengthOfTheGeometry() throws IOException {
		// 2-D segments in vertex order, as CablecarGeometry measures them; the z of the third vertex does not count
		double length = Math.hypot(300, 400) + 600 + Math.hypot(300, 1606 - 1000);
		assertThat(fallbackLine().lines().get(0).sections().get(0).travelTimeSeconds())
				.isEqualTo(Math.ceil(length / 6.0));
	}

	@Test
	void bentSectionUsesTheOperatingDistanceAfterXmlRoundTrip() throws IOException {
		checkBentSection("", 167, 1000);
		checkBentSection("distanceMeters=\"900\"", 150, 900);
		checkBentSection("travelTimeSeconds=\"120\"", 120, 800);
	}

	private void checkBentSection(String attributes, double expectedTime, double expectedLength) throws IOException {
		String line = """
				<line id="L1" technology="MDG">
					<section id="SE" from="S" to="E" %s>
						<geometry>
							<vertex station="S"/>
							<vertex x="400" y="300"/>
							<vertex station="E"/>
						</geometry>
					</section>
					<route id="SE" firstDeparture="06:00:00" lastDeparture="06:00:08">
						<stop station="S"/>
						<stop station="E"/>
					</route>
				</line>
				""".formatted(attributes);
		var spec = CablecarPresets.expand(raw("bent.xml", "<station id=\"E\" name=\"East\" x=\"800\" y=\"0\"/>", line));
		var section = spec.lines().getFirst().sections().getFirst();
		assertThat(section.travelTimeSeconds()).isEqualTo(expectedTime);
		File output = new File(utils.getOutputDirectory(), "resolved.xml");
		CablecarWriterXMLv1.write(spec, output.getPath());
		var restored = CablecarReaderXMLv1.read(url(output));
		assertThat(restored).isEqualTo(spec);
		Scenario scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
		CablecarSupplyBuilder.build(scenario, restored);
		assertThat(scenario.getNetwork().getLinks().get(CablecarIds.link("SE", 1)).getLength()).isEqualTo(expectedLength);
	}

	@Test
	void theDistanceFallsBackToTheBeeline() throws IOException {
		assertThat(fallbackLine().lines().get(0).sections().get(1).travelTimeSeconds())
				.isEqualTo(Math.ceil((3847 - 1606) / 6.0));
	}

	/** Spec part 2: the rope speed of a line is the first on its technology chain, resolved as the expansion resolves it. */
	@Test
	void theRopeSpeedOfALineIsTheFirstOnItsTechnologyChain() throws IOException {
		CablecarSpecification builtIn = mdg();
		assertThat(CablecarPresets.ropeSpeedMps(builtIn, builtIn.lines().get(0))).hasValue(6.0);
		CablecarSpecification slow = CablecarPresets.expand(raw("slow.xml",
				"<technology id=\"slow\" basedOn=\"MDG\" ropeSpeedMps=\"4\"/>\n", line("technology=\"slow\"", "")));
		assertThat(CablecarPresets.ropeSpeedMps(slow, slow.lines().get(0))).hasValue(4.0);
		// review focus 3: a file MDG based on MDG continues with the built-in MDG
		CablecarSpecification self = CablecarPresets.expand(raw("self-speed.xml",
				"<technology id=\"MDG\" basedOn=\"MDG\" capacity=\"6\"/>\n", line("technology=\"MDG\"", "")));
		assertThat(CablecarPresets.ropeSpeedMps(self, self.lines().get(0))).hasValue(6.0);
	}

	/** The length that a computed travel time uses: distanceMeters, else the geometry, else the beeline. */
	@Test
	void theSectionLengthIsItsDistanceElseItsGeometryElseTheBeeline() throws IOException {
		CablecarSpecification fallback = fallbackLine();
		List<Section> sections = fallback.lines().get(0).sections();
		assertThat(CablecarPresets.sectionLengthMeters(fallback, sections.get(0)))
				.isCloseTo(Math.hypot(300, 400) + 600 + Math.hypot(300, 1606 - 1000), within(1e-9));
		assertThat(CablecarPresets.sectionLengthMeters(fallback, sections.get(1))).isCloseTo(3847 - 1606, within(1e-9));
		assertThat(CablecarPresets.sectionLengthMeters(fallback, new Section("X", "S", "M", 100, OptionalDouble.of(1234), Optional.empty())))
				.isEqualTo(1234.0);
		assertThat(CablecarPresets.sectionLengthMeters(fallback, new Section("Y", "S", "nowhere", 100, OptionalDouble.empty(), Optional.empty())))
				.isNaN();
	}

	@Test
	void theRoundTripOfCabinsIsTheSumOfTheSupplyBuildersLastArrivalOffsets() throws IOException {
		CablecarSpecification spec = CablecarPresets.expand(raw("supply.xml", "", line("technology=\"MDG\" cabins=\"5\"", "")));
		Scenario scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
		CablecarSupplyBuilder.build(scenario, spec);
		double roundTrip = 0;
		for (var transitLine : scenario.getTransitSchedule().getTransitLines().values()) {
			for (var route : transitLine.getRoutes().values()) {
				roundTrip += route.getStops().getLast().getArrivalOffset().seconds();
			}
		}
		assertThat(roundTrip).isEqualTo(1384.0);
		assertThat(spec.lines().get(0).routes().get(0).headwaySeconds()).isEqualTo(Math.ceil(roundTrip / 5));
	}

	@Test
	void aFileTechnologyBasedOnItsOwnBuiltInIdExtendsTheBuiltIn() throws IOException {
		String technology = "<technology id=\"MDG\" basedOn=\"MDG\" capacity=\"6\"/>\n";
		CablecarSpecification spec = CablecarPresets.expand(raw("self.xml", technology, line("technology=\"MDG\"", "")));
		Line line = spec.lines().get(0);
		assertThat(spec.cabinType("MDG").capacity()).isEqualTo(6);
		assertThat(line.routes().get(0).headwaySeconds()).isEqualTo(8.0); // from the built-in
		assertThat(line.sections().get(0).travelTimeSeconds()).isEqualTo(268.0);
		assertThat(line.routes().get(0).stops().get(0).boardingClose()).hasValue(12.0); // ceil(6 x 2.0)
		assertThat(spec.technologies()).extracting(Technology::id).containsExactly("MDG");
		assertThat(spec.profiles()).extracting(CablecarSpecification.ProfileSpec::id).contains("v1-board", "v1-alight");
		// the written file reads back to the same specification
		String file = utils.getOutputDirectory() + "self-out.xml";
		CablecarWriterXMLv1.write(spec, file);
		assertThat(CablecarReaderXMLv1.read(url(new File(file)))).isEqualTo(spec);
	}

	@Test
	void aCabinTypeWithTheTechnologyIdIsUsedEvenIfItsCapacityDiffers() throws IOException {
		RawCablecarFile raw = raw("same-id.xml", "<cabinType id=\"MDG\" capacity=\"6\"/>\n", line("technology=\"MDG\"", ""));
		List<String> warnings = new ArrayList<>();
		String loggerName = CablecarPresets.class.getName();
		LoggerContext context = (LoggerContext) LogManager.getContext(false);
		LoggerConfig loggerConfig = context.getConfiguration().getLoggerConfig(loggerName);
		AbstractAppender appender = new AbstractAppender("cablecarPresetsWarnings", null, null, true, Property.EMPTY_ARRAY) {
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
		CablecarSpecification spec;
		try {
			spec = CablecarPresets.expand(raw);
		} finally {
			loggerConfig.removeAppender(appender.getName());
			context.updateLoggers();
			appender.stop();
		}
		assertThat(warnings).singleElement().asString().contains("line L1").contains("capacity 6").contains("capacity 8");
		assertThat(spec.cabinTypes()).containsExactly(new CablecarSpecification.CabinType("MDG", 6));
		assertThat(spec.lines().get(0).routes().get(0).stops().get(0).boardingClose()).hasValue(12.0);
	}

	@Test
	void theSameMissingProfileOnTwoLinesIsReportedForBoth() throws IOException {
		String definitions = "<technology id=\"np\" capacity=\"8\" headwaySeconds=\"8\" ropeSpeedMps=\"6\" ropeCouplingSeconds=\"4\"/>\n";
		String second = line("technology=\"np\"", "").replace("id=\"L1\"", "id=\"L2\"").replace("\"SN\"", "\"SN2\"")
				.replace("\"NS\"", "\"NS2\"");
		RawCablecarFile raw = raw("np2.xml", definitions, line("technology=\"np\"", "") + second);
		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class,
				() -> CablecarPresets.expand(raw));
		assertThat(e.problems()).filteredOn(p -> p.message().contains("boardingProfile")).hasSize(2)
				.extracting(p -> p.location().split(",")[0]).containsExactly("line L1", "line L2");
	}

	@Test
	void aMissingProfileIsReportedOnceNotOncePerStop() throws IOException {
		String definitions = "<technology id=\"np\" capacity=\"8\" headwaySeconds=\"8\" ropeSpeedMps=\"6\" ropeCouplingSeconds=\"4\"/>\n";
		RawCablecarFile raw = raw("np.xml", definitions, line("technology=\"np\"", ""));
		CablecarValidationException e = catchThrowableOfType(CablecarValidationException.class,
				() -> CablecarPresets.expand(raw));
		assertThat(e.problems()).extracting(ValidationProblem::message).doesNotHaveDuplicates();
		assertThat(e.problems()).filteredOn(p -> p.message().contains("boardingProfile")).hasSize(1);
		assertThat(e.problems()).filteredOn(p -> p.message().contains("alightingProfile")).hasSize(1);
	}

	@Test
	void aLineWithoutTechnologyStillNeedsItsOperationValues() throws IOException {
		RawCablecarFile raw = raw("v1-missing.xml", "<cabinType id=\"c\" capacity=\"8\"/>\n<serviceTimeProfile id=\"p\" type=\"constant\" value=\"1\"/>\n",
				line("cabinType=\"c\"", ""));
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> CablecarPresets.expand(raw))
				.isInstanceOf(org.matsim.contrib.cablecar.io.CablecarFormatException.class)
				.hasMessageContaining("missing attribute 'travelTimeSeconds'");
	}
}
