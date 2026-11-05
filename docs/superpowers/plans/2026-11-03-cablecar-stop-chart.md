# Cable Car Stop Chart Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** After every analysis iteration, write for each boarding stop of every cable car line a four-panel PNG (pt arrivals with the persons transferring, demand against capacity, queue, wait) as a day view and a peak view, the CSV `cablecar_feeder_arrivals.csv`, and three feeder columns at the end of `cablecar_passengers.csv.gz`.

**Architecture:**
- `FeederStops` finds, once per run, the transit stops within the router's transfer radius of every boarding stop.
- A new event handler, `FeederVisitAnalysis`, records the visits of pt vehicles at those stops.
- `CablecarRideAnalysis` records the feeder of every queue entry.
- `FeederArrivals` is a passenger-row sink like `WaitBins`. It matches the queue entries to the visits and returns the CSV rows plus one `StopDay` per boarding stop.
- `StopChart` draws each `StopDay` with the drawing code ported from the spike.
- `CablecarIterationWriter` wires all of this for the live run and the reanalysis.

**Tech Stack:** Java 25, MATSim 2026.0 (events, transit schedule, `org.matsim.core.utils.charts.ChartUtil`), JFreeChart 1.5.6 from core, SBB extensions 2026.0, commons-csv, JUnit 6, AssertJ.

**Spec:** `docs/superpowers/specs/2026-11-03-cablecar-stop-chart-design.md`, approved by the owner (commit e6d80d1). Read it first. The tasks cite its sections (§) and do not repeat them.
- The spike that drew the mockups is `docs/superpowers/specs/spike-2026-11-03/Spike2.java`, method `v2`. Where the spike and the spec differ, the spec wins.
- The mockups are `docs/superpowers/specs/img/2026-11-03-stop-chart-day.png` and `docs/superpowers/specs/img/2026-11-03-stop-chart-peak.png`.

## Global Constraints

- **Stack:** MATSim 2026.0, JDK 25 and SwissRailRaptor. In Git Bash, run `export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"`; in PowerShell, `. .\scripts\env.ps1`. The JDK 21 default does not build.
- **Dependencies:** none new. JFreeChart 1.5.6 and `ChartUtil` (MATSim logo, `saveAsPng`) are already there, and `pom.xml` stays as it is.
- **Configuration:** no new parameters (§10). The code uses:
  - `transitRouter.maxBeelineWalkConnectionDistance`;
  - `waitBoundsMinutes` and `peakWindowMinutes`;
  - `cablecar.writeAnalysisInterval`, `controller.createGraphsInterval`, `global.defaultDelimiter` and `cablecar.sampleSize`.
- **Analyses only observe.** Their state is cleared in `startIteration(int)`, never in `reset`.
- **Reanalysis:** `CablecarReanalysis` produces the same new files from a finished run's events as the run itself.
- **Labels:** all labels in files and charts are English.
- **CSVs:**
  - the delimiter is `global.defaultDelimiter`;
  - numbers go through `Csv.number`;
  - times are `Csv.time` (`HH:MM:SS`; hours can exceed 24);
  - the new file is an uncompressed `.csv`.
- **Existing files** keep their names, columns, order and compression. The only change is three columns appended at the end of `cablecar_passengers.csv.gz` (§6.3, §6.4).
- **Charts:**
  - a failure to draw is logged as a warning, and the run goes on;
  - stop charts are 1024 × 1120 px and carry the MATSim logo;
  - no existing chart changes its look (§2.2).
- **New Java files:**
  - start with the GPL header block of the existing files;
  - use tabs;
  - follow the package layout and the Javadoc density of their neighbours.
- **Tests:**
  - run one class with `./mvnw -o -q test -Dtest=<ClassName>`;
  - each task runs only its own tests; there is no local full `verify` gate;
  - CI on the PR decides.
- **Commits:**
  - the message has the form `<area>: <lower-case summary>`;
  - it ends with the `Co-Authored-By:` line of the session's attribution, for example `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`;
  - a task commits only its own files.
- **Read-only:**
  - the stress run `C:\Users\bienzeisler\Documents\GitHub\matsim-siouxfalls-cablecar-runs\output\v2\mdg-stress`;
  - the Sioux Falls projects;
  - every other checkout or worktree.
- **Do not touch** `scripts/figures/`; it reads the passengers file by column name.

## Review Focus

1. **One bus stop feeds both directions of a middle station.** Each row of `cablecar_feeder_arrivals.csv` counts only the persons who queue at its own boarding stop. The test is in Task 4 (`aStopThatFeedsBothDirectionsCountsEachApart`).
2. **Two transit rides before the cable car** (bus → bus → walk → cable car). The feeder is the second bus, with the time the person left it, and the first bus gets no transfer. The test is in Task 3 (`theNearestTransitRideIsTheFeeder`).
3. **One person queues twice at the same stop in one iteration** (by bus in the morning, on foot in the evening). Each queue entry keeps its own feeder. The test is in Task 3 (`twoQueueEntriesOfOnePersonKeepTheirOwnFeeders`).
4. **Another cable car line at the station.** Its facility is a feeder stop at 0 m, while the own line's other direction is not. The test is in Task 1 (`anotherCableCarLineAtTheStationIsAFeederStop`).
5. **Times after midnight.** A visit at 90000 s is written as `25:00:00`, and the chart's clock reads `25:30` for 25.5 h. The tests are in Task 5 (`feederArrivalsWithACommaDelimiter`) and Task 6 (`clock`).

## Models and effort

Every task names the model and the reasoning effort of the subagent that runs it. The owner set both rules: the model by difficulty, and since 2026-11-04 an effort for every task, passed as the `effort` of each Agent call.

- **Haiku:** mechanical work.
- **Sonnet:** normal code with clear interfaces, docs, the acceptance run.
- **Opus:** event tracking and matching, and the four-panel chart.
- **Effort:** `low` for mechanical work, `medium` for clear code and docs, `high` for code with lifecycle or drawing details, `xhigh` where a mistake would silently miscount transfers, and for the final review.

| Task | Model | Effort | Why |
|---|---|---|---|
| 1 Feeder stops | Sonnet | `medium` | A schedule scan against one radius. |
| 2 Pt visits | Opus | `high` | A new event handler: repeated and open visits, drivers excluded. |
| 3 Feeder at the queue entry | Opus | `xhigh` | Trips, companions and entries that never board, inside `CablecarRideAnalysis`. |
| 4 Feeder arrivals | Opus | `xhigh` | The matching, the full-population scaling and the consistency rules. |
| 5 CSV and passengers columns | Haiku | `low` | Fixed columns and a fingerprint update. |
| 6 Stop chart | Opus | `high` | The port of the spike's four panels. |
| 7 Wiring | Sonnet | `high` | The iteration lifecycle, the reanalysis and the integration tests. |
| 8 Documentation | Sonnet | `medium` | Sections in three docs. |
| 9 Acceptance | Sonnet | `medium` | One reanalysis and a comparison with fixed values. |
| 10 Push and PR | Haiku | `low` | Commands, after the owner's yes. |
| 11 Final review | Fable | `xhigh` | The one independent check of the whole branch. |

- **Reviews.** Every task gets the two reviews of subagent-driven development, spec compliance and then code quality. Haiku and Sonnet tasks are reviewed on Sonnet with effort `medium`, Opus tasks on Opus with effort `high`.
- **Escalation.** After two failures on the same test, a Haiku or Sonnet task moves up one model (Haiku → Sonnet → Opus) and keeps its effort. An Opus task moves from `high` to `xhigh`. An Opus task that still fails at `xhigh` goes to the owner.
- **The executing session**, the controller of subagent-driven development, runs on Opus with effort `high`.

## Workflow

