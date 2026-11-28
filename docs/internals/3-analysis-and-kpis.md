# 3. Analysis and KPIs

Package paths below are relative to `org.matsim.contrib.cablecar`. User-level pages: [analysis.md](../analysis.md) (every column and chart), [configuration.md](../configuration.md), [limitations.md](../limitations.md). "Design" means [`specs/2026-10-29-cablecar-v2-design.md`](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/design-history/matsim-cablecar/specs/2026-10-29-cablecar-v2-design.md) in the design history of the Sioux Falls study.

## In plain words

Think of one station on a simulated day.

A person (in the simulation: an *agent*) arrives at the station at 08:03 and joins the queue. A cabin comes. The person walks into it. The cabin leaves. At the other end the person gets out, and later the person reaches the destination, which ends the trip. All through the day the simulation writes small timestamped messages about this (*events*): "agent X waits at stop S", "cabin C leaves stop S", and so on.

The analysis is a set of listeners that read these messages. They never change the simulation. They only count. From the messages they work out:

- how long people waited (arrival 08:03, boarding starts 08:10: a wait of 7 minutes),
- how many people stood in the queue at each minute,
- how many people rode, how far, and what they did before and after the ride (walk, take a bus),
- how many cabins ran, how many kilometres they drove and how full they were.

At the end of every iteration (one pass of the simulation over the whole day; MATSim repeats the day many times) these numbers are collected into *KPIs* (key performance indicators: one row of summary figures per line and per station), graded with the Flesser scale (a school-grade scale A to F for waiting time and waiting space), written to CSV files and drawn as PNG charts. The same code can run again later on a finished run's events file (the *reanalysis*) and produces the same files.

Worked example used below: station `A`, cabin with 10 seats, one cabin every 120 s (the *headway*, the time between two cabins).

## Classes at a glance

| Class | Role | Key methods |
|---|---|---|
| `analysis/CablecarAnalysisListener` | MATSim hook: start and end of each iteration; decides what is written | `notifyIterationStarts`, `notifyIterationEnds` |
| `analysis/OutputGates` | Pure functions: which iterations write files / charts | `isAnalysisIteration`, `chartsActive` |
| `analysis/MobsimEndTime` | Remembers the simulation time at which the mobsim ended | `notifyMobsimInitialized`, `notifyMobsimBeforeCleanup`, `endTime` |
| `analysis/CablecarIterationWriter` | Finishes all analyses, evaluates, computes KPIs, writes all files; shared by live run and reanalysis | `startIteration`, `finishIteration` |
| `analysis/CablecarEventsAnalysis` | Queue per station and minute, waits, passenger rows | `handleEvent(...)`, `startIteration`, `finish`, `complete`, `integrateOutside` |
| `analysis/CablecarRideAnalysis` | Rides, trips, transfers, OD, passenger-km, mode before | `handleEvent(...)`, `startIteration`, `finish`, `readReferenceTrips` |
| `analysis/FeederStops` | The boarding stops and, for each, the feeder stops within the transfer radius | `find`, `boardingStops` |
| `analysis/FeederVisitAnalysis` | Pt visits at the feeder stops with their alightings | `handleEvent(...)`, `startIteration`, `finish` |
| `analysis/CablecarOperationAnalysis` | Cabin runs, cabin-km, cabin-hours, close reasons, section loads | `handleEvent(...)`, `finish` |
| `analysis/CablecarTrajectoryExporter` | Cabin runs as GeoJSON and as animation input | `write`, `writeVehicles`, `trajectory` |
| `analysis/CablecarVehicleAnimationWriter` | Writes `cablecar_vehicles.json.gz` | `write`, `colourCode` |
| `analysis/CablecarReanalysis` | Command-line re-run on a finished run's events | `main`, `reanalyse` |
| `evaluation/StationMeasures` | Record of the raw measures of one stop facility (and `MinuteStats`) | records |
| `evaluation/FlesserLevelOfService` | Grades A to F for waits and areas | `waitingTime`, `areaPerPerson`, `requiredAreaSquareMeters`, `personsAtAreaLimit` |
| `evaluation/CablecarEvaluator` | Per station: statistics, peak window, mu, area, drain | `evaluate`, `percentile`, `maxWait`, `peakHourStart`, `drainMinutes` |
| `evaluation/WaitBins` | Waits grouped by queue-entry bin | `accept`, `bins` |
| `evaluation/CablecarKpis` | Per line and station KPI records | `compute` |
| `evaluation/CablecarStatsWriter` | History of KPIs, writes the three over-iteration CSVs | `add`, `write` |
| `evaluation/CablecarReportWriter` | Stations, queue-per-minute and passengers files | `writeStations`, `writeQueuePerMinute`, `openPassengers` |
| `evaluation/CablecarDayWriter` | The seven day CSVs | `writeBoardings`, `writeWaits`, `writeSectionLoads`, `writeTransfers`, `writeOd`, `writeOperation`, `writeFeederArrivals` |
| `evaluation/FeederArrivals` | Matches the queue entries to the visits: the feeder arrival rows and the data of the stop charts | `accept`, `finish` |
| `evaluation/StopChart` | The two stop charts of a boarding stop | `write` |
| `evaluation/CablecarCharts`, `ChartStyle` | All PNG charts | `writeStatsCharts`, `writeDayCharts`, `ChartStyle#save`, `ChartStyle#clock`, `ChartStyle#saveWithLogo` |
| `evaluation/Csv` | CSV printer, number and time formats | `printer`, `number`, `time` |
| `config/AnalysisSettings` | Immutable settings record read from the config | `of`, `DEFAULTS`, `checkBounds`, `checkBin` |
| `events/CablecarEventsReaders` | Events reader that knows the two cablecar events | `createEventsReader` |

## 1. When things run (orchestration)

### In plain words

At the start of each iteration the analyses wipe their notebooks clean. During the day they collect. When the day ends they add everything up and write the files. Not every iteration writes the big per-day files, but the short over-iteration history is rewritten every time.

### Under the hood

- *Where*: `CablecarModule#installAnalysis` binds the three analyses and the trajectory exporter as singletons and event handlers, `MobsimEndTime` as mobsim listener, `AnalysisSettings` (via `AnalysisSettings#of`), the cost module and `CablecarAnalysisListener` as controller listener. This only happens if `cablecar.analysis` is true (default `true`, `CablecarConfigGroup#DEFAULT_ANALYSIS`). With it off nothing of this page runs, and no cost files either (`GridKpiTest#noCostFilesWithTheAnalysisOff`). The geometry and the expanded specification are written at startup regardless.
- *Order in an iteration*:
  1. `CablecarAnalysisListener#notifyIterationStarts` calls `CablecarIterationWriter#startIteration(iteration, writing)`. `writing = OutputGates.isAnalysisIteration(iteration, controller.firstIteration, isLastIteration, writeAnalysisInterval)`.
  2. Inside it, in this order: `rides.startIteration`, `operation.startIteration`, `costs.startIteration`; if `writing`, a `WaitBins` is created and (if `cablecar.writePassengerFile`) the passenger file is opened; last `analysis.startIteration(iteration, sink)`. The trajectory exporter clears itself in `reset(int)` (event-manager reset), not in `startIteration`.
  3. The mobsim runs; events reach the handlers. `MobsimEndTime#notifyMobsimInitialized` sets the end time to NaN; `notifyMobsimBeforeCleanup` stores `getSimTimer().getTimeOfDay()` of the Netsim (K8 in the design: the end of the mobsim, not the last event, ends the iteration).
  4. `notifyIterationEnds` calls `finishIteration(iteration, charts, mobsimEndTime.endTime())` with `charts = OutputGates.chartsActive(iteration, isLastIteration, controller.createGraphsInterval)`.
