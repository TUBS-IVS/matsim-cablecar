# Model

[← Documentation index](README.md)

How a gondola station works in the extension: the windows of a cabin visit, serial service, why a cabin leaves, boarding at several cabins at once, the sharing rule, how SwissRailRaptor sees the departure, and the events the stop handler writes. All values in the examples are placeholders, see [Known limitations](limitations.md#placeholders-in-the-examples).

## Terms

- **Line, route.** A line has one route per direction, from its first to its last station, for example `SN` and `NS`, and all its routes run at one headway all day, as a cable car runs in daily operation: its cabins share one rope. The validator enforces both (`ROUTE_DIRECTION`, `HEADWAY`).
- **Station and direction.** Each stop of a route has its own stop facility, and so its own queue. One stop facility is one station and direction.
- **Visit.** One stop of one cabin at one station.
- **Queue head.** The first person in queue order who is not yet in service.
- **Through passenger.** A passenger who stays on board at a station.
- **Virtual time.** The exact start or end of a service, a real number. The engine calls the stop handler at whole seconds only, see [Services shorter than a second](#services-shorter-than-a-second).

## Deterministic operation

The cable car runs on the SBB deterministic transit engine. Only the mode `cablecar` is deterministic, and all other public transport keeps running as before. The engine drives one vehicle run per departure, so the supply has one vehicle per departure. It computes the arrival at the next stop from the schedule as the later of the scheduled arrival and the current time.

Operation is deterministic in these ways:

- A cabin departs at its departure offset: the boarding close, or the alighting close at a stop without boarding. Boarding does not hold it longer, because a service starts only if it ends by the close.
- The random service times are keyed draws. They depend on the seed and on the person, leg, station and process, not on the order of events, see [Keyed draws](reference.md#keyed-draws).
- Geometry never changes operation: the same specification with and without `<geometry>` gives identical events, routes and scores (T19).

## Timeline of a cabin visit

For each station and direction, `cablecar.xml` gives offsets in seconds relative to the cabin's arrival at the station:

```text
arrival <= alightingClose <= boardingOpen < boardingClose <= ropeCoupling
```

| Offset | Meaning |
|---|---|
| `alightingClose` | End of the alighting window. Passengers whose exit is this station leave until then. Default 0: no alighting window, as at the first station of a route. |
| `boardingOpen` | Start of the boarding window. Nobody starts boarding before it, even if the alighting is done. |
| `boardingClose` | End of the boarding window, and the departure of the cabin. A boarding must end by then. |
| `ropeCoupling` | Default `boardingClose`. The time from `boardingClose` to `ropeCoupling` is added to the travel time to the next station. |

At the last station of a route boarding is off and only alighting happens. The cabin departs at `alightingClose` there. The validator checks the order of the offsets (`WINDOW_ORDER`) and that the windows are long enough: everyone must be able to get off (`ALIGHTING_BUDGET`), and a queue head must fit into an empty cabin (`BOARDING_SUPPORT`). It also warns, without stopping the run, when a full cabin cannot board in the boarding window (`BOARDING_BUDGET`). A station is built so that a full cabin can board: the examples give 10 seats and at most 2.0 s per person a 24 s window.

## Alighting, then boarding

A cabin has one service channel: it serves one person at a time. A visit has three phases:

1. **Alighting**, from the arrival to `alightingClose`. Passengers whose exit is this station leave one after another. A seat becomes free when its alighting is complete. Through passengers stay on board.
2. **Boarding**, from `boardingOpen` to `boardingClose`. The queue head is served, then the next person, one after another.
3. **Closed**, from `boardingClose` on. Nobody boards, and the cabin departs.

All alightings are served before any boarding starts. The rules for boarding are:

- **First in, first out.** People board in the order of the stop's waiting list. There is no overtaking: if the head does not fit into the rest of the window, the cabin leaves with free seats and the head waits for the next cabin.
- **Full fit.** A service starts only if it ends by the window close. A completion exactly at the close is allowed. A positive service starting exactly at the close is not.
- **Draw once.** The service time of a person is drawn once per person, trip leg, station and process (boarding or alighting). It is kept across retries, so a head that did not fit keeps its draw for the next cabin.
- **No look-ahead.** Only people already observed at the station can start. The handler never assumes future arrivals. A person counts as observed from the first call at which they are in the stop's full waiting list, at every stop. The engine's shorter candidate list, which is cut to the free seats, does not decide this (K13).

If an alighting does not fit into its window at runtime anyway, the run aborts with an invariant error. A passenger is never carried past the destination.

### Services shorter than a second

The QSim step is 1 s, but service times such as 1.4 s are not rounded to 2 s, because that would cut capacity by up to about 30 %. The stop service keeps its own continuous clock. The engine calls the handler at whole seconds, and while a window is open the handler asks to be called again after 1 s.

- A boarding starts at the latest of the time the channel becomes free, the opening of the boarding window and the time the person was first seen at the stop. It also starts no earlier than the previous boarding start at that stop, so that virtual starts follow the queue order across cabins. Where the stop has a waiting area limit, a person who walked in from the outside queue starts no earlier than the walk-in ends ([Waiting area limit](#waiting-area-limit)), and the sharing rule can make a cabin decline the person ([Sharing rule](#sharing-rule)).
- At a call at second t, every service that ends at or before t is completed in MATSim with the timestamp t. Standard events therefore carry the second of the call, which is at most 1 s after the virtual end.
- A person joins a stop at a whole second, so the first-seen time is at most 1 s late, and a service never starts before the person was actually there.
- The exact virtual start and end go into the custom service event, and the analysis uses them.

Throughput then follows the drawn durations exactly, while event times lag by less than 1 s. Example: durations 1.0, 1.4, 1.7, 1.5, 1.6 and 1.8 s in an 8 s window give virtual ends 1.0, 2.4, 4.1, 5.6 and 7.2 s. The sixth person would end at 9.0 s, does not fit, and keeps the 1.8 s draw for the next cabin.

## Close reasons

Once per visit, when the cabin may depart, the stop handler sends the event `cablecarStopVisitClosed`. Its `reason` says why the cabin leaves:

| Reason | Meaning |
|---|---|
| `FULL` | The cabin left with every seat taken. |
| `HEAD_DID_NOT_FIT` | The queue head did not fit into the rest of the boarding window, so nobody behind it started. The head keeps its draw for the next cabin. |
| `SHARING_LIMIT` | The queue head declined the cabin under the sharing rule, so the cabin left with free seats. The passenger retains their service-time draw. Each cabin visit has its own stochastic sharing draw. |
| `QUEUE_EMPTY` | Nobody eligible was waiting when the window closed. |
| `TERMINUS` | Boarding is off at this stop; only alighting happened. |
| `WALK_IN` | The queue head was still walking in from the outside queue of a full waiting area and could not start in time, so nobody behind it started and the cabin left with free seats. The head keeps its draw for the next cabin. See [Waiting area limit](#waiting-area-limit). |

If more than one applies, the reason is the first in the order `TERMINUS`, `FULL`, `WALK_IN`, `HEAD_DID_NOT_FIT`, `SHARING_LIMIT`, `QUEUE_EMPTY`. `WALK_IN` is a head that did not fit or that the sharing rule held, whose walk-in alone ends too late for its service. When the windows of two consecutive cabins touch (one closes in the second in which the next opens), the reason of a visit can depend on the order in which the engine calls the two cabins in that second. The boarding times do not depend on it. The event also has `stillWaiting`, the people waiting at the stop facility when the cabin may depart. At a stop with parallel boarding this includes people who are already in service with another cabin. The analysis counts the visits that closed with free seats while people waited and the visits closed by the sharing limit, see [Analysis](analysis.md#cablecar_stationscsv).

## Parallel boarding

Several cabins of one station and direction may board at the same time from one queue; each head goes to the boarding cabin where it can start first, and on a tie to the one that closes first. Virtual service times mostly do not depend on the order in which the engine calls the cabins of one second.

The queue head comes from the station's queue, which is built from the stop's full waiting list (K13). It does not come from the engine's candidate list, which the engine cuts to the cabin's free seats at the start of the call. So a cabin in its closing call does not miss a waiting person whom the station gives to it. An example has capacity 3, people p1 to p4 waiting at 0, and 0.6 s per boarding. Cabin X boards from 0 to 2 and cabin Y from 1 to 6. In its closing call at 2, X completes p2, while its candidate list holds only p2 and p3. In either call order X boards p1, p2 and p4 (at 1.2), and Y boards p3 at 1.0. Before v2, called in vehicle-id order, X closed without p4, and Y boarded p4 at 1.6.

This changes v1 results on purpose: where a closing cabin completes a service while a waiting person lies beyond the engine's cut candidate list, v2 may give that person to another cabin and at another time than v1 did (`ParallelBoardingTest` records both call orders). The grid defaults are believed to contain no such case, but no test shows it: the fingerprint of `DefaultsInvarianceTest` was first recorded after this change, so it pins the grid from then on and cannot compare it with v1.

One exception remains, when the queue's virtual time lags behind the clock (a long queue in which services are due before the engine call that completes them). In its closing call a cabin may find the head given to another cabin that the engine has not called yet in that second. Nobody behind the head starts, so the closing cabin leaves without the next person, whom it would have boarded if the engine had called it after the other cabin. The randomized invariant test finds this in about 4 % of random stations, see [Limitations](limitations.md#call-order-at-parallel-boarding).

With touching windows (one cabin closes in the second in which the next opens), the person reported by a `DURATION_ASSIGNED` event may depend on that call order, while the virtual times do not.

In real detachable gondola stations several cabins are in the boarding zone at once, and their doors work side by side. One boarding window per queue would underestimate capacity: with a 12 s headway it would allow at most 12 s of boarding per cabin. The model works like this:

- A state shared by all cabins at a stop facility marks the people whose boarding has started. A person stays in MATSim's waiting list until the boarding is complete, so without the marker a second cabin could pick the same person. The marker also covers touching windows, such as a 12 s window at a 12 s headway: cabin n completes its last services at its closing call in the same second in which cabin n+1 opens.
- Each cabin has one serial channel. When a cabin's channel is free, it looks at the first unmarked person in the station's queue order, the head. Among the boarding cabins that can serve the head by their close, given each cabin's channel free time, a free seat and the fill limit of the sharing rule, the head goes to the one where its boarding can start first. That start also respects the head's eligibility in the waiting area (a person who walks in later cannot start earlier), the sharing rule and the previous boarding start at the station, not only the channel and the window. Ties go to the cabin that closes first, then to the smaller vehicle id. A cabin starts the head only if it is that cabin. Otherwise it leaves the head to the other cabin and starts nobody else in this call.
- There is no overtaking. If the head fits in no boarding cabin, nobody behind it starts, and cabins whose window closes leave with free seats.
- With only one cabin boarding at a time, the rules are those of [Alighting, then boarding](#alighting-then-boarding).

`stillWaiting` in the `cablecarStopVisitClosed` event and the statistic `cabinsLeftWithFreeSeatsWhileWaiting` count people already in service with another cabin at parallel-boarding stops.

Why the earliest start and not the earliest departure: if the head always waited for the cabin that departs first, a busy door there would block the free door of the next cabin, and only one door would work at a time. With a permanent queue, 10 seats, a 12 s headway and 1.0 to 2.0 s per person, that reaches about 46 boardings a minute even with long windows, and only a third of the cabins leave full. With the earliest start and windows of at least capacity × longest boarding (here 20 s), every cabin leaves full and the station reaches the nominal 50 a minute.

## Sharing rule

The queueing guide derives the distribution of passengers per cabin and compares the rules with a simulated BRT hour. [Queueing models](queueing-models.md)

While the queue is short, people often keep a cabin to their own party; as the queue grows they accept strangers. MATSim agents travel alone, so the model represents parties statistically, by a fill limit per cabin visit. A `sharingRule` element defines it with three integers, and a route stop that boards may reference one rule through its `sharingRule` attribute (see [Configuration](configuration.md#sharing-rule-element)):

- `partySize` p: the fill limit while the queue is short;
- `aloneUpToQueue` qa: up to this queue pressure the limit is p;
- `fullFromQueue` qf: from this queue pressure on the limit is the capacity; in between it rises as `p + floor((capacity - p) (q - qa) / (qf - qa))`.

![Fill limit L(q) of the sharing rule over the queue pressure q](img/sharing-rule.png)

*The fill limit L(q) of the sharing rule over the queue pressure q: p up to qa, rising to the capacity at qf. The example has 6 seats, p = 2, qa = 4 and qf = 8.*

The queue pressure q of a cabin is the number of people who started boarding it in this visit plus the people waiting at the stop who were first seen by the decision time and are not in service. Counting the people who already boarded keeps the limit from falling while the cabin fills: q is the demand present for this cabin. Through passengers do not count.

The head boards while the cabin's occupancy, including through passengers and a boarding in progress, is below the limit. Once the limit is reached, the head can move to another eligible cabin. Passengers behind the head keep their queue positions. New arrivals can raise the limit and allow boarding to resume while the cabin is open. If the cabin leaves with free seats because the head declined, the visit closes with `SHARING_LIMIT`. The passenger retains their service-time draw for the next cabin.

At a stop without a local step rule, the default stochastic policy uses α = 2.6, β = 1.4 and γ = 4. Set `boardingModel=fifo` for capacity-only boarding, where every available place is acceptable if boarding fits before the doors close. [Measured FIFO comparison](queueing-models.md#capacity-only-fifo) The example thresholds are illustrative. [Compare the boarding rules](../README.md#how-full-will-the-next-cabin-be)

### Example

With 6 seats and p = 2, qa = 4, qf = 8 the fill limit is:

| Queue pressure q | 0 to 4 | 5 | 6 | 7 | 8 or more |
|---|---|---|---|---|---|
| Fill limit L(q) | 2 | 3 | 4 | 5 | 6 |

A cabin takes 2 of 3 waiting, 4 of 6, and fills up with 9. In the first case the third person rides in the next cabin. With two through passengers on board and three waiting, nobody boards: the queue pressure is 3, because through passengers do not count, so the limit is 2, and the occupancy of 2, where they do count, is not below it. Under capacity-only FIFO all three would board the first cabin.

### Stochastic sharing

The optional `stochasticSharing` set in the MATSim cablecar module customises the stochastic coefficients for boarding stops without a local step rule. For a cabin of capacity *C* and current occupancy *n*, the probability across cabin visits of accepting place *n + 1* at a fixed pressure is

`P = logistic(alpha + beta × Q / C − gamma × n / (C − 1))`.

Here *Q* counts observed passengers waiting behind the head, including sample companions. Anyone already boarding or through-riding contributes no queue pressure. Occupancy includes through passengers, companions and a boarding in progress. The first place is always accepted, including in a single-place cabin. Boarding still requires enough time and space.

Each cabin visit draws one uniform variate *U* from the global MATSim seed and the vehicle, station and scheduled arrival. The next place is acceptable when *U < P*. The same draw applies at every rank and retry, including parallel-cabin comparisons. New arrivals can increase *P* during a visit. Setting beta to zero removes this effect. Alpha is a fixed coefficient shared by visits. The visit threshold log(*U*/(1−*U*)) has a standard logistic distribution. The resulting occupancy represents the aggregate sharing behaviour of the queue. Individual social groups are not tracked.

Observed gondola operations provide evidence for both outcomes. Passengers sometimes choose a different cabin while places remain in the first one, even at high demand. Other operations regularly dispatch full cabins from the first station during peak periods. The equation and its default coefficients are modelling assumptions. To estimate them for a station, record queue length, occupancy and boarding decisions together. Keep decisions from each cabin visit together in the estimation because they share one random draw. Record the time left before closure to distinguish sharing from running out of boarding time. [Winter Simulation Conference study, section 3.2](https://informs-sim.org/wsc22papers/138.pdf#page=4) · [New boarding policies to improve the passenger experience](https://doi.org/10.1504/IJSPM.2022.130317)

[Configuration and defaults](configuration.md#parameter-set-stochasticsharing) · [Paired feeder comparison](../scenarios/flesser-bus-mdg/README.md#stochastic-sharing-comparison) · [Bus, BRT and metro benchmark](../scenarios/flesser-bus-mdg/README.md#bus-brt-and-metro-feeder-benchmark)

## Waiting area limit

A route stop that boards may limit its waiting area with `waitingAreaCapacity`, a number of persons or `auto` (see [Configuration](configuration.md#stop-attributes)). Without the attribute the area is unlimited, as in v1, even if `waitingAreaSquareMeters` is given.

- **Inside and outside.** In queue order, the first *C* waiting persons who have not started boarding are inside, where *C* is the capacity. Everyone after them waits outside. Only people inside can start boarding.
- **Walk-in.** When someone inside starts boarding, the first person outside takes the free place. That person can start boarding `walkInSeconds` later (default 10 s).
- **Order.** Nobody overtakes. A head who is still walking in can make a cabin leave with free seats, with close reason `WALK_IN`.

In virtual time, person *j* in the facility's queue order of the day, companions included (see [Samples below 100 %](#samples-below-100-)), is inside from

`inside(j) = max(firstSeen(j), boardingStart(j − C))`

and can start boarding no earlier than `inside(j) + walkInSeconds` if `inside(j) > firstSeen(j)`, else no earlier than `firstSeen(j)`. This is one more lower bound on the boarding start, next to the free channel, the window, the previous boarding start at the station and the sharing rule. It needs no look-ahead: boardings start in queue order, so when *j* is the head, *j − C* has started.

The first-seen time is the first engine call of any cabin at the facility after the person arrived (see [Services shorter than a second](#services-shorter-than-a-second)). People who arrive while no cabin is at the station are first seen when the next cabin arrives. If that cabin's first boarding starts at once, the person *C* places behind it is inside from its first-seen time and does not walk in, see [Limitations](limitations.md#waiting-area-limit).

Example with *C* = 2, a walk-in of 10 s and 1 s per boarding: p1 to p4 wait from 0, and the cabin is at the station from 0 and boards from 5. p1 starts at 5 and p2 at 6. p3 takes p1's place at 5 and starts at 15; p4 takes p2's place at 6 and starts at 16.

**Penalty.** With `cablecar.outsideWaitingUtilsPerHour` other than 0, the handler throws a `PersonScoreEvent` of kind `cablecarOutsideWaiting` for every walk-in, with the amount rate × (`inside(j)` − `firstSeen(j)`) / 3600. At −1 util/h, 600 s outside cost 0.1667. The default 0 adds nothing.

**Analysis.** The events give the outside queue exactly: a person is outside from `outsideSince` to `virtualTime`. [Analysis](analysis.md#waiting-area-limit) reports the most people outside (`maxOutside`), the walk-ins with their outside wait, and the mean numbers inside and outside per minute. The area level of service uses the people inside.

**Events.** A walk-in is reported once, as `cablecarPassengerService` of kind `WALKED_IN`, in the engine call in which the person's boarding starts and just before its `SERVICE_STARTED`. A person who walks in and is still waiting at the end of the simulation is not reported, see [Limitations](limitations.md#waiting-area-limit).

## Samples below 100 %

Cabins with 6 to 35 seats cannot be scaled down: at 10 % a 6-seat cabin would have 0.6 seats. At a sample size *f* below 1 (`cablecar.sampleSize`, default 1, at least 0.001), every real agent who joins a cable car queue therefore brings *n* = 1/*f* − 1 companions. Companions are not MATSim agents. They have the agent's queue entry time and exit stop, and their own service time draws. They queue, take seats, ride and alight like people, so queues, cabin loads, waits and the waiting area keep their full scale, and cabins keep their real capacity.

- **Group size.** If 1/*f* − 1 is a whole number, every agent brings that many. Otherwise the group rounds down or up at random, keyed by person, leg and station, so that the mean is exact: at *f* = 0.3, a third of the agents bring 3 and the others 2. At *f* = 1 nothing is drawn and nothing changes.
- **Queue order.** The agent stands at a keyed random position of its group, from 0 to *n*, so its own wait is unbiased: companions 1 to the position, then the agent, then the other companions. The groups follow each other in the order in which the agents joined the stop's waiting list. The queue head and the [parallel boarding](#parallel-boarding) rules work on this merged queue.
- **Seats.** Free seats are the capacity minus the real passengers minus the companions on board. The SBB engine counts real passengers only and hands over more candidates than there are free seats; the handler counts the seats itself and checks that real passengers and companions together never exceed the capacity. `FULL` counts companions.
- **Exit.** A companion alights at its agent's destination stop, as the agent wanted it when the agent joined the queue. The handler of each cabin keeps the companions on board by exit stop. They alight after the real passengers who leave there, and nobody rides past the last stop of the route.
- **Time.** Companions are served one at a time like people: their boarding and alighting take window time, with draws keyed like the agent's plus the companion index.
- **Sharing rule.** The queue pressure counts waiting companions.
- **Waiting area.** Companions take places in the waiting area like people and walk in on their own (with a `WALKED_IN` event but no score), because they stand there.
- **Events.** Companions never appear in `PersonEntersVehicleEvent` or in scoring. In `cablecarPassengerService` a companion is the person `<agentId>#c<k>`, with the attributes `companionOf` and `leg`, the agent's leg index: an agent may come back to a station while a companion of its earlier leg still waits there, so the id alone does not name the companion. The kind `COMPANIONS_JOINED` reports each group once, when the agent joins the queue, with `count` and the agent's `position`. `cablecarStopVisitClosed` counts companions in `boarded`, `alighted`, `occupancy` and `stillWaiting`, and gives `companionsOnBoard`.

The validator warns if `cablecar.sampleSize` differs from `qsim.flowCapacityFactor`, and refuses capacity learning below 1, because SwissRailRaptor's occupancy tracker sees real riders only.

## Departure time and SwissRailRaptor

The planned departure of a cabin at a stop that boards is its boarding close (a stop without boarding: its alighting close). In the MATSim schedule, the arrival offset of a route stop is the cabin's arrival, the departure offset is this departure, and the time from boarding close to rope coupling is added to the travel time to the next station. The scheduled departure is therefore the last boarding opportunity, which is what SwissRailRaptor needs to know: a traveler who reaches the queue after the boarding close is routed to the next cabin. `firstDeparture` in `cablecar.xml` is the departure that passengers see at the first station, its boarding close.

SwissRailRaptor's planned boarding time is therefore a timetable bound, not a guarantee: a traveler who reaches the queue shortly before the close can take the next cabin when the boarding cannot finish in time, by up to one service time plus 1 s. See also [Known limitations](limitations.md#the-raptor-timetable-bound).

Passengers are routed by SwissRailRaptor on the standard controller path: `transit.useTransit=true`, `transit.routingAlgorithmType=SwissRailRaptor`, passenger mode `pt`, service mode `cablecar`. There is no extra Raptor module and no router of its own. Transfers between a feeder stop and a cable car stop come from Raptor's beeline transfer search, so the stop facilities must lie within its radius (the `transitRouter` settings). Capacity learning is off by default, see [Known limitations](limitations.md#capacity-learning).

## Station access

A station can have an access time and an egress time, the time to get from the street into the station and out of it, for example through a lobby or up stairs. In `cablecar.xml` they are the station attributes `accessSeconds` and `egressSeconds`. Both are whole seconds, not negative. `accessSeconds` defaults to 0, and `egressSeconds` defaults to `accessSeconds`.

Every stop facility of the station gets them as the standard MATSim stop attributes (`TransitScheduleUtils.setStopAccessTime` and `setStopEgressTime`). SwissRailRaptor adds them to the walk to and from the stop, so they count in the travel time and in the route choice. A time of 0 sets no attribute, so a file without these attributes gives the same schedule as before. Raptor gives transfers between stops no stop attributes, so the times would be lost there.

For transfers the supply builder therefore writes minimal transfer times (`TransitSchedule.getMinimalTransferTimes()`) between each stop facility of a station that has a time and every stop served by a route within `transitRouter.maxBeelineWalkConnectionDistance`, in both directions. An explicit pair replaces Raptor's own transfer time, so each pair holds the walk as Raptor computes it, `max(beeline × beelineDistanceFactor / speed, transitRouter.additionalTransferTime)` with the walk mode Raptor uses (the first of `transit_walk`, `non_network_walk`, `walk`), plus the station times: the access time into the station, the egress time out of it, and both when the other stop belongs to another station. Between the facilities of two different lines at one station the time is the walk plus the longer of the two station times; the two directions of one line get no pair. No pair names the same stop at both ends or a stop without a route. A station whose times are both 0 writes no pairs, so the defaults keep the transfers of v1. The pairs need `swissRailRaptor.transferCalculation=Initial`, which the validator requires anyway (`TRANSFER_CALCULATION`); with `Adaptive` Raptor reads them differently. In the simulation the walks take exactly the routed time, apart from Raptor's transfer walk margin (`swissRailRaptor.transferWalkMargin`, 5 s by default).

## Custom events

The handler writes two event types into the normal events file:

| Event type | Attributes | When |
|---|---|---|
| `cablecarPassengerService` | `kind` (`SERVICE_STARTED`, `DURATION_ASSIGNED`, `WALKED_IN` or `COMPANIONS_JOINED`), `person`, `vehicle`, `stop`, `process` (`BOARDING` or `ALIGHTING`); `duration` for `SERVICE_STARTED` and `DURATION_ASSIGNED`; `virtualStart` and `virtualEnd` for `SERVICE_STARTED`; `outsideSince` and `virtualTime` for `WALKED_IN`; `count`, `position` and `leg` for `COMPANIONS_JOINED`; `companionOf` and `leg` (the agent's leg index) for a companion | A service starts, with its exact virtual times; or a queue head did not board the cabin and keeps its draw for a later one; or a person who waited outside a full waiting area walked in (process `BOARDING`, vehicle the cabin that boards the person); or an agent joined the queue with companions (process `BOARDING`, vehicle the cabin whose call saw it). |
| `cablecarStopVisitClosed` | `vehicle`, `stop`, `boarded`, `alighted`, `occupancy`, `stillWaiting`, `reason` (`FULL`, `HEAD_DID_NOT_FIT`, `SHARING_LIMIT`, `QUEUE_EMPTY`, `TERMINUS`, `WALK_IN`); `companionsOnBoard` below a sample size of 1 | Once per cabin visit, when the cabin may depart. |

- `stop` is the id of the stop facility, `cc_<route>_<station>`. `duration` is the drawn service duration in seconds.
- `DURATION_ASSIGNED` is sent only for a head that did not board the cabin: because it did not fit, because it declined the cabin under the sharing rule, or because it was given to another cabin that has not started it yet (see [Parallel boarding](#parallel-boarding)). It makes the head's draw visible.
- `WALKED_IN` gives the time the person joined the outside queue (`outsideSince`, the first-seen time) and the virtual time at which the person took a free place (`virtualTime`), see [Waiting area limit](#waiting-area-limit).
- `occupancy` is the number of passengers on board when the cabin may depart, companions included; `companionsOnBoard` is their share. It is written only by runs at a sample size below 1, so a 100 % run keeps the attributes of v1. `reason` is explained under [Close reasons](#close-reasons).
- At a sample size below 1, see [Samples below 100 %](#samples-below-100-) for the companion persons `<agentId>#c<k>` and the kind `COMPANIONS_JOINED`.

Event times are the whole second of the engine call; standard boarding and alighting events are not duplicated. Station states and open draws are new in every iteration. The events go through the normal events manager into the normal events file, and the analysis reads them from the live event stream.
