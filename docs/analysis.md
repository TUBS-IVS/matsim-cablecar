# Analysis

[← Documentation index](README.md)

An events analysis measures the queue of every station and direction during the run and writes files and charts for the cable car. This page lists every column and chart, explains how a passenger and the KPIs are measured and which Flesser level-of-service (LOS) classes apply, and shows how to read the charts of the Sioux Falls study.

## Files

`CablecarModule` also installs an events analysis. It reads the live event stream of every iteration and only observes, so it never changes boarding. It writes three groups of output:

- **Per-iteration files** (the three v1 files, the cabin trajectories, the seven day files and the two cost files of [One day in detail](#one-day-in-detail)) go into the iteration directory, for example `ITERS/it.0/0.cablecar_stations.csv`. They are written in the first iteration, in the last iteration and in every `writeAnalysisInterval`-th iteration. `cablecar.writePassengerFile`, `writeTrajectories` and `writeVehicleAnimation` leave out the passenger file, the trajectories and the cabin animation one by one. The last iteration is the one the controller reports as last, so an early end by a termination criterion counts. `writeAnalysisInterval` 0 switches them off.
- **Over-iteration files** (`cablecar_stats.csv`, `cablecar_station_stats.csv`, `cablecar_mode_shift.csv`, see [Over the iterations](#over-the-iterations)) go into the output directory. They are written in every iteration, whatever `writeAnalysisInterval` is, and rewritten from the history of the run.
- **Charts** follow `controller.createGraphsInterval`: they are drawn in the last iteration and in every n-th iteration, and 0 switches them off. The per-iteration charts are also drawn only in iterations that write per-iteration files.

The files do not depend on `controller.writeEventsInterval`. The CSV files use `global.defaultDelimiter` as separator, `;` by default. Times and waits are in seconds, and an unknown value is an empty cell. Each stop facility is one station and direction. A `controller.runId` prefixes every file name, as in every MATSim output.

The trajectories are described in [Visualization](visualization.md#cabin-trajectories).

## How a passenger is measured

- The queue entry is the `AgentWaitingForPtEvent` at the facility.
- The service start and end are the virtual times of the `SERVICE_STARTED` boarding event. They can lie before or after the event that reports them.
- The passenger counts as boarded at the `PersonEntersVehicleEvent`.
- The departure is the cabin's `VehicleDepartsAtFacilityEvent` at that facility.
- The wait is the service start minus the queue entry.
- A trip runs from the end of the last activity that is not a stage activity (`pt interaction`) to the start of the next such activity.

**Samples below 100 %.** At `cablecar.sampleSize` below 1, every companion (see [Model](model.md#samples-below-100-)) is measured as a person, so all station figures have full scale: queues, queue entries, waits, boardings, alightings, LOS, the waiting area and the occupancy. A companion differs from an agent in four points:

- **Queue entry.** The analysis learns of a group from `COMPANIONS_JOINED`, which the first cabin call that sees the agent in the queue writes. Each companion gets the queue entry of its agent's `AgentWaitingForPtEvent`. That entry can lie minutes before the report. The queue curve of a facility is therefore integrated only up to the earliest queue entry whose group is not known yet. A group is known at its `COMPANIONS_JOINED`, at the agent's own service start, or when a visit at the facility closes after the entry: that visit saw the agent, and an agent without companions gets no report. At a sample size of 1 this hold only delays the integration and changes no figure.
- **Boarded.** A companion has no `PersonEntersVehicleEvent`. It counts as boarded when the visit of the cabin in which its boarding started closes. Its `boarded` time in `cablecar_passengers.csv.gz` is its virtual service end.
- **Trip.** A companion's trip starts and ends with its agent's trip. If the agent's trip ends before the companion boards (the group was split over two cabins), the companion's trip ends there too.
- **Id.** A companion's row in `cablecar_passengers.csv.gz` has its own id `<agentId>#c<k>`. The id carries no leg, so an agent that comes back to a station while a companion of its earlier leg still waits there has two companions with one id. The companion events and `COMPANIONS_JOINED` therefore carry the attribute `leg`, the agent's leg index, and the analyses match companions by id and `leg`. Events without `leg` (written before it existed) are matched by id alone.

**Last scheduled boarding close.** Each boarding facility has its own cutoff, the last scheduled MATSim departure of its route plus the departure offset at that stop. The actual queue entry must be strictly earlier to count towards the operational queue, waiting times and LOS. This applies to station and line figures, the peak-hour window, area occupancy, minute profiles and wait bins. If all entries are late, the wait and area grades and LOS shares are empty. Observed boardings, alightings and cabin occupancy still describe actual vehicle use.

Entries at or after the cutoff appear in the passenger file with an empty LOS. The iteration history counts distinct real agents who arrived late. In a sample, each affected agent counts once regardless of group size. For a positive count, the passenger ID, route and queue-entry time identify the event for tracing the trip and any feeder connection. The target for the final iteration of the 500-iteration Sioux Falls study is zero affected agents.

Each operational wait contributes to its queue-entry minute. For boarded passengers, the trip end determines whether the wait is eligible for LOS. For someone still waiting when the mobsim ends, the elapsed time since queue entry gives a lower bound. For someone already in service, the service start fixes the wait. Both cases contribute to the station and line maximum wait and LOS shares, even if the final cabin has already closed. The analysis uses the simulation time of the `MobsimBeforeCleanupEvent` as its end time. Means, medians and percentiles use completed boardings.

**Events out of order (K7).** The analysis expects the events in time order, as the events manager of a run delivers them. An event whose minute is already closed (the minute ends at or before the last event time minus the longest boarding window and one second) is counted as late and still handled: its queue entry, its service and its wait count in their own minutes, and no trip is left open. Only its change of the queue curve, if the curve is already integrated past its time, counts from the time the curve has reached, in that minute. Every iteration with such events logs one warning with the late events among all events, the queue changes counted later than their time, and the unmatched events. The grid test runs have none.

## `cablecar_stations.csv`

One row per stop facility:

| Column | Meaning |
|---|---|
| `station`, `route`, `stopFacility` | Station id, route id and transit stop facility id. |
| `boardings` | Passengers who entered a cabin here. |
| `alightings` | Alightings started here (`SERVICE_STARTED` with process `ALIGHTING`). |
| `waitMean`, `waitMedian`, `waitP95`, `waitMax` | Waits of the boarded passengers (service start − queue entry). Percentiles use the nearest rank. `waitMax` also covers the censored minimum waits. |
| `untilBoardedMean` | Mean of service end − queue entry. |
| `untilDepartureMean` | Mean of cabin departure − queue entry, over passengers whose cabin left. |
| `maxWaiting` | Exact maximum number of people waiting (not yet in service), from the events. |
| `peakHourStart` | First minute (index, minute m covers [60 m, 60 m + 60) s) of the peak window (`cablecar.evaluation.peakWindowMinutes`, 60 min by default) with the most queue entries; ties go to the earliest. Empty without a queue. |
| `losA` … `losF` | Shares (0–1) of the day's waits per Flesser grade, over trips under 60 min, plus the censored people at the end; waits of long and of open trips are excluded. |
| `peakLosA` … `peakLosF` | The same shares for the waits of people who entered the queue in the peak hour; empty without a queue. |
| `waitsAtLeast20Min` | Waits of 20 min or more, over all boarded passengers. |
| `longTrips` | Waits of trips of 60 min or more; they are left out of the LOS shares. |
| `openTrips` | Waits of trips still open at the end, or whose start is unknown; they are left out of the LOS shares. |
| `requiredArea` | The LOS D bound of the area (the fourth of `areaBoundsSquareMeters`, 0.30 m² by default) × `maxWaiting`. |
| `areaPerPersonAtPeak` | `waitingAreaSquareMeters` of the route stop divided by the most people waiting inside at once (`maxWaiting` without a waiting area limit). |
| `areaLos` | Flesser grade of `areaPerPersonAtPeak`. |
| `nominalMu` | 60 × capacity / headway, persons per minute. |
| `achievedPeakMu` | Largest number of boardings started in one minute. |
| `seatUtilisation` | `meanOccupancyAtDeparture` / capacity. |
| `cabinsLeftWithFreeSeatsWhileWaiting` | Visits closed with `stillWaiting > 0` and `occupancy < capacity`. At parallel-boarding stops `stillWaiting` also counts people already in service with another cabin. |
| `lateArrivalAgents` | Distinct real agents entering this facility at or after its last scheduled boarding close. |
| `freeSeatStopsWithWaiting` | Boarding visits closing below capacity with at least one operational passenger in the interval [queue entry, individual service start). A passenger whose service in a parallel cabin has already started is in service. Someone still waiting can count at several closes. |
| `closedBySharingLimit` | Visits closed with reason `SHARING_LIMIT`. |
| `meanOccupancyAtDeparture` | Mean `occupancy` of the visit-closed events, at stops that board. |
| `queueAtPeakHourEnd` | People waiting at the end of the last peak-hour minute; empty without a queue. |
| `drainMinutes` | Minutes from that minute to the first minute that ends with nobody waiting; empty if the queue never empties or there is no queue. |
| `censored` | People who entered before the scheduled close and were still waiting or in service at the end. |
| `maxOutside` | Most people waiting outside a full waiting area at once; 0 without a `waitingAreaCapacity`. |
| `walkIns` | People who waited outside and walked in; 0 without a limit. |
| `outsideWaitMean`, `outsideWaitMax` | Mean and maximum time of the walk-ins outside, in seconds (`virtualTime` − `outsideSince` of the `WALKED_IN` event); empty without a walk-in. |

`areaPerPersonAtPeak` and `areaLos` stay empty if the route stop has no `waitingAreaSquareMeters` or if nobody waited. A share is empty if there are no waits to share. A facility that only alights has no queue, so its peak-hour columns are empty.

### Waiting area limit

With a `waitingAreaCapacity` the analysis splits the people who wait into those inside the waiting area and those outside, see [Waiting area limit](model.md#waiting-area-limit). At a stop with capacity *C*, the number outside at time *t* is `max(waiting(t) − C, 0) + walkingIn(t)`, and the number inside is the rest of those waiting. `walkingIn(t)` counts the people in their walk-in, the `walkInSeconds` after the `virtualTime` of their `WALKED_IN` event: they hold a place but are not in the area yet. This is the physical bound. `walkIns`, `outsideWaitMean` and `outsideWaitMax` describe the people who walked in and stay on the `WALKED_IN` events. `maxWaiting` and `meanWaiting` stay the total of both. The area LOS (`areaPerPersonAtPeak`, `areaLos`, `worstAreaLos`) uses the people inside, because only they stand on the area; `requiredArea` stays 0.30 m² × `maxWaiting`, the area needed if all of them stood inside.

Because the counts follow the physical bound, people who are still outside at the end of the run count as outside, although they have no `WALKED_IN` event. During the first-cabin burst described in [Limitations](limitations.md#waiting-area-limit) the engine lets more people in than the analysis shows inside, because it sees everyone only when the first cabin arrives. The queue chart of one day shows, at a stop where somebody waited outside, two more series with the mean number inside and outside.

## `cablecar_queue_per_minute.csv`

One row per facility and clock minute, from the facility's first to its last change of the queue. A facility that never boards has no rows.

| Column | Meaning |
|---|---|
| `station`, `route`, `minute` | Facility and clock minute (index). |
| `queueEntries` | People who entered the queue in this minute: the arrival rate λ per minute. |
| `servicesStarted` | Boardings whose virtual start lies in this minute (achieved μ). |
| `rho` | `queueEntries / nominalMu`; empty if `nominalMu` is not positive. |
| `meanWaiting`, `maxWaiting` | Time-weighted mean and maximum number of people waiting in this minute. |
| `waitingAtEnd` | People waiting at the end of this minute. |
| `meanInService` | Time-weighted mean number of people in boarding service. |
| `meanWait`, `maxWait` | Mean wait of the people who entered the queue in this minute and boarded; the maximum wait of these people and of the censored ones of the minute (minimum waits). |
| `waitsAtLeast20Min` | Of these, waits of 20 min or more. |
| `losA` … `losF` | Of these, counts per Flesser grade, over trips under 60 min and the censored people of the minute. |
| `waitingInside`, `waitingOutside` | Time-weighted mean number of people waiting inside and outside the waiting area in this minute; they add up to `meanWaiting`. Without a waiting area limit `waitingOutside` is 0. |

The queue counts change at the queue entry (+1 waiting), at the virtual service start (−1 waiting, +1 in service) and at the virtual service end (−1 in service). They are integrated piecewise constant. A virtual time can lie before or after the event that reports it (a boarding can start virtually after the reporting call when alighting finished early); the analysis assumes at most one boarding window before it, so the analysis buffers these change points briefly and integrates them in time order. The curve ends at the end of the mobsim.

## `cablecar_passengers.csv.gz`

One row per completed or censored boarding (not written with `cablecar.writePassengerFile` false):

| Column | Meaning |
|---|---|
| `person`, `station`, `route`, `stopFacility` | Passenger and facility. |
| `vehicle` | Cabin; empty while waiting. |
| `queueEntry`, `serviceStart`, `serviceEnd` | Queue entry and virtual service times. |
| `boarded` | Time of the `PersonEntersVehicleEvent`; for a companion its virtual service end. |
| `cabinDeparture` | Time the cabin left the facility; empty if it never left. |
| `wait` | Service start − queue entry; for `WAITING_AT_END` the minimum wait, end − queue entry. |
| `tripDuration` | Duration of the trip; empty if the trip was still open at the end. |
| `los` | Flesser grade of the wait; for boarded passengers of trips under 60 min and for censored people. |
| `state` | `BOARDED`, `WAITING_AT_END` or `IN_SERVICE_AT_END`. |
| `censored` | `true` for `WAITING_AT_END` and `IN_SERVICE_AT_END` (the wait is a minimum), else `false`. |
| `scheduledBoardingClose` | Last scheduled boarding close at this facility, in simulation seconds. |
| `afterBoardingClose` | True when queue entry is at or after that close. The row has no LOS and its wait is excluded from operational measures. |
| `feeder` | How the person came to the queue: the transit line of the nearest transit ride before it in the same trip, otherwise the mode of the leg directly before it (normally `walk`). `unknown` if the queue entry has no open trip, if the trip has no leg before the cable car leg, or, for a companion, if the agent had no queue entry at that stop in the trip. For a boarded passenger this is the access category of the ride. |
| `feederVehicle` | The transit vehicle of that ride; empty unless `feeder` is a transit line. |
| `feederLeft` | Time the person left that vehicle, in seconds; empty unless `feeder` is a transit line. |

A companion has the feeder of its agent. A person who still waits or is in service at the end has a feeder too. The three feeder columns come last, so a reader that selects columns by name is not affected. The file keeps the rows of the iteration in memory and writes them when it is closed after the mobsim, so the feeder columns are complete.

## Over the iterations

Three files in the output directory hold one record per iteration, so you can follow the cable car over the run. They are rewritten in every iteration from a history kept in memory, as core's `modestats.csv` is. The history starts at the first iteration of this run. Each file has a `line` column, and the charts are drawn per line with the line id as suffix.

### Definitions

- **Ride.** One person entering a cabin at a facility. The rides of a line equal the sum of `boardings` of its facilities in `cablecar_stations.csv`. A ride ends with the person leaving the vehicle. The alighting facility is the one at which the cabin last arrived. A ride still on board at the end of the iteration has no alighting facility: its station is `unknown` and it has no passenger-km.
- **Trip.** As in [How a passenger is measured](#how-a-passenger-is-measured): from the end of an activity that is not a stage activity to the start of the next one. The trip index is the person's count of such activity ends in the iteration.
- **Access and egress category of a ride.** The transit line of the nearest transit ride before (access) or after (egress) the ride within the same trip. Without one, it is the mode of the leg directly before or after, for example `walk`. A bus line that runs in both directions as two lines in the schedule, such as `Line3` and `Line3_r`, appears as two categories. The category is `unknown` if the trip is still open at the end (egress), if no leg lies before the ride (access), or if no leg lies after it (egress). The ride of a person who left the cabin but whose trip had not ended is therefore an `unknown` egress.
- **Transfer share.** The share of rides whose access or egress category is a transit line, whichever line it is. A transfer share per station counts the rides boarding there with a transit line as access, plus the rides alighting there with a transit line as egress, divided by the boardings plus the alightings of that station and direction.
- **Pt trip.** A trip with at least one transit ride.
- **Pt trip share.** The cable car trips of the line (trips with at least one ride on the line) divided by all pt trips of the iteration.
- **Mode of a trip.** What the person actually travelled, checked in this order: `cablecar` if the trip has a ride on any cable car line; `pt` if it has transit rides but none on a cable car; `walk` if all its legs are walk legs, whatever their routing mode; otherwise the routing mode of its first leg, or its leg mode if the routing mode is missing.
- **Mode before.** For each cable car trip of iteration i, the mode of the trip with the same person and trip index in the baseline. By default the baseline is the first iteration of the run (`controller.firstIteration`), with the trip modes defined above; in the first iteration every cable car trip has the mode before `cablecar`. With `cablecar.evaluation.modeShiftBaselineTrips` the baseline is the `output_trips.csv.gz` of a reference run, for example the same scenario without the cable car: the mode before is the `main_mode` of the row with the same `person` and `trip_number` (MATSim numbers the trips of a plan from 1 between activities that are not stage activities, as the analysis does), also in the first iteration, so a cable car trip there has the mode its trip had in the reference run. A reference run with a cable car gives `pt` for its cable car trips, its main mode. The delimiter of the file is found from its header (`;`, `,` or a tab). In both cases the mode before is `unknown` if that trip is not in the baseline, for example because the person's activity chain changed, or if its `main_mode` is empty; the log says how many trips were found.
- **Passenger-km.** The length of the cable car links between the boarding and the alighting stop. The link length of a section is its `distanceMeters`, or the straight line between its stations if that is missing.
- **Cabin run.** One cabin, that is one departure.
- **Cabin-km.** The sum of the lengths of the sections that the cabins traversed.
- **Cabin-hours.** The sum over the cabin runs of the last arrival minus the first departure.
- **Seat-km.** Cabin-km times the capacity of the cabin type.
- **Load factor.** Passenger-km divided by seat-km.
- **Section load.** The passengers on a section in a clock hour: the sum of `occupancy` of the visit-closed events at the start facility of the section in that hour.
- **Nominal capacity of a route.** 3600 / headway × cabin capacity, persons per hour and direction.
- **Section load ratio.** The section load divided by the nominal capacity of the route. It does not use the seats offered, because an hour at the end of service can hold a single cabin, and a ratio against its seats would reach 1 and fake a peak.
- **Peak section load.** The highest section load ratio of the line over its sections, both directions and all hours. Ties compare only the hour: the earliest hour wins, and with equal load and equal hour the first section of the line stays.
- **Companions.** Below a sample size of 100 %, a companion's ride is a ride. It counts in the rides, passenger-km, transfers, OD, boardings and alightings, and in the section loads and occupancy. It has the access and egress category of its agent's ride on the same leg. It begins at the companion's virtual boarding end and ends at the stop and virtual end of its alighting service. Companions are drawn per leg, so a companion trip is defined by the first cable car leg of the agent's trip: an agent's cable car trip of a line counts 1 + the companions of that leg, with the agent's mode before. This weight applies to every trip count, so the total of `cablecarTrips` in `cablecar_mode_shift.csv` equals the line's cable car trips. The pt trip share stays per agent: it divides the agents' cable car trips by the agents' pt trips, because the other pt riders have no companions and a share is a ratio of the sample. The mode of an agent's trip ignores its companions. If only the companions rode, because the agent never boarded, their rides count but the trip does not, so the rides can exceed the cable car trips.

### `cablecar_stats.csv`

One row per iteration and line:

| Column | Meaning |
|---|---|
| `iteration`, `line` | Iteration and cable car line. |
| `rides` | Rides of the day. |
| `passengerKm` | Passenger-km of all rides. |
| `transferShare` | Share (0–1) of rides with another transit line directly before or after. |
| `ptTripShare` | Cable car trips of the line divided by all pt trips. Both count agent trips without the weight of companions, so below sample size 1 the share is that of the real agents. |
| `waitMean`, `waitMedian`, `waitP95`, `waitMax` | Waits of all facilities of the line pooled, in seconds. Percentiles use the nearest rank. `waitMax` also covers the censored minimum waits. |
| `losA` … `losF` | Pooled LOS shares (0–1), over trips under 60 min and the censored people. |
| `waitsAtLeast20Min` | Waits of 20 min or more. |
| `maxQueue` | Highest `maxWaiting` of the line's facilities. |
| `worstAreaLos` | Worst `areaLos` of the line's facilities; empty if no facility has a waiting area. |
| `cabinRuns`, `cabinKm`, `cabinHours`, `seatKm` | Operation of the day. |
| `loadFactor` | Passenger-km divided by seat-km. |
| `peakSectionLoad`, `peakRoute`, `peakSection`, `peakHour` | The peak section load ratio, its route (the direction), its section id and the start of its hour (`HH:MM:SS`). If every section load of the line is 0, the ratio is 0 and route, section and hour are empty. |
| `cabinsLeftWithFreeSeatsWhileWaiting`, `freeSeatStopsWithWaiting` | Sum of each visit count over the line's facilities, as in `cablecar_stations.csv`. |
| `lateArrivalAgents` | Distinct real agents with a late entry on this line in this iteration. |
| `iterationLateArrivalAgents` | Distinct affected real agents across all lines, repeated on each line row of the iteration. |
| `censored` | People who entered before the scheduled close and were still waiting or in service at the end. |
| `maxOutside` | Highest `maxOutside` of the line's facilities; 0 without a waiting area limit. |
| `costPerDay` | Total cost of the line and simulated day in USD (capital, staff, maintenance, insurance, energy and overhead, see [Costs](costs.md#the-cost-model)). |
| `kWh` | Electric energy of the line and day, signed (a net feed-in is negative), from the energy model. |

### `cablecar_station_stats.csv`

One row per iteration and stop facility. It has no chart.

| Column | Meaning |
|---|---|
| `iteration`, `line`, `route`, `station`, `stopFacility` | Iteration and facility. |
| `boardings`, `alightings` | Boardings and alightings at the facility. |
| `transferShare` | Transfer share of the facility, see the definitions. |
| `waitMean`, `waitMedian`, `waitP95`, `waitMax` | Waits of the boarded passengers, in seconds; `waitMax` also covers the censored minimum waits. |
| `losA` … `losF` | LOS shares (0–1), censored people included. |
| `maxQueue` | `maxWaiting` of the facility. |
| `areaLos` | Flesser grade of the waiting area per person; empty without a waiting area. |
| `censored` | People who entered before the scheduled close and were still waiting or in service at the end. |

### `cablecar_mode_shift.csv`

One row per iteration, line and mode before. A mode that the line did not have in an iteration but had in another one gets 0 trips.

| Column | Meaning |
|---|---|
| `iteration`, `line` | Iteration and cable car line. |
| `modeBefore` | Mode of the same trip in the baseline (the first iteration, or the reference run's trips), or `unknown`. |
| `cablecarTrips` | Cable car trips of the line in this iteration with that mode before. |

The mode before compares an iteration with the first iteration of the run. The mode before therefore also counts the relaxation of the run itself: people who change their plans between the first and the later iteration show up as a mode shift, whether or not the cable car caused it. With `cablecar.evaluation.modeShiftBaselineTrips` pointing to the trips of the run without the cable car, the baseline is that run instead. The shift reads as the effect of the cable car only if the run starts from the output plans of a run without the cable car.

### Charts over the iterations

The charts are in the output directory, 800 × 600 px, one per line. `<line>` is the line id. They are drawn only if the history has at least two iterations.

| File | Content |
|---|---|
| `cablecar_stats_rides_<line>.png` | `rides` per iteration. |
| `cablecar_stats_waits_<line>.png` | `waitMean`, `waitP95` and `waitMax` in minutes, with dashed markers at the wait bounds of the LOS grades (`waitBoundsMinutes`, 5, 10, 15, 20 and 30 min by default). The axis scales to the data, so a marker above the data stays outside the plot. |
| `cablecar_stats_los_<line>.png` | Stacked bars of `losA` … `losF` per iteration, in %. |
| `cablecar_stats_queue_<line>.png` | `maxQueue` per iteration. A dashed marker shows how many people fit on the smallest waiting area of the line at the LOS D bound per person (0.30 m² by default), the LOS D/E limit. The axis scales to the data, so the marker stays outside the plot while the queues are shorter. There is no marker if no stop of the line has a waiting area. |
| `cablecar_stats_transfers_<line>.png` | `transferShare` and `ptTripShare` in %. |
| `cablecar_stats_load_<line>.png` | `loadFactor` and `peakSectionLoad` in %, on one axis. |

## One day in detail

Seven files, six line charts and two charts per boarding stop describe the day of one iteration. They are in `ITERS/it.N/` with the prefix `N.`, for example `ITERS/it.0/0.cablecar_boardings.csv`, in the iterations of `writeAnalysisInterval`. The charts also need `controller.createGraphsInterval`.

Charts over the iterations leave a gap where a value is empty (NaN): the line breaks instead of joining the neighbours. Time columns are `HH:MM:SS` and give the start of the bin. Boardings and waits use bins of `cablecar.evaluation.binMinutes` (15 min by default), section loads use bins of 1 h. For each line, the rows run without gaps over the line's range of bins; a bin without events has zero counts and empty waits. The range differs by file:

- `cablecar_boardings.csv`: from the first to the last bin with a boarding or alighting of the line, for every facility of the line.
- `cablecar_waits.csv`: from the first to the last bin with a queue entry of the line, for every facility with at least one queue entry.
- `cablecar_section_loads.csv`: from the first to the last hour with a visit of the line, for every section and direction with visits.

### `cablecar_boardings.csv`

One row per facility and bin (15 min by default).

| Column | Meaning |
|---|---|
| `line`, `route`, `station`, `stopFacility` | Facility. |
| `time` | Start of the bin. |
| `boardings`, `alightings` | Boardings and alightings in the bin. |

### `cablecar_waits.csv`

One row per boarding facility and bin of the queue entry (15 min by default). The waits are those of the people who entered the queue in the bin and boarded.

| Column | Meaning |
|---|---|
| `line`, `route`, `station`, `stopFacility` | Facility. |
| `time` | Start of the bin. |
| `queueEntries`, `boarded` | People who entered the queue in the bin, and of these those who boarded. |
| `waitMean`, `waitP95`, `waitMax` | Waits in seconds. Mean and 95th percentile are those of the boarded people; `waitMax` also covers the censored minimum waits of the bin. |
| `waitsAtLeast20Min` | Waits of 20 min or more. |

### `cablecar_section_loads.csv`

One row per section, direction and clock hour.

| Column | Meaning |
|---|---|
| `line`, `route`, `section`, `fromStation`, `toStation` | Section and direction. |
| `time` | Start of the hour. |
| `passengers` | Section load of the hour. |
| `cabinRuns` | Cabin visits at the section's start facility in the hour. |
| `seats` | Seats offered in the hour: the visits at the start facility times the cabin capacity. |
| `capacity` | Nominal capacity of the route, persons per hour. |
| `loadRatio` | `passengers` / `capacity`; empty if `capacity` is 0. A gap row (an hour without riders) carries the route's capacity and a `loadRatio` of 0. |

### `cablecar_transfers.csv`

One row per facility, side and category with at least one ride.

| Column | Meaning |
|---|---|
| `line`, `route`, `station`, `stopFacility` | Facility. |
| `side` | `access` for rides boarding there, `egress` for rides alighting there. |
| `category` | Transit line or leg mode, or `unknown`. |
| `rides` | Rides. |

### `cablecar_od.csv`

One row per route, boarding station and alighting station with rides. It has no chart. Rides that are still on board at the end have the `toStation` `unknown` and no passenger-km.

| Column | Meaning |
|---|---|
| `line`, `route`, `fromStation`, `toStation` | Route and stations. |
| `rides`, `passengerKm` | Rides and their passenger-km. |

### `cablecar_operation.csv`

One row per facility. It has no chart.

| Column | Meaning |
|---|---|
| `line`, `route`, `station`, `stopFacility` | Facility. |
| `visits` | Cabin visits of the facility. |
| `full`, `headDidNotFit`, `sharingLimit`, `queueEmpty`, `terminus` | Visits per close reason. |
| `leftWithFreeSeatsWhileWaiting` | Visits that closed with people waiting and free seats. |
| `meanOccupancyAtDeparture` | Mean occupancy of the visit-closed events. |
| `walkIn` | Visits closed with the close reason `WALK_IN`: the queue head was still walking in from the outside queue of a full waiting area, see [Model](model.md#waiting-area-limit). Always 0 without a `waitingAreaCapacity`. |

### `cablecar_costs.csv` and `cablecar_energy.csv`

The daily costs and the hourly energy of the lines (design section 12). `cablecar_costs.csv` has one row per cable car line and per other transit line that ran, with the cost components, vehicle-km, vehicle-hours, passengers, cost per passenger and per passenger-km, kWh, fare revenue and the share of the total that rests on unsourced parameters; `cablecar_energy.csv` has one row per cable car line and clock hour. Every column, formula and default is on the [Costs](costs.md#output-files) page. Both files are written in the same iterations as the other day files, and not at all with `cablecar.analysis` off. A run without a cable car writes `cablecar_costs.csv` for its buses.

### `cablecar_feeder_arrivals.csv`

One row per boarding stop and pt visit at one of its feeder stops, in the order of the specification's routes and their boarding stops, then by arrival, feeder stop and vehicle. It is the table behind the timetable strip of [the stop chart](#the-stop-chart). A boarding stop is a stop of a cable car route with a boarding window.

| Column | Meaning |
|---|---|
| `line`, `route`, `station`, `stopFacility` | The cable car boarding stop. |
| `feederStop` | The transit stop facility of the visit. |
| `distance` | Beeline from the station to the feeder stop, in whole metres. |
| `transitLine`, `transitRoute`, `vehicle` | The visiting vehicle and its line and route. |
| `arrival`, `departure` | `HH:MM:SS`; hours can exceed 24. A visit still open at the end of the iteration has an empty `departure`. |
| `alighting` | Persons who left the vehicle during the visit, drivers excluded. |
| `transferring` | Persons of the visit who entered the queue of this boarding stop. |

**Feeder stops.** A feeder stop of a boarding stop is a transit stop facility that another transit line than the stop's own serves and that lies within `transitRouter.maxBeelineWalkConnectionDistance` of the station, beeline and inclusive. This is the distance within which the router lets people transfer, so every transfer it can produce starts at a feeder stop. Stops of other cable car lines count like bus stops. There is no extra parameter, see [Other MATSim settings](configuration.md#other-matsim-settings).

**Visits.** A visit starts with the arrival of a transit vehicle at a feeder stop and ends with its departure from there. A vehicle that arrives twice has two visits. The line and route come from the vehicle's latest `TransitDriverStartsEvent`; a vehicle without one takes them from the schedule, and the log counts both. Visits of the boarding stop's own line are left out.

**Transferring.** A person transfers at a visit if the person entered the queue of the boarding stop (boarded or not), the `feeder` is a transit line, the `feederVehicle` is the visiting vehicle, and `feederLeft` lies within the visit, from arrival to departure inclusive. A leave counts at one visit at most: the vehicle's latest visit at a feeder stop of this boarding stop that arrived at or before the leave, if the leave lies inside it. An open visit holds every leave from its arrival on. Entries still waiting or in service at the end count too. A visit at a stop that feeds two boarding stops has its own count for each. Each analysed iteration logs one INFO line with the number of transit-fed queue entries that matched no visit, for example after a transfer from a stop outside the radius.

**Sample scaling.** Below `cablecar.sampleSize` 1 the counts are those of the full population. `alighting` is the simulated count times 1 / `cablecar.sampleSize` and is not rounded. `transferring` counts companions with their agent's feeder. In a sample `transferring` can therefore exceed `alighting`.

**Consistency.** For a boarding stop whose feeders all lie within the radius:

- the `transferring` of its rows add up to its queue entries with a transit line as `feeder`, boarded or not;
- for the entries that boarded, they add up to the rides with access side and a transit line as category in `cablecar_transfers.csv`;
- its queue entries by origin in the stop chart add up to its `queueEntries` in `cablecar_queue_per_minute.csv`.

### The `unknown` categories

`unknown` is a value, never a dropped row:

- A ride still on board at the end has the alighting station `unknown` in `cablecar_od.csv`, and no passenger-km.
- A ride that alighted but whose trip had not ended has the egress category `unknown`.
- A queue entry has the feeder `unknown` in `cablecar_passengers.csv.gz` if it has no open trip, if its trip has no leg before the cable car leg, or, for a companion, if the agent had no queue entry at that stop in the trip.
- A ride with no leg before it has the access category `unknown`, and one with no leg after it has the egress category `unknown`.
- The mode before is `unknown` if the trip did not exist in the baseline (the first iteration, or the reference run's trips).

### Charts of one day

The charts are in the same directory, 1024 × 768 px, one per line, with the title ending in `, it.N`. The time of day is the x axis, in hours.

| File | Content |
|---|---|
| `cablecar_boardings_<line>.png` | Boardings per bin (15 min by default; the title gives it), one series per boarding facility. |
| `cablecar_queue_<line>.png` | People waiting per minute (`maxWaiting` of `cablecar_queue_per_minute.csv`), one series per boarding facility. The marker of the waiting area is the one of `cablecar_stats_queue_<line>.png`, and the axis scales to the data in the same way. |
| `cablecar_waits_<line>.png` | Mean wait per bin of the queue entry (15 min by default), one series per boarding facility, with the LOS markers. |
| `cablecar_section_loads_<line>.png` | Passengers per hour, one series per section and direction, with a dashed marker per distinct nominal capacity of the line's routes. |
| `cablecar_transfers_<line>.png` | Horizontal stacked bars in %: for each station one bar for access (boarding) and one for egress (alighting), by category. At most eight categories; the rest are folded into `other`. |
| `cablecar_los_<line>.png` | Horizontal stacked bars in %: LOS A to F per boarding facility, one bar for the day and one for the peak hour. The grade of the waiting area is part of the bar label. |

### The stop chart

Every boarding stop gets two charts: `cablecar_stop_<line>_<route>_<station>.png` for the service day and `cablecar_stop_peak_<line>_<route>_<station>.png` for the peak hour with a third of its length before and after it, for example `cablecar_stop_L1_NS_M.png`. Both are 1024 × 1120 px. The peak chart is missing for a stop without a queue entry, because that stop has no peak hour. The title ends in `, it.N`, with `, peak hour` before it in the peak chart. The subtitle gives the boardings, the mean and the longest wait, the most people waiting, and the cabin size and headway.

![Stop chart of boarding stop M, route NS, Sioux Falls stress run](img/stop-chart-siouxfalls-stress.png)

The chart shows stop M, route NS, of a stress run of the Sioux Falls study (the figure is drawn by the study's scripts, see [Visualization](visualization.md#regenerating-the-figures)): line L1, 2-seat cabins every 60 s, iteration 100.

Four panels share one time axis in clock times:

| Panel | Content |
|---|---|
| `pt arrivals` | One row per shown line. A tick marks every visit of the line at a feeder stop of this boarding stop, at its arrival. A visit without transferring persons is a short light-gray tick. A visit with transferring persons is a tick in the line's color, higher the more persons transfer. The scale is the stop's largest count of the day, the same in both charts, and the largest ticks carry their count. A stop without feeder stops keeps the panel and says `no pt stop within` the radius. |
| `entering the queue` | Stacked bars of the queue entries per bin, by origin: a feeder line, `other lines`, or the access mode (`on foot` for `walk`); the legend reads `from <line>`, `from other lines`. A line over the bars gives the persons who boarded in the bin. A dashed marker gives the nominal capacity of a bin (`capacity` *k* `places per` bin): cabin capacity times the departures per bin. |
| `persons waiting` | The persons waiting per minute, with the maximum labeled. The peak hour is a light band behind all panels. |
| `wait [min]` | The longest wait (dark line) and the mean wait (gray line) of the persons who entered the queue in the bin, with dashed LOS markers up to the class of the longest wait. |

**How to read it.** A tick is a pt arrival, and its height is the number of persons who step from that vehicle to this stop. Where the bars rise above the capacity marker, more people enter the queue than the cabins can take in that bin. The queue then grows in the third panel, and the waits in the fourth follow. Where the bars stay below the marker, the queue stays short. Compare the ticks with the bars to see whether a queue starts when a bus arrives.

- **Bins.** The day chart uses 5-min bins and the peak chart 1-min bins. The wait panel uses 5-min bins in both. A wait bin without neighbours is drawn as a dot, and a bin without queue entries leaves a gap.
- **Shown lines.** The lines with a visit at the feeder stops, ordered by their visits in the iteration, most first, ties by line id. The first six are shown by name. The others, and a feeder line without a visit at the feeder stops, fold into `other lines`. The order follows the visit counts of the iteration. A fixed schedule normally keeps it from one iteration to the next, so a line keeps its color (legend: `from <line>`, `from other lines`).
- **Colors by role.** The shown lines take the palette slots in order. `other lines` is mid gray and a tick without transfer is light gray. `on foot` and other access modes take the slots after the shown lines, so their color depends on how many lines the stop shows. Modes beyond the eight slots, and `unknown`, fold into `other access` in light gray.
- **Legends.** Each panel has its own legend. Items without data in the view are hidden.

## Re-analysing a finished run

The analysis files can be made again from the events files of a finished run, without a new simulation. `MatsimEventsReader` does not know the two cable car events, so the reanalysis reads with an events reader that has a mapper for `cablecarPassengerService` and `cablecarStopVisitClosed` (`CablecarEventsReaders.createEventsReader`, which uses the `convert(GenericEvent)` method of each event class). It then sends the events through the same analyses and the same writer (`CablecarIterationWriter`) as the live run, so the CSV files equal the live files byte for byte, provided the live mobsim ended at `qsim.endTime` (or at the last event when that is undefined). A live run can end earlier when no agent is left, and the end of the iteration then differs for people left waiting. The charts are drawn again and are not compared.

```
java -cp <classpath> org.matsim.contrib.cablecar.analysis.CablecarReanalysis --run <run directory> --iterations 0,50,100 [--out <directory>]
    [--config:<module>.<param>=<value> ...]
```

- **Reads** from the run directory: `output_config.xml`, the output network, transit schedule and transit vehicles, the specification (`output_cablecar.xml`, or for a v1 run the copy `cablecar.xml`), and `ITERS/it.N/[runId.]N.events.xml[.gz|.zst]` for every iteration asked for. Events must have been written for these iterations (`controller.writeEventsInterval`).
- **Writes** into `--out`, by default `<run>/cablecar-reanalysis`. The per-iteration files of iteration N go into `it.N/`, with the same names as in `ITERS/it.N`. The over-iteration files (`cablecar_stats.csv`, `cablecar_station_stats.csv`, `cablecar_mode_shift.csv`) go into the root and hold only the iterations given.
- **Every iteration gets full files.** The reanalysis writes all per-iteration files for every iteration given, whatever `writeAnalysisInterval` of the run was. The iterations must be strictly ascending, without duplicates. All events files are looked up before anything is written, so a missing file stops the tool at once.
- **End of the iteration.** There is no mobsim, so the end is `qsim.endTime` of the run's `output_config.xml` if it is defined and not before the last event, else the time of the last event (logged as a warning). A live run uses the end of the mobsim, so the two can differ when `qsim.endTime` is undefined.
- **Costs.** The two cost files are written too, from the same events. The cost parameters are those the run wrote as `output_cablecarCosts.xml`; a run from before that file existed has none, and the shipped defaults stand in with a warning. The fare revenue comes from a fare handler that sees the events again; it has no population, so a fare with age classes gives the general fare there (logged).
- **Run id.** With a `controller.runId`, the files are read and written with the same `<runId>.` prefix as in the run. The run id comes from the run's config: the tool reads `output_config.xml`, else the single `<runId>.output_config.xml` of the run directory; with none, or with more than one prefixed config (two runs in one directory), it stops and says how many it found.
- **Baseline.** The mode before of `cablecar_mode_shift.csv` is taken from the first iteration given, not from the first iteration of the run, unless `modeShiftBaselineTrips` names the trips of a reference run. The output config of a run holds the path as the run's config gave it, and the reanalysis resolves a relative path against the run directory, where `output_config.xml` lies. If no file is there, it stops before it writes anything and names the override: give the file with `--config:cablecar.evaluation[*=*].modeShiftBaselineTrips=<path>`, absolute or relative to the run directory.
- **Settings.** The [analysis settings](configuration.md#parameter-set-evaluation) (the parameter set `cablecar.evaluation`, the output switches `writePassengerFile`, `writeTrajectories` and `writeVehicleAnimation`) are those of the run's `output_config.xml`, so the files equal the live ones. A `--config:<module>.<param>=<value>` argument overrides one, as for `RunCablecar`, for example `--config:cablecar.evaluation[*=*].binMinutes=30` (a parameter set is addressed as `<module>.<type>[<selector>].<param>`; `[*=*]` selects the one set). The files then differ from the live ones on purpose. The effective config, overrides included, goes into the output directory as `[runId.]output_config.xml`, and the dashboard of the reanalysis reads its settings from there.
- **Feeder arrivals and stop charts.** The reanalysis writes `cablecar_feeder_arrivals.csv` and the stop charts too, from the same events.
- **Delimiter.** The CSVs follow `global.defaultDelimiter` of the run's `output_config.xml`.

## Comparison with Flesser, Shalaby & Friedrich (2024)

- Flesser's W = (L₀ + L)/μ is an aggregate queue measure. The report shows individual waits instead. The two are related but not the same quantity.
- The paper states its LOS classes for trips shorter than 60 min. Completed boardings contribute to LOS shares and counts when the trip is shorter than 60 min. Operational entries still waiting or in service at the end contribute their observed wait, as described above.
- The required area uses the exact maximum queue from the events. The paper works with one-minute values, so its maximum, and with it its area, can be lower.

## Flesser level of service

![Flesser level-of-service scales for waiting time and waiting area](img/los-scales.png)

*The grades A to F for the waiting time and for the area per waiting person.*

The analysis classifies waits and waiting areas with the level-of-service classes of Flesser, Shalaby & Friedrich (2024), Table 3. The rules are in `FlesserLevelOfService`. The tables give the paper's bounds, the defaults of `cablecar.evaluation.waitBoundsMinutes` and `areaBoundsSquareMeters`, which set other bounds for a study (see [analysis settings](configuration.md#parameter-set-evaluation)). The 20 min benchmark (`waitsAtLeast20Min`) and the 60 min trip condition stay fixed.

### Waiting time

| Grade | Waiting time |
|---|---|
| A | under 5 min |
| B | 5 min to under 10 min |
| C | 10 min to under 15 min |
| D | 15 min to under 20 min |
| E | 20 min to under 30 min |
| F | 30 min or more |

The grade comes from the unrounded wait in seconds. A wait exactly on a bound belongs to the worse grade: 300 s is B and 1,800 s is F.

### Waiting area per person

| Grade | Area per waiting person |
|---|---|
| A | 1.20 m² or more |
| B | 0.90 m² to under 1.20 m² |
| C | 0.70 m² to under 0.90 m² |
| D | 0.30 m² to under 0.70 m² |
| E | 0.20 m² to under 0.30 m² |
| F | under 0.20 m² |

A value exactly on a bound belongs to the better class: 0.30 m² per person is D. This is an implementation convention; the paper's notation leaves the bounds open.

The required area is the LOS D bound, by default 0.30 m² per person, times the maximum number of waiting persons, so 100 waiting persons need 30 m². This is the lower bound of LOS D (TCQSM), as used in the paper. The maximum is the exact one from the events (`maxWaiting`). If the route stop gives `waitingAreaSquareMeters`, `areaPerPersonAtPeak` is that area divided by `maxWaiting`, and `areaLos` is its grade. Each station and direction has its own area. Areas of different directions are never added up, and there is no combined grade from letters.

### Trips under 60 minutes

The paper states its waiting-time classes for trips shorter than 60 min. The analysis therefore tags each wait with the duration of its trip, from the end of the previous activity to the start of the next one, with `pt interaction` activities ignored. Among completed boardings, waits on trips under 60 min enter the daily and peak-hour LOS shares, the minute counts and the passenger grade. Operational entries still waiting or in service at the end also enter these measures with their observed wait. Entries at or after the scheduled close receive no grade. Waits of trips of 60 min or more are counted in `longTrips`. Waits of trips that are still open at the end of the iteration, or whose start is unknown, are counted in `openTrips`.

### The 20-minute benchmark

The paper takes LOS D, a maximum wait of 20 min, as its benchmark (p. 5). `waitsAtLeast20Min` counts the waits of 20 min or more: over boarded passengers whose queue entry preceded the scheduled close in `cablecar_stations.csv`, and per queue-entry minute in `cablecar_queue_per_minute.csv`. The per-minute columns `meanWait`, `maxWait` and `losA` … `losF` are the agent-based counterpart of the W curves in the paper's Figures 3 and 4.

### Where the grades are

| File | Columns |
|---|---|
| `cablecar_stations.csv` | `losA` … `losF` (shares of the day), `peakLosA` … `peakLosF` (shares of the peak hour), `areaLos`, `waitsAtLeast20Min`, `longTrips`, `openTrips`, `requiredArea` |
| `cablecar_queue_per_minute.csv` | `losA` … `losF` (counts per queue-entry minute), `waitsAtLeast20Min` |
| `cablecar_passengers.csv.gz` | `los` (grade of an eligible wait, including the lower bound for a person still waiting) |

The peak hour of a facility is its 60-minute window with the most operational queue entries (`cablecar.evaluation.peakWindowMinutes` sets another length; the columns keep their names). The stations file gives the LOS shares for the whole day and for the peak hour, the queue at the end of the peak hour and the minutes until the queue first empties.

## Reading the results (Sioux Falls study)

These charts are drawn from iteration 100 of a run of the Sioux Falls study ([TUBS-IVS/matsim-siouxfalls-cablecar](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar), which has its setup and numbers); [Visualization](visualization.md#regenerating-the-figures) says where the figures come from. The cabin, the headway and the service times of that run are placeholders.

![LOS shares per station and direction, whole day and peak hour, Sioux Falls study](img/los-overview.png)

*Waiting-time LOS shares at every boarding station and direction, with the area grade.*

For each boarding station and direction, two bars show the shares of waits per Flesser grade: one for the whole day (`losA` to `losF`) and one for the peak hour (`peakLosA` to `peakLosF`), both over trips under 60 min. Next to the bars, the chart gives the number of boardings, the mean, P95 and maximum wait, and the grade of the waiting area per person (`areaLos`). In this run every wait is in grade A: nobody waits longer than 2 s.

![Queue entries per minute against nominal and achieved service rate at station S](img/arrivals-capacity.png)

*Queue entries per minute at station S, against the nominal and the achieved service rate.*

Per minute at station S, the bars are the people who enter the queue (λ, `queueEntries`) and the line is the boardings started (achieved μ, `servicesStarted`). The horizontal rule is the nominal service rate μ (`nominalMu`), which is 50 persons per minute for this line. Here the line follows the bars: everybody starts boarding in the minute they arrive, because arrivals stay well below the nominal rate. Where arrivals exceed what the station boards, the line stays below the bars and a queue builds.

The script that draws these figures also draws the waits of every passenger by queue-entry minute (`waits-by-minute`) and a heatmap of the mean wait per minute and station (`wait-heatmap`). Both show only zeros in this run, so they are not part of the documentation; they become useful in a run with queues.

## Reference

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable cars into public transit: Operational capacity limits due to passenger queuing at stations. *Journal of Public Transportation* 26, 100094. [doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)
