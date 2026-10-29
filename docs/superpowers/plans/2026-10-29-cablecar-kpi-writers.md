# Cable Car KPI Writers Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Write the cable car KPIs of every MATSim iteration as CSVs and PNG charts in MATSim style: over the iterations in the output root, and as one-day detail files in `ITERS/it.N`.

**Architecture:** Two new event handlers, `CablecarRideAnalysis` and `CablecarOperationAnalysis`, observe each iteration next to the v1 `CablecarEventsAnalysis`. A pure calculator, `CablecarKpis`, turns their results and the v1 evaluations into per-line and per-facility KPI records. Writers turn the records into CSVs, and `CablecarCharts` draws them with MATSim core's chart classes. `CablecarAnalysisListener` orchestrates all of this per iteration, behind gates that follow MATSim's conventions.

**Tech Stack:** Java 25, MATSim 2026.0 (`org.matsim.core.utils.charts`, JFreeChart 1.5.6 from core), SBB extensions 2026.0, commons-csv, JUnit 6, AssertJ.

**Spec:** `docs/superpowers/specs/2026-10-29-cablecar-kpi-writers-design.md`. Read it first. Its §5 defines every KPI; the tasks below cite it instead of repeating it.

## Global Constraints

- Build offline with JDK 25: `export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"`, then `./mvnw -o verify`. The JDK 21 shell default does not work.
- No new dependency: `pom.xml` stays unchanged.
- Every new Java file starts with the project's license header block, copied from any existing file, and uses tabs, the package layout and the Javadoc density of its neighbours.
- All labels in files and charts are English.
- CSVs:
  - the delimiter is `config.global().getDefaultDelimiter()`;
  - numbers come from `Csv.number`: NaN is an empty cell, whole numbers have no decimals, everything else uses `Double.toString`;
  - time bins come from `Csv.time` (`HH:MM:SS`);
  - new files are uncompressed `.csv`.
- The existing files `cablecar_stations.csv`, `cablecar_queue_per_minute.csv`, `cablecar_passengers.csv.gz` (it stays gzip), `cablecar_trajectories.json` and `cablecar_geometry.geojson` keep their names and columns.
- Charts:
  - use core's `XYLineChart` and `StackedBarChart` with `addMatsimLogo()`;
  - are 800 × 600 px over the iterations and 1024 × 768 px per iteration;
  - format axis numbers in English (`NumberAxis.createStandardTickUnits(Locale.ENGLISH)`);
  - fill the LOS series A–F with the colors green `(0,128,0)`, `(140,200,60)`, `(240,210,0)`, `(250,150,30)`, `(220,40,30)` and dark red `(130,0,20)`.
