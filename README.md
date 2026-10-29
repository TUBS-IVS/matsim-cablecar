# matsim-cablecar

Urban aerial cable cars (gondola lifts) for MATSim.

A cable car runs as a regular public transport line with many small vehicles.
The SBB deterministic transit engine executes it exactly on schedule, and
SwissRailRaptor routes passengers through it like any other line. A custom
transit stop handler adds what a gondola station needs: fixed boarding windows,
finite cabin capacity and per-passenger boarding and alighting times. An
event-based analysis evaluates the station queues with the level-of-service and
area rules of Flesser, Shalaby & Friedrich (2024). The alignment, towers and
heights can be exported as GeoJSON and as cabin trajectories for visualization.

## Status

v1 is under construction. The design spec lives in `docs/superpowers/specs/`.

- Target: MATSim 2026.0, Java 25
- First test case: a small grid scenario
- First larger application: the Sioux Falls scenario

## Requirements

- JDK 25. In PowerShell, run `. .\scripts\env.ps1` first. It selects the newest
  Temurin 25 under `C:\Program Files\Eclipse Adoptium` for the current shell only.
- Maven comes with the wrapper (`mvnw`, Maven 3.9.8).

## Build

```powershell
. .\scripts\env.ps1
.\mvnw verify
```

## Activation

Register the SBB config group before the scenario is created, add the cable car supply, then install
`SBBTransitModule` and `CablecarModule` explicitly. `SBBTransitModule` only installs the SBB engine; the QSim
components select it. Without that line the core transit engine would drive the cabins on the network, and the cable
car stop handler factory refuses to start.

```java
Config config = ConfigUtils.loadConfig(path, new CablecarConfigGroup(), new SBBTransitConfigGroup());
Scenario scenario = ScenarioUtils.loadScenario(config);
CablecarSupplyBuilder.addCablecars(scenario);
Controler controler = new Controler(scenario);
controler.addOverridingModule(new SBBTransitModule());
controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components));
controler.addOverridingModule(new CablecarModule());
controler.run();
```

`CablecarModule` checks the configuration again, binds the specification and the keyed service time draws, and
replaces the transit stop handler factory: cable car vehicles get the cable car stop handler, every other vehicle the
default handler (`ComplexTransitStopHandlerFactory`); a custom stop handler factory you set for other vehicles is replaced. It installs neither SBB nor SwissRailRaptor. Loading the config group alone changes nothing.

The handler writes two event types into the normal events file:

| Event type | Attributes | When |
|---|---|---|
| `cablecarPassengerService` | `kind` (`SERVICE_STARTED` or `DURATION_ASSIGNED`), `person`, `vehicle`, `stop`, `process` (`BOARDING` or `ALIGHTING`), `duration`; `virtualStart` and `virtualEnd` for `SERVICE_STARTED` | A service starts, with its exact virtual times; or a queue head did not board the cabin and keeps its draw for a later one. |
| `cablecarStopVisitClosed` | `vehicle`, `stop`, `boarded`, `alighted`, `occupancy`, `stillWaiting`, `reason` (`FULL`, `HEAD_DID_NOT_FIT`, `SHARING_LIMIT`, `QUEUE_EMPTY`, `TERMINUS`) | Once per cabin visit, when the cabin may depart. |

Event times are the whole second of the engine call; standard boarding and alighting events are not duplicated.
Station states and open draws are new in every iteration.

## Configuration

Config group `cablecar`:

| Parameter | Type and default | Meaning |
|---|---|---|
| `cablecarFile` | string, required | Path to `cablecar.xml`, relative to the config file. |
| `writeAnalysisInterval` | int >= 0, 1 | Write the analysis files in the first and last iteration and every n-th iteration. 0 switches them off; operation and events are not affected. |
| `writeGeometry` | boolean, true | Write the geometry once at startup. |

The existing groups stay in charge, and the cable car module never changes them silently. `CablecarSupplyBuilder.addCablecars(scenario)` validates them together with `cablecar.xml` and throws a `CablecarValidationException` that lists every problem as `CODE at location: message`. Nothing is added to the scenario then. Call it before you create the `Controler`. The config must have:

