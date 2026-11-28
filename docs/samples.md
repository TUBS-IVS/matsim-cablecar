# Samples

A population sample runs a share *f* of the persons, 10 % for example, and scales the roads and the buses with it. It is much faster than the full population. A cable car cannot be scaled that way: a 6-seat cabin has no 0.6 seats. The cable car therefore keeps its real cabins, and the missing persons ride as companions. This page describes the mechanism. The results of the fidelity check, the comparison of a 10 % run with the 100 % run, are added to it later.

## Running a sample

`RunCablecar` takes the option `--sample <f>`, with *f* from 0.001 to 1. The command runs the grid example of the repository with half of its persons; the Sioux Falls study runs its samples the same way:

```
run --config scenarios/grid/config.xml --output out --iterations 0 --sample 0.5
```

The option changes five things:

| What | Change |
|---|---|
| Persons | A person stays if a keyed uniform draw is below *f*. The draw depends only on `global.randomSeed` and the person id, so it is the same in every run and does not depend on the order of the population. The kept share is *f* with the usual random spread: a population of 10,000 persons would keep about 1,000 at 0.1, and the 20 persons of the grid example about 10 at 0.5. |
| Roads | `qsim.flowCapacityFactor` and `qsim.storageCapacityFactor` are *f* (the XML parameter names; the Java getter of the first is `getFlowCapFactor`). |
| Buses | The total places of each original transit vehicle type are multiplied by *f* and rounded to the nearest integer, with at least one place for a usable vehicle. The places are split in the original proportions, with ties going to seats. At 10 %, a bus with 38 seats and 52 standing places gets 4 seats and 5 standing places. A bus with 5 of each gets one seat. |
| Cable car | `cablecar.sampleSize` is *f*. The cable car vehicle types are not touched: their capacity stays the real cabin capacity, and the companions fill it. |
| Capacity learning | Below 1, `swissRailRaptor.useCapacityConstraints` is set to false and the run logs it, because capacity learning does not support scaled vehicles and companions. A calibration passes `--config:swissRailRaptor.useCapacityConstraints=true`; this wins over the sample, and the validator then stops the run with the code `SAMPLE_SIZE`. |

Only persons are sampled. Households and per-person vehicles stay in the files; this is harmless for scenarios whose households and vehicles belong to single persons.

With `--no-cablecar`, the runner sets the same three factors. In both variants the cost table divides bus boardings, bus passenger-kilometres and fare revenue by *f*. Vehicle-kilometres, vehicle-hours and operating costs describe the actual service. `--sample 1` keeps everybody and preserves all vehicle capacities.

### Using an already sampled population in another runner

For a 10 % population with original transit vehicles, set the reporting and road capacity factors, load the scenario and prepare the vehicles once:

```java
double fraction = 0.1;
ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setSampleSize(fraction);
config.qsim().setFlowCapFactor(fraction);
config.qsim().setStorageCapFactor(fraction);
Scenario scenario = ScenarioUtils.loadScenario(config);
Cablecar.scaleTransitVehicleCapacities(scenario.getTransitVehicles(), fraction);
CablecarSupplyBuilder.addCablecars(scenario);  // for a run with a cable car
```

If the population, roads and transit vehicles are already prepared at 10 %, only set `cablecar.sampleSize` to `0.1` for reporting and cable car companions. Omit the capacity preparation. `Cablecar.install` leaves vehicle capacities as supplied. Reanalysis of a cable car run reads the prepared transit vehicles and the fraction from its saved output configuration.

## What the cable car does with it

Every real agent who joins a cable car queue brings 1/*f* − 1 companions, who queue, board, ride and alight like people. They are described in [Model](model.md#samples-below-100-), and the analysis counts them as persons ([Analysis](analysis.md)): boardings, queues, waits and loads have the scale of the full population. The validator warns if `cablecar.sampleSize` differs from `qsim.flowCapacityFactor`; `--sample` sets both, so the warning does not appear.

## The grid test

`GridSampleTest` guards the mechanism in the normal build. It runs one queue line (6-seat cabins every 12 s) with 2,000 travelers from A to B, whose departure times are uniform over 3,000 s. The demand is above the capacity of the line, so a queue of several hundred persons builds up. The test runs them once with all of them and once at *f* = 0.25 with the same seed, and compares station A of both runs:

| Figure | Tolerance |
|---|---|
| Boardings, companions included | ±10 % |
| Mean wait | ±20 % or ±5 s |
| Largest queue | ±20 % |

The tolerances are wide, because the draw of who stays is random. In the test run the two runs agree much more closely than that (1506 boardings in both, a mean wait of 386 s against 380 s, a largest queue of 510 against 486).

### Short queues at moderate load

A queue that is short at 100 % is not reproduced as well: the companions of an agent arrive in the same second, so a group of four is a batch arrival, and a batch makes waits and queues longer than the same demand arriving person by person. In a trial with a utilisation of about 0.9 the mean wait at 25 % was 24 s against 7 s at 100 %. The fidelity check of the 10 % run has to read the short queues with this in mind.
