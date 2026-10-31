# 1. Station and cabins: what happens at a stop

[← Documentation index](../README.md) · User-level explanation: [Model](../model.md) · Limits: [Limitations](../limitations.md)

All class paths on this page are relative to `org.matsim.contrib.cablecar` (source: `src/main/java/org/matsim/contrib/cablecar/`), except the Raptor hook, which lives in `ch.sbb.matsim.routing.pt.raptor`. "Design §x" means a section of `docs/superpowers/specs/2026-10-29-cablecar-v2-design.md`. Times are seconds, unless a unit is written.

## In plain words

A cable car station is like a small railway platform with a strict clock. A cabin glides in. People who ride on to this station get off, one after another. Then a boarding window opens. People who have been waiting get on, in the order in which they queued, one after another. When the window closes, the cabin leaves. It never waits for stragglers.

Each person needs a little time to get on or off, for example 1.4 s. That time is drawn once per person, station and trip, by a fixed rule that does not depend on the order in which things happen. A person only gets on if the whole boarding fits into the window. Example: the window is 8 s long. Five people take 1.0, 1.4, 1.7, 1.5 and 1.6 s. They end at 1.0, 2.4, 4.1, 5.6 and 7.2 s after the window opens. The sixth person needs 1.8 s and would end at 9.0 s, so that person waits for the next cabin and keeps the 1.8 s.

Cabins can overlap in time at one station (a 12 s headway, the time between two cabins, with a 20 s window). Then two cabins board at once from the same queue, like two doors working side by side. The person at the front of the queue goes to the cabin where that person can start first.

Optional extras: a *sharing rule* (small groups keep a cabin to themselves while the queue is short), a *waiting area limit* (only so many people may stand inside; the rest wait outside and walk in when a place frees), and *companions* (in a sample run, each simulated person stands for several real people, who queue and ride as invisible companions).

Everything the station does is written to the event file as small timestamped messages ("events"). The analysis later reads those events and nothing else.

Words used throughout:

- **Agent**: a simulated person (a MATSim agent). In a sample run an agent comes with companions, who are not agents.
- **Virtual time**: the exact start or end of a service as a real number such as 4.1 s. The simulation itself only calls the station at whole seconds. The station keeps its own exact clock so that services of 1.4 s are not rounded to 2 s.
- **Stop facility**: one stop of one route and direction, with its own queue. Its id is `cc_<route>_<station>`.
- **Queue head**: the first person in the queue who is not yet being served.

## Classes at a glance

| Class (package-relative) | Role | Key methods |
|---|---|---|
| `qsim/CablecarStopService` | The logic of one cabin visit at one stop: alighting, boarding, closing. One object per cabin and stop visit. | `handle`, `earliestStart`, `hasFreeSeat`, `complete`, `startAlighting`, `reason` |
| `qsim/CablecarStationState` | State shared by all cabins at one stop facility: queue, first-seen times, who is in service, waiting area places, companion groups, registered boarding cabins. | `observeWaitingList`, `queueHead`, `chooseCabin`, `eligibleFrom`, `insideFrom`, `recordBoardingStart`, `release`, `configureWaitingArea`, `configureCompanions` |
| `qsim/CablecarStationStates` | Map facility id to its `CablecarStationState`, created on first request. | `of` |
| `qsim/BoardingCabin` | What other cabins may ask of a cabin with an open boarding window (package-private interface). | `earliestStart`, `boardingClose`, `hasFreeSeat`, `vehicleId` |
| `qsim/VisitWindows` | Record of the absolute times of one visit. | `departure` |
| `qsim/FillLimit` | The sharing rule's fill limit L(q). | `of` |
| `qsim/Companions` | The keyed draws for companions (count, position, ids). | `count`, `agentPosition`, `companionId` |
| `qsim/PassengerRef` | Key of one passenger on one leg: person id, leg index, companion index (0 = the agent). | `agent`, `isCompanion`, `id` |
| `qsim/StopServicePort` | What the stop service needs from the engine side (move passengers, counts, sinks for events). | all methods |
| `qsim/ServiceRecord`, `qsim/VisitSummary` | Records handed to the port: one started service; the outcome of a visit. | – |
| `qsim/CablecarTransitStopHandler` | Adapter between the SBB driver of one cabin and the stop services of its visits. Its inner class `Visit` implements the port and throws the events. | `handleTransitStop`, `openVisit`, `outsideWaitingScore`, `Visit#completeBoarding`, `Visit#completeAlighting` |
| `qsim/CablecarTransitStopHandlerFactory` | Gives each cable car vehicle its own handler; delegates all other vehicles. | `createTransitStopHandler`, `model` |
| `qsim/CablecarQSimModule` | Guice module of the QSim: binds the factory, station states, registry, log component; checks that the SBB engine is present. | `configureQSim`, `stopHandlerFactory` |
| `qsim/CablecarStopHandlerLog` | Logs handler counts once per QSim at cleanup. | `notifyMobsimBeforeCleanup` |
| `service/KeyedRandomDurationSource` | Order-independent uniform draw from seed and key; turns it into a duration. | `draw`, `uniform` |
| `service/ServiceTimeRegistry` | Keeps a drawn duration until the service is complete. | `durationFor`, `complete` |
| `service/DistributionServiceTimeModel` | Inverse CDF of a (truncated) profile. | `of`, `quantile`, `maxDuration` |
| `service/ServiceKey`, `service/ServiceProcess` | Key of a draw; `BOARDING` or `ALIGHTING`. | – |
| `events/CablecarPassengerServiceEvent` | Event with kinds `SERVICE_STARTED`, `DURATION_ASSIGNED`, `WALKED_IN`, `COMPANIONS_JOINED`. | `walkedIn`, `companionsJoined`, `withCompanionOf`, `getAttributes`, `convert` |
| `events/CablecarStopVisitClosedEvent` | One event per visit when the cabin may depart. | `getAttributes`, `convert` |
| `events/CloseReason` | Enum of close reasons. | – |
| `events/CablecarEventsReaders` | Events reader that rebuilds both event types from a file. | `createEventsReader` |
| `ch/sbb/matsim/routing/pt/raptor/CablecarOccupancyNormalizer` | Workaround for matsim-libs#5236: iteration-end listener. | `notifyIterationEnds`, `priority` |
| `routing/RaptorOccupancyFixModule` | Binds the normalizer if capacity constraints and the switch are on. | `install` |