- **Branch:** all work is on `feat/feeder-chart` in the worktree `.claude/worktrees/feeder-chart`, on top of the spec commit e6d80d1. There is one PR against `main`.
- **Minor review findings** are fixed directly in the branch, never deferred and never turned into issues (owner's rule).
- **Pushing and opening the PR** happen only after the owner says so (Task 10).
- **After the PR is opened**, call `mcp__ccd_pr__set_monitor` with `auto_fix` and `address_comments` true. Never ask about Auto-fix.
- **Merging** is the owner's action: give the owner the command.

## Decisions this plan makes (refining the spec)

These fill in what §15 leaves to the builder.

1. **Classes.**
   - The visit tracking is a new handler, `FeederVisitAnalysis`, not part of `TransitOperationAnalysis`, which belongs to the cost module.
   - The matching is `FeederArrivals`, a `PassengerRowSink` like `WaitBins`.
   - The drawing is `StopChart`.
2. **Feeder key.** `CablecarRideAnalysis` keeps each feeder under (person, stop facility, queue entry time), the three fields of a `PassengerRow`.
   - At `COMPANIONS_JOINED` it copies the agent's feeder under each companion id `<agent>#c<k>` with the agent's queue entry time, which is the time the companion's row carries. So a lookup never parses ids.
   - A row with no record gets the feeder `unknown`.
3. **Line of a visit.** It comes from the vehicle's latest `TransitDriverStartsEvent`, or else from the schedule's departure-to-vehicle mapping (as for rides). A visit whose vehicle is in neither is dropped and counted in one log line.
4. **Wait panel.** The mean is taken over the boarded entries of the bin; the longest wait also includes the censored minimum waits. This is the rule of `cablecar_waits.csv` (`WaitBins`).
5. **Demand panel.** The y axis always reaches the capacity marker, so the marker stays visible when demand is low.
6. **Series order and colors.**
   - The demand series run bottom-up: the shown lines, "other lines" (if an entry has it), then the modes: `walk` ("on foot") first, other modes alphabetically, `unknown` last (drawn inside "other access", see below).
   - Shown line *i* takes palette slot *i*.
   - "Other lines" is mid gray.
   - Mode *j* takes slot (number of shown lines + *j*) while one of the 8 slots is left. Colors never wrap around: the modes after the last free slot, and `unknown` always, fold into one "other access" series in light gray (`#c3c2b7`), so no color stands for two things.
7. **Strip.**
   - The legend sits at the top right, because the note takes the top left.
   - The "other lines" row exists only if more than six lines visited the stop.
   - The first shown line is the bottom row, as in the spike.
8. **Label times.** The queue label names its minute. The wait label names the center of its 5-min bin, cut to the minute ("08:02" for 08:00–08:05), as in the mockup.
9. **Subtitle.** It has the fields of §6.1 with the mockup's spacing (`  ·  `). It leaves out the rope speed that the mockup shows; the spec wins.
10. **When the work runs.** Visits are tracked in every iteration, which is cheap. The CSV and the charts are written only in analysis iterations (§7).
11. **The acceptance** writes into `target/acceptance/` of the worktree, so the runs repository stays untouched.
12. **The day chart of the acceptance** goes to `docs/img/` (designer's call, §12).

## File Structure

Paths are under `src/main/java/org/matsim/contrib/cablecar/`, and the tests mirror them under `src/test/java/org/matsim/contrib/cablecar/`.

| File | Change | Responsibility |
|---|---|---|
| `analysis/FeederStops.java` | new | Boarding stops and their feeder stops (§5), found once per run. |
| `analysis/FeederVisitAnalysis.java` | new | Event handler: pt visits at the feeder stops and their alightings. |
| `analysis/CablecarRideAnalysis.java` | modify | The feeder of every queue entry: `Feeder`, `feederOf`. |
| `evaluation/FeederArrivals.java` | new | Collects the passenger rows; matches them to the visits; yields the CSV rows and the per-stop `StopDay`. |
| `evaluation/StopChart.java` | new | The day and peak PNGs (§6.1, §8). |
| `evaluation/ChartStyle.java` | modify | Palette and chrome constants, the clock format, saving a JFreeChart with the logo. |
| `evaluation/CablecarDayWriter.java` | modify | `cablecar_feeder_arrivals.csv`. |
| `evaluation/CablecarReportWriter.java` | modify | The three feeder columns of the passengers file. |
| `analysis/CablecarIterationWriter.java`, `analysis/CablecarAnalysisListener.java`, `CablecarModule.java`, `analysis/CablecarReanalysis.java` | modify | Wiring. |
| `src/test/resources/cablecar/grid-analysis-outputs.txt` | regenerate | Fingerprints (§6.4). |
| `docs/analysis.md`, `docs/configuration.md`, `docs/internals/3-analysis-and-kpis.md` | modify | Documentation (§12). |

**Test fixture: the grid.**

```java
Scenario scenario = CreateCablecarGridExample.createScenario(
	CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
CablecarServiceIndex index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
```

What the grid holds:
- **Radius:** `transitRouter.maxBeelineWalkConnectionDistance` is 200.
- **Stations:** A "Valley" (1050, 2000), B "Middle" (2500, 2500), C "Hill" (3900, 3000).
- **Cable car:** line `L1` (transit line `cc_L1`) with routes `AC` and `CA`, departures 06:00–10:00 every 12 s, cabins of 10 places.
  - On `AC`, A and B board and C only alights; `CA` runs the other way.
  - The boarding stops in index order are `cc_AC_A`, `cc_AC_B`, `cc_CA_C` and `cc_CA_B`.
- **Bus line `feeder`, route `F`:** from F0 (1010, 1000) to FA (1000, 1980), every 5 min from 06:00, arriving 3:30 later.
  - The vehicle of departure *k* is `bus_F_<k>`, so `bus_F_18` arrives at FA at 27210 s (07:33:30).
- **Bus line `direct`, route `D`:** from DA (1010, 2000) to DC (3990, 3000), every 15 min from 06:00, with vehicles `bus_D_<k>`.
- **Blue Line (pt tutorial):** stops 2a (2050, 2940) and 2b (2050, 2960).
- **Feeder stops with radius 200:**
  - `cc_AC_A`: DA at 40 m and FA at √2900 ≈ 53.85 m;
  - `cc_CA_C`: DC at 90 m;
  - `cc_AC_B` and `cc_CA_B`: none.
- **Feeder stops with radius 700:** both B stops get 2a (≈ 629 m) and 2b (≈ 644 m).
- **The t14 population** of `GridKpiTest.feederTransfersShowTheBusLine` brings 7 travelers to A by bus F:
  `addRoutedTravelers(scenario, "xfer_", 7, new Coord(1010, 1010), new Coord(3900, 3000), Time.parseTime("07:28:00"), 3)`.

Synthetic events go through `EventsUtils.createEventsManager()`, `addHandler`, `initProcessing` and `processEvent`, as in `CablecarRideAnalysisTest`.

---

### Task 1: Feeder stops

**Model:** Sonnet · **Effort:** `medium`

**Files:**
- Create: `analysis/FeederStops.java`
- Test: `analysis/FeederStopsTest.java`

**Interfaces:**
- Consumes: `CablecarServiceIndex.routes()`, `RouteTemplate` (`transitLineId()`, `stops()`), `StopTemplate` (`facilityId()`, `boardingOpenOffset()`), `TransitSchedule`.
- Produces:

```java
public final class FeederStops {
	/** A transit stop facility within the radius of a boarding stop, with its beeline distance from the station, m. */
	public record FeederStop(Id<TransitStopFacility> facilityId, double distance) {}
	/** A stop with a boarding window, with its feeder stops by distance, then id. */
	public record BoardingStop(RouteTemplate route, StopTemplate stop, List<FeederStop> feederStops) {}
	public static FeederStops find(TransitSchedule schedule, CablecarServiceIndex index, double radius)
	public double radius()
	/** In the order of index.routes() and their stops. */
	public List<BoardingStop> boardingStops()
	public boolean isFeederStop(Id<TransitStopFacility> facilityId)
}
```

These rules come from §5 and §9:
- **A boarding stop** is a `StopTemplate` with `boardingOpenOffset()` present. This is the selection of `CablecarCharts.boardingStops`.
- **Its feeder stops** are the facilities of the schedule that meet two conditions:
  - a route of some line other than `route.transitLineId()` serves them;
  - their `CoordUtils.calcEuclideanDistance` from the boarding stop's own facility coordinate (the station coordinate) is at most `radius`, inclusive.
- **The scan:** one linear pass over the schedule's lines, routes and route stops, as in `StationTransferTimes.servedFacilities`.

- [x] **Step 1: Write the failing tests.** `schedule` is `scenario.getTransitSchedule()` of the grid fixture. `feeders(stops, "cc_AC_A")` is a test helper. It returns `tuple(facilityId.toString(), distance)` for each feeder stop of that boarding stop.

```java
@Test void boardingStopsAndTheirFeederStopsInTheGrid() {
	FeederStops stops = FeederStops.find(schedule, index, 200);
	assertThat(stops.boardingStops()).extracting(b -> b.stop().facilityId().toString())
		.containsExactly("cc_AC_A", "cc_AC_B", "cc_CA_C", "cc_CA_B");     // cc_AC_C and cc_CA_A only alight
	assertThat(feeders(stops, "cc_AC_A")).containsExactly(tuple("DA", 40.0), tuple("FA", Math.sqrt(2900)));
	assertThat(feeders(stops, "cc_AC_B")).isEmpty();
	assertThat(feeders(stops, "cc_CA_C")).containsExactly(tuple("DC", 90.0));
	assertThat(stops.isFeederStop(Id.create("FA", TransitStopFacility.class))).isTrue();
	assertThat(stops.isFeederStop(Id.create("F0", TransitStopFacility.class))).isFalse();      // 1000 m away
	assertThat(stops.isFeederStop(Id.create("cc_CA_A", TransitStopFacility.class))).isFalse(); // served by the own line only
	assertThat(stops.radius()).isEqualTo(200.0);
}
@Test void theRadiusIsInclusive() {
	double fa = Math.sqrt(2900);
	assertThat(feeders(FeederStops.find(schedule, index, fa), "cc_AC_A")).extracting(t -> t.toList().getFirst())
		.containsExactly("DA", "FA");
	assertThat(feeders(FeederStops.find(schedule, index, Math.nextDown(fa)), "cc_AC_A")).extracting(t -> t.toList().getFirst())
		.containsExactly("DA");
	assertThat(feeders(FeederStops.find(schedule, index, 39.9), "cc_AC_A")).isEmpty();
}
@Test void anotherCableCarLineAtTheStationIsAFeederStop() {   // Review Focus 4
	// a facility cc_XY_A at A's coordinate (1050, 2000), served by a route cc_XY of a line cc_L2, as a second cable car line adds it
	addLine(schedule, "cc_L2", "cc_XY", "cc_XY_A", new Coord(1050, 2000));
	assertThat(feeders(FeederStops.find(schedule, index, 200), "cc_AC_A")).first().isEqualTo(tuple("cc_XY_A", 0.0));
}
```

`addLine` uses `schedule.getFactory()` to add one facility, one route with that single route stop and mode `cablecar`, and one line. The route needs no network route, so pass `null`.

- [x] **Step 2: Run them and see them fail.** Run `./mvnw -o -q test -Dtest=FeederStopsTest`. Expected: compilation fails, because `FeederStops` does not exist.
- [x] **Step 3: Implement `FeederStops`** following the rules above.
- [x] **Step 4: Run them and see them pass.** Run `./mvnw -o -q test -Dtest=FeederStopsTest`. Expected: PASS.
- [x] **Step 5: Commit** with the message `analysis: find the feeder stops of every boarding stop`.

---

### Task 2: Pt visits at the feeder stops

**Model:** Opus · **Effort:** `high`

**Files:**
- Create: `analysis/FeederVisitAnalysis.java`
- Test: `analysis/FeederVisitAnalysisTest.java`

**Interfaces:**
- Consumes: `FeederStops` (Task 1).
- Produces:

```java
public final class FeederVisitAnalysis implements TransitDriverStartsEventHandler, VehicleArrivesAtFacilityEventHandler,
		VehicleDepartsAtFacilityEventHandler, PersonLeavesVehicleEventHandler {
	/** One stop visit (§5); departure NaN while the visit is open; alighting = persons of the simulation, drivers excluded. */
	public record Visit(Id<TransitStopFacility> stop, Id<Vehicle> vehicle, Id<TransitLine> line, Id<TransitRoute> route,
			double arrival, double departure, int alighting) {}
	/** Finds the feeder stops with scenario.getConfig().transitRouter().getMaxBeelineWalkConnectionDistance(). */
	@Inject public FeederVisitAnalysis(CablecarServiceIndex index, Scenario scenario)
	public FeederStops feederStops()
	public void startIteration(int iteration)
	/** The visits since startIteration, open ones included, by arrival, then stop id, then vehicle id; does not change the state. */
	public List<Visit> finish()
}
```

These rules come from §5 and §9:
- **Drivers and lines.** A `TransitDriverStartsEvent` maps the vehicle to its line and route and marks the driver. A vehicle without one takes its line and route from the schedule's departures. A visit of a vehicle found in neither is dropped and counted, and `finish` logs the count at warn level when it is above 0.
- **Visits.**
  - A `VehicleArrivesAtFacilityEvent` at a feeder stop (`FeederStops.isFeederStop`) opens a visit.
  - The vehicle's next `VehicleDepartsAtFacilityEvent` at that stop closes it.
  - A vehicle that arrives at the same stop again opens a second visit.
  - Arrivals at other stops are ignored.
- **Alightings.** Every `PersonLeavesVehicleEvent` of a non-driver from a vehicle with an open visit adds 1 to that visit. No scaling is done here; Task 4 scales.

- [x] **Step 1: Write the failing tests.** The setup is the grid and `new FeederVisitAnalysis(index, scenario)`. The helpers build the events of the table and `visit(stop, vehicle, line, route, arrival, departure, alighting)` records.

| Time | Events |
|---|---|
| 0 | Driver `pt_bus_F_0` with `bus_F_0` on line `feeder`, route `F`; driver `pt_bus_D_0` with `bus_D_0` on line `direct`, route `D`. |
| 21600 | `bus_F_0` arrives at F0 and departs from it. |
| 21810 | `bus_F_0` arrives at FA; x1 and x2 leave `bus_F_0`. |
| 21811 | The driver `pt_bus_F_0` and x3 leave `bus_F_0`. |
| 21812 | `bus_F_0` departs from FA. |
| 21900 | x4 leaves `bus_F_0`. |
| 22000 | `bus_D_0` arrives at DA; no departure follows. |
| 22500 | `bus_F_0` arrives at FA again; x5 leaves it. |
| 22501 | `bus_F_0` departs from FA. |
| 23000 | `bus_F_1`, which has no driver event, arrives at FA. |
| 23001 | `bus_F_1` departs from FA. |

```java
@Test void visitsAtTheFeederStops() {
	analysis.startIteration(0);
	process(/* the events above */);
	assertThat(analysis.feederStops().radius()).isEqualTo(200.0);
	assertThat(analysis.finish()).containsExactly(
		visit("FA", "bus_F_0", "feeder", "F", 21810, 21812, 3),          // x1, x2, x3; not the driver, not x4
		visit("DA", "bus_D_0", "direct", "D", 22000, Double.NaN, 0),     // open at the end
		visit("FA", "bus_F_0", "feeder", "F", 22500, 22501, 1),          // the second visit of one vehicle
		visit("FA", "bus_F_1", "feeder", "F", 23000, 23001, 0));         // line and route from the schedule
}
@Test void finishDoesNotChangeTheState() {
	analysis.startIteration(0);
	process(/* the events above */);
	List<Visit> first = analysis.finish();
	assertThat(analysis.finish()).isEqualTo(first);
	process(new VehicleDepartsAtFacilityEvent(22100, Id.createVehicleId("bus_D_0"), Id.create("DA", TransitStopFacility.class), 0));
	assertThat(analysis.finish().get(1).departure()).isEqualTo(22100.0);
}
@Test void startIterationClearsTheIteration() {
	analysis.startIteration(0);
	process(/* the events above */);
	analysis.startIteration(1);
	process(new PersonLeavesVehicleEvent(30000, Id.createPersonId("x9"), Id.createVehicleId("bus_D_0")));
	assertThat(analysis.finish()).isEmpty();
}
```

- [x] **Step 2: Run them and see them fail.** Run `./mvnw -o -q test -Dtest=FeederVisitAnalysisTest`. Expected: compilation fails.
- [x] **Step 3: Implement `FeederVisitAnalysis`** following the rules above.
- [x] **Step 4: Run them and see them pass.** Run `./mvnw -o -q test -Dtest=FeederVisitAnalysisTest`. Expected: PASS.
- [x] **Step 5: Commit** with the message `analysis: track the pt visits at the feeder stops`.

---

### Task 3: Feeder at the queue entry

**Model:** Opus · **Effort:** `xhigh`

**Files:**
- Modify: `analysis/CablecarRideAnalysis.java`
- Test: `analysis/CablecarRideAnalysisTest.java` (add tests; reuse its helpers `driver`, `end`, `start`, `depart`, `enters`, `leaves`, `waits`, `arrives`, `day()`, `run`, `process`)

**Interfaces:**
- Consumes: `CablecarEventsAnalysis.PassengerRow`, `Companions.companionId`, `CablecarPassengerServiceEvent.companionsJoined`.
- Produces:

```java
/** The feeder of a queue entry (§5): a transit line with its vehicle and leaving time, or a leg mode. */
public record Feeder(String category, boolean transit, Id<Vehicle> vehicle, double left) {
	/** No record: category UNKNOWN, no vehicle, left NaN. */
	public static final Feeder NONE = new Feeder(CablecarRideAnalysis.UNKNOWN, false, null, Double.NaN);
}
public Feeder feederOf(String person, String stopFacility, double queueEntry)   // Feeder.NONE if none was recorded
public Feeder feederOf(PassengerRow row)                                        // by row.person(), stopFacility(), queueEntry()
```

These rules come from §5 and §9:
- **Leg fields.** A `Leg` gets two fields:
  - `vehicle`, set where `PersonEntersVehicleEvent` sets `transitLine`;
  - `left`, set by a `PersonLeavesVehicleEvent` of the person from that vehicle while the leg is the trip's last.
- **Recording.** An `AgentWaitingForPtEvent` at a cable car facility (`index.stopFor` present) records the feeder of the person's open trip, keyed by (person, facility, event time). The feeder is:
  - the nearest leg before the current one with a transit line, as `Feeder(line, true, vehicle, left)`;
  - otherwise the mode of the leg directly before, as `Feeder(mode, false, null, NaN)`;
  - otherwise `Feeder.NONE`.
- **One scan.** `Trip.category(leg, -1)` and the new feeder scan share one search. So for every entry that boards, the feeder's category is the ride's access category.
- **Companions.** A `COMPANIONS_JOINED` that the analysis accepts copies the agent's latest record at that facility. Each companion id `Companions.companionId(agent, k)`, k = 1…count, gets the agent's entry time.
- **Lifetime.** `startIteration` clears the records; `finish` keeps them.

- [x] **Step 1: Write the failing tests.** The event lists are given in the comments.

```java
@Test void theFeederIsRecordedAtTheQueueEntry() {
	run(day());
	assertThat(analysis.feederOf("x1", "cc_AC_A", 21400)).isEqualTo(new Feeder("feeder", true, Id.createVehicleId("bus_F_0"), 21300));
	assertThat(analysis.feederOf("x2", "cc_AC_A", 21400)).isEqualTo(new Feeder("walk", false, null, Double.NaN));
	assertThat(analysis.feederOf("x1", "cc_AC_A", 21401)).isEqualTo(Feeder.NONE);   // no entry at that time
	assertThat(analysis.feederOf("x4", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);   // x4 drove
}
@Test void theFeederOfEveryBoardedEntryIsItsAccessCategory() {
	Result r = run(day());
	assertThat(Stream.of("x1", "x2", "x5", "x6").map(x -> analysis.feederOf(x, "cc_AC_A", 21400).category()))
		.containsExactlyInAnyOrder("feeder", "walk", "walk", "walk");
	assertThat(facility(r, "cc_AC_A").accessByCategory()).containsExactly(entry("feeder", 1), entry("walk", 3));
}
@Test void theNearestTransitRideIsTheFeeder() {   // Review Focus 2
	// drivers of bus_F_0 and bus_F_1; z: end h 21000, walk/pt; pt/pt 21100 enters bus_F_0, leaves 21200; walk/pt 21200;
	// pt/pt 21250 enters bus_F_1, leaves 21350; walk/pt 21350; pt/pt 21400, waits at cc_AC_A
	assertThat(analysis.feederOf("z", "cc_AC_A", 21400)).isEqualTo(new Feeder("feeder", true, Id.createVehicleId("bus_F_1"), 21350));
}
@Test void anActivityBetweenBusAndCableCarEndsTheTrip() {
	// y: end h 21000, walk/pt; pt/pt 21100 enters bus_F_0, leaves 21300; walk/pt; start shop 21350;
	// end shop 21380, walk/pt; pt/pt 21400, waits at cc_AC_A
	assertThat(analysis.feederOf("y", "cc_AC_A", 21400)).isEqualTo(new Feeder("walk", false, null, Double.NaN));
}
@Test void aPersonStillWaitingAtTheEndKeepsTheFeeder() {
	// x7: as x1 of day() up to the wait at 21400; no cabin comes; finish()
	assertThat(analysis.feederOf("x7", "cc_AC_A", 21400)).isEqualTo(new Feeder("feeder", true, Id.createVehicleId("bus_F_0"), 21300));
}
@Test void companionsTakeTheFeederOfTheirAgent() {
	// x1 as in day() up to the wait at 21400, then arrives(21600, "cc_AC_0", AC_A) and
	// CablecarPassengerServiceEvent.companionsJoined(21600, x1, cc_AC_0, AC_A, 2, 0, 3)
	Feeder x1 = analysis.feederOf("x1", "cc_AC_A", 21400);
	assertThat(analysis.feederOf("x1#c1", "cc_AC_A", 21400)).isEqualTo(x1);
	assertThat(analysis.feederOf("x1#c2", "cc_AC_A", 21400)).isEqualTo(x1);
	assertThat(analysis.feederOf("x1#c3", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);
}
@Test void twoQueueEntriesOfOnePersonKeepTheirOwnFeeders() {   // Review Focus 3
	// q: by bus_F_0 (leaves 21300) to cc_AC_A, waits 21400, rides cc_AC_0 to B, starts w 22000;
	// ends w 30000, walk/pt; pt/pt 30100, waits at cc_AC_A
	assertThat(analysis.feederOf("q", "cc_AC_A", 21400).vehicle()).isEqualTo(Id.createVehicleId("bus_F_0"));
	assertThat(analysis.feederOf("q", "cc_AC_A", 30100)).isEqualTo(new Feeder("walk", false, null, Double.NaN));
}
@Test void startIterationClearsTheFeeders() {
	run(day());
	analysis.startIteration(1);
	assertThat(analysis.feederOf("x1", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);
}
```

- [x] **Step 2: Run them and see them fail.** Run `./mvnw -o -q test -Dtest=CablecarRideAnalysisTest`. Expected: compilation fails, because `Feeder` and `feederOf` do not exist.
- [x] **Step 3: Implement** the leg fields, the recording, the companion copy and `feederOf`. Document the feeder in the class comment.
- [x] **Step 4: Run them and see them pass.** Run `./mvnw -o -q test -Dtest=CablecarRideAnalysisTest,CompanionAnalysisTest`. Expected: PASS, the existing tests included.
- [x] **Step 5: Commit** with the message `analysis: record the feeder of every queue entry`.

---

### Task 4: Feeder arrivals: matching, scaling, shown lines

**Model:** Opus · **Effort:** `xhigh`

**Files:**
- Create: `evaluation/FeederArrivals.java`
- Test: `evaluation/FeederArrivalsTest.java`

**Interfaces:**
- Consumes: `FeederStops` (Task 1), `FeederVisitAnalysis.Visit` (Task 2), `CablecarRideAnalysis.Feeder` (Task 3), `PassengerRow`.
- Produces:

```java
public final class FeederArrivals implements CablecarEventsAnalysis.PassengerRowSink {
	public static final int MAX_NAMED_LINES = 6;
	public FeederArrivals(FeederStops stops, Function<PassengerRow, Feeder> feeders)
	@Override public void accept(PassengerRow row)
	public Result finish(List<Visit> visits, double sampleSize)
	public record Result(List<ArrivalRow> rows, List<StopDay> stops) {}
	/** One row of cablecar_feeder_arrivals.csv (§6.2); departure NaN for an open visit; distance unrounded. */
	public record ArrivalRow(String lineId, String routeId, String stationId, String stopFacility, String feederStop,
			double distance, String transitLine, String transitRoute, String vehicle, double arrival, double departure,
			double alighting, int transferring) {}
	/** The data of one boarding stop's chart, in boardingStops() order. */
	public record StopDay(BoardingStop stop, List<String> rows, List<StripTick> ticks, List<String> origins,
			List<QueueEntry> entries) {
		public static final String OTHER_LINES = "other lines";
	}
	/** A visit at a feeder stop of this boarding stop: arrival, strip row (index into rows), persons transferring here. */
	public record StripTick(double arrival, int row, int transferring) {}
	/** A queue entry: its origin (one of origins), service start (NaN if none), whether it boarded, its wait in s. */
	public record QueueEntry(double queueEntry, String origin, double serviceStart, boolean boarded, double wait) {}
}
```

These rules come from §5 and §9, per boarding stop B:
- **Entries.** `accept` keeps every row with its feeder (`feeders.apply(row)`), grouped by `row.stopFacility()`.
- **Visits of B.** These are the visits at B's feeder stops. B's lines are their lines, ordered by number of visits (most first), then line id.
  - `rows` holds the first `MAX_NAMED_LINES`.
  - `OTHER_LINES` is added as a row if more lines visited B.
- **Transferring of a visit V.** Count B's entries whose feeder is transit, whose vehicle is V's vehicle, and whose `left` lies in [V.arrival, V.departure]. With an open visit, `left` ≥ V.arrival is enough. Censored entries count too.
- **ArrivalRow.** One per visit of B, ordered by arrival, then feeder stop id, then vehicle id. B's ids come from `stop()` (line, route, station, facility). Two fields are computed:
  - `distance` is the feeder stop's distance;
  - `alighting` = `V.alighting() / sampleSize`, not rounded.
- **StripTick.** One per visit, by arrival. Its row is the line's index, or the `OTHER_LINES` row.
- **Origin of an entry.**
  - A transit feeder whose line is in `rows` gives that line.
  - Any other transit feeder gives `OTHER_LINES`.
  - Otherwise the origin is the feeder's category, a mode or `unknown`.
- **`origins`.** All lines of `rows` except `OTHER_LINES`, then `OTHER_LINES` if an entry has it, then the modes found: `walk` first, the others alphabetically, `unknown` last.
- **`entries`.** In the order they were accepted. `boarded` is `state == BOARDED`, and `wait` is `row.waitTime()`.

- [x] **Step 1: Write the failing tests.** The setup:
  - `stops` is the grid's `FeederStops.find(schedule, index, 200)`;
  - `feeders` is a `Map<String, Feeder>`;
  - `arrivals` is `new FeederArrivals(stops, row -> feeders.getOrDefault(row.person(), Feeder.NONE))`.

  The helpers are:
  - `row(person, facility, queueEntry, state)` builds a `PassengerRow`. Station and route come from the facility id. The service starts 60 s after the entry and ends 2 s later; there is no service for `WAITING_AT_END`. The wait is 60 s.
  - `visit(...)` is as in Task 2.
  - `bus(person, vehicle, left)` puts `new Feeder("feeder", true, Id.createVehicleId(vehicle), left)`.
  - `walk(person)` puts `new Feeder("walk", false, null, NaN)`.

```java
@Test void transferringPersonsCountAtTheVisitOfTheirFeederVehicle() {
	bus("p1", "bus_F_18", 27215); bus("p2", "bus_F_18", 27240); bus("p3", "bus_F_18", 27220); walk("p4");
	bus("p5", "bus_F_19", 27541);                                                          // left after the departure
	feeders.put("p6", new Feeder("Line9", true, Id.createVehicleId("bus_X_1"), 27650));     // a stop outside the radius
	arrivals.accept(row("p1", "cc_AC_A", 27300, BOARDED)); arrivals.accept(row("p2", "cc_AC_A", 27310, BOARDED));
	arrivals.accept(row("p3", "cc_AC_A", 27320, WAITING_AT_END)); arrivals.accept(row("p4", "cc_AC_A", 27330, BOARDED));
	arrivals.accept(row("p5", "cc_AC_A", 27600, BOARDED)); arrivals.accept(row("p6", "cc_AC_A", 27700, BOARDED));
	Result r = arrivals.finish(List.of(visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 3),
		visit("DA", "bus_D_6", "direct", "D", 27000, 27000, 0), visit("FA", "bus_F_19", "feeder", "F", 27510, 27540, 1),
		visit("DC", "bus_D_9", "direct", "D", 30600, Double.NaN, 2)), 1.0);
	assertThat(r.rows()).extracting(ArrivalRow::stopFacility, ArrivalRow::feederStop, ArrivalRow::vehicle, ArrivalRow::transferring)
		.containsExactly(tuple("cc_AC_A", "DA", "bus_D_6", 0), tuple("cc_AC_A", "FA", "bus_F_18", 3),
			tuple("cc_AC_A", "FA", "bus_F_19", 0), tuple("cc_CA_C", "DC", "bus_D_9", 0));
	assertThat(r.rows().get(1).distance()).isEqualTo(Math.sqrt(2900));
	assertThat(r.rows().getLast().departure()).isNaN();
	assertThat(r.rows().getLast().alighting()).isEqualTo(2.0);
	StopDay a = day(r, "cc_AC_A");
	assertThat(a.rows()).containsExactly("feeder", "direct");                               // 2 visits, 1 visit
	assertThat(a.ticks()).extracting(StripTick::row, StripTick::transferring).containsExactly(tuple(1, 0), tuple(0, 3), tuple(0, 0));
	assertThat(a.origins()).containsExactly("feeder", "direct", "other lines", "walk");
	assertThat(a.entries()).extracting(QueueEntry::origin).containsExactly("feeder", "feeder", "feeder", "walk", "feeder", "other lines");
	assertThat(a.entries()).extracting(QueueEntry::boarded).containsExactly(true, true, false, true, true, true);
	assertThat(r.stops()).extracting(s -> s.stop().stop().facilityId().toString())
		.containsExactly("cc_AC_A", "cc_AC_B", "cc_CA_C", "cc_CA_B");
	assertThat(day(r, "cc_AC_B").rows()).isEmpty();
}
@Test void alightingsAreScaledAndCompanionsTransfer() {
	bus("p1", "bus_F_18", 27215); bus("p1#c1", "bus_F_18", 27215);
	arrivals.accept(row("p1", "cc_AC_A", 27300, BOARDED)); arrivals.accept(row("p1#c1", "cc_AC_A", 27300, BOARDED));
	ArrivalRow fa = arrivals.finish(List.of(visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 2)), 0.5).rows().getFirst();
	assertThat(fa.alighting()).isEqualTo(4.0);
	assertThat(fa.transferring()).isEqualTo(2);
	assertThat(new FeederArrivals(stops, row -> Feeder.NONE)
		.finish(List.of(visit("FA", "bus_F_18", "feeder", "F", 27210, 27240, 1)), 0.3).rows().getFirst().alighting())
		.isEqualTo(1 / 0.3);                                                                // written as it comes
}
@Test void aStopThatFeedsBothDirectionsCountsEachApart() {   // Review Focus 1
	FeederArrivals wide = new FeederArrivals(FeederStops.find(schedule, index, 700), row -> feeders.getOrDefault(row.person(), Feeder.NONE));
	feeders.put("q1", new Feeder("Blue Line", true, Id.createVehicleId("tr_1"), 25000));
	feeders.put("q2", new Feeder("Blue Line", true, Id.createVehicleId("tr_1"), 25001));
	wide.accept(row("q1", "cc_AC_B", 25100, BOARDED)); wide.accept(row("q2", "cc_CA_B", 25100, BOARDED));
	Result r = wide.finish(List.of(visit("2a", "tr_1", "Blue Line", "1", 25000, 25010, 2)), 1.0);
	assertThat(r.rows()).filteredOn(x -> x.feederStop().equals("2a")).extracting(ArrivalRow::stopFacility, ArrivalRow::transferring)
		.containsExactly(tuple("cc_AC_B", 1), tuple("cc_CA_B", 1));
}
@Test void moreThanSixLinesFoldIntoOtherLinesInAStableOrder() {
	// visits at FA: a1 ×3, a2 ×3, a3 ×2, a4 ×2, a5, a6, a7 ×1, each with its own vehicle and arrival;
	// iteration1 and iteration2 are two FeederArrivals on the same FeederStops, as two iterations would build them
	// iteration 1: entries from a7 (its vehicle, inside its visit), from line zz (no visit) and on foot, in this order
	StopDay first = day(iteration1.finish(visits, 1.0), "cc_AC_A");
	assertThat(first.rows()).containsExactly("a1", "a2", "a3", "a4", "a5", "a6", "other lines");
	assertThat(first.ticks()).filteredOn(t -> t.row() == 6).singleElement().satisfies(t -> assertThat(t.transferring()).isEqualTo(1));
	assertThat(first.entries()).extracting(QueueEntry::origin).containsExactly("other lines", "other lines", "walk");
	// iteration 2: a new FeederArrivals with the same visits and one entry from a1
	StopDay second = day(iteration2.finish(visits, 1.0), "cc_AC_A");
	assertThat(second.rows()).isEqualTo(first.rows());
	assertThat(second.origins()).containsExactly("a1", "a2", "a3", "a4", "a5", "a6");
}
```

- [x] **Step 2: Run them and see them fail.** Run `./mvnw -o -q test -Dtest=FeederArrivalsTest`. Expected: compilation fails.
- [x] **Step 3: Implement `FeederArrivals`** following the rules above. To count `transferring` cheaply, index B's transit entries by vehicle.
- [x] **Step 4: Run them and see them pass.** Run `./mvnw -o -q test -Dtest=FeederArrivalsTest`. Expected: PASS.
- [x] **Step 5: Commit** with the message `evaluation: match the queue entries to the pt visits`.

---

### Task 5: The CSV and the passengers columns

**Model:** Haiku · **Effort:** `low`

**Files:**
- Modify:
  - `evaluation/CablecarDayWriter.java`;
  - `evaluation/CablecarReportWriter.java`;
  - `analysis/CablecarIterationWriter.java` (one line);
  - the comment "the censored column closes the file" in `analysis/GridAnalysisTest.java`.
- Regenerate: `src/test/resources/cablecar/grid-analysis-outputs.txt`
- Test: `evaluation/CablecarDayWriterTest.java` (add a test), `evaluation/CablecarReportWriterTest.java` (new)

**Interfaces:**
- Consumes: `FeederArrivals.ArrivalRow` (Task 4), `CablecarRideAnalysis.Feeder` and `feederOf(PassengerRow)` (Task 3).
- Produces:
  - `CablecarDayWriter.FEEDER_ARRIVALS_FILE = "cablecar_feeder_arrivals.csv"`.
  - `public static void writeFeederArrivals(List<ArrivalRow> rows, String file, String delimiter)`. Its columns are those of §6.2, in order, and its cells are filled as follows:
    - `distance`: `Math.round`;
    - `arrival`: `Csv.time`;
    - `departure`: `Csv.time`, or empty if NaN;
    - `alighting`: `Csv.number`.
  - `CablecarReportWriter.openPassengers(String file, String delimiter, Function<PassengerRow, Feeder> feeders)`. It replaces the two-argument form, and its columns are `PASSENGER_COLUMNS` plus `feeder`, `feederVehicle` and `feederLeft`, filled as follows:
    - `feeder`: the category;
    - `feederVehicle`: the vehicle, or empty;
    - `feederLeft`: `Csv.number(left)`, so empty for NaN.

- [x] **Step 1: Write the failing tests**

```java
// CablecarDayWriterTest
@Test void feederArrivalsWithACommaDelimiter() throws IOException {   // Review Focus 5
	String file = utils.getOutputDirectory() + CablecarDayWriter.FEEDER_ARRIVALS_FILE;
	CablecarDayWriter.writeFeederArrivals(List.of(
		new ArrivalRow("L1", "AC", "A", "cc_AC_A", "FA", Math.sqrt(2900), "feeder", "F", "bus_F_18", 27210, 27240, 3.0, 3),
		new ArrivalRow("L1", "CA", "C", "cc_CA_C", "DC", 90, "direct", "D", "bus_D_9", 90000, Double.NaN, 2.5, 0)), file, ",");
	assertThat(firstLine(file)).isEqualTo("line,route,station,stopFacility,feederStop,distance,transitLine,transitRoute,"
		+ "vehicle,arrival,departure,alighting,transferring");
	assertThat(parse(file, ",")).extracting(r -> r.get("distance"), r -> r.get("arrival"), r -> r.get("departure"),
			r -> r.get("alighting"), r -> r.get("transferring"))
		.containsExactly(tuple("54", "07:33:30", "07:34:00", "3", "3"), tuple("90", "25:00:00", "", "2.5", "0"));
}
// CablecarReportWriterTest
@Test void thePassengerFileEndsWithTheFeederColumns() throws IOException {
	String file = utils.getOutputDirectory() + CablecarReportWriter.PASSENGERS_FILE;
	Feeder bus = new Feeder("feeder", true, Id.createVehicleId("bus_F_18"), 27215);
	try (PassengerFile out = CablecarReportWriter.openPassengers(file, ",",
			row -> row.person().equals("p1") ? bus : new Feeder("walk", false, null, Double.NaN))) {
		out.accept(row("p1"));
		out.accept(row("p2"));
	}
	assertThat(firstLine(file)).isEqualTo("person,station,route,stopFacility,vehicle,queueEntry,serviceStart,serviceEnd,"
		+ "boarded,cabinDeparture,wait,tripDuration,los,state,censored,feeder,feederVehicle,feederLeft");
	assertThat(parse(file, ",")).extracting(r -> r.get("person"), r -> r.get("feeder"), r -> r.get("feederVehicle"),
			r -> r.get("feederLeft"))
		.containsExactly(tuple("p1", "feeder", "bus_F_18", "27215"), tuple("p2", "walk", "", ""));
}
```

`firstLine` and `parse` read through `IOUtils.getBufferedReader`, which unpacks `.gz`.

- [x] **Step 2: Run them and see them fail.** Run `./mvnw -o -q test -Dtest=CablecarDayWriterTest,CablecarReportWriterTest`. Expected: compilation fails.
- [x] **Step 3: Implement both writers.** In `CablecarIterationWriter.startIteration`, open the passengers file with `rides::feederOf`.
- [x] **Step 4: Run them and see them pass.** Run `./mvnw -o -q test -Dtest=CablecarDayWriterTest,CablecarReportWriterTest,GridAnalysisTest`. Expected: PASS.
- [x] **Step 5: Regenerate the fingerprints on purpose (§6.4)**
  1. Run `./mvnw -o -q test -Dtest=AnalysisOutputInvarianceTest -Dcablecar.outputs.update=true`. It fails on purpose.
  2. Run `./mvnw -o -q test -Dtest=AnalysisOutputInvarianceTest`. Expected: PASS.
  3. Check `git diff src/test/resources/cablecar/grid-analysis-outputs.txt`. Exactly two lines change: the hashes of `ITERS/it.0/0.cablecar_passengers.csv.gz` and `ITERS/it.1/1.cablecar_passengers.csv.gz`.
- [x] **Step 6: Commit** with the message `evaluation: write the feeder arrivals and the feeder columns of the passengers file`. The body says that the passengers fingerprint changes because three columns are appended.

---

### Task 6: The stop chart

**Model:** Opus · **Effort:** `high`

**Files:**
- Create: `evaluation/StopChart.java`
- Modify: `evaluation/ChartStyle.java`
- Test: `evaluation/StopChartTest.java`

**Interfaces:**
- Consumes:
  - `FeederArrivals.StopDay`, `StripTick`, `QueueEntry` (Task 4);
  - `FeederStops` (Task 1);
  - `StationEvaluation` (its `measures()`, `meanWait()`, `maxWait()`, `peakHourStartMinute()`);
  - `CablecarSpecification` (station names; route `firstDeparture`, `lastDeparture`, `headwaySeconds`);
  - `RouteTemplate.capacity()`, and `stops().getLast().arrivalOffset()` as the route's travel time;
  - `AnalysisSettings` (`waitBoundsMinutes`, `peakWindowMinutes`).
- Produces:

```java
// ChartStyle (package-private)
static final Color[] PALETTE;      // #2a78d6 #eb6834 #1baf7a #eda100 #e87ba4 #008300 #6250d6 #e34948, in this order
static final Color SURFACE, INK, INK_SECONDARY, GRIDLINE, AXIS, LIGHT_GRAY, MID_GRAY, BAND;
		// #fcfcfb #0b0b0b #52514e #e1e0d9 #c3c2b7 #c3c2b7 #a8a69e #f0efea
static NumberFormat clock();       // hours as HH:MM: minutes = floor(hours × 60 + 1e-9), hours above 24 kept
static void saveWithLogo(JFreeChart chart, String file, int width, int height);  // ChartUtil wrapper, logo, saveAsPng; failures logged
// StopChart
public static final int WIDTH = 1024, HEIGHT = 1120;
/** Draws the day view of every StopDay and the peak view of those with queue entries; a failure is logged per file. */
public static void write(int iteration, CablecarSpecification spec, FeederStops feederStops, List<StopDay> days,
		List<StationEvaluation> evaluations, AnalysisSettings settings, Function<String, String> iterationFile)
static String dayFile(String lineId, String routeId, String stationId)     // cablecar_stop_<line>_<route>_<station>.png
static String peakFile(String lineId, String routeId, String stationId)    // cablecar_stop_peak_<line>_<route>_<station>.png
static double[] daySpanHours(Route route, RouteTemplate template)  // {floor(first/3600), ceil((last + travel)/3600)}, at least 1 h
static double[] peakSpanHours(int peakStartMinute, int windowMinutes)      // window plus a third of it on each side
static String title(int iteration, String lineId, String stationName, String towardsName, String stationId, String routeId,
		boolean peak)
static String subtitle(int boardings, double meanWaitSeconds, double maxWaitSeconds, int maxWaiting, int capacity,
		double headwaySeconds)
static List<StripTick> labelled(List<StripTick> ticks, boolean peak, double fromHours, double toHours)
static int losMarkers(List<Double> waitBoundsMinutes, double longestMinutes)   // how many bounds lie at or below the longest wait
static double capacityPerBin(int capacity, double headwaySeconds, int binMinutes)
static String capacityLabel(double places, int binMinutes)
static String legendLabel(String origin, StopDay day)              // "from <line>", "from other lines", "on foot", or the mode
static boolean legendRight(double[] valuesPerBin)                  // the spike's emptierRight
```

**How to build it.** Port `Spike2.v2` and the helpers it calls:
- `combined`, `panel`, `values`, `axisStyle`, `bars`, `legend` and `dashed`;
- `pointAtMax`, `peakBands`, `chart` and `save`;
- `Clock` becomes `ChartStyle.clock`;
- `boarded`, `capacity`, `binned`, `addBins` and `per`;
- `queuePanel`, without its LOS branch.

Leave out `v1`, `v3`, `losGrade`, `queueEntered` and all CSV reading. Replace the spike's static fields with the inputs above. Keep the spike's chrome as it is, because it is §8's:
- the surface background, no plot outline, and solid 1px gridlines;
- bars with a 1px surface outline, flat paint and no shadows;
- the fonts and text colors;
- legends and marker labels on a slightly transparent surface.

Where the spec differs from the spike, follow the spec:
- **Spans.** The day span comes from `daySpanHours` with hourly ticks; the peak span from `peakSpanHours` with 15-min ticks. The x axis is in hours and labeled "time of day".
- **Palette.** It has eight slots, used as in Decision 6.
  - Ticks without transfers are `LIGHT_GRAY`.
  - "Other lines" and the mean wait are `MID_GRAY`.
- **Peak band.** It covers [peak start, peak start + `peakWindowMinutes`] and is labeled "peak hour HH:MM to HH:MM" in the queue panel. It is drawn only if `day.entries()` is not empty, and so is the peak view.
- **Strip:**
  - rows come from `day.rows()`, with the first row at the bottom;
  - tick heights scale with the day's largest `transferring`;
  - `labelled` picks the direct labels;
  - the note is "one tick per arrival; height = persons transferring to this stop";
  - a stop with no feeder stops gets "no pt stop within <radius> m" instead, the radius written by `Csv.number`.
- **Demand:**
  - bins are 5 min (day view) or 1 min (peak view), stacked in `day.origins()` order;
  - the boarded line counts `QueueEntry.serviceStart` of the boarded entries;
  - the capacity marker uses `capacityPerBin` and `capacityLabel`;
  - the y axis is labeled "entering the queue per 5 min" or "entering the queue per min" and reaches the marker (Decision 5).
- **Legend labels** come from `legendLabel`: "from <line>" for a line of `day.rows()`, "from other lines", "on foot" for `walk`, and the mode name otherwise.
- **Queue:** `MinuteStats.maxWaiting` per minute, labeled "z waiting at HH:MM" at the first maximum inside the view.
- **Wait:**
  - 5-min bins in both views, with gaps where nobody entered;
  - the longest wait (all entries) in ink, the mean (boarded entries) in mid gray (Decision 4);
  - the first `losMarkers(...)` LOS markers, labeled "LOS B from 5 min" and so on;
  - the label "longest y min at HH:MM" (Decision 8).
- **Title and subtitle** come from `title` and `subtitle` with the evaluation's values. A missing evaluation for a stop logs a warning and skips that stop.

- [x] **Step 1: Write the failing tests.** `hex(Color)` gives `#rrggbb`.

```java
@Test void paletteAndChrome() {
	assertThat(Arrays.stream(ChartStyle.PALETTE).map(StopChartTest::hex)).containsExactly("#2a78d6", "#eb6834", "#1baf7a",
		"#eda100", "#e87ba4", "#008300", "#6250d6", "#e34948");
	assertThat(Stream.of(ChartStyle.SURFACE, ChartStyle.INK, ChartStyle.INK_SECONDARY, ChartStyle.GRIDLINE, ChartStyle.AXIS,
			ChartStyle.LIGHT_GRAY, ChartStyle.MID_GRAY, ChartStyle.BAND).map(StopChartTest::hex))
		.containsExactly("#fcfcfb", "#0b0b0b", "#52514e", "#e1e0d9", "#c3c2b7", "#c3c2b7", "#a8a69e", "#f0efea");
}
@Test void clock() {   // Review Focus 5
	assertThat(ChartStyle.clock().format(7 + 37 / 60.0)).isEqualTo("07:37");
	assertThat(ChartStyle.clock().format(482.5 / 60)).isEqualTo("08:02");
	assertThat(ChartStyle.clock().format(8.0)).isEqualTo("08:00");
	assertThat(ChartStyle.clock().format(25.5)).isEqualTo("25:30");
}
@Test void spansTitleAndSubtitle() {
	// specRoute("AC") is the grid spec's Route AC; boardingStops().getFirst() is cc_AC_A, whose template is route AC
	assertThat(StopChart.daySpanHours(specRoute("AC"), stops.boardingStops().getFirst().route()))
		.containsExactly(6.0, 11.0);                                        // 06:00 to 10:00 plus the ride to C
	assertThat(StopChart.peakSpanHours(457, 60)).containsExactly(437 / 60.0, 537 / 60.0);
	assertThat(StopChart.peakSpanHours(457, 45)).containsExactly(442 / 60.0, 517 / 60.0);
	assertThat(StopChart.title(100, "L1", "Middle", "South", "M", "NS", false))
		.isEqualTo("Cable car L1: Middle towards South (M, NS), pt arrivals, demand, queue and wait, it.100");
	assertThat(StopChart.title(100, "L1", "Middle", "South", "M", "NS", true))
		.isEqualTo("Cable car L1: Middle towards South (M, NS), pt arrivals, demand, queue and wait, peak hour, it.100");
	assertThat(StopChart.subtitle(690, 143.30747788757333, 945, 32, 2, 60)).isEqualTo(
		"690 boardings  ·  mean wait 2.4 min  ·  longest 15.8 min  ·  up to 32 waiting  ·  cabins of 2 places every 60 s");
	assertThat(StopChart.subtitle(0, Double.NaN, Double.NaN, 0, 10, 12)).isEqualTo(
		"0 boardings  ·  mean wait n/a  ·  longest n/a  ·  up to 0 waiting  ·  cabins of 10 places every 12 s");
	assertThat(StopChart.dayFile("L1", "NS", "M")).isEqualTo("cablecar_stop_L1_NS_M.png");
	assertThat(StopChart.peakFile("L1", "NS", "M")).isEqualTo("cablecar_stop_peak_L1_NS_M.png");
}
@Test void directLabelsMarkersCapacityAndLegendSide() {
	List<StripTick> ticks = List.of(new StripTick(25000, 0, 8), new StripTick(25300, 0, 5), new StripTick(25600, 0, 3),
		new StripTick(25900, 0, 2), new StripTick(26200, 1, 4), new StripTick(26500, 1, 4), new StripTick(26800, 1, 1),
		new StripTick(27100, 2, 2));
	assertThat(StopChart.labelled(ticks, false, 6, 21)).extracting(StripTick::arrival)
		.containsExactlyInAnyOrder(25000.0, 25300.0, 26200.0, 26500.0);    // day: the two largest of a row, at least 3
	assertThat(StopChart.labelled(ticks, true, 25200 / 3600.0, 27200 / 3600.0)).extracting(StripTick::arrival)
		.containsExactlyInAnyOrder(25300.0, 25600.0, 25900.0, 26200.0, 26500.0, 27100.0);  // peak: every tick in view with at least 2
	List<Double> bounds = List.of(5.0, 10.0, 15.0, 20.0, 30.0);
	assertThat(StopChart.losMarkers(bounds, 15.75)).isEqualTo(3);
	assertThat(StopChart.losMarkers(bounds, 4.9)).isZero();
	assertThat(StopChart.losMarkers(bounds, 30.0)).isEqualTo(5);
	assertThat(StopChart.capacityPerBin(2, 60, 5)).isEqualTo(10.0);
	assertThat(StopChart.capacityPerBin(2, 60, 1)).isEqualTo(2.0);
	assertThat(StopChart.capacityLabel(10, 5)).isEqualTo("capacity 10 places per 5 min");
	assertThat(StopChart.capacityLabel(2, 1)).isEqualTo("capacity 2 places per min");
	assertThat(StopChart.capacityLabel(40 / 3.0, 5)).isEqualTo("capacity 13.3 places per 5 min");
	assertThat(StopChart.legendRight(new double[] {9, 0, 0, 0, 0, 0, 0, 0, 0, 1})).isTrue();
	assertThat(StopChart.legendRight(new double[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 7})).isFalse();
	// a StopDay with rows [feeder, direct] (§11: walk only gives "on foot")
	assertThat(Stream.of("feeder", "other lines", "walk", "bike").map(o -> StopChart.legendLabel(o, a)))
		.containsExactly("from feeder", "from other lines", "on foot", "bike");
}
@Test void dayAndPeakViewsAreDrawnHeadless() throws IOException {
	// the grid's FeederStops (radius 200) and three hand-built StopDays:
	//  cc_AC_A: rows [feeder, direct], ticks at 27000 (row 1, 0) and 27210 (row 0, 7), origins [feeder, direct, walk],
	//           7 boarded entries from feeder at 27300–27330, 2 on foot, 1 WAITING_AT_END
	//  cc_AC_B: no feeder stops, no ticks, no entries
	//  cc_CA_C: feeder stop DC but no visits (no rows, no ticks), origins [walk], 2 entries on foot
	// evaluations: CablecarEvaluator.evaluate on measures of A/AC and C/CA with minutes 450–470 (queue entries, maxWaiting)
	// and of B/AC without minutes, as CablecarChartsTest.measures builds them
	StopChart.write(3, spec, stops, days, evaluations, AnalysisSettings.DEFAULTS, name -> dir + "3." + name);
	for (String file : List.of("cablecar_stop_L1_AC_A", "cablecar_stop_peak_L1_AC_A", "cablecar_stop_L1_AC_B",
			"cablecar_stop_L1_CA_C", "cablecar_stop_peak_L1_CA_C")) {
		BufferedImage png = ImageIO.read(new File(dir + "3." + file + ".png"));
		assertThat(png.getWidth()).isEqualTo(1024);
		assertThat(png.getHeight()).isEqualTo(1120);
	}
	assertThat(new File(dir + "3.cablecar_stop_peak_L1_AC_B.png")).doesNotExist();   // no queue entries, on purpose
}
@Test void aStopWithoutItsEvaluationIsSkippedWithAWarning() {
	StopChart.write(4, spec, stops, days, List.of(), AnalysisSettings.DEFAULTS, name -> dir + "4." + name);   // no exception
	assertThat(new File(dir + "4.cablecar_stop_L1_AC_A.png")).doesNotExist();
}
```

- [x] **Step 2: Run them and see them fail.** Run `./mvnw -o -q test -Dtest=StopChartTest`. Expected: compilation fails.
- [x] **Step 3: Implement `ChartStyle`'s additions and `StopChart`** following the port described above.
- [x] **Step 4: Run them and see them pass.** Run `./mvnw -o -q test -Dtest=StopChartTest,CablecarChartsTest`. Expected: PASS.
- [x] **Step 5: Look at the PNGs.** Open `3.cablecar_stop_L1_AC_A.png` and `3.cablecar_stop_peak_L1_AC_A.png` next to the mockups. Check:
  - the layout and the panel weights 2/3/3/2;
  - the colors by role;
  - one legend per panel, and none in the queue panel;
  - the direct labels;
  - the dashed capacity and LOS markers;
  - the peak band behind every panel;
  - the logo.
- [x] **Step 6: Commit** with the message `evaluation: draw the stop chart`.

---

### Task 7: Wiring into the live run and the reanalysis

**Model:** Sonnet · **Effort:** `high`

**Files:**
- Modify: `analysis/CablecarIterationWriter.java`, `analysis/CablecarAnalysisListener.java`, `CablecarModule.java`, `analysis/CablecarReanalysis.java`
- Regenerate: `src/test/resources/cablecar/grid-analysis-outputs.txt`
- Test: `analysis/GridStopChartTest.java` (new); `analysis/GridKpiTest.java` and `analysis/CablecarReanalysisTest.java` (extend)

**Interfaces:**
- Consumes: everything above.
- Produces:

```java
public CablecarIterationWriter(CablecarEventsAnalysis analysis, CablecarRideAnalysis rides,
		CablecarOperationAnalysis operation, CablecarTrajectoryExporter trajectories, FeederVisitAnalysis visits,
		CablecarSpecification spec, CostAnalysis costs, String delimiter, Files files, AnalysisSettings settings,
		double sampleSize)
```

The wiring follows §7 and §9:
1. **`CablecarModule.installAnalysis`** binds `FeederVisitAnalysis` as a singleton and as an event handler, like the other analyses.
2. **`CablecarAnalysisListener`** injects `FeederVisitAnalysis` and passes `ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getSampleSize()`.
3. **`CablecarReanalysis`** creates `new FeederVisitAnalysis(index, scenario)`, adds it to the events manager, and passes `group.getSampleSize()`.
4. **`startIteration`:**
   - start `visits` in every iteration;
   - when `writing`, create a `FeederArrivals(visits.feederStops(), rides::feederOf)` and add it to the passenger-row sink, next to `WaitBins` and with or without the passengers file.
5. **`finishIteration`,** when `writing`:
   - after the cost files, `arrivals.finish(visits.finish(), sampleSize)`;
   - then `CablecarDayWriter.writeFeederArrivals` to `files.iteration(iteration, FEEDER_ARRIVALS_FILE)`;
   - if `charts`, `StopChart.write(...)` right after `CablecarCharts.writeDayCharts`.
6. **Javadoc:** the class comments of the writer, the listener and the module name the new CSV and the stop charts. The day files are now seven.

- [x] **Step 1: Write the failing tests.** The helpers `parse`, `iterationFile`, `sum` and `sumColumn` are those of `GridKpiTest`; copy them into the new class. `accessRides(file, facility, category)` sums `rides` over the `access` rows of `cablecar_transfers.csv`. `queueEntries(file, station, route)` sums `queueEntries` of `cablecar_queue_per_minute.csv`.

```java
// GridStopChartTest: createConfig(utils.getOutputDirectory() + "feeder", "grid-cablecar.xml"), createScenario, the t14
// population, SimulationRun.run(scenario, new CablecarModule()): one iteration
@Test void aBusFeederAtValley() throws IOException {
	List<CSVRecord> atA = parse(iterationFile("feeder", 0, "cablecar_feeder_arrivals.csv"), ";").stream()
		.filter(r -> r.get("stopFacility").equals("cc_AC_A")).toList();
	assertThat(atA).extracting(r -> r.get("feederStop")).containsOnly("DA", "FA");
	assertThat(atA).filteredOn(r -> r.get("feederStop").equals("FA")).isNotEmpty().allSatisfy(r -> {
		assertThat(r.get("transitLine")).isEqualTo("feeder");
		assertThat(r.get("distance")).isEqualTo("54");
		assertThat(r.get("departure")).isNotEmpty();                  // core departs at a route's last stop too
	});
	assertThat(parse(iterationFile("feeder", 0, "cablecar_feeder_arrivals.csv"), ";")).extracting(r -> r.get("stopFacility"))
		.doesNotContain("cc_AC_B", "cc_CA_B");                         // no pt stop within 200 m of B
	List<CSVRecord> passengers = parse(iterationFile("feeder", 0, "cablecar_passengers.csv.gz"), ";").stream()
		.filter(r -> r.get("stopFacility").equals("cc_AC_A")).toList();
	List<CSVRecord> byPt = passengers.stream().filter(r -> !r.get("feederVehicle").isEmpty()).toList();
	// §9: the transferring persons are the queue entries with a transit-line feeder, boarded or not …
	assertThat(atA.stream().mapToInt(r -> Integer.parseInt(r.get("transferring"))).sum()).isEqualTo(byPt.size()).isEqualTo(7);
	// … restricted to those who boarded, the rides with a transit-line access …
	assertThat(byPt.stream().filter(r -> r.get("state").equals("BOARDED")).count())
		.isEqualTo(accessRides(iterationFile("feeder", 0, "cablecar_transfers.csv"), "cc_AC_A", "feeder"));
	// … and the demand panel's entries are the stop's queue entries
	assertThat(passengers).hasSize(queueEntries(iterationFile("feeder", 0, "cablecar_queue_per_minute.csv"), "A", "AC"));
	assertThat(byPt).allSatisfy(r -> {
		assertThat(r.get("feeder")).isEqualTo("feeder");
		assertThat(r.get("feederVehicle")).startsWith("bus_F_");
		assertThat(Double.parseDouble(r.get("feederLeft"))).isLessThan(Double.parseDouble(r.get("queueEntry")));
	});
	for (String stop : List.of("L1_AC_A", "L1_AC_B", "L1_CA_C", "L1_CA_B")) {
		BufferedImage png = ImageIO.read(new File(iterationFile("feeder", 0, "cablecar_stop_" + stop + ".png")));
		assertThat(png.getWidth()).isEqualTo(1024);
		assertThat(png.getHeight()).isEqualTo(1120);
	}
	assertThat(new File(iterationFile("feeder", 0, "cablecar_stop_peak_L1_AC_A.png"))).exists();
	for (String stop : List.of("L1_AC_B", "L1_CA_C", "L1_CA_B")) {
		assertThat(new File(iterationFile("feeder", 0, "cablecar_stop_peak_" + stop + ".png"))).doesNotExist();
	}
}
// GridKpiTest.outputSwitchesLeaveTheirFilesOut: the CSV does not depend on writePassengerFile
//   .contains("0.cablecar_stations.csv", "0.cablecar_waits.csv", "0.cablecar_feeder_arrivals.csv")
// CablecarReanalysisTest: FILES_PER_ITERATION becomes 14 (its comment: the seven day CSVs), a sumColumn helper as in
// GridKpiTest, and
@Test void aBusFeederGivesTheSameFeederArrivals() throws IOException {
	Path run = liveFeederRun("feeder");      // grid-cablecar.xml, the t14 population, iterations 0 and 1, events in both,
	                                         // cablecar.xml written as liveRun does
	Path out = Path.of(utils.getOutputDirectory(), "re-feeder");
	CablecarReanalysis.reanalyse(run, List.of(0, 1), out);
	assertThat(compare(run, out, "")).isEqualTo(OVER_ITERATION.size() + 2 * FILES_PER_ITERATION);
	assertThat(sumColumn(out.resolve("it.1/1.cablecar_feeder_arrivals.csv").toString(), "transferring")).isEqualTo(7);
}
```

- [x] **Step 2: Run them and see them fail.** Run `./mvnw -o -q test -Dtest=GridStopChartTest,CablecarReanalysisTest`. Expected: FAIL, because the files are missing.
- [x] **Step 3: Implement the wiring.**
- [x] **Step 4: Run them and see them pass.** Run `./mvnw -o -q test -Dtest=GridStopChartTest,GridKpiTest,CablecarReanalysisTest,GridAnalysisTest`. Expected: PASS. `graphsOffWritesCsvsButNoCharts` and `writeAnalysisIntervalZeroWritesTheHistoryButNoAnalysisFiles` stay green unchanged, and they now cover the stop charts and the CSV as well.
- [x] **Step 5: Regenerate the fingerprints on purpose.** Run the two commands of Task 5 Step 5. The diff adds exactly two lines, `ITERS/it.0/0.cablecar_feeder_arrivals.csv` and `ITERS/it.1/1.cablecar_feeder_arrivals.csv`, and changes nothing else.
- [x] **Step 6: Commit** with the message `analysis: write the feeder arrivals and the stop charts in every analysis iteration`. The body explains the fingerprint lines.

---

### Task 8: Documentation

**Model:** Sonnet · **Effort:** `medium`

**Files:**
- Modify: `docs/analysis.md`, `docs/configuration.md`, `docs/internals/3-analysis-and-kpis.md`

**`docs/analysis.md` (§12):**
1. **"Files":** the per-iteration files now hold seven day files.
2. **"One day in detail":** its opening sentence names seven files, the six line charts and two charts per boarding stop.
3. **New `### cablecar_feeder_arrivals.csv`:**
   - the column table of §6.2;
   - the feeder-stop rule of §5 (the router's transfer radius, `transitRouter.maxBeelineWalkConnectionDistance`);
   - the visit and transferring rules, including censored entries;
   - the full-population rule of §9: alightings scaled by 1 / `cablecar.sampleSize` and not rounded, companions with their agent's feeder, so `transferring` can exceed `alighting` in a sample;
   - the three consistency rules of §9.
4. **`cablecar_passengers.csv.gz`:** three rows for `feeder`, `feederVehicle` and `feederLeft` (§6.3). `censored` is no longer the last column.
5. **"The `unknown` categories":** a queue entry without an open trip has the feeder `unknown`.
6. **New `### The stop chart`** under "Charts of one day":
   - the two file names, the 1024 × 1120 size, and when the peak view is missing;
   - the four panels and how to read them: a tick per pt arrival with its transferring persons; where the bars rise above the capacity marker, the queue grows, and the waits follow;
   - the bins, the shown lines and the "other lines" fold, the colors by role and the peak band.
7. **"Re-analysing a finished run":** the reanalysis writes the new CSV and the stop charts too.

**`docs/configuration.md`:** in the table "Other MATSim settings", the row of `transitRouter.maxBeelineWalkConnectionDistance` gets one more sentence: it is also the radius of the feeder stops of the stop charts and `cablecar_feeder_arrivals.csv`, which add no parameter.

**`docs/internals/3-analysis-and-kpis.md`:**
- "Classes at a glance" gets rows for `FeederStops`, `FeederVisitAnalysis`, `FeederArrivals` and `StopChart`.
- The passengers column list gets the three columns.
- Section 10 now names seven day files.
- Section 11 mentions the stop chart and the spike as its origin.

The docs follow the style of the existing pages: plain English, one claim per sentence, tables for columns, and no marketing words.

- [x] **Step 1: Write the sections.**
- [x] **Step 2: Check the names against the code.** Every file, column and label in the new text must appear in `CablecarDayWriter`, `CablecarReportWriter`, `FeederArrivals` or `StopChart`. Check this with `grep`.
- [x] **Step 3: Run the docs test.** Run `./mvnw -o -q test -Dtest=ConfigurationDocsTest`. Expected: PASS, since no parameter was added.
- [x] **Step 4: Commit** with the message `docs: describe the stop chart and the feeder arrivals`.

---

### Task 9: Acceptance on the stress run (manual)

**Model:** Sonnet · **Effort:** `medium`

This checks §11, "Acceptance on the stress run". The run is read only; every output goes to `target/acceptance/`.

- [x] **Step 1: Build the runner jar.** Run `./mvnw -o -q -Prunner -DskipTests package`. Expected: `target/cablecar-2.0.0-SNAPSHOT-runner.jar` exists.
- [x] **Step 2: Re-analyse iteration 100.** Run in the background; it reads a 120 MB events file:

```bash
"$JAVA_HOME/bin/java" -Xmx8g -cp target/cablecar-2.0.0-SNAPSHOT-runner.jar \
	org.matsim.contrib.cablecar.analysis.CablecarReanalysis \
	--run "C:/Users/bienzeisler/Documents/GitHub/matsim-siouxfalls-cablecar-runs/output/v2/mdg-stress" \
	--iterations 100 --out target/acceptance/mdg-stress
```

Expected: the log ends with `iteration 100 re-analysed`, and `target/acceptance/mdg-stress/it.100/` holds:
- `mdg-stress.100.cablecar_feeder_arrivals.csv`;
- `mdg-stress.100.cablecar_stop_L1_NS_M.png`;
- `mdg-stress.100.cablecar_stop_peak_L1_NS_M.png`.

- [x] **Step 3: Check the contrib's own evaluation of stop M, route NS. These must match exactly.**
  - Row `M;NS` of `mdg-stress.100.cablecar_stations.csv`:
    - `boardings` 690;
    - `maxWaiting` 32;
    - `waitMax` 945 (15.8 min);
    - `peakHourStart` 457 (peak hour 07:37 to 08:37).
  - `cablecar_queue_per_minute.csv`: minute 482 (08:02) is the first with `maxWaiting` 32.
  - The day chart's subtitle reads `690 boardings  ·  mean wait 2.4 min  ·  longest 15.8 min  ·  up to 32 waiting  ·  cabins of 2 places every 60 s`.
  - The queue label reads `32 waiting at 08:02`, and the band label `peak hour 07:37 to 08:37`.
- [x] **Step 4: Check the transfers.** Look at the rows with `stopFacility` `cc_NS_M` in the new CSV:
  - **Spike's matching (±3 min):** the `Line3` visits arriving at 07:38, 07:43 and 07:49 show `transferring` 5, 6 and 8. A small difference is possible because the new code matches by the visit's own arrival and departure. Explain any difference in the PR.
  - **Consistency (§9):** the feeder stops are the two bus stops 3 to 16 m away (`distance`). Σ `transferring` is 398 (`Line3` 279, `Line3_r` 119). These are the `access` rides of `cc_NS_M` with a transit line in the run's own `ITERS/it.100/mdg-stress.100.cablecar_transfers.csv`; nobody was censored (`censored` 0). A different sum means that a transfer came from outside the 300 m radius; name its stop in the PR.
  - **Passengers file:** in `mdg-stress.100.cablecar_passengers.csv.gz`, the rows of `cc_NS_M` have `feeder` `Line3` 279 times, `Line3_r` 119 times and `walk` 292 times.
- [x] **Step 5: Compare the PNGs with the mockups.** Put the two PNGs next to `docs/superpowers/specs/img/2026-11-03-stop-chart-day.png` and `docs/superpowers/specs/img/2026-11-03-stop-chart-peak.png`. They must agree in layout, colors, labels and numbers. The only differences allowed are those that the spec or the Decisions above prescribe, such as the subtitle without the rope speed. Note every value and every difference for the PR description (Task 10).
- [x] **Step 6: Add the day chart to the docs (designer's call, §12).**
  - Copy `mdg-stress.100.cablecar_stop_L1_NS_M.png` to `docs/img/stop-chart-siouxfalls-stress.png`.
  - Show it in the "The stop chart" section of `docs/analysis.md`, with one sentence naming the run: Sioux Falls, line L1, 2-seat cabins every 60 s, iteration 100.
  - Commit with the message `docs: add the stop chart of the Sioux Falls stress run`.

---

### Task 10: Push and open the PR (only after the owner says so)

**Model:** Haiku · **Effort:** `low`

- [ ] **Step 1: Ask the owner** whether to push `feat/feeder-chart` and open the PR against `main`. Wait for an explicit yes. Without it, stop here.
- [ ] **Step 2: Push.** Run `git push -u origin feat/feeder-chart`.
- [ ] **Step 3: Open the PR.** Write the body to a scratch file and run:

```bash
gh pr create --repo TUBS-IVS/matsim-cablecar --base main --head feat/feeder-chart \
	--title "Stop chart: pt arrivals, transfers, queue and wait per boarding stop" --body-file <scratch file>
```

The body holds:
- what the branch adds (§6);
- the two fingerprint changes (§6.4);
- the acceptance values of Task 9, with every difference explained.

It ends with `🤖 Generated with [Claude Code](https://claude.com/claude-code)`.

- [ ] **Step 4: Switch Auto-fix on.** Call `mcp__ccd_pr__set_monitor` with the PR URL and `auto_fix` and `address_comments` true. If the app refuses, say so in one sentence and do not ask again.
- [ ] **Step 5: Let CI decide.** CI on the PR is the verify gate. Fix every failure in the branch and push.

---

### Task 11: Final whole-branch review

**Model:** Fable · **Effort:** `xhigh`

- [ ] **Step 1: Review the whole branch on Fable.** The review covers:
  - `git diff main...feat/feeder-chart` against the spec and this plan;
  - correctness of the matching and the scaling;
  - the tests of the Review Focus;
  - the anti-goals of §2.3;
  - the acceptance PNGs against the mockups.
- [ ] **Step 2: Fix every finding in the branch, minor ones too.** Run the affected tests with `./mvnw -o -q test -Dtest=...`, push, and let CI decide. Answer review comments with `Fixed in <sha>:` or `Rejected: <reason>`.
- [ ] **Step 3: Give the owner the merge command,** for example `gh pr merge <number> --repo TUBS-IVS/matsim-cablecar --merge`. Merging is the owner's action.
