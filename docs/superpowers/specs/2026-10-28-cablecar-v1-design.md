# MATSim Cablecar v1: Design

**Date:** 2026-10-28
**Status:** approved (2026-10-28), amended after the plan review on the same day (§14)
**Repository:** TUBS-IVS/matsim-cablecar
**Supersedes:** the external planning package `matsim_cablecar_architekturpaket_v14` (revisions V5–V14, 2026-10-20). That package stays outside the repository. This document is the only binding design.

Decisions marked **(decided)** were made by the project owner. Decisions marked **(proposed)** are the author's calls and are open for review. Everything else is detail for the builder.

---

## 1. Context and goal

Urban aerial cable cars (detachable gondola lifts) are planned as part of urban public transport. A gondola station works differently from a bus stop. Cabins move through the station continuously and leave after a fixed time, whether everyone got on or not. The capacity of a line therefore depends not only on cabin size and headway, but on how many people can board while a cabin is in the boarding zone.

Flesser, Shalaby & Friedrich (2024) analyse this with a time-dependent queueing model of the Kimber & Hollis type. They give level-of-service (LOS) rules for waiting time and waiting area at stations. Their model is aggregate: it does not track individual travelers, transfers or route choice, and it names detailed boarding as future research.

This project adds cable cars to agent-based MATSim:

- Agents reach a station on their simulated trips, queue, board cabins with finite capacity within fixed time windows, ride, and alight.
- SwissRailRaptor routes through the cable car like any other public transport line. Its capacity learning feeds observed congestion back into routing.
- An event-based analysis evaluates the station queues with Flesser's LOS and area rules.
- The alignment with towers and heights is exported for visualization, including animated cabin trajectories.

The extension is tested first on a small grid scenario and then applied to the Sioux Falls scenario.

## 2. Goals, non-goals, anti-goals

### 2.1 Goals (v1)

1. **Input:** cable car lines are described in a separate file `cablecar.xml` with stations, sections, headway, cabin type, station service windows, service time profiles, and optionally sharing rules, waiting areas per direction and geometry. **(decided)**
2. **Supply:** a generator turns this file into standard MATSim public transport data before the controller starts: network links, stop facilities, a transit line with one route per direction, departures, a vehicle type and one vehicle per departure. **(decided)**
3. **Operation:** cabins run exactly on schedule on the SBB deterministic transit engine, with only the mode `cablecar` deterministic. All other public transport keeps running as before. **(proposed)**
4. **Station service:** fixed alighting and boarding windows per cabin visit, finite capacity, a FIFO queue, alighting before boarding, and per-person service times (constant or drawn from a distribution) that are reproducible from the MATSim seed. An optional sharing rule lets cabins leave with free seats while the queue is short (§5.7). **(decided:** stochastic service times; the sharing rule, off by default; the detailed rules in §5 are **proposed)**
5. **Routing:** SwissRailRaptor on the standard controller path, plus capacity learning (`useCapacityConstraints`) in the learning profile of the examples. Capacity learning stays off by default until a MATSim build with the fix of §6 is used. **(decided)**
6. **Evaluation:** waiting times and queue lengths per station from the event stream during the run, classified with Flesser's waiting-time LOS and area requirement, plus the paper's throughput measures. **(decided)**
7. **Visualization:** alignment with vertices, towers and heights; GeoJSON export; cabin trajectories for animation. **(decided)**
8. **Scenarios:** a small grid test scenario first; Sioux Falls as the first larger application once the grid works. **(decided)**

### 2.2 Non-goals (v1, kept in the backlog)

- Analytical reproduction of the Flesser model (Eq. 1/2, Tables 4/5). It waits for the author's answers (Appendix A). **(decided)**
- eqasim integration and support for population samples below 100 % (sketch in Appendix C). **(decided)**
- Attaching service windows to existing public transport lines (the `existingTransit` mode of V14). **(proposed)**
- XSD schema with security validation, versioned stable hashing with golden vectors, a result snapshot store with publish/acknowledge, JMH microbenchmarks and the B00–B06 load protocol. **(decided)**
- Physical rope circulation, line-wide stops, speed changes, evacuation, wind, energy.
- DSim and multi-threaded QSim. Unsupported setups fail before the run.
- Explicit parties of travelers who ride together. The sharing rule of §5.7 represents them statistically (Appendix C). **(proposed)**

### 2.3 Anti-goals

- No second transit engine, no second waiting queue, no own router, no copies of MATSim or SBB classes, no reflection, no classes in foreign packages.
- Geometry never changes operations. Adding, moving or removing vertices and towers must not change the schedule, operational distances, random draws, boardings, routes or scores.
- No analytical waiting time on top of simulated waiting, so nothing is counted twice in scoring or routing.
- Nobody disappears. People still queuing when the simulation ends are reported as censored, not dropped.

## 3. Constraints

- **Standalone Maven project, not a matsim-libs fork. (decided)** Dependencies: `org.matsim:matsim` and `org.matsim.contrib:sbb-extensions`, plus `org.matsim:matsim-examples` in test scope for the grid, all at version **2026.0** from repo.matsim.org. **(proposed:** 2026.0 because Sioux Falls runs on it)
- Java 25, as required by MATSim 2026.0.
- Package root `org.matsim.contrib.cablecar`, Maven coordinates `org.matsim.contrib:cablecar`. This eases a later upstream contribution. **(proposed)**
- QSim time step 1 s, as in Sioux Falls. Other step sizes are rejected in v1 (§4, last point). **(proposed)**
- 100 % population in all v1 scenarios.
- Single-threaded QSim.
- No new runtime dependency: Commons Statistics (distributions) and Commons RNG (random sources) already come with MATSim 2026.0. **(proposed)**
- License GPL-2.0-or-later, as MATSim. **(decided)**
- MATSim coding conventions: English identifiers and comments, tabs, MATSim file header.
- CI builds against 2026.0. Because of the confirmed defect of §6, a second CI job runs the learning profile against the first MATSim weekly build that contains the fix. **(decided)**

