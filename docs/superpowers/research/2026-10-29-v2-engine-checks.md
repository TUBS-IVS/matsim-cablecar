# matsim-cablecar v2: engine checks on MATSim 2026.0

Date: 2026-10-29. Read-only analysis, nothing was run.

**Sources**

- `javap -c -p` (JDK 25.0.4) on `matsim-2026.0.jar`. This covers SwissRailRaptor (`ch.sbb.matsim.routing.pt.raptor`), the core pt mobsim, `TransitScheduleUtils` and `MinimalTransferTimesImpl`.
- `javap` on `sbb-extensions-2026.0.jar`: `SBBTransitQSimEngine`, `SBBTransitDriverAgent` and `SBBPassengerAccessEgress`.
- The contrib at `C:\Users\bienzeisler\Documents\GitHub\matsim-cablecar` (main at 585db9e), plus `docs/model.md` and `docs/limitations.md`.

The contrib has **no `routing` package**. v1 uses stock SwissRailRaptor (model.md, section "Departure time and SwissRailRaptor").

The bytecode was decoded into Java-like pseudo-code. The method and line numbers below are javap offsets.

---

## Short answers

| # | Question | Answer |
|---|---|---|
| A1 | How are transfers made, and how does MinimalTransferTimes (MTT) act? | Transfer time = `beeline / (walkSpeed / beelineDistanceFactor)`. It is floored at `additionalTransferTime`, which is a **floor, not an addition**. Then the MTT value **replaces** it for an explicit pair, which may be shorter or longer. In the default `Initial` mode there is an extra same-stop fallback (see A1.4). MTT pairs beyond the radius do become transfers. |
| A2 | Hook for access and egress | **Already built in:** `TransitScheduleUtils.setStopAccessTime/setStopEgressTime` (facility attributes `accessTime`/`egressTime`), applied by `DefaultRaptorStopFinder` in walk and intermodal mode. A `RaptorStopFinder` decorator **cannot** adjust `InitialStop`, because all its fields are package-private and it has no getters. A custom `RaptorIntermodalAccessEgress` only runs in intermodal mode and is not told the stop. **Transfers do not get the attributes**, so they need explicit MTT pairs. |
| A3 | Does the mobsim use the time in the leg? | **Yes.** `DefaultTeleportationEngine` uses `route.getTravelTime()` (falling back to `leg.getTravelTime()`). Walks *between two pt legs* are shortened by `transferWalkMargin` (5 s) when the plan is written. |
| A4 | Problems | The SBB engine never reads MTT or stop attributes, so there is no conflict there. The pitfalls are on the Raptor side: replace semantics; an asymmetric same-stop fallback in `Initial`; `Adaptive` behaves differently; MTT stops without routes cause an NPE; and an egress bypass via "transfer, then egress" that is hidden in the plan. |
| B | `allowBoarding`/`allowAlighting` | Yes: getters, setters and `Builder.allowBoarding/allowAlighting`, default true, read and written in the XML. Raptor checks boarding at access stops, alighting in `exploreRoute`, and both on transfers, **in `Initial` mode only**. The mobsim never checks them. |
| C | Virtual persons | **Feasible without touching the engine.** There is one handler per vehicle, and it may keep hidden occupancy. The engine checks capacity only for real agents and passes more candidates, not fewer. The contrib must change its own occupancy, queue, key, event and validator code (list in C.3). |
| D | Per-boarding cost per mode | Use **`RaptorInVehicleCostCalculator`** (public types, called once per ride and arrival stop, `Vehicle` passed in). `RaptorTransferCostCalculator` misses the first boarding and names a package-private type. `RaptorParametersForPerson` has no per-boarding constant. |

---

## A. Station access time (feature A1)

### A1. Transfers in `SwissRailRaptorData` (2026.0)

**Where they are built.** `swissRailRaptor.transferCalculation` chooses one of two code paths (`RaptorStaticConfig.RaptorTransferCalculation`):

- `Initial` (default, set in the `SwissRailRaptorConfigGroup` constructor): `SwissRailRaptorData.calculateRouteStopTransfers(...)` precomputes every transfer once in `create()`.
- `Adaptive`: `SwissRailRaptorData.calculateTransfers(RRouteStop)` builds them lazily per route stop from `SwissRailRaptorCore.handleTransfers` and caches them.

**Static config** (`RaptorUtils.createStaticConfig(Config)`, called by `SwissRailRaptorFactory`):