- *Gates* (`OutputGates`):
  - `isAnalysisIteration = writeAnalysisInterval > 0 && (iteration == firstIteration || lastIteration || iteration % writeAnalysisInterval == 0)`. "Last" is `IterationStartsEvent#isLastIteration`, so an early end by a termination criterion counts.
  - `chartsActive = createGraphsInterval > 0 && (lastIteration || iteration % createGraphsInterval == 0)` (same formula as MATSim's `ControllerUtils.isIterationActive`).
- *`finishIteration` step by step*:
  1. If the end time is not finite, use `analysis.lastEventTime()` (or 0 if there was no event) and log a warning "no end of the mobsim known".
  2. `analysis.finish(endTime)`. If late, shifted or unmatched events are > 0, log one warning with the counts.
  3. `rides.finish()`, `operation.finish()`; the passenger file is closed before anything that may throw.
  4. `CablecarEvaluator.evaluate` per station.
  5. Costs (`costs.finish`) give the costs of the cable car lines by line id (page 4).
  6. `CablecarKpis.compute`, then `stats.add`, then rewrite `cablecar_stats.csv`, `cablecar_station_stats.csv`, `cablecar_mode_shift.csv` in the output root. **Every iteration, whatever `writeAnalysisInterval` is.**
  7. If `charts` and the history has >= 2 iterations: `CablecarCharts.writeStatsCharts`.
  8. If not `writing`: stop. Else write into `ITERS/it.N`: `cablecar_stations.csv`, `cablecar_queue_per_minute.csv`, trajectories (if `writeTrajectories`), vehicle animation (if `writeVehicleAnimation`), the seven day CSVs, the two cost files; then, if `charts`, `writeDayCharts` and the stop charts (`StopChart.write`).
- *Inputs and outputs*: config `cablecar.analysis`, `writeAnalysisInterval` (default 1, `DEFAULT_WRITE_ANALYSIS_INTERVAL`), `writePassengerFile`, `writeTrajectories`, `writeVehicleAnimation` (all default true), `controller.createGraphsInterval`, `controller.firstIteration`, `global.defaultDelimiter`. File names come from `OutputDirectoryHierarchy` (so a `controller.runId` prefixes them).
- *Pinned by*: `OutputGatesTest#analysisIterationsAreFirstLastAndMultiples`, `#chartsFollowCreateGraphsInterval`; `GridAnalysisTest#filesAreWrittenInFirstLastAndEveryNthIteration`, `#theLiveEndIsTheMobsimEndNotTheLastEvent`, `#analysisFalseWritesNoCablecarAnalysisFiles`; `GridKpiTest#writeAnalysisIntervalZeroWritesTheHistoryButNoAnalysisFiles` (despite the name it sets `writeAnalysisInterval` 0: history files exist, no per-iteration files), `#graphsOffWritesCsvsButNoCharts`, `#earlyEndThroughTheTerminationCriterion`, `#commaDelimiterReachesEveryFile`.
- *Limits*: a chart that fails to draw is logged and never stops the run.

## 2. Station queue measurement (events analysis)

### In plain words

For every person who stands in a queue at a cable car stop, the analysis keeps one "episode": when they arrived, when their boarding started and ended, which cabin, when it left. The wait is start of boarding minus arrival. Example: arrival 08:03:00, boarding starts 08:10:00, wait = 7 min (420 s). The analysis also counts how many people are in the queue at each moment and averages that per minute. A wait is only booked after the person's whole trip is over, because the "trips under 60 min" rule needs the trip length. People still waiting when the day ends are not dropped: they are reported with the wait they have had so far ("censored": we only know a minimum).

### Under the hood

*Where*: `analysis/CablecarEventsAnalysis` (handlers for `TransitDriverStartsEvent`, `AgentWaitingForPtEvent`, `CablecarPassengerServiceEvent`, `CablecarStopVisitClosedEvent`, `PersonEntersVehicleEvent`, `VehicleDepartsAtFacilityEvent`, `ActivityEndEvent`, `ActivityStartEvent`), inner classes `FacilityState`, `MinuteAccumulator`, `Episode`; result `evaluation/StationMeasures` with `MinuteStats`.

*Minute grid.* Clock minute m covers [60*m, 60*m + 60) s, `minuteOf(t) = floor(t / 60)`. One `FacilityState` per stop facility (one station in one direction) of every route, built in the constructor from `CablecarServiceIndex#routes` in route and stop order.

*How it is computed, per event:*

1. `TransitDriverStartsEvent`: driver id into `drivers` (a driver entering his cabin is not a boarding).
2. `ActivityEndEvent` of a non-stage activity (`TripStructureUtils.isStageActivityType` false): `tripStarts[person] = time`.
3. `AgentWaitingForPtEvent` at a cablecar facility: queue entry. A second entry of a person still queued is dropped and counted unmatched. Otherwise a new `Episode(entry = time, tripStart = tripStarts or NaN)`; a change point (+1 waiting) at the entry time; `queueEntries++` in the minute of the entry.
4. `CablecarPassengerServiceEvent`:
   - `SERVICE_STARTED` with process `ALIGHTING`: `alightings++` of the facility.
   - `SERVICE_STARTED` boarding: the episode gets `vehicle`, `serviceStart = virtualStart`, `serviceEnd = virtualEnd` (the exact times the stop service computed). Change points at `serviceStart` (-1 waiting, +1 in service) and at `serviceEnd` (-1 in service). `servicesStarted++` in the minute of `serviceStart`. No episode, another facility or a person already in service: dropped, counted unmatched.
   - `WALKED_IN`: interval `{outsideSince, virtualTime}` added to `outside` of the facility. A walk-in of a person (or companion) not queued at this facility is dropped and counted unmatched.
   - `COMPANIONS_JOINED`: see companions below.
   - `DURATION_ASSIGNED`: ignored.
5. `PersonEntersVehicleEvent` into the cabin of the episode: `boarded = time`, `boardings++`; the episode goes to `openTrips` and `awaitingDeparture` (by cabin and facility). A cabin entry without a matching episode (and not a driver) is unmatched.
6. `VehicleDepartsAtFacilityEvent`: all episodes waiting for this cabin's departure get `departure = time`.
7. `CablecarStopVisitClosedEvent`: companions in service of this visit become boarded; `groupsKnownBefore(time)`; if `stillWaiting > 0 && occupancy < capacity` then `cabinsLeftWithFreeSeatsWhileWaiting++`; if reason `SHARING_LIMIT` then `closedBySharingLimit++`; at stops whose `boardingOpenOffset` is present: `occupancySum += occupancy`, `boardingVisits++` (`meanOccupancyAtDeparture = occupancySum / boardingVisits`, NaN without visits).
8. `ActivityStartEvent` of a non-stage activity: the trip ends. Every episode in `openTrips[person]` is completed with `tripDuration = time - tripStart`.

*`complete(e, tripDuration)`* is the moment a wait enters the statistics:

- `wait = serviceStart - entry`, added to `waits`; `serviceEnd - entry` to `waitsUntilBoarded`; `departure - entry` to `waitsUntilDeparture` if the cabin has left.
- In the minute of the **queue entry**: `waitSum += wait`, `waitCount++`, `maxWait = max`, and `waitsAtLeast20Min++` if `wait >= 1200 s` (`FlesserLevelOfService.ACCEPTABLE_WAIT_SECONDS`).
- Grade booking: `tripDuration` NaN (trip open at the end, or trip start unknown) gives `waitsOfOpenTrips++` and no grade. `tripDuration >= 3600 s` (`MAX_TRIP_SECONDS`) gives `waitsOfLongTrips++` and no grade. Otherwise grade = `FlesserLevelOfService.waitingTime(settings, wait)` and `entriesByGrade[grade]++` in the queue-entry minute; the row's `los` is the grade letter.
- A `PassengerRow` goes to the sink (passenger file and `WaitBins`).

*Queue curve* (people waiting, people in service). Every +/- is a *change point* in a per-facility priority queue (`buffer`). `applyGroup` takes all change points of the earliest time together (so ties never show a fake level), integrates the current levels from `integrated` to that time with `advanceTo` (piecewise constant, split at minute borders: `waitingSeconds += waiting * dt`, `inServiceSeconds += inService * dt`), then applies the changes. Per minute it keeps `maxWaiting` (largest level seen, including the level carried into the minute) and `waitingAtEnd`. Overall `maxWaiting` is the largest level ever. Meaning of `meanWaiting` of a minute: person-seconds divided by 60 s, the average number waiting in that minute. Example: 3 people wait for the whole minute, 2 more for the last 30 s: (3*60 + 2*30)/60 = 4.

*Why buffering.* Virtual times can lie before or after the event that reports them. The analysis assumes they lie at most one boarding window before it. `horizon = index.maxBoardingWindow() + 1` s (longest boarding window over all stops plus one second). On every event with a later time than all before, change points strictly before `time - horizon` are integrated. `finish` integrates the rest.

*Late events (K7).* `advanceClock(time)` counts every handled event except driver starts in `checkedEvents`. An event is **late** if `minuteOf(time) < floor((lastEventTime - horizon) / 60)`, i.e. its minute is already closed. It is still handled normally. Only if a change point lies before the time the curve is already integrated to, it counts from that time instead (`addPoint`: `shifted++`). The warning of orchestration step 2 reports `lateEvents`, `checkedEvents`, `shiftedChangePoints`, `unmatchedEvents`.

*Unmatched events* (dropped and counted): boarding start without queue entry, at another facility, or for a person already in service; cabin entry without a matching episode; a second queue entry; a walk-in without a queued person at that facility; companion events that match nothing (including a companion id that is already queued there); and, counted in `finish`, a change point at which more people were walking in than waiting. Not counted: drivers, other vehicles, other facilities, alightings.

*Companions (sample size below 1).* A companion is a simulated person who stands for the rest of a sampled agent's group, so that the numbers have full scale (see [model.md](../model.md#samples-below-100-)). `COMPANIONS_JOINED` (attributes `count`, `position`, `leg`) opens `count` episodes with id `<agent>#c<k>` (`Companions.companionId`) with the agent's queue entry and trip start; it needs an agent queued at the same facility whose group is still pending. Because the group is only reported when the first cabin call sees the agent, `integrateBefore` never integrates past the earliest queue entry whose group is not known (`pendingGroups`). A group is known at its `COMPANIONS_JOINED`, at the agent's own service start, or at a visit of the facility that closes after the entry (`groupsKnownBefore`). A companion has no cabin-entry event: it counts as boarded at its virtual service end when the visit closes (`companionBoarded`, `boarded = serviceEnd`). Its trip ends with its agent's trip; if the agent's trip ended earlier, it completes at the cabin's departure or in `finish`. Companions are matched by (id, `leg`, facility) (`CompanionKey`); `leg` is -1 if the event has none.

*End of iteration, `finish(endTime)`:*

1. Open trips (boarded, trip not ended) are completed with NaN trip duration (counted as open trips).
2. Companions awaiting departure whose agent's trip had ended are completed.
3. Everyone still queued (agents and companions): `wait = inService ? serviceStart - entry : endTime - entry`. The wait goes into `censoredMinimumWaits`; the grade `waitingTime(wait)` is booked in `entriesByGrade` of the entry minute **without** the 60 min rule; `maxWait` of the minute is updated. Row state `IN_SERVICE_AT_END` or `WAITING_AT_END`, `tripDuration` NaN. (For `IN_SERVICE_AT_END` the wait is the exact time up to service start, but the row is still censored.)
4. Per facility: `integrateUntil(endTime)` (apply change points up to `endTime`, drop later ones, run the level to `endTime` if anybody waits or is in service), `integrateOutside(endTime)`, `measures()`.

*Waiting area limit: inside and outside.* At a stop with `waitingAreaCapacity` C (from the specification): `outside(t) = max(waiting(t) - C, 0) + walkingIn(t)`. Plain: everybody beyond C stands outside, plus people who were let in but are still walking in. `walkingIn(t)` counts people from their `WALKED_IN` `virtualTime` until `virtualTime + walkInSeconds` (they hold a place but are not inside yet). It is built by a sweep over all walk-in boundaries and queue-curve change points up to `endTime`. Outside person-seconds are added to the minutes (`outsideSeconds`). If `outside > waiting` (a boarding began before the walk-in ended) the outside count is cut to `waiting` and the case is counted as unmatched. `maxOutside`, `maxInside = max(waiting - outside)`. Without a limit: `maxInside = maxWaiting`, `maxOutside = 0`. `waitingInside = (waitingSeconds - outsideSeconds)/60`, `waitingOutside = outsideSeconds/60`. `outsideWaits` holds `virtualTime - outsideSince` of every walk-in; people still outside at the end have no walk-in event and are not in it.

*Result* `StationMeasures`: boardings, alightings, the wait lists, `maxWaiting`, `waitsOfLongTrips`, `waitsOfOpenTrips`, `cabinsLeftWithFreeSeatsWhileWaiting`, `closedBySharingLimit`, `meanOccupancyAtDeparture`, `censoredMinimumWaits`, a dense list of `MinuteStats` from the first to the last minute that has an accumulator, `maxInside`, `maxOutside`, `outsideWaits`. `MinuteStats`: `queueEntries`, `servicesStarted`, `meanWaiting`, `maxWaiting`, `waitingAtEnd`, `meanInService`, `meanWaitOfEntries` (mean wait of those who entered the queue in this minute and completed; NaN if none), `maxWaitOfEntries` (completed and censored), `waitsAtLeast20Min`, `entriesByGrade[6]`, `waitingInside`, `waitingOutside`.

*Inputs and outputs.* Events as above; `AnalysisSettings` (grade bounds). Output: `PassengerRow`s and `StationMeasures`; files in sections 9 and 10.

*When it runs.* Event handler during the mobsim; `finish` is step 2 of `finishIteration`.

*Pinned by* `CablecarEventsAnalysisTest`: `censorsWaitingAndInServiceAtEnd`, `aPersonWaitingAtTheEndEntersWaitMaxAndLos`, `theEndOfTheIterationIsTheMobsimEnd`, `outOfOrderVirtualTimesAreIntegratedExactly`, `t27WaitsAreGroupedByQueueEntryMinute`, `t27TripsOfSixtyMinutesOrMoreAreLeftOut`, `rowsWaitForTheEndOfTheTrip`, `countsAlightingsAndCabinVisits`, `anEventForAnAlreadyClosedMinuteIsCountedAsLateAndStillHandled`, `theQueueChangeOfALateEventCountsFromTheTimeTheCurveHasReached`, `aLateTripEndStillCompletesTheTrip`, `anEventExactlyAtTheMinuteEdgeIsNotLate`, `aBoardingWithoutQueueEntryIsCountedAsUnmatched`, `aPersonEnteringANonCabinVehicleIsNotUnmatched`, `aCabinDriverEnteringHisVehicleIsNotUnmatched`, `virtualTimesBeforeTheCallSecondAreNotLate`, `walkInsAreCountedWithTheirOutsideWait`, `peopleStillOutsideAtTheEndCountAsOutside`, `aBoardingBeforeTheWalkInEndsIsCountedAndInsideStaysNonNegative`, `aWalkInThatSpansAMinuteBoundaryIsSplit`, `areaLosUsesThePeopleInside`, `withoutALimitNobodyIsOutside`; `CompanionAnalysisTest#companionsAppearInQueuesWaitsAndLosAsPersons`, `#companionsOfTwoLegsWithTheSameIdsAreMatchedByLeg`, `#aCompanionWaitsOutsideAndWalksInAsAPerson`; `GridAnalysisTest#t16IntegralsOfT1FromEvents`, `#t16CensoringAtTheEndOfTheRun`, `#sharingCountsFromEvents`, `#aNormalRunHasNoLateAndNoUnmatchedEvents`.

*Limits.* Assumes events in time order and virtual times at most one boarding window early. People waiting outside at the end are only known through the physical bound. During the first-cabin burst the engine admits more people than the analysis shows inside ([limitations.md](../limitations.md#waiting-area-limit)). In a filler minute without an accumulator (a guard integration normally never needs) `meanWaiting` is 0.

## 3. Level of service (Flesser grades)

### In plain words

The grade is a school mark for a wait: under 5 minutes is an A, 5 to 10 a B, and so on up to F (30 minutes or more). The same idea grades the space per waiting person: 1.20 m² or more is an A, less than 0.20 m² an F. Example: a wait of 7 min is a B. 12 m² of waiting room with 40 people is 0.30 m² each, a D.

### Under the hood

`evaluation/FlesserLevelOfService`; bounds come from `AnalysisSettings`.

- `waitingTime(settings, waitSeconds)`: for i = 0..4, if `waitSeconds < waitBoundSeconds(i)` return grade i (A, B, C, D, E); else F. Defaults 5, 10, 15, 20, 30 min: A < 5, B < 10, C < 15, D < 20, E < 30, F otherwise. Input is unrounded seconds. A value exactly on a bound gets the worse grade (300 s is B, 1800 s is F).
- `areaPerPerson(settings, m2)`: for i = 0..4, if `m2 >= areaBounds[i]` return grade i; else F. Defaults 1.20, 0.90, 0.70, 0.30, 0.20. A value exactly on a bound gets the better grade (0.30 is D).
- `requiredAreaSquareMeters = areaBounds[3] * maxWaiting` (the LOS D bound, default 0.30 m²). Meaning: the room needed so that everybody at the busiest moment has at least LOS D.
- `personsAtAreaLimit(area, perPerson) = floor(area / perPerson + 1e-9)` (used for the chart marker).
- Constants: `ACCEPTABLE_WAIT_SECONDS = 1200` (the 20 min bound), `MAX_TRIP_SECONDS = 3600` (the waiting grades count trips under 60 min only). Both are fixed, not configurable.
- *Pinned by* `FlesserLevelOfServiceTest#t17WaitingTimeClasses`, `#t17RequiredArea`, `#areaBoundsBelongToTheBetterClass`, `#personsAtAreaLimit`, `#configuredBoundsMoveTheGradesAndTheRequiredArea`.
- *Limits*: the paper leaves the tie rule open; the code's convention (waits worse, areas better) is an implementation choice.

## 4. Station evaluation (statistics, peak, mu, area, drain)

### In plain words

For every station and direction the evaluator turns the raw numbers into the figures people read: average, median and 95th-percentile wait, share of people per grade, how busy the busiest hour was, how many people the cabins could carry per minute against how many arrived, how full the cabins were, and how long the queue took to empty after the rush. Example: cabins of 10 seats every 120 s can carry 10 / 2 = 5 people per minute (the *nominal mu*). If 4 people join the queue in a minute, the load ratio *rho* is 4 / 5 = 0.8.

### Under the hood

`evaluation/CablecarEvaluator#evaluate(measures, spec, settings)` returns one `StationEvaluation` per facility, in the order of the measures.

1. Each `MinuteStats` must have 6 grade counts, else `IllegalArgumentException`. Route and stop are looked up in the specification (`NoSuchElementException` if unknown). `capacity` = seats of the line's cabin type.
2. `sortedWaits` = `measures.waits()` sorted: the waits of **all boarded** passengers (long and open trips included). `meanWait = mean`, `medianWait = percentile(50)`, `p95Wait = percentile(95)`.
3. `percentile(sorted, p)` is the nearest rank: `rank = (p * n + 99) / 100` in integer arithmetic (= ceil(p*n/100)), element `rank - 1` (at least index 0); NaN if empty. Example: 10 waits, p95 gives rank 10, the largest.
4. `maxWait` = max(largest boarded wait, every censored minimum wait); NaN if there are none at all.
5. `gradeShares` = sum of `entriesByGrade` over all minutes divided by the total; all NaN if the total is 0. These count trips under 60 min plus censored people (section 2).
6. **Peak window.** `window = peakWindowMinutes` (default 60). `peakHourStart`: for each present minute taken as start candidate (list sorted by minute), sum `queueEntries` of the minutes in [start, start + window); a strictly greater sum wins, so ties go to the earliest window. No minutes: start 0. `peakHourGradeShares` = `gradeShares` over the minutes in that window. Example: 08:00-08:59 has 180 queue entries, 09:00-09:59 has 150, and no other 60-minute window that starts at a present minute has more than 180: the peak starts at minute 480.
7. `queueAtPeakHourEnd` = `waitingAtEnd` of the last present minute inside the window (0 if none). `drainMinutesAfterPeakHour` = minutes from that minute to the first present minute at or after it with `waitingAtEnd == 0`; empty if the queue never empties.
8. `waitsAtLeast20Min` = sum over the minutes.
9. **Area.** If the route stop has `waitingAreaSquareMeters` and `maxInside > 0`: `areaPerPersonAtPeak = area / maxInside` (people outside do not stand on the area) and `areaGrade = areaPerPerson(...)`. Otherwise both are empty. `requiredAreaSquareMeters` uses `maxWaiting` (everybody waiting, inside or outside).
10. **Throughput.** `nominalMu = 60 * capacity / headwaySeconds`, persons per minute. `achievedPeakMu = max servicesStarted` over the minutes. `seatUtilisation = meanOccupancyAtDeparture / capacity` (NaN without boarding visits). **rho** is computed in `CablecarReportWriter#writeQueuePerMinute`: `queueEntries / nominalMu` per minute, empty if `nominalMu <= 0`. The "lambda" (arrivals per minute) of the docs is the column `queueEntries`; no code symbol is named lambda.
- *Pinned by* `CablecarEvaluatorTest#evaluatorComputesSharesAndPercentiles`, `#t27PeakHourHasTheMostQueueEntries`, `#theConfiguredPeakWindowChoosesThePeak`, `#t27SharesComeFromEntriesByGrade`, `#t27Throughput`, `#t27QueueAfterThePeakHour`, `#areaPerPersonUsesTheFacilityPeak`, `#tieInQueueEntriesGoesToTheEarliestWindow`, `#peakHourAndDrainWorkForMinutesStartingAt300`, `#queueThatNeverDrainsHasNoDrainMinutes`, `#emptyWaitsGiveNaN`, `#entriesByGradeMustHaveSixCounts`.
- *Limits*: the peak search only tries windows that start at a present minute; its cost is quadratic in the number of minutes (fine for a day).

## 5. Waits per bin (WaitBins)

### In plain words

Groups the day into bins (15 minutes by default) by the time people *arrived* and gives each bin its average and worst wait. Example: people arriving 08:00 to 08:14 are one bin with start time 08:00.

### Under the hood

`evaluation/WaitBins implements PassengerRowSink`, created per writing iteration.

- `accept(row)`: stop key (route, station); an unknown stop throws `NoSuchElementException`. `bin = floor(queueEntry / binSeconds)`; `queueEntries++` for every row; boarded rows add `waitTime` to `waits`, censored rows to `censoredWaits` (they enter only the bin's maximum).
- `bins()`: only non-empty bins, ordered by stop rank (specification order: lines, routes, stops of the route) then bin. `waitMean` and `waitP95` (nearest rank, as above) come from the boarded waits only; `waitMax = CablecarEvaluator.maxWait(waits, censored)`; `waitsAtLeast20Min` counts waits >= 1200 s; `boarded` = number of boarded waits. Statistics of an empty sample are NaN.
- Config: `cablecar.evaluation.binMinutes` (default 15, a divisor of 60).
- *Pinned by* `WaitBinsTest#binsByQueueEntry`, `#theConfiguredBinWidthGroupsTheQueueEntries`, `#binWithoutBoardingsHasNoWaitStatistics`, `#aCensoredWaitEntersWaitMax`.

## 6. Rides, trips, transfers, OD, mode before (ride analysis)

### In plain words

A *trip* is one journey from one activity (home, work, ...) to the next. It can have several *legs* (walk, bus, cabin, walk). A *ride* is one person sitting in a cabin. For each ride the analysis notes what came right before (for example "Bus 3" or "walk") and what comes after. It measures the distance between boarding and alighting stop and counts who rode between which stations. It also asks: how did this person make the same trip *before* the cable car existed (the *mode before*)? Example: Anna's trip 2 uses the cabin from A to C, 3.4 km. In the baseline she drove, so one "cablecar trip with mode before car" is counted.

### Under the hood

`analysis/CablecarRideAnalysis`; handlers: `TransitDriverStartsEvent`, `AgentWaitingForPtEvent`, `PersonDepartureEvent`, `PersonEntersVehicleEvent`, `PersonLeavesVehicleEvent`, `VehicleArrivesAtFacilityEvent`, `ActivityEndEvent`, `ActivityStartEvent`, `CablecarPassengerServiceEvent`, `CablecarStopVisitClosedEvent`.

*Constructor.* For every route and stop k >= 1 the length of network link `CablecarIds.link(routeId, k)` is summed into `metersFromFirstStop[route][k]` (a missing link throws `IllegalStateException`). The schedule's departure-to-vehicle map (`scheduleLines`) is the fallback for the transit line of a vehicle. If `modeShiftBaselineTrips` is set, the reference trips are read now.

*Trips and legs.*
- `ActivityEndEvent` of a non-stage activity of a non-driver: a still-open trip of the person is closed (it stays "open", so its egress is unknown); trip index = the person's count of such activity ends in the iteration (`tripCounts`, 1 for the first); a new `Trip` opens.
- `ActivityStartEvent` non-stage: the trip is closed (`open = false`) and booked by `close(trip)`.
- `PersonDepartureEvent`: a `Leg(legMode, routingMode)` is added to the open trip.
- `AgentWaitingForPtEvent`: `trip.waitingAt` = the cablecar stop if the facility is a cablecar stop, else null.
- `PersonEnteringVehicle`: any entry consumes `waitingAt`. If the vehicle's line is known (from the vehicle's latest `TransitDriverStartsEvent`, else from the schedule; both counts are logged), the current leg gets `transitLine`. If the person waited at a stop of exactly the cabin's route, a `Ride` is created on leg `legs.size() - 1` and becomes `onBoard`.
- `VehicleArrivesAtFacilityEvent` of a cabin: `lastCabinArrival[vehicle] = facility`.
- `PersonLeavesVehicleEvent` of the ride's vehicle: the alighting stop is `lastCabinArrival` of that cabin if it is a stop of the ride's route (else the ride has no alighting), alighting time = event time.
- `close(trip)`: if the baseline is being built, store the trip's mode; `closedPtTrips++` if the trip has a transit ride; trips with rides (own or companion) go to `closedCablecarTrips`.

*Mode of a trip* (`Trip#mode`): `cablecar` if it has an agent cable car ride; else `pt` if any leg has a transit line; else `unknown` if there are no legs; else `walk` if all legs have leg mode `walk` or `non_network_walk`; else the routing mode of the first leg (its leg mode if the routing mode is null).

*Access and egress category* (`Trip#category(leg, step)`; step -1 access, +1 egress): scan the legs from `leg + step` in that direction; the first leg with a transit line gives the category = that line id (a *transit* category); else the mode of the directly adjacent leg; else `unknown`. A leg index < 0 gives unknown. Egress of a trip still open at the end is `unknown`. The cabin's own line counts as a transit line, so a transfer from one cabin line to another is a transit category.

*Per ride* (`Accumulator#addRide`): line `rides++`; `ridesWithTransfer++` if access or egress is transit; boarding facility: `boardings++`, `boardingsWithTransitAccess++` if transit, `access[category]++`, `boardingsPerBin[floor(boardingTime / binSeconds)]++`. If it alighted: `meters = max(0, along[to] - along[from])` (sum of the section link lengths between the two stops), alighting facility `alightings++`, `alightingsWithTransitEgress++` if transit, `egress[category]++`, `alightingsPerBin++`. `passengerMeters += meters`. OD pair key (route index, from index, to index; to = `Integer.MAX_VALUE` for a ride still on board, shown as station `unknown`, listed last): `rides++`, meters added. Passenger-km = meters / 1000. Example: boarding at A, alighting at C, sections 1.1 km and 2.3 km: 3.4 passenger-km for that ride.

*Per trip* (`Accumulator#add`): for each line the agent rode (a set): `weight = 1 + companionsByLeg[first ride's leg]`; `cablecarTrips += weight`, `agentCablecarTrips += 1`, `modeBefore[modeBefore(trip)] += weight`. A trip with only companion rides counts its rides but not a trip.

*Mode before.* The first `startIteration` call of an analysis (without a reference file) puts it into "building baseline" mode: every closed trip's mode is stored by (person, trip index), the trips still open are added at the next `startIteration`; in that iteration every cablecar trip has mode before `cablecar`. At the next `startIteration` the baseline freezes (log "mode baseline of N trips frozen"). Later iterations look up (person, trip index); a missing trip counts as `unknown` (`baselineMissing++`; `finish` logs found and missing counts). With `modeShiftBaselineTrips`, `readReferenceTrips` reads a MATSim `output_trips.csv[.gz]`. The delimiter is the first of `;`, `,`, tab that splits the header into columns including `person`, `trip_number`, `main_mode` (else `IllegalArgumentException`); an empty `main_mode` is `unknown`; there is no first-iteration exception then.

*Companions (below sample 1).* `COMPANIONS_JOINED` on an open trip adds `count` to `companionsByLeg[current leg]` and registers each companion (`companionsWaiting`). A companion's boarding `SERVICE_STARTED` records vehicle and `boardingTime = virtualEnd`; when the visit closes (`CablecarStopVisitClosedEvent`) it becomes a companion `Ride` of the agent's trip (if the agent's trip had already ended and was not booked yet, it is booked then). Its alighting `SERVICE_STARTED` sets stop and `alightingTime = virtualEnd`. Access, egress and mode before are those of the agent. Events that match nothing go to `unmatchedCompanionEvents`, logged at `finish`.

*`finish()`* does not change the state of the iteration (it only resets and refills its two log counters of baseline lookups, found and missing): it logs the line sources and unmatched counts; adds the closed cablecar trips and the still-open trips (egress unknown); `ptTrips` = closed pt trips + open trips with a transit ride. Result order: lines by first route in the service index; **every** facility (zeros included) in index order; OD by route, boarding stop, alighting stop.

*Inputs and outputs.* Settings `binMinutes`, `modeShiftBaselineTrips`. Feeds `CablecarKpis`, `CablecarDayWriter`, `CablecarCharts` and the cost analysis.

*Pinned by* `CablecarRideAnalysisTest#ridesTransfersAndOd`, `#everyFacilityIsListedInTheOrderOfTheIndex`, `#startIterationClearsTheIteration`, `#finishDoesNotChangeTheState`, `#aVehicleWithoutDriverEventTakesItsLineFromTheSchedule`, `#aRideBetweenTwoBusesTransfersOnBothSides`, `#modeBeforeIsTheSameTripInTheFirstIteration`, `#aTripStillOpenAtTheEndOfTheFirstIterationIsInTheBaseline`, `#modeBeforeFromTheTripsOfAReferenceRun`, `#referenceTripsWithoutTheColumnsAreRejected`, `#aRideWithoutALegBeforeHasTheEgressUnknown`; `CompanionAnalysisTest#ridesIncludeCompanionsWithTheirAgentsCategories`, `#aTripWeighsOnePlusTheCompanionsOfItsFirstCablecarLeg`, `#twoCompanionsWithOneIdInOneCabinGetTheirOwnAlightings`.

*Limits.* The alighting stop is where the cabin last arrived; a ride whose cabin's last arrival was not on its route has no alighting. The mode before compares with the first iteration (or a reference run), so plan changes of the run itself show up as shifts ([analysis.md](../analysis.md#cablecar_mode_shiftcsv)). Trip index matching needs the same plan structure in baseline and run.

## 7. Cabin operation (cabin runs, km, hours, loads)

### In plain words

Counts what the cabins did: how many cabins ran, how far and how long they drove, why each stop visit ended (full, nobody waiting, ...), and how many people were on board when each cabin left, per hour and section. Example: a cabin leaving stop A at 08:10 with 7 people on board adds 7 passengers to section A to B in hour 8.

### Under the hood

`analysis/CablecarOperationAnalysis`; handlers: arrive, depart, `CablecarStopVisitClosedEvent`. Events of other vehicles, or at a facility outside the cabin's route, are ignored (`facilityOf`).

- *Section k* of a route runs from stop k to stop k+1; its length is that of network link `CablecarIds.link(routeId, k+1)` (missing: `IllegalStateException`); its id is that of the specification section joining the two stations in either direction (`section()`).
- Departure: the cabin object is created at its first departure (`Cabin(firstDeparture)`), `nextStop = stopIndex + 1`.
- Arrival of a known cabin: `lastArrival = time`; if the stop index equals `nextStop`, `cabinMeters += section length` and `nextStop = NO_STOP`. A cabin that has not departed yet is ignored.
- Visit closed: facility `visits++`, `visitsByReason[reason]++`; if `stillWaiting > 0 && occupancy < capacity` then `leftWithFreeSeatsWhileWaiting++`; `occupancySum += occupancy`; the section that starts at this stop (if any) gets, in hour `floor(time / 3600)`, `passengers += occupancy` and `visits++`. Occupancy includes companions.
- `RouteOperation`: `cabinRuns` = cabins with at least one departure; `cabinKm = cabinMeters / 1000`; `cabinHours = sum over cabins with an arrival of (lastArrival - firstDeparture) / 3600`; `nominalCapacityPerHour = 3600 / headwaySeconds * capacity`. Example: headway 120 s, 10 seats: 3600 / 120 * 10 = 300 persons per hour and direction.
- `FacilityOperation.meanOccupancyAtDeparture = occupancySum / visits` only at stops that board (`boardingOpenOffset` present) and with visits, else NaN. `visitsByReason` is an `EnumMap` with every `CloseReason` (FULL, HEAD_DID_NOT_FIT, SHARING_LIMIT, QUEUE_EMPTY, TERMINUS, WALK_IN), zeros included.
- `SectionHour`: `passengers`, `cabinRuns` = visits, `seats = visits * capacity`, `capacity` = nominal per hour.
- *Pinned by* `CablecarOperationAnalysisTest#operationOfOneHour`, `#startIterationClearsEverything`, `#everyRouteAndStopIsListedInTheOrderOfTheSpecification`, `#onlyTheCabinsOfTheRouteCount`, `#theReverseRouteRunsAlongItsSectionsInItsOwnDirection`, `#cabinsCountWhatTheyTraverseAfterTheirFirstDeparture`, `#sectionHoursFollowTheClockAndSkipHoursWithoutVisits`, `#aCabinLeavesWithFreeSeatsOnlyIfSomeoneWaits`; `GridKpiTest#cablecarCabinKmAndHoursEqualTheKpis`.
- *Limits*: cabin-hours run from the first departure to the last arrival, so pauses at stops in between are included.

## 8. KPIs per line and station

### In plain words

Combines everything above into one row per line and iteration ("how did the line do on this day?") and one per station. Where a figure cannot be computed (division by zero, nobody rode) the cell stays empty instead of showing a fake 0.

### Under the hood

`evaluation/CablecarKpis#compute(iteration, spec, evaluations, rides, operation, costs)` returns `IterationKpis(lines, stations)`. Every ratio with denominator 0 is NaN (`ratio`).

*Per line* (pooling the evaluations whose route belongs to the line):

| KPI | Computation |
|---|---|
| `rides` | sum of `boardings` of the line's facilities (events analysis, not the ride analysis; both agree, `GridKpiTest#kpiConsistencyRulesHoldWithCompanions`) |
| `passengerKm` | `LineRides.passengerKm` (0 if the line has no ride record) |
| `transferShare` | `ridesWithTransfer / rides` (ride analysis); NaN if no record or 0 rides |
| `ptTripShare` | `agentCablecarTrips / ptTrips` (agents only, unweighted) |
| `waitMean`, `waitMedian`, `waitP95` | over all boarded waits of the line's facilities pooled, nearest rank |
| `waitMax` | pooled `maxWait`, censored minimum waits included |
| `losA` .. `losF` | pooled `entriesByGrade` counts divided by the total (NaN if 0) |
| `waitsAtLeast20Min` | sum |
| `maxQueue`, `maxOutside` | max of `maxWaiting`, max of `maxOutside` |
| `worstAreaLos` | worst (highest ordinal) area grade of the facilities, empty if none |
| `cabinRuns`, `cabinKm`, `cabinHours` | sums over the line's `RouteOperation`s |
| `seatKm` | sum of `cabinKm * capacity` per route |
| `loadFactor` | `passengerKm / seatKm` (plain: how much of the offered seat-km was used) |
| `peakSectionLoad`, `peakRoute`, `peakSection`, `peakHour` | over the section hours with `capacity > 0`: load = `passengers / capacity` (hourly nominal capacity); the highest wins, equal loads go to the earlier hour (only the hour is compared). NaN if there is no section hour with `capacity > 0`. If the best has 0 passengers the load is 0 and route, section and hour are empty |
| `cabinsLeftWithFreeSeatsWhileWaiting` | sum |
| `censored` | sum of the sizes of `censoredMinimumWaits` |
| `tripsByModeBefore` | from `LineRides` |
| `costPerDay`, `kWh` | `LineCosts.total()` and `kWh()` of the line's cablecar cost record; NaN without one (page 4) |

*Per station:* boardings, alightings and waits from the evaluation; `transferShare = (boardingsWithTransitAccess + alightingsWithTransitEgress) / (boardings + alightings)` from the ride analysis facility (NaN without a record or with 0); LOS shares, `maxQueue`, `areaLos`, `censored`.

*Mode order* `MODE_ORDER`: `cablecar`, `pt`, `car`, `walk`, other modes alphabetically, `unknown` last.

*Pinned by* `CablecarKpisTest#lineAndStationKpis`, `#aCensoredWaitLongerThanAllBoardedWaitsIsTheWaitMax`, `#aLineWithCabinsButNoRidersNamesNoPeak`, `#modeOrder`; `GridKpiTest#kpiConsistencyRulesHoldWithAWaitingAreaLimit`, `#feederTransfersShowTheBusLine`.

## 9. Over-iteration files and the report files

### In plain words

Three small files grow by one block of rows every iteration, so you can watch the cable car develop over the run. Per-iteration files describe one day in detail (per station, per minute, per passenger). Empty cells mean "unknown".

### Under the hood

All CSVs use `Csv.printer` (delimiter `global.defaultDelimiter`, record separator `\n`, header row). `Csv.number`: NaN gives an empty cell, a whole number below 1e15 is written without decimals, else `Double.toString`. `Csv.time(s)` gives `HH:MM:SS`.

*`cablecar_stats.csv`* (output root, `CablecarStatsWriter`, rewritten from the whole history every iteration; the history starts at the first iteration this analysis object saw). One row per iteration and line. Columns: `iteration, line, rides, passengerKm, transferShare, ptTripShare, waitMean, waitMedian, waitP95, waitMax, losA..losF, waitsAtLeast20Min, maxQueue, worstAreaLos, cabinRuns, cabinKm, cabinHours, seatKm, loadFactor, peakSectionLoad, peakRoute, peakSection, peakHour, cabinsLeftWithFreeSeatsWhileWaiting, censored, maxOutside, costPerDay, kWh`. `peakHour` is `Csv.time(hour * 3600)`.

*`cablecar_station_stats.csv`*: `iteration, line, route, station, stopFacility, boardings, alightings, transferShare, waitMean, waitMedian, waitP95, waitMax, losA..losF, maxQueue, areaLos, censored`.

*`cablecar_mode_shift.csv`*: `iteration, line, modeBefore, cablecarTrips`. One row per iteration, line and mode that occurs in the line's history; a mode absent in an iteration gets 0; modes in `MODE_ORDER`. Trips are weighted (agent plus the companions of its first cablecar leg).

*`cablecar_stations.csv`* (per iteration; `CablecarReportWriter#writeStations`), one row per facility. Columns: `station, route, stopFacility, boardings, alightings, waitMean, waitMedian, waitP95, waitMax, untilBoardedMean, untilDepartureMean, maxWaiting, peakHourStart, losA..F, peakLosA..F, waitsAtLeast20Min, longTrips, openTrips, requiredArea, areaPerPersonAtPeak, areaLos, nominalMu, achievedPeakMu, seatUtilisation, cabinsLeftWithFreeSeatsWhileWaiting, closedBySharingLimit, meanOccupancyAtDeparture, queueAtPeakHourEnd, drainMinutes, censored, maxOutside, walkIns, outsideWaitMean, outsideWaitMax`. `untilBoardedMean` = mean of (service end - entry), `untilDepartureMean` = mean of (departure - entry). A facility with no minutes (it only alights) has empty `peakHourStart`, `peakLos*`, `queueAtPeakHourEnd`, `drainMinutes`. `walkIns = outsideWaits.size()`; `outsideWaitMean/Max` empty without a walk-in.

*`cablecar_queue_per_minute.csv`*: one row per facility and minute of `MinuteStats`. Columns: `station, route, minute, queueEntries, servicesStarted, rho, meanWaiting, maxWaiting, waitingAtEnd, meanInService, meanWait, maxWait, waitsAtLeast20Min, losA..F (counts), waitingInside, waitingOutside`. `rho = queueEntries / nominalMu`.

*`cablecar_passengers.csv.gz`* (`PassengerFile`, gzip because of the `.gz` suffix): `person, station, route, stopFacility, vehicle, queueEntry, serviceStart, serviceEnd, boarded, cabinDeparture, wait, tripDuration, los, state, censored, feeder, feederVehicle, feederLeft` (the feeder columns are in [analysis.md](../analysis.md#cablecar_passengerscsvgz); the rows are kept and written when the file is closed after the mobsim). `censored` is true for `WAITING_AT_END` and `IN_SERVICE_AT_END`.

*Pinned by* `CablecarStatsWriterTest#historyIsRewrittenWithEveryIteration`, `#newColumnsComeLastAndOldColumnsKeepTheirOrder`, `#stationFileHasItsColumnsAndFacilityIds`, `#modeShiftListsEveryModeOfTheLineHistoryInOrder`; `CsvTest#numbersAndTimes`, `#timeIgnoresTheProcessGlobalFormat`, `#reportWriterUsesTheGivenDelimiter`; `GridKpiTest#overIterationAndDayOutputs`, `#outputSwitchesLeaveTheirFilesOut`.

## 10. The seven day files

### In plain words

Seven tables describe one day: boardings and alightings every 15 minutes, waits by arrival time, passengers per hour and section, where people came from and went to, between which stations they rode, how stop visits ended, and the pt arrivals at the stops next to each station with the persons who transfer from them. Hours or bins in which nothing happened appear as zero rows, so a chart has no holes.

### Under the hood

`evaluation/CablecarDayWriter`; bin width `binSeconds = binMinutes * 60`; times are the bin or hour start as `HH:MM:SS`.

| File | Rows | Columns | Range rule |
|---|---|---|---|
| `cablecar_boardings.csv` | facility x bin | `line, route, station, stopFacility, time, boardings, alightings` | per line from the first to the last bin with a boarding or alighting of any of its facilities; gaps are 0 |
| `cablecar_waits.csv` | facility with a wait bin x bin | `line, route, station, stopFacility, time, queueEntries, boarded, waitMean, waitP95, waitMax, waitsAtLeast20Min` | per line first to last wait bin; gap rows: 0 counts, empty waits |
| `cablecar_section_loads.csv` | section and direction x hour | `line, route, section, fromStation, toStation, time, passengers, cabinRuns, seats, capacity, loadRatio` | per line first to last hour with a visit; gap rows: 0 passengers, the route's capacity, loadRatio 0; `loadRatio = passengers / capacity`, NaN if capacity 0 |
| `cablecar_transfers.csv` | facility, side, category with rides > 0 | `line, route, station, stopFacility, side, category, rides` | per facility (in the order of the ride analysis): its `access` rows, then its `egress` rows, categories alphabetical |
| `cablecar_od.csv` | route, from, to | `line, route, fromStation, toStation, rides, passengerKm` | order of the ride analysis |
| `cablecar_feeder_arrivals.csv` | boarding stop x pt visit at one of its feeder stops | `line, route, station, stopFacility, feederStop, distance, transitLine, transitRoute, vehicle, arrival, departure, alighting, transferring` | in the order of the specification's routes and their boarding stops, then by arrival, feeder stop and vehicle; the rules and the consistency checks are in [analysis.md](../analysis.md#cablecar_feeder_arrivalscsv) |
| `cablecar_operation.csv` | facility | `line, route, station, stopFacility, visits, full, headDidNotFit, sharingLimit, queueEmpty, terminus, leftWithFreeSeatsWhileWaiting, meanOccupancyAtDeparture, walkIn` | `walkIn` (reason `WALK_IN`) comes last so that the v1 columns keep their order |

The section load ratio uses the nominal hourly capacity, not the seats of the visits, so a late hour with a single cabin cannot fake a peak.

*Pinned by* `CablecarDayWriterTest#binsHaveNoGaps`, `#theConfiguredBinWidthSetsTheTimes`, `#transfersOdAndOperation`; `GridKpiTest#overIterationAndDayOutputs`.

## 11. Charts

### In plain words

Pictures of the same numbers: six per line over the iterations, six per line for one day, and two per boarding stop (the stop chart). A dashed line marks the grade borders (for example "LOS C from 10 min").

### Under the hood

`evaluation/CablecarCharts` with MATSim's `XYLineChart` and `StackedBarChart`; the look is in `ChartStyle`. Each chart is drawn inside `draw` or `drawDay`; a `RuntimeException`, `LinkageError` or `InternalError` is logged as a warning and the other charts are still drawn. `ChartStyle#save`: English tick units (1,000), minimum auto range 1.0, MATSim logo, PNG; over-iteration charts also show whole-number iteration ticks. NaN values break the line.

*Over the iterations* (`writeStatsCharts`, 800 x 600, drawn when `charts` is on and the history has >= 2 iterations; one set per line with data): `cablecar_stats_rides_<line>.png` (rides), `_waits_` (mean, 95th percentile, maximum in minutes, markers at the wait bounds labeled for example "LOS B from 5 min"), `_los_` (stacked bars, % per grade, NaN as 0), `_queue_` (`maxQueue`, with the area marker), `_transfers_` (`transferShare` and `ptTripShare` in %), `_load_` (`loadFactor` and `peakSectionLoad` in %).

*One day* (`writeDayCharts`, 1024 x 768, title ends `, it.N`; every line gets all six, empty if there is no data): `cablecar_boardings_<line>.png` (boardings per bin, one series per boarding stop, x = bin start in hours), `_queue_` (`maxWaiting` per minute per boarding stop; at a stop with `maxOutside > 0` two more series, mean inside and mean outside), `_waits_` (mean wait per queue-entry bin in minutes, with LOS markers), `_section_loads_` (passengers per hour per section and direction, plotted at hour + 0.5, a marker per distinct nominal capacity; the axis reaches max(1.05 * data, 1.1 * highest capacity)), `_transfers_` (horizontal 100 % bars per station for boarding and alighting; the 8 biggest categories by total, ties by name, the rest as "other" in gray (110,110,110)), `_los_` (horizontal bars, day and peak hour per boarding stop, the area grade in the label).

*Stop chart* (`StopChart#write`, 1024 x 1120): `cablecar_stop_<line>_<route>_<station>.png` and `cablecar_stop_peak_<line>_<route>_<station>.png` per boarding stop, drawn from the `FeederArrivals` result. The peak chart is skipped for a stop without a peak hour. A failure to draw is logged and the run goes on. The panels, bins and colors are described in [analysis.md](../analysis.md#the-stop-chart). The chart comes from a throwaway spike that drew it from CSVs of a stress run; only its drawing code was ported, and the design document fixes the rest. The palette constants are in `ChartStyle`, and no other chart uses them.

*Area marker* (`areaMarker`): the smallest `waitingAreaSquareMeters` of the line; `persons = floor(area / areaBounds[3] + 1e-9)`; a dashed line labeled "<persons> waiting on <area> m²: LOS D/E limit"; axis from 0 to max(1.05 * data, 1.1 * persons). Nothing is drawn if no stop has an area. Example: 12 m² and 0.30 m² per person: marker at 40 people.

*LOS colours*: A (0,128,0), B (140,200,60), C (240,210,0), D (250,150,30), E (220,40,30), F (130,0,20). `ChartStyle#losHex` gives them as hex strings for the dashboard.

*Pinned by* `CablecarChartsTest#statsChartsPerLine`, `#singleValuedDataKeepsAReadableAxis`, `#dayChartsPerLine`; `GridKpiTest#graphsOffWritesCsvsButNoCharts`.

## 12. Trajectories and vehicle animation

### In plain words

Records where every cabin was and when, so a map can show moving cabins. Each cabin run becomes a path with times; the cabin appears at a station at its arrival and again at its departure, and the points in between get times in proportion to the distance.

### Under the hood

- `analysis/CablecarTrajectoryExporter` (handlers: arrive, depart, visit closed; `reset` clears). Per cabin a list of `Visit(stop index, arrival, departure, occupancy)`. A departure without a seen arrival makes a visit with only its departure. The `occupancy` of the visit-closed event (companions included) is stored on the last visit of that stop.
- `write(file)` writes `cablecar_trajectories.json`: GeoJSON `FeatureCollection`, one `Feature` per run, `LineString` of `[lon, lat, altitude, time]`; properties `vehicle`, `line`, `route`, `complete`, `heightsKnown`. Coordinates go through `CablecarGeometryExporter.toWgs84`. Station points are at arrival and departure time (arrival = departure if none was seen). Between two visits each inner vertex of the section geometry gets `time = departure + (arrival - departure) * s / length` (`s` = arc length so far). Altitude is the alignment height at that distance, or 0 if unknown; `heightsKnown` is false if any section's heights are not consistent. A section is found by station pair and reversed if the route runs against it (`CablecarGeometry.of(spec, section, reversed)`). `complete` is false if a section is missing, the run does not start at the first stop, does not end at the last stop with an arrival, or two visits are not consecutive stops (a warning is logged).
- `writeVehicles(file)` calls `CablecarVehicleAnimationWriter.write` and writes `cablecar_vehicles.json.gz` (SimWrapper vehicle-animation format, see [dashboard.md](../dashboard.md)): `{"trips": [...], "drtRequests": []}`; per trip `id`, `path` ([lon, lat] rounded to 1e-6), `timestamps` (rounded to 0.1 s), `passengers` (colour code), `vendor` 0, extras `occupancy`, `capacity`, `line`, `route`, `complete`. Colour code `colourCode(occupancy, capacity)`: 2 (yellow) if occupancy <= 0; 1 (green) if 2 * occupancy <= capacity; else 3 (red), also for capacity <= 0. Example: 3 people in a 6-seat cabin give 1, 4 people give 3. `passengers[i]` belongs to the segment from point i to point i+1.
- Switches: `writeTrajectories`, `writeVehicleAnimation`.
- *Pinned by* `CablecarTrajectoryExporterTest#t21ProgressIsMonotone`, `#t21EndpointsAreTheStations`, `#t21ReverseDirectionRunsBackwards`, `#t21MissingArrivalIsIncomplete`, `#unknownHeightsBecomeZeroAndAreFlagged`, `#singleVisitOnASectionWithoutHeightsIsFlagged`, `#visitsThatSkipAStopMakeTheRunIncompleteWithoutAborting`, `#runNotStartingAtTheFirstStopIsIncomplete`, `#resetDiscardsTheRunsOfThePreviousIteration`, `#theExportsThroughIoUtilsEqualTheDirectStreamOutput`; `GridAnalysisTest#trajectoriesAreWrittenWithTheAnalysis`, `#vehicleAnimationFileFollowsTheRecordedFormat`, `#theColourCodeMarksEmptyCabinsAndSplitsTheLoadAtHalfTheCapacity`, `#analysisSwitchesDoNotChangeOperation`.
- *Limits*: occupancy is the load on the way out of the stop; inner vertices carry the occupancy of the segment's start.

## 13. Settings: `AnalysisSettings` and the `evaluation` parameter set

### In plain words

A few knobs change how the analysis grades and groups: where the grade borders lie, how long the "rush window" is, how wide the time bins are, and which earlier run to compare modes against.

### Under the hood

`config/AnalysisSettings` is a record, built by `AnalysisSettings#of(config)` from `CablecarConfigGroup#getEvaluationParameters()` plus the group's three output switches. It is bound in `CablecarModule#installAnalysis`; the reanalysis builds it from the run's output config.

| Parameter (`cablecar.evaluation`) | Default | Rule |
|---|---|---|
| `waitBoundsMinutes` | 5,10,15,20,30 | 5 values, strictly ascending, finite, > 0 |
| `areaBoundsSquareMeters` | 1.20,0.90,0.70,0.30,0.20 | 5 values, strictly descending, finite, > 0; the 4th is the LOS D bound for the required area |
| `peakWindowMinutes` | 60 (`DEFAULT_PEAK_WINDOW_MINUTES`) | > 0 |
| `binMinutes` | 15 (`DEFAULT_BIN_MINUTES`) | divisor of 60 |
| `modeShiftBaselineTrips` | none | path relative to the config file (`getInputFileURL`); blank means none |

Switches in the `cablecar` group: `writePassengerFile`, `writeTrajectories`, `writeVehicleAnimation` (all true). Checks run in the record constructor (`checkBounds`, `checkBin`, `checkPositive`; the error text names the parameter) and in `EvaluationParameterSet#checkConsistency`. The two lists are kept as comma-separated strings (`5,10,15,20,30`) so that old config files stay valid. `binSeconds() = binMinutes * 60`; `waitBoundSeconds(i) = waitBoundsMinutes[i] * 60`.

*Pinned by* `FlesserLevelOfServiceTest#configuredBoundsMoveTheGradesAndTheRequiredArea`, `CablecarEvaluatorTest#theConfiguredPeakWindowChoosesThePeak`, `WaitBinsTest#theConfiguredBinWidthGroupsTheQueueEntries`, `CablecarDayWriterTest#theConfiguredBinWidthSetsTheTimes`, `CablecarReanalysisTest#theReanalysisTakesTheSettingsOfTheRunAndTheOverrides`, `CablecarConfigGroupTest`, `ConfigurationDocsTest`. The full parameter list is on page 5 and in [configuration.md](../configuration.md#parameter-set-evaluation).

## 14. Reading events from a file, and the reanalysis

### In plain words

The events of a finished run sit in a file. If you want different settings, or the analysis files are missing, you can replay the file through the same counters without simulating again. The files come out identical to the live ones because the same code writes them.

### Under the hood

- `events/CablecarEventsReaders#createEventsReader(eventsManager)` returns a `MatsimEventsReader` with two custom mappers: `cablecarPassengerService` to `CablecarPassengerServiceEvent#convert(GenericEvent)` and `cablecarStopVisitClosed` to `CablecarStopVisitClosedEvent#convert`. A plain `MatsimEventsReader` would pass them on as generic events and no analysis would see them.
- `CablecarPassengerServiceEvent#convert`: reads `kind` (enum `Kind`) and the optional `leg` (-1 if absent). `COMPANIONS_JOINED`: required `person`, `vehicle`, `stop`, `count`, `position`. `WALKED_IN`: `person`, `vehicle`, `stop`, `outsideSince`, `virtualTime`. Otherwise `person`, `vehicle`, `stop`, `process` (`ServiceProcess`), `virtualStart` and `virtualEnd` (only for `SERVICE_STARTED`, else NaN), `duration`. If `companionOf` is present the event becomes a companion event of that agent with `leg`. A missing or unreadable attribute throws `IllegalArgumentException` naming it (`EventAttributes`).
- `CablecarStopVisitClosedEvent#convert`: required `vehicle`, `stop`, `boarded`, `alighted`, `occupancy`, `stillWaiting`, `reason` (`CloseReason`); `companionsOnBoard` is optional (absent means no companions).
- *Pinned by* `CablecarEventsTest#bothEventTypesSurviveAWriteAndReadCycle`, `#aWalkInAndTheWalkInCloseReasonSurviveAWriteAndReadCycle`, `#companionEventsSurviveAWriteAndReadCycle`, `#aMissingOrUnreadableAttributeIsNamedInTheError`, `#theEventClassesConvertAGenericEvent`.

*`CablecarReanalysis`* (`main`, `reanalyse(run, iterations, out[, overrides])`). Command line: `--run <dir> --iterations 0,50,100 [--out <dir>] [--config:<module>.<param>=<value> ...]`; default out `<run>/cablecar-reanalysis` (`DEFAULT_OUTPUT`).

1. Iterations must be non-empty and strictly ascending (`IllegalArgumentException`).
2. Load the run's config: `output_config.xml`, else the single `<runId>.output_config.xml` (else an error with the count found). Apply the overrides (`ConfigUtils.applyCommandline`). Build `AnalysisSettings.of(config)` (a relative baseline path resolves against the output config's location). `requireBaseline` fails before anything is written if a `file:` baseline does not exist, and names the `--config:cablecar.evaluation[*=*].modeShiftBaselineTrips=<path>` override.
3. Read `[runId.]output_network.xml`, `output_transitSchedule.xml`, `output_transitVehicles.xml` (each with `.zst`, `.gz` or plain), the specification (`[runId.]output_cablecar.xml`, `output_cablecar.xml`, `[runId.]cablecar.xml`, `cablecar.xml`, first found), and the events file `ITERS/it.N/[runId.]N.events.xml[.zst|.gz]` of every iteration. All are looked up before anything is written.
4. Write the effective config as `[runId.]output_config.xml` into the output directory (skipped with a warning if the output directory is the run directory).
5. Build the index, the analyses, the trajectory exporter, the cost model (parameters from `output_cablecarCosts.xml`, else the shipped defaults with a warning) and, if the fare charges anything, a `PtFareHandler` whose money events go nowhere (with age classes the general fare is used, warning logged). Create a `CablecarIterationWriter` whose files go to `<out>/it.N/` (names built through a scratch `OutputDirectoryHierarchy`, so run id and number are placed as MATSim places them) and `<out>/` for the over-iteration files.
6. For each iteration: a fresh events manager with all handlers, `resetHandlers`, `writer.startIteration(iteration, true)` (**always writing**, whatever `writeAnalysisInterval` was), read the file, `finishProcessing`. End time: `qsim.endTime` of the output config if it is defined and >= the last event time; if it lies before the last event, a warning is logged and the last event ends the iteration; if undefined, the last event as well (`finishIteration` receives NaN and falls back to `lastEventTime`). Then `finishIteration(iteration, chartsActive(iteration, isLast, createGraphsInterval), endTime)`, "last" being the last iteration given.
7. The mode baseline is the first iteration given, unless a reference trips file is set.

*Pinned by* `CablecarReanalysisTest#filesFromTheEventsFileEqualTheLiveFiles`, `#reanalysisEqualsLiveWithCompanions`, `#theReanalysisChargesTheFaresOnlyForTheRevenue`, `#aQsimEndBeforeTheLastEventIsIgnored`, `#theReanalysisUsesTheCostParametersTheRunWrote`, `#withoutTheCostParametersFileTheReanalysisUsesTheDefaults`, `#runIdPrefixAndCommaDelimiter`, `#gzipEventsFile`, `#missingEventsFileFailsBeforeAnythingIsWritten`, `#iterationsMustBeStrictlyAscending`, `#theReanalysisTakesTheSettingsOfTheRunAndTheOverrides`, `#aRelativeBaselineIsResolvedAndTheReanalysisFindsIt`, `#aBaselineWithASpaceInItsPathIsFoundByTheReanalysis`, `#aBaselineThatIsAUrlAlreadyIsLeftAsWrittenAndRead`.

*Limits.* Equality with the live files holds when the live mobsim ended at `qsim.endTime` (or at the last event if that is undefined); a mobsim that ends earlier gives a different end time. The cost files can differ for fares with age classes ([limitations.md](../limitations.md)).

## Data flow

```
 mobsim events --+--> CablecarEventsAnalysis --> StationMeasures --> CablecarEvaluator --+
 (or events file |                               PassengerRow --> WaitBins, passengers.csv.gz
  via CablecarEventsReaders)                                                             |
                 +--> CablecarRideAnalysis ----> Result(lines, facilities, od) -----------+
                 +--> CablecarOperationAnalysis -> Result(routes, facilities, sectionHours)
                 +--> CablecarTrajectoryExporter -> trajectories.json, vehicles.json.gz   |
                 +--> cost analysis (page 4) ---> LineCosts -----------------------------+
                                                                                          v
 MobsimEndTime --> endTime                                       CablecarKpis.compute --> IterationKpis
 AnalysisSettings --> evaluator, WaitBins, writers, charts                                |
                                                                                          v
 CablecarAnalysisListener --> CablecarIterationWriter --> CablecarStatsWriter (3 over-iteration CSVs)
   (gates: OutputGates)                                |--> CablecarReportWriter (stations, queue, passengers)
 CablecarReanalysis ---------------------------------->|--> CablecarDayWriter (6 CSVs)
                                                       +--> CablecarCharts (PNG)
```

## Discrepancies found

None open. The items found while writing this page were fixed on 2026-10-31: the wording of `docs/analysis.md` (unweighted `ptTripShare`, late minutes, censored waits, peak section ties, lambda as `queueEntries` per minute), the javadocs of `CablecarEventsAnalysis` and `CablecarReportWriter`, and the name of the `GridKpiTest` test.