| Setting | Code |
|---|---|
| `SBBPt` registered and `cablecar` in `SBBPt.deterministicServiceModes` | `NOT_DETERMINISTIC` |
| `cablecar` not in `transit.transitModes` | `PASSENGER_MODE` |
| `cablecar` not in `qsim.mainModes` | `MAIN_MODE` |
| `qsim.timeStepSize` = 1 | `TIME_STEP` |
| `controller.mobsim` = `qsim` (no DSim, no Hermes) | `MOBSIM` |
| `qsim.numberOfThreads` = 1 | `THREADS` |
| `qsim.flowCapFactor` and `qsim.storageCapFactor` = 1 | `SAMPLE_SIZE` |
| `transit.useTransit` and `transit.usingTransitInMobsim` true | `TRANSIT_OFF` |
| a `geoAnchor` in `cablecar.xml`, or a `global.coordinateSystem` that `TransformationFactory` can transform to WGS84 (a fictional CRS such as `Atlantis` cannot), while `writeGeometry` is on or `writeAnalysisInterval > 0` | `GEO_TRANSFORM` |

## The `cablecar.xml` format

The reader checks the structure (elements, attributes, references, order). The validator checks the meaning. All offsets are seconds relative to the cabin's arrival at the station, and all times and durations are whole seconds.

| Code | Rule |
|---|---|
| `MISSING_REFERENCE` | A stop that boards has no `boardingProfile`, a stop after the first has no `alightingProfile`, or a profile, rule, cabin type or section is unknown. |
| `WINDOW_ORDER` | `0 <= alightingClose <= boardingOpen < boardingClose <= ropeCoupling` is violated, the last stop has boarding attributes, a route has fewer than two stops, or `firstDeparture` is before the first `boardingClose`. |
| `WHOLE_SECONDS` | An offset, `ropeCoupling`, `headwaySeconds`, `travelTimeSeconds`, `firstDeparture` or `lastDeparture` is not a whole second, or `lastDeparture < firstDeparture`. |
| `HEADWAY` | `headwaySeconds <= 0`. |
| `TRAVEL_TIME` | `travelTimeSeconds <= 0` on a section. |
| `ALIGHTING_BUDGET` | capacity x longest alighting duration > `alightingClose`. Everyone must be able to get off. |
| `BOARDING_SUPPORT` | Longest boarding duration > `boardingClose - boardingOpen`. A queue head must fit into an empty cabin. |
| `UNBOUNDED_PROFILE` | A gamma or lognormal profile has no truncation. |
| `NON_POSITIVE_DURATION` | The smallest possible duration of a profile is <= 0. |
| `SHARING_RULE` | `partySize < 1`, `aloneUpToQueue < 0` or `fullFromQueue <= aloneUpToQueue`; a stop references a rule with a `partySize` above the line's capacity; or a stop that does not board references a rule. |
| `WAITING_AREA` | `waitingAreaSquareMeters <= 0`, or a stop that does not board gives an area. |

## Geometry

Geometry is for display only and never changes operations: the same specification with and without `<geometry>` gives identical events, routes and scores (T19). With `writeGeometry` on, the run writes `cablecar_geometry.geojson` to the output directory at startup, a GeoJSON `FeatureCollection` in WGS84 with three layers:

| Layer | Geometry | Properties |
|---|---|---|
| `station` | `Point` | `id`, `name` |
| `alignment` | one `LineString` per section | `line`, `section`, `from`, `to`, `schematic`, `distanceMeters` (the operational distance), `geometricLength` (the 2-D arc length of the drawn line) |
| `tower` | `Point`, deduplicated by coordinate across all sections and lines | `section`, `heightAboveGround` |

A section without `<geometry>` is a straight line between its stations and has `schematic=true`; no towers are invented. A section may be run in reverse by the opposite route (`CablecarGeometry.of(spec, section, true)`). Heights are never invented: a coordinate of an alignment carries z only if every vertex of the section, the stations included, has one; a tower carries z if its vertex has one. Missing heights stay missing.

