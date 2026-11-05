# Reference: file checks, keyed draws and validation codes

[← Documentation index](README.md)

This page has the details behind [Configuration](configuration.md): how the cable car file is read and checked, how random service times are drawn, and what every validation code means. You do not need it to run a cable car; you need it when a run stops with an error, or when you want to reproduce a draw.

## How the cable car file is read

The format has version 1. Its DTD is `cablecar_v1.dtd`, which the contrib ships in `src/main/resources/dtd/`, so it is on the classpath as `dtd/cablecar_v1.dtd`. A file declares it after the XML declaration: `<!DOCTYPE cablecar SYSTEM "cablecar_v1.dtd">`. A file that declares the DTD is checked against it, as MATSim does for its own files. The parser takes the DTD from the classpath, so no network is needed. A file without the DOCTYPE, such as a v1 file written before the DTD existed, is read as before: the reader checks its structure itself (see below). A file that declares another DTD, such as `cablecar_v2.dtd`, is rejected.

The reader throws a `CablecarFormatException` with a message that names the element, for example `unknown station 'X' in route 'AC' of line 'L1'`. It rejects:

- an unknown element or attribute, an element in the wrong parent, and elements out of order;
- a missing required attribute, and a number or integer that does not parse;
- duplicate ids: of cabin types, profiles, sharing rules, stations and lines in the file, and of sections and routes within a line;
- a reference to something that does not exist: the cabin type of a line, the stations of a section, vertex or stop, the profiles and the sharing rule of a stop;
- two consecutive stops of a route that no section of the line joins (in either direction), and a route that visits a station twice;
- a geometry that has fewer than two vertices or does not run from the `from` station to the `to` station, a station vertex with coordinates, a point vertex without `x` and `y`, and a `support` on a station vertex or a second one on a point vertex;
- profile parameters that do not belong to the type, and profiles that break the rules under [Service time profiles](configuration.md#service-time-profiles).

In a file that declares `cablecar_v1.dtd`, the DTD finds the faults of the first two items (except numbers that do not parse), an unknown profile `type`, a second geometry or support, and a geometry with fewer than two vertices before the reader does. Its message is a `CablecarFormatException` that names the file, the line and the column.

## Keyed draws

Boarding and alighting durations come from the profiles of `cablecar.xml`. A truncated profile is a conditional distribution, not a clipped one: `quantile(u) = F^-1(F(lo) + u (F(hi) - F(lo)))`, where `F` is the cumulative distribution function of the profile, `lo` and `hi` are the lower and upper end of its support after truncation, and `u` is a uniform number.

Each draw is keyed, so it does not depend on the order of events and a passenger who is retried for the next cabin keeps the same draw. Key function: let `h` be the FNV-1a 64-bit hash of the UTF-8 string `personId|legIndex|stationId|process` (`process` is `BOARDING` or `ALIGHTING`). The uniform number is `RandomSource.SPLIT_MIX_64.create(h ^ globalSeed).nextDouble()`.

- `globalSeed` is `global.randomSeed` of the config. The same seed gives the same draws regardless of the order of events. Another seed gives an independent replication.
- `legIndex` is the index of the person's current plan element, the leg being travelled.
- A draw is kept until its service is complete. Open draws are new in every iteration.


## Validation codes

The validator reports every problem with a code and a location, for example `route AC, stop B`, `profile board`, `sharingRule pairs` or `line L1, section WM`. The codes for the config groups are in [Required settings](configuration.md#required-settings). These are the codes for `cablecar.xml` and its neighbours:

| Code | Rule |
|---|---|
| `MISSING_REFERENCE` | A stop that boards has no `boardingProfile`, a stop after the first has no `alightingProfile`, or a profile, rule, cabin type or section is unknown. |
| `WINDOW_ORDER` | `0 <= alightingClose <= boardingOpen < boardingClose <= ropeCoupling` is violated, the last stop has boarding attributes, a route has fewer than two stops, or `firstDeparture` is before the first `boardingClose`. |
| `WHOLE_SECONDS` | An offset, `ropeCoupling`, `headwaySeconds`, `travelTimeSeconds`, `firstDeparture` or `lastDeparture` is not a whole second, or `lastDeparture < firstDeparture`. |
| `HEADWAY` | `headwaySeconds <= 0`, or the routes of a line have different headways (a line runs at one headway). |
| `ROUTE_DIRECTION` | Two routes of a line run in the same direction, from the same first to the same last station (a line has one route per direction). |
| `TRAVEL_TIME` | `travelTimeSeconds <= 0` on a section, or more than 1 s off the section's distance over the rope speed of the line's technology. |
| `ALIGHTING_BUDGET` | capacity x longest alighting duration > `alightingClose`. Everyone must be able to get off. |
| `BOARDING_SUPPORT` | Longest boarding duration > `boardingClose - boardingOpen`. A queue head must fit into an empty cabin. |
| `BOARDING_BUDGET` | Warning only, the run goes on: capacity x longest boarding duration > `boardingClose - boardingOpen`. A full cabin cannot board in the window. `CablecarScenarioValidator.warnings` reports it, and `CablecarSupplyBuilder.addCablecars` logs it. |
| `UNBOUNDED_PROFILE` | A gamma or lognormal profile has no truncation. |
| `NON_POSITIVE_DURATION` | The smallest possible duration of a profile is <= 0. |
| `SHARING_RULE` | `partySize < 1`, `aloneUpToQueue < 0` or `fullFromQueue <= aloneUpToQueue`; a stop references a rule with a `partySize` above the line's capacity; or a stop that does not board references a rule. |
| `START_TIME` | A defined `qsim.startTime` is after the earliest cabin arrival at the first stop of a route. The arrival is the first departure minus the boarding close (or alighting close) of that stop, as the cabins are scheduled. An undefined start time is accepted. |
| `TRUNCATION` | The truncation leaves no probability: `F(truncMax) - F(truncMin) <= 0` for a triangular, gamma, lognormal or empirical profile. A constant profile has no truncation. |
| `ACCESS_TIME` | A station has an `accessSeconds` or `egressSeconds` that is negative or not a whole second. See [Model](model.md#station-access). |
| `FARE` | Warning only, the run goes on: the surcharge is above 0, `surchargeInRouting` is on and capacity learning is on, so the surcharge stays out of routing. Wrong fare values are not a `FARE` problem: the config check refuses them, see [Pt fare](configuration.md#pt-fare). |
| `WAITING_AREA` | A waiting area or its capacity is wrong; see below. |
| `TECHNOLOGY` | A technology cannot be expanded; see below. |
| `COSTS` | The cost parameter file is wrong; see below. |
| `PROFILE_PARAMETERS` | The parameters of a distribution cannot be used; see below. |

### `WAITING_AREA`

- `waitingAreaSquareMeters` is 0 or less.
- A stop that does not board gives an area or a `waitingAreaCapacity`.
- `waitingAreaCapacity` is below 1.
- `walkInSeconds` is negative or not finite.
- `waitingAreaCapacity="auto"` comes without `waitingAreaSquareMeters` (the expansion reports this before the validator runs).
- Warning only, the run goes on: `waitingAreaCapacity` is below the cabin capacity, so a cabin can never fill. `CablecarScenarioValidator.warnings` reports it and the run logs it.

### `TECHNOLOGY`

- A technology or `basedOn` is unknown, or `basedOn` forms a cycle.
- A value that is needed is missing: capacity, headway, rope speed, rope coupling, or a profile for a window.
- A profile has no finite maximum.
- `cabins` is below 1, or `cabins` comes with a `headwaySeconds` on a route of the line.

All problems are reported together, and the same message only once. The expansion runs before the validator.

### `COSTS`

- A parameter lacks a value, unit or source, has a status other than `sourced`, `derived` or `unsourced`, or has a value that is not a number or is negative.
- A `cablecar` or `busType` block lacks a required parameter (a `cablecar` block also the inputs of its energy mode).
- The three capital shares do not add up to 1, or a lifetime is not positive.
- A `lineType` names an unknown bus type, or the price level is not `EU` or `US`.
- An element has an unknown attribute, an `energyMode` other than `physics`, `perCabinHour` or `kwPerKm`, a `regeneration` other than `true` or `false`, or regeneration is on with another mode than `physics`.

All problems are reported together. See [Costs](costs.md).

### `PROFILE_PARAMETERS`

- A triangular profile needs finite values with `min < max` and `min <= mode <= max`.
- A gamma profile needs a positive, finite `shape` and `scale`.
- A lognormal profile needs a finite `mu` and a positive, finite `sigma`.
- An empirical profile needs at least two finite points that increase in value and in probability, from probability 0 to 1.

The reader checks this for a file; the validator checks it for a specification built in code, and then skips the other checks of that profile. The message names the parameter.
