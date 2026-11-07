# Known limitations

[← Documentation index](README.md)

What the extension (v1 and the v2 features) cannot do on MATSim 2026.0, which setups it rejects, and which values are placeholders. The setup requirements are checked before the run and reported with a validation code.

## Capacity learning

`swissRailRaptor.useCapacityConstraints` is off by default. On MATSim 2026.0 the occupancy query cache of SwissRailRaptor skips the `latestWaitStart` normalization ([matsim-org/matsim-libs#5236](https://github.com/matsim-org/matsim-libs/issues/5236)), so departures that left nobody behind look unavailable and the router finds no cable car route for late departures.

The extension carries a local workaround. `CablecarModule` installs `RaptorOccupancyFixModule` (and `Cablecar.install` does in a run without a cable car), which binds `CablecarOccupancyNormalizer` as a controller listener. At the end of each iteration it runs the normalization that the cache skips, so the router builds its query cache from correct data in the next replanning. It acts only if `swissRailRaptor.useCapacityConstraints` is on and `cablecar.raptorOccupancyFix` is true (the default). Without capacity constraints nothing changes.

The limit of the workaround: it works only if nothing asks the router between the end of an iteration and the next replanning. A query in between builds the cache from raw data, and the hook does nothing for that iteration. The supported flow has no such query. The hook lives in the package `ch.sbb.matsim.routing.pt.raptor` of this repository's jar, because it needs package-private access, and it uses no reflection.

Two tests guard it. `CapacityLearningTest` (T13) runs a grid scenario with capacity learning and the hook, and runs in the default build. `RaptorOccupancyCanaryTest` runs the same scenario with `cablecar.raptorOccupancyFix=false` and asserts that the query at 07:29:55 still finds no cable car departure. It fails as soon as MATSim contains the fix; its message then says to delete the hook.

The weekly CI job `matsim-weekly` runs against the weekly build that the repository variable `MATSIM_WEEKLY_VERSION` names (set to `2027.0-2026w45` on 2026-11-06). To move it to another build: `gh variable set MATSIM_WEEKLY_VERSION --body 2027.0-2026wNN`. It runs only on the schedule (Mondays 04:00 UTC) and on demand (`gh workflow run ci.yml --repo TUBS-IVS/matsim-cablecar`), never on a push or pull request, so it never blocks a merge. The job runs `./mvnw -B verify -Dmatsim.version=...`. A red run is the signal: it fails the workflow, and GitHub notifies the owner. It means one of three things. A compile error means the SBB engine or an API changed, for example a weekly build that refactors `OccupancyData`. A red `RaptorOccupancyCanaryTest` means MATSim contains the fix, see the removal steps below. A red `DefaultsInvarianceTest` means the weekly build changed outputs, and a red `GridScenarioFilesTest` means it changed a data file of `scenarios/grid/` or a value of a config module the grid generator sets (it compares `config.xml` by value, not MATSim's full config dump). On 2026-11-06 the weekly build `2027.0-2026w45` already fails `DefaultsInvarianceTest`; this is to be looked at after 2.0.0. To try it by hand: `.\mvnw verify -Dmatsim.version=2027.0-2026wNN`.

To remove the workaround once MATSim contains the fix:

1. Set `matsim.version` in `pom.xml` to the first release or weekly build with the fix.
2. Delete `src/main/java/ch/sbb/matsim/routing/pt/raptor/CablecarOccupancyNormalizer.java` and `routing/RaptorOccupancyFixModule.java` with its test.
3. In `CablecarModule` and `Cablecar.install`, remove the `RaptorOccupancyFixModule` lines and their imports. Remove `raptorOccupancyFix` from `CablecarConfigGroup` and its test.
4. Delete `RaptorOccupancyCanaryTest`.
5. Run `.\mvnw verify`. T13 must pass without the hook.
6. Update this section, `README.md` and the design spec (section 6).

What goes wrong, according to the design spec (section 6):

- A departure that left nobody behind counts as available only until its last boarder started waiting, not until it departs.
- A departure without boarders inherits the value of the previous departure.
- After the last observed boarder of the day, no departure is available at all.

At a 12 s headway most cabins leave without boarders off-peak, so the effect dominates the learning results rather than biasing them. The defect was confirmed on 2026-10-28 on MATSim 2026.0 and on the weekly build 2027.0-2026w44: arrivals at 06:59, 07:03 and 07:23 were routed to 07:20, 07:20 and no route, instead of 07:00, 07:10 and 07:30. It is reported upstream as matsim-org/matsim-libs#5236 with the test and a proposed fix. The owner decided on 2026-10-28 not to open a pull request for now.

Capacity learning stays off by default. The `fixed` and `routed` profiles of the grid example run without it. The `learning` profile of the grid example switches it on, see [Getting started](getting-started.md#grid-example).

## The Raptor timetable bound

The planned departure of a cabin at a stop that boards is its boarding close (a stop without boarding: its alighting close). SwissRailRaptor's planned boarding time is therefore a timetable bound, not a guarantee: a traveler who reaches the queue shortly before the close can take the next cabin when the boarding cannot finish in time, by up to one service time plus 1 s. [Model](model.md#departure-time-and-swissrailraptor) explains the departure time.

A related caveat for the statistics: at stops with parallel boarding, `stillWaiting` in the `cablecarStopVisitClosed` event and the statistic `cabinsLeftWithFreeSeatsWhileWaiting` also count people who are already in service with another cabin, see [Model](model.md#parallel-boarding).

## Call order at parallel boarding

At stops with parallel boarding, the queue head comes from the stop's full waiting list (since v2), so a closing cabin no longer misses a waiting person who lies beyond the engine's candidate list; `ParallelBoardingTest.aClosingCabinNeverMissesTheHeadInEitherCallOrder` pins the small case. This changes the boarding assignments of v1 in such cases. `ParallelBoardingTest` records the change; the grid defaults are believed to contain no such case, but no test shows it: the fingerprint of `DefaultsInvarianceTest` was first recorded after this change, so it cannot compare the two. One call-order dependence remains when the queue's virtual time lags behind the clock: in its closing call a cabin may find the head given to another cabin that the engine has not called yet in that second, and it leaves without the next person, whom it would have boarded had the engine called it after the other cabin. How often the randomized invariant test finds this, and why it is kept, is in [The queue head and the invariant (5)](#the-queue-head-and-the-invariant-5). [Model](model.md#parallel-boarding) explains it.

## Waiting area limit

Two consequences of how the stop handler sees the waiting area limit, see [Model](model.md#waiting-area-limit):

- **Walk-ins are reported at the boarding start.** The `WALKED_IN` event and the score for waiting outside (`cablecar.outsideWaitingUtilsPerHour`) are thrown in the engine call in which the person's boarding starts, with the exact virtual walk-in time. A person who is still waiting outside, or who walked in but has not started boarding, when the run ends gets neither, so the outside waits of the last minutes of a run are missing from the events and the scores.
- **A burst seen at one cabin arrival.** The stop handler sees arrivals only when a cabin calls. People who arrive while no cabin is at the station are all first seen when the next cabin arrives. If that cabin starts its first boarding at once, the person *C* places behind it is inside from its first-seen time and gets no walk-in, although it waited outside before. Stations served without gaps (a boarding window at least as long as the headway, as in the grid example) are not affected.

## One service channel per cabin

A cabin has one service channel: it serves one person at a time, so a full cabin needs capacity times the service time to board. The extension has no model of several doors per cabin or of two people who board a cabin in the same instant. Several cabins of one station and direction do board at the same time from one queue, each through its own channel (`StopServiceInvariantTest` counts the overlapping boardings); only the start order of the boardings follows the queue order. A station with wide doors looks slower in the model than in reality. Service times, not the number of channels, are the lever: give the profile the time per person that the real door achieves. See [Model](model.md#alighting-then-boarding) and [Model](model.md#parallel-boarding).

## Samples, companions and capacity learning

- **Capacity learning is not supported below 100 %.** SwissRailRaptor's occupancy tracker counts real riders only, and the companions are not MATSim agents. `--sample` therefore switches `swissRailRaptor.useCapacityConstraints` off, with a log line, and a run that sets it on explicitly with `cablecar.sampleSize` below 1 stops with `SAMPLE_SIZE`. Routing in a sample run ignores crowding of the cabins.
- **Companions are not agents.** They have no plan, no score and no choice. They take their place in the queue and the waiting area, board, ride and alight like people, and the analysis counts them as persons. In events they are persons `<agentId>#c<k>`. The cable car events of a companion carry the attribute `leg`, and so does the `COMPANIONS_JOINED` event of the agent, but only when the leg is known. The analyses key companions by the person id and the leg, because one agent can ride the cable car several times in a day and companions of an earlier leg may still wait. A run at 100 % has no companions, no `COMPANIONS_JOINED` event and no `leg` attribute, so its event files stay as in v1.
- **Companions arrive as a batch.** The companions of an agent join the queue in the second of the agent. At moderate load, a group of 1/*f* people is a batch arrival, which makes waits and queues longer than the same demand arriving person by person. A 25 % sample at a utilisation of about 0.9 showed a mean wait of 24 s against 7 s at 100 %; at higher loads the effect is small, because the queue is long anyway. Read the short waits of a sample run with this in mind. See [Samples](samples.md#short-queues-at-moderate-load).
- **Trips with several cable car legs** count the companions of their first cable car leg for the trip-based figures (cable car trips, mode shift). Rides count the companions of each leg.

## The queue head and the invariant (5)

The randomized test of stations checks several invariants. Invariant (5) means: both call orders of the engine within a second give each cabin the same service records. It is counted and bounded, not asserted to be zero. The measured counts are 83 of 2,000 random stations at f = 1, and 27, 27 and 35 of 500 with companions at f = 0.5, 0.25 and 0.1. The test allows at most 90 of 2,000 at f = 1 and the rates 0.06, 0.06 and 0.078 at the three sample sizes. `StopServiceInvariantTest` also pins one traced scenario (seed 8601838624757811895). The cause and the effect are in [Call order at parallel boarding](#call-order-at-parallel-boarding). Removing it would let one cabin's call start services in another cabin, which relies on the order in which the SBB engine calls the stop handler; the contrib cannot pin that without copying engine classes or using reflection.

## Surcharge in routing is per ride

The cable car surcharge is charged once per pt trip, at the first cable car boarding (see [Configuration](configuration.md#pt-fare)). The router, with `surchargeInRouting` on, adds it to every cable car ride, because it prices a ride and does not know the earlier boardings of the trip. A trip with two cable car rides is therefore estimated with two surcharges but pays one. The routing estimate is too high for such a trip; the charge, the scores and the fare revenue are right. Trips with two cable car rides are rare. Switch `surchargeInRouting` off to keep the surcharge out of routing.

## Costs and energy

The cost model and the energy model observe only; nothing in them enters the agents' scores. The anchors of the energy model are weak: the factors of the rolling term are fitted to one planning figure per technology (Bonn for MDG, Wuppertal for TDG; BDG and TDG_TRI reuse the TDG factor, because bicable and tricable lines run on track ropes, with no anchor of their own), the hours, loads and height flows of Wuppertal are assumptions, and the uncalibrated TDG model gives about 1,000 kW, which lies inside the 600 to 1,000 kW that the Wuppertal review quotes. So the 377 kW anchor itself is a doubt, and the TDG factor may fit a low planning figure. Regeneration is off by default, its efficiency is unsourced, and a net feed-in hour is credited at the electricity price. Several cost defaults are unsourced or fitted (the US station staff, the capital split, lifetimes); the share of a total that rests on them is written next to it. German bus maintenance is not converted to USD defaults, so a German scenario supplies its own. The doubts are listed on the [Costs](costs.md#doubts) page.

## Why the extension needs its own stop handler

A gondola cabin leaves after a fixed time, whether everyone got on or not. The stock SBB engine with the default stop handler does not behave like that. The core binds `ComplexTransitStopHandlerFactory` when transit runs in the mobsim. Its handler takes the vehicle type's access time per boarding passenger and keeps a cabin at the stop past its scheduled departure, so cabins that meet waiting passengers leave late.

The test `GridBaselineTest.defaultStopHandlerDelaysCabinsThatMeetWaitingPassengers` pins this behavior for the grid example. With the cable car stop handler, every cabin departs exactly on schedule for the same population, see `GridOperationTest.everyCablecarDepartureIsOnScheduleWithTheModule`.

The cable car stop handler also adds what a gondola station needs: fixed boarding windows, finite cabin capacity and per-passenger boarding and alighting times. It has to check the actual occupancy itself, because the SBB engine preselects the boarding candidates from the stop's waiting list in FIFO order up to the free capacity, and it counts the seats of passengers who are about to alight as already free. For vehicles that are not cable cars, the factory hands over to the default handler.

## Hard QSim requirements

These are checked before the run, see [Configuration](configuration.md#required-settings) for the codes and the config names.

| Requirement | Code | Why |
|---|---|---|
| QSim time step of 1 s | `TIME_STEP` | The QSim clock adds the step size at every step. With a 0.1 s step the clock drifts, for example to 99.9999999999986 s after 1000 steps, and events scheduled at whole seconds are then handled one step late. With 1 s the clock stays exact. Service times below one second are handled inside the stop handler, see [Model](model.md#services-shorter-than-a-second). |
| One QSim thread | `THREADS` | The station states and the registry of service time draws are shared by all cabins and are not thread-safe. |
| `cablecar.sampleSize` in [0.001, 1] (the config check), and 1 with capacity learning | `SAMPLE_SIZE` | Cabins with 6 to 35 seats cannot be scaled down, so a sample below 100 % runs the cable car at full scale with companions, see [Model](model.md#samples-below-100-). SwissRailRaptor's occupancy tracker sees real riders only, so capacity learning does not work with companions. A `cablecar.sampleSize` other than `qsim.flowCapacityFactor` gives a warning. |
| `qsim` as the mobsim | `MOBSIM` | DSim and Hermes are not supported. A cable car stop handler cannot be turned into a DSim message. |
| Transit in the mobsim | `TRANSIT_OFF` | The cabins are transit vehicles of the mobsim. |
| `cablecar` is deterministic, and neither a transit passenger mode nor a QSim main mode | `NOT_DETERMINISTIC`, `PASSENGER_MODE`, `MAIN_MODE` | The SBB engine needs deterministic modes to be neither passenger modes nor QSim main modes. |
| The SBB transit engine is among the QSim components | none | `SBBTransitModule` only installs the engine, and the QSim components select it, see [Getting started](getting-started.md#activation). Without it the core transit engine would drive the cabins on the network, and the stop handler factory fails with a message. |

## Placeholders in the examples

All numbers in the examples are synthetic placeholders, because no empirical boarding data is available yet.

- **Cabin, headway, windows and profiles.** The grid example uses 10-seat cabins, a 12 s headway, 240 s per section and 24 s boarding windows.
- **Waiting areas.** The waiting areas of the grid example (60 m² and 40 m²) are placeholders.
- **Sharing rule.** Its values are placeholders until observations are available. The grid example defines one for illustration and uses none.

The Sioux Falls study ([TUBS-IVS/matsim-siouxfalls-cablecar](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar)) runs the extension on a realistic scenario. It makes no claim about the effect of a cable car either: its cabin, headway and profiles are placeholders, and its runs are no calibrated equilibrium.

## Not part of the extension

The design spec of v1 (section 2.2 and appendix C) left these out on purpose. Population samples (v2, [Samples](samples.md)) and the cost and energy model (v2, [Costs](costs.md)) have been added since:

- the eqasim integration;
- DSim and a multi-threaded QSim; such setups fail before the run;
- attaching service windows to existing public transport lines;
- physical rope circulation, line-wide stops, speed changes, evacuation and wind;
- explicit parties of travelers who ride together; the sharing rule represents them statistically;
- the analytical reproduction of the Flesser model, which waits for the answers of the paper's author;
- aerial tramways, which are out of scope in the paper as well.

Later work is sketched in appendix C of the [design spec](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/design-history/matsim-cablecar/specs/2026-10-28-cablecar-v1-design.md) (in the design history of the Sioux Falls study).