```
 28: transitRouter.getMaxBeelineWalkConnectionDistance() -> setBeelineWalkConnectionDistance   // default 100 m
119: teleportedModeSpeed / beelineDistanceFactor          -> setBeelineWalkSpeed               // first of transit_walk, non_network_walk, walk
146: beelineDistanceFactor                                -> setBeelineWalkDistanceFactor
170: transitRouter.getAdditionalTransferTime()            -> setMinimalTransferTime            // default 0
```

So `beelineWalkSpeed` already contains the factor. The walk time is `beeline × factor / walkSpeed`. The config comment says `additionalTransferTime` is "additional time when a line switch happens", but Raptor uses it as `minimalTransferTime`, a **floor**.

**Candidates.** `stopsQT` contains only facilities served by at least one route stop (built from `routeStopsPerStopFacility.keySet()`). For each served facility, the candidates are `stopsQT.getDisk(x, y, maxBeelineWalkConnectionDistance)`, which includes the facility itself at distance 0, **plus every MTT target of that facility**:

- In `Initial`, MTT pairs are added with `if (!list.contains(to)) list.add(to)`.
- In `Adaptive`, they are added with `nearby.addAll(staticTransferTimes.get(fromId).keySet())`, and duplicates are possible.

So **MTT pairs beyond the radius do become transfers.**

**Time per pair, `Initial`** (`calculateRouteStopTransfers`):

```
413: CoordUtils.calcEuclideanDistance(fromCoord, toStop.getCoord())  -> dstore 27        // beeline
427: dload 27; dload 8 (beelineWalkSpeed); ddiv                      -> dstore 29        // t = beeline / speed
434: if (t < minimalTransferTime) t = minimalTransferTime                                // floor
464: t = schedule.getMinimalTransferTimes().get(fromId, toId, t)                         // MTT, see A1.4
561: if (isUsefulTransfer(...) && isTransferAllowed(fromRS, toRS))
571:    new RTransfer(fromRS, toRS, t, beeline * beelineWalkDistanceFactor)              // ctor: (int) Math.ceil(t), (int) Math.ceil(dist)
```

**Time per pair, `Adaptive`** (`calculateTransfers`): it computes the same `t` and floor. Then:

```
283: if (staticTransferTimes.get(fromId) != null) t = thatMap.getOrDefault(toStop, t)    // explicit pairs only
310: if (isUsefulTransfer(...)) add new RTransfer(...)                                   // NO isTransferAllowed here
```

**Filters** (`isUsefulTransfer`). A pair is dropped in any of these cases:

- same route stop;
- the from-stop is the first stop of its route;
- the to-stop is the last stop of its route;
- `hasNoPossibleDeparture`;
- `toStopIsPartOfRouteButNotSame`;
- `cannotReachAdditionalStops`;
- with the default `OneToOneRouting` optimization (never changed by `createStaticConfig`): `couldHaveTransferredOneStopEarlierInOppositeDirection`. This drops the pair if the previous stop of the from-route and the next stop of the to-route are the same facility or closer than the radius.

MTT pairs pass through the same filters.

**Use in the search** (`SwissRailRaptorCore.handleTransfers`):

- `arrival = arrivalTime + transfer.transferTime`;
- `travelCost += transferTime × −β_walk`;
- transfer cost from `RaptorTransferCostCalculator`, or 0 if the arrival came straight from an access stop (see D).

#### A1.4 MinimalTransferTimes in detail (`MinimalTransferTimesImpl.get(from, to, default)`, decoded)

```java
Map<Id,Double> m = mtt.get(from);
if (m == null)  return inner(to, dflt);                          // from has no entries at all
Double v = m.get(to);
if (v == null)  return Math.max(inner(to, dflt), inner(from, dflt));
return v;                                                        // explicit pair: REPLACES the computed time
// inner(x, dflt) = mtt.get(x) != null ? mtt.get(x).getOrDefault(x, dflt) : dflt   (same-stop entry x->x)
```

- **Explicit pair (A→B):** in both modes the value replaces the walk time and the floor. There is no maximum, so it can be shorter than the walk.
- **Same-stop entry (X→X):**
  - It sets the time of transfers between different route stops at the *same* facility X (X lies in its own disk).
  - In `Initial` only, it is also a fallback for other pairs:
    - *Into X* from a stop with no MTT entries, `MTT(X,X)` **replaces** the walk time.
    - *Out of X* to B without an explicit pair, the result is `max(MTT(B,B) or walk, MTT(X,X))`.
  - This is asymmetric. `Adaptive` ignores the fallback, because it only uses explicit pairs.
