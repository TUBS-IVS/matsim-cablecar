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

package org.matsim.contrib.cablecar.io;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Empirical;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Technology;
import org.matsim.testcases.MatsimTestUtils;

class CablecarXmlTest {

	/** The DOCTYPE of a version 1 file. */
	private static final String DOCTYPE = "<!DOCTYPE cablecar SYSTEM \"cablecar_v1.dtd\">";

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private static URL resource(String name) {
		return CablecarXmlTest.class.getResource("/cablecar/" + name);
	}

	private static URL fileUrl(String path) {
		try {
			return new File(path).toURI().toURL();
		} catch (MalformedURLException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Writes a variant of the grid file, with one literal text replaced, and returns its URL. */
	private URL variant(String name, String from, String to) throws IOException {
		return variant(name, new String[] { from, to });
	}

	/** Like the single replacement, with several replacements given as from/to pairs. */
	private URL variant(String name, String... pairs) throws IOException {
		String text;
		try (var in = resource("grid-cablecar.xml").openStream()) {
			text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
		}
		for (int i = 0; i < pairs.length; i += 2) {
			assertThat(text).contains(pairs[i]);
			text = text.replace(pairs[i], pairs[i + 1]);
		}
		File file = new File(utils.getOutputDirectory() + name);
		Files.writeString(file.toPath(), text, StandardCharsets.UTF_8);
		return file.toURI().toURL();
	}

	/**
	 * Like {@link #variant}, without the DOCTYPE: a v1 file as users wrote it, which the reader checks itself, element by
	 * element, instead of the DTD.
	 */
	private URL v1Variant(String name, String... pairs) throws IOException {
		String[] all = new String[pairs.length + 2];
		all[0] = DOCTYPE + "\n";
		all[1] = "";
		System.arraycopy(pairs, 0, all, 2, pairs.length);
		return variant(name, all);
	}

	@Test
	void roundTripGivesEqualSpecification() {
		CablecarSpecification first = CablecarReaderXMLv1.read(resource("grid-cablecar.xml"));
		CablecarWriterXMLv1.write(first, utils.getOutputDirectory() + "roundtrip.xml");
		assertThat(CablecarReaderXMLv1.read(fileUrl(utils.getOutputDirectory() + "roundtrip.xml"))).isEqualTo(first);
	}

	@Test
	void gridFileHasExpectedContent() {
		CablecarSpecification spec = CablecarReaderXMLv1.read(resource("grid-cablecar.xml"));
		assertThat(spec.stations()).extracting(Station::id).containsExactly("A", "B", "C");
		Line line = spec.lines().get(0);
		assertThat(line.sections()).extracting(Section::id).containsExactly("AB", "BC");
		assertThat(line.sections().get(1).geometry()).isEmpty();
		assertThat(line.routes().get(0).stops().get(1).boardingClose()).hasValue(36.0);
		assertThat(spec.profile("board").supportMax()).isEqualTo(2.0);
		assertThat(line.routes().get(0).stops().get(0).waitingAreaSquareMeters()).hasValue(60.0); // route AC at A
		assertThat(line.routes().get(1).stops().get(0).waitingAreaSquareMeters()).hasValue(40.0); // route CA at C
		assertThat(line.routes().get(0).stops().get(1).waitingAreaSquareMeters()).isEmpty();
		assertThat(spec.sharingRule("leisure")).isEqualTo(new SharingRule("leisure", 2, 5, 20));
		assertThat(line.routes()).flatExtracting(Route::stops)
				.allSatisfy(s -> assertThat(s.sharingRule()).isEmpty());
	}

	@Test
	void defaultsApply() {
		CablecarSpecification spec = CablecarReaderXMLv1.read(resource("grid-cablecar.xml"));
		Route ac = spec.lines().get(0).routes().get(0);
		assertThat(ac.stops().get(0).alightingClose()).isZero();
		assertThat(ac.firstDeparture()).isEqualTo(6 * 3600.0);
		assertThat(ac.stops().get(2).ropeCoupling()).isEmpty();
	}

	@Test
	void ropeCouplingDefaultsToBoardingClose() throws IOException {
		URL url = variant("rope.xml", " ropeCoupling=\"28\"", "");
		Route ac = CablecarReaderXMLv1.read(url).lines().get(0).routes().get(0);
		assertThat(ac.stops().get(0).ropeCoupling()).hasValue(24.0);
	}

	@Test
	void stationTimesRoundTripThroughXml() throws IOException {
		URL url = variant("times.xml", "<station id=\"B\" name=\"Middle\"", "<station id=\"B\" accessSeconds=\"60\" egressSeconds=\"30\" name=\"Middle\"");
		CablecarSpecification first = CablecarReaderXMLv1.read(url);
		assertThat(first.station("B").accessSeconds()).isEqualTo(60.0);
		assertThat(first.station("B").egressSeconds()).isEqualTo(30.0);
		CablecarWriterXMLv1.write(first, utils.getOutputDirectory() + "times-roundtrip.xml");
		assertThat(CablecarReaderXMLv1.read(fileUrl(utils.getOutputDirectory() + "times-roundtrip.xml"))).isEqualTo(first);
	}

	@Test
	void defaultStationWritesNeitherTimeAndExplicitZeroEgressIsKept() throws IOException {
		CablecarSpecification plain = CablecarReaderXMLv1.read(resource("grid-cablecar.xml"));
		CablecarWriterXMLv1.write(plain, utils.getOutputDirectory() + "plain.xml");
		String text = Files.readString(new File(utils.getOutputDirectory() + "plain.xml").toPath());
		assertThat(text).doesNotContain("accessSeconds").doesNotContain("egressSeconds");

		URL url = variant("zero-egress.xml", "<station id=\"B\" name=\"Middle\"",
				"<station id=\"B\" accessSeconds=\"60\" egressSeconds=\"0\" name=\"Middle\"");
		CablecarSpecification spec = CablecarReaderXMLv1.read(url);
		assertThat(spec.station("B").egressSeconds()).isZero();
		CablecarWriterXMLv1.write(spec, utils.getOutputDirectory() + "zero-egress-out.xml");
		String out = Files.readString(new File(utils.getOutputDirectory() + "zero-egress-out.xml").toPath());
		assertThat(out).contains("egressSeconds=\"0.0\"");
		Station b = CablecarReaderXMLv1.read(fileUrl(utils.getOutputDirectory() + "zero-egress-out.xml")).station("B");
		assertThat(b.accessSeconds()).isEqualTo(60.0);
		assertThat(b.egressSeconds()).isZero();
	}

	@Test
	void egressDefaultsToAccess() throws IOException {
		URL url = variant("access.xml", "<station id=\"B\" name=\"Middle\"", "<station id=\"B\" accessSeconds=\"45\" name=\"Middle\"");
		Station b = CablecarReaderXMLv1.read(url).station("B");
		assertThat(b.accessSeconds()).isEqualTo(45.0);
		assertThat(b.egressSeconds()).isEqualTo(45.0);
		Station a = CablecarReaderXMLv1.read(resource("grid-cablecar.xml")).station("A");
		assertThat(a.accessSeconds()).isZero();
		assertThat(a.egressSeconds()).isZero();
	}

	@Test
	void nameDefaultsToId() throws IOException {
		URL url = variant("name.xml", " name=\"Valley\"", "");
		assertThat(CablecarReaderXMLv1.read(url).station("A").name()).isEqualTo("A");
	}

	@Test
	void unknownStationFails() {
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(resource("invalid-unknown-station.xml")))
				.isInstanceOf(CablecarFormatException.class).hasMessageContaining("unknown station 'X'")
				.hasMessageContaining("route 'AC'");
	}

	@Test
	void stopsWithoutJoiningSectionFail() {
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(resource("invalid-section-order.xml")))
				.isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("no section of line 'L1' joins 'A' and 'C'");
	}

