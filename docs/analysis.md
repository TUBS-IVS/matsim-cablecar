# Analysis

[← Documentation index](README.md)

An events analysis measures the queue of every station and direction during the run and writes three files per analysed iteration. This page lists every column, explains how a passenger is measured and which Flesser level-of-service (LOS) classes apply, and shows how to read the charts of the Sioux Falls example.

## Files

`CablecarModule` also installs an events analysis. It reads the live event stream of every iteration and only observes, so it never changes boarding. In the first and the last iteration and every `writeAnalysisInterval`-th iteration, it writes three analysis files and the cabin trajectories into the iteration directory, for example `ITERS/it.0/0.cablecar_stations.csv`. The files do not depend on `controller.writeEventsInterval`. The CSV files use `;` as separator. Times and waits are in seconds, and an unknown value is an empty cell. Each stop facility is one station and direction.

The trajectories are described in [Visualization](visualization.md#cabin-trajectories).

## How a passenger is measured

- The queue entry is the `AgentWaitingForPtEvent` at the facility.
- The service start and end are the virtual times of the `SERVICE_STARTED` boarding event. They can lie before or after the event that reports them.
- The passenger counts as boarded at the `PersonEntersVehicleEvent`.
- The departure is the cabin's `VehicleDepartsAtFacilityEvent` at that facility.
- The wait is the service start minus the queue entry.
- A trip runs from the end of the last activity that is not a stage activity (`pt interaction`) to the start of the next such activity.

A wait enters the statistics of its queue-entry minute when its trip ends. People still waiting or in service at the end of the iteration are censored. They are reported with their minimum wait so far and never dropped.

## `cablecar_stations.csv`

One row per stop facility:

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

`areaPerPersonAtPeak` and `areaLos` stay empty if the route stop has no `waitingAreaSquareMeters` or if nobody waited. A share is empty if there are no waits to share. A facility that only alights has no queue, so its peak-hour columns are empty.

## `cablecar_queue_per_minute.csv`

One row per facility and clock minute, from the facility's first to its last change of the queue. A facility that never boards has no rows.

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

The queue counts change at the queue entry (+1 waiting), at the virtual service start (−1 waiting, +1 in service) and at the virtual service end (−1 in service). They are integrated piecewise constant. A virtual time can lie before or after the event that reports it (a boarding can start virtually after the reporting call when alighting finished early); the analysis assumes at most one boarding window before it, so the analysis buffers these change points briefly and integrates them in time order. The curve ends at the time of the last event.

## `cablecar_passengers.csv.gz`

One row per completed or censored boarding:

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

## Comparison with Flesser, Shalaby & Friedrich (2024)

- Flesser's W = (L₀ + L)/μ is an aggregate queue measure. The report shows individual waits instead. The two are related but not the same quantity.
- The paper states its LOS classes for trips shorter than 60 min. The LOS shares and counts therefore include only those trips. Waits of longer trips and of trips still open at the end are counted separately.
- The required area uses the exact maximum queue from the events. The paper works with one-minute values, so its maximum, and with it its area, can be lower.

## Flesser level of service

![Flesser level-of-service scales for waiting time and waiting area](img/los-scales.png)

*The grades A to F for the waiting time and for the area per waiting person.*

The analysis classifies waits and waiting areas with the level-of-service classes of Flesser, Shalaby & Friedrich (2024), Table 3. The rules are in `FlesserLevelOfService`.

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

The required area is 0.30 m² per person times the maximum number of waiting persons, so 100 waiting persons need 30 m². This is the lower bound of LOS D (TCQSM), as used in the paper. The maximum is the exact one from the events (`maxWaiting`). If the route stop gives `waitingAreaSquareMeters`, `areaPerPersonAtPeak` is that area divided by `maxWaiting`, and `areaLos` is its grade. Each station and direction has its own area. Areas of different directions are never added up, and there is no combined grade from letters.

### Trips under 60 minutes

The paper states its waiting-time classes for trips shorter than 60 min. The analysis therefore tags each wait with the duration of its trip, from the end of the previous activity to the start of the next one, with `pt interaction` activities ignored. Only waits of trips under 60 min enter the LOS shares, the LOS counts per minute and the `los` column of the passengers file. Waits of trips of 60 min or more are counted in `longTrips`. Waits of trips that are still open at the end of the iteration, or whose start is unknown, are counted in `openTrips`.

### The 20-minute benchmark

The paper takes LOS D, a maximum wait of 20 min, as its benchmark (p. 5). `waitsAtLeast20Min` counts the waits of 20 min or more: over all boarded passengers in `cablecar_stations.csv`, and per queue-entry minute in `cablecar_queue_per_minute.csv`. The per-minute columns `meanWait`, `maxWait` and `losA` … `losF` are the agent-based counterpart of the W curves in the paper's Figures 3 and 4.

### Where the grades are

| File | Columns |
|---|---|
| `cablecar_stations.csv` | `losA` … `losF` (shares of the day), `peakLosA` … `peakLosF` (shares of the peak hour), `areaLos`, `waitsAtLeast20Min`, `longTrips`, `openTrips`, `requiredArea` |
| `cablecar_queue_per_minute.csv` | `losA` … `losF` (counts per queue-entry minute), `waitsAtLeast20Min` |
| `cablecar_passengers.csv.gz` | `los` (the grade of each boarded passenger's wait) |

The peak hour of a facility is its 60-minute window with the most queue entries. The stations file gives the LOS shares for the whole day and for the peak hour, the queue at the end of the peak hour and the minutes until the queue first empties.

## Reading the results (Sioux Falls example)

These charts are drawn from iteration 100 of the Sioux Falls example run, see the [Sioux Falls example](siouxfalls-cablecar-first-line.md) for its setup and numbers and [Visualization](visualization.md#regenerating-the-figures) for how to redraw them. The cabin, the headway and the service times of that run are placeholders.

![LOS shares per station and direction, whole day and peak hour, Sioux Falls example](img/los-overview.png)

*Waiting-time LOS shares at every boarding station and direction, with the area grade.*

For each boarding station and direction, two bars show the shares of waits per Flesser grade: one for the whole day (`losA` to `losF`) and one for the peak hour (`peakLosA` to `peakLosF`), both over trips under 60 min. Next to the bars, the chart gives the number of boardings, the mean, P95 and maximum wait, and the grade of the waiting area per person (`areaLos`). In this run only the grades A and B occur at the stations; at M in direction WE the share of A is 0.79 over the day and 0.62 in the peak hour.

![Waits at station M by queue-entry minute against the LOS bands](img/waits-by-minute.png)

*Waits at station M by the minute of queue entry, against the LOS bands.*

Every dot is the wait of one passenger at station M, plotted at the minute in which that passenger entered the queue. The line is the mean wait of that minute (`meanWait`). The horizontal bands are the waiting-time grades of the scale above.

![Queue entries per minute against nominal and achieved service rate at station M](img/arrivals-capacity.png)

*Queue entries per minute at station M, against the nominal and the achieved service rate.*

Per minute at station M, the bars are the people who enter the queue (λ, `queueEntries`) and the line is the boardings started (achieved μ, `servicesStarted`). The horizontal rule is the nominal service rate μ (`nominalMu`), which is 50 persons per minute for this line. The achieved rate stays near 25: the 8 s boarding window at M fits about five boardings per cabin, see [Why the queue builds at M](siouxfalls-cablecar-first-line.md#why-the-queue-builds-at-m).

![Mean wait per minute of the day for every station and direction](img/wait-heatmap.png)

*Mean wait per minute of the day, one row for every boarding station and direction.*

Each row is a boarding station and direction, and each cell is one minute of the day. The color of a cell is the mean wait (`meanWait`) of the people who entered the queue in that minute. A minute in which nobody entered the queue has no mean wait.

## Reference

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable cars into public transit: Operational capacity limits due to passenger queuing at stations. *Journal of Public Transportation* 26, 100094. [doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)