- **Beyond the radius:** yes, explicit pairs are added as candidates (see above).

### A2. Access and egress walks

**Interfaces and types**

```java
// RaptorStopFinder
List<InitialStop> findStops(Facility fromFacility, Facility toFacility, Person person, double departureTime,
                            Attributes routingAttributes, RaptorParameters parameters, SwissRailRaptorData data,
                            RaptorStopFinder.Direction type);                 // Direction = ACCESS | EGRESS

// InitialStop (public class) - ALL fields package-private final, no getters, only toString():
//   TransitStopFacility stop; double accessCost; double accessTime; double distance; String mode;
//   List<? extends PlanElement> planElements
public InitialStop(TransitStopFacility stop, double accessCost, double accessTime, double distance, String mode)        // planElements = null
public InitialStop(TransitStopFacility stop, double accessCost, double accessTime, List<? extends PlanElement> planElements) // distance = NaN, mode = null

// RaptorIntermodalAccessEgress
RaptorIntermodalAccessEgress.RIntermodalAccessEgress calcIntermodalAccessEgress(
        List<? extends PlanElement> legs, RaptorParameters params, Person person, RaptorStopFinder.Direction direction);
// RIntermodalAccessEgress(List<? extends PlanElement> routeParts, double disutility, double travelTime, Direction direction) - public final fields
```

**`DefaultRaptorStopFinder`** (`@Inject DefaultRaptorStopFinder(Config, RaptorIntermodalAccessEgress, Map<String, Provider<RoutingModule>>)`)

*Walk-only mode* (`useIntermodalAccessEgress=false`). It calls `findNearbyStops`: a disk of `searchRadius`; if that holds fewer than two stops, a disk of (distance to the nearest stop + `extensionRadius`). Then, per stop (`lambda$findAccessStops$0`; egress is the same with `getStopEgressTime`):

```
 18: TransitScheduleUtils.getStopAccessTime(stop)                               -> dstore 7   // attribute "accessTime", Double, default 0
 25: Math.ceil(beeline / params.getBeelineWalkSpeed()) + stopAccessTime         -> accessTime
 40: accessTime * -params.getMarginalUtilityOfTravelTime_utl_s("walk")          -> accessCost
 53: new InitialStop(stop, accessCost, accessTime, beeline * beelineWalkDistanceFactor, "walk")
```

*Intermodal mode* (`addInitialStopsForParamSet`). The access or egress mode is routed by its routing module. If the stop has a positive `accessTime` or `egressTime` (or a changed link facility), it adds **an extra `walk` leg**: generic route from the facility link to the stop link, `travelTime = stopAccessTime` (ACCESS, appended) or `stopEgressTime` (EGRESS, prepended), distance 0. All legs then go through `intermodalAE.calcIntermodalAccessEgress(legs, …)`. The default sums leg travel times, and its cost is `−β_mode × tt`. The result is `new InitialStop(stop, disutility, travelTime, routeParts)`.

**From `InitialStop` to a leg** (`SwissRailRaptorCore` and `RaptorUtils`)

1. `calcLeastCostRoute` keeps the cheapest `InitialStop` per facility (`LinkedHashMap`, compared on `accessCost`).
   - **Access:** `int t0 = (int)(depTime + accessTime)` (offset 423). It skips the last stop of a route for non-intermodal stops and skips route stops with `!isAllowBoarding()`. It takes the next departure at or after `t0`. It creates the initial `PathElement(arrivalTime = t0, arrivalTravelCost = accessCost, transferCost = 0, distance = InitialStop.distance, initialStop)`.
   - **Egress:** during the search `egressCostsPerRouteStop[i] = accessCost`. Then `findLeastCostArrival` computes `arrivalTime = (int)(pe.arrivalTime + egress.accessTime)` and `cost += egress.accessCost`.
2. `createRaptorRoute`:
   - If the element has `initialStop.planElements != null`, it calls `addPlanElements(time, travelTime, planElements)`.
   - Otherwise it calls `addNonPt(fromStop, toStop, time, travelTime = pe.arrivalTime − previousTime, pe.distance, "walk")`.
   - Special case: a transfer that is second-to-last and followed by a non-intermodal egress is **skipped and merged** into the egress walk. That walk then starts at the alighting stop and its time includes the transfer.