The coordinates are transformed with the `geoAnchor` of `cablecar.xml` if there is one, otherwise with `TransformationFactory` from `global.coordinateSystem`. The anchor is the longitude and latitude of the coordinate origin, and the display transform is equirectangular with R = 6 371 000 m: `lat = lat0 + y / R` and `lon = lon0 + x / (R cos lat0)`, in degrees. Use it for fictional CRSs such as `Atlantis`. If neither works and the geometry or analysis files are written, the validator reports `GEO_TRANSFORM`; fix it by adding a `geoAnchor` or by switching the outputs off (`writeGeometry=false`, `writeAnalysisInterval=0`).

## Cabin trajectories

In the same iterations that write the analysis files, `CablecarTrajectoryExporter` writes `ITERS/it.N/N.cablecar_trajectories.json`, a GeoJSON `FeatureCollection` in the kepler.gl trip format. It uses the same WGS84 transform as the geometry export (`geoAnchor`, else `global.coordinateSystem`). Each cabin run is one `Feature` with a `LineString` of `[lon, lat, altitude, time]` points; the time is in seconds of the simulation day.

- At each stop, the station appears twice: at the arrival time and at the departure time (the dwell).
- Between two stops, every vertex of the section appears at the time `dep_i + (arr_{i+1} - dep_i) * s / length`, where `s` is the arc length along the section; a route against the direction of a section runs it reversed.
- The altitude is the interpolated height of the alignment. kepler.gl needs four values per point, so an unknown height is written as 0 and the feature has `heightsKnown=false`; it is `true` only if every section of the run has heights.
- The properties are `vehicle`, `line`, `route`, `complete` and `heightsKnown`. A run whose last event is a departure without a following arrival ends at that departure and has `complete=false`.

The trajectories come from the vehicle arrival and departure events and are for display only.

## Service time draws

Boarding and alighting durations come from the profiles of `cablecar.xml`. A truncated profile is a conditional distribution, not a clipped one: `quantile(u) = F^-1(F(lo) + u (F(hi) - F(lo)))`. Each draw is keyed, so it does not depend on the order of events and a passenger who is retried for the next cabin keeps the same draw. Key function: let `h` be the FNV-1a 64-bit hash of the UTF-8 string `personId|legIndex|stationId|process` (`process` is `BOARDING` or `ALIGHTING`). The uniform number is `RandomSource.SPLIT_MIX_64.create(h ^ globalSeed).nextDouble()`.

## Parallel boarding

Several cabins of one station and direction may board at the same time from one queue; each head goes to the boarding cabin that closes first among those that can serve it. Virtual service times do not depend on the order in which the engine calls the cabins of one second. With touching windows (one cabin closes in the second in which the next opens), the person reported by a `DURATION_ASSIGNED` event may depend on that call order, while the virtual times do not.

## Departure time and SwissRailRaptor

The planned departure of a cabin at a stop that boards is its boarding close (a stop without boarding: its alighting close). SwissRailRaptor's planned boarding time is therefore a timetable bound, not a guarantee: a traveler who reaches the queue shortly before the close can take the next cabin when the boarding cannot finish in time, by up to one service time plus 1 s.

`stillWaiting` in the `cablecarStopVisitClosed` event and the statistic `cabinsLeftWithFreeSeatsWhileWaiting` count people already in service with another cabin at parallel-boarding stops.

## Sharing rule

While the queue is short, people often keep a cabin to their own party; as the queue grows they accept strangers. A `sharingRule` element defines this with three integers, and a route stop that boards may reference one rule through its `sharingRule` attribute:

- `partySize` p: the fill limit while the queue is short;
- `aloneUpToQueue` qa: up to this queue pressure the limit is p;
- `fullFromQueue` qf: from this queue pressure on the limit is the capacity; in between it rises as `p + floor((capacity - p) (q - qa) / (qf - qa))`.

The queue pressure q of a cabin is the number of people who started boarding it in this visit plus the people waiting at the stop who were first seen by the decision time and are not in service. The head boards only while the cabin's occupancy (through passengers and a boarding in progress included) is below the limit; otherwise it declines the cabin, nobody behind it boards that cabin, and it goes to another boarding cabin if one can take it. Arrivals that raise the limit let boarding resume, but never earlier than they were first seen. A cabin that leaves with free seats for this reason closes with `SHARING_LIMIT`.