## 4. How MATSim executes a stop

The design relies on these facts. They were verified in the source code of release 2026.0 and of matsim-libs main at commit `7e7251f` (2026-10-19).

- `TransitStopHandler.handleTransitStop(stop, now, leaving, entering, relocating, accessEgress, vehicle)` is the public extension point for boarding and alighting. If it returns a positive value, the engine calls it again after that many seconds. If it returns 0, the vehicle may depart. Passengers change vehicles only through `PassengerAccessEgress.handlePassengerEntering` and `handlePassengerLeaving`.
- The SBB engine (`SBBTransitQSimEngine` in 2026.0, `SBBTransitEngine` on main) gets its `TransitStopHandlerFactory` injected and creates one handler per departure vehicle. A module replaces the factory with `AbstractModule.installOverridingQSimModule(...)`. The core default binding is `ComplexTransitStopHandlerFactory`.
- Before calling the handler, SBB preselects the boarding candidates from the stop's waiting list in FIFO order, up to the free capacity. It counts the seats of passengers who are about to alight as already free. The handler therefore has to check the actual occupancy itself before it lets someone board.
- If the handler returns 0 before the scheduled departure, the SBB driver waits and calls again after 1 s.
- The deterministic engine computes the arrival at the next stop from the schedule as `max(scheduled arrival, now)`. Delays are absorbed where possible.
- SBB creates one driver and one vehicle run per departure (no vehicle blocks). Deterministic modes must be neither passenger modes nor QSim main modes.
- The QSim clock adds the step size at every step (`MobsimTimer.incrementTime`). With a 0.1 s step the clock drifts, for example to 99.9999999999986 s after 1000 steps, and events scheduled at whole seconds are then handled one step late. With 1 s, or step sizes that are powers of two, the clock stays exact. This is why v1 uses 1 s and handles sub-second service times inside the handler (§5.4).

## 5. Station service model

### 5.1 Timeline of a cabin visit

For each station and direction, `cablecar.xml` defines offsets relative to the cabin's arrival in the station:

```text
arrival (doors open) <= alighting close <= boarding open < boarding close <= rope coupling
```

The supply generator writes them into the schedule as follows **(proposed)**:

- the arrival offset of the `TransitRouteStop` is the cabin arrival;
- **the departure offset is the boarding close**;
- the time from boarding close to rope coupling is added to the travel time to the next station.

As a result, the MATSim departure is the last boarding opportunity, which is exactly what SwissRailRaptor needs to know. A traveler who reaches the queue after boarding close is routed to the next cabin. This closes the routing gap of V14 (K51/K52) without touching Raptor.

At the first station of a route the alighting window may be empty. At the last station boarding is off and only alighting happens.

`firstDepartureTime` in `cablecar.xml` means the departure seen by passengers at the first station (its boarding close). The generator sets the MATSim `Departure` time to the cabin's arrival at the first station accordingly. Times after midnight (> 24:00:00) are allowed.

### 5.2 Phases of a visit

- **ALIGHTING:** passengers whose exit is this station leave one after another. A seat becomes free when its alighting is complete. Through passengers stay on board.
- **BOARDING:** from boarding open to boarding close, the queue head is served one after another (one channel per cabin).
- **CLOSED:** from boarding close on, nobody boards. The handler returns 0 and the cabin departs.

The validator rejects a scenario before the run if:

- `capacity × maximum alighting duration > alighting window`. Everyone must always be able to get off.
- `maximum boarding duration > boarding window`. A queue head must always be able to board an empty cabin.
- a distribution is unbounded and has no explicit truncation.

It warns, without stopping the run, if `capacity × maximum boarding duration > boarding window` (`BOARDING_BUDGET`): a station is built so that a full cabin can board (owner decision 2026-10-29, §14).

If an alighting does not fit at runtime anyway, the run aborts with an invariant error. The passenger is never carried past the destination.

### 5.3 Boarding rules (proposed, taken over from V14)

- **FIFO** in the order of the stop's waiting list. **No overtaking:** if the head does not fit into the rest of the window, the cabin leaves with free seats and the head waits for the next cabin.
- **Full fit:** a service only starts if it ends by the window close. A completion exactly at the close is allowed. A positive service starting exactly at the close is not.
- **Draw once:** the service time of a person is drawn once per person, trip leg, station and process (boarding or alighting). It is kept across retries, so a head that did not fit keeps its draw for the next cabin.
- **No look-ahead:** only people already observed at the station can start. The handler never assumes future arrivals.

### 5.4 Sub-second service times at 1 s steps (proposed)

Service times such as 1.4 s must not be rounded to 2 s, because that would cut capacity by up to about 30 %. The stop service therefore keeps an internal continuous clock, similar to the way `ComplexTransitStopHandler` carries over time fractions:

- The handler is called at whole seconds. While a window is open, it asks to be called again after 1 s.
- `channelFreeAt` is the exact (virtual) time at which the current service ends. At a call at second `t`, every service that ends at or before `t` is completed through the MATSim callback with timestamp `t`. The next service starts at `max(channelFreeAt, firstSeen(person))`.
- `firstSeen` is the first call at which the person appeared in the candidate list. Agents join stops at whole seconds, so `firstSeen` is at most 1 s late, and a service never starts before the person was actually there.
- The exact virtual start and end times go into the custom service event (§7.4), so the analysis can use them. Standard events carry the second at which the callback ran, which is at most 1 s after the virtual end.

Throughput then follows the drawn durations exactly, while event times lag by less than 1 s.

Example (V14 case S3): durations 1.0, 1.4, 1.7, 1.5, 1.6 and 1.8 s in an 8 s window give virtual ends 1.0, 2.4, 4.1, 5.6 and 7.2 s. The sixth person would end at 9.0 s, does not fit, and keeps the 1.8 s draw for the next cabin.

### 5.5 Parallel boarding (decided)