3. `RaptorUtils.convertRouteToLegs(route, transferWalkMargin)`. For a non-pt part it creates `Leg("walk")` with `depTime`, `travelTime = arrival − dep`, and `GenericRoute(fromLink, toLink)` with the same travel time and `distance`. Walks between two pt legs get `max(0, tt − transferWalkMargin)` (see A3).

**Cleanest supported extension point: the per-facility attributes (no code, no binding).**

```java
TransitScheduleUtils.setStopAccessTime(ccFacility, accessSeconds);   // street -> platform, used for ACCESS walks
TransitScheduleUtils.setStopEgressTime(ccFacility, egressSeconds);   // platform -> street, used for EGRESS walks
// or TransitScheduleUtils.setSymmetricStopAccessEgressTime(ccFacility, s)
```

- They work in walk-only and intermodal mode.
- They end up in the leg travel time and in the cost (valued as walk).
- `TransitScheduleWriterV2` writes them as facility attributes, so they show up in the output schedule.
- Only `DefaultRaptorStopFinder` reads them (checked by grep over both jars). **`SwissRailRaptorData` does not**, so transfers ignore them.

Why the two named candidates are worse:

- **`RaptorStopFinder` decorator.** Binding works: `bind(RaptorStopFinder.class).to(CablecarStopFinder.class)` in an overriding module, with the constructor `@Inject CablecarStopFinder(DefaultRaptorStopFinder d)`. But outside package `ch.sbb.matsim.routing.pt.raptor` the decorator **cannot read `stop`, `accessTime` or `accessCost`** of the delegate's results, so it can neither adjust nor filter them. Adding its own entries does not help either: the core keeps the *cheapest* entry per stop, which would be the delegate's entry without the station time.
  - The only ways round this are reflection, or a helper class in that package (a split package). That works on the classpath, because the 2026.0 jar is neither sealed nor a JPMS module, but it is not recommended.
- **Custom `RaptorIntermodalAccessEgress`.** Bind with `bind(RaptorIntermodalAccessEgress.class).to(X.class)`, delegating to `new DefaultRaptorIntermodalAccessEgress()`. It is only called when `useIntermodalAccessEgress=true`, and it **is not told the stop**; it would have to guess it from the last leg's end link. Not suitable.

**Gap: transfers.** The attributes cover the access walk from an activity and the egress walk to an activity. For transfers to and from other transit stops, use **explicit MTT pairs** that include the station time:

```java
double walk = Math.max(beeline / beelineWalkSpeed, config.transitRouter().getAdditionalTransferTime()); // replicate Raptor
mtt.set(otherStop.getId(), ccStop.getId(), walk + ccAccessSeconds);   // into the station
mtt.set(ccStop.getId(), otherStop.getId(), walk + ccEgressSeconds);   // out of the station
```

- `beelineWalkSpeed` uses the same mode lookup as `RaptorUtils` (above).
- Pairs: every route-served facility within `maxBeelineWalkConnectionDistance` of a cable car facility. Further pairs only on purpose, since they create new transfers.
- If both ends are stations, add both station times.
- Cable car to cable car at the same station is a design choice, because the facilities are distinct but share coordinates.

The explicit pairs also close a **hidden egress bypass**. Raptor can do "alight at C, transfer C→B, egress from B". `createRaptorRoute` merges that transfer into one walk from C, so the plan *looks* like a normal egress from C but lacks C's `egressTime`; only the transfer penalty guards it. The access side has no such path in walk-only mode, because transfers right after access are only handled for intermodal stops that have no departure (`calcLeastCostRoute`, flag set at offset 804).

### A3. Mobsim

- `SBBTransitQSimEngine.handleDeparture` takes only `transit.transitModes` (pt passengers) and the deterministic driver modes. `walk` legs go to the QSim `DefaultTeleportationEngine`.
- `DefaultTeleportationEngine.handleDeparture`:

  ```
  51: tt = agent.getExpectedTravelTime().seconds()      // throws if undefined
  62: if (withTravelTimeCheck) tt = travelTimeCheck(...) // qsim.usingTravelTimeCheckInTeleportation, default false; returns max(tt, beeline/speed)
  135: arrival = now + tt
  ```

