# First cable car line on Sioux Falls

[← Documentation index](README.md)

One example run of the extension on the calibrated Sioux Falls scenario (`scenarios/siouxfalls`, EPSG:26914). There
is no comparison run and no claim about the effect of the line: the example shows that the extension runs on a
realistic scenario.

## Placement

Line `L1`, three stations over 2.7 km, almost straight along y of about 4824 km (the route points are in
`scenarios/siouxfalls/cablecar.xml`):

![Line L1 with stations W, M and E on the Sioux Falls network](img/siouxfalls-line.png)

*Line L1 and its three stations on the Sioux Falls network.*

| Station | x | y | Bus stops within 300 m | Activities within 400 m |
|---|---|---|---|---|
| W | 683600 | 4823900 | 29_1 (87 m), 48_4 (60 m) | about 4,250 |
| M | 684800 | 4824150 | 29_4 (84 m), 48_1 (84 m), 50_1 (285 m), 55_3 (286 m) | about 7,670 |
| E | 686250 | 4824200 | 50_3 (100 m), 55_1 (86 m) | about 7,030 |

Sections: W-M 1,227 m (205 s), M-E 1,451 m (242 s), which is about 6 m/s.

Reasons:

- **Demand.** 32,017 of the 252,330 activities (12.7 %) lie within 500 m of the line. The cells around M and E are
  the densest of the city (more than 10,000 activities per km2), and E sits at the I-229 corridor.
- **Straight.** Two nearly collinear sections, so the straight line between the stations is a realistic alignment.
- **Walking distance.** Every station has a bus stop within 100 m, well inside
  `transitRouter.maxBeelineWalkConnectionDistance` = 300 m (checked by `SiouxFallsCablecarInputTest`).
- **A missing direct link.** Bus lines 3_r (W, M) and 4_r (E side, 50_x) both run near the corridor, but no bus line
  goes from W to E. By bus this needs a transfer and a 285 m walk near M.
- **No barrier.** The OSM street network has no barrier on this corridor: the car route between 29_1 and 55_1 is as
  long as the beeline (detour factor 1.0). The brief suggested a river or interstate crossing; this line does not
  claim one. The owner may override the placement.

Operation: both routes (`WE`, `EW`) run 06:00-20:00 with a 12 s headway, the grid example's 10-seat cabin, windows
and service time profiles (synthetic placeholders), and no sharing rule: 3,000 persons per hour and direction.

## Setup and command

`RunCablecarSiouxFalls` loads `scenarios/siouxfalls/config.xml`, adds the SBB and cable car groups
(`SBBPt.deterministicServiceModes = cablecar`, SwissRailRaptor routing), calls `CablecarSupplyBuilder.addCablecars`
and installs `SBBTransitModule`, the SBB QSim components and `CablecarModule`. No capacity learning
(`swissRailRaptor.useCapacityConstraints` stays off). Events and plans every 50 iterations, analysis files every 10
iterations and in the first and last iteration. MATSim 2026.0, JDK 25, full 100 % population (84,110 persons).

```
MAVEN_OPTS=-Xmx8g ./mvnw -o exec:java -Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarSiouxFalls \
	-Dexec.args="--output output/siouxfalls-example --iterations 100"
```

100 iterations (0 to 100), about 40 minutes (00:22-01:02) on the development machine. No exception. The log has one
harmless Guice warning (ASM cannot read the class file version of JDK 25) and the usual flow capacity warnings.

![Cable car boardings per station over the iterations](img/ridership-iterations.png)

*Cable car boardings per station over the iterations of the run.*

## Results of the last iteration (100)

Mode shares: car 55.4 %, pt 28.0 %, walk 16.6 % (all pt, bus and cable car together). 7,055 cable car boardings
(`100.cablecar_passengers.csv.gz`); no person is censored (`censored` is 0 at every station), so nobody is left
waiting at the end.

![People waiting per minute over the day at every boarding station](img/queue-day.png)

*People waiting per minute over the day at every boarding station (iteration 100).*

Station results (`100.cablecar_stations.csv`). Times in seconds, peak hour start in minutes of the day:

