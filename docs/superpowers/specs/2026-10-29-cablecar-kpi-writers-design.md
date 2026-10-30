# Cable car KPI writers: Design

- **Date:** 2026-10-29
- **Status:** draft for the owner's review; builder check done
- **Builds on:** [v1 design](2026-10-28-cablecar-v1-design.md), §7 (analysis) and §8 (geometry)
- **Mockups:** drawn with MATSim's own chart classes from the older Sioux Falls run (line W–M–E, iteration 100). They are on a private page the owner has seen. §8 describes their look in words.

Markers: **(decided)** means the owner decided it. **(designer's call)** means the designer chose it and the owner can still change it. Everything else follows from those two or from MATSim's conventions.

## 1. Intent

After a run, the owner wants to see how the cable car performed without starting Python:

- how many people ride and where they come from,
- whether they transfer to and from buses,
- which mode they used before,
- how long they wait, against Flesser's level of service,
- how full the line gets against its capacity,
- what the operation costs in cabin-km.

MATSim answers these questions for the whole run with files like `modestats.csv`/`.png`, `scorestats` and DRT's `drt_customer_stats_<mode>.csv`. The cable car contrib should do the same: a CSV and a chart over the iterations, which shows whether demand has settled, and per-iteration files with charts for a closer look at one day.

Why now: the next Sioux Falls runs will use 6-seat cabins and a configuration in which people actually wait. The owner wants these KPIs in place first, to judge and tune those runs. The configuration change itself is not part of this work.

## 2. Goals, non-goals, anti-goals

### 2.1 Goals

- The 17 outputs of §6, as shown in the mockups **(decided)**: seven over-iteration CSVs and charts (§6.1) and eight per-iteration files with six charts (§6.2).
- Flesser's measures (LOS A–F, waiting area, waits of 20 min or more) appear in the over-iteration history and in the charts **(decided)**.
- A mode-shift KPI: for each cable car trip, the mode of the same trip in the first iteration of the run **(decided: iteration 0 as the baseline, with a note in the docs and in the chart)**.
- Everything follows MATSim's conventions: `OutputDirectoryHierarchy`, `global.defaultDelimiter`, `controller.createGraphsInterval`, `event.isLastIteration()`.
- Every label in the files and charts is in English **(decided)**.

### 2.2 Non-goals

- **SimWrapper dashboard.** It is a second step: a small optional add-on module, built only when the owner asks **(decided)**. See §14.
- **The Python figures.** The dark neon figures in `scripts/figures/` stay for the docs and are not replaced **(decided)**.
- **A with/without comparison** against a separate run without the cable car. It is later work (§14). The mode-shift KPI uses the first iteration instead **(decided)**.
- **Changing the Sioux Falls example** (cabins, headway, windows). The owner wants to agree on that separately, after the KPIs.

### 2.3 Anti-goals

- **Influencing the simulation.** The new analysis only observes events, like the v1 analysis.
- **Heavy dependencies.** Charts use MATSim core's chart classes (JFreeChart 1.5.6, already part of core). No new library.
- **A misleading KPI without its caveat.** The mode-shift KPI counts every change since the first iteration, including the run's own relaxation. The chart and the docs say so (§6.1, §13).
- **Breaking the documentation's figures.** The existing analysis files keep their names, columns and compression (§6.3), because `scripts/figures/` reads them.
- **A chart that stops a run.** A failure to draw a chart is logged and the run goes on.

## 3. Constraints

- MATSim 2026.0, JDK 25, the SBB deterministic engine with the contrib's stop handler, SwissRailRaptor; see the v1 design §3.
- Build: `./mvnw -o verify` must stay green, offline.
- The repository stays private. No matsim-libs PR.
- This work does not touch `docs/img/`, `scripts/figures/`, `README.md` or `docs/siouxfalls-cablecar-first-line.md`. Another session maintains them.
- The analysis runs in every iteration. Its state is cleared by `startIteration`, not by `reset` (as in v1).

## 4. Owner decisions (2026-10-29)

1. CSV and PNG in MATSim style go directly into the contrib, without heavy extra dependencies. Charts use `org.matsim.core.utils.charts`.
2. The Python figures stay for the docs.
3. SimWrapper is a later, optional add-on module.
4. This work is its own PR against `main`.
5. The over-iteration history and the charts are wanted ("das wäre super"), Flesser's measures included.
6. The charts look like MATSim's own PNGs: the same chart classes, MATSim logo, gray plot background.
7. All labels in English.
8. A mode-shift KPI is added: where do the cable car riders come from (car, walk, bus)? The baseline is the first iteration of the same run, with a clear note in the chart and the docs.
9. The mockups' 17 outputs are the scope.

## 5. Definitions

These definitions apply to every file. Times are seconds unless a column says otherwise.

- **Line, route, facility.** As in v1: a line has routes (one per direction); each route stop is one stop facility, that is one station and direction.
- **Ride.** One person entering a cable car cabin at a facility. A ride is counted where v1 counts a boarding (`PersonEntersVehicleEvent` matched to the person's queue episode). The rides of a line therefore equal the sum of `boardings` of its facilities in `cablecar_stations.csv`. The ride ends with the person's `PersonLeavesVehicleEvent`. The alighting facility is the facility at which the cabin last arrived (`VehicleArrivesAtFacilityEvent`). A ride still on board at the end of the iteration has no alighting facility: `cablecar_od.csv` lists it with the station `unknown` and no passenger-km.
- **Trip.** From the end of an activity that is not a stage activity to the start of the next one, as in v1 §7.2. The **trip index** is the person's count of non-stage activity ends in the iteration (1 for the first trip).
- **Transit ride.** A person who is not a transit driver enters a transit vehicle. The vehicle's transit line comes from the vehicle's most recent `TransitDriverStartsEvent`. The drivers are the `driverId`s of those events. SBB's `SBBTransitDriverAgent` extends core's `TransitDriverAgentImpl`, which emits the event; the builder verifies this in the grid test. If the event is missing, the schedule's departure-to-vehicle mapping is the fallback, because this contrib and the Sioux Falls schedule use one vehicle per departure.
- **Pt trip.** A trip with at least one transit ride. **Cable car trip of a line:** a trip with at least one ride on that line.
- **Access and egress category of a ride.** The transit line of the nearest transit ride before the ride (access) or after it (egress) within the same trip. If there is none, the leg mode of the leg directly before (access) or after (egress) the ride, for example `walk`. If the trip is still open at the end of the iteration, the egress is `unknown`. A category is the transit line id as it is in the schedule. Sioux Falls models the reverse direction of a bus line as its own line, so `Line3` and `Line3_r` appear separately **(designer's call)**.
- **Transfer share.** The share of rides whose access or egress category is a transit line. In Sioux Falls these lines are buses. The KPI counts every other transit line, so it also works where the cable car meets trams or trains **(designer's call)**.
- **Transfer share of a facility** (`cablecar_station_stats.csv`). It counts the transfers made at this station and direction: the rides boarding here with a transit line as access, plus the rides alighting here with a transit line as egress. These are divided by the facility's boardings plus alightings. This matches chart 14, and end stations that only alight get a value too **(designer's call)**.
- **Pt trip share.** The line's cable car trips divided by all pt trips of the iteration.
- **Mode of a trip.** The mode is what the person actually travelled, checked in this order:
  1. `cablecar` if the trip has a ride on any cable car line.
  2. `pt` if it has transit rides but none on a cable car.
  3. `walk` if all its legs are walk legs, whatever their routing mode. SwissRailRaptor keeps the routing mode `pt` on walk-only trips when it finds no route or when walking is faster. Such a trip counts as `walk` here, as it does not count as a pt trip in `ptTripShare` **(designer's call)**.
  4. Otherwise the routing mode of its first leg (`PersonDepartureEvent.getRoutingMode()`), or its leg mode if the routing mode is missing.
- **Mode before.** For each cable car trip of iteration i: the mode of the trip with the same person and trip index in the first iteration of the run (`controller.firstIteration`). It is `unknown` if that trip did not exist there, for example because the person's activity chain changed. In the first iteration every cable car trip has the mode before `cablecar`.
- **Waits.** As in v1 (service start − queue entry, boarded passengers, percentiles by nearest rank). Per line, the waits of all its facilities are pooled.
- **LOS shares.** As in v1 (Flesser's grades, trips under 60 min). Per line, the grade counts of all its facilities are pooled.
- **Passenger-km of a ride.** The length of the cable car links between the boarding and the alighting stop. `CablecarSupplyBuilder` sets each section's link length to `distanceMeters`, or to the beeline between the stations if that is missing. The network is the single source for these lengths.
- **Cabin run.** One cable car vehicle, which the contrib creates per departure. **Cabin-km:** the sum of the lengths of the sections the cabin traversed, that is a departure at stop k followed by its arrival at stop k+1. **Cabin-hours:** the sum over cabin runs of last arrival − first departure. **Seat-km:** cabin-km × cabin capacity. **Load factor:** passenger-km / seat-km.
- **Section load.** The passengers on a section in a clock hour: the sum of `occupancy` of the `cablecarStopVisitClosed` events at the section's start facility whose time lies in that hour. **Seats offered:** the number of these visits × cabin capacity.
- **Nominal capacity of a route.** 3600 / headway × cabin capacity, persons per hour and direction. It is drawn as the capacity line in the section-load chart.
- **Section load ratio.** Passengers / the route's nominal capacity **(designer's call)**. The ratio does not use the seats offered. At the end of service an hour can hold a single cabin, for example the last departure at 20:00:00. A ratio against that cabin's seats would reach 1.0 and fake a peak. The ratio against the nominal capacity matches the capacity line of chart 13.
- **Peak section load.** The highest section load ratio over the line's sections, both directions and all hours. Ties go to the earliest hour. `peakRoute`, `peakSection` and `peakHour` say where it occurred.

## 6. Outputs

All file names go through `OutputDirectoryHierarchy`, so a `controller.runId` prefix applies as for every MATSim file. CSVs use `global.defaultDelimiter` and `.` as the decimal mark. A number is written whole when it has no fraction, and an unknown value is an empty cell, as in v1. Time-bin columns are `HH:MM:SS` (the start of the bin) **(designer's call)**. The new files are uncompressed: they are small.

Files that cover several lines have a `line` column. Charts are drawn per line, with the line id as suffix, like DRT's `_<mode>` suffix **(designer's call)**.

### 6.1 Over the iterations (output root)

The files are rewritten in every iteration from a history kept in memory, as core's `modestats.csv` is. The history starts at the first iteration of this run.

**1 · `cablecar_stats.csv`** has one row per iteration and line. The columns, in this order:

| Column | Meaning |
|---|---|
| `iteration`, `line` | Iteration and cable car line. |
| `rides` | Rides of the day. |
| `passengerKm` | Passenger-km of all rides. |
| `transferShare` | Share (0–1) of rides with another transit line directly before or after (§5). |
| `ptTripShare` | Cable car trips of the line / all pt trips. |
| `waitMean`, `waitMedian`, `waitP95`, `waitMax` | Pooled waits of the line's facilities, seconds. |
| `losA` … `losF` | Pooled LOS shares (0–1). |
| `waitsAtLeast20Min` | Waits of 20 min or more. |
| `maxQueue` | Highest `maxWaiting` of the line's facilities. |
| `worstAreaLos` | Worst `areaLos` of the line's facilities; empty if no facility has a waiting area. |
| `cabinRuns`, `cabinKm`, `cabinHours`, `seatKm` | Operation of the day (§5). |
| `loadFactor` | Passenger-km / seat-km. |
| `peakSectionLoad`, `peakRoute`, `peakSection`, `peakHour` | Highest section load ratio, its route (the direction), its section id and the start of its hour (`HH:MM:SS`). |
| `cabinsLeftWithFreeSeatsWhileWaiting` | Sum over the line's facilities, as in v1. |
| `censored` | People still waiting or in service at the end. |

**2 · `cablecar_station_stats.csv`** has one row per iteration and facility, with the columns `iteration`, `line`, `route`, `station`, `stopFacility`, `boardings`, `alightings`, `transferShare`, `waitMean`, `waitMedian`, `waitP95`, `waitMax`, `losA` … `losF`, `maxQueue`, `areaLos`, `censored`. It has no chart.

**Mode before · `cablecar_mode_shift.csv`** has one row per iteration, line and mode before, with the columns `iteration`, `line`, `modeBefore`, `cablecarTrips`. It is the data of chart 8.

The charts are XY line charts unless noted. They are 800 × 600 px, like `modestats.png`:

| No. | File | Content |
|---|---|---|
| 3 | `cablecar_stats_rides_<line>.png` | `rides` per iteration. |
| 4 | `cablecar_stats_waits_<line>.png` | `waitMean`, `waitP95`, `waitMax` in minutes, with dashed markers at the LOS limits 5, 10, 15, 20 and 30 min. The y axis scales to the data, so markers above the data stay outside the plot. |
| 5 | `cablecar_stats_los_<line>.png` | Stacked bars of `losA` … `losF` per iteration, in % (core's `StackedBarChart`, as `modestats_stackedbar.png`). |
| 6 | `cablecar_stats_queue_<line>.png` | `maxQueue` per iteration. A dashed marker shows how many people fit on the smallest waiting area of the line at 0.30 m² per person, the LOS D/E limit. There is no marker if no facility has an area. |
| 7 | `cablecar_stats_transfers_<line>.png` | `transferShare` and `ptTripShare` in %. |
| 8 | `cablecar_stats_mode_shift_<line>.png` | **Dropped on 2026-10-30 at the owner's request; `cablecar_mode_shift.csv` stays.** Stacked bars per iteration: the line's cable car trips by mode before. A subtitle says: "Mode of the same trip in iteration *first*. Read it as the effect of the cable car only if the run starts from the output plans of a run without it." |
| 9 | `cablecar_stats_load_<line>.png` | `loadFactor` and `peakSectionLoad` in % **(designer's call: both on one axis, since both are shares)**. |

### 6.2 One day in detail (`ITERS/it.N/N.<file>`)

**10 · `cablecar_boardings.csv`** has one row per facility and 15-min bin, with the columns `line`, `route`, `station`, `stopFacility`, `time`, `boardings`, `alightings`. The bins run without gaps from the first to the last non-empty bin of the line.

**12 · `cablecar_waits.csv`** has one row per boarding facility and 15-min bin of queue entry, with the columns `line`, `route`, `station`, `stopFacility`, `time`, `queueEntries`, `boarded`, `waitMean`, `waitP95`, `waitMax`, `waitsAtLeast20Min`. The waits are those of the people who entered the queue in the bin and boarded.

**13 · `cablecar_section_loads.csv`** has one row per section, direction and clock hour, with the columns `line`, `route`, `section`, `fromStation`, `toStation`, `time`, `passengers`, `cabinRuns`, `seats`, `capacity`, `loadRatio`. `seats` are the seats offered in that hour, `capacity` is the route's nominal capacity and `loadRatio` is `passengers` / `capacity` (§5).

**14 · `cablecar_transfers.csv`** has one row per facility, side and category, with the columns `line`, `route`, `station`, `stopFacility`, `side` (`access` for rides boarding there, `egress` for rides alighting there), `category`, `rides`.

**16 · `cablecar_od.csv`** has one row per route, boarding station and alighting station with rides, with the columns `line`, `route`, `fromStation`, `toStation`, `rides`, `passengerKm`. It has no chart.

**17 · `cablecar_operation.csv`** has one row per facility, with the columns `line`, `route`, `station`, `stopFacility`, `visits`, `full`, `headDidNotFit`, `sharingLimit`, `queueEmpty`, `terminus` (visits per close reason), `leftWithFreeSeatsWhileWaiting`, `meanOccupancyAtDeparture`. The cabin runs, cabin-km, cabin-hours and seat-km of the day are in `cablecar_stats.csv`. The file has no chart.

The charts are 1024 × 768 px, like the leg histograms. The time of day is the x axis in hours.

| No. | File | Content |
|---|---|---|
| 10 | `cablecar_boardings_<line>.png` | Boardings per 15 min, one series per boarding facility, named like "M to E". |
| 11 | `cablecar_queue_<line>.png` | People waiting per minute (`maxWaiting` of `cablecar_queue_per_minute.csv`), one series per boarding facility, with the area marker of chart 6. |
| 12 | `cablecar_waits_<line>.png` | `waitMean` per 15-min bin, one series per boarding facility, with the LOS markers of chart 4. |
| 13 | `cablecar_section_loads_<line>.png` | Passengers per hour, one series per section and direction, with a dashed marker per distinct nominal capacity of the line's routes. |
| 14 | `cablecar_transfers_<line>.png` | Horizontal stacked bars in %: for each station one bar for access (boarding) and one for egress (alighting), by category. At most eight categories; the rest are folded into `other`. |
| 15 | `cablecar_los_<line>.png` | Horizontal stacked bars in %: LOS A–F per boarding facility, one bar for the day and one for the peak hour; the area LOS is part of the bar label. Drawn from the v1 evaluation. |

### 6.3 Unchanged files

`cablecar_stations.csv`, `cablecar_queue_per_minute.csv`, `cablecar_passengers.csv.gz`, `cablecar_trajectories.json` and `cablecar_geometry.geojson` keep their names, columns and compression. The only change is that their CSVs use `global.defaultDelimiter` instead of a hard-coded `;`. The default is `;`, so default output stays byte for byte the same. `cablecar_passengers.csv.gz` stays gzip instead of following `controller.compressionType` (default zst), because `scripts/figures/runio.py` reads that name **(designer's call; see §14)**.

## 7. When files are written

- **Analysis iterations.** An iteration writes per-iteration files if `cablecar.writeAnalysisInterval > 0` and it is the first iteration, the last one (`event.isLastIteration()`) or a multiple of the interval. This fixes v1's comparison with `controller.lastIteration`, which ignores termination criteria.
- **Per-iteration CSVs (§6.2)** are written in analysis iterations.
- **Per-iteration charts** are drawn in analysis iterations for which `ControllerUtils.isIterationActive(event, controller.createGraphsInterval)` is also true.
- **Over-iteration CSVs (§6.1)** are written in every iteration, whatever `writeAnalysisInterval` is, as core writes `modestats.csv` **(designer's call)**.
- **Over-iteration charts** are drawn when `ControllerUtils.isIterationActive(event, controller.createGraphsInterval)` is true and the history has at least two iterations.

## 8. Charts

- Core's `XYLineChart` and `StackedBarChart` with `addMatsimLogo()`. They have the same gray plot background, the default series colors, the title on top and the legend at the bottom as `modestats.png`.
- English titles of the form "Cable car *line*: *content*", with ", it.*N*" for per-iteration charts. Axis labels are lower case with units, as in core: "iteration", "waiting time [min]", "time [h]", "share [%]".
- English number format on the axes, for example 1,000.5, whatever the machine's locale is (`NumberAxis.createStandardTickUnits(Locale.ENGLISH)`) **(designer's call: it matches the English labels)**.
- Markers are dashed dark gray `ValueMarker`s with a short label at the right end.
- The LOS series have fixed colors from green (A) to dark red (F) in every chart **(designer's call: the usual LOS colors)**.
- Station bar charts (14, 15) use horizontal orientation.
- A chart that fails to draw is logged as a warning and the run continues. Core's `saveAsPng` already only prints the error.

## 9. Computation

What the builder must keep:

- The new handlers are added like the v1 analysis: they are singletons bound as event handlers, and they are cleared in `startIteration`.
- Ride counts are consistent with v1 (§5). In `cablecar_stats.csv`, `rides` equals the sum of the line's `boardings` in `cablecar_stations.csv`. In `cablecar_transfers.csv` the `access` rows sum to the rides and the `egress` rows to the rides that alighted. The `rides` of `cablecar_od.csv` sum to the rides.
- Trip tracking covers every person, because pt trips, the pt trip share and the modes of the first iteration need all trips. Transit drivers are excluded.
- The modes of the first iteration are kept for the whole run: one small entry per trip. That is about 170,000 trips for Sioux Falls at 100 %.
- Section loads, seats offered and close reasons come from `cablecarStopVisitClosed`. Cabin-km and cabin-hours come from the cabins' arrivals and departures.
- The 15-min waits of chart 12 come from the passenger rows, which the v1 analysis already emits in analysis iterations. The over-iteration waits come from `StationMeasures`, which exist in every iteration.
- `CablecarEventsAnalysis.finish` stays the end of an iteration's analysis. The new writers use its result and that of the new handlers.

How to split this into classes, and whether to extend `CablecarEventsAnalysis` or add handlers next to it, is left to the builder.

## 10. Configuration

There are no new parameters **(designer's call)**. The writers use these existing ones:

- `cablecar.writeAnalysisInterval` for the per-iteration files. Its config comment adds that the over-iteration files are always written.
- `controller.createGraphsInterval` for the charts.
- `global.defaultDelimiter` for all CSVs.
- `controller.firstIteration` for the mode-shift baseline.

The bins are fixed: 15 min for boardings and waits, 1 h for section loads **(designer's call)**.

## 11. Fixes in passing

- `CablecarAnalysisListener.writes()` uses `event.isLastIteration()` (§7).
- `CablecarReportWriter` uses `global.defaultDelimiter` (§6.3).

## 12. Tests

- **Unit tests with synthetic events** for:
  - access and egress categories, including transfers across a walk and open trips;
  - transfer share and pt trip share;
  - the mode before, over two iterations, including a car trip that becomes a cable car trip and a trip that has no match;
  - cabin-km, cabin-hours and seat-km;
  - section loads and seats offered per hour;
  - close-reason counts;
  - 15-min bins at the bin edges.
- **Writer tests:** headers and rows with a non-default delimiter; the over-iteration CSV keeps earlier rows when it is rewritten; every gate of §7, including a run that stops early through the last-iteration flag.
- **Chart smoke tests**, headless: every PNG exists and `ImageIO` reads it, with one line and with two lines.
- **Grid integration test.** A short grid run of two or three iterations checks:
  - the files exist where §6 puts them;
  - the consistency rules of §9 hold;
  - `TransitDriverStartsEvent` arrives for the cable car cabins.
- `./mvnw -o verify` passes.

## 13. Documentation

- `docs/analysis.md` gets a section for the over-iteration files and one for the per-iteration files, with every column, the definitions of §5, the chart list and the mode-shift caveat. The caveat: compared with the first iteration, the mode before also counts the run's own relaxation. It reads as the cable car's effect only if the run starts from the output plans of a run without the cable car.
- `docs/configuration.md` describes the gates of §7 and says that the new outputs add no parameters.
- `docs/img/`, `scripts/figures/`, `README.md` and the Sioux Falls page stay untouched (§3).

## 14. Later work

- **SimWrapper dashboard** as an optional add-on module: a map of the line, stations sized by boardings, and a KPI table, read from the CSVs of §6. SimWrapper pulls in matsim-application, emissions, noise, freight and tablesaw. The dashboard therefore needs a separate Maven module, for example `cablecar-simwrapper`. Its registration goes through `META-INF/services/org.matsim.simwrapper.DashboardProvider`. It is built only when the owner asks.
- **A with/without comparison tool:** mode shift and other differences against a separate run without the cable car, for start plans that are not in equilibrium.
- **`output_cablecar_*` copies** of the last iteration's per-iteration files in the output root, as DRT does at shutdown.
- **Passengers file compression** following `controller.compressionType`, changed together with `scripts/figures/runio.py`.

## 15. Designer's calls to check

1. CSVs with a `line` column; charts per line with the suffix `_<line>` (§6).
2. Over-iteration CSVs in every iteration; per-iteration files follow `writeAnalysisInterval`; charts also follow `createGraphsInterval` (§7).
3. Transfer categories are transit line ids, so `Line3` and `Line3_r` appear separately in Sioux Falls (§5).
4. "Transfer" counts every other transit line, not only buses (§5).
5. English number format on chart axes; time bins as `HH:MM:SS` (§6, §8).
6. Fixed bins of 15 min and 1 h; no new parameters (§10).
7. No new dependency; contrib `common` is not needed, because the bins are simple counts.
8. Existing files unchanged except the delimiter; the passengers file stays `.csv.gz` (§6.3).
9. The section load ratio uses the route's nominal capacity, not the seats offered in the hour, so a lone last cabin cannot fake a peak. The peak names its route, section and hour; ties go to the earliest hour (§5).
10. LOS colors from green to dark red (§8).
11. Load factor and peak section load share one chart (§6.1).
12. Walk-only trips count as `walk` in the mode before, even if they were routed as pt (§5).
13. The transfer share of a facility counts the transfers made at that station and direction, boarding and alighting (§5).

## 16. Left to the builder

- The class structure, the package names and how the handlers share events with `CablecarEventsAnalysis`.
- How the history is held and how the writers get the results.
- Chart cosmetics beyond §8.
- Test fixtures and how synthetic events are built (the test utilities `RecordedEvents` and `SimulationRun` exist).
