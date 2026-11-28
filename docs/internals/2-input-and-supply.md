# Input and supply: from `cablecar.xml` to the MATSim scenario

Before the `Controler` exists, `CablecarSupplyBuilder#addCablecars` reads `cablecar.xml`, expands technologies and defaults into an explicit `CablecarSpecification`, validates configuration and specification together, and adds the cable car to the scenario: nodes, links, stop facilities, transit lines and routes, departures, vehicle types, vehicles and (for stations with access or egress times) minimal transfer times. The specification is stored as scenario element `cablecarSpecification`. During the run, `CablecarModule` hands the same specification to the rest of the contrib and builds a `CablecarServiceIndex` from the schedule. At startup two listeners write the expanded specification (`output_cablecar.xml`) and the geometry (`cablecar_geometry.geojson`). User-level descriptions: [configuration.md](../configuration.md) (file format, technologies, validation codes), [model.md](../model.md#station-access) (station access), [visualization.md](../visualization.md#geometry) (geometry). Rules that come from the design are marked "design" ([`specs/2026-10-29-cablecar-v2-design.md`](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/design-history/matsim-cablecar/specs/2026-10-29-cablecar-v2-design.md) in the design history of the Sioux Falls study).

All class paths below are relative to `org.matsim.contrib.cablecar` (sources under `src/main/java/org/matsim/contrib/cablecar/`). The DTD is `src/main/resources/dtd/cablecar_v1.dtd`.

## In plain words

A cable car planner writes one text file, `cablecar.xml`. It lists the stations (name, position), the cabin sizes, how long people need to step in and out, and the timetable: first departure, last departure, and the headway (the time between two cabins). The program reads this file and checks it for mistakes, for example a boarding time that is longer than the time the cabin stands still. Then it fills in what the planner left out. A planner can write only `technology="MDG"`, and the program adds 8 seats, a cabin every 8 s and a rope speed of 6 m/s. Next it builds the world the simulation needs: a tiny road network of "cable car links", stops, a timetable and one vehicle per departure. Last, it writes down what it really used (`output_cablecar.xml`) and a map file (`cablecar_geometry.geojson`), so every run can be checked afterwards.

Example: stations A and B, 600 m apart, technology MDG (rope speed 6 m/s). Travel time = 600 / 6 = 100 s. First departure 06:00:00, last 20:00:00, headway 8 s: one cabin leaves every 8 s, 50 400 s / 8 s + 1 = 6301 departures, so 6301 vehicles.

Terms used below: *scenario* (all input data of one simulation run: network, population, timetable); *agent* (a simulated person); *event* (a timestamped message the simulation writes); *validator* (the program part that checks input and config); *expansion* (filling in what the file leaves out); *DTD* (a small schema that says which XML elements and attributes are allowed).

## Classes at a glance

| Class | Role | Key methods |
|---|---|---|
| `io/CablecarReaderXMLv1` | SAX reader of `cablecar.xml` (MatsimXmlParser, `ValidationType.DTD_ONLY`); format checks | `read(URL)`, `read(URL, double)`, `readRaw(URL)`, `startTag`, `endTag`, `setDoctype` |
| `io/RawCablecarFile` | The file as written; operation values optional, `auto` capacity as a flag | records `RawLine`, `RawSection`, `RawRoute`, `RawStop` |
| `io/CablecarFormatException` | Format violation of the file | constructors |
| `io/CablecarWriterXMLv1` | Writes a specification as `cablecar.xml` v1 with DOCTYPE | `write(spec, filename)` |
| `io/CablecarSpecificationListener` | Startup listener, writes `output_cablecar.xml` | `notifyStartup` |
| `specification/CablecarSpecification` | Explicit data model (records), `END_TOLERANCE`, `ELEMENT_NAME` | `station(id)`, `profile(id)`, `sharingRule(id)`, `cabinType(id)` |
| `specification/CablecarPresets` | Expansion of technologies, `cabins`, windows, travel times, `auto` capacity | `expand(raw)`, `expand(raw, areaPerPerson)`, `builtIns()`, inner `Expansion` |
| `supply/CablecarSupplyBuilder` | Validates, then adds nodes, links, facilities, routes, departures, vehicles | `addCablecars(scenario)`, `build(scenario, spec)`, `buildRoute`, `departureClose`, `checkCollisions` |
| `supply/CablecarIds` | Id scheme of everything generated (prefix `cc_`) | `node`, `link`, `facility`, `line`, `route`, `departure`, `vehicle`, `vehicleType` |
| `supply/CablecarServiceIndex` | Vehicle id to service (departure time, route template with stop windows) | `build(spec, schedule)`, `forVehicle`, `stopFor`, `routes`, `maxBoardingWindow` |
| `supply/StationTransferTimes` | Minimal transfer times that carry station access and egress into Raptor | `add(scenario, spec)` |
| `supply/CablecarScenarioValidator` | All pre-run checks and warnings | `validate`, `validateConfig`, `validateSpecification`, `warnings`, `fareWarnings`, `sampleSizeWarnings`, `requireValid` |
| `supply/ValidationProblem` | One problem: `Code`, location, message | enum `Code` |
| `supply/CablecarValidationException` | All problems in one exception, one line each | `problems()` |
| `geometry/CablecarGeometry` | Alignment of one section (vertices, towers, heights, arc length) | `of(spec, section, reversed)`, `length`, `pointAt`, `heightAt` |
| `geometry/GeoAnchorTransformation` | Equirectangular display transform around the `geoAnchor` | `transform` |
| `geometry/CablecarGeometryExporter` | GeoJSON writer, choice of the WGS84 transformation | `toWgs84(config, spec)`, `write(spec, toWgs84, file)` |
| `geometry/CablecarGeometryListener` | Startup listener, writes the GeoJSON if `writeGeometry` | `notifyStartup` |

Wiring (in `CablecarModule`): `specification(...)` is a `@Provides @Singleton` that reads the scenario element and throws `IllegalStateException` (with the hint to call `addCablecars` first) if it is missing; `serviceIndex(...)` provides `CablecarServiceIndex.build(spec, scenario.getTransitSchedule())`; `CablecarGeometryListener` and `CablecarSpecificationListener` are bound whatever `cablecar.analysis` says. The rest of the module is on [page 5](5-dashboard-samples-config.md).

## 1. File format and reader

### In plain words

The reader opens the XML file and checks it like a strict clerk: Is every element spelled right? Is every station that a line mentions really defined? Does the geometry start and end at the right stations? It does not judge whether the numbers make sense (the validator does that later). If something is wrong, it stops with a message that names the element, for example `unknown station 'X' in section 'S1' of line 'L1'`.

### Under the hood

**What it does.** Reads `cablecar.xml` into a `RawCablecarFile` and throws `CablecarFormatException` for everything that violates the format. It does not judge meaning (that is the validator, section 12).

**Where.** `io/CablecarReaderXMLv1#readRaw`, `#startTag`, `#endTag`, `#finish`, `#setDoctype`; builders `ProfileBuilder`, `LineBuilder`, `SectionBuilder`, `VertexBuilder`, `RouteBuilder`; `Attrs` for attribute access; `dtd/cablecar_v1.dtd`.

**How it is computed.** In order of parsing:

1. `setDoctype(name)`: a file with `<!DOCTYPE cablecar SYSTEM "...">` must name `cablecar_v1.dtd` (`CablecarReaderXMLv1.DTD`), else `CablecarFormatException`. With a DOCTYPE the parser validates against the DTD found on the classpath under `dtd/`; without one the file is read unvalidated and the reader's own checks (below) replace the DTD.
2. `startTag`: root must be `cablecar`; each element must have its allowed parent (`PARENTS` map); each attribute must be in the allowed set of the element (`ATTRIBUTES` map); otherwise `unknown element`, `element ... is not allowed in ...`, `unknown attribute ...`.
3. Top-level order (`enter`, `STAGES`): `geoAnchor` 0, `cabinType` 1, `serviceTimeProfile` 2, `sharingRule` 3, `technology` 4, `station` 5, `line` 6. An element whose stage is lower than the current one is an error (`must come before`); elements of one stage may repeat, a second `geoAnchor` is an error. Inside a `line`, sections and routes come in any order.
4. Numbers: `Double.parseDouble(text.trim())`, NaN rejected, integers `Integer.parseInt(text.trim())`; times (`firstDeparture`, `lastDeparture`) via MATSim `Time.parseTime` (hh:mm:ss; hours above 24 are accepted; the configuration page documents this). A bad value is `attribute 'x' on <element id> is not a number|an integer|a time hh:mm:ss`.
5. Ids are unique per kind: cabin types, profiles, sharing rules, technologies, stations (global), lines (global), sections and routes (per line). Duplicate gives `duplicate <kind> id '<id>'`.
6. Defaults applied at read time (the only ones): station `name` = id; `accessSeconds` = 0; `egressSeconds` = `accessSeconds` if not given (including an explicit `accessSeconds`).
7. References are checked when the element is read, so they must point backwards: a line's `cabinType` must exist (a technology is not checked here); a section's `from`/`to` must be known stations; a vertex `station` must exist; a stop's `station`, `alightingProfile`, `boardingProfile`, `sharingRule` must exist. A route may not visit a station twice.
8. Profiles (`ProfileBuilder#build` at the end tag): `type` one of `constant|triangular|gamma|lognormal|empirical`; parameters not belonging to the type are rejected (`only(...)`); required parameters per type: constant `value`; triangular `min`, `mode`, `max`; gamma `shape`, `scale`; lognormal `mu`, `sigma`; empirical two or more `point` children. `truncMin` and `truncMax` must come together (both read with `reqDouble`), `truncMin < truncMax`, and a constant takes none. Empirical points: at least two, first probability exactly 0, last exactly 1, strictly increasing in value and probability. `point` outside an empirical profile is an error.
9. Geometry (`SectionBuilder#setGeometry`): at most one per section, at least two vertices, first vertex is the station vertex of `from`, last of `to`. A vertex is either `station=` (no `x`,`y`,`z`, no support) or has `x` and `y` (optional `z`, at most one `support` with `height`).
10. `LineBuilder#checkRoutes` at `</line>`: for every route, each consecutive pair of stops must be joined by a section of the line in either direction (`joins`). This is done at the end of the line because a route may precede its sections.
11. `finish()`: the file must have a `station` and a `line`; a `cabinType` unless every line names a technology; a `serviceTimeProfile` unless some line names a technology.
12. `readRaw` maps exceptions: any `CablecarFormatException` in the cause chain is rethrown; a `SAXParseException` (not well-formed or invalid against the DTD) becomes `CablecarFormatException("<url>, line L, column C: <message>")`.
13. `read(url)` = `CablecarPresets.expand(readRaw(url))`; `read(url, areaPerPerson)` passes the area per person of `waitingAreaCapacity="auto"`.

Constants: `AUTO` = `"auto"` (value of `waitingAreaCapacity` that is derived from the area; compared after `trim()`).

**Inputs and outputs.** Input: the URL from `cablecar.cablecarFile` (`CablecarConfigGroup#getCablecarFileURL(context)`). Output: `RawCablecarFile(geoAnchor, cabinTypes, profiles, sharingRules, technologies, stations, lines)`. Element and attribute tables are in [configuration.md](../configuration.md#the-cablecarxml-format); the DTD adds only what is stated above (order, enumerated `type`, `(vertex, vertex+)`, `station+`, `line+`).

**When it runs.** In `addCablecars`, before the Controler is created; also in the dashboard and reanalysis code paths that read a specification (see pages 3 and 5).

**Pinned by.** `io/CablecarXmlTest`: `defaultsApply`, `ropeCouplingDefaultsToBoardingClose`, `egressDefaultsToAccess`, `nameDefaultsToId`, `unknownStationFails`, `stopsWithoutJoiningSectionFail`, `geometryMustRunBetweenItsStations`, `geometryMustEndAtToStation`, `unknownAttributeFails`, `unknownElementFails`, `missingAttributeFails`, `duplicateIdFails`, `nonIntegerSharingRuleFails`, `elementsOutOfOrderFail`, `routeVisitingStationTwiceFails`, `supportOnStationVertexFails`, `twoSupportsOnOneVertexFail`, `unknownProfileFails`, `unknownSharingRuleFails`, `unknownCabinTypeFails`, `aFileWithoutTheDoctypeIsReadAsBefore`, `theDtdRejectsTheStructuralFaultsOfAFileWithTheDoctype`, `anotherVersionOfTheFormatFails`, `theShippedScenarioFilesDeclareTheDtd`, `technologyElementsAndLineAttributesAreRead`, `stopWindowsAreOptionalInTheRawFile`, `duplicateAndMisplacedTechnologyElementsFail`, `missingOperationValuesWithoutTechnologyStillFail`, `aV1FileReadsToTheSameRawContentAsBefore`, `aWaitingAreaCapacityMustBeANumberOrAuto`.

**Limits.** The reader does not know whether a technology named by a line exists (the expansion reports it). A cabin type referenced by a line must precede the line, which the top-level order enforces. See [limitations.md](../limitations.md).

## 2. Writer and `output_cablecar.xml`

### In plain words

After the program has filled in all missing values, it writes the complete file again. This is the file to look at when you ask which headway the run really used. Reading it back gives the same data. Example: a line with `technology="MDG"` and no headway appears in `output_cablecar.xml` with `headwaySeconds="8.0"`.

### Under the hood

**What it does.** Writes a specification back as v1 XML with the DOCTYPE `cablecar_v1.dtd`, so that every run documents the technologies, windows and headways it used, and so that reading the file gives an equal specification.

**Where.** `io/CablecarWriterXMLv1#write`, `#writeFile`, `#writeTechnology`, `#writeStation`, `#writeProfile`, `#writeLine`, `#writeSection`, `#writeRoute`; `io/CablecarSpecificationListener#notifyStartup`.

**How it is computed.**

- Element order: `geoAnchor` (if not null), `cabinType`, profiles, sharing rules, technologies, stations, lines (each line: sections first, then routes).
- Numbers are written with `Double.toString`; times (`firstDeparture`, `lastDeparture`) with `createTimeTuple` as hh:mm:ss; integers with their own toString.
- Station: `id`, `name`, `x`, `y` always; `z` if present; `accessSeconds` only if not 0; `egressSeconds` only if different from `accessSeconds` (so an explicit egress of 0 next to an access of 60 is kept).
- Line: `id` and `cabinType` always (a technology line gets the cabin type chosen by the expansion), `technology` only if present. `cabins` is never written; the headway of every route is written (resolved).
- Section: `travelTimeSeconds` always (resolved), `distanceMeters` if present, geometry with vertices; a support is written as a child of its vertex.
- Route: `headwaySeconds` always. Stop: `alightingClose` only if not 0.0 (`Double.compare`); `boardingOpen`, `boardingClose`, `ropeCoupling` if present; profiles and sharing rule if present; `waitingAreaSquareMeters` if present; `waitingAreaCapacity` if present (the number, never `auto`: the expansion has resolved it); `walkInSeconds` only if not `RouteStop.DEFAULT_WALK_IN_SECONDS` (10.0).
- Profiles: per type the parameters of that type; `truncMin`/`truncMax` if a truncation exists; empirical profiles as `point` children.
- Technologies are written as the specification lists them (file technologies, then built-ins in use), with only the attributes that are present. A specification without technologies gives a v1 file.

**Inputs and outputs.** Input: `CablecarSpecification` (bound by the module). Output: `<outputDir>/output_cablecar.xml` (`CablecarSpecificationListener.FILE`, through `OutputDirectoryHierarchy#getOutputFilename`).

**When it runs.** `StartupListener`; bound in `CablecarModule` whatever `cablecar.analysis` says.

**Pinned by.** `io/CablecarXmlTest`: `roundTripGivesEqualSpecification`, `gridFileHasExpectedContent`, `stationTimesRoundTripThroughXml`, `defaultStationWritesNeitherTimeAndExplicitZeroEgressIsKept`, `profilesOfEveryTypeRoundTrip`, `theWriterDeclaresTheDtd`, `technologiesAndLineAttributeRoundTripThroughTheWriter`, `v1FilesAreWrittenByteIdenticalToBefore`; `specification/CablecarPresetsTest#outputCablecarXmlReadsBackToTheSameSpecification`; `geometry/CablecarGeometryExporterTest#theGeojsonThroughIoUtilsEqualsTheDirectOutputInADirectoryWithASpace` (GeoJSON, not XML).

**Limits.** The file documents the expanded values; it does not keep which values came from a technology, a `cabins` attribute or an explicit attribute.

## 3. Specification data model

### In plain words

This is the in-memory form of the file: plain data holders (stations, lines, routes, stops, profiles) with no logic. A profile (a recipe for how long boarding or alighting takes, for example between 1.0 and 2.0 s, most often 1.4 s) is stored here too. Two small constants live here because several parts share them: a tolerance of 1e-9 s when comparing times, and a default walk-in time of 10 s.

### Under the hood

**What it does.** Holds the file in the order of the file as immutable records; semantic checks belong to the validator.

**Where.** `specification/CablecarSpecification` and its nested records.

**How it is computed.** No computation, but these rules live in the model:

| Item | Rule |
|---|---|
| `END_TOLERANCE` = `1e-9` s | Slack on every comparison of a service end with its close (K1); shared by the stop service, the cabin choice and the validator's budget checks (`>` compared as `needed > window + END_TOLERANCE`). |
| `ELEMENT_NAME` = `"cablecarSpecification"` | Scenario element key. |
| `RouteStop.DEFAULT_WALK_IN_SECONDS` = `10.0` | Walk-in time of a stop that gives none. |
| `ProfileSpec#supportMin/supportMax` | Constant: its value. Triangular: `[max(min, truncMin), min(max, truncMax)]` or `[min, max]`. Gamma and lognormal: `[max(0, truncMin), truncMax]` or `[0, +infinity)`. Empirical: first and last point value clipped by the truncation; `NaN` without points. |
| `ProfileSpec#bounded` | Both support ends finite. |
| Lookups `station`, `profile`, `sharingRule`, `cabinType` | First match by id, `NoSuchElementException` otherwise. |
| `Technology` | `id`, optional `basedOn`, `capacity`, `headwaySeconds`, `ropeSpeedMps`, `boardingProfile`, `alightingProfile`, `ropeCouplingSeconds`. |
| `Line` keeps `technology` | `cabins` is not kept. |

`SharingRule(id, partySize, aloneUpToQueue, fullFromQueue)`: how the rule is applied is on [page 1](1-station-and-cabins.md).

**Pinned by.** Indirectly by the tests of sections 1 to 4.

**Limits.** None beyond the model itself.

## 4. Technologies and their expansion

### In plain words

A technology is a named bundle of typical values for one cable car type, for example MDG (small gondola: 8 seats, a cabin every 8 s, 6 m/s). A line can name a technology and then needs to write only what is special. Rule of thumb: what the line writes beats the technology, except a section's `travelTimeSeconds`, which must agree with the rope speed ([Configuration](../configuration.md#technologies), Travel time); the technology beats the one it is `basedOn` (a technology that starts from another and changes some values). Example: a cabin type with capacity 6 on an MDG line gives 6 seats, but still a cabin every 8 s.

### Under the hood

**What it does.** Fills in the operation values that a line leaves out from a technology (built-in or of the file), following `basedOn`. Precedence (design section 7): an explicit attribute beats the technology of its line, and a technology beats the one it is `basedOn`; an explicit `travelTimeSeconds` is taken as written, and the validator holds it to the rope speed (`TRAVEL_TIME`, [Configuration](../configuration.md#technologies)).

**Where.** `specification/CablecarPresets#expand`, inner `Expansion#run`, `#resolve`, `#expandLine`, `#cabinType`; `#builtInTechnologies`.

**How it is computed.**

1. Built-ins (`CablecarPresets#builtInTechnologies`, order MDG, BDG, TDG, TDG_TRI; boarding profile `v1-board`, alighting profile `v1-alight`, rope coupling 4.0 s for all):

   | Id | Capacity | Headway (s) | Rope speed (m/s) |
   |---|---|---|---|
   | `MDG` | 8 | 8.0 | 6.0 |
   | `BDG` | 15 | 12.0 | 7.0 |
   | `TDG` | 35 | 21.0 | 7.5 |
   | `TDG_TRI` | 20 | 9.0 | 7.5 |

   Built-in profiles (`BUILT_IN_PROFILES`): `v1-board` triangular min 1.0, mode 1.4, max 2.0 s; `v1-alight` triangular 0.6, 0.9, 1.2 s; no truncation.
2. `available` starts as the built-ins; every technology of the file is put in by id, so a file technology with a built-in id replaces the built-in.
3. `run()` first resolves every technology of the file (location `technology <id>`), then expands every line, collecting problems. If any problem exists, `CablecarValidationException` is thrown with all of them (code `TECHNOLOGY`, or `WAITING_AREA` for `auto` without area, see section 8). A `CablecarFormatException` (missing operation value on a line without technology) is thrown at once and is not collected.
4. `resolve(id)`: walk the `basedOn` chain from the technology; unknown id gives `unknown technology '<id>'`; a repeated id gives `technology cycle A -> B -> A`. Special case: a file technology X with `basedOn="X"`, where X is a built-in, continues with the built-in X (not a cycle). The merged technology takes each value from the first element of the chain that has it (`firstInt`, `firstDouble`, `firstString`); its `basedOn` is empty. A merged `ropeSpeedMps` that is not above 0 gives `technology '<id>' gives ropeSpeedMps <v>, which must be above 0`. Results are cached (`resolved`), failures too (`failed`). A built-in that appears in any chain (identity compare against `BUILT_INS`) is added to `usedBuiltIns`.
5. Problem de-duplication (`problem`): the key is the location up to the first comma (`line L1` or `technology T`) plus the message, so a missing profile is reported once per line, not once per stop, but is reported for each line.
6. Output lists: `technologies` = the technologies of the file in file order, then the used built-ins (order MDG, BDG, TDG, TDG_TRI) that were not replaced by a file technology; `cabinTypes` = the file's plus those added for technology lines; `profiles` = the file's plus `v1-board`/`v1-alight` if a listed technology (after its chain) ends up with that profile id and the file does not define it. A profile of the file with a built-in id is kept as it is.
7. Cabin type of a line (`#cabinType`): the line's own `cabinType`; else (no technology) `CablecarFormatException("missing attribute 'cabinType' on line ...")`; else the cabin type named like the technology id: if the file has one, it is used and a warning is logged when its capacity differs from the technology's (`line {} uses the cabin type '{}' of the file with capacity {}, not the capacity {} of technology '{}'`); otherwise a cabin type with the technology's capacity is added (once, reused by later lines); no capacity gives `no cabinType, and technology '<id>' gives no capacity`. The effective capacity C of the line is the capacity of that cabin type (0 if unknown).
8. Lines without technology (v1 lines): nothing is added. Stops copy the file's values; `alightingClose` defaults to 0.0; `ropeCoupling` defaults to the `boardingClose` if present; `walkInSeconds` defaults to 10.0. A missing `headwaySeconds` or `travelTimeSeconds` is a format error.

Stop windows, `cabins`, travel times and `auto` capacity are sections 5 to 8.

**Inputs and outputs.** `RawCablecarFile` in, `CablecarSpecification` out; `cablecar.autoAreaPerPersonSquareMeters` (default `CablecarConfigGroup.DEFAULT_AUTO_AREA_PER_PERSON` = 0.30) via `expand(raw, value)`; a value that is not finite or not above 0 throws `IllegalArgumentException`. Log: the capacity warning above.

**When it runs.** In `CablecarReaderXMLv1#read`, i.e. in `addCablecars` before validation.

**Pinned by.** `specification/CablecarPresetsTest`: `builtInsHaveTheTableValues`, `mdgLineExpandsToTheTableValues`, `explicitAttributesWin`, `basedOnInheritsAndOverrides`, `aFileTechnologyReplacesTheBuiltIn`, `aProfileOfTheFileWithABuiltInIdIsKept`, `aFileTechnologyBasedOnItsOwnBuiltInIdExtendsTheBuiltIn`, `aCabinTypeWithTheTechnologyIdIsUsedEvenIfItsCapacityDiffers`, `unknownTechnologyCycleOrMissingValueIsAProblem`, `theSameMissingProfileOnTwoLinesIsReportedForBoth`, `aMissingProfileIsReportedOnceNotOncePerStop`, `v1FilesExpandToTheirV1Specification`, `aLineWithoutTechnologyStillNeedsItsOperationValues`.

**Limits.** The built-in values are the table of the design; the file documents them as placeholders. See [limitations.md](../limitations.md).

## 5. Stop windows of a technology line

### In plain words

A window is the time span after a cabin arrives in which people may get out or in. The program makes the windows just long enough for a full cabin. Example for MDG (8 seats, slowest boarding 2.0 s, slowest alighting 1.2 s): boarding needs 8 x 2.0 = 16 s, alighting needs 8 x 1.2 = 9.6 s, rounded up to 10 s. A middle station: people get out from 0 to 10 s, people get in from 10 to 26 s, then the rope grabs the cabin again at 30 s (26 s + 4 s coupling time).

### Under the hood

**What it does.** Gives the stops of a technology line their alighting and boarding windows from the cabin capacity C and the largest service duration of the profiles, so that a full cabin can alight and board.

**Where.** `specification/CablecarPresets#technologyStop`, `#window`, `#ceil`.

**How it is computed.** All offsets are seconds after the cabin's arrival at the station. Per stop `i` of a route with `n` stops: `first` = (i = 0); `last` = (i = n-1 and n > 1).

- Profile of the stop: `alightingProfile` = the stop's own if given or if `first`, else the technology's (so the first stop gets none from the technology); `boardingProfile` = the stop's own if given or if `last`, else the technology's.
- `window(profile) = ceil(C x supportMax(profile))`, where `ceil(x) = Math.ceil(x - 1e-9)` (`EPSILON`, so 5 x 1.2 = 6, not 7). `supportMax` includes a truncation. Problems (code `TECHNOLOGY`, value 0 used): no profile (`no <alighting|boarding>Profile on the stop, and technology '<id>' gives none`), unknown profile, profile with no finite maximum.
- A = `window(alighting profile)`, B = `window(boarding profile)`, K = rope coupling seconds of the technology (missing gives a problem).
- Windows (each only where the stop does not give it explicitly; explicit attributes win one by one):

  | Stop | `alightingClose` | `boardingOpen` | `boardingClose` | `ropeCoupling` |
  |---|---|---|---|---|
  | first | 0 | 0 | B | `boardingClose` + K |
  | middle | A | A | A + B | `boardingClose` + K |
  | last | A | none | none | none |

  With the built-ins: MDG (C = 8, boarding max 2.0, alighting max 1.2): B = 16, A = ceil(9.6) = 10; first stop boards 0 to 16 with the rope at 20, a middle stop alights 0 to 10 and boards 10 to 26 with the rope at 30.
- Values are computed lazily (`Lazy`), so a problem is recorded only if the value is needed.
- `ropeCoupling` = effective `boardingClose` + K, also when `boardingClose` is given explicitly.
- `waitingAreaSquareMeters`, `sharingRule` are copied unchanged.

**Inputs and outputs.** Technology attributes `capacity`, `boardingProfile`, `alightingProfile`, `ropeCouplingSeconds`; stop attributes as listed. Output: `RouteStop`.

**When it runs.** During expansion (section 4).

**Pinned by.** `CablecarPresetsTest#windowsFollowTheEffectiveCapacity`, `#mdgLineExpandsToTheTableValues`, `#explicitAttributesWin`.

**Limits.** A middle stop of a technology line always boards and alights unless explicit attributes say otherwise (the configuration page says the same). A route with a single stop would be treated as a first stop (the validator reports it, section 13).

## 6. Section travel time and distance

### In plain words

A section is the rope between two neighbouring stations. If the file gives no travel time, the program divides the distance by the rope speed and rounds up to a whole second. Example: 650 m at 6.0 m/s = 108.3 s, so 109 s. The distance is taken from the file if given; else from the drawn route (geometry); else as the straight line between the stations.

### Under the hood

**What it does.** Gives a section of a technology line its travel time from the rope speed.

**Where.** `CablecarPresets#expandSection`, `#distance`.

**How it is computed.** `travelTimeSeconds` of the section if given. Else on a line without technology: `CablecarFormatException`. Else if the technology has no `ropeSpeedMps`: problem `section <id> has no travelTimeSeconds, and technology '<id>' gives no ropeSpeedMps`. Else

`travelTimeSeconds = ceil(distance / ropeSpeedMps)` (seconds, the `ceil` with `1e-9` tolerance of section 5),

with `distance` in metres = `distanceMeters` if given; else the 2-D polyline length of the geometry, summing `hypot(dx, dy)` of consecutive vertices (station vertices use the station coordinates); else the beeline `hypot` between the two stations. An unknown station in this path is a `TECHNOLOGY` problem (`unknown station`); for the beeline the distance is then 0, in a geometry the segments that touch that vertex are left out of the sum. (The reader already rejects unknown stations, so this only matters for raw files built in code.)

**Inputs and outputs.** Section `travelTimeSeconds`, `distanceMeters`, geometry; technology `ropeSpeedMps`. Output: `Section.travelTimeSeconds` (explicit seconds; the supply builder and validator read only this).

**When it runs.** During expansion.

**Pinned by.** `CablecarPresetsTest#mdgLineExpandsToTheTableValues`, `#theDistanceFallsBackToTheLengthOfTheGeometry`, `#theDistanceFallsBackToTheBeeline`.

**Limits.** The travel time follows the geometry length, but the supply builder's link length (section 9) uses `distanceMeters` or the beeline, never the geometry length.

## 7. `cabins` to headway (round trip)

### In plain words

Instead of a headway, a planner can say how many cabins hang on the rope. The program then works out how long one cabin needs for a full round trip and divides by the number of cabins. Example: round trip 480 s, 10 cabins, headway = 480 / 10 = 48 s. If a line has only one route (one direction written), the cabins must come back on the same rope, so the one-way time counts twice.

### Under the hood

**What it does.** A line may give `cabins`, the number of cabins on the rope, instead of headways. The headway then follows from the round trip time (design section 7).

**Where.** `CablecarPresets#expandLine`, `#headway`, `#lastArrival`.

**How it is computed.**

1. Checks (`TECHNOLOGY` problems, location `line <id>`): `cabins` below 1: `cabins must be at least 1, but is N`; a route of the line that also has `headwaySeconds`: `cabins together with headwaySeconds on route <id>`.
2. For each route with stops, `lastArrival` = arrival offset of the last stop relative to the arrival at the first stop, computed exactly as the supply builder does (section 9): `arrival_0 = 0`, `arrival_i = arrival_(i-1) + rope_(i-1) + travelTime(section i-1, i)` where `rope_(i-1)` = the stop's `ropeCoupling`, else its `boardingClose`, else its `alightingClose`. A missing section is a problem (`no section between ... and ...`) and gives 0.
3. `roundTrip` = sum over the routes of the line of `lastArrival`. **Single-route rule:** if the line has exactly one route, `roundTrip` is doubled (its cabins come back on the same rope). The dwell and rope coupling at the first stop of each route are already inside the arrival offsets of its own route; nothing is added for the turn.
4. Headway of every route (`#headway`): explicit `headwaySeconds` of the route; else with `cabins`: `ceil(roundTrip / cabins)` (the `1e-9` tolerance `ceil`; 0 if `cabins` < 1); else without technology: format error `missing attribute 'headwaySeconds' on route '<id>'`; else the technology's `headwaySeconds`, or problem `route <id> has no headwaySeconds, and technology '<id>' gives none`.

**Inputs and outputs.** `line@cabins`, `route@headwaySeconds`, sections and stop times. Output: `Route.headwaySeconds` (whole seconds are checked later by the validator).

**When it runs.** During expansion; the validator checks the result (`HEADWAY`, `WHOLE_SECONDS`).

**Pinned by.** `CablecarPresetsTest#cabinsGiveTheHeadway`, `#aSingleRouteLineCountsItsRouteTwice`, `#cabinsAndHeadwayTogetherAreAProblem`, `#theRoundTripOfCabinsIsTheSumOfTheSupplyBuildersLastArrivalOffsets`.

**Limits.** Round trip is a sum of one-way times; there is no turn time at the terminals beyond the stop windows. A line with more than one route per direction is rejected by the validator (`ROUTE_DIRECTION`). See [limitations.md](../limitations.md).

## 8. Waiting area capacity `auto` and walk-in

### In plain words

A waiting area can hold only so many people; the rest wait outside. With `auto`, the program computes the number from the area and a space per person of 0.30 m2. Example: 60 m2 / 0.30 = 200 persons. The walk-in time (default 10 s) is how long someone needs to walk from the entrance to the platform once a place is free.

### Under the hood

**What it does.** Turns `waitingAreaCapacity="auto"` into a number of persons from the waiting area, and gives every stop a walk-in time.

**Where.** `CablecarPresets#waitingAreaCapacity`; `evaluation/FlesserLevelOfService#personsAtAreaLimit`; `specification/CablecarSpecification.RouteStop#DEFAULT_WALK_IN_SECONDS`.

**How it is computed.**

- A number is passed through unchanged (any integer; the validator rejects values below 1, section 13).
- `auto` without `waitingAreaSquareMeters`: problem `WAITING_AREA` at `line L, route R, stop S`: `waitingAreaCapacity is auto, but the stop gives no waitingAreaSquareMeters` (reported directly, not de-duplicated); capacity stays empty.
- `auto` with area `a` m²: `capacity = floor(a / p + 1e-9)` persons, `p` = `cablecar.autoAreaPerPersonSquareMeters` (default 0.30 m², the LOS D bound of the analysis; for 60 m² the result is 200). An area so small that the result is 0 passes this step and is then a `WAITING_AREA` problem in the validator (`waitingAreaCapacity must be at least 1`).
- Absent `waitingAreaCapacity` means no limit (empty `OptionalInt`).
- `walkInSeconds` = the stop's value, else 10.0 s.

**Inputs and outputs.** Stop attributes `waitingAreaSquareMeters`, `waitingAreaCapacity`, `walkInSeconds`; config `cablecar.autoAreaPerPersonSquareMeters`. Output: `RouteStop.waitingAreaCapacity`, `.walkInSeconds` (used by the stop service, [page 1](1-station-and-cabins.md)).

**When it runs.** During expansion, for all lines (technology or not).

**Pinned by.** `CablecarXmlTest#autoUsesTheAreaOverZeroPointThree`, `#aWaitingAreaCapacityMustBeANumberOrAuto`; `CablecarScenarioValidatorTest#autoWithoutAreaIsAProblemAndASmallCapacityWarns`, `#waitingAreaCapacityAndWalkInRangesFail`, `#walkInSecondsMustBeFinite`.

**Limits.** `walkInSeconds` has an effect only together with `waitingAreaCapacity` (configuration page). See [limitations.md](../limitations.md).

## 9. Supply builder: nodes, links, facilities, routes, departures, vehicles

### In plain words

The simulation knows roads, stops and timetables, not cable cars. So the program draws the cable car as a very small road network that only cabins may use: one point per station, one link (road piece) per section, a stop at each station, and one vehicle per departure. All generated names start with `cc_`, so they never clash with existing ones. Example: route `AB` with stops A, B gets links `cc_AB_0` (a 1 m loop at A, where the cabin stands) and `cc_AB_1` (A to B), stops `cc_AB_A` and `cc_AB_B`, and vehicles `cc_AB_0`, `cc_AB_1`, and so on.

### Under the hood

**What it does.** Adds the generated MATSim objects of the specification to the scenario's network, transit schedule and transit vehicles. All ids start with `cc_`.

**Where.** `supply/CablecarSupplyBuilder#build`, `#buildRoute`, `#departureClose`, `#checkCollisions`; `supply/CablecarIds`.

**How it is computed.**

1. `checkCollisions` (before anything is changed): collects ids that the builder would generate twice or that already exist in the scenario, for nodes, links, stop facilities, transit lines, vehicles and vehicle types (sets in `TreeSet`, message `cable car ids already exist or are generated twice: ...`), then throws `IllegalStateException`. Nodes are a set, so two routes using one station are no collision. Transit route ids are compared inside the specification only (not against the scenario). Departure ids are not checked at all; they have the same form as the vehicle ids, which are.
2. Ids (`CablecarIds`, `PREFIX = "cc_"`):

   | Object | Id |
   |---|---|
   | node | `cc_<stationId>` (one per station that a route stops at; unused stations get none) |
   | link | `cc_<routeId>_<stopIndex>` (stop index from 0) |
   | stop facility | `cc_<routeId>_<stationId>` (so two lines or two directions at one station get separate facilities) |
   | transit line | `cc_<lineId>` |
   | transit route | `cc_<routeId>` |
   | departure | `cc_<routeId>_<k>` |
   | vehicle | `cc_<routeId>_<k>` |
   | vehicle type | `cc_<cabinTypeId>` |

3. Node coordinates: station `(x, y)`. Vehicle types: one per cabin type of the specification (also unused ones): network mode `cablecar` (`CablecarSupplyBuilder.MODE`), seats = capacity, standing room 0.
4. For each route, `cabinsPerHour = max(1, ceil(3600 / headwaySeconds))`. Link 0 is a loop at the first station: length `LOOP_LENGTH` = 1.0 m, free speed 1.0 m/s. Link `i` (i >= 1) runs from station `i-1` to station `i` of the route: length = `section.distanceMeters` if present, else `hypot` of the station coordinates (the geometry length is never used); free speed = `length / travelTimeSeconds`; the section is found in either direction (`IllegalStateException` if none). Every link: capacity `cabinsPerHour` (veh/h), 1 lane, allowed mode `{cablecar}`.
5. Offsets relative to the cabin's arrival at the first station: `departureClose(stop)` = `boardingClose` if present, else `alightingClose`. `arrival_0` has no arrival offset; `arrival_i = arrival_(i-1) + rope_(i-1) + travelTime_i` where `rope_(i-1) = ropeCoupling.orElse(close_(i-1))` (the code computes it as previous departure offset + (rope - close) + section time); `departureOffset_i = arrival_i + departureClose(stop_i)`; `firstClose = departureOffset_0`.
6. Stop facility: `cc_<route>_<station>` at the station coordinates, `isBlocking=false`, link = link `i`, name = station name. Station access and egress: `TransitScheduleUtils.setStopAccessTime(accessSeconds)` and `setStopEgressTime(egressSeconds)` only if the value is > 0 (so a file without these keeps the v1 schedule). Route stop: `awaitDepartureTime(true)`, departure offset as above, arrival offset for i >= 1, `allowBoarding = boardingClose present`, `allowAlighting = (i > 0)`.
7. Network route: start link 0, intermediate links 1 to n-2, end link n-1. Transit route mode `cablecar`.
8. Departures: for `k = 0, 1, ...` while `firstDeparture + k x headway <= lastDeparture + 1e-9`: one vehicle `cc_<route>_<k>` of the line's vehicle type and one departure at MATSim time `firstDeparture + k x headway - firstClose` (the first stop's departure offset is the boarding close, so the MATSim departure is the cabin arrival at the first station). Times after midnight are allowed.
9. After all lines: `StationTransferTimes.add` (section 11), then `scenario.addScenarioElement("cablecarSpecification", spec)`.

`addCablecars(scenario)` is the entry point used by runners; its order is in section 14.

**Inputs and outputs.** In: `CablecarSpecification`, scenario network, `getTransitSchedule()`, `getTransitVehicles()`. Out: the objects above and the scenario element.

**When it runs.** Before the `Controler` is created.

**Pinned by.** `supply/CablecarSupplyBuilderTest`: `routeStopsForbidBoardingWhereNoBoardingWindowExists`, `departureOffsetIsBoardingClose`, `firstDepartureIsTheCabinArrival`, `linksAreCablecarOnly`, `cablecarLinksCarryTheCabinsPerHour`, `reverseRouteUsesTheSectionsBackwards`, `facilitiesLieOnTheirLinkAndVehiclesHaveSeats`, `facilitiesCarryTheStationTimes`, `onlyAPositiveTimeSetsItsAttribute`, `dropOffOnlyStopDepartsAtTheAlightingClose`, `departuresAfterMidnightAreGenerated`, `twoLinesAtOneStationGetSeparateFacilities`, `idCollisionLeavesScenarioUnchanged`.

**Limits.** A stop with `boardingClose` absent is drop-off only and departs at its `alightingClose`. The link length ignores the geometry; the loop link is 1 m. See [limitations.md](../limitations.md).

## 10. Service index

### In plain words

A lookup table for the simulation: given a cabin (vehicle), when does it leave, and at each stop, when does boarding open and close? Example: a cabin arrives at stop B at 100 s after its arrival at the first station; with a boarding window of 10 to 26 s, boarding at B is open from 110 s to 126 s after that first arrival.

### Under the hood

**What it does.** Maps each cable car vehicle to its service (departure time and route template) and each stop facility to its stop template, with all windows as absolute offsets from the MATSim departure time. The stop handler reads it.

**Where.** `supply/CablecarServiceIndex#build`, `#forVehicle`, `#isCablecarVehicle`, `#stopFor`, `#routes`, `#maxBoardingWindow`.

**How it is computed.** For every route of every line, `transitLine` and `transitRoute` are looked up by `cc_` id (`IllegalStateException` `schedule has no transit line|route ...` if missing). For stop `i`: `arrival` = the scheduled arrival offset (0 where none, i.e. the first stop); `boardingOpenOffset = arrival + boardingOpen`, `boardingCloseOffset = arrival + boardingClose` (empty without boarding); `alightingCloseOffset = arrival + alightingClose`. Profiles and sharing rule are resolved to their `ProfileSpec` / `SharingRule` objects. `maxBoardingWindow` = max over stops that board of `closeOffset - openOffset`. Every departure of the route registers its vehicle: `CablecarService(vehicleId, departureTime, template)`. `RouteTemplate.capacity` = the cabin type's capacity.

**Inputs and outputs.** `CablecarSpecification`, `TransitSchedule` (filled by section 9). Records: `CablecarService`, `RouteTemplate`, `StopTemplate(index, stationId, routeId, facilityId, arrivalOffset, alightingCloseOffset, boardingOpenOffset, boardingCloseOffset, alightingProfile, boardingProfile, sharingRule, waitingAreaSquareMeters, waitingAreaCapacity, walkInSeconds)`.

**When it runs.** Lazily in the injector (`CablecarModule#serviceIndex`, singleton); also in `analysis/CablecarReanalysis` (page 3).

**Pinned by.** `supply/CablecarServiceIndexTest#vehicleMapsToItsServiceAndWindows`.

**Limits.** Offsets are relative to the cabin's arrival at the first station (the MATSim departure), not to a later stop's arrival.

## 11. Station access and egress: minimal transfer times

### In plain words

Some stations have a lobby or stairs: it takes time to get from the street to the platform (access) and back (egress). The router (the program that picks the best trip) adds these times for the first and last walk. For walks between two stops (transfers) it would forget them. So the program writes explicit transfer times that already include them. Example: a bus stop 100 m away, effective walking speed 1.0 m/s: walk 100 s; station access 60 s, egress 30 s. Bus to cable car = 100 + 60 = 160 s; cable car to bus = 100 + 30 = 130 s.

### Under the hood

**What it does.** Raptor adds a facility's access and egress times to the walk to and from the stop, but gives transfers between stops no such times, and an explicit minimal transfer time replaces Raptor's own. So for every timed cable car facility the builder writes explicit pairs that contain the walk as Raptor computes it plus the station times (design section 6.2).

**Where.** `supply/StationTransferTimes#add`, `#walkParams`, `#servedFacilities`; inner record `Place(station, lineId)`.

**How it is computed.**

1. `cablecar` facilities: for every route stop the facility `cc_<route>_<station>` maps to `Place(station, lineId)`. A place is timed if `accessSeconds > 0 || egressSeconds > 0`. If no place is timed, return (nothing written, nothing logged).
2. Walk parameters: the first of `transit_walk`, `non_network_walk`, `walk` in `config.routing().getTeleportedModeParams()` (Raptor's order); none, or one without speed or beeline factor: `IllegalStateException`. `walkSpeed = teleportedModeSpeed / beelineDistanceFactor` (m/s); `floor = transitRouter.additionalTransferTime`; `radius = transitRouter.maxBeelineWalkConnectionDistance`.
3. `served` = all facilities served by any route in the schedule (cable car and others).
4. For each timed cable car facility `f` that is served, and each other served facility `o != f`, in iteration order: skip if the pair was written from the other end (`written` set); `beeline = Euclidean(f, o)`, skip if `beeline > radius`; `walk = max(beeline / walkSpeed, floor)` seconds (= `max(beeline x factor / speed, floor)`). With `there` = the place of `o` if it is a cable car facility:

   | `o` is | Time into `f` (`o` to `f`) | Time out of `f` (`f` to `o`) |
   |---|---|---|
   | not a cable car facility | `walk + access(f)` | `walk + egress(f)` |
   | facility of the same station, same line | no pair (Raptor drops these) | no pair |
   | facility of the same station, another line | `walk + max(access, egress)` | same value |
   | facility of another station | `walk + egress(there) + access(f)` | `walk + egress(f) + access(there)` |

   Written with `MinimalTransferTimes.set(from, to, seconds)` in both directions.
5. No same-stop pair is ever written (Raptor would use it as a fallback for other transfers) and no pair with an unserved facility (Raptor's data preparation fails on it). A station with both times 0 gets no pairs of its own, so the defaults keep v1's transfers; a timed station next to a zero-time station adds only its own time (the zero station's `egress`/`access` are 0).
6. Log (info): `station transfer times: {} minimal transfer time pairs for {} cable car facilities with station times` (the number of entries in `written`, i.e. both directions counted, and the number of timed served facilities).

**Inputs and outputs.** Station `accessSeconds`/`egressSeconds`; config `routing` walk params, `transitRouter.additionalTransferTime`, `transitRouter.maxBeelineWalkConnectionDistance`. Output: entries in `schedule.getMinimalTransferTimes()`; stop attributes on facilities are set in section 9.

**When it runs.** At the end of `CablecarSupplyBuilder#build`, once, before the run. It needs `swissRailRaptor.transferCalculation=Initial`, which the validator requires (`TRANSFER_CALCULATION`).

**Pinned by.** `supply/StationTransferTimesTest`: `pairsAreWrittenBothWaysWithTheStationTimes`, `intoTheStationCountsAccessAndOutOfItEgress`, `noSameStopPairAndNoUnservedFacility`, `twoLinesAtOneStationUseTheLongerStationTime`, `twoNearbyStationsAddBothStationTimes`, `aTimedStationNextToAZeroStationAddsOnlyItsOwnTime`, `withoutAWalkModeTheBuildFails`, `aWalkModeWithoutSpeedMakesTheBuildFail`, `aStationWithoutNearbyStopsGetsNoPairsButKeepsAccessAndEgress`, `aStationWithZeroTimesGetsNoPairs`, `theWalkIsFlooredAtTheAdditionalTransferTime`, `theWalkModeIsTheFirstOfTransitWalkNonNetworkWalkAndWalk`.

**Limits.** The pairs are computed from beeline distances at build time; with `transferCalculation=Adaptive` Raptor reads them differently (not supported). In the simulation the walks take exactly the routed time apart from Raptor's transfer walk margin (see [model.md](../model.md#station-access)).

## 12. Validator: configuration checks

### In plain words

Besides the cable car file, the simulation config must be set right, for example one thread (the simulation works on one task at a time, not in parallel) and a time step of 1 s. The validator checks all such settings and lists every problem at once, each with a code (a short name for the rule) and a place. Example line: `TIME_STEP at config qsim: qsim.timeStepSize must be 1, but is 0.1`. Some findings are only warnings: they are logged and the run goes on.

### Under the hood

**What it does.** Checks the other config groups for the settings a cable car needs, and gives advice (warnings) that never stops a run. All problems are collected, each with a code, a location and a message; `requireValid` throws one `CablecarValidationException` (one line per problem: `<CODE> at <location>: <message>`).

**Where.** `supply/CablecarScenarioValidator#validate` (calls `validateConfig`, then `validateSpecification`, `checkGeoTransform`, `checkStartTime`), `#validateConfig`, `#checkSampleSize`, `#sampleSizeWarnings`, `#fareWarnings`, `#requireValid`.

**How it is computed.** The order of problems in `validate`: config checks, specification checks (section 13), `GEO_TRANSFORM`, `START_TIME`.

| Code | Location | Condition (problem) |
|---|---|---|
| `NOT_DETERMINISTIC` | `config SBBPt` | group `SBBPt` not a registered `SBBTransitConfigGroup`, or `deterministicServiceModes` lacks `cablecar` |
| `PASSENGER_MODE` | `config transit` | `transit.transitModes` contains `cablecar` |
| `MAIN_MODE` | `config qsim` | `qsim.mainModes` contains `cablecar` |
| `TIME_STEP` | `config qsim` | `qsim.timeStepSize != 1.0` |
| `MOBSIM` | `config controller` | `controller.mobsim` set and not `qsim` |
| `THREADS` | `config qsim` | `qsim.numberOfThreads != 1` |
| `SAMPLE_SIZE` | `config cablecar` | `cablecar.sampleSize < 1` while `swissRailRaptor.useCapacityConstraints` is on (capacity learning sees real riders only) |
| `TRANSIT_OFF` | `config transit` | not both `transit.useTransit` and `transit.usingTransitInMobsim` |
| `TRANSFER_CALCULATION` | `config swissRailRaptor` | `transferCalculation` set and not `Initial` (plain groups read by parameter name) |
| `GEO_TRANSFORM` | `config global` | no `geoAnchor` and `CablecarGeometryExporter.toWgs84` throws, while `writeGeometry` is on or `writeAnalysisInterval > 0` (without a typed `CablecarConfigGroup`, i.e. no `cablecar` group or a plain one read from a file, both outputs count as on) |
| `START_TIME` | `config qsim` | `qsim.startTime` defined and, for some route with stops and `firstDeparture <= lastDeparture`, `firstDeparture - departureClose(first stop) < startTime`; one problem listing all such routes with their arrival |

`sampleSize` is read from a typed or a plain group (a plain group: parameter `sampleSize`, 1.0 if absent, NaN if not a number); `useCapacityConstraints` likewise (false without a group). The range of `cablecar.sampleSize` itself is checked by the config group, not here.

Warnings (never problems; logged by `addCablecars`):

| Method | Code | Condition |
|---|---|---|
| `sampleSizeWarnings` | `SAMPLE_SIZE` | `cablecar.sampleSize != qsim.flowCapacityFactor` (message names the Java getter `flowCapFactor`; the config parameter is `flowCapacityFactor`) |
| `fareWarnings` | `FARE` | typed `cablecar` group with surcharge > 0, `surchargeInRouting` on and `useCapacityConstraints` on |

**Inputs and outputs.** `Config` (and `CablecarSpecification` for `GEO_TRANSFORM` and `START_TIME`). Output: `List<ValidationProblem>`.

**When it runs.** In `addCablecars`, after reading the file, before any change to the scenario. `CablecarModule` repeats the config checks at install (see page 5).

**Pinned by.** `CablecarScenarioValidatorTest`: `cablecarNotDeterministicFails`, `unregisteredSbbGroupFails`, `passengerModeFails`, `mainModeFails`, `timeStepOtherThanOneSecondFails`, `dsimFails`, `threadsFail`, `sampleSizeChecks`, `sampleSizeChecksReadUntypedGroups`, `transitOffFails`, `adaptiveTransferCalculationIsAProblem`, `adaptiveTransferCalculationInAnUntypedGroupIsAProblem`, `geoTransformIsReportedForAnUnknownCrsWithoutAnchorAndWhileOutputsAreOn`, `startTimeAfterTheFirstCabinArrivalIsAProblem`, `undefinedStartTimeIsAccepted`, `allProblemsAreReportedTogether`.

**Limits.** That the SBB transit engine is among the QSim components is not a config setting; the stop handler factory fails with a message instead (page 1).

## 13. Validator: specification checks

### In plain words

The validator also checks the cable car file for sense. Examples: a cabin with 8 seats and slowest boarding 2.0 s needs 16 s, but the window is 10 s: that is a warning (a full cabin cannot board). People need up to 8 x 1.2 s = 9.6 s to get out but the alighting window is 5 s: that is an error. Two routes in the same direction on one line: error. Each rule has a code, listed below.

### Under the hood

**What it does.** Checks the meaning of the expanded specification. Every method reports all problems. It sees the headways after technologies and `cabins` have been expanded.

**Where.** `supply/CablecarScenarioValidator#validateSpecification`, `#checkProfile`, `#parameterProblem`, `#empiricalProblem`, `#checkStationTimes`, `#checkSharingRule`, `#checkLine`, `#checkOneHeadway`, `#checkOneRoutePerDirection`, `#checkRoute`, `#checkStop`, `#warnings`, `#checkBoardingBudget`. Locations: `profile P`, `sharingRule R`, `station S`, `line L, section X`, `line L`, `route R`, `route R, stop S`.

**How it is computed.** Order: profiles, sharing rules, stations, lines. "Whole" means finite and `value == Math.rint(value)`. Budget comparisons use `END_TOLERANCE` (1e-9).

Per profile (`checkProfile`):

| Code | Condition |
|---|---|
| `PROFILE_PARAMETERS` | Empirical: fewer than 2 points, non-finite point, first probability not 0 or last not 1, not strictly increasing in value and probability (then no further check of that profile). Triangular: min, mode, max not finite, or not `min < max` and `min <= mode <= max`. Gamma: shape or scale not positive and finite. Lognormal: mu not finite, sigma not positive and finite. For triangular, gamma and lognormal only the first such fault is reported; `UNBOUNDED_PROFILE`/`NON_POSITIVE_DURATION` are still checked, the `TRUNCATION` check is skipped. |
| `UNBOUNDED_PROFILE` | `!bounded()`: gamma or lognormal without truncation |
| `NON_POSITIVE_DURATION` | bounded but `supportMin <= 0` |
| `TRUNCATION` | not a constant and `DistributionServiceTimeModel.of(profile).massWithinSupport() = F(supportMax) - F(supportMin)` is not above 0 |

Sharing rule (`SHARING_RULE`): `partySize < 1`; `aloneUpToQueue < 0`; `fullFromQueue <= aloneUpToQueue`.

Station (`ACCESS_TIME`): `accessSeconds` and `egressSeconds` each must be >= 0 and whole.

Line (`checkLine`):

| Code | Condition |
|---|---|
| `TRAVEL_TIME` | a section's `travelTimeSeconds` is not above 0, or more than 1 s off the section's distance over the rope speed of the line's technology (`CablecarScenarioValidator#travelTimeProblems`, with `CablecarPresets#ropeSpeedMps` and `#sectionLengthMeters`) |
| `WHOLE_SECONDS` | a positive section travel time that is not whole |
| `MISSING_REFERENCE` | the line's cabin type is unknown |
| `HEADWAY` (line) | the routes with positive headway have more than one distinct headway (a line runs at one headway all day; message lists each route's headway) |
| `ROUTE_DIRECTION` | two routes have the same first and last station (a line has one route per direction) |

Route (`checkRoute`):

| Code | Condition |
|---|---|
| `HEADWAY` | `headwaySeconds` not above 0 |
| `WHOLE_SECONDS` | headway, `firstDeparture`, `lastDeparture` not whole; `lastDeparture < firstDeparture` |
| `WINDOW_ORDER` | fewer than 2 stops |
| `MISSING_REFERENCE` | consecutive stops not joined by a section (either direction) |
| `WINDOW_ORDER` | first stop has `boardingClose` and `firstDeparture < boardingClose` (cabin would arrive before time 0) |

Stop (`checkStop`; `boardingAttributes` = any of `boardingOpen`, `boardingClose`, `ropeCoupling`, `boardingProfile`; `boards` = boardingAttributes and not last stop):

| Code | Condition |
|---|---|
| `WHOLE_SECONDS` | `alightingClose`, `boardingOpen`, `boardingClose`, `ropeCoupling` not whole |
| `WINDOW_ORDER` | last stop with boarding attributes; `alightingClose < 0`; a boarding stop without `boardingOpen` or `boardingClose`; for a boarding stop `0 <= alightingClose <= boardingOpen < boardingClose <= ropeCoupling` violated (`ropeCoupling` defaults to `boardingClose`) |
| `MISSING_REFERENCE` | boarding stop without `boardingProfile`; stop after the first without `alightingProfile`; unknown profile; unknown sharing rule |
| `ALIGHTING_BUDGET` | index > 0, profile and cabin capacity known, support finite, and `capacity x alightingProfile.supportMax > alightingClose + 1e-9` (everyone must be able to get off) |
| `BOARDING_SUPPORT` | boarding stop, finite support, and `boardingProfile.supportMax > (boardingClose - boardingOpen) + 1e-9` (a queue head must fit into an empty cabin) |
| `SHARING_RULE` | rule given at a stop that does not board; `partySize` above the cabin capacity |
| `WAITING_AREA` | area given at a stop that does not board; area not above 0; capacity given at a stop that does not board; capacity below 1; `walkInSeconds` negative, NaN or infinite |

Warnings (`#warnings`, never problems; for every stop except the last of a route; skipped for lines with unknown cabin type):

| Code | Condition |
|---|---|
| `BOARDING_BUDGET` | `boardingOpen`, `boardingClose`, `boardingProfile` all present, support finite, and `capacity x supportMax > (close - open) + 1e-9`: a full cabin cannot board |
| `WAITING_AREA` | `waitingAreaCapacity` present, at least 1 and below the cabin capacity: a cabin can never fill |

Codes not produced by this class: `COSTS` (cost parameter file, `costs/CostParametersReader`, `costs/CostModel`; page 4); `TECHNOLOGY` and the `auto` case of `WAITING_AREA` (expansion, sections 4 to 8); `FARE` is produced here only as a warning (`fareWarnings`).

**Inputs and outputs.** `CablecarSpecification`. Output: `List<ValidationProblem>`.

**When it runs.** In `addCablecars`, after expansion (section 14).

**Pinned by.** `CablecarScenarioValidatorTest`: `validGridHasNoProblems`, `validGridHasNoWarnings`, `missingReferenceFails`, `missingAlightingProfileFails`, `alightingBudgetFails`, `boardingSupportFails`, `unboundedProfileFails`, `unboundedBoardingProfileReportsOnlyUnbounded`, `nonPositiveDurationFails`, `windowOrderFails`, `boardingAtTheLastStopFails`, `negativeOrFractionalStationTimesAreProblems`, `fractionalOffsetFails`, `lastDepartureBeforeFirstFails`, `nonPositiveHeadwayFails`, `routesOfALineAtDifferentHeadwaysFail`, `twoRoutesInOneDirectionFail`, `nonPositiveTravelTimeFails`, `routeWithOneStopFails`, `firstDepartureBeforeBoardingCloseFails`, `sharingRuleAboveCapacityFails`, `sharingRuleThresholdsFail`, `sharingRuleOnStopWithoutBoardingFails`, `sharingRuleRangesFail`, `waitingAreaAtTerminusFails`, `nonPositiveWaitingAreaFails`, `truncationOutsideTheSupportIsAProblem`, `truncationInsideTheSupportIsAccepted`, `empiricalTruncationOutsideItsPointsIsAProblem`, `truncationFarInTheTailIsAProblem`, `invalidTriangularParametersAreProblemsNotExceptions`, `gammaShapeOfZeroIsAProblemNotAnException`, `invalidEmpiricalPointsAreProblemsNotExceptions`; warnings: `aBoardingWindowTooShortForAFullCabinIsOnlyAWarning`, `aBoardingWindowOfExactlyAFullCabinHasNoWarning`, `theShortWindowsOfTheS3FixtureAreWarnedAbout`, `anUnboundedBoardingProfileHasNoBudgetWarning`, `budgetsAcceptWindowsThatFitWithinTheTolerance`.

**Limits.** Only the reader rejects a route that visits a station twice; the validator does not check it. The reader also checks that sections join the stops, and the validator repeats that join check for specifications built in code. Warnings do not stop a run ([limitations.md](../limitations.md)).

## 14. `addCablecars`: the order of everything

### In plain words

One call does it all, in a fixed order: read, fill in, check, warn, build. If the check fails, nothing has been changed in the scenario, so you can fix the file and start again.

### Under the hood

**What it does.** The single entry point that runners call before they create the `Controler`.

**Where.** `supply/CablecarSupplyBuilder#addCablecars`.

**How it is computed.** In order:

1. `ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class)`; file URL from `getCablecarFileURL(config.getContext())`.
2. `CablecarReaderXMLv1.read(url, group.getAutoAreaPerPersonSquareMeters())`: read (section 1) and expand (sections 4 to 8). May throw `CablecarFormatException` or `CablecarValidationException` (`TECHNOLOGY`, `WAITING_AREA`).
3. `CablecarScenarioValidator.requireValid(validate(config, spec))`: throws `CablecarValidationException` with all problems; nothing in the scenario has been changed yet.
4. Warnings logged at WARN, never stopping: `warning in the cable car specification, {}` (`warnings(spec)`: `BOARDING_BUDGET`, small `WAITING_AREA`), `warning in the fare settings, {}`, `warning in the sample size, {}`.
5. `build(scenario, spec)` (section 9), including station transfer times (section 11) and the scenario element.

Then the Controler is created, `Cablecar.install(controler)` and `CablecarModule` take over (page 5).

**Pinned by.** `CablecarSupplyBuilderTest#addCablecarsLogsTheBoardingBudgetWarningsAndGoesOn`, `#idCollisionLeavesScenarioUnchanged`; `CablecarScenarioValidatorTest#allProblemsAreReportedTogether`.

**Limits.** None beyond the sections above.

## 15. Geometry (display only)

### In plain words

Geometry is the drawn route of the rope: a line through points, with optional towers and heights. It is only for maps and animations and never changes travel times. The map file uses longitude and latitude. For made-up coordinate systems, the file can give a geoAnchor (the real-world position of the point 0,0).

### Under the hood

**What it does.** Describes the alignment of each section (vertices, towers, heights) in the scenario CRS and exports stations, alignments and towers as one GeoJSON in WGS84. Geometry never changes operations (design section 8; T19 in the design): travel times and link lengths come from sections 6 and 9, not from the drawing.

**Where.** `geometry/CablecarGeometry#of`, `#length`, `#pointAt`, `#heightAt`, `#locate`; `geometry/GeoAnchorTransformation#transform`; `geometry/CablecarGeometryExporter#toWgs84`, `#write`, `#alignment`, `#position`; `geometry/CablecarGeometryListener#notifyStartup`.

**How it is computed.**

1. `CablecarGeometry.of(spec, section, reversed)`: without `<geometry>` the section is schematic: two vertices, the station coordinates (with `z` if the station has one). With geometry: station vertices take the station coordinate (with its `z`), point vertices their `x`, `y` (and `z` if given). A point vertex with a support makes a `Tower(coord, z, heightAboveGround)`. Fewer than 2 vertices: `IllegalArgumentException` (only reachable for specifications built in code). `reversed` reverses vertices and towers (used for the opposite route by the trajectory export, page 3).
2. `heightsConsistent` = every vertex has a `z`. Heights are never invented: `heightAt(d)` is empty unless consistent.
3. `length()` = 2-D arc length, sum of `hypot(dx, dy)` of consecutive vertices. `pointAt(d)`: `d` clamped to `[0, length]`, linear interpolation in x and y on the segment found by the cumulative lengths; `heightAt(d)` interpolates `z` the same way (the fraction is 0 for a zero-length segment).
4. Transformation (`toWgs84`): the `geoAnchor` if the specification has one, else `TransformationFactory.getCoordinateTransformation(global.coordinateSystem, WGS84)`; no CRS or `Atlantis` and no anchor gives `IllegalArgumentException`. Anchor transform (`GeoAnchorTransformation`, equirectangular, degrees): `lat = lat0 + toDegrees(y / R)`, `lon = lon0 + toDegrees(x / (R x cos(lat0)))`, `R = 6 371 000 m` (`EARTH_RADIUS`); the height is carried through unchanged.
5. `write` builds one `FeatureCollection` (Jackson, indented), features in this order: all stations; then for each line and each section its alignment (forward direction, `reversed=false`); then all towers.
   - Station feature: `Point` `[lon, lat, z?]`, properties `layer="station"`, `id`, `name`; `z` only if the station has one.
   - Alignment feature: `LineString` of the transformed vertices, with `z` on each coordinate only if `heightsConsistent`. If the coordinates have fewer than 2 distinct values (after transformation, with `z`), the section is left out with a WARN (`cable car section '{}' is left out of cablecar_geometry.geojson: it has one point after deduplication`); a route A, B, A counts as 2 distinct points and is kept. Properties: `layer="alignment"`, `line`, `section`, `from`, `to`, `schematic`, `distanceMeters` (= `section.distanceMeters` else the beeline between the stations: the operational distance as the supply builder takes it), `geometricLength` (= `length()`, 2-D, in scenario CRS units).
   - Tower feature: `Point` `[lon, lat, z?]` (`z` if the vertex has one), properties `layer="tower"`, `section` (the first section that has this tower), `heightAboveGround`. Deduplicated across all sections and lines by the key (x, y, heightAboveGround) in scenario coordinates.
6. `CablecarGeometryListener#notifyStartup`: if `cablecar.writeGeometry` is on, `write(spec, toWgs84(config, spec), io.getOutputFilename("cablecar_geometry.geojson"))`. `IOException` becomes `UncheckedIOException`.
7. `GEO_TRANSFORM` (section 12) reports in advance when `toWgs84` would throw.

**Inputs and outputs.** `geoAnchor`, `station@z`, `section/geometry/vertex`, `support@height`; config `global.coordinateSystem`, `cablecar.writeGeometry`. Output: `<outputDir>/cablecar_geometry.geojson` (`CablecarGeometryExporter.FILE`). The same `CablecarGeometry` and `toWgs84` are used by the trajectory export (`analysis/CablecarTrajectoryExporter`, page 3) and the dashboard plan (`DashboardPlan`, page 5).

**When it runs.** `StartupListener`, bound whatever `cablecar.analysis` says.

**Pinned by.** `geometry/CablecarGeometryTest`: `sectionWithGeometryIsNotSchematicAndKeepsItsHeights`, `sectionWithoutGeometryIsASchematicStraightLine`, `reversedGeometryRunsBackwards`, `pointAtInterpolatesByArcLength`. `geometry/CablecarGeometryExporterTest`: `t20GeojsonIsValidWgs84`, `anchorTransformationIsEquirectangularAroundTheAnchor`, `anchorWinsOverTheConfiguredCrs`, `t20TowersAreDeduplicatedAcrossDirections`, `t20HeightsAreKeptAndMissingStayMissing`, `t20SectionWithoutGeometryIsSchematic`, `stationsCarryIdAndName`, `aSectionWithOnePointAfterDeduplicationIsLeftOut`, `theGeojsonThroughIoUtilsEqualsTheDirectOutputInADirectoryWithASpace`.

**Limits.** Display only: the equirectangular anchor transform is not a map projection and degrades away from the anchor; heights are not interpolated from neighbours when some vertex lacks one; `distanceMeters` in the GeoJSON can differ from `geometricLength`. See [visualization.md](../visualization.md#geometry).

## Data flow

```
cablecar.xml --(CablecarReaderXMLv1.readRaw)--> RawCablecarFile
     |                                              |
     |                              CablecarPresets.expand (technologies, windows,
     |                              travel times, cabins -> headway, auto capacity)
     |                                              v
     |                                   CablecarSpecification
     |                                      |        |        \
     |       CablecarScenarioValidator <----+        |         +--> scenario element "cablecarSpecification"
     |       (config + spec; throws, or warns)       |                      |
     |                                               v                      v
     |                                  CablecarSupplyBuilder.build   CablecarModule (injector)
     |             nodes, links cc_<route>_<i>, facilities, routes,           |        |
     |             departures, vehicles, vehicle types                        |        +--> CablecarServiceIndex (stop handler, reanalysis)
     |                         |                                              |
     |                         +--> StationTransferTimes (minimal transfer    +--> startup: CablecarSpecificationListener -> output_cablecar.xml
     |                              times from access/egress)                 +--> startup: CablecarGeometryListener -> cablecar_geometry.geojson
     v                                                                              (CablecarGeometry, GeoAnchorTransformation)
 (DOCTYPE cablecar_v1.dtd checked by the parser if present)
```

## Discrepancies found

- `docs/configuration.md` (Validation codes, `FARE`) says `FARE` is reported for "a negative fare, surcharge or class fare, a fare class with `minAge` above `maxAge`, or two classes with overlapping ages". In the code `Code.FARE` is produced only by `CablecarScenarioValidator#fareWarnings` (the surcharge-in-routing warning). The fare values are checked by `CablecarConfigGroup` (`IllegalArgumentException` from `checkConsistency`, message `config parameter ...`), which does not use `ValidationProblem` or the code `FARE`. Differs.
- `docs/configuration.md` (Required settings) lists `SAMPLE_SIZE` as "`cablecar.sampleSize` 1 while `swissRailRaptor.useCapacityConstraints` is on". The code reports a problem when `sampleSize < 1` (not for a value above 1, which the config group rejects anyway). Wording only; behaviour matches.
- `docs/configuration.md` (Validation codes, `WAITING_AREA`) states that a `waitingAreaCapacity` below the cabin capacity is a warning. The code warns only for capacities from 1 up to the cabin capacity minus 1 (a capacity below 1 is a problem, not a warning). Matches in substance.