- `BasicPlanAgentImpl.getExpectedTravelTime()` calls `TimeInterpretation.decideOnLegTravelTime(leg)`, which returns `leg.getRoute() == null ? leg.getTravelTime() : route.getTravelTime().or(leg.getTravelTime())`. Raptor sets both.
- **Result: a station time in the leg is teleported 1:1.** Access and egress walks keep their full time. Transfer walks were already shortened by `swissRailRaptor.transferWalkMargin` (default 5 s) in `convertRouteToLegs`:

  ```
  322: if (lastWalkLegAfterPt != null) { tt = Math.max(0, tt - transferWalkMargin); leg.setTravelTime(tt); route.setTravelTime(tt); }  // applied when the next pt leg is converted
  ```

- `qsim.delayInstantTeleportationArrivals` defaults to true, so a 0-s walk arrives at the next sim step (+1 s).
- Queue entry (`AgentWaitingForPtEvent`) happens after the walk, so the station time is spent before joining the queue and after alighting. That is the intended order.

### A4. Problems

1. **Replace, not max.** An explicit MTT pair overrides the walk time and the floor. The builder must compute `walk + station time` itself.
2. **Same-stop fallback (`Initial`).** A same-stop entry `MTT(C,C)` silently becomes the transfer time *into* C from every stop without MTT entries. It replaces the walk time and can shorten long walks. Out of C it acts as a maximum. **Do not write same-stop entries on cable car facilities**; use explicit pairs only.
3. **`Initial` and `Adaptive` differ:**
   - fallback only in `Initial`;
   - `isTransferAllowed` only in `Initial` (see B);
   - duplicate candidates possible in `Adaptive`.

   Recommendation: require `transferCalculation=Initial` in the validator.
4. **NPE risk.** Both modes dereference `routeStopsPerStopFacility.get(stop)` without a null check (`arraylength` on the `int[]`). An MTT entry whose stop has no route stop, or an id missing from the schedule, crashes data preparation. Only write pairs between served facilities.
5. **SBB engine.** There is no interaction. `SBBTransitQSimEngine`, `SBBPassengerAccessEgress` and `SBBTransitDriverAgent` never read MTT or stop attributes. In the sbb jar only the skim classes mention `accessTime`. The only mobsim effects are the 5-s margin on transfer walks and the +1 s for 0-s walks.
6. **Transfer within the same stop.**
   - Raptor creates it (the facility is in its own disk, distance 0) with time `max(0, additionalTransferTime)`, which is **0 by default**, or `MTT(X,X)`.
   - In the plan it is a 0-m `walk` X→X. In the mobsim it arrives 1 s later.
   - Cable car facilities are served by one route each, so same-facility transfers cannot happen there.
   - Opposite-direction transfers at one station are between two facilities with identical coordinates. `couldHaveTransferredOneStopEarlierInOppositeDirection` drops them at intermediate stations and at the terminus (turnaround).
7. **Egress bypass** via "transfer, then egress" (A2). Close it with the explicit MTT pairs.
8. **`additionalTransferTime` cannot add the station time globally.** It is a floor on all transfers.

---

## B. Boarding and alighting flags (K3)

**API in 2026.0**

- `TransitRouteStop`: `isAllowBoarding()`, `setAllowBoarding(boolean)`, `isAllowAlighting()`, `setAllowAlighting(boolean)`. It also has `awaitDepartureTime` and `minimumStopDuration`.
- `TransitRouteStop.Builder<B>`: `stop`, `departureOffset(double)`, `arrivalOffset(double)`, `awaitDepartureTime(boolean)`, **`allowBoarding(boolean)`**, **`allowAlighting(boolean)`**, `minimumStopDuration(double)`, `build()`.
- `TransitRouteStopImpl.Builder()` defaults both flags to **true**. The builder comes from `TransitScheduleFactory.createTransitRouteStopBuilder(TransitStopFacility)`, which the v1 supply builder already uses (`CablecarSupplyBuilder` line 202). v2 only needs to add `.allowBoarding(..)` and `.allowAlighting(..)`.
- XML: `TransitScheduleReaderV2` reads, and `TransitScheduleWriterV2.writeRouteProfile` writes, the attributes `allowBoarding` and `allowAlighting` (`Constants`).

**Where Raptor reads them** (only `SwissRailRaptorCore` and `SwissRailRaptorData` call them; checked by grep):