| Station | Route | Boardings | Alightings | Mean / median / P95 / max wait | Max queue | Peak hour start | Peak queue | LOS share A / B | LOS share in the peak hour A / B |
|---|---|---|---|---|---|---|---|---|---|
| W | WE | 448 | 0 | 0.3 / 0 / 1.3 / 3.5 | 3 | 1027 (17:07) | 3 | 1.00 / 0 | 1.00 / 0 |
| M | WE | 2,814 | 271 | 130.6 / 47.7 / 364 / 405 | 167 | 1025 (17:05) | 167 | 0.79 / 0.21 | 0.62 / 0.38 |
| M | EW | 759 | 2,745 | 1.9 / 1 / 6 / 19 | 7 | 1035 (17:15) | 7 | 1.00 / 0 | 1.00 / 0 |
| E | EW | 3,034 | 0 | 29.9 / 0.9 / 135 / 147 | 95 | 445 (07:25) | 95 | 1.00 / 0 | 1.00 / 0 |
| E | WE | 0 | 2,991 | | | | | | |
| W | EW | 0 | 1,048 | | | | | | |

![LOS shares per station and direction, whole day and peak hour, Sioux Falls example](img/los-overview.png)

*Waiting-time LOS shares at every boarding station and direction, for the whole day and the peak hour (iteration 100).*

Only A and B occur at the stations (waiting-time LOS). Area LOS at the peak: W-WE A, M-WE D, E-EW D, M-EW A
(`areaLos`; waiting areas are the placeholders of 60 m2, so the 167 and 95 waiting persons give 0.36 and 0.63 m2 per
person). The achieved peak service rate (boardings started in one minute) is 11, 26, 41 and 15 persons against the
nominal 50 per minute. The mean occupancy at departure over the whole operating day is 0.11, 0.71, 0.72 and 0.25
persons of 10 seats (`seatUtilisation` 1 to 7 %), because most cabins run nearly empty outside the peaks. The queue
at M in direction WE still holds 90 persons at the end of the peak hour and drains in 10 minutes.

By direction:

- **West to east (WE):** 3,262 boardings (448 at W, 2,814 at M). The peak hour at M starts at 17:05; the queue
  peaks at 167 persons at 17:38. Over the day the mean wait at M is 131 s and the P95 364 s (71 long trips).
- **East to west (EW):** 3,793 boardings (3,034 at E, 759 at M). The peak hour at E starts at 07:25; up to 95
  persons wait at 07:54, and the mean wait is 30 s (66 long trips). The queue at M is small.

## Why the queue builds at M

The M-WE station is the only one with waits of several minutes in this run. The boarding window limits it, not the
cabin. At M the window is 8 s (`boardingOpen` 12 to `boardingClose` 20), and the placeholder boarding profile
(triangular 1.0 / 1.4 / 2.0 s) has a mean of about 1.47 s. A cabin therefore boards about five people before the next
head no longer fits. It closes with `HEAD_DID_NOT_FIT` and leaves half empty. With a cabin every 12 s that is about 25
boardings per minute (achieved: 26), against a nominal 50. In iteration 100, 428 visits at M-WE closed with
`HEAD_DID_NOT_FIT` and only 3 with `FULL`. W and E board in 12 s windows and reach about 41 per minute (E-EW achieved
41). Whenever more than about 25 people per minute join the queue at M, it grows.

![Five consecutive cabin visits at station M during the evening queue](img/station-visit.png)

*Five consecutive cabins at M at 17:38: each boards five people in its 8 s window, and the next head waits for the
following cabin while more than 160 people queue.*

![Queue entries per minute against nominal and achieved service rate at station M](img/arrivals-capacity.png)

*Queue entries per minute (λ) against the boardings started (achieved μ) and the nominal μ at M, direction W → E.*

It is the result of one example run with placeholder parameters and not a finding about cable cars in general. A
longer boarding window at M is the obvious lever to test in a next run.

## Not claimed

No comparison run, no equilibrium (100 iterations, innovation switched off after iteration 90), no calibration of
cabin, headway or profiles (synthetic placeholders), no capacity learning.