Constants used here: `CablecarSpecification.END_TOLERANCE = 1e-9` s (`specification/CablecarSpecification`), `RouteStop.DEFAULT_WALK_IN_SECONDS = 10.0` s, `CablecarConfigGroup.MIN_SAMPLE_SIZE = 0.001`, `Companions.WHOLE_TOLERANCE = 1e-9` (private), `Companions.ID_SEPARATOR = "#c"`, `CablecarTransitStopHandler.OUTSIDE_WAITING_SCORE_KIND = "cablecarOutsideWaiting"`, `CablecarQSimModule.STOP_HANDLER_LOG = "cablecarStopHandlerLog"`, `CablecarTransitStopHandlerFactory.DELEGATE = "cablecarDelegate"`.

---

## 1. The visit and its windows

### In plain words
Every cabin visit at a stop has four times, fixed by the timetable: the cabin arrives, the "getting off" window ends, the "getting on" window opens, the "getting on" window closes. The cabin leaves when the boarding window closes. At the last stop, or at a stop where nobody may board, it leaves when the getting-off window ends.

### Under the hood
**What it does.** Holds the absolute times of a visit and decides when the visit is over.

**Where.** `qsim/VisitWindows`; built in the constructor of `qsim/CablecarTransitStopHandler.Visit` from `supply/CablecarServiceIndex.StopTemplate`.

**How it is computed.**
1. `t0 = service.departureTime()`, the MATSim departure time of the vehicle run (`CablecarService`).
2. `arrival = t0 + arrivalOffset`; `alightingClose = t0 + alightingCloseOffset`.
3. A stop boards if `template.boardingOpenOffset()` is present. Then `boardingOpen = t0 + boardingOpenOffset` and `boardingClose = t0 + boardingCloseOffset`. Otherwise both equal `alightingClose` and `boards = false`.
4. The offsets in the template are relative to the departure time and already include the arrival offset (`CablecarServiceIndex#build`: `boardingOpenOffset = arrival + stop.boardingOpen`, `alightingCloseOffset = arrival + stop.alightingClose`). The order `arrival <= alightingClose <= boardingOpen < boardingClose` is enforced by the validator (page 2), not by `VisitWindows`.
5. `departure() = boards ? boardingClose : alightingClose`.

**Inputs and outputs.** Inputs: `StopTemplate` fields `arrivalOffset`, `alightingCloseOffset`, `boardingOpenOffset`, `boardingCloseOffset`. Output: the `VisitWindows` used by `CablecarStopService`.

**When it runs.** At the first engine call of the cabin at that stop (the handler opens the visit lazily, see section 11).

**Pinned by.** `CablecarStopServiceTest#t1CapacityOverThreeCabins`, `#t2IntermediateStation`, `#earliestStartWaitsForBoardingOpen`; `GridOperationTest#everyCablecarDepartureIsOnScheduleWithTheModule`, `#t9FirstAndLastStation`.

