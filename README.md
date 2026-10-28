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
default handler. It installs neither SBB nor SwissRailRaptor. Loading the config group alone changes nothing.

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

## Service time draws

Boarding and alighting durations come from the profiles of `cablecar.xml`. A truncated profile is a conditional distribution, not a clipped one: `quantile(u) = F^-1(F(lo) + u (F(hi) - F(lo)))`. Each draw is keyed, so it does not depend on the order of events and a passenger who is retried for the next cabin keeps the same draw. Key function: let `h` be the FNV-1a 64-bit hash of the UTF-8 string `personId|legIndex|stationId|process` (`process` is `BOARDING` or `ALIGHTING`). The uniform number is `RandomSource.SPLIT_MIX_64.create(h ^ globalSeed).nextDouble()`.

## Parallel boarding

Several cabins of one station and direction may board at the same time from one queue; each head goes to the boarding cabin that closes first among those that can serve it. Virtual service times do not depend on the order in which the engine calls the cabins of one second. With touching windows (one cabin closes in the second in which the next opens), the person reported by a `DURATION_ASSIGNED` event may depend on that call order, while the virtual times do not.

## Sharing rule

While the queue is short, people often keep a cabin to their own party; as the queue grows they accept strangers. A `sharingRule` element defines this with three integers, and a route stop that boards may reference one rule through its `sharingRule` attribute:

- `partySize` p: the fill limit while the queue is short;
- `aloneUpToQueue` qa: up to this queue pressure the limit is p;
- `fullFromQueue` qf: from this queue pressure on the limit is the capacity; in between it rises as `p + floor((capacity - p) (q - qa) / (qf - qa))`.

The queue pressure q of a cabin is the number of people who started boarding it in this visit plus the people waiting at the stop who were first seen by the decision time and are not in service. The head boards only while the cabin's occupancy (through passengers and a boarding in progress included) is below the limit; otherwise it declines the cabin, nobody behind it boards that cabin, and it goes to another boarding cabin if one can take it. Arrivals that raise the limit let boarding resume, but never earlier than they were first seen. A cabin that leaves with free seats for this reason closes with `SHARING_LIMIT`.

The rule is off by default: without a rule the limit is the capacity and nothing is computed. All values are placeholders until observations are available; for example, with 6 seats and p = 2, qa = 4, qf = 8, a cabin takes 2 of 3 waiting, 4 of 6, and fills up with 9.

## License

GPL-2.0-or-later, see `LICENSE`.

## Reference

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable
cars into public transit: Operational capacity limits due to passenger queuing at
stations. *Journal of Public Transportation* 26, 100094.
[doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)