| Place | Check |
|---|---|
| `SwissRailRaptorCore.calcLeastCostRoute` (offset 503), `calcRoutes` (233), `calcLeastCostTree` (138) | `isAllowBoarding()` for **access** route stops; skipped if false |
| `SwissRailRaptorCore.exploreRoute` (offset 251) | `isAllowAlighting()`: no arrival is recorded at that route stop, so no egress and no transfer from it |
| `SwissRailRaptorData.isTransferAllowed` | `from.isAllowAlighting() && to.isAllowBoarding()`, used **only** in `calculateRouteStopTransfers` (`Initial`) |

- **Gap:** in `Adaptive` mode `calculateTransfers` skips `isTransferAllowed`. `exploreRoutes` boards at every route stop reached by a transfer without checking `isAllowBoarding`, so **boarding prohibitions are ignored after transfers**. Alighting is still enforced.
- **Mobsim:** no core or SBB mobsim class reads the flags (`TransitAgentImpl`, `SBBPassengerAccessEgress`). The cable car stop handler is what enforces boarding: no window means nobody boards.

---

## C. Samples (feature A2): virtual persons

### C.1 How capacity is checked today

Engine (`SBBPassengerAccessEgress.handlePassengersWithPhysicalLimits`, called on every handler call):

```
 32: free = vehicle.getPassengerCapacity() - vehicle.getPassengers().size() + leaving.size()   // about-to-alight seats count as free
 58: entering = findPassengersEntering(route, line, vehicle, stop, remainingStops, free, now)
     //   FIFO over tracker.getAgentsAtStop().get(stop), filter agent.getEnterTransitRoute(line, route, stopsToCome, vehicle),
     //   stop when free == 0
 83: vehicle.getStopHandler().handleTransitStop(stop, now, leaving, entering, relocating, this, vehicle)
```

- `handlePassengerEntering(agent, vehicle, stopId, t)`:
  - calls `vehicle.addPassenger(agent)`;
  - on success: `tracker.removeAgentFromStop`, `unregisterAdditionalAgentOnLink`, `PersonEntersVehicleEvent`.
  - It does **not** require the agent to be in `entering`: any agent waiting at the stop can be boarded.
- `QVehicleImpl.addPassenger`: `passengers.size() < passengerCapacity ? passengers.add(p) : false`, where `passengerCapacity = seats + standingRoom` (4 if there is no capacity object). It counts real `PassengerAgent`s only.
- `SBBTransitDriverAgent.handleTransitStop`: if the handler returns ≤ 0 before the scheduled departure, it returns 1.0 (the cabin is held). Otherwise it returns the handler value. The engine has no other occupancy logic.
- `PTPassengerAgent.getWeight()` exists but `TransitAgentImpl` returns 1.0, and nothing in core or SBB calls it. There is **no built-in passenger-weight mechanism** to reuse.

Contrib:

- `CablecarStopService.hasFreeSeat()` is `capacity − occupancy() > 0` (line 239).
- `occupancy()` is `port.onBoard() + (boarding in service ? 1 : 0)` (line 244).
- `port.onBoard()` is `vehicle.getPassengers().size()` (`CablecarTransitStopHandler.Visit`).
- The engine's truncated `entering` list is only a source of candidates.

### C.2 Hidden occupancy

**Yes.** `SBBTransitQSimEngine.createAndScheduleDriver` creates `new TransitQVehicle(vehicle)` and calls `setStopHandler(stopHandlerFactory.createTransitStopHandler(vehicle))`. So there is one `CablecarTransitStopHandler` per vehicle, and the cable car supply has one vehicle per departure. It lives for the whole run and already keeps state across visits (`nextStop`, `visit`).

The engine never asks the handler for occupancy. A per-vehicle list of virtual riders (with exit facility) can live in the handler, and a per-facility virtual queue can live in `CablecarStationState`.

Because virtual riders are invisible to the engine:

- the engine's `free` is ≥ the true free capacity, so the candidate list gets longer, which is harmless;
- `addPassenger` never refuses, as long as the contrib keeps real + virtual ≤ capacity. **The engine cannot detect a violation, so assert it in the handler.**

### C.3 What would break or must change (contrib side; the engine stays unchanged)

