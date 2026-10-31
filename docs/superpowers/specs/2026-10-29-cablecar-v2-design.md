# MATSim Cablecar v2: Design

- **Date:** 2026-10-29
- **Status:** approved (2026-10-29), with the owner's answers to the builder check (§4, items 12–15)
- **Repository:** TUBS-IVS/matsim-cablecar
- **Builds on:**
  - [v1 design](2026-10-28-cablecar-v1-design.md);
  - [KPI writers design](2026-10-29-cablecar-kpi-writers-design.md) (PR #2, open at the time of writing);
  - the two code reviews of v1 (2026-10-29), whose findings are listed as K1–K12 in §5.

Decisions marked **(decided)** were made by the owner. Decisions marked **(designer's call)** are the designer's and stay open for review. Everything else follows from those or from MATSim's conventions.

---

## 1. Intent

v1 runs a cable car line through the Sioux Falls scenario and grades its stations with Flesser's level of service. The KPI writers report rides, waits and operation over the iterations. v2 makes the model realistic enough for planning studies and easier to use:

- **Access time.** People need time from the street to the platform and back (A1).
- **Samples.** Runs with a population sample below 100 % work. The Braunschweig scenarios need this later (A2).
- **Prices.**
  - Pt costs a fare like the real Sioux Falls bus fare.
  - Cars cost what they cost in MATSim's VSP scenarios, carried over to the USA.
  - The mode constants are recalibrated afterwards (B5).
- **Technology presets.** One attribute selects MDG, BDG, TDG or TDG-TRI, so different configurations can be set quickly (B6).
- **Capacity learning on MATSim 2026.0,** through a local fix of matsim-org/matsim-libs#5236 (B7).
- **Dashboard.** A SimWrapper dashboard shows a run at a glance (B8).
- **Waiting area limit.** The area has an upper limit, and an outside queue keeps the order (C11).
- **Costs and energy.** Operating costs and energy for the cable car and for the buses, from researched values (C13).
- **Review fixes.** The twelve findings of the v1 code reviews (K1–K12), plus one that the engine check for v2 found (K13).

**Why now:**
- v1 is merged.
- The owner wants the next Sioux Falls runs to have queues: 6-seat cabins and a configuration tuned so that people wait (note of 2026-10-29 from the KPI session).
- Cost comparisons with the bus need prices and costs.
- Braunschweig needs samples.

## 2. Goals, non-goals, anti-goals

### 2.1 Goals

1. K1–K12 fixed, each with a test (§5) **(decided)**. K13 is added by the same rule **(designer's call)**.
2. Station access and egress time in router and mobsim alike (§6) **(decided: important)**.
3. Technology presets and Sioux Falls variants (§7) **(decided)**.
4. Capacity learning works on 2026.0, switchable, and is removable once MATSim has the fix (§8) **(decided)**.
5. Prices and recalibration (§9) **(decided)**:
   - pt fare: one tariff for all pt, realistic for Sioux Falls, configurable, with the cable car part of it;
   - car costs as in the VSP scenarios;
   - the constants recalibrated to the mode share targets.
6. A waiting area limit with an outside queue (§10) **(decided)**.
7. Samples below 100 % (§11) **(decided: in this contrib only)**.
8. Operating costs and energy of the cable car and the buses (§12) **(decided: researched values)**.
9. A SimWrapper dashboard (§13). The owner's words: "richtig nice und fancy" **(decided)**.

### 2.2 Non-goals

- **eqasim.** The eqasim integration is later work **(decided)**. A2 makes samples work in this contrib so that eqasim can follow.
- **Groups who travel together (C10)** are left out **(decided)**. The sharing rule of v1 stays as it is.
- **Not selected by the owner:**
  - a with/without comparison tool (A3);
  - headways by time of day (B4);
  - the other ideas of the feature list: C9, C12, C14, C15.
- **New mode share targets.** The recalibration reuses the targets of the calibrated scenario (§9.3) **(designer's call)**.

### 2.3 Anti-goals

- **Silent changes to v1 results.** Every new feature is off or neutral by default:
  - access time 0;
  - sample size 1;
  - no fare;
  - no area limit;
  - no technology.

  The fixes of §5 are the only intended changes to v1 outputs, and each one is documented.
- **Copies of MATSim or SBB classes, reflection.** These stay forbidden. The one exception is the hook class of §8 in SBB's package **(decided)**.
- **Heavy dependencies in the contrib.** SimWrapper lives in its own module (§13.1).
- **Unsourced numbers.** Every default for prices, costs and energy names its source and is marked as an assumption (§9, §12, appendices).
- **Prices with the old constants.** The Sioux Falls example never runs with prices but without the recalibrated constants.
- **Touching ptopt.** The sibling repository matsim-siouxfalls-ptopt stays read-only.

## 3. Constraints

- **Stack, as in the v1 design §3:**
  - MATSim 2026.0 and JDK 25;
  - the SBB deterministic engine with the contrib's stop handler;
  - SwissRailRaptor;
  - one QSim thread and a 1 s time step.
- **Start condition.** v2 starts after PR #2 (KPI writers) is merged into `main`. Costs (§12) and the dashboard (§13) read its outputs.
- **Build.** `./mvnw -o verify` stays green offline. The dashboard module needs `org.matsim.contrib:simwrapper:2026.0`, which is downloaded once; the machine has only 2026.0-2026w12.
- **No upstream work.** The repository stays private, and there is no matsim-libs pull request; the owner decided this for #5236 on 2026-10-28.
- **Money.** The money unit of the Sioux Falls scenario is the US dollar: `marginalUtilityOfMoney` = 0.062 per USD.
- **Compute.** Sioux Falls at 100 % takes 23–25 s per iteration. One 500-iteration calibration run is about 3.5 h, and the SF26-D13 calibration needed eight of them. The plan starts the recalibration early and runs it in the background (§17).

## 4. Owner decisions (2026-10-29)

1. All twelve review findings (K1–K12) are fixed in v2.
2. The station access time (A1) is important, and the router and the simulation must use the same time.
3. **Prices (B5):**
   - one tariff for all pt, realistic for Sioux Falls and configurable;
   - the cable car is part of the tariff by default, and a surcharge can be configured;
   - cars are priced realistically, following MATSim Berlin and the other VSP scenarios;
   - then the mode constants are calibrated to the mode share targets.
4. **Raptor #5236 (B7):** one small hook class in SBB's package. It is switched on with capacity learning and deleted once MATSim contains the fix. It breaks the v1 anti-goal "no classes in foreign packages" on purpose.
5. **Samples (A2):** in matsim-cablecar only; eqasim later.
6. **Groups (C10):** left out. "Statistically" was the owner's own idea too, but not now.
7. **Waiting area (C11):** an outside overflow queue in the same order, with a walk-in time and an optional penalty for waiting outside.
8. **Costs and energy (C13):** researched before the design; one model for bus and cable car.
9. **Presets (B6):** different configurations can be set.
10. **Dashboard (B8):** SimWrapper, made "richtig nice und fancy".
11. **One plan** for all of it.

The owner answered the three open questions of the builder check on the same day:

12. **Queues are not a goal.** The owner's words: "Müssen auch keine Schlangen entstehen, aber irgendwie realistisch". The 6-seat variant runs a realistic operation, and the module lets the user set how the line runs (§7.1, §7.4).
13. **German cost tables.** Downloading the public PDFs to read them is allowed (§12.6).
14. **Price level.** A US price level for the cable car is added next to the European one (§12.1).
15. **The design is approved** with these answers, and the plan follows.

## 5. Phase 0: review fixes

The two reviews of v1 found nothing critical. The findings below were checked against the code, the 2026.0 jar and, for K1, by recomputation. K13 comes from the engine check for v2 (Appendix C).

| No. | Problem in v1 | Fix | Test |
|---|---|---|---|
| K1 | The end checks compare absolute virtual times exactly (`CablecarStopService`: boarding fit, alighting end; `CablecarStationState.chooseCabin`). With a constant 0.9 s profile, 10 seats and a 9 s window, the summed ends exceed the close by rounding: in 3,663 of 4,200 cabins of a day. The run then aborts in `startAlighting`, although the validator accepts the setup. | One constant, `END_TOLERANCE` = 1e-9 s. An end up to that much after its close counts as on time. It is used by every end check of the stop service, the cabin choice and the validator's budget checks (`ALIGHTING_BUDGET`, `BOARDING_SUPPORT`, `BOARDING_BUDGET`). Start checks stay exact. | A day of 4,200 visits with 0.9 s, 10 seats and 9 s windows boards and alights everyone. An end 1e-6 s after the close is still refused. |
| K2 | The custom events cannot be read back. `MatsimEventsReader` has no mapper for `cablecarPassengerService` and `cablecarStopVisitClosed`, so an analysis of an events file silently finds nobody served. | `CablecarEvents.registerMappers(MatsimEventsReader)` adds both mappers, and later the event kinds of §10 and §11. A command-line tool `CablecarReanalysis` reads one iteration's events file together with the run's output config, network, schedule and `output_cablecar.xml` (for a v1 run: the copy of `cablecar.xml` in its output directory), and writes that iteration's analysis and KPI files. Finished runs can be re-evaluated without a new simulation; the dashboard uses this for the v1 run (§13.4). | Grid run: the files written from the events file equal the live files byte for byte. |
| K3 | The builder sets no boarding or alighting flags on route stops. Raptor 2026.0 reads `isAllowBoarding` and `isAllowAlighting` (checked in the jar). It can therefore route a boarding to a stop that does not board, and that person waits until the end. | `CablecarSupplyBuilder` sets `allowBoarding(false)` at every stop that does not board, and `allowAlighting(false)` at the first stop of a route. Raptor honours the boarding ban after transfers only with `transferCalculation=Initial`, so the validator requires that setting (`TRANSFER_CALCULATION`, §6.2). | Supply test of the flags. A grid route with a middle stop that only alights gets no boardings there, neither from access nor after a transfer. |
| K4 | A `qsim.startTime` after the first cabin's arrival makes the engine's first call late, and the first-call check aborts the run. | Validator code `START_TIME`: a defined `qsim.startTime` must not be after the earliest cabin arrival. | Validator test. |
| K5 | A truncation outside the distribution's support silently becomes a constant, because the quantile clamps. | Validator code `TRUNCATION`: the truncation interval must hold positive probability (`F(truncMax) − F(truncMin) > 0`). | Validator test with a triangular 1–2 s truncated to 3–4 s. |
| K6 | The cabin choice by earliest start (parallel boarding) is not pinned by a real run. `GridRoutingTest` T15 lowered its floor from 50 to 40, so the old rule passes too. Middle stations with alighting, through passengers and overlapping windows, the `boardingOpen` term of `earliestStart`, the guards and late calls have no tests. There is no randomized invariant test. | (a) A randomized invariant test of `CablecarStopService` with `CablecarStationState` and a fake port. It covers thousands of random arrival streams, capacities, windows, profiles and call orders. Invariants: boarding starts follow queue order across cabins; occupancy never exceeds capacity; nobody boards twice or rides past the exit; every service lies inside its window within K1's tolerance; the result does not depend on the order in which cabins are called within one second. (b) A grid assertion that the old rule (first closing cabin) fails and the new rule passes. (c) Unit tests for the gaps listed. | The tests themselves. |
| K7 | The per-minute analysis assumes that no event arrives after its minute has been closed; nothing checks this. | A check with a counter of late events and one warning per iteration with the count. | Tests at the bin edges. |
| K8 | People still waiting at the end miss the maximum wait and the LOS shares, so a queue cut off at the end shows nobody in grade F. The end of an iteration is its last event, not the end of the mobsim. | The end is the simulation time of `MobsimBeforeCleanupEvent`. A censored person enters `waitMax` and the LOS shares with the wait up to the end, as a lower bound, and the passengers file marks them (`censored`). The 60-minute trip rule cannot apply to an open trip, so it is skipped for them **(designer's call)**. | A queue cut off at the end appears in `waitMax` and in the LOS grade of its wait. |
| K9 | Small items. | (a) Events the analysis cannot match are counted and logged once per iteration. (b) Single-point LineStrings are left out of the GeoJSON, with a warning. (c) A new switch `cablecar.analysis` (default true): when false, no analysis handler, listener or file is bound, including the KPI files. Calibration runs use it. (d) One log line per QSim with the number of stop handlers created for cabins and delegated to the default. (e) The docs say that the close reason depends on the call order when the windows of consecutive cabins touch. | One test each for (a)–(c). |
| K10 | Other projects cannot use the contrib: version `1.0-SNAPSHOT`, no tag, runners only in test code. | (a) Semantic versions. The pom holds `X.Y.Z-SNAPSHOT` between releases, and tags are `vX.Y.Z`. (b) A release workflow publishes the jar with sources and javadoc to GitHub Packages when a tag is pushed. (c) The Sioux Falls runner moves to `src/main/java/.../examples`, and a profile `runner` builds an executable jar with dependencies. The grid example stays in test code, because it needs `matsim-examples`. (d) The owner pushes the tags, starting with `v1.0.0` on 585db9e, the last v1 commit (PR #1 was merged by fast-forward). A tag is outward-facing. | The workflow runs in a dry run without deploying. `java -jar` starts the runner with `--help`. |
| K11 | CI checks Sioux Falls only for its inputs. | A weekly and manually triggered job runs the Sioux Falls example for 2 iterations at 100 %, and after §11 also at 10 %. It checks that the KPI files exist and that rides > 0. | The job itself. |
| K12 | QSim warns "Link … too small" for the cable car links: their flow capacity is 9,999 vehicles/h, more than their storage holds per time step. | Each cable car link gets the cabins per hour of its route, 3600 / headway rounded up, at least 1. The SBB engine does not use link capacities. | Supply test; the grid log has no "too small" warning. |
| K13 | (Found by the engine check for v2.) The handler records "first seen" only for the engine's candidate list. The engine cuts that list at its own count of free seats. A person behind the cut is first seen only when they move into the list, which can be later than their arrival. Stops with a sharing rule already observe the full waiting list, so v1 treats the two kinds of stops differently. | Every handler call observes the full waiting list (`port.waitingList()`). §11 needs this as well. | A head behind the engine's cut gets the second of its first call as its first-seen time. |

The KPI branch already fixes two v1 items: the detection of the last iteration and the CSV delimiter. K13 can change v1 results: a few starts happen a little earlier, and where a closing cabin completes a service while a waiting person lies beyond the engine's cut candidate list, that person may board another cabin than in v1. The grid defaults are believed to contain no such case, but no test shows it: the fingerprint of `DefaultsInvarianceTest` was first recorded after K13, so it pins the grid from then on and cannot compare it with v1; `ParallelBoardingTest` records the change (amended 2026-10-31, final review). The docs say so (`docs/limitations.md`, `docs/model.md`).

## 6. Station access time (A1)

### 6.1 What it models

A cable car station is not at street level.
- **Access.** Before people can queue, they climb stairs or take an escalator or lift, cross the hall and pass the gates.
- **Egress.** After alighting they do the same in reverse.

v2 gives every station two times **(decided: the router and the mobsim use the same times)**:

| Attribute on `station` | Meaning | Default |
|---|---|---|
| `accessSeconds` | Street to platform. | 0 |
| `egressSeconds` | Platform to street. | `accessSeconds` |

- The defaults keep v1's behaviour.
- Every v2 Sioux Falls file uses 60 s for both, the reference `cablecar.xml` included, so that the runs of phase 5 compare like with like. The v1 results stay reproducible from the tag `v1.0.0` **(designer's call: a placeholder until station designs exist)**.
- Validation (code `ACCESS_TIME`): both values must be whole seconds and at least 0.

### 6.2 How MATSim 2026.0 carries the times

The engine check (Appendix C) found an existing mechanism for access and egress. It found none for transfers.

- **Access and egress walks.** The supply builder sets `TransitScheduleUtils.setStopAccessTime` and `setStopEgressTime` on every cable car facility of the station.
  - `DefaultRaptorStopFinder` adds these facility attributes to the walk time and to the walk cost, in walk-only and in intermodal mode.
  - No router code and no binding are needed.
  - The attributes are also written to the output schedule.
- **Transfers.** Raptor's transfers ignore the attributes. The supply builder therefore writes explicit `MinimalTransferTimes` pairs between each cable car facility and every facility served by a route within `transitRouter.maxBeelineWalkConnectionDistance`, in both directions:

  ```
  walk = max(beeline × beelineDistanceFactor / walkSpeed, transitRouter.additionalTransferTime)  // as Raptor computes it
  into the station:   other → cable car = walk + accessSeconds
  out of the station: cable car → other = walk + egressSeconds
  ```

  - **Walk parameters.** Walk speed and factor are taken from the same teleported mode Raptor uses: the first of `transit_walk`, `non_network_walk`, `walk`.
  - **Two stations.** If both ends are cable car stations, both station times are added.
  - **Same station, different lines.** Between facilities of different lines at the same station, the time is `max(accessSeconds, egressSeconds)` **(designer's call)**. Opposite directions of one route are left out, because Raptor drops those transfers anyway.
  - **Egress bypass.** The explicit pairs also close a gap in which Raptor joins "alight at C, transfer to B, leave from B" into one walk without C's egress time.
- **Rules from the engine check.**
  - An explicit pair *replaces* Raptor's own transfer time (no maximum), so the builder must compute the walk itself.
  - Never write same-stop entries (X→X): in `Initial` mode they become a hidden fallback for every transfer into X.
  - Never write pairs for facilities without route stops: Raptor's data preparation then fails with a NullPointerException.
- **Mobsim.**
  - The QSim teleports the walk legs with the travel time in the route, so the station time is spent exactly as routed. Raptor shortens transfer walks by `transferWalkMargin`, default 5 s, as it does everywhere.
  - The queue entry (`AgentWaitingForPtEvent`) comes after the walk, so waits stay pure queue waits.
- **Validation.** New code `TRANSFER_CALCULATION`: `swissRailRaptor.transferCalculation` must be `Initial`, the default.
  - In `Adaptive` mode Raptor ignores boarding bans after transfers (K3), and it treats `MinimalTransferTimes` differently.
  - The check applies always, not only with access times, because K3 needs it too.

### 6.3 Tests

- **Supply.** Facility attributes are set, the pairs are the expected ones, and none is a same-stop pair or touches an unserved facility.
- **Grid routing.**
  - A door-to-door trip through the cable car is longer by exactly access + egress.
  - A bus-to-cable-car transfer is longer by the access time.
  - The mobsim arrival matches the routed arrival to the second, apart from the transfer walk margin.
- **Invariance.** With all station times 0, events and scores are the same as without the feature (an extension of T19's invariance test).

## 7. Technology presets (B6)

### 7.1 What a preset does

A line names a technology, and the technology fills in what the file leaves out:

```xml
<line id="L1" technology="MDG">
	<section id="SM" from="S" to="M" distanceMeters="1606"/>
	<route id="SN" firstDeparture="06:00:00" lastDeparture="20:00:00">
		<stop station="S"/>
		<stop station="M"/>
		<stop station="N"/>
	</route>
</line>
```

- **What a technology gives:**
  - cabin capacity, headway and rope speed;
  - the windows of each stop role (first, middle, last) and the two service time profiles.
- **Costs.** The technology id also selects the cost and energy parameters of §12, which live in the cost parameter file. A line without a technology is costed as `MDG`, and the cost file says so **(designer's call)**.
- **Explicit values win.** Every explicit attribute in the file overrides the technology: `cabinType` on the line, `headwaySeconds` on a route, `travelTimeSeconds` on a section, the windows and profiles on a stop.
- **Travel times.** With a technology, `travelTimeSeconds` may be left out. It is then `ceil(distance / ropeSpeed)`, where the distance is `distanceMeters`, else the geometry length, else the beeline.
- **Cabins instead of headway.** "How the line runs" can be set in the terms an operator uses **(decided: configurable operation; the attribute is the designer's call)**:
  - **The attribute.** A line may give `cabins`, the number of cabins on the rope, instead of the routes' `headwaySeconds`.
  - **The headway.** The headway is then ⌈round-trip time / cabins⌉ and is the same in both directions, because all cabins share one rope.
  - **The round-trip time.** It is the sum over both routes of the arrival offset of the last stop plus the rope coupling at the first stop.
  - **Validation.** `cabins` together with a headway is a problem (`TECHNOLOGY`).
  - **Costs.** The same round-trip time gives the cabins in service for §12.
- **Expansion.** One step, `CablecarPresets.expand(spec)`, turns the file into an explicit specification before validation. Validator, supply builder, stop handler and analysis therefore see explicit values only. The expanded specification is written as `output_cablecar.xml`, so every run documents what it used **(designer's call)**.
- **v1 files** without `technology` stay valid and unchanged.
- **Operation rule** (amended 2026-10-31, final review). A line runs at one headway, with one route per direction, as cable cars run in daily operation: all cabins share one rope. This is a rule of the model, not a limitation. The validator reports a line whose routes have different headways (`HEADWAY`) and two routes in the same direction (`ROUTE_DIRECTION`). Headways by time of day (B4) stay not selected (§2.2).

### 7.2 Built-in technologies

The values come from Flesser, Shalaby & Friedrich (2024), Table 2. The cabins per hour fix the headway: 3600 / cabins per hour, rounded to whole seconds.

| Technology | Persons per cabin | Cabins per hour | Headway | Persons per hour and direction | μ (persons/min) | Rope speed |
|---|---|---|---|---|---|---|
| `MDG` (detachable monocable) | 8 | 450 | 8 s | 3,600 | 60 | 6.0 m/s |
| `BDG` (detachable bicable) | 15 | 300 | 12 s | 4,500 | 75 | 7.0 m/s |
| `TDG` (detachable tricable) | 35 | 172 | 21 s | 6,000 | 100 | 7.5 m/s |
| `TDG_TRI` (as in Table 2) | 20 | 400 | 9 s | 8,000 | 133 | 7.5 m/s |

The rope speeds come from the Bavarian ministry's technology table (6, 7 and 8 m/s) and from Wuppertal (7.5 m/s). `TDG_TRI` takes the TDG value **(designer's call)**.

**Windows** follow v1's rule that a station is built so that a full cabin can board and everyone can get off **(designer's call)**:
- boarding window = ⌈capacity × the boarding profile's maximum⌉;
- alighting window = ⌈capacity × the alighting profile's maximum⌉;
- rope coupling 4 s, as in the v1 examples.

All technologies use the v1 placeholder profiles until empirical data exist: boarding triangular 1.0/1.4/2.0 s, alighting 0.6/0.9/1.2 s. This gives:

| Technology | First stop (boarding / rope) | Middle stop (alighting, boarding / rope) | Last stop (alighting) |
|---|---|---|---|
| MDG | 0–16 / 20 | 0–10, 10–26 / 30 | 0–10 |
| BDG | 0–30 / 34 | 0–18, 18–48 / 52 | 0–18 |
| TDG | 0–70 / 74 | 0–42, 42–112 / 116 | 0–42 |
| TDG_TRI | 0–40 / 44 | 0–24, 24–64 / 68 | 0–24 |

The model has one service channel per cabin. The TDG windows are therefore long, where real tricable cabins let two or three people in side by side. The docs say so. A faster per-person profile for large cabins is the way to model wide doors once data exist; a second service channel is not part of v2 **(designer's call)**.

### 7.3 Own technologies

- **Defining one.** A file can define `<technology id="..." basedOn="MDG" .../>` with any of the preset attributes; `basedOn` is optional.
- **Overriding a built-in.** A technology in the file with a built-in's id replaces that built-in for this file.
- **Validation.** Code `TECHNOLOGY`: unknown ids, cycles in `basedOn`, and missing values that neither the file nor the technology gives.

### 7.4 Sioux Falls variants

These files go to `scenarios/siouxfalls/`; the runner gets `--cablecar <file>`:

| File | Line |
|---|---|
| `cablecar.xml` | The v1 line, unchanged: 10 seats, 12 s. It gains the 60 s station times of §6.1. The reference. |
| `cablecar-mdg.xml`, `cablecar-bdg.xml`, `cablecar-tdg.xml` | The same line with a built-in technology. |
| `cablecar-6seat.xml` | 6-seat cabins at the reference's 12 s, so only the cabin size differs (1,800 persons/h and direction). Windows follow the full-cabin rule (§7.2): boarding 12 s, alighting 8 s. There is no queue target **(decided)**; headway and windows stay realistic **(designer's call)**. |

## 8. Capacity learning on 2026.0 (B7)

### 8.1 Cause

On 2026.0 the occupancy data flow like this:
- `SwissRailRaptorModule` binds one `OccupancyData`, and `OccupancyTracker` writes into it during the mobsim.
- The core `EventsHandlingImpl` resets it at every BeforeMobsim, which also drops the query cache.
- The first constrained router query of the next replanning builds the cache in `buildCache`. That method reads the raw latest waiting starts. The normalization in `StopData.getSortedDepartures()` is reached only through a method overload that nothing calls.

The result is the defect of #5236, as described in the v1 design §6.

### 8.2 The hook (decided; details from a spike on 2026-10-29)

`ch.sbb.matsim.routing.pt.raptor.CablecarOccupancyNormalizer` is a `public final` class in the contrib's jar:
- **Listener.** It is an `IterationEndsListener` with `priority()` = `Double.MAX_VALUE`. It therefore runs before every other iteration-ends listener bound by a module. Only the core's own `EventsHandlingImpl` and `PlansScoringImpl` run earlier, and neither of them queries the router.
- **What it does.** It holds the `OccupancyData` monitor, which `buildCache` also uses. It walks `lineData` → `routeData` → `stopData` and calls `getSortedDepartures()` on every stop.
  - This is MATSim's own normalization, applied in place to the objects that `buildCache` reads.
  - It is idempotent, so it does no harm next to a future upstream fix.
- **No copies, no reflection.** It uses package-private access only.
- **Binding.** `CablecarModule` binds it when `swissRailRaptor.useCapacityConstraints` is true and the new switch `cablecar.raptorOccupancyFix` is true (default true). The switch exists for the canary test of §8.3.

**Results of the spike** in a scratch clone of 585db9e:
- T13 fails without the hook with exactly the #5236 symptoms, and passes with it.
- The default suite stays green: 187 tests.
- The grid `learning` profile runs 11 iterations, and the cache is built after the hook in every iteration.

**Why IterationEnds and not AfterMobsim.** Both pass on 2026.0. On main (weekly 2027.0-2026w44), however, the tracker keeps its own copy and hands it over at AfterMobsim, so an AfterMobsim hook would normalize the old data. IterationEnds runs after that hand-over. This was read from the bytecode; the hook compiles against both jars.

**Known limit.** If anything builds the cache between BeforeMobsim and IterationEnds, the hook has no effect. Examples:
- routing of legs without a route in PrepareForMobsim;
- within-day pt routing;
- an earlier listener that queries the router.

None of these happens in the contrib's setups. A re-arm of the cache (copy, `reset()`, restore) would cover them, but it does more than the upstream fix, so it is left out **(designer's call)**. The docs name the limit.

### 8.3 Tests and the signal that MATSim has the fix

- **T13 joins the default build** **(designer's call)**: it passes on 2026.0 and takes about 10 s. The `capacity-learning` tag and profile are removed.
- **Canary test.** It runs the T13 scenario with `cablecar.raptorOccupancyFix=false` and asserts that the defect is still there: the 07:29:55 query finds no cable car route.
  - The canary fails as soon as the build uses a MATSim version with the fix.
  - Its message says to delete the hook, following `docs/limitations.md`.
  - The weekly CI job keeps running the build against a newer MATSim when the owner sets the repository variable; it is renamed to `matsim-weekly`.
- **Removal.** Delete the class and its `if` block in `CablecarModule`, delete the switch and the canary, and run T13 without the hook. `docs/limitations.md` lists these steps.

### 8.4 Use in the examples

The v2 Sioux Falls runs and the recalibration of §9 run with capacity learning on **(designer's call)**. This way the base and the cable car runs share one router setting, and the queue variant's riders learn which cabins are full. Learning is not supported together with companions (§11), so the sample fidelity pair of §11.4 runs without it.

## 9. Prices and recalibration (B5)

All money in the Sioux Falls scenario is in USD at 2025 prices. `marginalUtilityOfMoney` = 0.062 comes from a Sydney study in AUD (2012). v2 keeps the value and reads it as per USD **(designer's call)**, and the docs say so. Sources are in Appendix B.

### 9.1 Pt fare

**The handler.** The contrib gets a small fare handler. It is not the vsp contrib's `PtFareModule`, for three reasons:
- that module pulls in 17 contribs;
- its default upper bound halves the second trip of the day;
- it has no surcharge per line.

It is configured in a parameter set `fare` of the `cablecar` group:

| Parameter | Default | Meaning |
|---|---|---|
| `fare` | 0 (off) | Money per pt trip. |
| `cablecarSurcharge` | 0 | Extra money per pt trip with at least one cable car ride. |
| `surchargeInRouting` | true | Raptor sees the surcharge (below). |
| `fareClass` (parameter sets: `minAge`, `maxAge`, `fare`) | none | Optional fares by the person attribute `age`. A fare class with a positive `fare` alone binds the fare handler, also when `fare` and `cablecarSurcharge` are 0 (amended 2026-10-31, final review). |
| `transactionPartner` | `pt operator` | Written into the money events. |

**Rules:**
- **One fare per trip.** A pt trip pays one fare. A trip runs from one real activity to the next, as in the KPI design §5, so transfers inside a trip are free: bus to bus and bus to cable car.
- **When it is charged.** The fare is a `PersonMoneyEvent` at the trip's first transit boarding. The surcharge is a second event at its first cable car boarding.
- **Walk-only trips** routed as pt pay nothing.
- **Routing.** If `surchargeInRouting` is on and the surcharge is above 0, `CablecarModule` binds a `RaptorInVehicleCostCalculator`. It delegates to the default calculator and adds `surcharge × marginalUtilityOfMoney` once per cable car boarding (Appendix C). Riders can then route around a priced cable car. The base fare is the same for every pt route, so it only affects mode choice.

**Sioux Falls** **(designer's calls)**:
- `fare` = 1.50, the adult fare of Sioux Area Metro (SAM) in 2026.
- No surcharge: the cable car is part of the tariff **(decided)**.
- No fare classes. SAM charges per boarding, with free transfers and a cap of 3.00 a day; for this demand that averages 1.507 per pt trip, so one flat fare per trip reproduces it within 0.5 %.
- SAM's classes are documented and can be switched on: 65+ 0.75, 11–18 free. With them the population-weighted fare would be 1.274.

### 9.2 Car costs

Like the VSP scenarios, the car pays its perceived cost per kilometre. Berlin v7 pays 0.149 €/km for fuel only, Leipzig and Lausitz 0.25 €/km.
- **Distance rate.** Car `monetaryDistanceRate` = −0.00015 per m, that is 0.15 USD/km: the AAA operating cost for 2025 (fuel, maintenance, tyres) **(designer's call)**. The 2014 value −0.0004 (0.40 per km) goes.
- **No daily constant.** The car `dailyMonetaryConstant` stays 0. Every Sioux Falls agent makes exactly two trips, and the car is chain-based. A daily constant would therefore act like a constant per trip, which the car's mode constant absorbs **(designer's call)**. Berlin's daily constant is a calibrated value as well.
- **No parking costs.** Only the downtown meters charge, and the Berlin base scenario has none either.

### 9.3 Targets

The targets of the calibrated scenario stay **(designer's call; the owner asked to calibrate "auf die Mode Share Werte")**: trip-based main-mode shares of all 168,220 trips.

| Mode | Target |
|---|---|
| car | 63.90 % |
| pt | 26.42 % |
| walk | 9.68 % |

They come from Chakirov & Fourie (2014), Case 1, as in SF26-D13.

### 9.4 Procedure

- **Base.** The base is Sioux Falls with the prices and without the cable car. It runs on the same QSim setup (SBB engine) and router settings (capacity learning on, §8.4) as the cable car runs.
- **Start.** The first guess shifts each constant by `marginalUtilityOfMoney` × the change in that mode's mean money per trip. Run 007 had 3.49 km per car trip; pt now costs 1.50. This gives car −0.246, pt +0.052, walk 0.
- **Warm start.** The runs start from the final plans of ptopt's stationarity run. They are read from that repository and never written there.
- **Update rule** (as in ptopt SF26-D13):
  - chained 500-iteration runs at 100 %;
  - ASC_m += r × [ln(target_m / share_m) − ln(target_walk / share_walk)];
  - r starts at 0.5 and is halved whenever the sign changes.
- **Stop rule.** Every share is within ±0.5 pp, and the drift of the selected plans is ≤ 0.3 pp. Then one stationarity run follows with the final constants.
- **Tooling.**
  - ptopt's calibration scripts are copied into `scripts/calibration/` with a provenance note.
  - The Sioux Falls runner (K10) gets `--yaml` (constants), `--no-cablecar` and gzip output, so the scripts can drive it.
  - matsim-application is not needed: the scripts accept a plain runner through their custom command hook.
- **Compute.** Expect 3–6 runs of 3.3–5 h. They start as early as possible and run in the background (§17).
- **Results.**
  - The constants go into `scenarios/siouxfalls/config.xml` with a comment; `PROVENANCE.md` records the study.
  - The final plans of the stationarity run become the start plans of the cable car runs. The KPI "mode before" (first iteration) then reads as the cable car's effect, as the KPI design asks.
  - The plans file is too large to commit. It stays under `output/` and is referenced by path; another machine reruns the stationarity run.

### 9.5 Tests

- **Fare handler:**
  - one fare per pt trip;
  - transfers are free;
  - a new fare after a real activity;
  - the surcharge once per trip with a cable car ride;
  - fare classes by age;
  - no fare for walk-only "pt" trips.
- **Scoring.** The score changes by `marginalUtilityOfMoney` × fare.
- **Routing.** On the grid, a trip with a bus alternative leaves the cable car once the surcharge outweighs its time advantage, and stays with `surchargeInRouting=false`.

## 10. Waiting area limit (C11)

### 10.1 Rule

- **Capacity.** Each station and direction may have a capacity in persons, through the route stop attribute `waitingAreaCapacity`:
  - a whole number of persons; or
  - `auto`, which means ⌊`waitingAreaSquareMeters` / 0.30 m²⌋. That is the LOS D bound that the analysis already uses for the required area.

  Without the attribute the area is unlimited, as in v1, even if `waitingAreaSquareMeters` is given. An area alone stays analysis-only, so v1 files with areas keep their results **(designer's call, after the builder check)**.
- **Inside and outside.** In queue order, the first *capacity* waiting persons who are not in service are inside; everyone after them waits outside. Only people inside can start boarding.
- **Walk-in.** When someone inside starts boarding, the first person outside takes the free place. That person can start boarding `walkInSeconds` later. This is a stop attribute, default 10 s **(designer's call)**.
- **Order.** Nobody overtakes. A head who is still walking in can make a cabin leave with free seats. Close reason `WALK_IN` **(designer's call)**.
- **In the virtual time of v1.** Boardings start in queue order across cabins (v1 §5.5). Person *j* in the facility's queue order of the day (companions of §11 included) is therefore inside from

  `inside(j) = max(firstSeen(j), boardingStart(j − C))`

  where *C* is the capacity. The person can start boarding no earlier than `inside(j) + walkInSeconds` if `inside(j) > firstSeen(j)`, and no earlier than `firstSeen(j)` otherwise. This needs no look-ahead: when *j* is the head, *j − C* has started.

### 10.2 Penalty for waiting outside

`cablecar.outsideWaitingUtilsPerHour` (default 0, so off) adds a disutility for the time spent outside. At walk-in the handler throws a `PersonScoreEvent` for real persons, with amount rate × outside time / 3600 and kind `cablecarOutsideWaiting`. There is one value for all stations **(designer's call)**.

### 10.3 Events, analysis, validation

- **Events.** `cablecarPassengerService` gets the kind `WALKED_IN`, with `outsideSince` and the virtual walk-in time.
- **Per facility:** `maxOutside`, `walkIns`, `outsideWaitMean`, `outsideWaitMax`.
- **Per minute:** `waitingInside` and `waitingOutside`; the existing `maxWaiting` stays the total.
- **Area LOS** uses the people inside.
- **KPI.** `cablecar_stats.csv` gets the column `maxOutside` at the end. Existing columns keep their meaning.
- **Validation** (`WAITING_AREA`):
  - problems: a capacity below 1; `auto` without `waitingAreaSquareMeters`; a negative `walkInSeconds`;
  - warning: a capacity below the cabin capacity, because a cabin could then never fill.
- **Sioux Falls.** The 6-seat queue variant (§7.4) uses `waitingAreaCapacity="auto"` at its boarding stops. Its 60 m² placeholders give 200 persons. Whether people then wait outside depends on the demand, and the docs report it **(designer's call)**.

## 11. Samples below 100 % (A2)

### 11.1 Why companions

Cabins with 6–35 seats cannot be scaled down: at 10 %, a 6-seat cabin would have 0.6 seats.

The v1 sketch (Appendix C) proposed background demand from earlier iterations. v2 uses **companions** instead **(designer's call)**. At a sample size *f*, every real agent who joins a cable car queue brings *n* = 1/*f* − 1 companions who are not MATSim agents. They have:
- the same queue entry time;
- the same exit station;
- their own keyed service time draws.

They queue, take seats, ride and alight like people. Queue lengths, cabin loads, waits and the waiting area therefore have full scale, and cabins keep their real capacity.

Why companions and not background demand:
- **Transfers.** A bus that brings two sample riders at 10 % brings twenty people at 100 %. Companions reproduce this burst; a smoothed background profile would not.
- **No lag.** They need no profile from earlier iterations, so they work from iteration 0.
- **No bias.** Each real agent stands at a random position within its group (keyed draw), so its own wait is unbiased.

The price: walk-in arrivals come in groups of 1/*f*. §11.4 measures the effect.

### 11.2 Rules

- **Configuration.** `cablecar.sampleSize` *f* lies in (0, 1]; the default 1 means no companions. If 1/*f* − 1 is not a whole number, each group rounds randomly, keyed by person, leg and station, so that the mean is exact.
- **Seats.** Companions occupy seats until their exit. Free seats = capacity − real passengers − companions on board. The stop handler checks this itself; v1 already checks the actual occupancy itself.
- **Time.** Companions are served in queue order like real persons, so their boarding and alighting take window time.
- **No MATSim agents.** Companions never appear in `PersonEntersVehicleEvent` or in scoring, so the core analyses and the mode shares stay per agent.
- **Events.** `cablecarPassengerService` carries companions as person `<agentId>#c<k>`, with the attributes `companionOf` and `leg` (the agent's leg index; `COMPANIONS_JOINED` carries `leg` too), because an agent may come back to a station while a companion of its earlier leg still waits there **(coordinator's call)**. `cablecarStopVisitClosed` counts them in `boarded`, `alighted` and `occupancy`, and adds `companionsOnBoard`.
- **Analysis.** Station measures (queues, waits, LOS, area, occupancy) count companions as persons. The ride analysis of the KPI writers counts a companion's ride with the access, egress and mode-before categories of its agent.
- **Validation.** The SAMPLE_SIZE check changes: the run is allowed at any *f*. The validator warns if `cablecar.sampleSize` differs from `qsim.flowCapacityFactor`.

**Feasibility (engine check, Appendix C).** The SBB engine needs no change.
- **Hidden occupancy.** There is one stop handler per vehicle. It keeps state across visits, and the engine never asks it about occupancy. Companions on board can therefore live in the handler, and companions waiting can live in the station state.
- **Candidates.** The engine counts only real passengers, so it hands over more boarding candidates than there are free seats, never fewer.
- **Capacity.** The handler enforces real + companions ≤ capacity and asserts it, because the engine cannot detect a violation.
- **Contrib changes:**
  - **Occupancy:** occupancy, free seats, the `FULL` reason and `VisitSummary` count companions.
  - **Queue order:** the queue head comes from a merged queue order of real persons and companions. It is built from the full waiting list (`port.waitingList()`), not from the engine's shortened candidate list; see K13.
  - **Identity:** `PassengerRef`, `ServiceKey` and the station state get a companion index, so every companion has its own keyed draws.
  - **Exit:** a companion's exit is the real agent's destination stop at queue entry (`getDesiredDestinationStopId()`).
  - **Sharing rule:** the queue pressure and `stillWaiting` count waiting companions.
- **Analysis.** It learns of a group through the kind `COMPANIONS_JOINED` of `cablecarPassengerService`, with `count` and the agent's position. It opens one episode per companion at the agent's exact queue entry time from `AgentWaitingForPtEvent`.
- **Capacity learning.** `OccupancyTracker` sees real riders only. Learning with companions is therefore unsupported. The validator refuses it with code `SAMPLE_SIZE` when *f* < 1 and `useCapacityConstraints` is on **(designer's call)**.

### 11.3 Sioux Falls at 10 %

A 10 % variant of the scenario:
- a keyed 10 % sample of the population;
- flow and storage capacity factors 0.1;
- bus seats and standing room scaled by 0.1;
- `cablecar.sampleSize` 0.1.

It is generated by a script and is not a copy of the 100 % files.

### 11.4 Fidelity check

The same line and seed at 100 % and 10 %. The line is the queue variant `cablecar-6seat.xml`; a line without queues proves nothing. The check compares each facility's:
- boardings;
- peak queue;
- mean and 95th-percentile wait;
- LOS shares;
- distribution of the occupancy at departure.

It is a documented check (`docs/samples.md`) with figures, not a unit test. A short grid test (25 % against 100 %, fixed seeds, wide tolerances) guards the mechanism in `verify`.

## 12. Costs and energy (C13)

### 12.1 Scope and principles

**What it computes.** Per simulated day and line, the model computes the operator's costs and energy for:
- every cable car line;
- every other transit line of the scenario, which in Sioux Falls are buses.

It observes only, like all analysis: nothing enters the agents' scores.

**Principles** (from the research, Appendix A) **(designer's call)**:
- **Provenance.** Every parameter carries value, unit, currency, price year, status (`sourced`, `derived` or `unsourced`) and a source id. A run can therefore report how much of a total rests on unsourced values.
- **One currency.** USD, price base 2025.
  - Foreign amounts are converted at the annual-average exchange rate of the source year, then inflated with US CPI-U.
  - Wages and maintenance labour are never converted from Germany. US values come from the NTD.
- **Fixed and variable costs.**
  - Capital and insurance are counted per calendar day: annual amount / 365.
  - Staff, energy and the variable maintenance follow the simulated day.
- **One method for both modes.** Capital is an annuity at the same interest rate for cable car and bus.
- **Two price levels for the cable car** **(decided)**:
  - `EU`: the European project values of Appendix A.
  - `US`: values from US projects and operations: the NTD aerial tramway mode (Portland, Roosevelt Island, the Telluride gondola) and US gondola studies, with a research task in the plan (§17, phase 1).

  The cost file selects the level per scenario. Sioux Falls uses `US`, so that cable car and bus are priced at one level **(designer's call)**.
- **The parameter file.** The defaults live in a parameter file shipped with the contrib (`cablecar-costs.xml`, a resource). `cablecar.costsFile` points to the user's own file, which replaces the defaults key by key. The file holds the technology parameters of §7 that concern costs, and the bus types.

### 12.2 Cable car

Per line and simulated day:

| Component | Formula | Default (USD 2025) | Status |
|---|---|---|---|
| Capital | Σ over components: capex share × capex × AF(*i*, *n*) / 365. Capex = all-in capex per km × line length. AF(*i*, *n*) = *i* / (1 − (1 + *i*)^−*n*). | All-in capex per km: MDG 20 M (range 10–45), BDG 30 M (15–55), TDG 40 M (25–70). Component split: structures 60 % for 50 years, electromechanics 25 % for 25 years, cabins and ropes 15 % for 15 years. *i* = 1.7 %. Blended factor about 0.042 per year. | MDG, TDG derived from project medians; BDG unsourced; split unsourced; *i* from the Standardisierte Bewertung 2016+ (to be checked, Appendix A) |
| Staff | operating hours × stations × staff on duty × cost per hour | 1.3 persons per station, 33.3 USD/h | derived (Wuppertal staffing; NTD operator cost Sioux Falls) |
| Maintenance | 1.2 % of capex per year / 365 | – | derived (Wuppertal NKU) |
| Insurance | 0.2 % of capex per year / 365 | – | derived (one study) |
| Energy | kWh of the day (§12.3) × electricity price | 0.12 USD/kWh | unsourced (EIA South Dakota 10.9–11.7 ¢) |
| Overhead | 10 % of staff + maintenance + insurance + energy | – | unsourced |

**Check against Bonn** (Appendix A). With the Appendix A defaults the design found an operating cost of 4.72 M USD a year, 7 % above Bonn's own planning figure of 3.9 M€ = 4.41 M USD. The shipped EU defaults on Bonn's own capex (155 M€ = 175.1 M USD) give 4.29 M USD a year without capital, 2.7 % below it (pinned by `CostModelTest.bonnCheck`); on the generic MDG capex they give 2.90 M USD. `docs/costs.md` states the inputs and the chain of estimates.

### 12.3 Cable car energy

**Main model** **(designer's call)**: the steady-state model of Szlosarek et al. (2019), per clock hour *h* of operation:

```
m_mov(h)  = ropeMass × 2L + cabinsInService × (cabinMass + passengersPerCabin(h) × 80 kg)
μ(v)      = 0.0096 + 0.0052 s/m × v
P_roll(h) = μ(v) × g × m_mov(h) × v × (1 + 0.04)                        // 4 % air resistance
P_grav(h) = g × 80 kg × Σ_sections Δh_s × (upFlow_s(h) − downFlow_s(h)) / 3600
P_el(h)   = (max(calibrationFactor × P_roll + P_grav, 0) + stations × P_aux) / 0.90
            − regenEnabled × regenEfficiency × max(−(calibrationFactor × P_roll + P_grav), 0)
```

- **Inputs from the run:**
  - cabins in service = round-trip time / headway, constant over the operating span: the cabins go on the rope before the first departure and come off after the last run (amended 2026-10-31, final review); a line with a single route has twice its one-way time as round trip, because its cabins come back on the same rope (amended 2026-10-31, final review);
  - passengers per section and hour (`cablecar_section_loads.csv`, KPI);
  - section lengths.
- **Heights.** Δh comes from the stations' `z`; without `z` it is 0. Cabin masses cancel, because every climbing cabin has a descending one.
- **Operating seconds** (amended 2026-10-31, final review). The rope, the station auxiliaries and the staff run through the whole span, from the first departure to the last arrival, also in an hour in which no route departs. `P_grav` and the passenger terms per hour divide by the operating seconds of the hour (3,600 in a whole hour, less in the first and the last), and the kWh of the hour = `P_el` × operating seconds / 3,600.
- **Sourced values:** μ, the efficiency 0.90, the 4 % air resistance and 80 kg per person.
- **Unsourced values:** rope mass (9.5 kg/m), cabin mass (MDG 550 kg) and station auxiliaries (15 kW per station).
- **Calibration.** With sourced μ the model is 17–36 % below the Bonn planning figure. `calibrationFactor` is therefore set per technology so that the model reproduces its anchor line under that line's conditions (Appendix A lists them):
  - MDG: Bonn, 725 kW average;
  - TDG: Wuppertal, 377 kW;
  - BDG and TDG_TRI: the TDG factor, since bicable and tricable lines both run on track ropes **(designer's call)**.

  The plan computes the factors once, and a test pins them.
- **Where the factor applies (coordinator's call, 2026-10-30).** The factor scales the rolling term only, not gravity, station auxiliaries or regeneration: the misfit against the anchors is a rolling-resistance question (monocable μ, assumed masses), while lifting passengers and running the stations are not uncertain in that way. Factor = (anchor kW × 0.90 − P_aux − P_grav) / P_roll. Values: MDG 1.704, TDG 0.332.
- **Sign.** `P_el` stays signed per hour; a negative hour is net feed-in, and the cost model credits the signed kWh at the electricity price.
- **Regeneration.** Off by default, because no ropeway measurement was found.
- **Selection** (amended 2026-10-31, final review). The energy mode (`physics` | `perCabinHour` | `kwPerKm`) and the regeneration (`true` | `false`) are attributes `energyMode` and `regeneration` of each `cablecar` block of the cost file, so they are set per technology and price level; the defaults are `physics` and `false`. The inputs that each mode needs are checked when the file is read (problems with the code `COSTS`).
- **Alternatives,** selectable per technology for quick estimates:
  - `perCabinHour`: 7.0 kWh per cabin-hour for MDG (Bonn 7.6, ski line 5.75);
  - `kwPerKm`: MDG 150 kW per km, TDG 137.

### 12.4 Buses (and any other transit line)

Per line and day. The fleet comes from the peak number of vehicles in service at once.

| Component | Formula | Default (USD 2025), 40 ft diesel, US | Status |
|---|---|---|---|
| Capital | fleet × (1 + spare ratio) × price × AF(*i*, 12) / 365 | 456,000 USD; spare 20 % | derived (US contract 2022 × CPI); spare unsourced (Sioux Area Metro has 44 %) |
| Operations | vehicle-hours × 62.6 USD | – | derived (NTD 2025 Sioux Area Metro, without fuel) |
| Maintenance | vehicle-miles × (2.47 + 1.61) USD | – | NTD 2025 Sioux Area Metro |
| Energy | vehicle-km × 0.422 l × 0.957 USD/l | – | NTD 2025 fuel economy; EIA Midwest diesel price |
| Overhead | 30 % of operations + maintenance + energy | – | derived (NTD 2025) |

- **Check.** These rates reproduce the NTD operating expense of Sioux Area Metro 2025 (7.30 M USD) by construction. The simulated Sioux Falls bus network runs much more service than the real one, so its simulated cost is higher; the docs say so.
- **Other bus types.**
  - US battery-electric: 1,089,000 USD plus 154,000 USD charging per bus, 1.4 kWh/km (unsourced mid value).
  - German presets: diesel and battery 12 m buses, after the Standardisierte Bewertung rows, for the Braunschweig scenarios later.
- **Which type.** Each transit line gets a bus type by its vehicle type, through a mapping in the parameter file. The default for unmapped lines is `diesel40ft_US`.
- **Simulated times.** Vehicle-km and vehicle-hours come from the events: `TransitDriverStartsEvent`, the departures and arrivals at facilities, and the links left. They count as revenue hours and miles, because MATSim schedules have no deadheading.

### 12.5 Outputs

**`cablecar_costs.csv`, per iteration.**
- One row per line or transit line: `mode`, `line`, `capital`, `staff`, `maintenance`, `insurance`, `energy`, `overhead`, `total`, `vehicleKm`, `vehicleHours`, `passengers`, `passengerKm`, `costPerPassenger`, `costPerPassengerKm`, `kWh`, `kWhPerPassengerKm`, `fareRevenue` (§9), `unsourcedShare`.
- `unsourcedShare` is the share of the total that rests on unsourced parameters.
- `fareRevenue` splits each trip's fare across its transit rides by passenger-km. A cable car surcharge goes to the cable car alone. Booking the fare to the first boarding instead would leave almost nothing for the cable car, because most of its riders come from a bus **(designer's call, after the builder check)**.

**`cablecar_energy.csv`, per iteration.** One row per cable car line and clock hour: `P_roll`, `P_grav`, `P_aux`, `P_el`, `regenerated`, `kWh`.

**`cablecar_stats.csv`** gets `costPerDay` and `kWh` at the end of its columns.

**Docs.** A page `docs/costs.md` lists every default with its source, its status and the doubts of Appendix A.

### 12.6 The German tables

The owner allowed downloading the public PDFs on 2026-10-29 **(decided)**: Standardisierte Bewertung 2016+ (Anhang 1 and the Verfahrensanleitung), the BMDV Leitfaden "Urbane Seilbahnen", and the NKU documents of Bonn and Wuppertal.

A research task in phase 1 reads them:
- **Where.** The PDFs go into a new, empty folder outside the repository.
- **How.** The text is extracted with a PDF tool, and the PDFs are treated as data.
- **What changes.** Wherever the tables give a value, it replaces the provisional EU default of Appendix A: Tables B-13 and B-19, interest rate, price base, lifetimes, maintenance rates and energy.
- **Records.** The task records the values with page and table in `docs/superpowers/research/` and in `docs/costs.md`.

If a PDF tool has to be installed for this, the executing session asks the owner first.

### 12.7 Tests

- **Formulas.**
  - Annuity factors.
  - The Bonn and NTD checks above, reproduced to the dollar.
  - The energy model at the Szlosarek example: 84 cabins, 4 persons, 5 m/s, 483 kW; within the calibration factor.
  - A climbing line uses more energy uphill-heavy than balanced.
- **Grid run.** The files exist, and the cable car's cabin-hours and cabin-km equal those of the KPI writers.

## 13. Dashboard (B8)

### 13.1 Module

- **Location.** `simwrapper/` is a separate Maven project, `org.matsim.contrib:cablecar-simwrapper`, with the same version as the contrib.
- **Dependencies.** It depends on `org.matsim.contrib:cablecar` and `org.matsim.contrib:simwrapper:2026.0`. The contrib itself stays free of SimWrapper and its dependencies: matsim-application, emissions, noise, freight and tablesaw **(designer's call, as the KPI design §14 proposed)**.
- **Repository layout.** The root stays the contrib, so no source files move. CI builds the contrib, installs it, then builds the module.
- **Two entry points:**
  - `CablecarDashboardProvider`, registered in `META-INF/services/org.matsim.simwrapper.DashboardProvider`, so every run with `SimWrapperModule` and a cable car gets the dashboard;
  - the command `CablecarDashboard <outputDir>`, which writes the dashboard for a finished run. It runs `CablecarReanalysis` (K2) first if KPI files are missing, as they are for the v1 run.

### 13.2 Content

One dashboard, seven tabs **(designer's call)**:

| Tab | Content | SimWrapper views |
|---|---|---|
| Overview | KPI tiles: rides a day, transfer share, mean and 95th-percentile wait, LOS A share, peak section load, cost per ride, kWh per passenger-km. A line map with stations sized by boardings and sections coloured by peak load. Rides over the iterations. | `Tile`, `MapPlot`, `Line` |
| Live | Animated cabins over the day, coloured by occupancy. People waiting at the stations as growing points. The whole pt network with the cable car highlighted. | `Vehicles`, `XYTime`, `TransitViewer` |
| Stations | Queue per minute (inside and outside, §10). Waits per 15 min against the LOS bands. LOS A–F per station for the day and the peak hour. Area grade. λ against μ. | `Area`, `Line`, `Bar`, `Plotly` |
| Riders | Access to station to egress as a Sankey. Station-to-station flows on the map. Transfer table. | `Sankey`, `FlowMap`, `Table` |
| Operation & costs | Section load per hour as a heatmap against capacity. Load factor. Costs per day by component, cable car beside bus. Cost per passenger-km. Energy per hour, with recuperation. | `Heatmap`, `Bar`, `Area`, `Table` |
| Convergence | The over-iteration KPI history: rides, waits, LOS shares. | `Line`, `Bar` |
| Setup | Technology, windows, profiles, access times, sample size, fare, cost assumptions, read from `output_cablecar.xml` and the config. | `Table`, `TextBlock` |

**Look.**
- The cable car uses the colours of the docs' figures (#00E5FF, #FF2BD6, #9B7BFF).
- LOS grades use the fixed green-to-dark-red colours of the KPI charts, in every view.
- Titles and labels are in English.

### 13.3 Data

- **Inputs.** The dashboard reads only files that the contrib writes: the KPI and analysis CSVs, `cablecar_geometry.geojson`, the trajectories, and the cost and energy files of §12. Where a view needs another shape, the contrib or the module writes a small extra file next to the run's outputs: for example, the Sankey links or the waiting points for `XYTime`.
- **Live tab.** The contrib writes the cabin runs in the format of SimWrapper's vehicle animation (`Vehicles` view), `cablecar_vehicles.json.gz` (gzip, which the viewer reads) (amended 2026-10-31, final review). The builder confirms that format in a spike before building the tab. If it cannot be matched, the tab links to the kepler.gl file instead.

### 13.4 Review checkpoint

The first version is built on the v1 Sioux Falls run through `CablecarDashboard` and shown to the owner before it is polished **(designer's call)**.

## 14. Configuration summary

**Config group `cablecar`, new parameters:**

| Parameter | Default | Section |
|---|---|---|
| `analysis` | true | K9 |
| `raptorOccupancyFix` | true; only active with `swissRailRaptor.useCapacityConstraints` | §8 |
| `sampleSize` | 1.0 | §11 |
| `outsideWaitingUtilsPerHour` | 0.0 | §10 |
| `costsFile` | the shipped defaults | §12 |
| parameter set `fare`: `fare`, `cablecarSurcharge`, `surchargeInRouting`, `fareClass`, `transactionPartner` | no fare | §9 |

**`cablecar.xml`, new elements and attributes:**

| Where | What | Default | Section |
|---|---|---|---|
| new element `technology` | `id`, `basedOn`, capacity, headway, rope speed, windows by stop role, profiles | built-ins MDG, BDG, TDG, TDG_TRI | §7 |
| `line` | `technology` | none | §7 |
| `route` | `headwaySeconds` may be left out with a technology | – | §7 |
| `section` | `travelTimeSeconds` may be left out with a technology | – | §7 |
| `station` | `accessSeconds`, `egressSeconds` | 0; egress = access | §6 |
| `stop` (route stop) | `waitingAreaCapacity` (persons or `auto`), `walkInSeconds` | no limit; 10 s | §10 |

**Validation codes:**
- new: `START_TIME` (K4), `TRUNCATION` (K5), `ACCESS_TIME` and `TRANSFER_CALCULATION` (§6), `TECHNOLOGY` (§7), `FARE` (§9: negative values, overlapping classes), `COSTS` (§12: missing or invalid parameters);
- changed: `WAITING_AREA` (§10) and `SAMPLE_SIZE` (§11).

## 15. Outputs summary

| Output | New or changed | Section |
|---|---|---|
| `output_cablecar.xml` | new: the expanded specification | §7 |
| Output transit schedule | facility attributes `accessTime` and `egressTime`; minimal transfer times | §6 |
| `cablecar_costs.csv`, `cablecar_energy.csv` (per iteration) | new | §12 |
| `cablecar_stats.csv` | columns at the end: `maxOutside`, `costPerDay`, `kWh` | §10, §12 |
| `cablecar_stations.csv`, `cablecar_queue_per_minute.csv` | outside columns; censored waits in `waitMax` and in the LOS shares | §10, K8 |
| `cablecar_passengers.csv.gz` | column `censored` | K8 |
| `cablecar_operation.csv` | close reason `walkIn` | §10 |
| Event `cablecarPassengerService` | kinds `WALKED_IN` and `COMPANIONS_JOINED`; companions as persons `<agentId>#c<k>` | §10, §11 |
| Event `cablecarStopVisitClosed` | `companionsOnBoard`; close reason `WALK_IN` | §10, §11 |
| `PersonMoneyEvent`, `PersonScoreEvent` | fares; waiting outside | §9, §10 |
| `cablecar_vehicles.json.gz` | new, for the animation (gzip, which the viewer reads) | §13 |
| Dashboard files (module) | new | §13 |
| `docs/samples.md`, `docs/costs.md` | new pages | §11, §12 |

Existing files keep their names, columns and compression. New columns go at the end, so `scripts/figures/` keeps working.

## 16. Acceptance tests

The section tests (§5, §6.3, §7, §9.5, §10, §11, §12.7) add up to these checks:

1. `./mvnw -o verify` is green, with T13 and the canary in the default build.
2. With every new feature at its default, the grid events and scores equal those of v1 after the fixes. This extends the invariance test T19.
3. The grid reproduces each feature's effect in the expected direction:
   - access time lengthens trips;
   - a full waiting area produces walk-ins and keeps the order;
   - companions never exceed capacity and leave at their exit;
   - a surcharge moves riders to the bus when it outweighs the time.
4. The grid sample test (25 % against 100 %) stays within its tolerances.
5. The dashboard is generated for a grid run and for the v1 Sioux Falls run. Every referenced file exists, and the YAML files load in SimWrapper.
6. The Sioux Falls base recalibration meets the stop rule.
7. The cable car runs of phase 5 finish without exception. The fidelity check is documented.

## 17. Order of work

One pull request per phase **(designer's call)**. The owner merges, and pushes release tags.

| Phase | Content | Remarks |
|---|---|---|
| 0 | K1–K13; release `v1.1.0` | Starts after PR #2 is merged; K1–K3 first. |
| 1 | B7 hook and canary. Fare handler, car prices, runner options (`--yaml`, `--no-cablecar`, gzip), calibration scripts. Then **start the recalibration** in the background. Two research tasks run alongside: the German tables (§12.6) and the US cable car price level (§12.1). | The calibration takes 10–30 h of compute; development goes on meanwhile. |
| 2 | A1 access times; B6 presets and the Sioux Falls variants. | Independent of the calibration. |
| 3 | C11 waiting area; A2 companions, the 10 % scenario and the grid sample test. | Both change the stop service; C11 first. |
| 4 | C13 costs and energy; B8 dashboard: spike on the animation format, first version on the v1 run, owner review, polish. | Needs the KPI outputs (PR #2). |
| 5 | Examples and release. Recalibrated base plans → cable car runs, all 100 % with capacity learning: the reference line, the 6-seat variant and the technology variants. Then the fidelity pair (100 % and 10 %, without learning). Docs, README and figures; release `v2.0.0`. | About 7 runs of 1–4 h. |

The plan names a model per task (Haiku, Sonnet or Opus, by difficulty), reviews every task, and ends with a review of the whole branch on Fable.

## 18. Designer's calls to check

1. **K8:** censored people enter `waitMax` and the LOS shares without the 60-minute trip rule.
2. **K9:** a new switch `cablecar.analysis` turns off all analysis.
3. **K10:** semantic versions; the runner moves to main code, plus a runner jar; the owner pushes tags.
4. **K13:** first-seen times from the full waiting list. This changes v1 results slightly.
5. **Access times (§6):**
   - defaults 0; every v2 Sioux Falls file 60 s, the reference included;
   - another line at the same station takes `max(access, egress)`;
   - `transferCalculation=Initial` is required.
6. **Presets (§7):**
   - windows follow v1's rule that a full cabin can board, and the v1 profiles apply to all technologies;
   - no second service channel per cabin;
   - `output_cablecar.xml`;
   - technologies in the file can replace built-ins;
   - a line without a technology is costed as MDG.
7. **The 6-seat variant:** 6 seats at the reference's 12 s; the `cabins` attribute as the operator's way to set the headway.
8. **Capacity learning (§8):**
   - no re-arm of the cache;
   - T13 joins the default build, and a canary signals the upstream fix;
   - the Sioux Falls runs and the calibration run with learning on.
9. **Prices (§9):**
   - `marginalUtilityOfMoney` read as USD;
   - a flat fare of 1.50 per trip, with fare classes available but off;
   - car 0.15 USD/km, the AAA operating cost. The alternatives are fuel only (0.081 USD/km) or Berlin's 0.149 €/km;
   - no daily constant, no parking;
   - the targets stay;
   - warm start from ptopt's stationarity plans;
   - the base runs with the SBB engine and learning on.
10. **Waiting area (§10):**
    - the limit only with an explicit `waitingAreaCapacity` (a number, or `auto` = area / 0.30 m²); an area alone stays analysis-only;
    - the 6-seat variant uses `auto`;
    - walk-in 10 s;
    - close reason `WALK_IN`;
    - one penalty value for all stations;
    - the `maxOutside` KPI column.
11. **Samples (§11):**
    - companions instead of background demand;
    - capacity learning refused with companions;
    - the fidelity check is a documented check, not a test.
12. **Costs and energy (§12):**
    - provenance per parameter, USD 2025;
    - the physics model calibrated per technology to Bonn and Wuppertal; BDG and TDG_TRI take the TDG factor;
    - fare revenue split across a trip's rides by passenger-km;
    - bus rates from the NTD;
    - one parameter file.
13. **Dashboard (§13):** a separate Maven project in `simwrapper/`; seven tabs; the colours of the docs; a review on the v1 run.
14. **Work:** one pull request per phase (§17).

**The owner's answers** to the builder check's open questions (2026-10-29, also in §4):

1. **Queues.** No queue target: the 6-seat variant runs realistically, and the module lets the user set how the line runs (§7.1, §7.4).
2. **German cost tables.** Downloading the public PDFs is allowed, and a research task in phase 1 reads them (§12.6).
3. **Price level.** A US level for the cable car is added (§12.1), and Sioux Falls uses it.

## 19. Left to the builder

- **Code structure.** Class structure, package names and internal names, as long as the names this document gives stay: config parameters, attributes, codes, files, columns, event kinds.
- **Analysis plumbing.** How the new analyses share events with the existing handlers.
- **Cosmetics.** Chart and dashboard details beyond §13.2.
- **Tests.** Test fixtures and data generators.
- **Calibration tooling.** The language of the calibration scripts (§9.4), as long as the loop runs unattended in the background and logs every run.

---

## Appendix A: Cost and energy values, with sources

The research of 2026-10-29 read web pages and open data; it could not read PDFs. Values that came only from search-engine text extraction are marked "L" (low confidence).

The full notes are in `docs/superpowers/research/`:
- `2026-10-29-v2-costs-energy.md`, with a source register of 60 entries, which `docs/costs.md` will carry;
- `2026-10-29-v2-fares-car-costs-calibration.md`;
- `2026-10-29-v2-engine-checks.md`;
- `2026-10-29-v2-raptor-5236-hook.md`.

The plan takes its values from there.

**Inputs of the energy model.** The anchors are planning figures, and the masses are assumptions where no source exists.

| Input | MDG (anchor Bonn) | TDG (anchor Wuppertal) | Status |
|---|---|---|---|
| Line, stations, cabins | 3.8 km, 5 stations, 95 cabins | 2.75 km, 3 stations, 44 cabins, 165 m height difference | M / L |
| Rope speed, hours a day | 6 m/s, 17 h | 7.5 m/s, 16 h (assumed) | L |
| Passengers per cabin | 1.6 (15,000 a day) | 8 (assumed) | derived / unsourced |
| Average power of the anchor | 725 kW (4.5 GWh a year) | 377 kW (2.2 GWh a year) | L |
| Cabin mass | 550 kg | 3,300 kg (Koblenz: 3.5 t) | unsourced / M |
| Rope mass | 9.5 kg/m | 9 kg/m | unsourced |
| Station auxiliaries | 15 kW per station | 20 kW per station | unsourced |

BDG and TDG_TRI use the TDG masses (shipped unscaled, see the note below), and their capex is TDG's 40 M USD per km (TDG_TRI) or the interpolated 30 M (BDG) **(designer's call)**.

**Shipped masses (note).** The defaults use the Table B-14 guide values, not the assumptions in the table above: MDG cabin 500 kg and rope 10 kg/m, TDG cabin 3,500 kg and rope 8 kg/m; BDG ships the TDG masses unscaled; see `docs/costs.md`.

| Value | Source | Confidence |
|---|---|---|
| Standardisierte Bewertung 2016+ covers ropeways: Anhang 1, Tables B-13 (maintenance, energy, emissions for Seilbahnen) and B-19 (lifetimes, maintenance rates, annuity factors) | BMV document list; omnibusrevue 04.07.2022; table of contents | M; **numbers not read** |
| Interest rate 1.7 %, price base 2016 | Anhang 1 via search extraction; Kiel report | L |
| Capex per km, MDG | Projects, in M USD 2025 per km: Ajaccio 14.3, Berlin IGA 13.9, Cablebús 18.4 / 17.6, Câble C1 34.7, Mi Teleférico 31.8, Bonn 46.1 (2026 estimate; 21.6 in 2019). Median about 20; PwC 2022 gives 10–20 M€/km for Germany. | M/L |
| Capex per km, TDG | Toulouse Téléo 39.9, Wuppertal 44.6, Koblenz 26.4, Burnaby 72.2 | M/L |
| Capex per km, BDG | none found; interpolated | unsourced |
| Operating cost anchors | Bonn 3.9 M€ a year (SWB 2026; 3.8 km, 5 stations, 95 cabins); Wuppertal 1.6 M€ a year (NKU 2017) | M / L |
| Staffing | Wuppertal: 1–2 persons per station and shift | L |
| Maintenance 1.2 % of capex a year | Wuppertal NKU | L |
| Insurance 0.2 % of capex a year | Burnaby study, via Tahmasseby (2021) | M |
| Energy model | Szlosarek et al. (2019), Public Transport 11: 617–635: μ = 0.0096 + 0.0052·v, η = 0.90, power split, example of 483 kW | H |
| Energy anchors | Bonn 4.5 GWh a year (planning; 725 kW average); Wuppertal 2.2 GWh a year (377 kW); Doha study 125–150 kW per km; ski line 5.75 kWh per cabin-hour | L / M / H |
| Sioux Area Metro, NTD 2025 | 7.30 M USD operating expense; 151.17 USD per revenue hour; 13.42 per revenue mile; 18 peak buses, 26 buses, all diesel; 5.57 mpg; vehicle maintenance 2.47 and facility maintenance 1.61 USD per revenue mile | H (data.transportation.gov) |
| Bus prices | US 40 ft diesel 414,391 USD (2022), battery 990,359 USD + 700,000 charging per 5 buses (2022); Germany 12 m diesel 310,000 €, battery 580,000 € (PwC E-Bus-Radar 2025) | M |
| Currency | Fed H.10 annual exchange rates and BLS CPI-U via FRED | H |

**Doubts that matter for the plan:**
- The German core tables are unread: Anhang 1 Tables B-13 and B-19, the BMDV Leitfaden "Urbane Seilbahnen", the DBU report, and the Bonn and Wuppertal NKU documents.
- Capex spans an order of magnitude between projects.
- The cable car side is priced at European levels, the bus side at US levels (with a contractor margin).

The defaults are therefore assumptions with provenance, not estimates for a specific line. §18 asks the owner whether to read the German tables.

## Appendix B: Prices and calibration, with sources

| Value | Source | Confidence |
|---|---|---|
| SAM fares 2026: adult 1.50 USD, 65+ 0.75, youth 11–18 free, day pass 3.00, 30-day pass 30.00. Free transfers only with passes or fare capping (3.00 a day in the Token Transit app). | siouxareametro.info/fares | H |
| Average fare per boarding 0.45 USD (NTD 2025), falling from 0.74 in 2023 | NTD, data.transportation.gov | H |
| Per boarding with a 3.00 daily cap gives 1.507 USD per pt trip for this demand (run 007), against 1.500 for a flat fare per trip | own computation from run 007's trips | derived |
| AAA "Your Driving Costs" 2025: operating cost (fuel, maintenance, tyres) 0.15 USD/km; fuel only 0.081 USD/km; 2026 edition 0.18 USD/km | AAA 2025 and 2026 editions | H |
| VSP car prices: Berlin v6–v7 `monetaryDistanceRate` −1.49E-4 €/m (fuel only, 2022) and a daily constant of −3.0 to −5.0 (v6) or 14.30 € × 0.2686 = −3.84 (v7); Leipzig and Lausitz −0.00025 and −13.22; Kelheim and Düsseldorf −0.0002 and −5.3; Ruhr −0.000149 and −3 | the scenarios' config files on GitHub | H |
| MATSim 2026.0 scoring: a `PersonMoneyEvent` adds amount × `marginalUtilityOfMoney`; a mode constant counts once per trip and distinct mode; a daily constant once per person, day and mode | `javap` of `ScoringFunctionsForPopulation`, `CharyparNagelLegScoring`, `CharyparNagelMoneyScoring` | H |
| Targets, update and stop rule, run times | ptopt `docs/S3-RESULTS.md`, specs SF26-D12 and SF26-D13, the study files of sf26-d13-case1 | H |
| Warm-start plans | `matsim-siouxfalls-ptopt/.claude/worktrees/av-drt-feeder/calibration/sf26-d13-stationarity/runs/000/000.output_plans.xml.gz`, read-only | H |
| `marginalUtilityOfMoney` 0.062 was estimated in AUD (Sydney, 2012) | the 2014 scenario's documentation | M |

## Appendix C: Engine facts (MATSim 2026.0)

These facts were read from the 2026.0 jars with `javap` on 2026-10-29. The full notes, with bytecode offsets, are in `docs/superpowers/research/2026-10-29-v2-engine-checks.md` and, for §8, in `2026-10-29-v2-raptor-5236-hook.md`.

**Access and egress.**
- `TransitScheduleUtils.setStopAccessTime` and `setStopEgressTime` set the facility attributes `accessTime` and `egressTime`.
- `DefaultRaptorStopFinder` adds them to the walk time, and to the walk cost at `−β_walk`, in walk-only mode. In intermodal mode it adds them as an extra `walk` leg.
- `SwissRailRaptorData` does not read them, so transfers ignore them.
- A `RaptorStopFinder` decorator cannot adjust `InitialStop`, because all its fields are package-private and it has no getters.

**Transfers.**
- The transfer time is `beeline / beelineWalkSpeed`, where `beelineWalkSpeed` already contains the beeline factor.
- `transitRouter.additionalTransferTime` acts as a *floor*, not as an addition.
- An explicit `MinimalTransferTimes` pair *replaces* that time; pairs beyond the beeline radius also become transfers.
- A same-stop entry (X→X) becomes a fallback for transfers into X in `Initial` mode.
- A pair that names a facility without route stops makes data preparation fail with a NullPointerException.

**Boarding and alighting flags.**
- `TransitRouteStop.Builder` has `allowBoarding` and `allowAlighting`; both default to true.
- Raptor checks boarding at access stops and alighting in `exploreRoute`, and checks both for transfers in `isTransferAllowed`, which only `Initial` mode calls.
- The mobsim never checks the flags.

**Mobsim.**
- `DefaultTeleportationEngine` teleports walk legs with `route.getTravelTime()`.
- `RaptorUtils.convertRouteToLegs` shortens walks between two pt legs by `transferWalkMargin` (5 s).

**Capacity in the SBB engine.**
- `SBBPassengerAccessEgress` computes the free seats as capacity − real passengers + passengers who are about to alight, and preselects up to that many candidates in FIFO order.
- `QVehicleImpl.addPassenger` refuses only beyond seats + standing room of real agents.
- There is one stop handler per vehicle, and the engine never asks it about occupancy.
- `PTPassengerAgent.getWeight()` exists but nothing uses it, so MATSim has no passenger weights to reuse.

**Routing cost per boarding.**
- `RaptorInVehicleCostCalculator.getInVehicleCost(inVehicleTime, marginalUtilityOfTravelTime_utl_s, person, vehicle, parameters, iterator)` returns the whole ride's cost from the boarding, so a constant added there counts once per boarding.
- `SwissRailRaptorModule` always binds `DefaultRaptorInVehicleCostCalculator`, which has a public no-argument constructor.
- `RaptorTransferCostCalculator` is not called for the first boarding of a trip and names a package-private type, so it is unsuitable.