Several cabins of the same station and direction may board at the same time, so their boarding windows may overlap. In real detachable gondola stations several cabins are often in the boarding zone at once. A limit of one window per queue would underestimate capacity: with a 12 s headway it allows at most 12 s of boarding per cabin.

- **Station-wide in-service marker.** A shared state per stop facility holds the persons whose boarding has started. Such a person stays in MATSim's waiting list until the callback completes, so without the marker a second cabin could pick the same person. The marker also covers windows that touch, for example a 12 s window at a 12 s headway. There, cabin n completes its last services at its closing call in the same second in which cabin n+1 opens, and SBB orders same-second calls of different vehicles by driver id. This is a marker on the existing waiting list, not a second queue.
- **Assignment rule (decided 2026-10-29).** Each cabin has one serial channel. When a cabin's channel is free, it looks at the first unmarked person in queue order (the head). Among the boarding cabins that can serve the head by their close, given each cabin's channel free time, a free seat and the fill limit of §5.7, the head goes to the one where its boarding can start first; ties go to the cabin that closes first, then to the smaller vehicle id. The first version sent the head to the cabin that closes first. Then a busy door of that cabin blocked the free door of the next one, and with a permanent queue the station reached only about 46 of a nominal 50 boardings a minute even with long windows. With the new rule and windows of at least capacity × longest boarding, every cabin leaves full. A cabin starts the head only if it is that cabin. Otherwise it leaves the head for the other cabin and starts nobody else in this call. The carry-over clock of §5.4 ensures that waiting for the next call costs no simulated time.
- **No overtaking.** If the head fits in no boarding cabin, nobody behind starts, and cabins whose window closes leave with free seats. This is the rule of §5.3, applied across the station.
- With only one cabin boarding at a time, the rules reduce to §5.3.

The author's answer to Z2 (Appendix A) may refine the assignment rule.

### 5.6 Service time model (proposed)

- Profiles are defined in `cablecar.xml` and referenced per station, direction and process. Available forms: constant, triangular, gamma, lognormal, and empirical (a CDF table).
- An optional truncation `[min, max]` samples from the conditional distribution. Values are not clipped.
- Distributions come from Commons Statistics.
- Random numbers come from a Commons RNG source seeded by a stable key: global seed, person id, leg index, station and process. The same seed gives the same draws regardless of event order; another seed gives an independent replication. The concrete key function is the builder's choice, but it must be documented and covered by a reproducibility test.

All numbers in the examples are synthetic placeholders. No empirical boarding data is available yet (Appendix A, Z1).

### 5.7 Sharing rule (decided: part of v1, off by default; the details are proposed)

While the queue is short, people often keep a cabin to their own party, and the next party waits for the next cabin. As the queue grows they accept strangers, and at peak times staff fill the cabins. MATSim agents travel alone, so v1 represents parties statistically, by a fill limit per cabin visit.

- **Rule.** `cablecar.xml` may define sharing rules with three integers: `partySize` p, `aloneUpToQueue` qa and `fullFromQueue` qf, with 1 ≤ p ≤ capacity and 0 ≤ qa < qf. A route stop that boards may reference one rule. Without a rule the fill limit is the capacity, and boarding works exactly as in §5.3–§5.5.
- **Queue pressure.** For cabin c deciding at virtual time t, q is the number of people who started boarding c during this visit plus the number of people waiting at the stop facility who were first seen at or before t and are not in service, the head included. Counting the people who already boarded c keeps the limit from falling while the cabin fills: q is the demand present for this cabin. Through passengers do not count.
- **Fill limit.** L(q) = p for q ≤ qa, the capacity for q ≥ qf, and p + ⌊(capacity − p)·(q − qa)/(qf − qa)⌋ in between.
- **Decision.** The head may start boarding c only if c's occupancy is below L(q). Occupancy counts everyone on board, through passengers included, plus a boarding in progress. Otherwise the head declines c for now, and by the no-overtaking rule nobody behind boards c either.
- **Re-evaluation and causality.** The rule is checked again at every call while the window is open. If later arrivals raise the limit, boarding resumes in the same cabin, but the head's virtual start is no earlier than the time those arrivals were first seen.
- **Parallel boarding.** A cabin at its limit cannot serve the head (§5.5), so the head goes to another boarding cabin that can, if there is one.
- **Close reason.** A cabin that leaves with free seats because its head declined it closes with `SHARING_LIMIT` (§7.4). The head keeps its service time draw for the next cabin.
- **Validation.** The validator rejects p < 1, p above the capacity of a line that uses the rule, qa < 0, qf ≤ qa, and a rule on a stop that does not board.
- **Cost.** Only stops with a rule read the full waiting list of their facility. Without a rule nothing is computed and nothing changes.

Example with 6 seats and p = 2, qa = 4, qf = 8: with three people waiting the cabin takes two and the third rides in the next cabin; with six waiting four board; with nine waiting the cabin fills up. All values are placeholders until observations are available (Appendix A, Z3).

## 6. Routing

- Standard controller path: `transit.useTransit=true`, `transit.routingAlgorithmType=SwissRailRaptor`, passenger mode `pt`, service mode `cablecar`. `cablecar` is the transport mode of the cable car routes and the only entry in `SBBPt.deterministicServiceModes`. No additional Raptor module and no own router.
- Transfers between a feeder stop and a cable car stop come from Raptor's beeline transfer search. The stop facilities must lie within its radius (`transitRouter` settings).
- Capacity learning: `swissRailRaptor.useCapacityConstraints=true` in the learning profile. Raptor then learns, per departure and stop, the latest waiting start that still got on.

**Known defect in capacity learning (confirmed).** The router reads the query cache built in `OccupancyData.buildCache`, which skips the normalization in `StopData.getSortedDepartures()`. This contradicts the comment in `OccupancyTracker` ("if nobody entered, store the departure time as latest time"). As a result:

- a departure that left nobody behind counts as available only until its last boarder started waiting, not until it departs;
- a departure without boarders inherits the value of the previous departure;
- after the last observed boarder of the day, no departure is available at all.