- A chart that fails to draw logs a warning and never stops the run.
- The analyses only observe. Their state is cleared in `startIteration(int)`, never in `reset`.
- Do not touch `docs/img/`, `scripts/figures/`, `README.md` or `docs/siouxfalls-cablecar-first-line.md`.
- Commit messages use the form `<area>: <lower-case summary>`, for example `analysis: add the operation analysis`. Each ends with the line `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Run a single test class with `./mvnw -o -q test -Dtest=<ClassName>`.

## Review Focus

1. **A continued run** (`controller.firstIteration` > 0). The mode baseline and the history start at the first iteration of this run, not at 0. Task 4 pins this with iterations 5 and 6, and Task 1 with a first iteration of 5.
2. **A line nobody rides** in an iteration, or a facility without boardings. Its shares are NaN and written as empty cells, and the charts still draw. Task 6 pins this with line L2, Task 9 with a NaN history.
3. **Two cable car lines.** Their rows, shares and charts never mix. Tasks 6, 9 and 10 use two lines.
4. **Private cars and transit drivers** that enter vehicles. They are neither rides nor pt trips. Task 3 pins this with person `x4` and the cabin's driver.
5. **Trips still open at the end of the iteration.** A person still on board counts as a ride with the OD station `unknown`. A person who alighted but whose trip did not end has the egress `unknown`. Task 3 pins this with `x5` and `x6`.

## File Structure

- `analysis/OutputGates.java` (new): when per-iteration files and charts are written.
- `analysis/CablecarOperationAnalysis.java` (new): cabin runs, cabin-km and cabin-hours, section loads per hour, close reasons.
- `analysis/CablecarRideAnalysis.java` (new): rides with their trip context, that is access and egress, OD, passenger-km, pt trips and the mode before.
- `analysis/CablecarAnalysisListener.java` (modified): orchestration and gates.
- `CablecarModule.java` (modified): bindings.
- `evaluation/Csv.java` (new): the CSV printer, number and time formats.
- `evaluation/WaitBins.java` (new): waits per 15 min of queue entry, from the passenger rows.
- `evaluation/CablecarKpis.java` (new): the KPI records of one iteration.
- `evaluation/CablecarStatsWriter.java` (new): the history and the three over-iteration CSVs.
- `evaluation/CablecarDayWriter.java` (new): the six per-iteration CSVs.
- `evaluation/ChartStyle.java` (new): the shared chart look.
- `evaluation/CablecarCharts.java` (new): all PNGs.
- `evaluation/CablecarReportWriter.java`, `CablecarEvaluator.java`, `FlesserLevelOfService.java`, `config/CablecarConfigGroup.java` (modified, small).
- `docs/analysis.md`, `docs/configuration.md` (modified).

All Java paths are under `src/main/java/org/matsim/contrib/cablecar/`, and the tests mirror them under `src/test/java/org/matsim/contrib/cablecar/`.

**Test fixtures.** The unit tests of the analyses use the grid scenario with `grid-cablecar.xml`:

```java
Scenario scenario = CreateCablecarGridExample.createScenario(
	CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
CablecarServiceIndex index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
```

The scenario has:

- line `L1` with route `AC` (stops A, B, C; facilities `cc_AC_A`, `cc_AC_B`, `cc_AC_C`; cabins `cc_AC_<k>`) and route `CA`;
- cabin capacity 10 and headway 12 s, so the nominal capacity is 3000 per hour;
- section `AB` with 1540 m and section `BC` with `Math.hypot(1400, 500)` m;
- a waiting area of 60 m² at `cc_AC_A` and 40 m² at `cc_CA_C`.

The bus line `feeder` runs cabin-like vehicles `bus_F_<k>`. Events go through `EventsUtils.createEventsManager()`, `addHandler`, `initProcessing` and `processEvent`, as in `CablecarEventsAnalysisTest`.

Tasks 6, 7, 9 and 10 build a specification in code, like `CablecarEvaluatorTest.spec`:

- line `L1` with cabin type `cabin10` (capacity 10):
  - route `AC` with headway 12 and stops A (boards, area 60), B (boards) and C (alights);
  - route `CA` with headway 12 and stops C (boards, area 40), B (boards) and A (alights);
- line `L2` with cabin type `cabin6` (capacity 6):
  - route `DE` with headway 10 and stops D (boards) and E (alights).

"Boards" means `boardingOpen = OptionalDouble.of(0)`. Call this the **two-line spec**.

---

### Task 1: Output gates, CSV helper and configured delimiter

**Model:** Haiku

**Files:**
- Create: `analysis/OutputGates.java`, `evaluation/Csv.java`
- Modify:
  - `evaluation/CablecarReportWriter.java`: `printer` and `number` move to `Csv`, and a delimiter parameter is added;
  - `analysis/CablecarAnalysisListener.java`: `writes()` is replaced;
  - `config/CablecarConfigGroup.java`: the comment of `writeAnalysisInterval` changes.
- Test: `analysis/OutputGatesTest.java`, `evaluation/CsvTest.java`

**Interfaces:**
- Produces:
  - `final class OutputGates` (package-private):
    - `static boolean isAnalysisIteration(int iteration, int firstIteration, boolean lastIteration, int writeAnalysisInterval)`;
    - `static boolean chartsActive(int iteration, boolean lastIteration, int createGraphsInterval)`, the same formula as `ControllerUtils.isIterationActive`.
  - `final class Csv` (package-private, in `evaluation`):
    - `static CSVPrinter printer(String file, String delimiter, String... header) throws IOException`, with record separator `\n` and opened through `IOUtils.getBufferedWriter`;
    - `static String number(double value)`;
    - `static String time(double seconds)`, which calls `Time.writeTime`.
  - `CablecarReportWriter`:
    - `writeStations(List<StationEvaluation>, String file, String delimiter)`;
    - `writeQueuePerMinute(List<StationEvaluation>, String file, String delimiter)`;
    - `openPassengers(String file, String delimiter)`.

- [ ] **Step 1: Write the failing tests**

```java
// OutputGatesTest
@Test void analysisIterationsAreFirstLastAndMultiples() {
	assertThat(OutputGates.isAnalysisIteration(0, 0, false, 3)).isTrue();
	assertThat(OutputGates.isAnalysisIteration(3, 0, false, 3)).isTrue();
	assertThat(OutputGates.isAnalysisIteration(4, 0, false, 3)).isFalse();
	assertThat(OutputGates.isAnalysisIteration(4, 0, true, 3)).isTrue();   // stopped early by a termination criterion
	assertThat(OutputGates.isAnalysisIteration(5, 5, false, 3)).isTrue();  // continued run
	assertThat(OutputGates.isAnalysisIteration(0, 0, true, 0)).isFalse();  // 0 switches the files off
}
@Test void chartsFollowCreateGraphsInterval() {
	assertThat(OutputGates.chartsActive(10, false, 10)).isTrue();
	assertThat(OutputGates.chartsActive(11, false, 10)).isFalse();
	assertThat(OutputGates.chartsActive(11, true, 10)).isTrue();
	assertThat(OutputGates.chartsActive(5, true, 0)).isFalse();
}
// CsvTest
@Test void numbersAndTimes() {
	assertThat(Csv.number(Double.NaN)).isEmpty();
	assertThat(Csv.number(3.0)).isEqualTo("3");
	assertThat(Csv.number(0.25)).isEqualTo("0.25");
	assertThat(Csv.time(21600)).isEqualTo("06:00:00");
}
@Test void reportWriterUsesTheGivenDelimiter() throws IOException {
	String file = utils.getOutputDirectory() + "minutes.csv";
	CablecarReportWriter.writeQueuePerMinute(List.of(), file, ",");
	assertThat(Files.readAllLines(Path.of(file)).getFirst()).isEqualTo(String.join(",", CablecarReportWriter.MINUTE_COLUMNS));
}
```

- [ ] **Step 2: Run them and see them fail**

Run: `./mvnw -o -q test -Dtest=OutputGatesTest+CsvTest`

Expected: compilation fails, because `OutputGates` and `Csv` do not exist.

- [ ] **Step 3: Implement**

1. Create `OutputGates` and `Csv`.
2. In `CablecarReportWriter`, use `Csv.printer` with the delimiter parameter and `Csv.number`. Delete its own `printer` and `number`.
3. In `CablecarAnalysisListener`:
   - set a field `writing` in `notifyIterationStarts` from `OutputGates.isAnalysisIteration(event.getIteration(), config.controller().getFirstIteration(), event.isLastIteration(), interval)`;
   - use `writing` in `notifyIterationEnds`;
   - pass `config.global().getDefaultDelimiter()` to the report writer.
4. Change the comment of `writeAnalysisInterval` to: "Write the per-iteration analysis files and charts in the first and last iteration and every n-th iteration. 0 switches them off. The over-iteration files (cablecar_stats.csv and others) are written in every iteration. Operation and events are not affected. Default: 1."

- [ ] **Step 4: Run all tests**

Run: `./mvnw -o verify`

Expected: BUILD SUCCESS, with `GridAnalysisTest.filesAreWrittenInFirstLastAndEveryNthIteration` still green.

- [ ] **Step 5: Commit** with the message `analysis: write in the last iteration by its event and use the configured delimiter`.

---

### Task 2: Operation analysis

**Model:** Sonnet

**Files:**
- Create: `analysis/CablecarOperationAnalysis.java`
- Test: `analysis/CablecarOperationAnalysisTest.java`

**Interfaces:**
- Consumes:
  - `CablecarServiceIndex`: `routes()`, `forVehicle`, `stopFor`, `isCablecarVehicle`;
  - `CablecarSpecification`: lines, sections, route headways;
  - the `Network` link lengths at `CablecarIds.link(routeId, k)`.
- Produces:

```java
public final class CablecarOperationAnalysis implements VehicleArrivesAtFacilityEventHandler,
		VehicleDepartsAtFacilityEventHandler, CablecarStopVisitClosedEventHandler {
	@Inject public CablecarOperationAnalysis(CablecarServiceIndex index, CablecarSpecification spec, Network network)
	public void startIteration(int iteration)
	public Result finish()
	public record Result(List<RouteOperation> routes, List<FacilityOperation> facilities, List<SectionHour> sectionHours) {}
	public record RouteOperation(String lineId, String routeId, int capacity, double nominalCapacityPerHour,
			int cabinRuns, double cabinKm, double cabinHours) {}
	public record FacilityOperation(String lineId, String routeId, String stationId, Id<TransitStopFacility> facilityId,
			int visits, Map<CloseReason, Integer> visitsByReason, int leftWithFreeSeatsWhileWaiting,
			double meanOccupancyAtDeparture) {}
	public record SectionHour(String lineId, String routeId, String sectionId, String fromStation, String toStation,
			int hour, int passengers, int cabinRuns, int seats, double capacity) {}
}
```

The rules follow spec §5:

- **Section k** runs from stop k to stop k+1. Its length is link `CablecarIds.link(routeId, k + 1)`. Its id is the spec section that joins the two stations in either direction.
- **Cabin-km:** a cabin's arrival at stop k+1 after its last departure at stop k adds the section's length in km.
- **Cabin runs:** cabins with at least one departure.
- **Cabin-hours:** the sum of (last arrival after the first departure − first departure) / 3600.
- **`visitsByReason`:** an `EnumMap` with every `CloseReason`, zeros included.
- **`leftWithFreeSeatsWhileWaiting`:** `stillWaiting > 0 && occupancy < capacity`, as v1.
- **`meanOccupancyAtDeparture`:** the mean `occupancy` over the facility's visits, only at facilities that board. It is NaN elsewhere and NaN without visits.
- **`SectionHour`:**
  - one per route, section and hour `floor(visitTime / 3600)` that has visits at the section's start stop;
  - `passengers` = Σ occupancy, `cabinRuns` = visits, `seats` = visits × capacity, `capacity` = `3600 / headway × capacity`.
- **Order:** routes as `index.routes()`; facilities by route, then stop index; section hours by route, section, hour.

- [ ] **Step 1: Write the failing test**

Cabin `cc_AC_0`:

| Time | Event |
|---|---|
| 21600 | arrives at A |
| 21624 | visit closed at A (boarded 4, alighted 0, occupancy 4, stillWaiting 2, `HEAD_DID_NOT_FIT`) |
| 21628 | departs from A |
| 21868 | arrives at B |
| 21904 | visit closed at B (boarded 3, alighted 1, occupancy 6, stillWaiting 0, `QUEUE_EMPTY`) |
| 21908 | departs from B |
| 22148 | arrives at C |
| 22160 | visit closed at C (boarded 0, alighted 6, occupancy 0, stillWaiting 0, `TERMINUS`) |

Cabin `cc_AC_1`:

| Time | Event |
|---|---|
| 21612 | arrives at A |
| 21636 | visit closed at A (boarded 10, alighted 0, occupancy 10, stillWaiting 5, `FULL`) |
| 21640 | departs from A |

The run ends there.

```java
@Test void operationOfOneHour() {
	Result r = run(/* the events above */);
	RouteOperation ac = r.routes().get(0);
	assertThat(ac.routeId()).isEqualTo("AC");
	assertThat(ac.cabinRuns()).isEqualTo(2);
	assertThat(ac.cabinKm()).isCloseTo((1540 + Math.hypot(1400, 500)) / 1000, within(1e-9));
	assertThat(ac.cabinHours()).isCloseTo((22148 - 21628) / 3600.0, within(1e-9));
	assertThat(ac.nominalCapacityPerHour()).isEqualTo(3000.0);
	assertThat(r.routes().get(1).cabinRuns()).isZero();                 // CA
	FacilityOperation a = facility(r, "cc_AC_A");
	assertThat(a.visits()).isEqualTo(2);
	assertThat(a.visitsByReason()).containsEntry(CloseReason.HEAD_DID_NOT_FIT, 1).containsEntry(CloseReason.FULL, 1)
		.containsEntry(CloseReason.QUEUE_EMPTY, 0).hasSize(CloseReason.values().length);
	assertThat(a.leftWithFreeSeatsWhileWaiting()).isEqualTo(1);
	assertThat(a.meanOccupancyAtDeparture()).isEqualTo(7.0);
	assertThat(facility(r, "cc_AC_B").meanOccupancyAtDeparture()).isEqualTo(6.0);
	assertThat(facility(r, "cc_AC_C").meanOccupancyAtDeparture()).isNaN();   // C only alights
	assertThat(r.sectionHours()).containsExactly(
		new SectionHour("L1", "AC", "AB", "A", "B", 6, 14, 2, 20, 3000.0),
		new SectionHour("L1", "AC", "BC", "B", "C", 6, 6, 1, 10, 3000.0));
}
@Test void startIterationClearsEverything() { /* same events, then startIteration(1) and finish(): all counts zero, sectionHours empty */ }
```

- [ ] **Step 2: Run it and see it fail**

Run: `./mvnw -o -q test -Dtest=CablecarOperationAnalysisTest`

Expected: compilation fails.

- [ ] **Step 3: Implement `CablecarOperationAnalysis`** following the rules above.

- [ ] **Step 4: Run it and see it pass**

Run: `./mvnw -o -q test -Dtest=CablecarOperationAnalysisTest`

Expected: PASS.

- [ ] **Step 5: Commit** with the message `analysis: add the operation analysis`.

---

### Task 3: Ride analysis: rides, transfers, OD and pt trips

**Model:** Opus

**Files:**
- Create: `analysis/CablecarRideAnalysis.java`
- Test: `analysis/CablecarRideAnalysisTest.java`

**Interfaces:**
- Consumes:
  - `CablecarServiceIndex`;
  - `Scenario`, for the network link lengths and the schedule's departure-to-vehicle mapping, which is the fallback for the vehicle's line.
- Produces:

```java
public final class CablecarRideAnalysis implements TransitDriverStartsEventHandler, AgentWaitingForPtEventHandler,
		PersonDepartureEventHandler, PersonEntersVehicleEventHandler, PersonLeavesVehicleEventHandler,
		VehicleArrivesAtFacilityEventHandler, ActivityEndEventHandler, ActivityStartEventHandler {
	public static final int BIN_SECONDS = 900;
	public static final String UNKNOWN = "unknown";
	@Inject public CablecarRideAnalysis(CablecarServiceIndex index, Scenario scenario)
	public void startIteration(int iteration)
	public Result finish()
	public record Result(int ptTrips, List<LineRides> lines, List<FacilityRides> facilities, List<OdRides> od) {}
	public record LineRides(String lineId, int rides, double passengerKm, int ridesWithTransfer, int cablecarTrips,
			Map<String, Integer> tripsByModeBefore) {}
	public record FacilityRides(String lineId, String routeId, String stationId, Id<TransitStopFacility> facilityId,
			int boardings, int alightings, int boardingsWithTransitAccess, int alightingsWithTransitEgress,
			Map<String, Integer> accessByCategory, Map<String, Integer> egressByCategory,
			SortedMap<Integer, Integer> boardingsPerBin, SortedMap<Integer, Integer> alightingsPerBin) {}
	public record OdRides(String lineId, String routeId, String fromStation, String toStation, int rides, double passengerKm) {}
}
```

The rules follow spec §5. These choices are fixed for the builder:

- **Drivers** are the `driverId`s of `TransitDriverStartsEvent`. Their events are ignored.
- **A vehicle's transit line** comes from its latest driver event, or else from the schedule.
- **A trip** opens at a non-stage `ActivityEndEvent` and closes at the next non-stage `ActivityStartEvent`. Its index is the count of the person's non-stage activity ends in this iteration. Events of persons without an open trip are ignored. This also drops drivers who have no activities.
- **A leg** is added to the open trip by every `PersonDepartureEvent`, with its leg mode and routing mode.
- **A transit ride:** a `PersonEntersVehicleEvent` into a vehicle with a known line marks the trip's current leg as transit on that line id.
- **A cable car ride:** a `PersonEntersVehicleEvent` into a cable car cabin by a person whose latest `AgentWaitingForPtEvent` was at a cable car facility. The boarding facility is that waiting facility. The ride counts in boarding bin `floor(time / 900)`.
- **Alighting:** the `PersonLeavesVehicleEvent` from that cabin. The alighting facility is the cabin's latest `VehicleArrivesAtFacilityEvent`. It counts in the alighting bin.
- **When the trip closes** (and in `finish` for open trips), each ride gets its access and egress category (§5):
  - an open trip gives every ride the egress `unknown`;
  - a ride with no leg before it gets the access `unknown`.
- **Counts** go to the ride's line and facilities: `ridesWithTransfer`, `boardingsWithTransitAccess`, `alightingsWithTransitEgress`, the category maps, OD and passenger-km.
  - Passenger-km is the sum of the link lengths of stops boarding+1 … alighting, in km. It is 0 for a ride without an alighting facility, whose OD `toStation` is `unknown`.
  - A trip with a transit ride counts once in `ptTrips`.
  - A trip counts once in `cablecarTrips` for every line it rode.
- **Mode before:** `tripsByModeBefore` is an empty map in this task. Task 4 fills it.
- **Order:**
  - lines as their first appearance in `index.routes()`;
  - facilities as in the index, every facility included, with zeros;
  - OD by route, then boarding stop index, then alighting stop index, with `unknown` last;
  - the category maps are `TreeMap`s.

- [ ] **Step 1: Write the failing test**

The test feeds these events, in this order. A "departure m/r" is a `PersonDepartureEvent` with leg mode m and routing mode r.

| Time | Events |
|---|---|
| 0 | Driver events: `pt_bus_F_0` with `bus_F_0` on line `feeder`; `pt_cc_AC_0` with `cc_AC_0` on line `cc_L1`. |
| 21000 | x1, x2, x3, x5 and x6 end `h` and depart walk/pt. x4 ends `h`, departs car/car and enters `x4_car`. |
| 21100 | x1 and x3 depart pt/pt and enter `bus_F_0`. |
| 21300 | x1 and x3 leave `bus_F_0` and depart walk/pt. |
| 21400 | x1, x2, x5 and x6 depart pt/pt and wait at `cc_AC_A`. |
| 21500 | x3 starts `w`. x4 leaves `x4_car` and starts `w`. |
| 21600 | `cc_AC_0` arrives at A. |
| 21610 | The driver `pt_cc_AC_0` enters `cc_AC_0`. |
| 21611 | x1, x2, x5 and x6 enter `cc_AC_0`. |
| 21868 | `cc_AC_0` arrives at B. |
| 21870 | x2 and x6 leave `cc_AC_0`. |
| 21871 | x2 departs walk/pt. |
| 21990 | x2 starts `w`. |
| 22148 | `cc_AC_0` arrives at C. |
| 22150 | x1 leaves `cc_AC_0` and departs walk/pt. |
| 22300 | x1 starts `w`. |

At `finish()`, x5 is still on board, and x6 has alighted at B without a later leg.

```java
@Test void ridesTransfersAndOd() {
	Result r = run(/* events above */);
	double ac = (1540 + Math.hypot(1400, 500)) / 1000;
	assertThat(r.ptTrips()).isEqualTo(5);                              // x1, x2, x3, x5, x6; not x4
	LineRides l1 = r.lines().getFirst();
	assertThat(l1.rides()).isEqualTo(4);                               // the driver does not ride
	assertThat(l1.ridesWithTransfer()).isEqualTo(1);                   // x1 from the feeder
	assertThat(l1.cablecarTrips()).isEqualTo(4);
	assertThat(l1.passengerKm()).isCloseTo(ac + 2 * 1.540, within(1e-9));  // x1 A–C, x2 and x6 A–B, x5 none
	FacilityRides a = facility(r, "cc_AC_A");
	assertThat(a.boardings()).isEqualTo(4);
	assertThat(a.boardingsWithTransitAccess()).isEqualTo(1);
	assertThat(a.accessByCategory()).containsExactly(entry("feeder", 1), entry("walk", 3));
	assertThat(a.boardingsPerBin()).containsExactly(entry(24, 4));
	FacilityRides b = facility(r, "cc_AC_B");
	assertThat(b.alightings()).isEqualTo(2);
	assertThat(b.egressByCategory()).containsExactly(entry("unknown", 1), entry("walk", 1)); // x6 open, x2 walks
	assertThat(b.alightingsPerBin()).containsExactly(entry(24, 2));
	assertThat(facility(r, "cc_AC_C").egressByCategory()).containsExactly(entry("walk", 1));
	assertThat(r.od()).extracting(OdRides::fromStation, OdRides::toStation, OdRides::rides).containsExactly(
		tuple("A", "B", 2), tuple("A", "C", 1), tuple("A", "unknown", 1));
	assertThat(r.od().get(1).passengerKm()).isCloseTo(ac, within(1e-9));
	assertThat(r.od().get(2).passengerKm()).isZero();
}
@Test void startIterationClearsTheIteration() { /* same events, startIteration(1), finish(): ptTrips 0, all counts 0 */ }
```

- [ ] **Step 2: Run it and see it fail**

Run: `./mvnw -o -q test -Dtest=CablecarRideAnalysisTest`

Expected: compilation fails.

- [ ] **Step 3: Implement `CablecarRideAnalysis`** following the rules above.

- [ ] **Step 4: Run it and see it pass**

Run: `./mvnw -o -q test -Dtest=CablecarRideAnalysisTest`

Expected: PASS.

- [ ] **Step 5: Commit** with the message `analysis: add the ride analysis with transfers and OD`.

---

### Task 4: Mode before (mode shift against the first iteration)

**Model:** Sonnet

**Files:**
- Modify: `analysis/CablecarRideAnalysis.java`
- Test: `analysis/CablecarRideAnalysisTest.java` (add tests)

**Interfaces:**
- Consumes: Task 3's trip and leg records.
- Produces:
  - `public static final String CABLECAR = "cablecar"` and `public static final String PT = "pt"` in `CablecarRideAnalysis`;
  - `LineRides.tripsByModeBefore()`, filled as a `TreeMap`.

The rules follow spec §5, "Mode of a trip" (four steps) and "Mode before":

- Walk legs are leg modes `walk` and `non_network_walk`.
- The baseline is built in the first iteration `startIteration` is called with. It holds one mode per person and trip index and is never cleared afterwards.
- In that first iteration every cable car trip counts as `cablecar`.

- [ ] **Step 1: Write the failing test**

Helpers emit complete trips:

- `carTrip`: depart car/car, enter and leave `<person>_car`.
- `walkTrip`: one departure walk/pt.
- `busTrip`: walk/pt, then pt/pt with a ride on `bus_F_0`, then walk/pt.
- `cablecarTrip`: walk/pt, then pt/pt, waiting at `cc_AC_A` and a ride on `cc_AC_0` to B, then walk/pt.

Both iterations start with the driver events of Task 3 and an arrival of `cc_AC_0` at A and at B, at the right times.

- **Iteration 5:**
  - c1: car trip, then a second car trip;
  - w1: walk trip;
  - b1: bus trip;
  - k1: cable car trip.
- **Iteration 6:**
  - c1: cable car trip, then a car trip;
  - w1, b1 and k1: cable car trips;
  - n1, a person new in this iteration: cable car trip.

```java
@Test void modeBeforeIsTheSameTripInTheFirstIteration() {
	analysis.startIteration(5);
	process(/* iteration 5 */);
	assertThat(analysis.finish().lines().getFirst().tripsByModeBefore()).containsExactly(entry("cablecar", 1));
	analysis.startIteration(6);
	process(/* iteration 6 */);
	LineRides l1 = analysis.finish().lines().getFirst();
	assertThat(l1.rides()).isEqualTo(5);
	assertThat(l1.tripsByModeBefore()).containsExactly(entry("cablecar", 1), entry("car", 1), entry("pt", 1),
		entry("unknown", 1), entry("walk", 1));      // k1, c1, b1, n1, w1 (walk-only although routed as pt)
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `./mvnw -o -q test -Dtest=CablecarRideAnalysisTest`

Expected: FAIL, because `tripsByModeBefore` is empty.

- [ ] **Step 3: Implement the trip mode and the baseline** in `CablecarRideAnalysis`.

- [ ] **Step 4: Run it and see it pass**

Run: `./mvnw -o -q test -Dtest=CablecarRideAnalysisTest`

Expected: PASS, Task 3's test included.

- [ ] **Step 5: Commit** with the message `analysis: count the mode of each cable car trip in the first iteration`.

---

### Task 5: Waits per 15 minutes

**Model:** Haiku

**Files:**
- Create: `evaluation/WaitBins.java`
- Modify: `evaluation/CablecarEvaluator.java`: `percentile(List<Double> sorted, int percent)` and `mean(List<Double>)` become package-private static, so all KPIs share the nearest-rank rule.
- Test: `evaluation/WaitBinsTest.java`

**Interfaces:**
- Consumes: `CablecarEventsAnalysis.PassengerRow` and `PassengerRowSink`; `CablecarSpecification`, to map a route to its line.
- Produces:

```java
public final class WaitBins implements CablecarEventsAnalysis.PassengerRowSink {
	public static final int BIN_SECONDS = 900;
	public WaitBins(CablecarSpecification spec)
	@Override public void accept(PassengerRow row)
	/** Non-empty bins, by line and route in spec order, station in route stop order, then bin. */
	public List<WaitBin> bins()
	public record WaitBin(String lineId, String routeId, String stationId, String stopFacility, int bin,
			int queueEntries, int boarded, double waitMean, double waitP95, double waitMax, int waitsAtLeast20Min) {}
}
```

How a row counts:

- Every row counts in `queueEntries` of bin `floor(queueEntry / 900)`.
- Only `BOARDED` rows count in `boarded` and in the wait statistics.
- `waitsAtLeast20Min` counts waits of at least `FlesserLevelOfService.ACCEPTABLE_WAIT_SECONDS`.

- [ ] **Step 1: Write the failing test.** The rows are at facility `cc_AC_A` of the grid spec, which can be read with `CablecarReader` from `src/test/resources/cablecar/grid-cablecar.xml`, or taken from the grid scenario:

| queueEntry | wait | state |
|---|---|---|
| 21600 | 60 | `BOARDED` |
| 22499 | 1300 | `BOARDED` |
| 22500 | 30 | `BOARDED` |
| 21700 | 500 | `WAITING_AT_END` |

```java
@Test void binsByQueueEntry() {
	assertThat(bins.bins()).containsExactly(
		new WaitBin("L1", "AC", "A", "cc_AC_A", 24, 3, 2, 680.0, 1300.0, 1300.0, 1),
		new WaitBin("L1", "AC", "A", "cc_AC_A", 25, 1, 1, 30.0, 30.0, 30.0, 0));
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `./mvnw -o -q test -Dtest=WaitBinsTest`

Expected: compilation fails.

- [ ] **Step 3: Implement `WaitBins`.** Make `percentile` and `mean` of `CablecarEvaluator` package-private.

- [ ] **Step 4: Run it and see it pass**

Run: `./mvnw -o -q test -Dtest=WaitBinsTest+CablecarEvaluatorTest`

Expected: PASS.

- [ ] **Step 5: Commit** with the message `evaluation: bin the waits by quarter hour of queue entry`.

---

### Task 6: KPIs of an iteration

**Model:** Sonnet

**Files:**
- Create: `evaluation/CablecarKpis.java`
- Test: `evaluation/CablecarKpisTest.java`

**Interfaces:**
- Consumes:
  - `CablecarEvaluator.StationEvaluation`, `percentile` and `mean`;
  - `CablecarRideAnalysis.Result`;
  - `CablecarOperationAnalysis.Result`;
  - `CablecarSpecification`, for the lines, routes and capacities.
- Produces:

```java
public final class CablecarKpis {
	/** cablecar, pt, car, walk, then other modes alphabetically, unknown last. */
	public static final Comparator<String> MODE_ORDER;
	public static IterationKpis compute(int iteration, CablecarSpecification spec, List<StationEvaluation> evaluations,
			CablecarRideAnalysis.Result rides, CablecarOperationAnalysis.Result operation)
	public record IterationKpis(int iteration, List<LineStats> lines, List<StationStats> stations) {}
	public record LineStats(int iteration, String lineId, int rides, double passengerKm, double transferShare,
			double ptTripShare, double waitMean, double waitMedian, double waitP95, double waitMax, double[] losShares,
			int waitsAtLeast20Min, int maxQueue, Optional<Grade> worstAreaLos, int cabinRuns, double cabinKm,
			double cabinHours, double seatKm, double loadFactor, double peakSectionLoad, String peakRoute,
			String peakSection, OptionalInt peakHour, int cabinsLeftWithFreeSeatsWhileWaiting, int censored,
			Map<String, Integer> tripsByModeBefore) {}
	public record StationStats(int iteration, String lineId, String routeId, String stationId,
			Id<TransitStopFacility> facilityId, int boardings, int alightings, double transferShare, double waitMean,
			double waitMedian, double waitP95, double waitMax, double[] losShares, int maxQueue, Optional<Grade> areaLos,
			int censored) {}
}
```

There is one `LineStats` per spec line, in spec order, and one `StationStats` per evaluation, in evaluation order. The definitions are in spec §5. These sources are fixed:

- `rides` = Σ v1 `boardings` of the line's facilities.
- `transferShare` = `ridesWithTransfer / LineRides.rides`.
- `ptTripShare` = `cablecarTrips / ptTrips`.
- The pooled waits come from `StationMeasures.waits()`, and the LOS shares from Σ `entriesByGrade` over all minutes.
- `waitsAtLeast20Min` = Σ `StationEvaluation.waitsAtLeast20Min()`.
- `maxQueue` = max `maxWaiting`.
- `worstAreaLos` = the highest `areaGrade` ordinal.
- `seatKm` = Σ `cabinKm` × `capacity` of the line's routes.
- Peak: the highest `passengers / capacity` of the line's `SectionHour`s. Ties go to the earliest hour, then to the first in list order.
- `censored` = Σ `censoredMinimumWaits().size()`.
- The station `transferShare` = `(boardingsWithTransitAccess + alightingsWithTransitEgress) / (boardings + alightings)` of the facility's `FacilityRides`. It uses zeros if the facility is missing.
- Every ratio with a zero denominator is NaN.

- [ ] **Step 1: Write the failing test** with the two-line spec. Measures are built as in `CablecarEvaluatorTest.measures`, but with boardings, cabins left and censored waits as arguments:

| Facility | Boardings | Alightings | Waits | maxWaiting | Cabins left | Censored | Minute | entriesByGrade | waitsAtLeast20Min |
|---|---|---|---|---|---|---|---|---|---|
| A/AC | 3 | 0 | [10, 20, 300] | 5 | 2 | [7.0] | 360 | [2,1,0,0,0,0] | 0 |
| B/AC | 1 | 1 | [1300] | 1 | 0 | none | 400 | [0,0,0,0,1,0] | 1 |
| C/CA | 2 | 0 | [5, 5] | 200 | 0 | none | 420 | [2,0,0,0,0,0] | 0 |

The ride result has `ptTrips` 20 and:

- `LineRides("L1", 6, 9.0, 3, 5, {car=2, cablecar=3})`;
- `LineRides("L2", 0, 0, 0, 0, {})`;
- `FacilityRides` with (boardings, alightings, withTransitAccess, withTransitEgress) of A/AC (3, 0, 2, 0), B/AC (1, 1, 0, 1) and C/CA (2, 0, 0, 0).

The operation result has:

- routes `("L1","AC",10,3000,100,300.0,13.9)`, `("L1","CA",10,3000,100,300.0,13.9)` and `("L2","DE",6,2160,0,0,0)`;
- section hours with (route, section, hour, passengers) AC/AB/7/900, AC/BC/7/1500, CA/BC/8/1500 and CA/AB/6/300. Each has capacity 3000.

```java
@Test void lineAndStationKpis() {
	LineStats l1 = kpis.lines().get(0);
	assertThat(l1.rides()).isEqualTo(6);
	assertThat(l1.transferShare()).isEqualTo(0.5);
	assertThat(l1.ptTripShare()).isEqualTo(0.25);
	assertThat(l1.waitMean()).isCloseTo(1640 / 6.0, within(1e-9));
	assertThat(l1.waitMedian()).isEqualTo(10.0);
	assertThat(l1.waitP95()).isEqualTo(1300.0);
	assertThat(l1.losShares()).containsExactly(4 / 6.0, 1 / 6.0, 0, 0, 1 / 6.0, 0);
	assertThat(l1.waitsAtLeast20Min()).isEqualTo(1);
	assertThat(l1.maxQueue()).isEqualTo(200);
	assertThat(l1.worstAreaLos()).hasValue(Grade.E);                       // 40 m² / 200 persons
	assertThat(l1.seatKm()).isEqualTo(6000.0);
	assertThat(l1.loadFactor()).isCloseTo(0.0015, within(1e-12));
	assertThat(l1.peakSectionLoad()).isEqualTo(0.5);
	assertThat(l1.peakRoute()).isEqualTo("AC");
	assertThat(l1.peakSection()).isEqualTo("BC");
	assertThat(l1.peakHour()).hasValue(7);                                 // tie with CA at 8
	assertThat(l1.censored()).isEqualTo(1);
	assertThat(l1.cabinsLeftWithFreeSeatsWhileWaiting()).isEqualTo(2);
	LineStats l2 = kpis.lines().get(1);                                    // nobody rides L2
	assertThat(l2.rides()).isZero();
	assertThat(l2.transferShare()).isNaN();
	assertThat(l2.ptTripShare()).isZero();
	assertThat(l2.waitMean()).isNaN();
	assertThat(l2.losShares()).containsOnly(Double.NaN);
	assertThat(l2.loadFactor()).isNaN();
	assertThat(l2.peakSectionLoad()).isNaN();
	assertThat(l2.peakHour()).isEmpty();
	assertThat(l2.worstAreaLos()).isEmpty();
	assertThat(kpis.stations()).extracting(StationStats::stationId, StationStats::transferShare)
		.containsExactly(tuple("A", 2 / 3.0), tuple("B", 0.5), tuple("C", 0.0));
	assertThat(kpis.stations().get(0).waitMedian()).isEqualTo(20.0);
	assertThat(kpis.stations().get(2).areaLos()).hasValue(Grade.E);
}
@Test void modeOrder() {
	assertThat(Stream.of("walk", "unknown", "bike", "car", "pt", "cablecar").sorted(CablecarKpis.MODE_ORDER))
		.containsExactly("cablecar", "pt", "car", "walk", "bike", "unknown");
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `./mvnw -o -q test -Dtest=CablecarKpisTest`

Expected: compilation fails.

- [ ] **Step 3: Implement `CablecarKpis.compute` and `MODE_ORDER`.**

- [ ] **Step 4: Run it and see it pass**

Run: `./mvnw -o -q test -Dtest=CablecarKpisTest`

Expected: PASS.

- [ ] **Step 5: Commit** with the message `evaluation: compute the KPIs of an iteration per line and facility`.

---

### Task 7: Over-iteration CSVs

**Model:** Haiku

**Files:**
- Create: `evaluation/CablecarStatsWriter.java`
- Test: `evaluation/CablecarStatsWriterTest.java`

**Interfaces:**
- Consumes: `CablecarKpis.IterationKpis`, `LineStats`, `StationStats` and `MODE_ORDER`; `Csv`.
- Produces:

```java
public final class CablecarStatsWriter {
	public static final String STATS_FILE = "cablecar_stats.csv";
	public static final String STATION_STATS_FILE = "cablecar_station_stats.csv";
	public static final String MODE_SHIFT_FILE = "cablecar_mode_shift.csv";
	public CablecarStatsWriter(String delimiter)
	public void add(IterationKpis kpis)
	public List<IterationKpis> history()
	/** Rewrites the three files from the whole history. */
	public void write(String statsFile, String stationStatsFile, String modeShiftFile)
}
```

The columns and their order are spec §6.1:

- **`STATS_FILE`:**
  - `iteration, line, rides, passengerKm, transferShare, ptTripShare`;
  - `waitMean, waitMedian, waitP95, waitMax, losA, losB, losC, losD, losE, losF, waitsAtLeast20Min, maxQueue, worstAreaLos`;
  - `cabinRuns, cabinKm, cabinHours, seatKm, loadFactor`;
  - `peakSectionLoad, peakRoute, peakSection, peakHour`;
  - `cabinsLeftWithFreeSeatsWhileWaiting, censored`.

  `peakHour` is `Csv.time(hour × 3600)`, empty if absent, and the empty `Optional`s are empty cells.
- **`STATION_STATS_FILE`:**
  - `iteration, line, route, station, stopFacility, boardings, alightings, transferShare`;
  - `waitMean, waitMedian, waitP95, waitMax, losA … losF`;
  - `maxQueue, areaLos, censored`.
- **`MODE_SHIFT_FILE`:** `iteration, line, modeBefore, cablecarTrips`. For each iteration and line it has one row for every mode that occurs anywhere in that line's history, zeros included, in `MODE_ORDER`.

- [ ] **Step 1: Write the failing test.** Iteration 0 has `L1` `LineStats` with:

- rides 6, transferShare 0.5, waitMean `1640/6.0`, losShares `[4/6,1/6,0,0,1/6,0]`;
- worstAreaLos E, peakHour 7;
- `tripsByModeBefore {cablecar=3}`;
- any fixed values in the other fields;
- two `StationStats` with any fixed values.

It also has one `L2` `LineStats` whose shares are NaN. Iteration 1 is a copy with iteration 1 and `{cablecar=2, car=1}`. The delimiter is `,`.

```java
@Test void historyIsRewrittenWithEveryIteration() throws IOException {
	writer.add(it0); writer.write(stats, stations, shift);
	writer.add(it1); writer.write(stats, stations, shift);
	List<CSVRecord> rows = parse(stats, ",");                 // commons-csv with the header
	assertThat(rows).hasSize(4);                              // 2 iterations × 2 lines
	CSVRecord r = rows.getFirst();
	assertThat(r.get("line")).isEqualTo("L1");
	assertThat(r.get("transferShare")).isEqualTo("0.5");
	assertThat(r.get("waitMean")).isEqualTo(Double.toString(1640 / 6.0));
	assertThat(r.get("worstAreaLos")).isEqualTo("E");
	assertThat(r.get("peakHour")).isEqualTo("07:00:00");
	assertThat(rows.get(1).get("transferShare")).isEmpty();   // L2: NaN
	assertThat(firstLine(stats)).isEqualTo(String.join(",", "iteration", "line", "rides", "passengerKm",
		"transferShare", "ptTripShare", "waitMean", "waitMedian", "waitP95", "waitMax", "losA", "losB", "losC",
		"losD", "losE", "losF", "waitsAtLeast20Min", "maxQueue", "worstAreaLos", "cabinRuns", "cabinKm",
		"cabinHours", "seatKm", "loadFactor", "peakSectionLoad", "peakRoute", "peakSection", "peakHour",
		"cabinsLeftWithFreeSeatsWhileWaiting", "censored"));
	assertThat(parse(shift, ",")).filteredOn(x -> x.get("line").equals("L1"))
		.extracting(x -> x.get("iteration"), x -> x.get("modeBefore"), x -> x.get("cablecarTrips"))
		.containsExactly(tuple("0", "cablecar", "3"), tuple("0", "car", "0"), tuple("1", "cablecar", "2"), tuple("1", "car", "1"));
	assertThat(parse(stations, ",")).hasSize(2 * it0.stations().size());
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `./mvnw -o -q test -Dtest=CablecarStatsWriterTest`

Expected: compilation fails.

- [ ] **Step 3: Implement `CablecarStatsWriter`.**

- [ ] **Step 4: Run it and see it pass**

Run: `./mvnw -o -q test -Dtest=CablecarStatsWriterTest`

Expected: PASS.

- [ ] **Step 5: Commit** with the message `evaluation: write the over-iteration KPI files`.

---

### Task 8: Per-iteration CSVs

**Model:** Haiku

**Files:**
- Create: `evaluation/CablecarDayWriter.java`
- Test: `evaluation/CablecarDayWriterTest.java`

**Interfaces:**
- Consumes:
  - `CablecarRideAnalysis.Result` (Task 3);
  - `CablecarOperationAnalysis.Result` (Task 2);
  - `WaitBins.WaitBin` (Task 5);
  - `Csv`.
- Produces:

```java
public final class CablecarDayWriter {
	public static final String BOARDINGS_FILE = "cablecar_boardings.csv";
	public static final String WAITS_FILE = "cablecar_waits.csv";
	public static final String SECTION_LOADS_FILE = "cablecar_section_loads.csv";
	public static final String TRANSFERS_FILE = "cablecar_transfers.csv";
	public static final String OD_FILE = "cablecar_od.csv";
	public static final String OPERATION_FILE = "cablecar_operation.csv";
	public static void writeBoardings(CablecarRideAnalysis.Result rides, String file, String delimiter)
	public static void writeWaits(List<WaitBin> bins, String file, String delimiter)
	public static void writeSectionLoads(CablecarOperationAnalysis.Result operation, String file, String delimiter)
	public static void writeTransfers(CablecarRideAnalysis.Result rides, String file, String delimiter)
	public static void writeOd(CablecarRideAnalysis.Result rides, String file, String delimiter)
	public static void writeOperation(CablecarOperationAnalysis.Result operation, String file, String delimiter)
}
```

The columns are spec §6.2. These rules are fixed:

- The boardings and waits rows run without gaps from the line's first to its last non-empty bin. A gap gets zero counts and empty waits.
- The section loads run without gaps from the line's first to its last hour, per route and section. A gap gets zeros, the route's capacity and `loadRatio` 0.
- `time` is `Csv.time(bin × 900)` or `Csv.time(hour × 3600)`.
- `cablecar_transfers.csv`:
  - has rows only for categories with rides;
  - is ordered by facility, then `access` before `egress`, then category.
- `cablecar_operation.csv` has the columns `visits, full, headDidNotFit, sharingLimit, queueEmpty, terminus`, in `CloseReason` order.

- [ ] **Step 1: Write the failing test** with hand-built results. Facility `cc_AC_A` (line L1, route AC, station A) has:

- boardings in bins {24=3, 26=1};
- access `{feeder=1, walk=3}`;
- one OD row `("L1","AC","A","B",2,3.08)`.

The two waits bins are 24 and 26. There are two section hours of AC/AB: hour 6 with 900 passengers and hour 8 with 300, each with capacity 3000.

```java
@Test void binsHaveNoGaps() throws IOException {
	CablecarDayWriter.writeBoardings(rides, boardings, ";");
	assertThat(parse(boardings, ";")).filteredOn(r -> r.get("stopFacility").equals("cc_AC_A"))
		.extracting(r -> r.get("time"), r -> r.get("boardings"))
		.containsExactly(tuple("06:00:00", "3"), tuple("06:15:00", "0"), tuple("06:30:00", "1"));
	CablecarDayWriter.writeWaits(waitBins, waits, ";");
	assertThat(parse(waits, ";").get(1).get("waitMean")).isEmpty();          // 06:15 has nobody
	CablecarDayWriter.writeSectionLoads(operation, loads, ";");
	assertThat(parse(loads, ";")).extracting(r -> r.get("time"), r -> r.get("passengers"), r -> r.get("capacity"))
		.containsExactly(tuple("06:00:00", "900", "3000"), tuple("07:00:00", "0", "3000"), tuple("08:00:00", "300", "3000"));
}
@Test void transfersOdAndOperation() throws IOException {
	CablecarDayWriter.writeTransfers(rides, transfers, ";");
	assertThat(parse(transfers, ";")).extracting(r -> r.get("side"), r -> r.get("category"), r -> r.get("rides"))
		.startsWith(tuple("access", "feeder", "1"), tuple("access", "walk", "3"));
	CablecarDayWriter.writeOd(rides, od, ";");
	assertThat(parse(od, ";").getFirst().get("passengerKm")).isEqualTo("3.08");
	CablecarDayWriter.writeOperation(operation, ops, ";");
	assertThat(firstLine(ops)).isEqualTo("line;route;station;stopFacility;visits;full;headDidNotFit;sharingLimit;"
		+ "queueEmpty;terminus;leftWithFreeSeatsWhileWaiting;meanOccupancyAtDeparture");
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `./mvnw -o -q test -Dtest=CablecarDayWriterTest`

Expected: compilation fails.

- [ ] **Step 3: Implement `CablecarDayWriter`.**

- [ ] **Step 4: Run it and see it pass**

Run: `./mvnw -o -q test -Dtest=CablecarDayWriterTest`

Expected: PASS.

- [ ] **Step 5: Commit** with the message `evaluation: write the per-iteration KPI files`.

---

### Task 9: Over-iteration charts and the chart style

**Model:** Sonnet

**Files:**
- Create: `evaluation/ChartStyle.java`, `evaluation/CablecarCharts.java`
- Modify: `evaluation/FlesserLevelOfService.java`: add `public static int personsAtAreaLimit(double squareMeters)`, that is ⌊area / 0.30⌋ with a 1e-9 guard against rounding.
- Test: `evaluation/CablecarChartsTest.java`, plus a test of `personsAtAreaLimit` in `evaluation/FlesserLevelOfServiceTest.java`

**Interfaces:**
- Consumes: `IterationKpis` and `LineStats` (Task 6), `MODE_ORDER`, `CablecarSpecification`.
- Produces:

```java
final class ChartStyle {   // package-private
	static void english(JFreeChart chart)                  // English tick units on every NumberAxis
	static void marker(XYPlot plot, double y, String label) // dashed dark gray ValueMarker, label top right
	static void losColors(CategoryPlot plot)               // series 0..5 = LOS A..F colors
	static void save(ChartUtil chart, String file, int width, int height) // english, logo, saveAsPng; RuntimeException -> LOG.warn
}
public final class CablecarCharts {
	public static void writeStatsCharts(List<IterationKpis> history, CablecarSpecification spec,
			Function<String, String> outputFile)
	// private, reused by Task 10:
	private static void losMarkers(XYPlot plot)    // the five LOS markers of the waits chart, in minutes
	private static void areaMarker(XYPlot plot, CablecarSpecification spec, String lineId) // the queue marker below
}
```

Per line `<l>`, all 800 × 600, the charts are these. Their content is spec §6.1, charts 3 to 9:

| File | Type | Title | Axes | Series and markers |
|---|---|---|---|---|
| `cablecar_stats_rides_<l>.png` | XY | "Cable car <l>: rides per day" | "iteration" / "rides" | `rides` |
| `cablecar_stats_waits_<l>.png` | XY | "Cable car <l>: waiting time" | "iteration" / "waiting time [min]" | "mean", "95th percentile", "maximum"; markers 5, 10, 15, 20 and 30 labelled "LOS B from 5 min" … "LOS F from 30 min" |
| `cablecar_stats_los_<l>.png` | stacked bar | "Cable car <l>: waiting time LOS (Flesser et al. 2024)" | "iteration" / "share [%]" | categories are the iterations, series "LOS A" … "LOS F" in %, NaN as 0 |
| `cablecar_stats_queue_<l>.png` | XY | "Cable car <l>: longest queue" | "iteration" / "persons" | "longest queue at any station"; a marker at `personsAtAreaLimit` of the line's smallest stop area, labelled "<n> waiting on <a> m²: LOS D/E limit", only if a stop has an area |
| `cablecar_stats_transfers_<l>.png` | XY | "Cable car <l>: transfers and share of pt trips" | "iteration" / "share [%]" | "rides with another pt line before or after", "pt trips that use the cable car" |
| `cablecar_stats_mode_shift_<l>.png` | stacked bar | "Cable car <l>: mode of the same trip in iteration <first>" | "iteration" / "cable car trips" | one series per mode in `MODE_ORDER`; subtitle "Read as the effect of the cable car only if the run starts from the output plans of a run without it." |
| `cablecar_stats_load_<l>.png` | XY | "Cable car <l>: seat load factor and busiest section" | "iteration" / "share [%]" | "seat load factor", "busiest section-hour" |

NaN points are left out of XY series.

- [ ] **Step 1: Write the failing tests**

```java
@Test void statsChartsPerLine() throws IOException {
	// history of iterations 0 and 1 on the two-line spec: L1 with plausible values (rides in the thousands, waits,
	// LOS shares, tripsByModeBefore {cablecar, car}), L2 with zero counts and NaN shares
	CablecarCharts.writeStatsCharts(history, spec, name -> dir + name);
	for (String line : List.of("L1", "L2")) {
		for (String kpi : List.of("rides", "waits", "los", "queue", "transfers", "mode_shift", "load")) {
			BufferedImage png = ImageIO.read(new File(dir + "cablecar_stats_" + kpi + "_" + line + ".png"));
			assertThat(png.getWidth()).isEqualTo(800);
			assertThat(png.getHeight()).isEqualTo(600);
		}
	}
}
// FlesserLevelOfServiceTest
@Test void personsAtAreaLimit() {
	assertThat(FlesserLevelOfService.personsAtAreaLimit(60)).isEqualTo(200);
	assertThat(FlesserLevelOfService.personsAtAreaLimit(40)).isEqualTo(133);
}
```

- [ ] **Step 2: Run them and see them fail**

Run: `./mvnw -o -q test -Dtest=CablecarChartsTest+FlesserLevelOfServiceTest`

Expected: compilation fails.

- [ ] **Step 3: Implement `ChartStyle`, `writeStatsCharts` and `personsAtAreaLimit`.**

- [ ] **Step 4: Run them and see them pass**

Run: `./mvnw -o -q test -Dtest=CablecarChartsTest+FlesserLevelOfServiceTest`

Expected: PASS. Open two PNGs and check that the logo is there and that a value above 1,000 shows as "1,000".

- [ ] **Step 5: Commit** with the message `evaluation: draw the over-iteration charts`.

---

### Task 10: Per-iteration charts

**Model:** Sonnet

**Files:**
- Modify: `evaluation/CablecarCharts.java`
- Test: `evaluation/CablecarChartsTest.java` (add a test)

**Interfaces:**
- Consumes:
  - `ChartStyle` (Task 9);
  - `StationEvaluation`;
  - the ride, wait and operation results (Tasks 2, 3, 5).
- Produces:

```java
public static void writeDayCharts(int iteration, CablecarSpecification spec, List<StationEvaluation> evaluations,
		CablecarRideAnalysis.Result rides, List<WaitBin> waits, CablecarOperationAnalysis.Result operation,
		Function<String, String> iterationFile)
```

Per line `<l>`, all 1024 × 768, the charts are these. The time axis is "time [h]" with x in hours. Their content is spec §6.2, charts 10 to 15:

| File | Type | Title | y axis | Series and markers |
|---|---|---|---|---|
| `cablecar_boardings_<l>.png` | XY | "Cable car <l>: boardings per 15 min, it.<N>" | "boardings" | one series per boarding stop, named "<station> to <last station of the route>", x = bin / 4 |
| `cablecar_queue_<l>.png` | XY | "Cable car <l>: people waiting per minute, it.<N>" | "persons" | `MinuteStats.maxWaiting` per boarding stop, x = minute / 60; the queue marker of Task 9 |
| `cablecar_waits_<l>.png` | XY | "Cable car <l>: mean wait by arrival time, it.<N>" | "waiting time [min]" | `waitMean` / 60 per boarding stop; the LOS markers of Task 9 |
| `cablecar_section_loads_<l>.png` | XY | "Cable car <l>: passengers per section and hour, it.<N>" | "passengers per hour" | one series per route and section, "<from> to <to>", x = hour + 0.5; a marker for each distinct nominal capacity, "capacity <n> per hour and direction" |
| `cablecar_transfers_<l>.png` | horizontal stacked bar | "Cable car <l>: access and egress per station, it.<N>" | "share [%]" | categories "<station> boarding" and "<station> alighting" for each station of the line, summed over its facilities; one series per category, at most eight by rides, the rest "other" |
| `cablecar_los_<l>.png` | horizontal stacked bar | "Cable car <l>: waiting time LOS per station, it.<N>" | "share [%]" | categories "<station> to <end> day" (", area LOS <g>" when present) and "<station> to <end> peak hour" for each boarding stop; LOS colors |

- [ ] **Step 1: Write the failing test**

```java
@Test void dayChartsPerLine() throws IOException {
	// iteration 3 on the two-line spec: CablecarEvaluator.evaluate on measures for A/AC and C/CA with a few waits and
	// minutes; hand-built ride, wait and operation results for L1 (two transfer categories, bins 24–26, hours 6–8);
	// L2 without any data
	CablecarCharts.writeDayCharts(3, spec, evaluations, rides, waitBins, operation, name -> dir + "3." + name);
	for (String line : List.of("L1", "L2")) {
		for (String kpi : List.of("boardings", "queue", "waits", "section_loads", "transfers", "los")) {
			BufferedImage png = ImageIO.read(new File(dir + "3.cablecar_" + kpi + "_" + line + ".png"));
			assertThat(png.getWidth()).isEqualTo(1024);
			assertThat(png.getHeight()).isEqualTo(768);
		}
	}
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `./mvnw -o -q test -Dtest=CablecarChartsTest`

Expected: compilation fails.

- [ ] **Step 3: Implement `writeDayCharts`.**

- [ ] **Step 4: Run it and see it pass**

Run: `./mvnw -o -q test -Dtest=CablecarChartsTest`

Expected: PASS. Open the transfers and LOS PNGs and check that the bars are horizontal, that every category is visible against the gray background, and that the LOS colors run from green to dark red.

- [ ] **Step 5: Commit** with the message `evaluation: draw the per-iteration charts`.

---

### Task 11: Wiring and grid integration

**Model:** Opus

**Files:**
- Modify: `CablecarModule.java`, `analysis/CablecarAnalysisListener.java`
- Test: `analysis/GridKpiTest.java`

**Interfaces:**
- Consumes: everything above.
- Produces: the outputs of spec §6 in a real run.

The wiring:

1. In `CablecarModule.install()`, bind `CablecarRideAnalysis` and `CablecarOperationAnalysis` as singletons and as event handlers, like `CablecarEventsAnalysis`.
2. The listener injects both and owns one `CablecarStatsWriter`, created with the configured delimiter.
3. In `notifyIterationStarts`:
   - start both analyses;
   - when `writing`, create a `WaitBins` and make the v1 sink feed both the passengers file and the bins.
4. In `notifyIterationEnds`, in this order:
   1. finish the three analyses and evaluate in every iteration;
   2. `CablecarKpis.compute`;
   3. `stats.add`, then `stats.write` with `io.getOutputFilename` of the three names;
   4. the over-iteration charts if `OutputGates.chartsActive(it, event.isLastIteration(), createGraphsInterval)` and the history has at least two entries;
   5. if `writing`: the v1 files, the trajectories, the six day CSVs with `io.getIterationFilename`, and, if `chartsActive`, the day charts.

- [ ] **Step 1: Write the failing integration tests.** Use the helpers of `GridAnalysisTest`: `config`, `run` and `iterationFile`. Add these test helpers:

- `outputFile(run, name)` for a file in the output root;
- `parse(file, delimiter)`, which reads a CSV with its header (commons-csv);
- `sum(file, side)`, the sum of `rides` over the rows of `cablecar_transfers.csv` with that `side`;
- `sumColumn(file, column)`, the integer sum of a column.

```java
@Test void overIterationAndDayOutputs() throws IOException {
	Config config = config("kpi", "fixture-6seat.xml");
	config.controller().setLastIteration(1);
	RecordedEvents events = run("kpi", config, 13);
	List<CSVRecord> stats = parse(outputFile("kpi", "cablecar_stats.csv"), ";");
	assertThat(stats).extracting(r -> r.get("iteration"), r -> r.get("rides")).containsExactly(tuple("0", "13"), tuple("1", "13"));
	assertThat(stats.getFirst().get("ptTripShare")).isEqualTo("1");
	assertThat(stats.getFirst().get("transferShare")).isEqualTo("0");
	assertThat(parse(outputFile("kpi", "cablecar_mode_shift.csv"), ";"))
		.extracting(r -> r.get("modeBefore"), r -> r.get("cablecarTrips")).containsOnly(tuple("cablecar", "13"));
	for (String kpi : List.of("rides", "waits", "los", "queue", "transfers", "mode_shift", "load")) {
		assertThat(new File(outputFile("kpi", "cablecar_stats_" + kpi + "_L1.png"))).exists();
	}
	for (int it = 0; it <= 1; it++) {
		for (String f : List.of("boardings", "waits", "section_loads", "transfers", "od", "operation")) {
			assertThat(new File(iterationFile("kpi", it, "cablecar_" + f + ".csv"))).exists();
		}
		for (String c : List.of("boardings", "queue", "waits", "section_loads", "transfers", "los")) {
			assertThat(new File(iterationFile("kpi", it, "cablecar_" + c + "_L1.png"))).exists();
		}
	}
	int boardings = stationsRow(iterationFile("kpi", 1, "cablecar_stations.csv"), "A", "AB").boardings();
	assertThat(sum(iterationFile("kpi", 1, "cablecar_transfers.csv"), "access")).isEqualTo(boardings);
	assertThat(sumColumn(iterationFile("kpi", 1, "cablecar_od.csv"), "rides")).isEqualTo(boardings);
	assertThat(events.ofType(TransitDriverStartsEvent.class))
		.anySatisfy(e -> assertThat(e.getVehicleId().toString()).startsWith("cc_"));
}
@Test void feederTransfersShowTheBusLine() {
	// grid-cablecar.xml with GridRoutingTest.t14's population: 7 "xfer_" travelers come by bus F
	List<CSVRecord> access = parse(iterationFile("t14", 0, "cablecar_transfers.csv"), ";").stream()
		.filter(r -> r.get("stopFacility").equals("cc_AC_A") && r.get("side").equals("access")).toList();
	assertThat(access).extracting(r -> r.get("category"), r -> r.get("rides")).containsExactly(tuple("feeder", "7"));
}
@Test void graphsOffWritesCsvsButNoCharts() { /* createGraphsInterval 0: cablecar_stats.csv and it.0 CSVs exist, no *.png from the cable car */ }
@Test void analysisOffStillWritesTheHistory() { /* writeAnalysisInterval 0: root cablecar_stats.csv exists, no cablecar_* file in it.0 */ }
```

- [ ] **Step 2: Run them and see them fail**

Run: `./mvnw -o -q test -Dtest=GridKpiTest`

Expected: FAIL, because the files are missing.

- [ ] **Step 3: Implement the wiring.**

- [ ] **Step 4: Run everything**

Run: `./mvnw -o verify`

Expected: BUILD SUCCESS. The existing `GridAnalysisTest` and `GridRoutingTest` are unchanged and green.

- [ ] **Step 5: Look at one real chart set.** Run `RunCablecarExample` (the grid) with two iterations. Check that the root and `ITERS/it.1` hold the PNGs listed above, and open `cablecar_stats_waits_L1.png`.

- [ ] **Step 6: Commit** with the message `analysis: write the KPI files and charts in every run`.

---

### Task 12: Documentation

**Model:** Sonnet

**Files:**
- Modify: `docs/analysis.md`, `docs/configuration.md`

**docs/analysis.md:**

1. Rewrite the "Files" introduction:
   - the separator is `global.defaultDelimiter` (default `;`);
   - the per-iteration files follow `writeAnalysisInterval`;
   - the over-iteration files are written in every iteration;
   - the charts follow `controller.createGraphsInterval`.
2. Add a section **Over the iterations** with:
   - the column tables of `cablecar_stats.csv`, `cablecar_station_stats.csv` and `cablecar_mode_shift.csv`;
   - the seven charts;
   - the definitions of spec §5 for ride, trip, transfer share, pt trip share, mode of a trip, mode before, passenger-km, cabin-km, cabin-hours, seat-km, load factor, section load ratio and peak;
   - the mode-shift caveat from spec §13, word for word in substance.
3. Add a section **One day in detail** with the six CSVs (columns), the six charts, the 15-min and 1-h bins, and the `unknown` categories.

**docs/configuration.md:**

- Update the comment of `writeAnalysisInterval` in the example block to the text of Task 1.
- Add one paragraph: the KPI outputs add no parameters, and they use `controller.createGraphsInterval`, `global.defaultDelimiter` and `controller.firstIteration`.

The docs must use the style of the existing pages: plain English, one claim per sentence, tables for columns, no marketing words. Do not add images; `docs/img/` stays untouched.

- [ ] **Step 1: Write the sections.**

- [ ] **Step 2: Check the names against the code.** Every file and column name in the docs must appear in `CablecarStatsWriter`, `CablecarDayWriter` or `CablecarCharts`. Check this with `grep`.

- [ ] **Step 3: Check that the forbidden files are untouched**

Run: `git diff --stat main -- docs/img scripts/figures README.md docs/siouxfalls-cablecar-first-line.md`

Expected: no output.

- [ ] **Step 4: Run the build**

Run: `./mvnw -o verify`

Expected: BUILD SUCCESS.

- [ ] **Step 5: Commit** with the message `docs: describe the KPI files and charts`.

---

## Final review

After Task 12, one whole-branch review runs on **Fable** (the owner's decision). It covers:

- the diff against `main` and the spec;
- the Review Focus list;
- a look at the PNGs of Task 11 Step 5.
