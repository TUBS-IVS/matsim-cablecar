# Cable car stop chart: Design

- **Date:** 2026-11-03
- **Status:** approved by the owner on 2026-11-03; builder check done
- **Builds on:** [KPI writers design](2026-10-29-cablecar-kpi-writers-design.md) (§5 definitions, §7 gates, §8 charts, §9 computation) and the [v1 design](2026-10-28-cablecar-v1-design.md) §7 (analysis)
- **Mockups:** [day view](img/2026-11-03-stop-chart-day.png) and [peak view](img/2026-11-03-stop-chart-peak.png), drawn with JFreeChart from a Sioux Falls stress run (line L1 on 2-seat cabins every 60 s at 4.0 m/s, 100 iterations from the MDG run's plans, iteration 100), stop Middle towards South (`M`, route `NS`). The owner chose this layout ("V2") from three on 2026-11-03.
- **Spike code:** [`spike-2026-11-03/Spike2.java`](spike-2026-11-03/Spike2.java), the throwaway program that drew the mockups (method `v2`). It reads CSVs that a Python script prepared from the run, so only its drawing code is worth porting. It is a reference, not a specification: where it and this document differ, this document wins.
- **Stress run:** `matsim-siouxfalls-cablecar-runs/output/v2/mdg-stress` in the owner's GitHub folder (run id `mdg-stress`; events, plans and the cable car file of iteration 100, the output config, network and schedule). It is the acceptance case of §11.

Markers: **(decided)** means the owner decided it. **(designer's call)** means the designer chose it and the owner can still change it. Everything else follows from those two or from the KPI writers design.

## 1. Intent

The owner wants to see, at one cable car stop, **whether queues form when buses arrive**. In a Sioux Falls stress run (2 seats every 60 s) the queue at Middle towards South grew to 32 persons and waits to 15.8 min. A Python script in the Sioux Falls project showed that the buses of Line3 at 07:38, 07:43 and 07:49 brought 5 to 8 transferring persons each, after which the queue jumped from 7 to 28. Today the contrib cannot show this: it knows a ride's access category (the feeder line), but not the feeder vehicle, the time the person left it, or the pt arrivals at the stops next to the station.

The contrib should draw this after every analysis iteration, in Java, next to its other per-iteration charts, so no Python is needed. One chart per boarding stop answers four questions on one time axis:

1. When does a pt vehicle arrive at the stops next to the station, of which line, and how many of its passengers transfer to this cable car stop?
2. How many persons enter the queue (by the line they came with, or on foot), against what the cable car boards and can board?
3. How long is the queue?
4. How long do people wait, against Flesser's LOS?

A CSV with one row per pt arrival is the table behind question 1.

## 2. Goals, non-goals, anti-goals

### 2.1 Goals

- The chart of §6.1 for every boarding stop of every line, as a day view and as a peak-hour view **(decided: layout V2; the peak view is a designer's call, see §14)**.
- The CSV of §6.2 and the three appended columns of §6.3.
- The readability rules the owner saw in the mockups (§8): 5-min bins in the day view, colors by role, a legend in each panel, clock times on the time axis, the capacity and the boarded persons in the demand panel, the peak hour as a band, the key numbers in a subtitle **(decided)**.
- All labels in English (as in the KPI writers design).

### 2.2 Non-goals

- **The other charts.** Their style stays as it is. The new palette constants in `ChartStyle` (§8) are there for later use; no existing chart changes color in this work.
- **SimWrapper and the Live view.** The new CSV can feed them later (§13).
- **The Sioux Falls project.** Its Python script `scripts/figures/bus_waves.py` and its stress variants stay there; bumping the contrib in Sioux Falls is a separate step.
- **Interactivity.** The chart is a PNG like the others.

### 2.3 Anti-goals

- **Influencing the simulation.** The new tracking only observes events.
- **A noticeably slower run.** Only vehicles at the feeder stops (§5) and persons on cable car trips are tracked.
- **A chart that stops a run.** A failure to draw is logged and the run goes on (`ChartStyle.save` already does this).
- **Mixed scales.** Bus alightings and cable car transfers must both count persons of the full population (§9), or the strip would compare a 10 % sample with 100 % values.
- **Breaking readers of existing files.** Existing files keep their names, columns and order. The only change to an existing file is three columns appended at the end of `cablecar_passengers.csv.gz` (§6.3).

## 3. Constraints

- MATSim 2026.0, JDK 25, SwissRailRaptor; see the v1 design §3.
- `./mvnw -o verify` stays green, offline. CI on the PR decides; no local verify gate is needed before a push.
- No new dependency: JFreeChart 1.5.6 and `org.matsim.core.utils.charts.ChartUtil` (for the MATSim logo and `saveAsPng`) are already there.
- The analysis state is cleared in `startIteration`, as for the other handlers (KPI writers design §9).
- `CablecarReanalysis` must produce the same new files from a finished run's events as the run itself.

## 4. Owner decisions (2026-11-03)

1. The chart is written automatically after the simulation, in Java, in the style of the contrib's writers.
2. It shows **all pt arrivals** at the station's stops, the **persons transferring** from them, and the **persons in the queue**.
3. Of three layouts the owner chose V2: four panels on one time axis (timetable strip, demand against capacity, queue, wait), with the readability changes of §8.

## 5. Definitions

These add to the definitions of the KPI writers design §5. Times are seconds unless a column says otherwise.

- **Boarding stop.** A stop of a cable car route with a boarding window (`RouteStop.boardingOpen()` present), the same selection as `CablecarCharts.boardingStops`. A middle stop can be alighting only, so "every stop but the last" is not enough. The chart and the CSV rows are per boarding stop.
- **Feeder stop of a boarding stop.** A transit stop facility that is served by at least one transit route other than the boarding stop's own line, and whose coordinate lies within `transitRouter.maxBeelineWalkConnectionDistance` (beeline, inclusive) of the boarding stop's station coordinate **(designer's call)**. This is the distance within which SwissRailRaptor lets people transfer between stops, so every transfer the router can produce starts at a feeder stop. In Sioux Falls it is 300 m and gives exactly the two bus stops at each station (3 to 16 m away), the same stops the transfers in the stress run came from. Stops of other cable car lines count like bus stops (a transfer between two cable car lines is a transfer).
- **Pt arrival (stop visit).** One `VehicleArrivesAtFacilityEvent` of a transit vehicle at a feeder stop, up to its `VehicleDepartsAtFacilityEvent` there. The vehicle's transit line and route come from its most recent `TransitDriverStartsEvent` (as in KPI writers §5, "Transit ride"). A vehicle that arrives at the same stop twice has two visits.
- **Alighting of a visit.** The persons who leave the vehicle between its arrival and its departure at that stop, transit drivers excluded.
- **Feeder of a queue entry.** Recorded when the person enters the queue (`AgentWaitingForPtEvent` at the cable car stop), from the trip so far: the transit line of the nearest transit ride before it in the same trip, otherwise the leg mode directly before it (normally `walk`). For a person who boards, this is the ride's access category of KPI writers §5. For a transit-line feeder the tracking also keeps the **feeder vehicle** and the **time the person left it** (`PersonLeavesVehicleEvent`) **(new)**. A companion takes the feeder of the agent it travels with. A person still waiting or in boarding service at the end of the iteration (`WAITING_AT_END`, `IN_SERVICE_AT_END`) has a feeder too **(designer's call: the queue is what the chart shows, and these people are in it)**.
- **Transferring persons of a visit, for a boarding stop.** The queue entries at that boarding stop, boarded or not, whose feeder vehicle is the visit's vehicle and whose leaving time lies within the visit (arrival ≤ time ≤ departure). A visit at a stop that feeds two boarding stops (for example both directions of a middle station) has its own count for each.
- **Origin of a queue entry** (demand panel). The feeder line, folded as follows; otherwise the access mode (`walk` is labeled "on foot", other modes by their mode name).
- **Shown lines of a boarding stop.** The transit lines with at least one visit at its feeder stops, ordered by their number of visits in the iteration, most first, ties by line id. The schedule fixes the visits, so the order is the same in every iteration and a line keeps its color. The first six are shown by name; the others fold into **"other lines"**, and so does an origin line without a visit at the feeder stops **(designer's call: at most six named lines, so the colors stay inside the validated part of the palette, §8)**.
- **Bins.** The day view uses 5-min bins, the peak view 1-min bins. The wait panel uses 5-min bins in both views, because 1-min bins leave gaps wherever nobody entered **(designer's call: 15-min bins, as in `binMinutes`, hide the bus waves)**.
- **Peak window.** The stop's peak hour, `peakHourStart` of `cablecar_stations.csv` (`CablecarEvaluator`) with length `peakWindowMinutes`. The peak view shows the peak window with a third of its length before and after it (20 min for the default 60).
- **Nominal capacity of a bin.** The route's cabin capacity × the departures of the route per bin (bin length / headway).

## 6. Outputs

All files go through `OutputDirectoryHierarchy` into `ITERS/it.N/N.<file>`, as the other per-iteration files.

### 6.1 The stop chart

**`cablecar_stop_<line>_<route>_<station>.png`** (day view) and **`cablecar_stop_peak_<line>_<route>_<station>.png`** (peak view), for example `cablecar_stop_L1_NS_M.png` **(designer's call: the line suffix of the KPI writers design, then route and station)**. Both are 1024 × 1120 px **(designer's call: four panels need more height than the usual 1024 × 768)**.

Four panels share one time axis. The day view spans the service hours of the route (first departure to last departure plus the route's travel time, rounded out to whole hours); the peak view spans the peak window of §5. The peak view is only drawn if the stop has a peak hour, that is at least one queue entry.

Title: "Cable car *line*: *station name* towards *name of the route's last station* (*station*, *route*), pt arrivals, demand, queue and wait, it.*N*", with ", peak hour" before ", it.*N*" in the peak view. Subtitle: "*n* boardings · mean wait *x* min · longest *y* min · up to *z* waiting · cabins of *c* places every *h* s", from the stop's `StationMeasures` and the specification.

1. **Timetable strip** (weight 2). One row per shown line (and one "other lines" row if any line folds), the y axis labeled "pt arrivals" with the line ids as row names. Every visit of §5 is a thin tick at its arrival time in its line's row. A visit without transferring persons is a short light-gray tick. A visit with transferring persons is a tick in the line's color whose height grows with the transferring persons, scaled to the stop's largest count of the day, the same scale in both views. Direct labels: in the day view the two largest ticks of each row if they have at least 3 persons; in the peak view every tick with at least 2. A note at the top left reads "one tick per arrival; height = persons transferring to this stop". A stop without feeder stops keeps the panel with the note "no pt stop within *d* m".
2. **Demand** (weight 3). Stacked bars per bin: queue entries by origin (§5), colors in the order of the shown lines, then "other lines" in gray, then the access modes ("on foot"). On top, a 2px ink line through the bin centers: the persons who boarded in the bin (their service start). A dashed threshold marker: the nominal capacity of a bin, labeled "capacity *k* places per *bin*" at the right end. Y axis: "entering the queue per 5 min" (or "per min").
3. **Queue** (weight 3). The persons waiting per minute (`MinuteStats.maxWaiting`) as a 2px ink step line, no area fill. One direct label with an arrow at the maximum: "*z* waiting at *HH:MM*". The peak band's label "peak hour *HH:MM* to *HH:MM*" sits in this panel.
4. **Wait** (weight 2). The longest and the mean wait (min) of the persons who entered the queue in the bin, by queue-entry time: the longest as a 2px ink line, the mean as a 2px gray line, with gaps where nobody entered. Dashed LOS markers from `waitBoundsMinutes` ("LOS B from 5 min", …), but only up to the class of the longest wait. One direct label at the longest wait: "longest *y* min at *HH:MM*".

The peak window is a light band behind all four panels.

### 6.2 `cablecar_feeder_arrivals.csv`

One row per boarding stop and visit at one of its feeder stops, ordered by line, route, station and arrival. Uncompressed. Columns:

| Column | Meaning |
|---|---|
| `line`, `route`, `station`, `stopFacility` | The cable car boarding stop. |
| `feederStop` | The transit stop facility of the visit. |
| `distance` | Beeline from the station to the feeder stop, m, rounded to whole metres. |
| `transitLine`, `transitRoute`, `vehicle` | The visiting vehicle and its line and route. |
| `arrival`, `departure` | `HH:MM:SS`; hours can exceed 24, as in MATSim. An open visit at the end of the iteration has an empty `departure`. |
| `alighting` | Persons alighting at the visit (§5, full population, §9). |
| `transferring` | Persons of the visit transferring to this boarding stop (§5, full population). |

### 6.3 `cablecar_passengers.csv.gz`: three columns appended

`feeder` (the feeder of §5: a transit line id or a mode), `feederVehicle` (empty unless the feeder is a transit line), `feederLeft` (the time the person left the feeder vehicle, seconds; empty unless the feeder is a transit line) **(designer's call: with these, every bar of the demand panel can be recomputed from the files; appended at the end, so readers that select columns by name keep working)**. The file's other columns, their order and its compression stay.

### 6.4 Unchanged

Every other file keeps its name, columns and content. The grid example's fingerprints in `AnalysisOutputInvarianceTest` change only for `cablecar_passengers.csv.gz` (§6.3) and the new CSV.

## 7. When files are written

As the other per-iteration files (KPI writers design §7):

- `cablecar_feeder_arrivals.csv` and the passengers columns in analysis iterations (`OutputGates`).
- The stop charts in analysis iterations in which `controller.createGraphsInterval` is also active, from `CablecarIterationWriter.finishIteration`, next to `CablecarCharts.writeDayCharts`.

## 8. Chart style

The stop chart deliberately differs from the KPI writers design §8 (core default colors, one legend at the bottom), because the owner chose the readable V2 **(decided)**:

- **Palette.** `ChartStyle` gets the validated categorical palette in fixed order (blue `#2a78d6`, orange `#eb6834`, aqua `#1baf7a`, yellow `#eda100`, magenta `#e87ba4`, green `#008300`, violet `#6250d6`, red `#e34948`) and the chrome: surface `#fcfcfb`, ink `#0b0b0b`, secondary ink `#52514e`, gridline `#e1e0d9`, axis `#c3c2b7`, light gray `#c3c2b7` for ticks without transfers, mid gray `#a8a69e` for "other lines" and the mean wait, band `#f0efea`. The shown lines take the slots in order, then the access modes take the next slots. The LOS colors stay those of `ChartStyle`.
- **Chrome.** Surface background, no plot outline, solid 1px gridlines (hourly or quarter-hourly on the time axis), no dashed gridlines. Dashed lines only for thresholds (capacity, LOS).
- **Bars.** No gaps between bins in the data, but a 1px surface-colored outline on every bar, which makes a 2px gap between touching bars and stacked segments. No shadows, flat paint.
- **Legends.** One legend per panel, inside the panel at the top right or top left, whichever fifth of the panel holds less data, on a slightly transparent surface background. A panel with one series (the queue) has no legend.
- **Time axis.** Clock times `HH:MM`, a tick every hour in the day view and every 15 min in the peak view; label "time of day".
- **Text.** SansSerif: title 16 bold, subtitle 12, axis labels 12, ticks and legends 11. Text is ink or secondary ink, never a series color. Marker labels on a slightly transparent surface background.
- **Logo.** The MATSim logo via `ChartUtil.addMatsimLogo()`, as on every contrib chart.

## 9. Computation

What the builder must keep:

- **Feeder stops** are found once per run from the schedule and the specification (a linear scan, as `StationTransferTimes` does at supply time, is enough).
- **Visits.** A handler follows `TransitDriverStartsEvent` (vehicle → line, route, driver), `VehicleArrivesAtFacilityEvent` and `VehicleDepartsAtFacilityEvent` at feeder stops, and counts `PersonLeavesVehicleEvent`s of non-drivers during a visit.
- **Feeder at the queue entry.** `CablecarRideAnalysis` already follows the trips' legs and handles `AgentWaitingForPtEvent`. At a queue entry at a cable car stop it records the feeder of §5 (line or mode, vehicle, leaving time) under person, stop and entry time. This does not wait for a `PersonEntersVehicleEvent`, so entries that never board get their feeder too. The passenger row, emitted later at the end of the trip or of the iteration, looks its feeder up by person, stop and queue entry.
- **Passenger rows** reach the new collector through the existing `PassengerRowSink` chain (`CablecarIterationWriter.startIteration`), like `WaitBins`, so the chart does not depend on `writePassengerFile`.
- **Full population.** Counts follow the convention of `cablecar_transfers.csv`: companions count, with their agent's feeder. `TransitOperationAnalysis` counts only simulated persons, and the cost model scales by 1 / `sampleSize`. The alightings of a visit are therefore scaled by 1 / `sampleSize` too and written as they come (not rounded) **(designer's call)**. `docs/analysis.md` states the rule.
- **Consistency.** For every boarding stop whose feeders are all within the radius:
  - the `transferring` of its rows sum to its queue entries with a transit-line feeder, boarded or not;
  - restricted to entries that boarded, they sum to its rides with a transit-line access category in `cablecar_transfers.csv`;
  - the queue entries of the demand panel sum to the stop's `queueEntries` in `cablecar_queue_per_minute.csv`.
- **Reanalysis.** `CablecarReanalysis` runs the new handler and collector too, so a reanalysis writes the same CSV and charts.

How to split this into classes, and whether the visit tracking lives in a new handler or next to `TransitOperationAnalysis`, is left to the builder.

## 10. Configuration

No new parameters **(designer's call)**. The chart uses:

- `transitRouter.maxBeelineWalkConnectionDistance` for the feeder stops (§5);
- `waitBoundsMinutes` and `peakWindowMinutes` of the analysis settings;
- `cablecar.writeAnalysisInterval`, `controller.createGraphsInterval` and `global.defaultDelimiter`, as the other writers.

## 11. Tests

- **Unit tests with synthetic events** for:
  - feeder stops: inside, exactly at and outside the radius; a stop served only by the own line is not a feeder stop;
  - visits: alighting during a visit, two visits of one vehicle, an open visit at the end;
  - transferring persons: bus → walk → cable car counts at the right visit; walk only gives "on foot"; a feeder stop outside the radius counts in the demand panel but not in the strip; an activity between bus and cable car ends the trip, so there is no feeder; a bus passenger still waiting at the end keeps the feeder and counts in the bars and in `transferring`;
  - shown lines: more than six lines fold into "other lines", and the order is stable across two iterations;
  - full-population counts with companions and a sample size below 1.
- **Writer test:** header and rows of `cablecar_feeder_arrivals.csv` with a non-default delimiter; the three appended passengers columns.
- **Chart smoke tests**, headless: both PNGs exist, `ImageIO` reads them as 1024 × 1120, for a stop with feeders, a stop without feeder stops, and a stop without queue entries (then the peak file is missing on purpose).
- **Grid integration test:** the files exist where §6 puts them and the consistency rules of §9 hold for the grid's bus feeder.
- **Reanalysis test:** the reanalysis of the grid run writes the same `cablecar_feeder_arrivals.csv`.
- **Acceptance on the stress run** (a manual step of the plan, not a unit test, because the run is not in the repository): re-analyse iteration 100 of the stress run with `CablecarReanalysis` and compare stop M, route NS with the mockup. From the contrib's own evaluation, exactly: 690 boardings, up to 32 waiting at 08:02, longest wait 15.8 min, peak hour 07:37 to 08:37. From the spike's matching (vehicle and leaving time within ±3 min): the Line3 visits at 07:38, 07:43 and 07:49 with 5, 6 and 8 transferring persons. The new code matches by the visit's arrival and departure, so a small difference in these three counts is possible and must be explained in the PR.
- `AnalysisOutputInvarianceTest` fingerprints are updated on purpose (§6.4).

## 12. Documentation

- `docs/analysis.md`, "One day in detail": a section for the stop chart (the four panels and how to read them: where the bars rise above the capacity marker, the queue grows), the CSV of §6.2 and the passengers columns of §6.3, with the feeder-stop rule and the full-population rule.
- `docs/configuration.md`: one sentence that the stop chart uses `transitRouter.maxBeelineWalkConnectionDistance` and adds no parameter.
- The day mockup may be added to `docs/img/` once a run of the new code exists **(designer's call)**.

## 13. Later work

- The stop chart in the SimWrapper dashboard, from `cablecar_feeder_arrivals.csv` and the passengers file.
- The new palette for the other charts, in one restyling step.
- Replacing `bus_waves.py` in the Sioux Falls project by these outputs.

## 14. Designer's calls to check

1. Feeder stops are the stops within `transitRouter.maxBeelineWalkConnectionDistance` of the station, the router's transfer radius, instead of a new radius parameter or the stops that happened to have transfers (§5, §10).
2. A peak view next to the day view, the peak window with 20 min on each side; drawn only if the stop has queue entries (§6.1).
3. At most six named lines per stop, ordered by visits; the rest folds into "other lines" (§5).
4. 5-min bins in the day view, 1-min bins in the peak view, 5-min bins for the waits (§5).
5. File names `cablecar_stop_<line>_<route>_<station>.png` and `cablecar_stop_peak_…`; size 1024 × 1120 (§6.1).
6. Three columns appended to `cablecar_passengers.csv.gz` (§6.3).
7. Bus alightings on the same full-population scale as the cable car counts (§9).
8. The new palette lives in `ChartStyle` but only the stop chart uses it in this work (§2.2, §8).
9. People still waiting at the end of the iteration keep their feeder and count in the demand bars and in `transferring` (§5, §9).
10. Bus alightings are scaled by 1 / `sampleSize`, like the cost model's counts (§9).

## 15. Left to the builder

- The class structure, and how the visit tracking, the ride analysis and the passenger rows share their results.
- Chart cosmetics beyond §6.1 and §8 (exact panel insets, tick lengths, label offsets); the spike code shows one way to get the mockups' look.
- Test fixtures (`RecordedEvents`, `SimulationRun` and the grid example exist).