At a 12 s headway most cabins leave without boarders off-peak, so the effect dominates the learning results rather than biasing them. No clean local workaround exists: `buildCache` is private and the data classes are package-private.

T0 confirmed this on 2026-10-28 on 2026.0 and on 2027.0-2026w44. Arrivals at 06:59, 07:03 and 07:23 were routed to 07:20, 07:20 and no route, instead of 07:00, 07:10 and 07:30. A three-line fix that normalizes each stop in `buildCache` makes the reproduction pass, and all 102 tests in `ch.sbb.matsim.routing.pt.raptor` stay green. The defect is reported upstream as matsim-org/matsim-libs#5236, with the test and the proposed fix. The owner decided on 2026-10-28 not to open a pull request for now.

**Decision (decided):** v1 builds on 2026.0 with capacity learning off by default. The learning profile and T13 run in a second CI job against the first MATSim weekly build that contains the fix. The switch is cheap because this code depends only on core interfaces that are the same in 2026.0 and main.

## 7. Analysis and evaluation

A fresh analysis runs per iteration and reads the live event stream. It only observes and never influences boarding.

### 7.1 Measures per station and direction

- **Waiting time per person:** service start minus queue entry. Queue entry is the `AgentWaitingForPtEvent` at the station's stop facility; there is one facility per station and direction. Reported additionally: the time until boarding is complete and the time until the cabin departs.
- **Queue over time:** the number of people waiting (not yet in service) and in service, integrated piecewise-constant, plus the mean and maximum per minute.
- **Counts:** boardings and alightings, cabins that left with free seats while people waited, visits closed by the sharing rule, the mean occupancy at departure, and the queue remaining at the end (censored, with each person's minimum wait so far).
- **Throughput, in the terms of the paper's Tables 1 and 2:** queue entries per minute (arrival rate λ); the nominal capacity μ = 60 · capacity / headway in persons per minute, which is the paper's μ: capacity per hour and direction divided by 60, with full cabins (Table 2); boardings started per minute (achieved μ) and their peak; ρ = λ/μ per minute; seat utilisation, that is the mean occupancy at departure divided by the capacity. **(proposed)**

### 7.2 Flesser LOS for waiting time

Classification per Table 3 of the paper, from unrounded seconds:

| LOS | A | B | C | D | E | F |
|---|---|---|---|---|---|---|
| Wait [min] | < 5 | 5 – < 10 | 10 – < 15 | 15 – < 20 | 20 – < 30 | ≥ 30 |

The paper states these classes for trips shorter than 60 min. Each wait is therefore tagged with the duration of its trip, from the end of the previous activity to the start of the next one, with `pt interaction` activities ignored. The LOS shares count only waits of trips under 60 min. Waits of longer trips and of trips still open at the end are counted separately. **(proposed)**

- **Peak hour:** per stop facility, the 60-minute window with the most queue entries; ties go to the earliest. The report gives the LOS shares for the whole day and for the peak hour, the queue at the end of the peak hour and the minutes until it first empties. **(proposed)**
- **Course per minute:** by queue-entry minute, the mean and maximum wait, the LOS counts and the number of waits of 20 min or more. The paper takes LOS D, a maximum wait of 20 min, as its benchmark (p. 5). This is the agent-based counterpart of the W curves in the paper's Figures 3 and 4.

Flesser's `W` is an aggregate queue measure, `(L₀+L)/μ`, so individual waits are a related but different quantity. The report says so.

### 7.3 Waiting area

- **Required area:** 0.30 m²/person × maximum number of waiting persons. This is the LOS D lower bound from TCQSM, as used in the paper. The maximum is the exact one from events; the paper works with one-minute values, so its maximum can be lower. The report says so.
- Each station and direction, that is each stop facility, has its own optional waiting area `waitingAreaSquareMeters`, given on the route stop in `cablecar.xml`. Areas of different directions are never added up. **(decided)** The validator rejects an area ≤ 0 and an area on a stop that does not board.
- If an area is given, the report also shows the area per waiting person at that facility's peak and its class: A ≥ 1.20, B 0.90–1.20, C 0.70–0.90, D 0.30–0.70, E 0.20–0.30, F < 0.20 m²/person. A value exactly on a bound belongs to the better class. This is an implementation convention; the paper's notation leaves the bounds open (Appendix A, F06).
- There is no combined grade from letters.

### 7.4 Custom events

- `cablecarPassengerService`, kind `SERVICE_STARTED`: person, vehicle, stop, process, virtual start, virtual end, drawn duration.
- `cablecarPassengerService`, kind `DURATION_ASSIGNED`: only for a head that did not board the cabin, because it did not fit or declined the cabin under the sharing rule, so that its draw is visible.
- `cablecarStopVisitClosed`, once per cabin visit: vehicle, stop, boarded, alighted, occupancy at departure, people still waiting, close reason (`FULL`, `HEAD_DID_NOT_FIT`, `SHARING_LIMIT`, `QUEUE_EMPTY` or `TERMINUS`).

Standard boarding and alighting events are not duplicated. All events go through the normal `EventsManager` and into the normal events file. The analysis does not need a separate event reader.

### 7.5 Output files

Written to the iteration directories through `OutputDirectoryHierarchy`, every `writeAnalysisInterval` iterations:

- `cablecar_stations.csv`: per station and direction, boardings, alightings, waits (mean, median, p95, max), maximum queue, LOS shares for the day and the peak hour, waits of 20 min or more, waits of long and of open trips, required area, the area per person at the peak and its class where an area is given, nominal and achieved peak μ, seat utilisation, cabins that left with free seats, visits closed by the sharing rule, mean occupancy at departure, the queue at the end of the peak hour and the minutes until it empties, censored count.
- `cablecar_queue_per_minute.csv`: per station, direction and minute: queue entries (λ), boardings started, ρ, the mean and maximum number waiting, the number waiting at the end of the minute and the mean number in service; and, by queue-entry minute, the mean and maximum wait, the LOS counts and the waits of 20 min or more.
- `cablecar_passengers.csv.gz`: one row per completed or censored service, with its trip duration (detail output).

Exact columns are the builder's choice and must be documented in the README.

## 8. Geometry and visualization (decided)

### 8.1 Input

Every section in `cablecar.xml` may contain a `<geometry>` element:

- **Vertices** in order. A vertex is either a station reference or an `x`/`y` point with an optional `z` (absolute height).
- **Towers** (`support`) sit on a vertex and have a height above ground.
- **Without geometry,** the section is a straight line between the stations, flagged as schematic. No towers are invented.
- **The reverse direction** can reference the same geometry in reverse.

Rules:

- Operational distance and time never come from the geometry. `distanceMeters` and `travelTimeSeconds` are given explicitly; a missing distance defaults to the straight line between the stations.
- Heights are used only where they are given consistently. Missing heights stay missing and are not filled with zero.

### 8.2 Outputs

- `cablecar_geometry.geojson` with three layers:
  - stations (points);
  - alignment (LineString, with `z` where known);
  - towers (points with height, deduplicated across directions).

  Coordinates are WGS84, transformed from the scenario CRS with MATSim's `TransformationFactory`. For fictional coordinate systems such as `Atlantis` in the grid, `cablecar.xml` may give a `geoAnchor` (longitude and latitude of the local origin). It is used for display only. **(proposed)**
- `cablecar_trajectories.json` with one trip per cabin run:
  - coordinates `[lon, lat, altitude, timestamp]` at departure, at arrival and at every vertex in between;
  - positions interpolated by arc length between the departure and arrival events;
  - dwell time in stations as stationary points;
  - a run without an arrival event marked as incomplete.

  The format is the one used by the kepler.gl trip layer **(proposed)**. It is an interpolated display, not a physical rope simulation.

### 8.3 Invariance

The same scenario with and without geometry must produce identical events, routes and scores. Only the geometry and trajectory outputs may differ.

## 9. Configuration

Config group `cablecar`:

| Parameter | Type and default | Meaning |
|---|---|---|
| `cablecarFile` | string, required | Path to `cablecar.xml`, relative to the config file. |
| `writeAnalysisInterval` | int, 1 | Write the analysis files in the first and last iteration and every n-th iteration. 0 switches them off; operation and events are not affected. |
| `writeGeometry` | boolean, true | Write the geometry once at startup. |

The existing groups stay in charge: `qsim` (1 s step), `global.randomSeed`, `transit`, `swissRailRaptor`, `SBBPt.deterministicServiceModes`, and `controller` for output and events. The cable car module never changes them silently. The validator checks them and fails with a clear message, for example when `cablecar` is missing from the deterministic modes, the step size is not 1 s, or DSim is configured.

Activation: install `CablecarModule` and `SBBTransitModule` explicitly. The SBB config group must be registered before the scenario is created. Loading the config group alone changes nothing. `SBBTransitModule` only installs the SBB engine; the runner must also select it with `controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components))`, otherwise the core transit engine drives the cabins on the network. `CablecarQSimModule` fails fast with a clear message when the SBB engine is not among the QSim components.

## 10. Components (proposed)

| Class | Package | Responsibility |
|---|---|---|
| `CablecarModule` | root | Binds config, specification and service index; installs the analysis listeners and `CablecarQSimModule` as an overriding QSim module. Installs neither SBB nor Raptor. |
| `CablecarConfigGroup` | `config` | The three parameters of §9 and their consistency checks. |
| `CablecarReader`, `CablecarWriter` | `io` | Read and write `cablecar.xml` with MATSim's XML parser and writer infrastructure. Structural checks in the reader, no XSD. |
| `CablecarSpecification` | `specification` | Immutable domain model: stations, service windows, profiles, sharing rules, waiting areas, lines, routes, sections, frequencies, geometry (nested records). |
| `CablecarSupplyBuilder` | `supply` | Adds nodes, links (mode `cablecar`, a separate subnetwork), one stop facility per station and direction, the line, routes, departures, vehicle type and vehicles. Implements the offsets of §5.1. Stable ids with prefix `cc_`. Rejects id collisions before changing the scenario. |
| `CablecarScenarioValidator` | `supply` | All pre-run checks of §5.2, §5.5, §5.7, §7.3 and §9. Reports every problem with a code and location. |
| `CablecarServiceIndex` | `supply` | Vehicle → service (departure plus a shared route template with relative windows). |
| `CablecarQSimModule` | `qsim` | Binds the original factory under a qualifier and overrides `TransitStopHandlerFactory`. |
| `CablecarTransitStopHandlerFactory` | `qsim` | Cable car vehicle → new `CablecarTransitStopHandler`; any other vehicle → delegate. A DSim message variant for a cable car vehicle throws `UnsupportedOperationException`. |
| `CablecarTransitStopHandler` | `qsim` | Adapter between the SBB call and `CablecarStopService`. Uses the real agent objects and callbacks only. |
| `CablecarStopService` | `qsim` | State machine of one visit (§5.2–5.5, §5.7) with the carry-over clock. Testable without QSim through a small port interface. |
| `CablecarStationState` | `qsim` | One per stop facility, shared by the handlers of all cabins there: the in-service marker and the active visits with their channel free times and closes. Applies the assignment rule of §5.5 and, at stops with a sharing rule, counts the queue pressure of §5.7. Cleared per iteration. |
| `PassengerServiceTimeModel`, `DistributionServiceTimeModel` | `service` | Service time profiles of §5.6. |
| `ServiceTimeRegistry` | `service` | One draw per open process; kept on retry; removed on completion; cleared per iteration. |
| `CablecarPassengerServiceEvent`, `CablecarStopVisitClosedEvent` | `events` | The custom events of §7.4. |
| `CablecarEventsAnalysis` | `analysis` | Measures of §7.1–7.3 from events. Keeps only open episodes, rows of trips in progress and one activity end time per person in memory. |
| `CablecarAnalysisListener` | `analysis` | At the end of an iteration: evaluate and write the outputs of §7.5. |
| `FlesserLevelOfService`, `CablecarEvaluator`, `CablecarReportWriter` | `evaluation` | §7.2 and §7.3, then CSV output. |
| `CablecarGeometry` | `geometry` | Polyline with vertices, heights and towers; cumulative lengths. |
| `CablecarGeometryExporter` | `geometry` | GeoJSON of §8.2. |
| `CablecarTrajectoryExporter` | `analysis` | Trajectories of §8.2 from arrival and departure events. |
| `CreateCablecarGridExample`, `RunCablecarExample` | `examples` | The grid scenario generator and the runner. |

Dependency direction: `examples` → `supply`/`config` → module → `qsim` → `service`. Separately, `analysis` → `evaluation` → output. `service` and `evaluation` do not import QSim agents.

## 11. Scenarios

### 11.1 Grid (first test case, decided)

The base is MATSim's `pt-tutorial` scenario, loaded with `ExamplesUtils.getTestScenarioURL("pt-tutorial")` from `matsim-examples` 2026.0. It is a 3 × 3 km grid with 19 nodes and 54 links in the fictional coordinate system `Atlantis`, plus one train line.

`CreateCablecarGridExample` adds:

- a cable car with three stations A–B–C in both directions. Synthetic values: 10-seat cabins, 12 s headway, 240 s per section, an 8–12 s boarding window. Small fixtures with 6 seats cover the exact cases of §12;
- a feeder bus to A whose stop lies within the transfer radius of the cable car stop A, and a slower direct bus A–C as an alternative;
- populations for three profiles:
  - **fixed:** handcrafted plans for the exact operation tests;
  - **routed:** trips without a predefined transit route, for the Raptor tests;
  - **learning:** several iterations with capacity constraints on;
- geometry with vertices, towers and heights, plus a `geoAnchor`, so the example can be shown on a map;
- a **pulse** case for the paper's case 1 (batch arrivals from full feeder vehicles): 200 persons every 5 min at A for one hour, the load of one BRT vehicle in Table 1, all of them transferring, with low demand before and after. It runs on a separate fixture with an MDG line as in Table 2: 8 persons per cabin and 450 cabins per hour, that is a cabin every 8 s, 3,600 persons/h and μ = 60 persons/min, with overlapping boarding windows. This checks the model under the paper's arrival pattern; it is not a reproduction of the paper.

All inputs are generated locally. Tests download nothing.

### 11.2 Sioux Falls (first larger application, decided)

Demand comes from the calibrated state of matsim-siouxfalls-ptopt (about 26 % public transport). The calibrated parameters and inputs are copied into this repository at a recorded ptopt commit. The Sioux Falls runner lives here, and matsim-siouxfalls-ptopt stays untouched. The Sioux Falls base schedule has 2,040 departures with one vehicle each on 10 bus routes, which fits SBB's one run per departure.

v1 makes **one example run** with a first cable car line **(decided)**. The builder places the line sensibly, near strong demand and near bus stops, and documents the choice; the owner may override it **(decided:** placement left to the builder). The run uses the SBB engine on 2026.0 without capacity learning and a modest iteration count. It shows the extension at scale; it is neither an equilibrium run nor a policy comparison. A check of the engine switch, comparison runs without the cable car and a run with capacity learning are later work (Appendix C).

## 12. Acceptance tests (v1)

| Id | Case | Expected result |
|---|---|---|
| T0 | Raptor occupancy cache for departures that left nobody behind | Done on 2026-10-28: defect confirmed and reported as matsim-org/matsim-libs#5236 (§6). |
| T1 | Capacity: 13 waiting before the first window; 6 seats; boarding windows 20–28, 32–40, 44–52 s; constant 1 s | Boardings 6/6/1; queue waiting integral 386 person-s; integral until completed boarding 399 person-s. |
| T2 | Intermediate station: capacity 6, 4 on board, 1 alights, 10 waiting | 3 through passengers stay, 3 board, 7 remain. No seat is used before its alighting is complete. |
| T3 | Sub-second durations (V14 case S3) in a full QSim run at 1 s steps | 5 complete with virtual ends 1.0/2.4/4.1/5.6/7.2 s; the 6th keeps its 1.8 s draw for the next cabin. |
| T4 | Cutoff equality | Completion exactly at close accepted; a positive service starting at close rejected. |
| T5 | Head deferral | The head does not fit and nobody behind boards; the cabin leaves with free seats. |
| T6 | Draws | Same person on the next cabin keeps the draw. Same seed gives the same draws; another seed gives different ones. |
| T7 | Validation | Missing reference, alighting budget, boarding support, invalid sharing rule, `cablecar` not deterministic, step ≠ 1 s, DSim: each fails before the run with a specific message. |
| T8 | Factory delegation | A bus gets the default handler and the cable car its own. Without `CablecarModule` there are no cable car events. |
| T9 | First and last station | First boarding after initialization; at the terminal everyone alights and continues the plan. |
| T10 | Causality | An agent joining between two calls never starts before `firstSeen`; no event lies before an earlier one. |
| T11 | Raptor door to door | A routed trip without a predefined route uses the cable car and reaches the destination activity. |
| T12 | Departure = boarding close | A traveler reaching the queue after boarding close is routed to the next cabin. |
| T13 | Capacity learning | 7 eligible passengers, 6 seats: the one left behind boards a later cabin. After one iteration the router uses the learned availability. Runs in the weekly-build CI job (§6). |
| T14 | Feeder transfer | 20 feeder passengers of whom 7 transfer: exactly 7 cable car boardings at A. |
| T15 | Two directions, overload and drain | The queue builds up and drains; every person is accounted for. |
| T16 | Analysis | The integrals of T1 are reproduced from events; censoring at the end is correct. |
| T17 | Flesser classes | 299.9/300/600/900/1200/1800 s → A/B/C/D/E/F; 100 waiting persons → 30 m². |
| T18 | XML | Read, write, read gives an equal domain object. Invalid input (unknown reference, wrong section order) fails clearly. |
| T19 | Geometry invariance | With and without geometry: identical events, routes and scores. |
| T20 | GeoJSON | Valid WGS84; towers deduplicated; heights kept; schematic flag without geometry. |
| T21 | Trajectories | Monotone progress, correct endpoints, correct reverse direction; a missing arrival is marked incomplete. |
| T22 | Parallel boarding | Two cabins with overlapping windows serve one queue. Nobody is served twice, and the head goes to the cabin where it can start first, on a tie to the one that closes first. Touching windows (close and open in the same second, in both call orders) never select a person twice. Throughput exceeds that of one cabin at a time. With windows that fit a full cabin, a permanent queue fills every cabin. |
| T23 | Sharing rule, fill limit | 6 seats, p = 2, qa = 4, qf = 8, constant 1 s: 3 waiting → 2 board and the cabin closes with `SHARING_LIMIT`, the third boards the next cabin; 6 waiting → 4 board; 9 waiting → 6 board (`FULL`). With 2 through passengers and 3 waiting nobody boards. Without a rule all 3 board the first cabin. |
| T24 | Sharing rule, growing queue | The head is declined; arrivals first seen at 5 s raise the limit; the head boards the same cabin with virtual start 5 s, not earlier. |
| T25 | Sharing rule, parallel boarding | A cabin at its limit leaves the head to another boarding cabin that can take it; nobody is served twice, in both call orders. |
| T26 | Paper case 1, feeder pulse | 200 persons every 5 min at A on the MDG-like fixture (8 seats every 8 s): nominal μ = 60 persons/min; the queue entries per minute show the pulses; the queue builds at each pulse and is empty before the next; every person boards; required area = 0.30 m² × maximum queue. |
| T27 | Paper measures | From synthetic events: λ, ρ, achieved μ and the waits by queue-entry minute are exact; the peak hour is the window with the most queue entries; a wait whose trip lasts 60 min or more is left out of the LOS shares and counted, and a wait of a trip still open at the end is counted as open. |

## 13. Order of work

0. Done: T0 confirmed the Raptor defect, reported as matsim-org/matsim-libs#5236. A pull request with the fix is not part of this plan; the owner decided against one for now.
1. Project skeleton: Maven, MATSim 2026.0, Java 25, CI build, license file. Grid baseline with stock SBB, with the cable car as an ordinary deterministic line and the default stop handler.
2. `cablecar.xml` reader and writer, specification, supply generator, validator (T7, T18).
3. Service time model and registry (T6).
4. Stop service state machine and station state against a fake port (T1–T5, T22 and the sharing rule T23–T25 as unit tests).
5. SBB integration: handler, factory, QSim module, custom events (T3 in a full run, T8–T10).
6. Analysis, Flesser evaluation and outputs (T16, T17, T27), then the feeder pulse on the grid (T26).
7. Raptor tests on the grid (T11–T15; T13 in the weekly-build CI job).
8. Geometry, GeoJSON, trajectories (T19–T21).
9. Sioux Falls: copy the calibrated ptopt inputs, add the first cable car line and make the example run.

## 14. Owner decisions (2026-10-28)

The builder check raised four questions. All are decided:

- **Version strategy** if T0 confirms the defect: 2026.0 with capacity learning off by default, the defect is reported upstream, and the learning profile runs against the first weekly build with the fix (§6).
- **Parallel boarding** is part of v1, with a station-wide in-service marker (§5.5).
- **Sioux Falls:** the calibrated state of matsim-siouxfalls-ptopt; the runner lives in this repository (§11.2).
- **License:** GPL-2.0-or-later (§3).

The review of the implementation plan added these decisions:

- **Sharing rule:** part of v1, off by default (§5.7). Explicit parties stay later work (Appendix C).
- **Waiting areas:** one optional area per station and direction (§7.3).
- **Sioux Falls:** one example run, with a line that the builder places and documents (§11.2); no comparison runs.
- **Paper alignment:** the paper's elements are covered where possible. v1 adds the observation-only measures of §7.1–7.3 and the pulse case T26; feeder-headway sweeps, the event-arrival case and station layout stay later work (Appendix C). The selection follows a check against the paper's full text on 2026-10-28.
- **Upstream fix:** no pull request for now; the issue stays open as reported (§6).
- **Repository:** stays private for now.
- **Plan decisions:** all builder decisions listed in the plan are accepted, except the waiting area, which the owner changed as above, and the Sioux Falls engine baseline, which was dropped.

The review of the first Sioux Falls run (2026-10-29) added:

- **Full cabins:** a station is built so that a full cabin can board, so the nominal capacity can be used. The head goes to the cabin where it can start first (§5.5), the examples use boarding windows of 24 s for 10 seats and at most 2 s per person, and the validator warns about shorter windows (`BOARDING_BUDGET`, §5.2).

No open decisions remain for v1.

---

## Appendix A: Questions for the author (Morten Flesser)

These open points come from the V14 review of the paper and from the plan review. Items F01–F08 concern the analytical model; Z1–Z4 concern the agent-based model, for which the paper gives no boarding parameters. None of the answers blocks v1: they refine placeholder values and rules later.

- **F01, Eq. (1), auxiliary term A.** The printed denominator is μ·t·(1−C). For C = 1, the case used in the paper, this divides by zero. Both boundary conditions hold only with denominator μt + (1−C) and a minus sign before 2(1−C)(L₀+ρμt), as in Kimber & Hollis (1979): L(0) = L₀ and the Pollaczek-Khinchine steady state. The printed form gives L ≈ 0 instead of 10 at the start for L₀ = 10. Is that the form used for the results?
- **F02, update and W.** Is L in Eq. (1) the total queue at the end of the interval or only the increase? In the Kimber & Hollis form it is the total, and then W = (L₀+L)/μ counts the initial queue twice. Is t the interval length (1 min), and does L at the end of a minute become L₀ of the next?
- **F03, 20-minute limit.** Table 3 puts W = 20 min formally into LOS E, while the text accepts slight exceedances at the end of the hour. Which rule produced the minimum headways in Table 4?
- **F04, rounding in Table 2.** Which μ was used: MDG 60 or 8 × 8 = 64 persons/min; TDG-TRI 133, 133.3 or 134?
- **F05, Figure 5 (events).** What exactly does the x-axis show? How do the 3,600–8,200 persons/h of Table 1 relate to the 1,260/1,575/2,100/2,800 persons of continuous cumulated arrivals?
- **F06, area class bounds.** Table 3 notes shared bounds (for example 0.30–0.70 and 0.20–0.30 m²/person). Which class applies exactly on a bound?
- **F07, Table 5.** Are the unrounded maximum queue lengths behind the area values available? Some entries are given only as "≥" or "≈0".
- **F08, script and 7.5-minute headway.** Are the calculation script and the curve data of the figures available? How was a feeder pulse every 7.5 min assigned to the one-minute intervals?
- **Z1, service times.** Are there measurements or literature on boarding and alighting time per person, and on how long a cabin spends in the boarding and alighting zones?
- **Z2, parallel boarding.** How many cabins are loaded at the same time in a real station, and how are people distributed among them? v1 implements the rule of §5.5; the answer may refine it.
- **Z3, sharing.** How full do cabins leave, depending on the queue when they arrive? Of interest are typical party sizes, the queue length from which strangers share a cabin, and whether staff fill cabins at peak times. v1 implements the fill limit of §5.7 with placeholder values; observations would calibrate `partySize`, `aloneUpToQueue` and `fullFromQueue`.
- **Z4, waiting areas.** Do stations have separate waiting areas per direction, for example at intermediate stations? Does the area rule of Table 3 apply per direction? v1 takes one optional area per station and direction (§7.3).

## Appendix B: Changes versus V14

**Kept:**

- SBB engine plus a delegating stop handler factory.
- A separate `cablecar.xml`.
- FIFO, full fit, draw once, no look-ahead.
- Flesser LOS and area evaluation.
- Geometry, GeoJSON and trajectories.
- The grid sample.
- SwissRailRaptor with capacity learning.

**Changed:**

- A standalone repository instead of a matsim-libs fork.
- MATSim 2026.0 instead of the pinned 2027.0-SNAPSHOT commit.
- A 1 s step with a carry-over clock instead of 0.1 s.
- Departure offset = boarding close instead of a planned Raptor hook.
- Simple keyed seeding instead of a versioned hash with golden vectors.
- Three config parameters instead of four (`supplySource` dropped together with `existingTransit`).
- Parallel boarding with a station-wide in-service marker instead of one boarding window per queue.
- Waiting areas per station and direction instead of per station.

**Added:**

- A sharing rule, so that cabins can leave with free seats while the queue is short (§5.7).
- Measures in the paper's terms: λ, μ and ρ, waits by queue-entry minute, the peak hour by queue entries and the 60-minute trip condition of the LOS classes (§7.1–7.3), plus the pulse case T26.

**Dropped for v1:**

- `existingTransit`.
- XSD and security validation.
- The result snapshot store (V14 C23).
- JMH and the load protocol.
- The analytical reproduction (V14 C31/C32).

V14's plan step U04 still mentions a "custom-event mapper" and the test `CablecarEventsRoundTripTest`. Both are stale and have no counterpart here.

## Appendix C: Later work (sketch)

- **eqasim:** eqasim routes with SwissRailRaptor but executes public transport legs with `EqasimTransitEngine`, which teleports them by schedule without vehicles (`useScheduleBasedTransport=true`). A hybrid would work like this:
  - the eqasim engine declines legs on `cablecar` routes;
  - SBB simulates only the cable car, which needs a route filter that SBB does not have yet;
  - mode choice sees the queue only through Raptor's capacity learning, because `PtPredictor` reads the routed waiting time.
- **Samples below 100 %:** cabins with 6–10 seats cannot be scaled down. Preferred approach: background demand at the station, that is, virtual persons from the arrival profile of previous iterations, with zero background at 100 %. Alternatives: corridor upsampling with car PCE weighting, or a separate 100 % corridor model for station design.
- **Explicit parties:** friends who travel together, for example from joint plans, board one cabin as a group, instead of the statistical party size of §5.7.
- **Sharing sensitivity:** the Sioux Falls line with and without the sharing rule, to show how much capacity riding alone costs once Z3 gives realistic values.
- **Cabin count from demand (owner idea, 2026-10-29, postponed):** size the number of cabins on the rope, and with it the headway, from the busiest quarter hour of the previous iteration, the way DRT sizes a fleet. One headway for the whole day, as operators dimension a line for its peak; the same headway in both directions, because all cabins share one rope; damped updates every few iterations and frozen before the end. Option: park part of the cabins between the peaks (automatic garages exist, regular daytime use is rare), with a changeover of about one round trip. Postponed because the example runs exist to find out the demand of a line in the first place.
- **Sioux Falls studies:** a check of the engine switch (one mobsim pass with the standard and the SBB engine on the same plans), comparison runs without the cable car, and a run with capacity learning once a MATSim build contains the fix of §6.
- **From the paper:**
  - feeder-headway sweeps that give simulated counterparts of Tables 4 and 5, after F03 and F07;
  - the event-arrival case (continuous inflow of 3,600–8,200 persons/h) compared with Figure 5, after F05;
  - presets for the technologies of Table 2 (MDG, BDG, TDG, TDG-TRI), after F04;
  - the service variability C, estimated from the times between boardings, together with the analytical reproduction;
  - the interpersonal-distance classes of Table 3 and station layout or pedestrian flow, which the paper names as future research;
  - a hard limit on the waiting area with an overflow queue (an idea from the V5 notes, not from the paper);
  - station access levers the paper names, such as longer walkways and ticket validation in closed systems, as extra access time;
  - the effect of feeder headway variability on waits, which the paper names as future work; the simulated feeders of v1 already vary.
- Aerial tramways stay out of scope, as in the paper.