1. **Occupancy.** `occupancy()`, `hasFreeSeat()`, the `FULL` test in `reason()` (`port.onBoard() == capacity`), and `VisitSummary.occupancy` must add virtual riders on board and virtual boardings in service.
2. **Queue head.** `queueHead(candidates)` uses the engine's real-only, truncated list. It needs a station-level merged FIFO of real refs and virtual persons. Read the full tracker list on every call (`port.waitingList()`, which today only happens at sharing-rule stops). Real heads are boarded via `handlePassengerEntering` as now.
3. **Identity.** `CablecarStationState.firstSeen` and `inService`, `PassengerRef(personId, legIndex)` and `ServiceKey(person, leg, station, process)` are keyed by person. They need a virtual index k so each virtual person gets its own keyed draw.
4. **Alighting.** `leaving` contains real riders only. Virtual riders need their exit facility, stored at queue entry from the real agent's `getDesiredDestinationStopId()` (`TransitAgentImpl`: the current leg's `TransitPassengerRoute.getEgressStopId()`). They join the alighting queue at that facility. All must be gone at the terminus (alighting budget).
5. **Sharing rule.** Queue pressure (`waitingSeenBy`) and `stillWaiting` (`port.waitingAtStop()` = tracker list size) must count virtual persons waiting.
6. **Events and analysis.** Virtual persons produce no standard events. `CablecarPassengerServiceEvent` has a `person` field, so it needs a virtual marker or id. `CablecarEventsAnalysis` opens episodes at `AgentWaitingForPtEvent` and must weight or represent virtual persons.
7. **Validator and config.** `SAMPLE_SIZE` must accept f < 1. A sample-size parameter is needed, plus a rounding rule when 1/f − 1 is not an integer (for example floor plus a keyed Bernoulli draw).
8. **Capacity learning.** `OccupancyTracker` sees real riders only, so it stays off; it already is (see limitations).

Nothing in the SBB engine needs to change.

### C.4 Queue entry times of real agents today

- **Mobsim:** `CablecarStationState.firstSeen` (`Map<Id<Person>, Double>`).
  - `observe(candidates, now)` runs on every handler call (`CablecarStopService.handle`, line 108) over the engine's **truncated** candidate list.
  - At stops with a sharing rule, `observeWaitingList(port.waitingList(), now)` also runs (line 110). That is the full tracker list minus persons in service or on board.
  - Both use `putIfAbsent`, so the stored value is the earliest call second. The entry is removed by `release()` once boarding completes.
  - So it is "first seen by a cabin handler call". It is at most 1 s late only while some cabin of that facility is calling every second and the person is within the visible part of the list. It feeds `earliestStart` and the sharing rule.
- **Analysis:** `CablecarEventsAnalysis.handleEvent(AgentWaitingForPtEvent)` uses the exact event time.
- **Exact source:** `TransitStopAgentTracker.addAgentToStop(now, agent, stopId)`. It appends to a `CopyOnWriteArrayList` per facility (the times are not stored) and fires `AgentWaitingForPtEvent(now, personId, stopId, agent.getDesiredDestinationStopId())`.
- If v2 needs exact arrival times in the mobsim, the robust hook is to override `@Provides @Singleton TransitStopAgentTracker transitStopAgentTracker(Netsim)` from core `TransitEngineModule` in `CablecarQSimModule`. That is possible because it is an overriding QSim module. The class and `addAgentToStop` are public and not final, and the constructor is `(EventsManager, TransitSchedule)`. Reacting to the event in an event handler is unsafe as mobsim input, because event handling may be asynchronous.

---

## D. Routing cost hook (per-boarding surcharge for one mode)

| Hook | Signature | Bound in `SwissRailRaptorModule` | Verdict |
|---|---|---|---|
| `RaptorInVehicleCostCalculator` | `double getInVehicleCost(double inVehicleTime, double marginalUtilityOfTravelTime_utl_s, Person person, Vehicle vehicle, RaptorParameters parameters, RaptorInVehicleCostCalculator.RouteSegmentIterator iterator)`; iterator: `hasNext()`, `next()`, `getInVehicleTime()`, `getPassengerCount()`, `getTimeOfDay()` | `bind(RaptorInVehicleCostCalculator.class).to(DefaultRaptorInVehicleCostCalculator.class)`, always (the capacity-dependent one is never bound automatically) | **Use this one** |
| `RaptorTransferCostCalculator` | `double calcTransferCost(SwissRailRaptorCore.PathElement currentPE, Supplier<Transfer> transfer, RaptorStaticConfig staticConfig, RaptorParameters raptorParams, int totalTravelTime, int transferCount, double existingTransferCosts, double currentTime)` | `DefaultRaptorTransferCostCalculator`, or `ModeSpecificTransferCostCalculator` plus `PenaltySupplier` if the `modeToModeTransferPenalty` parameter sets are not empty | Not suitable |
| `RaptorParametersForPerson` | `RaptorParameters getRaptorParameters(Person person)` | `DefaultRaptorParametersForPerson` (scoringParameters=Default) or `IndividualRaptorParametersForPerson` (Individual) | Not suitable |

