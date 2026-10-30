# Known limitations

[← Documentation index](README.md)

What v1 cannot do on MATSim 2026.0, which setups it rejects, and which values are placeholders. The setup requirements are checked before the run and reported with a validation code.

## Capacity learning

`swissRailRaptor.useCapacityConstraints` is off by default. On MATSim 2026.0 the occupancy query cache of SwissRailRaptor skips the `latestWaitStart` normalization ([matsim-org/matsim-libs#5236](https://github.com/matsim-org/matsim-libs/issues/5236)), so departures that left nobody behind look unavailable and the router finds no cable car route for late departures.

The extension carries a local workaround. `Cablecar.install` installs `RaptorOccupancyFixModule`, which binds `CablecarOccupancyNormalizer` as a controller listener. At the end of each iteration it runs the normalization that the cache skips, so the router builds its query cache from correct data in the next replanning. It acts only if `swissRailRaptor.useCapacityConstraints` is on and `cablecar.raptorOccupancyFix` is true (the default). Without capacity constraints nothing changes.

The limit of the workaround: it works only if nothing asks the router between the end of an iteration and the next replanning. A query in between builds the cache from raw data, and the hook does nothing for that iteration. The supported flow has no such query. The hook lives in the package `ch.sbb.matsim.routing.pt.raptor` of this repository's jar, because it needs package-private access, and it uses no reflection.

Two tests guard it. `CapacityLearningTest` (T13) runs a grid scenario with capacity learning and the hook, and runs in the default build. `RaptorOccupancyCanaryTest` runs the same scenario with `cablecar.raptorOccupancyFix=false` and asserts that the query at 07:29:55 still finds no cable car departure. It fails as soon as MATSim contains the fix; its message then says to delete the hook.

The weekly CI job `matsim-weekly` (Mondays 04:00 UTC and on every push) is switched off until the repository variable `MATSIM_WEEKLY_VERSION` is set: `gh variable set MATSIM_WEEKLY_VERSION --body 2027.0-2026wNN`. It runs `./mvnw -B verify -Dmatsim.version=...`, so a weekly build with the fix turns the canary red. A weekly build that refactors `OccupancyData` makes the job fail at compile time, which is a signal as well. To try it by hand: `.\mvnw verify -Dmatsim.version=2027.0-2026wNN`.

To remove the workaround once MATSim contains the fix:

1. Set `matsim.version` in `pom.xml` to the first release or weekly build with the fix.
2. Delete `src/main/java/ch/sbb/matsim/routing/pt/raptor/CablecarOccupancyNormalizer.java` and `routing/RaptorOccupancyFixModule.java` with its test.
3. In `Cablecar.install`, remove the `RaptorOccupancyFixModule` line and its import. Remove `raptorOccupancyFix` from `CablecarConfigGroup` and its test.
4. Delete `RaptorOccupancyCanaryTest`.
5. Run `.\mvnw verify`. T13 must pass without the hook.
6. Update this section, `README.md` and the design spec (section 6).

What goes wrong, according to the design spec (section 6):

- A departure that left nobody behind counts as available only until its last boarder started waiting, not until it departs.
- A departure without boarders inherits the value of the previous departure.
- After the last observed boarder of the day, no departure is available at all.

At a 12 s headway most cabins leave without boarders off-peak, so the effect dominates the learning results rather than biasing them. The defect was confirmed on 2026-10-28 on MATSim 2026.0 and on the weekly build 2027.0-2026w44: arrivals at 06:59, 07:03 and 07:23 were routed to 07:20, 07:20 and no route, instead of 07:00, 07:10 and 07:30. It is reported upstream as matsim-org/matsim-libs#5236 with the test and a proposed fix. The owner decided on 2026-10-28 not to open a pull request for now.

Capacity learning stays off by default. The Sioux Falls example runs without it. The `learning` profile of the grid example switches it on, see [Getting started](getting-started.md#grid-example).

## The Raptor timetable bound

The planned departure of a cabin at a stop that boards is its boarding close (a stop without boarding: its alighting close). SwissRailRaptor's planned boarding time is therefore a timetable bound, not a guarantee: a traveler who reaches the queue shortly before the close can take the next cabin when the boarding cannot finish in time, by up to one service time plus 1 s. [Model](model.md#departure-time-and-swissrailraptor) explains the departure time.

A related caveat for the statistics: at stops with parallel boarding, `stillWaiting` in the `cablecarStopVisitClosed` event and the statistic `cabinsLeftWithFreeSeatsWhileWaiting` also count people who are already in service with another cabin, see [Model](model.md#parallel-boarding).

## Call order at parallel boarding

At stops with parallel boarding, the queue head comes from the stop's full waiting list (since v2), so a closing cabin no longer misses a waiting person who lies beyond the engine's candidate list; `ParallelBoardingTest.aClosingCabinNeverMissesTheHeadInEitherCallOrder` pins the small case. This changes the boarding assignments of v1 in such cases; the grid defaults contain none (`DefaultsInvarianceTest`). One call-order dependence remains when the queue's virtual time lags behind the clock: in its closing call a cabin may find the head given to another cabin that the engine has not called yet in that second, and it leaves without the next person, whom it would have boarded had the engine called it after the other cabin. The randomized invariant test finds this in about 4 % of random stations (83 of 2,000 at 100 %; 27 to 35 of 500 with companions at 50 % to 10 %), most of them overloaded. Removing it would need one cabin's call to start services in another cabin. [Model](model.md#parallel-boarding) explains it.

## Waiting area limit

Two consequences of how the stop handler sees the waiting area limit, see [Model](model.md#waiting-area-limit):

- **Walk-ins are reported at the boarding start.** The `WALKED_IN` event and the score for waiting outside (`cablecar.outsideWaitingUtilsPerHour`) are thrown in the engine call in which the person's boarding starts, with the exact virtual walk-in time. A person who is still waiting outside, or who walked in but has not started boarding, when the run ends gets neither, so the outside waits of the last minutes of a run are missing from the events and the scores.
- **A burst seen at one cabin arrival.** The stop handler sees arrivals only when a cabin calls. People who arrive while no cabin is at the station are all first seen when the next cabin arrives. If that cabin starts its first boarding at once, the person *C* places behind it is inside from its first-seen time and gets no walk-in, although it waited outside before. Stations served without gaps (a boarding window at least as long as the headway, as in the grid and Sioux Falls examples) are not affected.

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
| `cablecar.sampleSize` in [0.001, 1], and 1 with capacity learning | `SAMPLE_SIZE` | Cabins with 6 to 35 seats cannot be scaled down, so a sample below 100 % runs the cable car at full scale with companions, see [Model](model.md#samples-below-100-). SwissRailRaptor's occupancy tracker sees real riders only, so capacity learning does not work with companions. A `cablecar.sampleSize` other than `qsim.flowCapacityFactor` gives a warning. |
| `qsim` as the mobsim | `MOBSIM` | DSim and Hermes are not supported. A cable car stop handler cannot be turned into a DSim message. |
| Transit in the mobsim | `TRANSIT_OFF` | The cabins are transit vehicles of the mobsim. |
| `cablecar` is deterministic, and neither a transit passenger mode nor a QSim main mode | `NOT_DETERMINISTIC`, `PASSENGER_MODE`, `MAIN_MODE` | The SBB engine needs deterministic modes to be neither passenger modes nor QSim main modes. |
| The SBB transit engine is among the QSim components | none | `SBBTransitModule` only installs the engine, and the QSim components select it, see [Getting started](getting-started.md#activation). Without it the core transit engine would drive the cabins on the network, and the stop handler factory fails with a message. |

## Placeholders in the examples

All numbers in the examples are synthetic placeholders, because no empirical boarding data is available yet.

- **Cabin, headway, windows and profiles.** The grid example uses 10-seat cabins, a 12 s headway, 240 s per section and an 8–12 s boarding window. The Sioux Falls example uses the grid example's 10-seat cabin, windows and service time profiles with a 12 s headway.
- **Waiting areas.** The waiting areas of the Sioux Falls example are placeholders of 60 m².
- **Sharing rule.** Its values are placeholders until observations are available. The Sioux Falls example uses no rule.

The Sioux Falls example is one run that shows the extension on a realistic scenario. It makes no claim about the effect of a cable car: there is no comparison run, no equilibrium (100 iterations, innovation switched off after iteration 90), no calibration of cabin, headway or profiles, and no capacity learning. See "Not claimed" on the [Sioux Falls example](siouxfalls-cablecar-first-line.md#not-claimed) page.

## Not part of v1

The design spec (section 2.2 and appendix C) leaves these out on purpose:

- population samples below 100 % and the eqasim integration;
- DSim and a multi-threaded QSim; such setups fail before the run;
- attaching service windows to existing public transport lines;
- physical rope circulation, line-wide stops, speed changes, evacuation, wind and energy;
- explicit parties of travelers who ride together; the sharing rule represents them statistically;
- the analytical reproduction of the Flesser model, which waits for the answers of the paper's author;
- aerial tramways, which are out of scope in the paper as well.

Later work is sketched in appendix C of the [design spec](superpowers/specs/2026-10-28-cablecar-v1-design.md).