The rule is off by default: without a rule the limit is the capacity and nothing is computed. All values are placeholders until observations are available; for example, with 6 seats and p = 2, qa = 4, qf = 8, a cabin takes 2 of 3 waiting, 4 of 6, and fills up with 9.

## Capacity learning

`swissRailRaptor.useCapacityConstraints` is off by default. On MATSim 2026.0 the occupancy query cache of SwissRailRaptor skips the `latestWaitStart` normalization ([matsim-org/matsim-libs#5236](https://github.com/matsim-org/matsim-libs/issues/5236)), so departures that left nobody behind look unavailable and the router finds no cable car route for late departures. The test `CapacityLearningTest` (T13, tag `capacity-learning`) checks this; the default build skips it and on 2026.0 it fails.

To run it by hand: `.\mvnw test -Pcapacity-learning`; with a weekly build that contains the fix add `-Dmatsim.version=2027.0-2026wNN`.

The weekly CI job `capacity-learning` (Mondays 04:00 UTC and on every push) is switched off until the repository variable `MATSIM_FIXED_VERSION` is set. The owner switches it on once a weekly build contains the fix: `gh variable set MATSIM_FIXED_VERSION --body 2027.0-2026wNN`. T13 must then pass.

## Analysis outputs

`CablecarModule` also installs an events analysis. It reads the live event stream of every iteration and only
observes, so it never changes boarding. In the first and the last iteration and every `writeAnalysisInterval`-th
iteration, it writes three analysis files and the cabin trajectories into the iteration directory, for example `ITERS/it.0/0.cablecar_stations.csv`. The
files do not depend on `controller.writeEventsInterval`. All files use `;` as separator. Times and waits are in
seconds, and an unknown value is an empty cell. Each stop facility is one station and direction.

How the analysis measures a passenger:

- The queue entry is the `AgentWaitingForPtEvent` at the facility.
- The service start and end are the virtual times of the `SERVICE_STARTED` boarding event. They can lie before or after the event that reports them.
- The passenger counts as boarded at the `PersonEntersVehicleEvent`.
- The departure is the cabin's `VehicleDepartsAtFacilityEvent` at that facility.
- The wait is the service start minus the queue entry.
- A trip runs from the end of the last activity that is not a stage activity (`pt interaction`) to the start of the
  next such activity.

A wait enters the statistics of its queue-entry minute when its trip ends. People still waiting or in service at the
end of the iteration are censored. They are reported with their minimum wait so far and never dropped.

`cablecar_stations.csv`, one row per stop facility:

| Column | Meaning |
|---|---|
| `station`, `route`, `stopFacility` | Station id, route id and transit stop facility id. |
| `boardings` | Passengers who entered a cabin here. |
| `alightings` | Alightings started here (`SERVICE_STARTED` with process `ALIGHTING`). |
| `waitMean`, `waitMedian`, `waitP95`, `waitMax` | Waits of the boarded passengers (service start − queue entry). Percentiles use the nearest rank. |
| `untilBoardedMean` | Mean of service end − queue entry. |
| `untilDepartureMean` | Mean of cabin departure − queue entry, over passengers whose cabin left. |
| `maxWaiting` | Exact maximum number of people waiting (not yet in service), from the events. |
| `peakHourStart` | First minute (index, minute m covers [60 m, 60 m + 60) s) of the 60-minute window with the most queue entries; ties go to the earliest. Empty without a queue. |
| `losA` … `losF` | Shares (0–1) of the day's waits per Flesser grade, over trips under 60 min; waits of long and of open trips are excluded. |
| `peakLosA` … `peakLosF` | The same shares for the waits of people who entered the queue in the peak hour; empty without a queue. |
| `waitsAtLeast20Min` | Waits of 20 min or more, over all boarded passengers. |
| `longTrips` | Waits of trips of 60 min or more; they are left out of the LOS shares. |
| `openTrips` | Waits of trips still open at the end, or whose start is unknown; they are left out of the LOS shares. |
| `requiredArea` | 0.30 m² × `maxWaiting`. |
| `areaPerPersonAtPeak` | `waitingAreaSquareMeters` of the route stop divided by `maxWaiting`. |
| `areaLos` | Flesser grade of `areaPerPersonAtPeak`. |
| `nominalMu` | 60 × capacity / headway, persons per minute. |
| `achievedPeakMu` | Largest number of boardings started in one minute. |
| `seatUtilisation` | `meanOccupancyAtDeparture` / capacity. |
| `cabinsLeftWithFreeSeatsWhileWaiting` | Visits closed with `stillWaiting > 0` and `occupancy < capacity`. At parallel-boarding stops `stillWaiting` also counts people already in service with another cabin. |
| `closedBySharingLimit` | Visits closed with reason `SHARING_LIMIT`. |
| `meanOccupancyAtDeparture` | Mean `occupancy` of the visit-closed events, at stops that board. |
| `queueAtPeakHourEnd` | People waiting at the end of the last peak-hour minute; empty without a queue. |
| `drainMinutes` | Minutes from that minute to the first minute that ends with nobody waiting; empty if the queue never empties or there is no queue. |
| `censored` | People still waiting or in service at the end. |

`areaPerPersonAtPeak` and `areaLos` stay empty if the route stop has no `waitingAreaSquareMeters` or if nobody waited.
A share is empty if there are no waits to share. A facility that only alights has no queue, so its peak-hour columns are empty.

`cablecar_queue_per_minute.csv` has one row per facility and clock minute, from the facility's first to its last
change of the queue. A facility that never boards has no rows.

| Column | Meaning |
|---|---|
| `station`, `route`, `minute` | Facility and clock minute (index). |
| `queueEntries` | People who entered the queue in this minute (λ). |
| `servicesStarted` | Boardings whose virtual start lies in this minute (achieved μ). |
| `rho` | `queueEntries / nominalMu`; empty if `nominalMu` is not positive. |
| `meanWaiting`, `maxWaiting` | Time-weighted mean and maximum number of people waiting in this minute. |
| `waitingAtEnd` | People waiting at the end of this minute. |
| `meanInService` | Time-weighted mean number of people in boarding service. |
| `meanWait`, `maxWait` | Mean and maximum wait of the people who entered the queue in this minute and boarded. |
| `waitsAtLeast20Min` | Of these, waits of 20 min or more. |
| `losA` … `losF` | Of these, counts per Flesser grade, over trips under 60 min. |

The queue counts change at the queue entry (+1 waiting), at the virtual service start (−1 waiting, +1 in service) and
at the virtual service end (−1 in service). They are integrated piecewise constant. A virtual time can lie before or after the
event that reports it (a boarding can start virtually after the reporting call when alighting finished early); the analysis assumes at most one
boarding window before it, so the analysis buffers these change points briefly and integrates
them in time order. The curve ends at the time of the last event.

`cablecar_passengers.csv.gz` has one row per completed or censored boarding:

| Column | Meaning |
|---|---|
| `person`, `station`, `route`, `stopFacility` | Passenger and facility. |
| `vehicle` | Cabin; empty while waiting. |
| `queueEntry`, `serviceStart`, `serviceEnd` | Queue entry and virtual service times. |
| `boarded` | Time of the `PersonEntersVehicleEvent`. |
| `cabinDeparture` | Time the cabin left the facility; empty if it never left. |
| `wait` | Service start − queue entry; for `WAITING_AT_END` the minimum wait, end − queue entry. |
| `tripDuration` | Duration of the trip; empty if the trip was still open at the end. |
| `los` | Flesser grade of the wait; only for boarded passengers of trips under 60 min. |
| `state` | `BOARDED`, `WAITING_AT_END` or `IN_SERVICE_AT_END`. |

Notes on the comparison with Flesser, Shalaby & Friedrich (2024):

- Flesser's W = (L₀ + L)/μ is an aggregate queue measure. The report shows individual waits instead. The two are
  related but not the same quantity.
- The paper states its LOS classes for trips shorter than 60 min. The LOS shares and counts therefore include only
  those trips. Waits of longer trips and of trips still open at the end are counted separately.
- The required area uses the exact maximum queue from the events. The paper works with one-minute values, so its
  maximum, and with it its area, can be lower.

## License

GPL-2.0-or-later, see `LICENSE`.

## Reference

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable
cars into public transit: Operational capacity limits due to passenger queuing at
stations. *Journal of Public Transportation* 26, 100094.
[doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)