	@Test
	void geometryMustRunBetweenItsStations() {
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(resource("invalid-geometry-endpoint.xml")))
				.isInstanceOf(CablecarFormatException.class).hasMessageContaining("section 'AB'")
				.hasMessageContaining("must start at station 'A'");
	}

	@Test
	void unknownAttributeFails() throws IOException {
		URL url = v1Variant("attr.xml", "<station id=\"C\"", "<station foo=\"1\" id=\"C\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("unknown attribute 'foo'").hasMessageContaining("station 'C'");
	}

	@Test
	void unknownElementFails() throws IOException {
		URL url = v1Variant("element.xml", "<geoAnchor", "<bogus/><geoAnchor");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("unknown element 'bogus'");
	}

	@Test
	void missingAttributeFails() throws IOException {
		URL url = v1Variant("missing.xml", " capacity=\"10\"", "");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("missing attribute 'capacity'").hasMessageContaining("cabinType 'cabin10'");
	}

	@Test
	void duplicateIdFails() throws IOException {
		URL url = variant("duplicate.xml", "<station id=\"C\"", "<station id=\"B\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("duplicate station id 'B'");
	}

	@Test
	void nonIntegerSharingRuleFails() throws IOException {
		URL url = variant("sharing.xml", "partySize=\"2\"", "partySize=\"2.5\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("sharingRule 'leisure'").hasMessageContaining("'partySize'")
				.hasMessageContaining("not an integer");
	}

	@Test
	void elementsOutOfOrderFail() throws IOException {
		URL url = v1Variant("order.xml", "<station id=\"A\"", "<line id=\"L0\" cabinType=\"cabin10\"/><station id=\"A\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("element 'station' must come before 'line'");
	}

	@Test
	void routeVisitingStationTwiceFails() throws IOException {
		URL url = variant("twice.xml",
				"<stop station=\"C\" alightingClose=\"12\" alightingProfile=\"alight\"/>\n\t\t</route>\n\t\t<route id=\"CA\"",
				"<stop station=\"B\" alightingClose=\"12\"/>\n\t\t</route>\n\t\t<route id=\"CA\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("route 'AC'").hasMessageContaining("station 'B' twice");
	}

	@Test
	void supportOnStationVertexFails() throws IOException {
		URL url = variant("support.xml", "<vertex station=\"A\"/>",
				"<vertex station=\"A\"><support height=\"3\"/></vertex>");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("support").hasMessageContaining("station vertex");
	}

	@Test
	void unknownProfileFails() throws IOException {
		URL url = variant("profile.xml", "ropeCoupling=\"28\" boardingProfile=\"board\"",
				"ropeCoupling=\"28\" boardingProfile=\"nope\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("unknown profile 'nope'").hasMessageContaining("route 'AC'");
	}

	@Test
	void unknownSharingRuleFails() throws IOException {
		URL url = variant("rule.xml", "<stop station=\"C\" alightingClose=\"12\" alightingProfile=\"alight\"/>\n\t\t</route>\n\t\t<route id=\"CA\"",
				"<stop station=\"C\" alightingClose=\"12\" sharingRule=\"nope\"/>\n\t\t</route>\n\t\t<route id=\"CA\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("unknown sharing rule 'nope'");
	}

	@Test
	void unknownCabinTypeFails() throws IOException {
		URL url = variant("cabin.xml", "<line id=\"L1\" cabinType=\"cabin10\">", "<line id=\"L1\" cabinType=\"zzz\">");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("unknown cabin type 'zzz'").hasMessageContaining("line 'L1'");
	}

	@Test
	void geometryMustEndAtToStation() throws IOException {
		URL url = variant("end.xml", "<vertex station=\"B\"/>\n\t\t\t</geometry>",
				"<vertex station=\"A\"/>\n\t\t\t</geometry>");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("section 'AB'").hasMessageContaining("must end at station 'B'");
	}

	@Test
	void twoSupportsOnOneVertexFail() throws IOException {
		URL url = v1Variant("supports.xml", "<support height=\"30.0\"/>",
				"<support height=\"30.0\"/><support height=\"31.0\"/>");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("more than one support");
	}

	@Test
	void theWriterDeclaresTheDtd() throws IOException {
		String out = utils.getOutputDirectory() + "doctype.xml";
		CablecarWriterXMLv1.write(CablecarReaderXMLv1.read(resource("grid-cablecar.xml")), out);
		assertThat(Files.readAllLines(Path.of(out)).get(1)).isEqualTo(DOCTYPE);
	}

	@Test
	void aFileWithoutTheDoctypeIsReadAsBefore() throws Exception {
		URL url = v1Variant("no-doctype.xml");
		assertThat(Files.readString(Path.of(url.toURI()))).doesNotContain("DOCTYPE");
		assertThat(CablecarReaderXMLv1.read(url)).isEqualTo(CablecarReaderXMLv1.read(resource("grid-cablecar.xml")));
	}

	/** The structural faults the reader finds in a file without DOCTYPE; in a file with it the DTD finds them first. */
	@Test
	void theDtdRejectsTheStructuralFaultsOfAFileWithTheDoctype() throws IOException {
		String[][] faults = {
				{ "<station id=\"C\"", "<station foo=\"1\" id=\"C\"" },
				{ "<geoAnchor", "<bogus/><geoAnchor" },
				{ " capacity=\"10\"", "" },
				{ "<station id=\"A\"", "<line id=\"L0\" cabinType=\"cabin10\"/><station id=\"A\"" },
				{ "<support height=\"30.0\"/>", "<support height=\"30.0\"/><support height=\"31.0\"/>" },
				{ "id=\"board\" type=\"triangular\"", "id=\"board\" type=\"uniform\"" } };
		for (int i = 0; i < faults.length; i++) {
			URL url = variant("dtd-fault-" + i + ".xml", faults[i]);
			assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).as(faults[i][1]).isInstanceOf(CablecarFormatException.class)
					.hasMessageContaining("dtd-fault-" + i + ".xml, line ");
		}
	}

	@Test
	void anotherVersionOfTheFormatFails() throws IOException {
		URL url = variant("v2.xml", "cablecar_v1.dtd", "cablecar_v2.dtd");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("cablecar_v2.dtd").hasMessageContaining("cablecar_v1.dtd");
	}

	@Test
	void theShippedScenarioFilesDeclareTheDtd() throws IOException {
		try (var files = Files.list(Path.of("scenarios/siouxfalls"))) {
			List<Path> cablecarFiles = files.filter(f -> f.getFileName().toString().matches("cablecar.*\\.xml")).toList();
			assertThat(cablecarFiles).isNotEmpty();
			for (Path f : cablecarFiles) {
				assertThat(Files.readAllLines(f).get(1)).as(f.toString()).isEqualTo(DOCTYPE);
				assertThat(CablecarReaderXMLv1.read(f.toUri().toURL()).lines()).as(f.toString()).isNotEmpty();
			}
		}
	}

	@Test
	void profilesOfEveryTypeRoundTrip()throws IOException {
		URL url = variant("profiles.xml", "<sharingRule id=\"leisure\"",
				"<serviceTimeProfile id=\"c\" type=\"constant\" value=\"1.5\"/>\n"
						+ "\t<serviceTimeProfile id=\"g\" type=\"gamma\" shape=\"2.0\" scale=\"0.5\" truncMin=\"0.3\" truncMax=\"4.0\"/>\n"
						+ "\t<serviceTimeProfile id=\"l\" type=\"lognormal\" mu=\"0.1\" sigma=\"0.4\"/>\n"
						+ "\t<serviceTimeProfile id=\"e\" type=\"empirical\" truncMin=\"0.6\" truncMax=\"2.5\">\n"
						+ "\t\t<point value=\"0.5\" cumulativeProbability=\"0\"/>\n"
						+ "\t\t<point value=\"1.0\" cumulativeProbability=\"0.4\"/>\n"
						+ "\t\t<point value=\"3.0\" cumulativeProbability=\"1\"/>\n"
						+ "\t</serviceTimeProfile>\n"
						+ "\t<sharingRule id=\"leisure\"");
		CablecarSpecification first = CablecarReaderXMLv1.read(url);
		assertThat(first.profiles()).hasSize(6);
		assertThat(first.profile("g").supportMin()).isEqualTo(0.3);
		assertThat(first.profile("l").bounded()).isFalse();
		assertThat(first.profile("e")).isInstanceOf(Empirical.class);
		assertThat(first.profile("e").supportMax()).isEqualTo(2.5);
		CablecarWriterXMLv1.write(first, utils.getOutputDirectory() + "profiles-out.xml");
		assertThat(CablecarReaderXMLv1.read(fileUrl(utils.getOutputDirectory() + "profiles-out.xml"))).isEqualTo(first);
	}

	private static final String TECHNOLOGY_ELEMENTS = "<technology id=\"own\" basedOn=\"MDG\" capacity=\"12\" headwaySeconds=\"10\""
			+ " ropeSpeedMps=\"6.5\" boardingProfile=\"board\" alightingProfile=\"alight\" ropeCouplingSeconds=\"5\"/>\n"
			+ "\t<technology id=\"bare\"/>\n\t";

	/** The grid file with two technologies, and a line that names one and gives no operation values. */
	private URL technologyVariant(String name) throws IOException {
		return variant(name, "<station id=\"A\"", TECHNOLOGY_ELEMENTS + "<station id=\"A\"",
				"<line id=\"L1\" cabinType=\"cabin10\">", "<line id=\"L1\" technology=\"own\" cabins=\"4\">",
				" travelTimeSeconds=\"240\" distanceMeters=\"1540\"", " distanceMeters=\"1540\"",
				"<route id=\"AC\" firstDeparture=\"06:00:00\" lastDeparture=\"10:00:00\" headwaySeconds=\"12\">",
				"<route id=\"AC\" firstDeparture=\"06:00:00\" lastDeparture=\"10:00:00\">");
	}

	@Test
	void technologyElementsAndLineAttributesAreRead() throws IOException {
		RawCablecarFile raw = CablecarReaderXMLv1.readRaw(technologyVariant("technology.xml"));
		assertThat(raw.technologies()).containsExactly(
				new Technology("own", Optional.of("MDG"), OptionalInt.of(12), OptionalDouble.of(10.0),
						OptionalDouble.of(6.5), Optional.of("board"), Optional.of("alight"), OptionalDouble.of(5.0)),
				new Technology("bare", Optional.empty(), OptionalInt.empty(), OptionalDouble.empty(),
						OptionalDouble.empty(), Optional.empty(), Optional.empty(), OptionalDouble.empty()));
		RawCablecarFile.RawLine line = raw.lines().get(0);
		assertThat(line.technology()).contains("own");
		assertThat(line.cabins()).hasValue(4);
		assertThat(line.cabinType()).isEmpty();
		assertThat(line.sections().get(0).travelTimeSeconds()).isEmpty();
		assertThat(line.sections().get(0).distanceMeters()).hasValue(1540.0);
		assertThat(line.sections().get(1).travelTimeSeconds()).hasValue(240.0);
		assertThat(line.routes().get(0).headwaySeconds()).isEmpty();
		assertThat(line.routes().get(1).headwaySeconds()).hasValue(12.0);
	}

	@Test
	void stopWindowsAreOptionalInTheRawFile() throws IOException {
		URL url = variant("windows.xml",
				"<stop station=\"C\" alightingClose=\"12\" alightingProfile=\"alight\"/>\n\t\t</route>\n\t\t<route id=\"CA\"",
				"<stop station=\"C\"/>\n\t\t</route>\n\t\t<route id=\"CA\"");
		RawCablecarFile.RawStop bare = CablecarReaderXMLv1.readRaw(url).lines().get(0).routes().get(0).stops().get(2);
		assertThat(bare.stationId()).isEqualTo("C");
		assertThat(bare.alightingClose()).isEmpty();
		assertThat(bare.boardingOpen()).isEmpty();
		assertThat(bare.boardingClose()).isEmpty();
		assertThat(bare.ropeCoupling()).isEmpty();
		assertThat(bare.alightingProfile()).isEmpty();
	}

	@Test
	void technologyFilesAreExpandedByTheReader() throws IOException {
		URL url = variant("expanded.xml", "<station id=\"A\"", TECHNOLOGY_ELEMENTS + "<station id=\"A\"",
				"<line id=\"L1\" cabinType=\"cabin10\">", "<line id=\"L1\" technology=\"own\" cabins=\"4\">",
				" travelTimeSeconds=\"240\" distanceMeters=\"1540\"", " distanceMeters=\"1540\"",
				" lastDeparture=\"10:00:00\" headwaySeconds=\"12\">", " lastDeparture=\"10:00:00\">");
		CablecarSpecification spec = CablecarReaderXMLv1.read(url);
		assertThat(spec.lines().get(0).technology()).contains("own");
		assertThat(spec.lines().get(0).cabinTypeId()).isEqualTo("own");
		assertThat(spec.cabinType("own").capacity()).isEqualTo(12);
	}

	@Test
	void duplicateAndMisplacedTechnologyElementsFail() throws IOException {
		URL twice = variant("tech-twice.xml", "<station id=\"A\"",
				"<technology id=\"t\"/><technology id=\"t\"/><station id=\"A\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.readRaw(twice)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("duplicate technology id 't'");
		URL late = v1Variant("tech-late.xml", "</line>", "</line><technology id=\"t\"/>");
		assertThatThrownBy(() -> CablecarReaderXMLv1.readRaw(late)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("element 'technology' must come before 'line'");
		URL attr = v1Variant("tech-attr.xml", "<station id=\"A\"",
				"<technology id=\"t\" foo=\"1\"/><station id=\"A\"");
		assertThatThrownBy(() -> CablecarReaderXMLv1.readRaw(attr)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("unknown attribute 'foo'").hasMessageContaining("technology 't'");
	}

	@Test
	void missingOperationValuesWithoutTechnologyStillFail() throws IOException {
		URL url = variant("no-headway.xml", " headwaySeconds=\"12\">", ">");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("missing attribute 'headwaySeconds'").hasMessageContaining("route 'AC'");
		URL noCabinType = variant("no-cabin-type.xml", "<line id=\"L1\" cabinType=\"cabin10\">", "<line id=\"L1\">");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(noCabinType)).isInstanceOf(CablecarFormatException.class)
				.hasMessage("missing attribute 'cabinType' on line 'L1'");
		URL noTravelTime = variant("no-travel-time.xml", "<section id=\"BC\" from=\"B\" to=\"C\" travelTimeSeconds=\"240\"/>",
				"<section id=\"BC\" from=\"B\" to=\"C\"/>");
		assertThatThrownBy(() -> CablecarReaderXMLv1.read(noTravelTime)).isInstanceOf(CablecarFormatException.class)
				.hasMessage("missing attribute 'travelTimeSeconds' on section 'BC'");
	}

	@Test
	void technologiesAndLineAttributeRoundTripThroughTheWriter() {
		CablecarSpecification base = CablecarReaderXMLv1.read(resource("grid-cablecar.xml"));
		Technology own = new Technology("own", Optional.of("MDG"), OptionalInt.of(12), OptionalDouble.of(10.0),
				OptionalDouble.of(6.5), Optional.of("board"), Optional.of("alight"), OptionalDouble.of(5.0));
		Line l = base.lines().get(0);
		Line withTechnology = new Line(l.id(), l.cabinTypeId(), Optional.of("own"), l.sections(), l.routes());
		CablecarSpecification spec = new CablecarSpecification(base.geoAnchor(), base.cabinTypes(), base.profiles(),
				base.sharingRules(), base.stations(), List.of(withTechnology), List.of(own));
		CablecarWriterXMLv1.write(spec, utils.getOutputDirectory() + "tech-out.xml");
		RawCablecarFile raw = CablecarReaderXMLv1.readRaw(fileUrl(utils.getOutputDirectory() + "tech-out.xml"));
		assertThat(raw.technologies()).containsExactly(own);
		assertThat(raw.lines().get(0).technology()).contains("own");
		assertThat(raw.lines().get(0).cabinType()).contains(l.cabinTypeId());
	}

	@Test
	void aV1FileReadsToTheSameRawContentAsBefore() {
		for (URL url : new URL[] { resource("grid-cablecar.xml"), fileUrl("scenarios/siouxfalls/cablecar.xml") }) {
			CablecarSpecification spec = CablecarReaderXMLv1.read(url);
			RawCablecarFile raw = CablecarReaderXMLv1.readRaw(url);
			assertThat(raw.technologies()).isEmpty();
			assertThat(raw.geoAnchor()).isEqualTo(spec.geoAnchor());
			assertThat(raw.cabinTypes()).isEqualTo(spec.cabinTypes());
			assertThat(raw.profiles()).isEqualTo(spec.profiles());
			assertThat(raw.sharingRules()).isEqualTo(spec.sharingRules());
			assertThat(raw.stations()).isEqualTo(spec.stations());
			assertThat(raw.lines()).hasSameSizeAs(spec.lines());
			for (int i = 0; i < spec.lines().size(); i++) {
				Line line = spec.lines().get(i);
				RawCablecarFile.RawLine r = raw.lines().get(i);
				assertThat(r.id()).isEqualTo(line.id());
				assertThat(r.cabinType()).contains(line.cabinTypeId());
				assertThat(r.technology()).isEmpty();
				assertThat(r.cabins()).isEmpty();
				assertThat(r.sections()).hasSameSizeAs(line.sections());
				for (int k = 0; k < line.sections().size(); k++) {
					Section s = line.sections().get(k);
					RawCablecarFile.RawSection rs = r.sections().get(k);
					assertThat(rs.id()).isEqualTo(s.id());
					assertThat(rs.fromStation()).isEqualTo(s.fromStation());
					assertThat(rs.toStation()).isEqualTo(s.toStation());
					assertThat(rs.travelTimeSeconds()).hasValue(s.travelTimeSeconds());
					assertThat(rs.distanceMeters()).isEqualTo(s.distanceMeters());
					assertThat(rs.geometry()).isEqualTo(s.geometry());
				}
				assertThat(r.routes()).hasSameSizeAs(line.routes());
				for (int k = 0; k < line.routes().size(); k++) {
					Route route = line.routes().get(k);
					RawCablecarFile.RawRoute rr = r.routes().get(k);
					assertThat(rr.id()).isEqualTo(route.id());
					assertThat(rr.firstDeparture()).isEqualTo(route.firstDeparture());
					assertThat(rr.lastDeparture()).isEqualTo(route.lastDeparture());
					assertThat(rr.headwaySeconds()).hasValue(route.headwaySeconds());
					assertThat(rr.stops()).hasSameSizeAs(route.stops());
					for (int j = 0; j < route.stops().size(); j++) {
						CablecarSpecification.RouteStop st = route.stops().get(j);
						RawCablecarFile.RawStop rs = rr.stops().get(j);
						assertThat(rs.stationId()).isEqualTo(st.stationId());
						assertThat(rs.alightingClose().orElse(0.0)).isEqualTo(st.alightingClose());
						assertThat(rs.boardingOpen()).isEqualTo(st.boardingOpen());
						assertThat(rs.boardingClose()).isEqualTo(st.boardingClose());
						assertThat(rs.ropeCoupling().isPresent() ? rs.ropeCoupling() : rs.boardingClose())
								.isEqualTo(st.ropeCoupling());
						assertThat(rs.alightingProfile()).isEqualTo(st.alightingProfile());
						assertThat(rs.boardingProfile()).isEqualTo(st.boardingProfile());
						assertThat(rs.sharingRule()).isEqualTo(st.sharingRule());
						assertThat(rs.waitingAreaSquareMeters()).isEqualTo(st.waitingAreaSquareMeters());
					}
				}
			}
		}
	}

	@Test
	void autoUsesTheAreaOverZeroPointThree() throws IOException {
		// the 6-seat Sioux Falls variant: 60 m² at every boarding stop give 200 persons
		CablecarSpecification sixSeat = CablecarReaderXMLv1.read(fileUrl("scenarios/siouxfalls/cablecar-6seat.xml"));
		List<CablecarSpecification.RouteStop> boarding = sixSeat.lines().stream().flatMap(l -> l.routes().stream())
				.flatMap(r -> r.stops().stream()).filter(st -> st.boardingOpen().isPresent()).toList();
		assertThat(boarding).hasSize(4).allSatisfy(st -> {
			assertThat(st.waitingAreaSquareMeters()).hasValue(60.0);
			assertThat(st.waitingAreaCapacity()).hasValue(200);
		});

		// 40 m² give 133; the expanded file holds the number, not auto, and keeps an explicit walk-in time
		URL url = variant("auto.xml", "waitingAreaSquareMeters=\"40\"/>",
				"waitingAreaSquareMeters=\"40\" waitingAreaCapacity=\"auto\" walkInSeconds=\"4\"/>",
				"waitingAreaSquareMeters=\"60\"/>", "waitingAreaSquareMeters=\"60\" waitingAreaCapacity=\"25\"/>");
		CablecarSpecification spec = CablecarReaderXMLv1.read(url);
		CablecarSpecification.RouteStop a = spec.lines().get(0).routes().get(0).stops().get(0);
		CablecarSpecification.RouteStop c = spec.lines().get(0).routes().get(1).stops().get(0);
		assertThat(a.waitingAreaCapacity()).hasValue(25);
		assertThat(a.walkInSeconds()).isEqualTo(10.0);
		assertThat(c.waitingAreaCapacity()).hasValue(133);
		assertThat(c.walkInSeconds()).isEqualTo(4.0);
		RawCablecarFile.RawStop rawC = CablecarReaderXMLv1.readRaw(url).lines().get(0).routes().get(1).stops().get(0);
		assertThat(rawC.autoWaitingAreaCapacity()).isTrue();
		assertThat(rawC.waitingAreaCapacity()).isEmpty();
		assertThat(rawC.walkInSeconds()).hasValue(4.0);

		String out = utils.getOutputDirectory() + "auto-out.xml";
		CablecarWriterXMLv1.write(spec, out);
		String written = Files.readString(Path.of(out), StandardCharsets.UTF_8);
		assertThat(written).contains("waitingAreaCapacity=\"133\"", "waitingAreaCapacity=\"25\"", "walkInSeconds=\"4.0\"")
				.doesNotContain("auto").containsOnlyOnce("walkInSeconds");
		assertThat(CablecarReaderXMLv1.read(fileUrl(out))).isEqualTo(spec);

		// cablecar.autoAreaPerPersonSquareMeters: at 0.5 m² per person, 40 m² hold 80
		assertThat(CablecarReaderXMLv1.read(url, 0.5).lines().get(0).routes().get(1).stops().get(0).waitingAreaCapacity()).hasValue(80);
	}

	@Test
	void aWaitingAreaCapacityMustBeANumberOrAuto() throws IOException {
		URL url = variant("capacity-text.xml", "waitingAreaSquareMeters=\"40\"/>",
				"waitingAreaSquareMeters=\"40\" waitingAreaCapacity=\"many\"/>");
		assertThatThrownBy(() -> CablecarReaderXMLv1.readRaw(url)).isInstanceOf(CablecarFormatException.class)
				.hasMessageContaining("waitingAreaCapacity").hasMessageContaining("'many'");
	}

	@Test
	void v1FilesAreWrittenByteIdenticalToBefore() throws IOException {
		assertWriterOutput("grid-cablecar.xml", "grid.xml", resource("grid-cablecar.xml"));
		assertWriterOutput("siouxfalls-cablecar.xml", "siouxfalls.xml", fileUrl("scenarios/siouxfalls/cablecar.xml"));
	}

	/** The golden files were written by the writer before technologies existed, plus the DOCTYPE of cablecar_v1.dtd. */
	private void assertWriterOutput(String out, String golden, URL input) throws IOException {
		CablecarWriterXMLv1.write(CablecarReaderXMLv1.read(input), utils.getOutputDirectory() + out);
		byte[] expected;
		try (var in = CablecarXmlTest.class.getResourceAsStream("/cablecar/writer-golden/" + golden)) {
			expected = in.readAllBytes();
		}
		assertThat(Files.readAllBytes(new File(utils.getOutputDirectory() + out).toPath())).isEqualTo(expected);
	}
}