**Why `RaptorInVehicleCostCalculator`.** `SwissRailRaptorCore.exploreRoute` calls it for every stop after boarding:

```
287: inVehicleTime = arrivalTime - boardingTime
311: inVehicleCostCalculator.getInVehicleCost(inVehicleTime, beta_travel(mode), person, data.departureVehicles[dep], params, segIt)
318: arrivalTravelCost = costAtBoarding + inVehicleCost
```

- The returned value is the **whole ride cost from boarding**, so a constant added there is counted **exactly once per boarding**. Re-boarding an earlier departure counts as a new boarding.
- `vehicle` is `transitVehicles.get(departure.getVehicleId())` (it can be null). It is the only handle on the mode, because no mode string is passed. Identify the cable car with `CablecarServiceIndex.isCablecarVehicle(vehicle.getId())`, or with the vehicle type network mode `cablecar`.
- Raptor costs are positive disutilities, so the surcharge is `+fare × marginalUtilityOfMoney`. Take `config.scoring().getMarginalUtilityOfMoney()`, or `ScoringParametersForPerson.getScoringParameters(person).marginalUtilityOfMoney`. `person` can be null.
- The factory is a singleton shared by all routing threads, so the implementation must be stateless.
- With capacity constraints on, `OccupancyTracker` also calls this hook.

```java
public final class CablecarFareInVehicleCostCalculator implements RaptorInVehicleCostCalculator {
    private final RaptorInVehicleCostCalculator delegate = new DefaultRaptorInVehicleCostCalculator(); // public no-arg ctor
    private final CablecarServiceIndex index;
    private final double fareUtils;                       // fare [USD] x marginalUtilityOfMoney
    @Inject CablecarFareInVehicleCostCalculator(CablecarServiceIndex index, Config config /*, fare from cablecar group */) { ... }
    @Override public double getInVehicleCost(double inVehicleTime, double marginalUtilityOfTravelTime_utl_s, Person person,
            Vehicle vehicle, RaptorParameters parameters, RouteSegmentIterator iterator) {
        double c = delegate.getInVehicleCost(inVehicleTime, marginalUtilityOfTravelTime_utl_s, person, vehicle, parameters, iterator);
        return vehicle != null && index.isCablecarVehicle(vehicle.getId()) ? c + fareUtils : c;
    }
}
// CablecarModule is already installed with controler.addOverridingModule(..), so inside install():
//   bind(RaptorInVehicleCostCalculator.class).to(CablecarFareInVehicleCostCalculator.class);
```

**Why not `RaptorTransferCostCalculator`:**

- It is **not called for the first boarding**. Both `handleTransfers` and `exploreRoute` skip it while `pe.firstDepartureTime == TIME_UNDEFINED`, so a trip whose first pt leg is the cable car gets no surcharge.
- `SwissRailRaptorCore$PathElement` is **package-private**, so an implementation cannot name the parameter type outside `ch.sbb.matsim.routing.pt.raptor`.
- The contract is "return the delta to the new total". `Default` returns `single(tt) × n − existing`, so it recomputes the total and would drop any earlier surcharge.
- It is called twice per transfer: in `handleTransfers`, and again in `exploreRoute` with a `CachingTransferProvider` not reset to that path element. This is read from the bytecode and not run. `ModeSpecificTransferCostCalculator` returns an absolute penalty and so appears to count it twice per transfer.
- The config-only route (`modeToModeTransferPenalty`, for example `pt→cablecar`) therefore misses first boardings and is fragile.

**Why not `RaptorParametersForPerson`.** `RaptorParameters` has no per-boarding or money term:

- search and extension radius, direct-walk factor, beeline walk speed;
- marginal utility of travel time **per mode**, waiting, transfer penalties (fixed, per hour, min, max);
- `useTransportModeUtilities`, `maxTransfers`, `exactDeparturesOnly`.

It can only express a *time-proportional* cable car penalty (a mode-specific travel-time utility with `useTransportModeUtilities=true`).

**Scoring note.** The router cost is not the score. To keep plans and scores consistent, throw a `PersonMoneyEvent(−fare)` when a cable car boarding completes. The stop handler has the events manager and person id at `completeBoarding`; alternatively use a handler on `PersonEntersVehicleEvent`.