**Limits.** The visit closes at the first engine call at or after `departure()`. Calls are at whole seconds, so with non-integer windows the close can lie up to 1 s after `departure()` ([Model](../model.md#services-shorter-than-a-second)).

---

## 2. Service-time draws (keyed random durations)

### In plain words
How long a person needs to board or to get off is random. But the same person at the same station on the same trip always gets the same number, no matter what else happens. This makes runs repeatable. If a person is turned away from a cabin because the time does not fit, they keep their number for the next cabin.

### Under the hood
**What it does.** Turns (seed, person, leg, station, process, companion) into a duration in seconds, once, and remembers it until the service is complete.

**Where.** `service/KeyedRandomDurationSource#draw` and `#uniform`; `service/ServiceTimeRegistry#durationFor` and `#complete`; `service/DistributionServiceTimeModel#of` and `#quantile`. The source is bound in `CablecarModule` (`new KeyedRandomDurationSource(config.global().getRandomSeed())`); the registry is created in `qsim/CablecarQSimModule#serviceTimeRegistry`.

**How it is computed.**
1. Key text: `personId|legIndex|stationId|process`, with `|c<k>` appended for companion k > 0. `process` is `BOARDING` or `ALIGHTING`. `stationId` is the station id of the specification, not the stop facility id. `legIndex` is the current plan element index of the agent (`WithinDayAgentUtils.getCurrentPlanElementIndex`).
2. `h` = FNV-1a 64-bit hash of the UTF-8 bytes: start `0xcbf29ce484222325`; for each byte `h = (h XOR byte) * 0x100000001b3`.
3. `u = RandomSource.SPLIT_MIX_64.create(h XOR globalSeed).nextDouble()`, a uniform number in [0, 1). The "global seed" is `config.global().getRandomSeed()`. The generator is Apache Commons RNG; the test comment of `goldenValueIsPinned` states a 53-bit double.
4. Duration `= model.quantile(u)`. A model is the inverse cumulative distribution (CDF) of the profile, cached per `ProfileSpec` in the factory (`models.computeIfAbsent(profile, DistributionServiceTimeModel::of)`).
5. Truncated profiles are conditional, not clipped: `quantile(u) = clamp( F^-1( F(lo) + u (F(hi) - F(lo)) ), lo, hi )`, with `lo`/`hi` from `ProfileSpec#supportMin/supportMax`. For an infinite bound `F(lo) = 0` or `F(hi) = 1`. In plain words: the draw is spread over the allowed range only, instead of cutting off long values.
6. Profile kinds: `Constant` (always the value), `Triangular`, `Gamma`, `LogNormal` (Apache Commons Statistics distributions), `Empirical` (piecewise linear CDF through the points; at or below the first point the first value, at or above the last point the last value; a flat step, `span == 0`, returns the upper point).
7. Registry: `durationFor` draws on the first request for a `ServiceKey` and returns the stored value afterwards; `complete` removes it.
8. Companions: the key has the extra `|c<k>`. Companion 0 is the agent, so the agent's draw does not depend on the sample size.

Worked example (golden value of the test): seed 4711, person `p1`, leg 3, station `A`, boarding. Key text `p1|3|A|BOARDING`, `u = 0.33232165591295726`.

**Inputs and outputs.** Input: `config.global().randomSeed`; the profiles of the specification. Output: durations, visible in events (`SERVICE_STARTED.duration`, `DURATION_ASSIGNED.duration`). No file.

**When it runs.** The first time a head or an alighting passenger is looked at in `CablecarStopService#handle` or `#startAlighting`. The registry belongs to the QSim scope, so it starts empty in every iteration.

**Pinned by.** `KeyedRandomDurationSourceTest` (`sameSeedGivesSameDraws`, `otherSeedGivesOtherDraws`, `drawsDoNotDependOnOrder`, `legIndexSeparatesDraws`, `goldenValueIsPinned`, `companionsHaveTheirOwnDraws`); `ServiceTimeRegistryTest` (`retryKeepsTheDraw`, `completionReleasesTheDraw`); `DistributionServiceTimeModelTest` (`constantIgnoresU`, `triangularMatchesCommonsStatistics`, `truncatedGammaIsConditionalNotClipped`, `empiricalInterpolatesTheCdf`, `maxDurationIsTheUpperBound`, `truncatedEmpiricalStaysInsideTheBounds`); `GridOperationTest#openDrawsDoNotReachTheNextIteration`.

**Limits.** Both directions of a station share the station id; two draws of one person differ by leg index. A stop without a profile hands a `null` model to the registry; how the specification prevents that is for page 2 and is not checked here.

---

## 3. Alighting first, then boarding, on a continuous clock

### In plain words
A cabin has one door lane: one person at a time. First everyone who wants to get off here gets off. Only then does boarding start. A service only starts if it will be finished by the closing time. The simulation looks at the station once per second, but the station remembers exact times, so a 1.4 s service ends exactly 1.4 s after the previous one.

### Under the hood
**What it does.** Runs the one-channel service of one visit.

**Where.** `qsim/CablecarStopService#handle` (the whole visit), `#complete`, `#startAlighting`, `#start`, `#earliestStart`, `#hasFreeSeat`, `#occupancy`.

**How it is computed.** Each call of `handle(now, leaving, candidates)`:
1. Refuses a call after the visit closed (`IllegalStateException`), and a first call at any time other than `windows.arrival()`.
2. Observes the waiting list (section 4).
3. At the first call only: `alightQueue = leaving` (engine order) followed by `port.companionsLeaving()` (companions in boarding order); `started = true`; if the stop boards, the cabin registers at the station.
4. Loop, in this order:
   - a. If a service is in progress and `end <= now + END_TOLERANCE`: complete it. Alighting: `port.completeAlighting(p, now)` (false means the engine refused, which throws), `alighted++`. Boarding: `port.completeBoarding(p, now)` (false throws), `station.release(p)`, `boarded++`. Then `registry.complete(key)`, and the channel is free. Standard MATSim events carry the second `now`; the custom event carries the exact virtual times.
   - b. If a service is still in progress: leave the loop.
   - c. If someone is left in `alightQueue`: draw the duration; `s = max(channelFreeAt, arrival)`; `e = s + d`. If `e > alightingClose + END_TOLERANCE` the run aborts (`IllegalStateException`: a passenger is never carried past the destination). Else start the service and continue the loop.
   - d. If the stop does not board: leave the loop.
   - e. Boarding: head = `station.queueHead()`. No head or no free seat: leave the loop.
   - f. Draw `d` for the head (boarding profile). `earliest = earliestStart(head)` (formula below).
   - g. If `earliest = +infinity`, the sharing rule keeps the head out: remember it as `held`. Else if `earliest + d > boardingClose + END_TOLERANCE`, the head does not fit (full fit rule): remember it as `deferred`.
   - h. Ask `station.chooseCabin(head, d)` (section 5). If it is not this cabin: leave the loop.
   - i. Else: `s = earliestStart(head)`; clear `deferred` and `held`; if the head walked in (`insideFrom > firstSeen`) call `port.walkedIn(head, firstSeen, insideFrom)`; start the boarding at `s` (`inService`, `channelFreeAt = s + d`, `port.serviceStarted`); `boardedThisVisit++`; `station.markInService`; `station.recordBoardingStart(head, s)`. Loop again.
5. Close check (section 7): if `now >= windows.departure()` and no service is in progress, close.
6. Return `1.0` while the visit is open and `0.0` when the cabin may depart (the stop handler contract of the SBB engine; the engine is not in this repository).

`earliestStart(head) = max( channelFreeAt, boardingOpen, station.eligibleFrom(head), station.lastBoardingStart() )`. In plain words: not before the door lane is free, not before the window opens, not before the person may start (first seen, or walked in), and not before the previous boarding start at this station. With a sharing rule, if the occupancy at that time is not below the fill limit, the start moves to the first later time at which a person is first seen and the limit rises above the occupancy; if there is no such time it is `+infinity` (section 6).

Seats: `hasFreeSeat() = capacity - occupancy() > 0`, with `occupancy() = port.onBoard() + port.companionsOnBoard() + (1 if a boarding is in progress)`. The engine counts real passengers only, so the stop service counts seats itself.

Worked example (constant 0.9 s per person, 10 seats, window 9 s to 18 s after arrival, 10 waiting): boardings start at 9.0, 9.9, ..., 17.1 and the tenth ends at 18.0. A completion exactly at the close is accepted because of the tolerance 1e-9 (`EndToleranceTest`). An eleventh person finds no free seat; even with a seat, a start at 18.0 would end at 18.9, after the close, so the person would not start.

**Inputs and outputs.** Inputs: the engine call arguments `now`, `leaving`, `candidates`; the port. Events (via the port): `SERVICE_STARTED` for each started service, `DURATION_ASSIGNED`, `WALKED_IN` (sections 7, 8, 13).

**When it runs.** In every engine call of the cabin while it is at the stop (mobsim step, whole seconds).

**Pinned by.** `CablecarStopServiceTest` (`t1CapacityOverThreeCabins`, `t2IntermediateStation`, `t3SubSecondDurationsUseTheCarryOverClock`, `t4CompletionAtCloseIsAccepted`, `t5HeadDeferral`, `t10NoStartBeforeFirstSeen`, `earliestStartWaitsForBoardingOpen`, `aFirstCallAfterTheArrivalIsRefused`, `aCallAfterTheVisitClosedIsRefused`, `alightingThatDoesNotFitAborts`); `EndToleranceTest` (`aDayOfFullCabinsWithConstantProfilesBoardsAndAlightsEveryone`, `anEndBeyondTheToleranceIsStillRefused`, `aBoardingEndBeyondTheToleranceDoesNotStartInThatCabin`); `GridOperationTest#t3SubSecondServiceInAFullRun`, `#t10CausalityInAFullRun`.

**Limits.** One service channel per cabin ([Limitations](../limitations.md#one-service-channel-per-cabin)). A virtual boarding start may lie before `now` (the clock lags), but never before the person's first-seen time.

---

## 4. The station queue and "no look-ahead"

### In plain words
The station only knows about people it has actually seen. A person counts as "seen" the first time a cabin looks at the stop's waiting list after the person arrived. Nobody can start boarding before the moment they were first seen. People line up in the order in which they were first seen.

### Under the hood
**What it does.** Keeps the day's queue per stop facility, with first-seen times, shared by all cabins.

**Where.** `qsim/CablecarStationState#observe`, `#observeWaitingList`, `#queueHead`, `#firstSeen`, `#waitingSeenBy`, `#markInService`, `#release`; `qsim/CablecarStationStates#of`; on the handler side `Visit#waitingList`.

**How it is computed.**
1. At every call, `observe(candidates, now)` records `now` for candidates not seen before (`putIfAbsent`).
2. `observeWaitingList(port.waitingList(), now)` then handles the stop's *full* waiting list in FIFO order, not the engine's candidate list, which the engine cuts to the cabin's free seats ("K13" in the code comments). For each agent not yet in the queue: `firstSeen.putIfAbsent(agent, now)`; companions are drawn (section 9); the agent and its companions are appended to the queue.
3. The port's list (`Visit#waitingList`) is the SBB tracker's agents at the facility, minus those in service and those already in the vehicle. It also checks that each person waits for a later stop of this route (section 11).
4. An agent in the queue who is no longer in the list and not in service has left without boarding: `leave` removes queue entry, first-seen time and place. With a waiting area its place frees at `now` (section 8). Its waiting companions leave too; companions in service keep the group until release.
5. `queueHead()` is the first queue member not in service.
6. `release(p)` after boarding completes forgets service, first-seen time, queue entry and place, so a later visit starts afresh. The companion group is forgotten with its last member.
7. `waitingSeenBy(t)` counts queue members not in service with `firstSeen <= t` (used by the sharing rule).
8. A person who joins again on the same leg while its group still waits causes `IllegalStateException`. One of an earlier leg is a different `PassengerRef` and is fine.

Worked example (`FirstSeenTest`): 5 people wait from t = 10; capacity 2, so the engine's candidates are p1, p2. Cabin 2 arrives at 11 with candidates p2, p3. p3 and p5 are recorded at 10.0, not 11, because the full list was observed at 10.

**Inputs and outputs.** Reads SBB `TransitStopAgentTracker#getAgentsAtFacility`. No events of its own.

**When it runs.** Start of every `handle` call, before alighting.

**Pinned by.** `FirstSeenTest#aPersonBehindTheEnginesCutIsSeenAtItsFirstCall`; `CablecarStopServiceTest#t10NoStartBeforeFirstSeen`; `SharingRuleTest#thePeopleBehindTheEnginesCutAreSeenAndCountInTheQueuePressure`; `CompanionsTest#aPrunedAgentsGroupLivesWhileACompanionIsInService`.

**Limits.** People who arrive while no cabin is at the station are all first seen when the next cabin arrives ([Limitations](../limitations.md#waiting-area-limit)).

---

## 5. Parallel boarding and the choice of cabin for the queue head

### In plain words
Often two cabins are at the station at once. The person at the front of the queue goes to the cabin where they can start boarding soonest. Nobody jumps the queue: if the front person fits nowhere, the people behind wait too.

### Under the hood
**What it does.** Assigns each head to one of the cabins registered at the station.

**Where.** `qsim/CablecarStationState#register`, `#deregister`, `#chooseCabin`, `#recordBoardingStart`, `#lastBoardingStart`; `qsim/BoardingCabin#earliestStart`; `qsim/CablecarStopService#handle` (steps 4f to 4i).

**How it is computed.**
1. A cabin registers at its first call if the stop boards, and deregisters when it closes.
2. `chooseCabin(head, d)` keeps the registered cabins with a free seat and with `earliestStart(head) + d <= boardingClose + END_TOLERANCE`. A cabin whose `earliestStart` is `+infinity` drops out.
3. Among them it takes the minimum `earliestStart(head)`; ties go to the smaller `boardingClose`, then to the smaller vehicle id (`Id<Vehicle>` order).
4. The chosen cabin starts the head. Any other cabin that is called leaves the head alone and starts nobody in this call.
5. `recordBoardingStart(p, s)` throws if `s < lastBoardingStart`: boarding starts at one station never go back in time, across cabins.

Worked example: cabin X's channel is free at 20, cabin Y's at 12. The head was first seen at 10, the previous boarding start was 11, both windows are open. `earliestStart` of X is max(20, 11) = 20, of Y max(12, 11) = 12. The head goes to Y, even if X closes first. Choosing the earliest *start*, not the earliest departure, lets both doors work: with a permanent queue, 10 seats and a 12 s headway the user docs report 50 boardings a minute instead of about 46 ([Model](../model.md#parallel-boarding)).

**Inputs and outputs.** None beyond sections 3 and 4.

**When it runs.** Inside every `handle` call at a boarding stop.

**Pinned by.** `ParallelBoardingTest` (`overlappingWindowsServeOneQueue`, `headGoesToTheCabinWhereItStartsFirst`, `aPermanentQueueFillsEveryCabin`, `middleStationWithAlightingThroughPassengersAndOverlappingWindows`, `aClosingCabinNeverMissesTheHeadInEitherCallOrder`, `callOrderDoesNotChangeVirtualTimes`, `touchingWindowsNeverSelectAPersonTwice`, `parallelBoardingBeatsOneCabinAtATime`, `stationStatesAreSharedPerFacility`); `StopServiceInvariantTest#randomStationsKeepTheInvariants`.

**Limits.** One residual call-order dependence is measured and bounded, not removed: 83 of 2,000 random stations at f = 1 (27, 27 and 35 of 500 at f = 0.5, 0.25 and 0.1). One traced case is pinned by `StopServiceInvariantTest#theTracedScenarioShowsTheResidualCallOrderDependence`. See [Limitations](../limitations.md#the-queue-head-and-the-invariant-5).

---

## 6. The sharing rule

### In plain words
While the queue is short, small parties like to keep a cabin for themselves. The rule models this with a fill limit: with few people waiting only a few may board; with a long queue the cabin fills up. Example for an empty 6-seat cabin: with 4 or fewer waiting, at most 2 board; with 8 or more, all 6.

### Under the hood
**What it does.** Limits how full a cabin gets while the queue is short.

**Where.** `qsim/FillLimit#of`; `qsim/CablecarStopService#earliestStart`, `#belowFillLimit`; `qsim/CablecarStationState#waitingSeenBy`, `#firstSeenTimesAbove`; the rule record `specification/CablecarSpecification.SharingRule(id, partySize, aloneUpToQueue, fullFromQueue)`, which reaches the stop service through `StopTemplate#sharingRule`.

**How it is computed.** With p = `partySize`, qa = `aloneUpToQueue`, qf = `fullFromQueue`, C = cabin capacity, q = queue pressure:
- `L(q) = C` if there is no rule or `q >= qf`.
- `L(q) = p` if `q <= qa`.
- Otherwise `L(q) = p + floor( (C - p) * (q - qa) / (qf - qa) )` (integer division of non-negative terms).
- Queue pressure at time t: `q(t) = boardedThisVisit + waitingSeenBy(t)`: people who started boarding this cabin in this visit, plus queue members who are not in service and were first seen at or before t. Companions count; people outside a full waiting area count too; through passengers do not.
- The head may start at time s if `occupancy() < L(q(s))` (the occupancy includes through passengers, companions and a boarding in progress).
- If not, `earliestStart` scans `firstSeenTimesAbove(s)` (the distinct later first-seen times, increasing) and returns the first t with `occupancy() < L(q(t))`; if there is none, `+infinity`. In plain words: boarding resumes when someone new shows up and raises the pressure, but never earlier than that person was seen.

Table (C = 6, p = 2, qa = 4, qf = 8): q = 0 to 4 gives 2; q = 5 gives 3; 6 gives 4; 7 gives 5; 8 or more gives 6. Worked example: two through passengers on board and three waiting: q = 3, so L = 2, and the occupancy 2 is not below 2. Nobody boards. Without a rule all three would.

**Inputs and outputs.** Config: the `sharingRule` element and a stop's `sharingRule` attribute (page 2). Output: close reason `SHARING_LIMIT`; `DURATION_ASSIGNED` for the held head (section 7).

**When it runs.** Inside `earliestStart`, called in steps 4f, 4h, 4i and by other cabins' `chooseCabin`.

**Pinned by.** `FillLimitTest` (`withoutRuleTheLimitIsTheCapacity`, `limitFollowsTheThresholds`); `SharingRuleTest` (`t23ShortQueueTakesOneParty`, `withoutRuleEverybodyBoardsTheFirstCabin`, `t23LimitBetweenTheThresholds`, `t23PressureFillsTheCabin`, `t23ThroughPassengersCount`, `t24ArrivalsRaiseTheLimit`, `thePeopleBehindTheEnginesCutAreSeenAndCountInTheQueuePressure`, `t25CabinAtItsLimitLeavesTheHeadToAnother`); `CompanionsTest#companionsCountInTheSharingRulesQueuePressure`; `GridOperationTest#sharingRuleInAFullRun`.

**Limits.** Placeholder values; the Sioux Falls example uses no rule ([Limitations](../limitations.md#placeholders-in-the-examples)).

---

## 7. Why a cabin leaves: close reasons and the visit-closed event

### In plain words
When a cabin may depart, the station writes one message: how many got on and off, how many are aboard, how many still wait, and why the cabin left (full, nobody waiting, the first person in line did not fit, ...).

### Under the hood
**What it does.** Ends the visit, decides the `CloseReason` and reports a `VisitSummary`.

**Where.** `qsim/CablecarStopService#handle` (close block), `#reason`; `qsim/CablecarTransitStopHandler.Visit#visitClosed`; `events/CloseReason`, `events/CablecarStopVisitClosedEvent`.

**How it is computed.** The visit closes in the call with `now >= windows.departure()` and no service in progress (a service that ends within `END_TOLERANCE` of now is completed first):
1. If a head was `deferred` in this call, or `held` in this or an earlier call, and it is still queued and not in service: `port.durationAssigned(head, BOARDING, d)` throws `DURATION_ASSIGNED`, so the draw is visible. At most once per visit. A head already in service with another cabin is skipped.
2. The cabin deregisters (boarding stop).
3. `companions = port.companionsOnBoard()`. Summary: `boarded` and `alighted` (this cabin's counters, companions included), `occupancy = port.onBoard() + companions`, `stillWaiting = port.waitingAtStop() + station.waitingCompanions()`, `reason`, `companionsOnBoard = companions`.
4. The reason, first match wins:

| Order | Reason | Condition in `reason(deferred)` |
|---|---|---|
| 1 | `TERMINUS` | `!windows.boards()` |
| 2 | `FULL` | `port.onBoard() + port.companionsOnBoard() == capacity` |
| 3 | `WALK_IN` | `deferred != null && deferred.walkingIn`, or `deferred == null && held != null && held.walkingIn` |
| 4 | `HEAD_DID_NOT_FIT` | `deferred != null` |
| 5 | `SHARING_LIMIT` | `held != null` |
| 6 | `QUEUE_EMPTY` | otherwise |

   `walkingIn` is `stillWalkingIn(head, d)`: `eligibleFrom(head) > firstSeen(head)` and `eligibleFrom(head) + d > boardingClose + END_TOLERANCE`. In plain words: the walk-in alone leaves too little time.
5. `visitClosed` throws `cablecarStopVisitClosed`. The attribute `companionsOnBoard` is written only if the handler's `sampleSize < 1`; for f = 1 the event has the v1 attributes plus `reason`.

`deferred` is local to one call. `held` is a field and survives until this cabin starts a boarding or a head is deferred instead. A cabin for which the head did not fit, but which is not the chosen one, gets `HEAD_DID_NOT_FIT` even if another cabin takes the head.

**Inputs and outputs.** Event `cablecarStopVisitClosed`: `vehicle`, `stop` (facility id), `boarded`, `alighted`, `occupancy`, `stillWaiting`, `reason`, `companionsOnBoard` (only f < 1). `stillWaiting` uses the tracker's count (which still holds people in service with another cabin) plus companions in the queue, so it includes people already in service elsewhere.

**When it runs.** Once per visit, in the last call.

**Pinned by.** `WaitingAreaLimitTest#aHeadHeldByTheSharingRuleWhileWalkingInClosesWithWalkIn`, `#aHeldHeadStillWalkingInThatIsDeferredLaterClosesWithWalkIn`; `CablecarStopServiceTest#t5HeadDeferral`; `SharingRuleTest#t25CabinAtItsLimitLeavesTheHeadToAnother`; `CablecarEventsTest#bothEventTypesSurviveAWriteAndReadCycle`, `#aWalkInAndTheWalkInCloseReasonSurviveAWriteAndReadCycle`; `CompanionsTest#aFullRunWritesNoCompanionAttributes`.

**Limits.** With touching windows the reason can depend on the engine's call order within a second; the boarding times do not ([Model](../model.md#close-reasons)).

---

## 8. Waiting area limit and walk-in

### In plain words
A small station may hold only C people inside. The rest wait outside. When someone inside starts boarding, a place frees and the first person outside walks in. That takes 10 s by default. Nobody overtakes. Optionally, waiting outside costs score points.

### Under the hood
**What it does.** Delays the earliest start of people who had to wait outside.

**Where.** `qsim/CablecarStationState#configureWaitingArea`, `#enqueue`, `#insideFrom`, `#eligibleFrom`, `#recordBoardingStart`, `#leave`; `qsim/CablecarStopService#stillWalkingIn`; `qsim/CablecarTransitStopHandler#outsideWaitingScore`, `Visit#walkedIn`.

**How it is computed.**
1. The area is configured per facility at the first visit from `StopTemplate.waitingAreaCapacity` (empty = no limit) and `walkInSeconds` (default `RouteStop.DEFAULT_WALK_IN_SECONDS = 10.0`). Later visits must pass identical values (else `IllegalStateException`). Configuring after the first observation, or with a capacity below 1, also throws.
2. With a limit C, each queue member (companions included) gets a place number j in the day's queue order. `boardingStartByPlace[j]` is NaN while the member waits, the virtual boarding start once it started, or the time of leaving if the member left unserved.
3. `inside(j) = firstSeen(j)` if `j < C`; else `inside(j) = max( firstSeen(j), boardingStart(j - C) )`. It throws if place `j - C` has not started; the head is never in that state.
4. `eligibleFrom(j) = inside(j) + walkInSeconds` if `inside(j) > firstSeen(j)`, else `firstSeen(j)`. Without a limit: `firstSeen(j)`.
5. When a walk-in happens (`inside > firstSeen`), `port.walkedIn(head, outsideSince = firstSeen, virtualTime = inside)` is called just before the service starts. The handler throws `WALKED_IN` and, for real persons only, a `PersonScoreEvent` (kind `cablecarOutsideWaiting`, time `now`) with amount `utilsPerHour * (virtualTime - outsideSince) / 3600`, unless the rate is 0. In plain words: hours spent outside times the rate. Companions get the `WALKED_IN` event but no score.

Worked example (C = 2, walk-in 10 s, 1 s per boarding): p1 to p4 wait from 0, boarding opens at 5. p1 starts at 5 and p2 at 6. p3 takes p1's place at 5 and may start at 15; p4 takes p2's place at 6 and starts at 16. At -1 util/h, p3 (outside from 0 to 5) scores `-1 * 5 / 3600 = -0.0014`; a person who waited 600 s outside scores -0.1667.

**Inputs and outputs.** Config: `cablecar.outsideWaitingUtilsPerHour` (default 0, must be finite, checked in `CablecarConfigGroup#checkConsistency`); stop attributes `waitingAreaCapacity`, `waitingAreaSquareMeters`, `walkInSeconds` (page 2). Events: `WALKED_IN` (`outsideSince`, `virtualTime`), `PersonScoreEvent`.

**When it runs.** Configured when the visit opens; evaluated in every boarding decision.

**Pinned by.** `WaitingAreaLimitTest` (`noLimitWithoutTheAttribute`, `theFirstCapacityPersonsStartAtFirstSeen`, `theFirstOutsidePersonWalksInWhenAPlaceFrees`, `orderIsKeptAndAWalkingHeadLetsTheCabinLeave`, `outsideWaitingIsScored`, `sharingRuleAndWaitingAreaTogetherKeepTheOrder`, `aPersonWhoLeavesFreesThePlaceAtTheTimeOfLeaving`); `CompanionsTest#companionsTakePlacesInTheWaitingArea`, `#aPrunedGroupFreesItsPlacesAtTheTimeOfLeaving`; invariant (6) in `StopServiceInvariantTest`.

**Limits.** Walk-ins are reported only at boarding start, so waits of people still outside at the end of the run are missing. When a burst of people is first seen at one cabin arrival and that cabin starts its first boarding at once, the person C places behind gets `inside = firstSeen` and so no walk-in, although that person waited outside before ([Limitations](../limitations.md#waiting-area-limit)).

---

## 9. Companions at sample sizes below 1

### In plain words
In a 25 % sample, one simulated person stands for 4 real ones. A cabin with 10 seats cannot be scaled to 2.5 seats, so the station keeps full scale: each simulated person brings 3 invisible companions. They stand in the queue, take seats and get off at the same stop as their agent. They are not agents: no plan, no score.

### Under the hood
**What it does.** Adds `1/f - 1` companions per agent per queue entry, with their own draws.

**Where.** `qsim/Companions#count`, `#agentPosition`, `#companionId`; `qsim/CablecarStationState#configureCompanions`, `#observeWaitingList`, `#recordExit`, `#exitOf`; `qsim/PassengerRef`; handler side `Visit#companionsJoined`, `#completeBoarding`, `#completeAlighting`, `#companionsLeaving`, `#companionsOnBoard` and `CablecarTransitStopHandler#checkCapacity`.

**How it is computed.**
1. `f = cablecar.sampleSize`, valid in [0.001, 1]. It is configured per station with seed and station id; a mismatching reconfiguration throws.
2. Count: `mean = 1/f - 1`. If `|mean - round(mean)| < 1e-9` the count is `round(mean)` with no draw (f = 1 gives 0). Otherwise `n = floor(mean)`, `u = uniform(seed, "personId|leg|stationId|companions")`, and the count is `n + 1` if `u < mean - n`, else `n`. In plain words: the average is exactly `1/f - 1`. Example f = 0.3: mean 2.333, so a third of the agents bring 3 and the others 2.
3. Position: group size `g = count + 1`; `position = min(g - 1, floor(u * g))` with `u = uniform(seed, "personId|leg|stationId|position")`; 0 if alone. Queue order: companions 1 to `position`, the agent, the remaining companions.
4. Companion ids are `<agentId>#c<k>`. All members get the agent's first-seen time. Each leg has its own group.
5. Exit: on joining, `station.recordExit(agent, agent.getDesiredDestinationStopId())`. Companions alight where their agent wanted to.
6. The handler keeps companions by exit stop in `companionsByExit` (boarding order). Boarding a companion fails if `real + companionsOnBoard >= capacity`. At alighting, companions leave after the real passengers. At the last stop all must leave, else `IllegalStateException`. After every real boarding, `checkCapacity` throws if real passengers plus companions exceed the capacity.
7. Seats, `FULL`, `stillWaiting`, queue pressure and waiting area places all count companions.

**Inputs and outputs.** Config `cablecar.sampleSize`. Events: `COMPANIONS_JOINED` (person = agent, `count`, `position`, `leg`; vehicle = the cabin whose call saw it; time `now`). Companion events carry person `<agentId>#c<k>`, `companionOf` and `leg`. `cablecarStopVisitClosed` gets `companionsOnBoard`. There are no `PersonEntersVehicle` events for companions.

**When it runs.** At queue entry (observation), then in boarding and alighting like persons.

**Pinned by.** `CompanionsTest` (all tests, notably `sampleSizeOneMakesNoCompanionsAndChangesNoDraw`, `aGroupOfTenFillsSixSeatsAndBoardsTheRestOnTheNextCabin`, `companionsAndRealPassengersNeverExceedTheCapacity`, `companionsAlightAtTheirAgentsExitAndNobodyRidesPastTheTerminus`, `theAgentsPositionInItsGroupIsUniform`, `fractionalGroupsAreExactOnAverage`, `theGroupsOfTwoLegsKeepTheirOwnExits`, `anAgentMayRejoinWhileCompanionsOfItsEarlierLegStillWait`); `KeyedRandomDurationSourceTest#companionsHaveTheirOwnDraws`; `CablecarEventsTest#companionEventsSurviveAWriteAndReadCycle`.

**Limits.** Companions arrive as a batch; no capacity learning below 1 ([Limitations](../limitations.md#samples-companions-and-capacity-learning), [Samples](../samples.md)).

---

## 10. Drop-off-only stops and the terminus

### In plain words
Some stops only let people out: the last station, or an intermediate drop-off. The cabin does nothing there but let people off, and leaves when the getting-off window ends. Nobody can board.

### Under the hood
**What it does.** A stop without boarding offsets has `boards = false`.

**Where.** `qsim/CablecarTransitStopHandler.Visit` (constructor), `qsim/VisitWindows#departure`, `qsim/CablecarStopService#handle` (the `!windows.boards()` break), `#reason`.

**How it is computed.** No registration at the station, no head selection, departure at `alightingClose`, reason `TERMINUS` (also for an intermediate drop-off stop, not only the last stop). `Visit#checkWaitsForThisRoute` is skipped because `boards` is false. That nobody plans a cabin leg starting at such a stop is a routing matter (page 2); `DropOffStopTest` shows it for the grid example.

**Inputs and outputs.** A stop without `boardingOpen`/`boardingClose`. Event `cablecarStopVisitClosed` with `TERMINUS`.

**When it runs.** Like section 3, without the boarding steps.

**Pinned by.** `DropOffStopTest#everyDepartureIsOnScheduleAtADropOffOnlyStop`, `#noBoardingAtTheDropOffStopFromAccessOrTransfer`; `GridOperationTest#t9FirstAndLastStation`.

**Limits.** None beyond [Limitations](../limitations.md).

---

## 11. Integration into the SBB transit engine

### In plain words
The simulation uses SBB's timetable-driven public transport engine. The contrib plugs its own "stop handler" into it for cable car vehicles, so cabins follow the station rules above. Buses keep the normal handler.

### Under the hood
**What it does.** Replaces the stop handler factory; gives each cabin one handler.

**Where.** `qsim/CablecarQSimModule#configureQSim`, `#stopHandlerFactory`; `qsim/CablecarTransitStopHandlerFactory#createTransitStopHandler`; `qsim/CablecarTransitStopHandler#handleTransitStop`, `#openVisit`; `qsim/CablecarStopHandlerLog`; `Cablecar#install`; `CablecarModule#install`.

**How it is computed.**
1. `CablecarModule` installs `CablecarQSimModule` as an overriding QSim module. `Cablecar#install` selects SBB's engine and adds the named component `cablecarStopHandlerLog` when the scenario has a cable car.
2. `ComplexTransitStopHandlerFactory` is bound as the delegate under the name `cablecarDelegate`. The provider `stopHandlerFactory` returns the cable car factory, but throws `IllegalStateException` if the QSim components lack `SBBTransitEngineQSimModule.COMPONENT_NAME`.
3. Station states and registry are QSim-scope singletons, so each iteration starts empty.
4. Factory: if `CablecarServiceIndex#forVehicle(id)` knows the vehicle, it creates a `CablecarTransitStopHandler` (`cabinHandlers++`); else it delegates (`delegatedHandlers++`). It reads `outsideWaitingUtilsPerHour` and `sampleSize` from `CablecarConfigGroup` and the seed from `config.global()`. The `Message` variant (DSim) always delegates; the handler's `toMessage()` throws `UnsupportedOperationException`.
5. Per call, the handler requires `relocating` to be empty (else it throws). `openVisit` takes the next `StopTemplate` of the route in order (`nextStop++`); it throws if the facility differs or the route is exhausted. A new `Visit` is created when the facility changes. Then `visit.stopService.handle(now, refs(leaving), refs(entering))`.
6. Guard: a person waiting at a boarding cable car stop for a stop that is not later on this route stops the run. The facility `cc_<route>_<station>` must belong to one route only (`ForeignRouteAtCablecarStopTest`).
7. At QSim cleanup `CablecarStopHandlerLog` logs `cable car stop handlers: {} cabins, {} delegated`.
8. The requirements one QSim thread, 1 s step and mobsim `qsim` are checked by the validator (page 2; codes `THREADS`, `TIME_STEP`, `MOBSIM`).

**Inputs and outputs.** Reads the SBB `TransitStopAgentTracker`. Moves people only through `PassengerAccessEgress#handlePassengerEntering` and `#handlePassengerLeaving`. The standard `PersonEntersVehicle` and `PersonLeavesVehicle` events come from the engine at the second of the completing call.

**When it runs.** The factory when the engine creates the vehicle's handler; `handleTransitStop` in each engine call at a stop (the engine side is external and not read here).

**Pinned by.** `CablecarTransitStopHandlerFactoryTest#busGetsTheDefaultHandlerAndCabinItsOwn`, `#everyCabinGetsItsOwnHandler`; `CablecarStopHandlerLogTest#installLogsTheHandlerCountsOncePerQSim`; `GridOperationTest#failsWithoutTheSbbEngineInTheQSim`, `#t8NoCablecarEventsWithoutTheModule`, `#secondIterationRepeatsTheFirst`; `ForeignRouteAtCablecarStopTest#aPersonWaitingAtACablecarStopForAnotherRouteStopsTheRun`.

**Limits.** Single-threaded only; no DSim ([Limitations](../limitations.md#why-the-extension-needs-its-own-stop-handler)).

---

## 12. The Raptor occupancy fix hook (matsim-libs#5236)

### In plain words
With "capacity learning" the router learns from past days which cabins were full. On MATSim 2026.0 a bug makes the router believe that late cabins are unavailable. A small helper repairs the learned data at the end of each iteration. It is a workaround and is deleted once MATSim fixes the bug.

### Under the hood
**What it does.** Runs the normalization that `OccupancyData.buildCache` skips.

**Where.** `ch/sbb/matsim/routing/pt/raptor/CablecarOccupancyNormalizer#notifyIterationEnds`, `#priority`; `routing/RaptorOccupancyFixModule#install`; installed from `CablecarModule#install` and, in a run without a cable car, from `Cablecar#install`.

**How it is computed.**
1. It is bound only if `swissRailRaptor.useCapacityConstraints` and `cablecar.raptorOccupancyFix` (default true) are both on.
2. At iteration end, inside `synchronized (occupancyData)`, for every line, route and stop in `occupancyData.lineData` it calls `stop.getSortedDepartures()`, which normalizes the latest waiting start. This is idempotent. It logs the number of route stops.
3. `priority() = Double.MAX_VALUE`: it runs before other iteration-end listeners that might query the router.

**Inputs and outputs.** Config as above; log line `normalized the occupancy data of {} route stops ...`. No file, no event.

**When it runs.** Iteration end, first among the listeners, before the next replanning builds the query cache.

**Pinned by.** `RaptorOccupancyFixModuleTest#bindsOnlyWithCapacityConstraintsAndTheSwitch`; `CapacityLearningTest#t13LeftBehindBoardsLaterAndRouterLearns`; `RaptorOccupancyCanaryTest#theDefectIsStillThereWithoutTheHook`.

**Limits.** It works only if nothing queries the router between iteration end and the next replanning. Capacity learning is not supported below sample size 1. Removal steps: [Limitations](../limitations.md#capacity-learning).

---

## 13. Events thrown by the station

### In plain words
The station writes two kinds of messages into the normal event file. One per service ("Ann started boarding at 07:00:01.2 and needs 1.4 s"), and one per cabin visit ("cabin 17 left with 8 aboard because the queue was empty").

### Under the hood
**What it does.** Defines the custom events and their file form.

**Where.** `events/CablecarPassengerServiceEvent`, `events/CablecarStopVisitClosedEvent`, `events/EventAttributes`, `events/CablecarEventsReaders`; thrown in `qsim/CablecarTransitStopHandler.Visit`.

**How it is computed.** Attributes written (all events also carry `time` and `type`):

| Event type | Kind | Attributes written |
|---|---|---|
| `cablecarPassengerService` | `SERVICE_STARTED` | `kind`, `person`, `vehicle`, `stop`, `process`, `virtualStart`, `virtualEnd`, `duration` |
| | `DURATION_ASSIGNED` | `kind`, `person`, `vehicle`, `stop`, `process`, `duration` (virtual times are NaN and not written) |
| | `WALKED_IN` | `kind`, `person`, `vehicle`, `stop`, `process` (= `BOARDING`), `outsideSince`, `virtualTime` |
| | `COMPANIONS_JOINED` | `kind`, `person` (agent), `vehicle`, `stop`, `process` (= `BOARDING`), `count`, `position` |
| | companion events (any kind except `COMPANIONS_JOINED`) | the attributes of the kind plus `companionOf` and, if known, `leg` |
| `cablecarStopVisitClosed` | – | `vehicle`, `stop`, `boarded`, `alighted`, `occupancy`, `stillWaiting`, `reason`, `companionsOnBoard` (only f < 1) |

Rules: `leg` is written when it is `>= 0`; `COMPANIONS_JOINED` carries it when the handler knows the leg. The event `time` is the whole second of the engine call. `count >= 1` and `0 <= position <= count` are checked; `withCompanionOf` on `COMPANIONS_JOINED` throws. `stop` is the facility id `cc_<route>_<station>`. Reading: `CablecarEventsReaders#createEventsReader` registers `convert` for both types on a `MatsimEventsReader`. A missing or unreadable attribute throws `IllegalArgumentException` naming event, time and attribute. A visit-closed event without `companionsOnBoard` is read back as a no-companion event.

**Inputs and outputs.** Output: the run's events file. The analysis (page 3) reads the live stream.

**When it runs.** `SERVICE_STARTED` when a service starts (inside `handle`); `WALKED_IN` just before it; `DURATION_ASSIGNED` and the closing event at close; `COMPANIONS_JOINED` in the call that first sees the agent.

**Pinned by.** `CablecarEventsTest` (`bothEventTypesSurviveAWriteAndReadCycle`, `aWalkInAndTheWalkInCloseReasonSurviveAWriteAndReadCycle`, `companionEventsSurviveAWriteAndReadCycle`, `aMissingOrUnreadableAttributeIsNamedInTheError`, `theEventClassesConvertAGenericEvent`); `CompanionsTest#aFullRunWritesNoCompanionAttributes`.

**Limits.** Standard MATSim boarding and alighting events can lag the exact virtual end by less than 1 s ([Model](../model.md#custom-events)).

---

## Data flow

```
 SBB engine (whole seconds)                        QSim scope (new in every iteration)
 --------------------------                        -----------------------------------
 TransitStopAgentTracker --waiting list--+         CablecarStationStates: one CablecarStationState per facility
                                         v                    ^  queue, first-seen, places, registered cabins
 handleTransitStop(now, leaving, entering)                    |
        |                                                     |
        v                                                     |
 CablecarTransitStopHandler --Visit (StopServicePort)--> CablecarStopService.handle(now)
   (one per cabin; opens a Visit      |  complete*, counts        | durationFor --> ServiceTimeRegistry
    per stop from its StopTemplate)   |                           |                  `-> KeyedRandomDurationSource
        |                             v                           |                      `-> DistributionServiceTimeModel
        |                  PassengerAccessEgress (engine          |
        |                  moves the real passengers)    chooseCabin / earliestStart / FillLimit
        v                                                         |
   EventsManager <-- SERVICE_STARTED, WALKED_IN, DURATION_ASSIGNED, COMPANIONS_JOINED,
                     PersonScoreEvent (cablecarOutsideWaiting), cablecarStopVisitClosed
```

## Discrepancies found

- Note: `docs/model.md` ("Custom events") says `DURATION_ASSIGNED` is sent only for a head that did not board the cabin — differs in a detail. The code also sends it for a head that went to another cabin which has not yet started it; only a head already in service elsewhere is skipped (`CablecarStopService#handle`, close block). The code comment there ("a head that went to another cabin has its draw visible there already") describes only the in-service case. No effect on times; an extra event is possible.
- Note: `docs/model.md` ("Services shorter than a second") says a boarding starts at the latest of the time the channel becomes free, the opening of the boarding window and the first-seen time — differs: the code also applies the waiting area eligibility (`eligibleFrom`) and the sharing rule, and the previous boarding start (which that page names in the next sentence). Waiting area and sharing rule are described on other pages of the user docs, so this is an omission, not a contradiction.
- No other difference between the code and `docs/model.md` or `docs/limitations.md` found for this area.

Not determinable from this repository: the exact meaning of the stop handler return value and the moment at which the SBB engine creates a handler per vehicle (engine code is external); the `nextDouble` of Commons RNG's SplitMix64 (a library detail, pinned only through the golden value of `KeyedRandomDurationSourceTest`).
