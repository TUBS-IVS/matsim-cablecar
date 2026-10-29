# Fares, car costs and recalibration for the Sioux Falls cable car scenario - research notes (v2)

Research date: 2026-10-29. Scope: the three wishes of the owner (realistic pt prices, realistic car prices, recalibration of the
mode constants) for `C:\Users\bienzeisler\Documents\GitHub\matsim-cablecar` (MATSim 2026.0, JDK 25, scenario
`scenarios/siouxfalls/config.xml`).

No repository was edited. The sibling repository `matsim-siouxfalls-ptopt` was only read: commit
`a580ee21af6eee68424e6f3d1a6ad8014f693751` (master, 2026-10-15) through `git --no-optional-locks show`, and the run data of the
study `sf26-d13-case1` through its local worktree `matsim-siouxfalls-ptopt/.claude/worktrees/av-drt-feeder/calibration/`.
Scratch files (downloads, small Java/Python helpers) are in
`C:\Users\BIENZE~1\AppData\Local\Temp\claude\C--Users-bienzeisler-Documents-GitHub\83bc98a4-592a-4698-bba6-9ea828d81edc\scratchpad\{web,java}`.

Labels used for every finding: **[V]** read in the primary source in this session; **[D]** derived or computed by me (the formula
is given); **[S]** secondary source (news, search summary), not confirmed in a primary source; **[A]** assumption or judgement.

Contents: 0 Summary - 1 SAM fares - 2 US car costs - 3 How VSP scenarios price car and pt - 4 MATSim 2026.0 mechanics -
5 The calibration in matsim-siouxfalls-ptopt - 6 Recommendations in USD - 7 Decisions for the owner and caveats -
8 Sources - Appendix (commands, reconstructed scoring logic).

---------------------------------------------------------------------------------------------------------------------------------

## 0. Summary

| Item | Recommended value | Main basis |
|---|---|---|
| Money unit | 2026 USD, keep `marginalUtilityOfMoney` = 0.062 (value of travel time = 0.96 / 0.062 = 15.5 USD/h) | [D] The 0.062 is "utils per AUD" from Sydney (Chakirov & Fourie 2014, Tab. 8), not per USD. See 2.5 and 7. |
| Car `monetaryDistanceRate` | -0.00015 per m (= 0.15 USD/km = 24.1 cents/mile) | AAA 2025 operating cost (fuel 13.00 + maintenance, repair, tires 11.04 = 24.03 cents/mile = 0.1493 USD/km) [V]/[D]. 2026 edition: 29.04 cents/mile = 0.1804 USD/km. Fuel only (Berlin style): 0.081 USD/km. |
| Car `dailyMonetaryConstant` | 0 | [D] In this population every person makes exactly 2 trips and car is chain-based, so a daily constant D equals a per-trip constant D/2 and cannot be told apart from the car constant. VSP scenarios calibrate it down as well (3.1). |
| Parking | not modelled | Only downtown meters ($1.50/h, Mon-Sat 9-5) charge; Berlin base scenario has no parking cost either (3.4). |
| Pt fare | 1.50 USD per pt trip; one fare per trip, transfers (also bus to cable car) free; fare configurable | SAM adult fare $1.50 [V]. For this demand, "pay each boarding, capped at $3/day" (SAM fare capping) costs on average 1.507 USD per pt trip, flat per trip is 1.500 [D]. |
| Cable car | same tariff; optional `cablecarSurcharge`, default 0.00 | Cable car legs are ordinary `pt` legs (checked in the example run) [V]. |
| Implementation | small custom handler (one `PersonMoneyEvent` per pt trip) | vsp `PtFareModule` exists for 2026.0 and can do it, but pulls in the heavy vsp contrib and cannot add a line-specific surcharge (4.3). |
| Start constants for recalibration | car -0.246, pt +0.052, walk 0 | [D] analytic first guess: new constant = old constant + 0.062 x (new mean money cost per trip - old mean money cost per trip). |
| Procedure | ptopt method: chained 500-iteration runs on the 100 % population, log-ratio update with adaptive damping, stop at +-0.5 pp and selected-plan drift <= 0.3 pp, then one stationarity run | 5 and 6.3 |
| Expected effort | 3 to 6 runs of 3.3 to 5 h each (about 10 to 30 h) | ptopt: 23 to 32 s per iteration; cablecar example: 34 s per iteration [V]/[D] |

Main caveats (details in 7): (1) the money unit is AUD-2012 in the source of the parameters; (2) the shares react very strongly to
the constants (0.01 util = 0.6 min of travel time), so the analytic first guess is only a start; (3) SAM gives free transfers only
with passes or fare capping; (4) AAA 2026 states a fuel price that does not match EIA monthly data; (5) calibrate the baseline in
the same technical setup (cablecar engine, no cable car line) in which the cable car is later evaluated.

---------------------------------------------------------------------------------------------------------------------------------

## 1. Sioux Area Metro (SAM) fares, as of autumn 2026

### 1.1 Fare table [V]

Source: https://siouxareametro.info/fares, fetched 2026-10-29 with curl (HTML saved in the scratchpad `web/sam-fares.html`). The page
has no date line (footer: SAM Transit); https://www.siouxfalls.gov/resident-services/sam/fares-passes redirects to it (HTTP 302).

| Category | Single ride | 1-day pass | 30-day pass |
|---|---|---|---|
| Adult | $1.50 | $3.00 | $30.00 |
| Elderly (over 65), persons with disabilities, Medicare cardholders (eligibility card) | $0.75 | $1.50 | $15.00 (elderly and disabled) |
| Veterans (approved ID) | free | | |
| Youth 11-18 with school ID or SAM Freedom Pass | free | | |
| Children 10 and under (under 10 with an adult) | free | | |
| Paratransit | $2.50 | | |

- The table heading is "Bus & SAM On Demand passes": the same fares apply to the on-demand service (SAM On Demand).
- A **7-day pass** is mentioned in the transfer and the fare-capping text and in the Token Transit listing, but the current official
  page gives **no price** for it. A search-engine summary of an older, undated city page listed 7-day $12.50 and 10-ride $10.50 [S];
  I could not confirm that on the current page.
- An older news item (Yahoo, undated) said children 6-10 pay $0.75 and everyone 11 and up $1.50 [S]. The current official page
  says youth 11-18 ride free; treat the news item as outdated.
- Temporary waivers in 2026 [S]: "Summer Fridays" (free fixed-route and paratransit rides every Friday, 2026-05-22 to 2026-09-04;
  SAM On Demand not included; Dakota News Now 2026-05-20, https://www.dakotanewsnow.com/2026/05/20/summer-fridays-return-sioux-falls-buses/)
  and cold-weather fare waivers. They push the realised average fare down (1.4).

### 1.2 Transfer rules [V]

Verbatim from https://siouxareametro.info/fares (section "Transfers"):

> "Transferring between two buses or between bus and SAM On Demand trips is free when using a 1-day, 7-Day, or 30-day pass.
> Otherwise riders must pay for each leg of their journey."

- A transfer is therefore **not free on a single-ride fare** (cash or 1-ride ticket). No time window is stated anywhere on the page.
- Token Transit listing (https://tokentransit.com/agency/siouxareametrosd, fetched 2026-10-29): "1-Ride: Valid for one regular ride.
  Ticket will display for 10 minutes." So a 1-ride ticket is not a transfer ticket either. "1-Day passes are valid for unlimited
  use until midnight on the day of activation"; 7-Day and 30-Day passes run 7 or 30 consecutive days.
- **Fare capping** (Token Transit app only) [V]: tickets bought in a day, week or 30-day period are upgraded to the pass once their
  sum reaches the pass price. The page's example: four 1-ride tickets at $1.50; on activating the third the rider is upgraded to the
  $3 day pass and refunded $1.50. So the cap is effectively **$3.00 per day** (two single fares).
- A 30-day pass at $30 is $1.00 per calendar day (about $1.40 per working day) with zero marginal fare per ride [D].

### 1.3 Average fare per boarding, NTD [V]

Source: FTA National Transit Database, dataset "2022 - 2025 NTD Annual Data - Metrics" on data.transportation.gov
(`https://data.transportation.gov/resource/ekg5-frzt.json`, filter `upper(agency) like '%SIOUX FALLS%'`; dataset updated 2026-10-16;
query run 2026-10-29). Agency: City of Sioux Falls, dba Sioux Area Metro, NTD ID 80002, urbanized area Sioux Falls SD.

| Report year | Mode | Unlinked passenger trips (UPT) | Fare revenues earned | Fare revenue per UPT | Operating expenses | Fare revenue / expenses |
|---|---|---:|---:|---:|---:|---:|
| 2025 | MB (fixed-route bus) | 573,421 | $257,312 | **$0.4487** | $7,296,417 | 3.5 % |
| 2024 | MB | 496,460 | $256,102 | $0.52 | $7,216,243 | 3.5 % |
| 2023 | MB | 499,713 | $369,203 | $0.74 | $6,295,106 | 5.9 % |
| 2025 | DR (demand response: paratransit and, presumably, SAM On Demand) | 128,005 | $171,542 | $1.34 | $5,101,342 | 3.4 % |

- Latest NTD year available on 2026-10-29: **2025**. The realised fare per boarding on the fixed-route bus is **$0.45**, about 30 %
  of the $1.50 adult fare (free youth and veteran rides, half fares, passes, waivers). It fell from $0.74 (2023) to $0.45 (2025).
- UPT counts boardings, so a transfer counts twice. In the calibrated model state there are 1.206 boardings per pt trip (5.7),
  which would give about 0.45 x 1.206 = **$0.54 per linked trip** if the real transfer rate were the same [D, assumption on the
  transfer rate].
- Cross-check [S]: Wikipedia (infobox, citing APTA) gives 559,400 annual riders for 2025 and 1,800 weekday riders in Q2 2026.

### 1.4 Who the model agents are

Computed from `matsim-cablecar/scenarios/siouxfalls/population.xml.gz` and `007.output_trips.csv.gz` [D]: ages 16 to 95 (no
children), 80.6 % aged 19-64, 16.1 % aged 65 and over, 3.3 % aged 18 or younger. Among the pt trips of the calibrated run 007:
75.1 % adults, 19.6 % aged 65+, 5.3 % aged 18 or younger. With adult $1.50, 65+ $0.75 and youth free the population-weighted fare
is **$1.274 per pt trip**. The NTD average ($0.45 per boarding) is lower because real SAM riders include many free riders (school
students, veterans) who are not in this 16+ population.

### 1.5 Recommendation for the model [A]/[D]

1. **Fare:** 1.50 USD per pt trip, configurable (`ptFarePerTrip`). It is the adult single fare and the posted price a car driver
   compares with.
2. **Transfers:** one fare per pt trip. A trip is everything between two real activities, so a bus-bus or bus-cable car transfer
   costs nothing extra. Justification, computed on the pt trips of the calibrated run 007 (44,494 trips, 22,946 pt users, 94 % of
   them use pt on both trips of the day):

   | Fare rule | Average cost per pt trip |
   |---|---:|
   | flat 1.50 per trip, transfers free | 1.500 |
   | 1.50 per boarding, no cap | 1.810 |
   | 1.50 per boarding, capped at 3.00 per person and day (SAM fare capping) | **1.507** |
   | effective NTD 2025 average (0.4487 per boarding x 1.206) | 0.541 |
   | population-weighted adult/senior/youth fares, flat per trip | 1.274 |

   Every person makes exactly two trips a day, so a pt user pays at most $3.00 under fare capping; anyone with three or more boardings
   (a transfer on one of the two trips) reaches the cap. The flat per-trip rule reproduces the capped economics within 0.5 %. The
   stationarity run gives the same numbers (1.500 / 1.808 / 1.507).
3. **Sensitivity runs** (policy experiments with fixed constants): 0.75 (senior/half fare), 0.54 (NTD effective) and 1.81 (every
   boarding paid, no cap) show how much of the cable car demand depends on the price.
4. **Behavioural transfer penalty** is a different knob: `utilityOfLineSwitch` (0.0 in the config; Berlin v7 uses -1.0). It is not
   part of the fare.
5. Optional later extension: `reducedFareFactor` by age (65+ 0.5, 18- 0.0) through the person attribute `age`.

---------------------------------------------------------------------------------------------------------------------------------

## 2. US car costs

### 2.1 AAA "Your Driving Costs" 2025 [V]

Primary sources (read from the PDFs, text extracted with pypdf, 2026-10-29):
brochure https://newsroom.aaa.com/wp-content/uploads/2025/09/AAA-Brochure-Your-Driving-Cost-9.2025.pdf (3 pages),
fact sheet https://newsroom.aaa.com/wp-content/uploads/2025/09/UPDATE-AAA-Fact-Sheet-Your-Driving-Cost-9.2025-1.pdf,
press release https://newsroom.aaa.com/2025/09/aaa-new-vehicle-costs-drop-to-11577/ (2025-09-16).
Basis: new vehicles, 5 years and 75,000 miles, 9 vehicle categories x 5 models, fuel price $3.151/gallon (12 months to May 2025).

Operating costs per mile (what varies with distance):

| Category | Fuel | Maintenance, repair and tires | Operating total |
|---|---:|---:|---:|
| **2025 weighted average** | **13.00 c** | **11.04 c** | **24.03 c** |
| Small sedan | 9.90 | 10.23 | 20.13 |
| Medium sedan | 11.13 | 11.91 | 23.03 |
| Subcompact SUV | 12.12 | 10.79 | 22.91 |
| Compact SUV (FWD) | 11.43 | 11.64 | 23.07 |
| Medium SUV (4WD) | 14.65 | 11.79 | 26.44 |
| Midsize pickup | 16.79 | 11.44 | 28.23 |
| Half-ton pickup | 17.84 | 11.36 | 29.20 |
| Hybrid | 8.55 | 9.75 | 18.29 |
| Electric | 5.07 | 10.07 | 15.13 |

"Maintenance, Repair & Tires" is defined in the fact sheet as routine maintenance, a comprehensive extended warranty, repairs of
wear items and one set of replacement tires. (The brochure labels the same column "maintenance".)

Fixed (ownership) costs per year, weighted average at 15,000 miles/year:

| Item | Per year |
|---|---:|
| Full-coverage insurance | $1,694 |
| License, registration, taxes | $813 |
| Depreciation | $4,334 |
| Finance charges | $1,131 |
| **Ownership total** | **$7,973** ($21.84 per day) |

Totals: $11,577 per year at 15,000 miles/year = **$0.7718 per mile** ($0.9995 at 10k, $0.6610 at 20k miles/year).

### 2.2 AAA 2026 edition (published September 2026) [V]

Sources: https://newsroom.aaa.com/wp-content/uploads/2026/09/8-YDC-Brochure_2026-1.pdf,
https://newsroom.aaa.com/wp-content/uploads/2026/09/AAA_YDC-Fact-Sheet_2026.pdf,
press release https://newsroom.aaa.com/2026/09/aaa-new-vehicle-ownership-costs-hit-12863-annually/.
Basis: 7 vehicle categories (2025: 9) [V], fuel $4.152/gallon "12 months to May 2026" [V]. Press coverage says AAA cautions that
the two years are not directly comparable because the method changed (hybrids and EVs now sit inside the categories) [S].

| | Fuel | Maintenance, repair, tires | Operating total | Insurance | Lic./reg./taxes | Depreciation | Finance | Ownership total | Total per mile at 15k mi/yr |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 2026 weighted average | 17.32 c/mi | 11.73 c/mi | 29.04 c/mi | $2,098 | $802 | $4,422 | $1,184 | $8,506 ($23.31/day) | $12,863 per year = $0.8575/mi |

The task asked for 2025; the 2026 numbers are given because the scenario is a "2026" scenario and the fuel price rose.
Caveat [D]: EIA monthly US regular gasoline (https://www.eia.gov/dnav/pet/hist/LeafHandler.ashx?n=PET&s=EMM_EPMR_PTE_NUS_DPG&f=M,
fetched 2026-10-29) averages about **$3.29** for June 2025 to May 2026 (2025-12: 2.894, 2026-01: 2.809, 2026-03: 3.638, 2026-04: 4.103,
2026-05: 4.479) and was $4.31 in 2026-10. AAA's "$4.152 average of 12 months" therefore looks like a spring-2026 spot level, not a
12-month mean. The resulting 17.3 c/mile is still close to what October 2026 prices give (13.00 c x 4.31 / 3.151 = 17.8 c/mile).

### 2.3 IRS standard mileage rate (business) [V]

| Period | Rate | Of which depreciation | Source |
|---|---:|---:|---|
| 2025 | 70.0 c/mile | 33 c | Notice 2025-5 (superseded); IRS news IR-2025-128 says 2026 is "up 2.5 cents"; Notice 2026-10 section 4 gives 33 c for 2025 |
| 2026-01-01 to 2026-06-30 | 72.5 c/mile | 35 c | Notice 2026-10, sections 3 and 4, https://www.irs.gov/pub/irs-drop/n-26-10.pdf ; IR-2025-128 (2025-12-29), https://www.irs.gov/newsroom/irs-sets-2026-business-standard-mileage-rate-at-725-cents-per-mile-up-25-cents |
| from 2026-07-01 | **76.0 c/mile** | not stated | Announcement 2026-11, Internal Revenue Bulletin 2026-29, https://www.irs.gov/irb/2026-29_IRB ("results from recent increases in the price of fuel"); medical and moving 23.5 c |

The IRS rate is an all-in business reimbursement (fixed plus variable costs); it is not the marginal cost of one more trip.

### 2.4 Conversion to USD per km [D]

1 mile = 1.609344 km, USD/km = cents per mile / 160.9344.

| Quantity | Cents/mile | USD/km | USD/m (config unit) |
|---|---:|---:|---:|
| AAA 2025 fuel | 13.00 | 0.0808 | 0.0000808 |
| AAA 2025 maintenance, repair, tires | 11.04 | 0.0686 | 0.0000686 |
| **AAA 2025 operating (fuel + maintenance + tires)** | **24.03** | **0.1493** | **0.0001493** |
| AAA 2025 total incl. ownership at 15k mi/yr | 77.18 | 0.4796 | 0.000480 |
| AAA 2026 fuel | 17.32 | 0.1076 | 0.0001076 |
| AAA 2026 maintenance, repair, tires | 11.73 | 0.0729 | 0.0000729 |
| **AAA 2026 operating** | **29.04** | **0.1804** | **0.0001804** |
| AAA 2026 total incl. ownership at 15k mi/yr | 85.75 | 0.5328 | 0.000533 |
| IRS 2025 | 70.0 | 0.4350 | 0.000435 |
| IRS 2026 H1 | 72.5 | 0.4505 | 0.000450 |
| IRS 2026 H2 | 76.0 | 0.4722 | 0.000472 |
| Current scenario config (`monetaryDistanceRate` -0.0004) | 64.4 | **0.4000** | 0.000400 |

Fixed costs per day [D]: AAA 2025 $7,973 / 365 = $21.84; AAA 2026 $8,506 / 365 = $23.30. With Berlin v7's fixed-cost perception factor
0.268622 (3.1) this is $5.87 (2025) or $6.26 (2026) per car-using day.

### 2.5 Where the current config sits, and what "per USD" means

- `scenarios/siouxfalls/config.xml` L71 `marginalUtilityOfMoney` 0.062, L72 `performing` 0.96, L82 car `monetaryDistanceRate` -0.0004,
  L87 pt `monetaryDistanceRate` 0.0, L81 car `constant` -0.19211930109292855, L89 pt `constant` -0.04074454530231969 [V].
- The 2014 values come from Chakirov & Fourie (2014), "Enriched Sioux Falls Scenario with Dynamic and Disaggregate Demand",
  Arbeitsberichte Verkehrs- und Raumplanung 978, IVT ETH Zurich, https://ethz.ch/content/dam/ethz/special-interest/baug/ivt/ivt-dam/vpl/reports/901-1000/ab978.pdf
  (read 2026-10-29, pages 26-29) [V]:
  - footnote 1: "all monetary values ($) in this paper are stated in Australian Dollar (AUS). 1 AUD = 0.88 USD (21.01.2014)";
  - Table 8: marginal utility of money -0.062 utils/$ (AUD), performing +0.96 utils/h (the activity-based adjustment of the
    Sydney estimates of Tirachini, Hensher and Rose 2012);
  - Table 9, Sioux Falls column: pt fare 2 $, car cost 0.4 $/km, parking 6 $/trip; the car constant -0.562 represents 10 min of
    parking access/egress plus the parking cost (the text says "$61 per trip", Table 9 says 6; the sum -1.14 x 10/60 - 0.062 x 6 =
    -0.562 confirms 6). In the paper the pt constant is 0; the 2014 config has -0.124 = 2 AUD x 0.062, i.e. the flat fare folded
    into the constant (derived in the sibling note `docs/research/2026-09-25-av-feeder/D1-literature-scoring.md` L20 and L105-107);
  - Table 10 (relaxed state after 3000 iterations, 5 seeds), Case 1: car 63.90 %, bus 26.42 %, walk 9.68 % (std 0.035 / 0.056 /
    0.039 %).
- Consequences: (a) the money unit of the scenario is AUD of 2012/2014, so "0.062 per USD" is a re-interpretation; (b) the current
  car rate of 0.4 money units per km is 2.7 times the AAA 2025 operating cost and about 83 % of the all-in AAA cost per km; (c) after
  the recalibrations SF26-D12/D13 the constants are fitted residuals, no longer "parking" or "fare" constants; (d) the value of
  travel time implied by the model is 0.96 / 0.062 = 15.48 money units per hour, a 1.50 fare equals 5.8 min of time, 0.01 util equals
  0.63 min [D].

---------------------------------------------------------------------------------------------------------------------------------

## 3. How VSP's MATSim scenarios price car and pt

All files fetched from GitHub raw on 2026-10-29. Line numbers refer to the files at the commit named.

### 3.1 matsim-berlin (branch `release/v7` @ `a6e466c68f94`, 2026-06-12; tags dated via the GitHub API)

| Version (tag date) | File | `marginalUtilityOfMoney` | `performing` | Car `monetaryDistanceRate` (per m) | Car `dailyMonetaryConstant` | Pt `dailyMonetaryConstant` | Ride `monetaryDistanceRate` |
|---|---|---:|---:|---:|---:|---:|---:|
| v6.0 (2024-02-20) | `input/v6.0/berlin-v6.0.config.xml` L109-146 (module `planCalcScore`) | 1.0 | 6.88 | -1.49E-4 | -3.0 | -3.0 | -1.49E-4 |
| v6.1 (2024-04-17) | `input/v6.1/berlin-v6.1.config.xml` L110-147 | 1.0 | 6.88 | -1.49E-4 | -3.0 | -3.0 | -1.49E-4 |
| v6.2 (2024-07-01) | `input/v6.2/berlin-v6.2.config.xml` L111-148 | 1.0 | 6.88 | -1.49E-4 | -5.0 | -3.0 | -1.49E-4 |
| v6.3 (2024-07-09) | `input/v6.3/berlin-v6.3.config.xml` L110-147 | 1.0 | 6.88 | -1.49E-4 | -5.0 | -3.0 | -1.49E-4 |
| v6.4 (2025-01-13) | `input/v6.4/berlin-v6.4.config.xml` L110-147 | 1.0 | 6.88 | -1.49E-4 | -5.0 | -3.0 | -1.49E-4 |
| v7.0 (2026-04-15) | `input/v7.0/berlin-v7.0.config.xml` L114-160 | **0.397322** | **5.501071** | -1.49E-4 | -3.8412946 | -0.805866 | -1.49E-4 |
| v7.1 (2026-06-10; v7.1.1 2026-06-12) | `input/v7.1/berlin-v7.1-10pct.config.xml` L114-160 | 0.397322 | 5.501071 | -1.49E-4 | -3.8412946 | -0.805866 | -1.49E-4 |

Documented rationale, verbatim from the config comments and `input/v7.0/mode_params_estimated.yaml`:

- **Car distance rate** (all versions): "only petrol price 2022, other cost components were excluded". Header comment of v6.x:
  "car prices 2012->2022: inflation (110.2-91.7)/91.7 = 0.2017448 Euro/m: 0.000124*(1+0.2017448) = 0.00014901635". So 0.149 EUR/km
  is fuel cost only, inflation-adjusted.
- **Car daily constant, v6.x**: "result of the calibration, lower than full vehicle ownership cost which gave too unattractive car
  mode in calibration" (-3.0, later -5.0). It is a calibrated fixed cost, deliberately below the true ownership cost.
- **Car daily constant, v7**: comment "14.90 EUR * 0.268622 (fixed cost perception)"; the value -3.8412946 equals **14.30** x 0.268622
  and the estimation file says "# 14.30 * 0.268622", so the comment's 14.90 is a typo [D]. 0.268622 is the estimated
  "BETA_CAR_PRICE_PERCEPTION" of the mixed logit model (yaml, lines with "Results for model
  trip_choice_performing_exp_income_util_money_car_price_perception_pt_price_perception"): the fixed costs (car 14.30, pt 3.00 EUR
  per day) are felt at about 27 %. The distance rate in the config carries no such factor (1.49E-4 is the unscaled 0.149 EUR/km).
- **Pt**: no fare per trip or per km. `dailyMonetaryConstant` represents the ticket cost per day: "2022: 4-trips AB 10Euro -> 2.5
  Eu/trip. yearly 761 Eu / 250 days = 3.04 Eu/day" (v6.x, -3.0); v7: "~ 3.00 Eu/day", "(fixed cost perception) 0.268622 * 3.00" =
  -0.805866.
- **Ride**: same distance rate as car (-1.49E-4); v6.x `marginalUtilityOfTraveling` -6.88 = "alpha*beta_performing" with alpha = 1
  ("alpha*car_monetaryDistanceRate"); v7: -4.442946 "Result of estimation"; no daily constant.
- **marginalUtilityOfMoney / performing, v7**: "All parameters in this section are based on estimated MXL model", taste variation by
  income (`incomeExponent` 0.275502). `utilityOfLineSwitch` -1 (L116). v7.1 adds a `bus` mode parameter set with constant
  -0.164051 "Constant added to pt legs that use a bus. (Scoring for the whole pt trip still applies)" (L180-185).
- Walk: constant 0, distance and travel-time terms 0 (v6/v7).

### 3.2 Other VSP scenarios

| Scenario (version, file, commit date) | `marginalUtilityOfMoney` / `performing` | Car rate (per m) | Car daily | Pt | Comment in the file |
|---|---|---:|---:|---|---|
| matsim-leipzig `input/v1.3/leipzig-v1.3.1-10pct.config.xml` L153-199 (main @ 18c6b02, 2025-04-29) | default 1.0 / 6.67 ("Inflation adjusted") | -0.00025 | -13.22 | no price in `modeParams`; fare by `LeipzigPtFareModule` (min fare 2.00, 2.471 + 0.00018 per m up to 50 km, 18.90 beyond, upper bound factor 1.5) | none for the numbers |
| matsim-kelheim `input/v3.1/kelheim-v3.1-config.xml` L168-195 (master @ d9135c6, 2025-11-26) | default / default | -2.0E-4 | -5.3 | fare by vsp `PtFareModule` in `RunKelheimScenario.java` L216-236, L297: min fare 2.0, <= 50 km 1.6 + 0.00017 per m, beyond 30 + 0.00025 per m, upper bound 1.5 | "mode ASCs come from auto-calibration" |
| matsim-lausitz `input/v2024.2/lausitz-v2024.2-25pct.config.xml` L182-201 (main @ b45d8f4, 2026-01-12) | default / default | -0.00025 | -13.22 | `dailyMonetaryConstant` 0.0 in the config; fares by vsp `PtFareModule` in `src/main/java/org/matsim/run/scenarios/LausitzScenario.java` L163-200 and L250 (fare-zone calculator "VVO Tarifzone 20" from a shapefile, then the Deutschlandtarif distance fare divided by an inflation factor 1.16 to 2021 prices); `PtAndDrtFareModule` in the DRT variant | "the cost values come from: [Google spreadsheet link]"; code comment: "car cost in this scenario is projected to 2021. Hence, we deflate the pt cost to 2021" |
| matsim-duesseldorf `scenarios/input/duesseldorf-v1.0-1pct.config.xml` L145-165 (master @ 7429a2b, 2024-04-26) | 0.6 / 6.0 | -0.0002 | -5.3 | `dailyMonetaryConstant` -2.3 | none |
| matsim-metropole-ruhr `scenarios/metropole-ruhr-v2024.2/input/metropole-ruhr-v2024.2-10pct.config.xml` L137-162 (master @ f8b8711, 2026-05-13) | 1.0 / 6.00 | -0.000149 | -3 | `dailyMonetaryConstant` -2.35 ("49 EUR Ticket") | "We use -3 to fit the approximate value for Berlin" |

Patterns [D]:

1. **Variable car cost** is a distance rate between 0.149 EUR/km (fuel only: Berlin, Ruhr) and 0.25 EUR/km (Leipzig, Lausitz).
   The marginal cost concept is used; the full ownership cost is not put on the kilometre.
2. **Fixed car cost** is a `dailyMonetaryConstant` that is calibrated or scaled down: 3 to 5 EUR (Berlin v6, Ruhr, Kelheim,
   Düsseldorf), 13.22 EUR (Leipzig, Lausitz), 14.30 x 0.2686 = 3.84 (Berlin v7).
3. **Pt price** comes in two forms: (A) a daily constant = ticket price per day of use (Berlin 3.0, Düsseldorf 2.3, Ruhr 2.35),
   so riders face no price per trip; (B) the vsp `PtFareModule` with a fare per trip (distance-based, or fare zones) and an upper
   bound factor 1.5 (Kelheim `RunKelheimScenario.java` L297; Leipzig's own `LeipzigPtFareModule`, `LeipzigScenario.java` L292;
   Lausitz `LausitzScenario.java` L250). In case (B) the module zeroes the pt `dailyMonetaryConstant` and distance utility so that
   nothing is counted twice (4.3).
4. **Price year:** Lausitz keeps car and pt prices in one price year (both deflated to 2021). Berlin v6 inflates the car rate from
   2012 to 2022 and uses 2022 ticket prices. Lausitz and Berlin v7 also scale the value of money by income
   (`IncomeDependentUtilityOfMoneyPersonScoringParameters`, `LausitzScenario.java` L251; `incomeExponent` in Berlin v7); the Sioux Falls
   population has no income attribute (it has `age`, `carAvail`, `employed`, `sex`).
5. The Sioux Falls scenario of this project has neither a pt price nor a realistic car price in money terms (car 0.4 AUD/km,
   pt free), and the recalibrated constants hide everything else.

### 3.3 Meaning of `dailyMonetaryConstant` in MATSim 2026.0 scoring [V]/[D]

From `ScoringConfigGroup$ModeParams` strings in `matsim-2026.0.jar`: "dailyMonetaryConstant: [unit_of_money/day] Fixed cost of mode,
per day"; "monetaryDistanceRate: [unit_of_money/m] conversion of distance into money. Normally negative"; "constant: [utils]
alternative-specific constant. Normally per trip, but that is probably buggy for multi-leg trips".

From `javap -c -p` of `CharyparNagelLegScoring` (reconstructed logic, not copied source; 4.2):

- the scoring function of one person lives for one iteration (one simulated day); it keeps a set of modes that already paid their
  daily constant (`modesAlreadyConsideredForDailyConstants`, an instance field);
- for every leg: if the leg mode is not yet in that set, add it and charge `dailyUtilityConstant + dailyMonetaryConstant x
  marginalUtilityOfMoney`; otherwise 0;
- so the daily constant is **charged once per person and day for each leg mode that appears at least once**, independent of the
  number of legs or trips. For `pt` it is charged when any leg has mode `pt`; for `walk` it would be charged to every person who
  walks or uses pt with walk access (access and egress legs have mode `walk`), so `walk` must keep 0.

### 3.4 Parking in the VSP scenarios [V] (GitHub code search "parking", 2026-10-29, default branches)

| Scenario | Parking | Evidence |
|---|---|---|
| Berlin (base v6/v7) | not modelled; the car daily constant is the only fixed cost. Experimental branch `6.4_withParking` (66 commits ahead; `OpenBerlinWithParking`, parking-per-link CSVs, `ParkingDashboard`) | code search finds parking only in facility extractors; branch diff via GitHub compare API |
| Leipzig | optional, `--parking` (default false): `ParkingCostConfigGroup` link attributes, own `TimeRestrictedParkingCostHandler` emitting `PersonMoneyEvent`s ("residential parking" once per day, "non-residential parking" from hourly rates with daily maximum and fine), parking-aware routing and subtour mode choice | `LeipzigScenario.java` L86-93, L259-263, L304-316; `TimeRestrictedParkingCostHandler.java` |
| Metropole Ruhr | yes: `ParkingCostModule` (package `playground.vsp.simpleParkingCostHandler`, in vsp 2026.0) with link attributes for first hour, extra hour, daily maximum, maximum duration, fine, residential fee; `accessEgressModeToLinkPlusTimeConstant` "to model parking search traffic" | `MetropoleRuhrScenario.java` L238-251, L374-375 |
| Kelheim, Lausitz, Düsseldorf | no hits for "parking" in code | search returned no files |

So parking is modelled only where a parking cost data set exists per link; it is always money events from link attributes, not part of
`modeParams`. The handler classes `ParkingCostHandler`, `ParkingCostConfigGroup`, `ParkingCostModule` exist in matsim-libs 2026.0
(`contribs/vsp/src/main/java/playground/vsp/simpleParkingCostHandler/`).

Sioux Falls parking facts [V]: downtown meters $1.50 per hour, enforced Monday to Saturday 9 a.m. to 5 p.m.; city ramps and lots free
after 5 p.m. on weekdays and all weekend (https://www.siouxfalls.gov/parking, page footer 2026). About 2,900 leased spaces (city
page). A proposal of October 2026 would allow up to $2 per hour and halve the Bus Depot and Mural ramp rates to 75 cents (Dakota News
Now, 2026-10-07; adoption not confirmed) [S].

---------------------------------------------------------------------------------------------------------------------------------

## 4. MATSim 2026.0 mechanics (jar `~/.m2/repository/org/matsim/matsim/2026.0/matsim-2026.0.jar`, JDK 25.0.4.1 `javap`)

### 4.1 (a) How a `PersonMoneyEvent` enters the score [V]

1. `org.matsim.core.scoring.ScoringFunctionsForPopulation.handleEvent(Event)` is an event handler. For every event that implements
   `HasPersonId` (`PersonMoneyEvent` does) it fetches the person's scoring function and branches: `PersonStuckEvent` ->
   `agentStuck(time)`; **`PersonMoneyEvent` -> `scoringFunction.addMoney(event.getAmount())`**; `PersonScoreEvent` ->
   `addScore(amount)`; then it forwards the event to `scoringFunction.handleEvent` (arbitrary-event scoring).
2. `SumScoringFunction.addMoney` calls every registered `MoneyScoring`. `CharyparNagelScoringFunctionFactory` registers
   `CharyparNagelActivityScoring`, `CharyparNagelLegScoring` (a `TripScoring`, constructed with `transit.transitModes`),
   `CharyparNagelMoneyScoring`, `CharyparNagelAgentStuckScoring` and `ScoreEventScoring`.
3. `CharyparNagelMoneyScoring`: `addMoney(a)` does `price += a`; `getScore()` returns **`price x marginalUtilityOfMoney`**
   (`scoring.scoringParameters.marginalUtilityOfMoney`).
4. Sign: negative amount = cost. `new PersonMoneyEvent(double time, Id<Person> personId, double amount, String purpose, String
   transactionPartner, String reference)`; purpose, partner and reference are for analysis only. The event time does not matter for
   the score (the score only sums the amounts). The vsp upper-bound handler emits its refund after the mobsim; I did not test how
   that interacts with the order of the after-mobsim listeners (Kelheim and Lausitz run `PtFareModule`, Leipzig an own module with the
   same upper-bound handler, all with the bound switched on).
5. The same `marginalUtilityOfMoney` multiplies `monetaryDistanceRate` x distance (in `CharyparNagelLegScoring`) and
   `dailyMonetaryConstant`. All money in the model is therefore in one unit.

### 4.2 (b) Mode constants: per trip, once per distinct mode [V]

- `ScoringFunctionsForPopulation.callTripScoring` runs when a real activity starts; it builds the experienced plan since the last real
  activity, calls `TripStructureUtils.getTrips(plan)` and `scoringFunction.handleTrip(trip)` for each trip. Stage activities such as
  "pt interaction" do not end a trip.
- `CharyparNagelLegScoring.handleTrip(trip)`: a local set `modesAlreadyConsideredForTripConstants` is created **per trip**. For each
  leg the score is `travel time x marginalUtilityOfTraveling + distance x (marginalUtilityOfDistance + monetaryDistanceRate x
  marginalUtilityOfMoney) + waiting (pt) + calcTripConstant + calcDailyConstant + calcLineSwitch`. `calcTripConstant` returns the
  mode `constant` for the first leg of each distinct mode string in the trip and 0 for later legs of that mode.
- **A multi-leg pt trip (walk-pt-walk-pt-walk) pays the `pt` constant once** (and the `walk` constant once; transit_walk and
  non_network_walk fall back to the `walk` parameters). The number of boardings does not matter. This holds for bus-cable car trips
  because all transit legs carry the leg mode `pt` (checked in `output_legs.csv.zst` of the cablecar example: leg modes car 94,996,
  pt 56,370, walk 319,586; `cc_L1` legs 3,997, all mode `pt`).
- `calcLineSwitch`: for legs whose mode is in `transit.transitModes` ({pt, bus} in this config), the second and later such legs of
  a trip add `utilityOfLineSwitch` (0.0 here).
- `calcWaitScore` (pt, `PassengerRoute`): (boarding time - departure time) x (`waitingPt` - `marginalUtilityOfTraveling` of the leg
  mode), i.e. -0.18 util/h here.
- A leg mode without `modeParams` throws `IllegalStateException` (only `transit_walk` and `non_network_walk` fall back to `walk`).

### 4.3 (c) The vsp pt fare module for 2026.0 [V]

- **Exists:** `org.matsim.contrib.vsp.pt.fare.*` in matsim-libs tag `2026.0`
  (`contribs/vsp/src/main/java/org/matsim/contrib/vsp/pt/fare/`: `PtFareModule`, `PtFareConfigGroup`, `PtFareParams`,
  `DistanceBasedPtFareParams` (+ nested `DistanceClassLinearFareFunctionParams`), `DistanceBasedPtFareCalculator`,
  `FareZoneBasedPtFareParams`/`Calculator`, `ChainedPtFareCalculator`, `ChainedPtFareHandler`, `PtFareHandler`,
  `PtFareUpperBoundHandler`, `PtTripWithDistanceBasedFareEstimator`). The artifact `org.matsim.contrib:vsp:2026.0` is on
  `repo.matsim.org` (jar and pom answer HTTP 200 on 2026-10-29); the local `~/.m2` only has `vsp/2025.0-PR3552`, so a build
  would download it.
- **Behaviour** (source read at tag 2026.0): `PtFareModule.install()` first sets the `pt` mode's `dailyMonetaryConstant` and
  `marginalUtilityOfDistance` to 0 (and needs a `pt` modeParams entry; `monetaryDistanceRate` is left alone), builds the calculators
  from `PtFareConfigGroup` (module name `ptFare`) ordered by the unique `order`, and binds `ChainedPtFareHandler`.
  `ChainedPtFareHandler` remembers the coordinate of the first "pt interaction" activity start of a trip as origin and keeps the
  latest one as destination; **at the next real activity start it emits exactly one `PersonMoneyEvent(-fare, purpose "pt fare",
  transactionPartner)` for the whole trip**. Transfers inside the trip are free. The fare comes from the Euclidean distance origin
  to destination through a calculator; `orElseThrow()` fails if no calculator answers.
- **Flat fare with free transfers:** one `ptFareCalculationDistanceBased` set with one `distanceClassLinearFare`: `maxDistance`
  large, `fareSlope` 0, `fareIntercept` 1.5, `minFare` 0. Sketch (parameter names from the 2026.0 sources; not run, I did not
  execute any downloaded jar):

  ```xml
  <module name="ptFare">
    <param name="applyUpperBound" value="true"/>   <!-- default is true -->
    <param name="upperBoundFactor" value="2.0"/>   <!-- default 1.5; 2.0 = SAM 1-day pass (2 x 1.50 = 3.00) -->
    <parameterset type="ptFareCalculationDistanceBased">
      <param name="minFare" value="0.0"/>
      <param name="order" value="1"/>
      <param name="transactionPartner" value="Sioux Area Metro"/>
      <parameterset type="distanceClassLinearFare">
        <param name="maxDistance" value="1.0E9"/>
        <param name="fareSlope" value="0.0"/>
        <param name="fareIntercept" value="1.5"/>
      </parameterset>
    </parameterset>
  </module>
  ```
  and `controler.addOverridingModule(new PtFareModule())` (Kelheim installs it in `RunKelheimScenario` L297).
- **Pitfall:** `PtFareConfigGroup` defaults to `applyUpperBound=true`, `upperBoundFactor=1.5`. `PtFareUpperBoundHandler` refunds at the
  end of the mobsim (money event at the qsim end time) `sum(fares) - factor x maxFare` if positive. With a flat 1.50 fare and factor 1.5
  the cap is 2.25: the second pt trip of the day would cost only 0.75. Use 2.0 (cap 3.00 as SAM) or `false`.
- **Second way to a flat fare:** `FareZoneBasedPtFareParams` (set type `ptFareCalculationFareZoneBased`) with a shapefile of one
  polygon over the city and a numeric attribute `fare` = 1.5: `FareZoneBasedPtFareCalculator` returns the zone's `fare` when origin
  and destination lie in the same zone, and nothing otherwise (then `orElseThrow()` fails unless a second calculator answers). It
  needs a shapefile; the distance-class form above needs none.
- **Limits:** (i) no line-specific logic, so no cable car surcharge; (ii) the vsp contrib pom depends on 17 other contribs
  (multimodal, taxi, dvrp, drt, parking, freight, accessibility, emissions, minibus, noise, signals, otfvis, cadyts-integration, ev,
  informed-mode-choice, analysis, common) plus libraries (osmosis, POI, GraphHopper, ...), heavy for a small contrib that now only
  needs matsim and sbb-extensions; (iii) the old API (`normalTripSlope` etc., still used in Leipzig's `LeipzigPtFareModule`) was
  replaced by distance classes. There are no fare classes in `matsim-2026.0.jar` or `sbb-extensions-2026.0.jar` (`jar tf | grep -i fare`
  is empty).
- **Alternative: a small custom handler** (about 60 lines, no new dependency) in the cablecar contrib. Sketch [A]:
  - listens to `TransitDriverStartsEvent` (collect transit vehicle ids), `PersonEntersVehicleEvent` (count boardings per person and
    trip; cable car if `CablecarServiceIndex.isCablecarVehicle(vehicleId)`, `supply/CablecarServiceIndex.java` L141) and
    `ActivityStartEvent` of a real activity (`!StageActivityTypeIdentifier.isStageActivity`);
  - at that activity start, if the trip had boardings, emits `new PersonMoneyEvent(time, person, -fare, "pt fare", "Sioux Area Metro",
    person.toString())` and, if a cable car was boarded and the surcharge is not 0, a second event with purpose "cablecar surcharge";
  - resets per iteration (`reset(int)`);
  - config (new group or extension of `CablecarConfigGroup`, which has `cablecarFile`, `writeAnalysisInterval`, `writeGeometry`):
    `ptFarePerTrip` (1.50), `fareRule` = `PER_TRIP` | `PER_BOARDING` | `PER_BOARDING_DAILY_CAP`, `dailyFareCap` (3.00),
    `cablecarSurcharge` (0.00, per trip that contains a cable car boarding), optional age factors;
  - also set the `pt` mode's `dailyMonetaryConstant` and `monetaryDistanceRate` to 0 (keep them at 0 in the config).
  - `CablecarEventsAnalysis` already uses `PersonEntersVehicleEvent` for cabins, so cabin boardings are standard events.
  **Recommendation: custom handler**, because it is simpler, has no dependency, and expresses the cable car surcharge; use the vsp
  module only as a cross-check of the fare level.

### 4.4 Side effect: the car router sees the distance cost [V]

`TravelDisutilityModule` binds `RandomizingTimeDistanceTravelDisutilityFactory` for every network mode. Its marginal cost of time is
(`performing` - `marginalUtilityOfTraveling`) / 3600 = 0.96/3600 = 2.67E-4 per s, and its marginal cost of distance is
`-monetaryDistanceRate x marginalUtilityOfMoney` = 2.48E-5 per m at the current 0.0004. At 10 m/s the distance term is 93 % of the time
term; at 0.00015 it would be 35 % [D]. Lowering the car rate therefore also moves route choice towards faster, longer routes, and the
whole calibrated state changes slightly: another reason for a full 500-iteration recalibration, not only a constant shift.

---------------------------------------------------------------------------------------------------------------------------------

## 5. The calibration in matsim-siouxfalls-ptopt

Sources: `docs/S3-RESULTS.md`, `docs/superpowers/specs/2026-09-28-siouxfalls-2026-design.md` (decisions SF26-D1 to D13),
`docs/CALIBRATION-RESULTS.md`, `python/calibrate.py`, `src/main/java/de/tubs/ptopt/RunSiouxFallsCalibration.java`, all at commit
`a580ee21af6e` (2026-10-15); plus `matsim-tools 0.0.22` in `.venv/Lib/site-packages/matsim/calibration/` and the run data of
`sf26-d13-case1`. (The primary checkout of that repository sits on the old branch `calibration-stationarity` and has no
`docs/S3-RESULTS.md`; the commit exists in the object store.)

### 5.1 Targets [V]

- **Source:** Chakirov & Fourie (2014), Table 10, Case 1 (rigid work times), mean over 5 seeds of the 3000-iteration relaxed state:
  car 63.90 %, bus 26.42 %, walk 9.68 % (`python/calibrate.py` L58-59: `TARGET = {"car": 0.6390, "pt": 0.2642, "walk": 0.0968}`;
  spec section 1 and SF26-D2; S3-RESULTS L1-60). The target is a **simulation result of 2014, not survey data** (S3-RESULTS
  "Limitations", L202-215).
- **Trip-based:** the shares are the counts of trips by `main_mode` in `<run>.output_trips.csv.gz` divided by all trips
  (`matsim/calibration/analysis.py` `calc_mode_share`: `groupby("main_mode").count()["trip_number"] / len(df)`); not distance- or
  leg-weighted. All persons and all trips count (84,110 persons x exactly 2 trips = 168,220 trips); no filters. S3-RESULTS L37:
  "The shares are trip-based main modes from the study database".
- **Modes:** car, pt (bus; in this scenario every trip with at least one pt leg, any number of transfers) and walk (all-walk trips). Walk is the fixed
  reference mode with constant 0 (`FIXED_MODE = "walk"`). A cable car ride is a `pt` leg and counts as pt; no new mode appears in the
  share table.

### 5.2 Update rule [V]

`matsim/calibration/base.py` L219-230 and `__init__.py` L51-93; `python/calibrate.py` L231-266:

- `step_i = [ln(z_i) - ln(m_i)] - [ln(z_walk) - ln(m_walk)]` with z the target share, m the share of the finished run (final
  iteration), walk the reference. `ASC_i(new) = ASC_i(old) + rate x step_i`; walk stays 0.
- **Adaptive rate:** starts at `--lr-base 0.5`; halved whenever the step of that mode changes sign against the previous run; never
  increased; floor 0.1 (`adaptive_rate`, L231-243). In the sf26-d13 study the car rate went 0.5 -> 0.25 -> 0.125, pt 0.5 -> 0.25 ->
  0.125 -> 0.1.
- **Chained runs:** each run starts from the final plans of the previous one (`chain_runs=True`, L478); run 000 started from the
  2014 initial population with the attribute `subpopulation=person` (SF26-D5).

### 5.3 Stop rule [V]

`python/calibrate.py` L65-68 and `make_stop_callback` (L267 ff.), spec section 7 and SF26-D11:

- every mode within **+-0.5 pp** of the target at the final iteration (`TOLERANCE = 0.005`), **and**
- the **drift of the selected plans <= 0.3 pp** (`MAX_DRIFT = 0.003`) over the 50 iterations before the innovation switch-off
  (iterations 400 -> 450). Under annealing the executed shares move with the falling innovation rate, so the drift is corrected by
  the part the rate causes: `k = (share(sw) - share(sw+1)) / rate(sw)`, drift = `share(sw) - share(sw-50) - k x (rate(sw) -
  rate(sw-50))` (`selected_plan_drift`, L177-193);
- at most 15 runs (`--trials 15`); the study stops itself (Optuna callback, because `TerminationCondition` is a no-op in
  matsim-tools 0.0.22);
- then one **stationarity run** with the final constants (spec section 7 step 4).

### 5.4 Protocol, sample, run time [V]

| Item | Value |
|---|---|
| Iterations per run | 500; innovation (ReRoute 0.15, SubtourModeChoice 0.15, TimeAllocationMutator 0.15; ChangeExpBeta 1.0) annealed (sigmoid, 0.45 to 0.01, half life 0.5) and off after iteration 450 (`fractionOfIterationsToDisableInnovation` 0.9); plan memory 6 |
| Sample | 100 % population, 84,110 persons; `flowCapacityFactor` and `storageCapacityFactor` 1.00 (config L49-50) |
| Threads | `global.numberOfThreads` 8, `qsim.numberOfThreads` 1 (one mobsim thread) |
| Run time | runs 003-007: 23 to 25 s per iteration = 3.3 to 3.5 h per run; runs 000-002: 30 to 32 s per iteration (4.4 to 4.9 h); stationarity run 28 s per iteration (4.0 h) (S3-RESULTS L121-170; uncontrolled laptop load). The cablecar example: 100 iterations in 57 min (08:10 to 09:07, 2026-10-29) = 34 s per iteration, about 4.7 h for 500 [D] |
| Study sf26-d13-case1 | 8 runs (000-007), 2026-10-01 16:56 to 2026-10-03 10:33; start constants of the first network version (car -0.16678, pt -0.03315); stop rule met in run 007: car 63.96 %, pt 26.45 %, walk 9.59 %; stationarity 63.82 / 26.60 / 9.58 % |
| Course (S3-RESULTS L66-96) | run 000 +1.84 / -1.73 pp, then overshoots (car -2.58, -3.23, +3.05 pp), slow approach from run 004 with steps of -0.016, -0.015, -0.008, -0.004 utils |
| Sensitivity | very high: a first step of +0.32 utils on pt moved the pt/walk log-odds 5.3 times as much as the logit update assumes (first network version, L303-326). With zero marginal utility of travelling, 0.01 util is 0.6 min of travel time. |

### 5.5 Tooling [V]

- `python/calibrate.py` (527 lines): driver; `matsim-python-tools` 0.0.22 `calibration.ASCCalibrator` (Optuna 5.0.0 study in
  `calibration/<study>/<study>.db`); `python/dashboard.py` live dashboard (http://127.0.0.1:8050) and `progress.png` after every run;
  `python/test_calibrate.py`.
- **Protocol with the Java side** (`calibration/__init__.py` L200-203): for every run the tool starts
  `java <jvm args> -jar <jar> run --config <config> --yaml params/run<N>.yaml --output runs/<NNN> --runId <NNN> --iterations 500
  --config:global.numberOfThreads=8 --config:qsim.numberOfThreads=1 [--config:plans.inputPlansFile=<previous output plans>]`.
  `params/run<N>.yaml` looks like (run7.yaml):
  ```yaml
  scoring:
    scoringParameters:
    - modeParams:
      - mode: car
        constant: -0.19211930109292855
      - mode: pt
        constant: -0.04074454530231969
      - mode: walk
        constant: 0.0
  ```
- `RunSiouxFallsCalibration` (`MATSimApplication`, shaded jar `target/siouxfalls-calibration.jar`) implements that protocol and sets
  **gzip output** (`CompressionType.gzip`), because the tool globs `*.output_trips.csv.gz`, `*.output_plans.xml.gz` and
  `*.output_persons.csv.gz` while MATSim 2026.0 writes Zstandard by default. `--runId` prefixes all output files.
  `calibrate.py` also needs JDK 25 on the PATH (`use_jdk25`, same logic as `scripts/env.ps1`), `-Xmx8g`.
- The hook `custom_cli` of `create_calibration` allows a runner that is not a `MATSimApplication`; `base_params` allows a yaml with
  fixed base parameters for every run.

### 5.6 Reuse in matsim-cablecar [A]

1. Copy `python/calibrate.py` (+ test) and change `TARGET`, `CONFIG`, `JAR` and the initial constants; the update rule and stop rule
   are generic.
2. Add a `MATSimApplication` runner to the cablecar repo (test sources or `examples`): `getCustomModules` with
   `SBBTransitConfigGroup` and `CablecarConfigGroup`, `prepareConfig` (SwissRailRaptor, `SBBTransitConfigGroup.deterministicServiceModes
   = cablecar`, gzip), `prepareScenario` (`CablecarSupplyBuilder.addCablecars` only when a cable car file is configured),
   `prepareControler` (`Cablecar.install`, fare handler). It needs the `org.matsim.contrib:application` dependency: not yet in the
   local `~/.m2` (only 2025.0 and 2026.0-2026w12), but `application-2026.0.jar` and `.pom` are on `repo.matsim.org` (HTTP 200,
   2026-10-29). The cablecar pom has no such dependency today.
3. Keep the protocol: 500 iterations, innovation off after 450, 100 % sample, chained runs, same stop rule.
4. `RunCablecarSiouxFalls` (`src/test/java/.../examples/`) is a plain `main` with `--output` and `--iterations`; it does not parse
   `--yaml`.

### 5.7 Trip statistics of the calibrated state [D]

Computed from `sf26-d13-case1/runs/007/007.output_trips.csv.gz` (final iteration 500) with `-I` Python, read-only; the stationarity
run gives the same values within 0.3 % (car 107,358 trips, 3,496 m; pt 44,742 trips, 3,685 m; walk 16,120 trips, 1,427 m):

| | Car | Pt | Walk |
|---|---:|---:|---:|
| Trips | 107,598 (63.96 %) | 44,494 (26.45 %) | 16,128 (9.59 %) |
| Persons with such trips; trips per such person | 53,799; 2.000 | 22,946; 1.939 | 8,763; 1.840 |
| Mean traveled distance per trip | 3,494 m | 3,693 m | 1,428 m |
| Mean Euclidean distance per trip | 2,299 m | 2,278 m | 1,098 m |

Pt legs per pt trip: 1 leg 37,146 (83.5 %), 2 legs 5,559 (12.5 %), 3 legs 1,739 (3.9 %), 4 legs 50; **1.206 boardings per pt trip**.
Car trips by distance: 93 % between 1 and 6 km (14,586 / 33,010 / 27,008 / 16,675 / 8,830 trips in the 1-km bins from 1 to 6 km). Every person makes exactly 2 trips, and car users make both trips by car.

Context for the cablecar example run (iteration 100, annealing compressed to 100 iterations): car 56.5 %, pt 26.8 %, walk 16.8 %. That
is a transient, not a calibrated state: the ptopt run 000 (500 iterations from the initial population) has car 55.7 %, pt 25.7 %,
walk 18.5 % at iteration 100 and reaches 65.7 / 24.7 / 9.6 % at iteration 500. At iteration 0 both start at car 78.2 % (pt 17.7 % vs
17.9 % with the cable car; walk 4.1 % vs 3.9 %).

---------------------------------------------------------------------------------------------------------------------------------

## 6. Recommendations for Sioux Falls, in USD

### 6.1 Car

| Parameter | Value | Reason |
|---|---|---|
| `monetaryDistanceRate` | **-0.00015** (0.15 USD/km) | Variable cost (fuel, maintenance, repair, tires) = AAA 2025 operating cost 24.03 c/mile = 0.1493 USD/km. It is the "marginal cost" notion that all VSP scenarios use on the kilometre, and it is above the fuel-only value of Berlin (0.081 USD/km) because AAA gives maintenance and tires separately. Sensitivity: 0.18 (AAA 2026, higher fuel price), 0.081 (fuel only). Never use the IRS or AAA all-in values per km (0.43 to 0.53) as marginal cost. |
| `dailyMonetaryConstant` | **0** | Fixed costs are sunk for the daily choice; and in this demand a car daily constant is identical to a car trip constant D/2 (2.000 car trips per car user), so it is absorbed by the car constant in any calibration to mode shares. If the owner wants the Berlin structure anyway: AAA ownership 7,973 USD/year = 21.84 USD/day (2025), times the Berlin v7 perception factor 0.2686 = about 5.9 USD/day; the car constant then rises by 0.062 x 5.9 / 2 = +0.18 (first guess, repeat the calibration). |
| Parking | **not modelled** | Only downtown meters charge ($1.50/h, Mon-Sat 9-5; ramps free after 5 p.m. and on weekends); Berlin's base scenario has none; the Sioux Falls scenario has no link-level parking data. Optional later: vsp `ParkingCostModule` with link attributes for downtown facility links. |
| Car `constant` | recalibrate | 6.3 |
| Routing | `routing` disutility follows the new rate automatically | 4.4 |

### 6.2 Public transport

| Parameter | Value |
|---|---|
| Fare | **1.50 USD per pt trip**, configurable; one fare per trip |
| Transfers | free inside a trip (bus-bus, bus-cable car); a new trip (after a real activity) pays again |
| Cable car | same tariff; `cablecarSurcharge` default 0.00, configurable per trip that contains a cable car boarding |
| Pt `monetaryDistanceRate`, `dailyMonetaryConstant` | 0 (the fare handler replaces them) |
| Reduced fares | adult fare for everybody in the base case; optional age factors (65+ 0.5, 18- 0) |
| Implementation | custom handler (4.3); one `PersonMoneyEvent` per pt trip; purposes "pt fare" and "cablecar surcharge" |

### 6.3 Recalibration procedure

**Step 0 - setup.** Calibrate the **baseline without the cable car** (no `cablecar.xml` line), but in the technical setup used later for
the evaluation: `Cablecar.install` (SBB transit engine, SwissRailRaptor), new car rate, fare handler, 100 % population. Reason: the
ptopt constants were fitted with MATSim's default `TransitQSimEngine`; the cablecar contrib runs SBB's engine (only the cable car is
deterministic, buses stay network-based; iteration 0 differs by 0.2 pp between the ptopt run and the cablecar example, 5.7, but the
example also contains the cable car, so the engine's own effect is not separated). The effect of the cable car is then measured
against this baseline with the **same constants** (no recalibration with the cable car).

**Step 1 - analytic first guess** [D]. For every mode m:

`constant_m(start) = constant_m(old) + beta_new x cbar_m(new) - beta_old x cbar_m(old)`, with beta = `marginalUtilityOfMoney` and
`cbar_m` = mean money cost per trip of mode m (positive number = cost). With beta unchanged: `beta x (cbar_new - cbar_old)`. A cost that
rises raises the constant (it compensates); a cost that falls lowers it. Components of `cbar`: distance rate x mean trip length; daily
constant / trips per mode-using person-day (car 2.000); fare per trip (pt). Data of the calibrated run 007: car trip 3.494 km, car cost
today 0.0004 x 3,494 = 1.40 USD per trip (= 0.087 util); pt cost today 0.

| Case | car rate USD/km | car cost per trip | car constant start | pt cost per trip | pt constant start |
|---|---:|---:|---:|---:|---:|
| **Recommended** | 0.150 (0.1493) | 0.52 | **-0.246** | 1.50 flat | **+0.052** |
| AAA 2026 prices | 0.180 | 0.63 | -0.240 | 1.50 | +0.052 |
| Fuel only 2025 (Berlin style) | 0.081 | 0.28 | -0.261 | 1.50 | +0.052 |
| Fuel only 2026 | 0.108 | 0.38 | -0.256 | 1.50 | +0.052 |
| Car unchanged (0.40) | 0.400 | 1.40 | -0.192 | 1.50 | +0.052 |
| Pt per boarding, no cap | | | | 1.81 | +0.071 |
| Pt per boarding, $3/day cap | | | | 1.507 | +0.053 |
| Pt age-weighted | | | | 1.274 | +0.038 |
| Pt NTD effective per linked trip | | | | 0.54 | -0.007 |
| Pt free (no fare), car 0.15 | | | | 0 | -0.041 |

(Computation: car: -0.19212 + 0.062 x (cost_new - 1.3975); pt: -0.04074 + 0.062 x cost_pt; walk 0.) The guess holds the **mean**
cost shift only; the car saving is distance-proportional (about -0.25 USD per km), so short car trips become relatively less and
long car trips relatively more attractive than before, which the constant cannot repair. Because of the high sensitivity (5.4) expect
the first run to miss by 1 to 5 pp; this is a start value, not a result.

**Step 2 - warm start plans.** The final plans of the stationarity run on the same inputs are on this machine:
`matsim-siouxfalls-ptopt/.claude/worktrees/av-drt-feeder/calibration/sf26-d13-stationarity/runs/000/000.output_plans.xml.gz`
(72.9 MB, 2026-10-03; run 007's plans are in `sf26-d13-case1/runs/007/`). The cablecar scenario files are byte copies of the ptopt
inputs except `config.xml` (`scenarios/siouxfalls/PROVENANCE.md`), so link and facility ids match. Copy the file; do not write into
the sibling repository.

**Step 3 - iterative updates** (ptopt method). Run `calibrate.py`-style chained runs: 500 iterations (innovation off after 450), start
constants from step 1, `--lr adaptive --lr-base 0.5`, update `ASC_i += rate x [ln(z_i/m_i) - ln(z_walk/m_walk)]` after every run,
rate halved on a sign change (floor 0.1), targets 63.90 / 26.42 / 9.68 %. Illustrative command in ptopt syntax:
`python calibrate.py --name sf-usd-case1 --config <cablecar>/scenarios/siouxfalls/config.xml --iterations 500 --trials 15 --lr adaptive
--lr-base 0.5 --asc-car -0.246 --asc-pt 0.052 --threads 8 --qsim-threads 1 --warm-start <stationarity 000 plans>`.

**Step 4 - stop.** Every mode within +-0.5 pp at iteration 500 and selected-plan drift <= 0.3 pp over iterations 400 -> 450; then one
stationarity run from the final plans with the final constants (same rule). Keep the constants with full precision (yaml) and record
shares, drift and run times in a results file, as `docs/S3-RESULTS.md` does.

**Step 5 - evaluation.** Run the cable car scenario from the calibrated plans with the calibrated constants (500 iterations), compare
with the baseline run at iteration 500; fare and surcharge sensitivities with fixed constants.

**Optional speed-up** [A]: after runs 0 and 1 estimate the response `d ln(m_i/m_walk) / d constant_j` from the two runs and take a
secant step instead of the damped log-ratio step. The chained plans make runs history-dependent, so keep the damping as a safeguard.
A 25 % sample would be about 4 times faster but changes congestion and pt crowding and needs its own calibration.

**Expected effort.** The sf26-d13 study needed 8 runs from a start 1.8 pp off (with overshoots caused by large early steps). With the
analytic start and damping from the first run on, plan for 3 to 6 runs: about 10 to 30 h of compute at 23 to 34 s per iteration.

### 6.4 Caveats of the procedure

- Money unit and value of money are an assumption (2.5, 7): if `marginalUtilityOfMoney` is changed, use the general formula in step 1.
- The shares depend on the whole protocol (annealing, plan memory); do not shorten the 500 iterations without re-validating the stop
  rule.
- The calibrated state is a distribution of one seed (4711); two runs with the same constants ended 0.14 to 0.15 pp apart.

---------------------------------------------------------------------------------------------------------------------------------

## 7. Decisions for the owner (plain language) and caveats

1. **What does one "money unit" mean?** The scenario's 0.062 comes from a Sydney study in Australian dollars (2012). Recommendation:
   keep 0.062 and read the unit as 2026 USD, because it then gives a value of time of 15.5 USD/h (a value of the order of US
   wage-based time values; I did not check it against a source) [A] and keeps the 2014/ptopt scenario comparable. Alternative: rescale
   to a USD-based value of time; then every constant shifts (general formula in 6.3).
2. **Which car price?** Recommendation 0.15 USD/km (AAA 2025 operating cost, the year asked for). AAA 2026 would be 0.18 because of
   dearer fuel; EIA shows $4.31/gallon in October 2026 against $3.15 in AAA's 2025 basis, so 0.18 is also defensible for "autumn 2026".
3. **Daily constants?** Recommendation: none. In this scenario everyone travels exactly twice a day, so a daily car cost is the same
   as a per-trip cost and the calibration would swallow it. It adds complexity and no information.
4. **Parking?** Recommendation: not modelled. Only downtown charges, and there is no link-level data.
5. **How to charge transfers?** Recommendation: one fare per pt trip, bus to cable car included. SAM charges every boarding unless
   the rider has a pass or fare capping, but with a $3 daily cap the average per trip equals $1.50 for this demand, so the simple rule
   is a faithful summary.
6. **Cable car surcharge?** Default 0.00 (same tariff). Test +0.50 and +1.00 as sensitivities.
7. **Calibration target?** Keep Case 1 (car 63.90, pt 26.42, walk 9.68 %), as SF26-D2 decided, and calibrate the baseline without the
   cable car.

Caveats and unresolved points:

- **7-day pass price** is not on the official SAM page; no source for it was confirmed.
- **Free transfer time window:** none exists in the sources found (single-ride tickets are valid 10 minutes after activation).
- **NTD $0.45 per boarding** mixes all riders and all waivers; it is a lower bound, not the fare an adult driver would pay.
- **AAA 2026 fuel price** ($4.152 "12-month average") does not match EIA monthly data (about $3.29 average for June 2025 to May 2026).
- **IRS rate** shown only for completeness; its 2026-07-01 revision to 76 c/mile reflects fuel prices; it is an all-in rate.
- **Berlin config comment typo** (14.90 vs 14.30 EUR) and **C&F text typo** ("$61" vs 6 AUD) are noted above.
- **GitHub code search** finds parking only on default branches; "no parking" for Kelheim, Lausitz and Düsseldorf means no hit, not a
  proof.
- **Not run:** the vsp `PtFareModule` config sketch and the custom handler sketch were derived from sources and bytecode, not executed.
- **High sensitivity of shares** to constants (0.01 util = 0.6 min of time): an error of 0.02 util in the first guess is about 4 pp.
- **Engine difference:** the ptopt constants were calibrated with MATSim's default transit engine; the cablecar contrib uses SBB's
  engine. Iteration-0 shares differ by 0.2 pp (including the cable car), the effect on a converged state is untested.

---------------------------------------------------------------------------------------------------------------------------------

## 8. Sources (URL or path, year)

Web and data (all read 2026-10-29):

- SAM fares and passes, https://siouxareametro.info/fares (2026, undated page); SAM policies and how-to-ride pages (no extra fare text).
- Token Transit listing, https://tokentransit.com/agency/siouxareametrosd (2026).
- NTD, https://data.transportation.gov/resource/ekg5-frzt.json (report years 2023-2025, dataset updated 2026-10-16).
- Wikipedia "Sioux Area Metro" (2026) [S]; Dakota News Now 2026-05-20 (Summer Fridays) and 2026-10-07 (parking proposal) [S].
- City of Sioux Falls parking, https://www.siouxfalls.gov/parking (2026).
- AAA Your Driving Costs 2025: brochure and fact sheet PDFs (2025-09), press release https://newsroom.aaa.com/2025/09/aaa-new-vehicle-costs-drop-to-11577/ .
- AAA Your Driving Costs 2026: https://newsroom.aaa.com/wp-content/uploads/2026/09/8-YDC-Brochure_2026-1.pdf ,
  https://newsroom.aaa.com/wp-content/uploads/2026/09/AAA_YDC-Fact-Sheet_2026.pdf , https://newsroom.aaa.com/2026/09/aaa-new-vehicle-ownership-costs-hit-12863-annually/ (2026-09).
- IRS Notice 2026-10 https://www.irs.gov/pub/irs-drop/n-26-10.pdf (2025-12); IR-2025-128 (2025-12-29); Announcement 2026-11, IRB 2026-29,
  https://www.irs.gov/irb/2026-29_IRB (2026-07); Journal of Accountancy 2026-07-15 [S].
- EIA US regular gasoline monthly, https://www.eia.gov/dnav/pet/hist/LeafHandler.ashx?n=PET&s=EMM_EPMR_PTE_NUS_DPG&f=M (to 2026-10).
- Chakirov & Fourie (2014), https://ethz.ch/content/dam/ethz/special-interest/baug/ivt/ivt-dam/vpl/reports/901-1000/ab978.pdf .
- matsim-berlin `release/v7` @ a6e466c68f94: `input/v6.0 ... v7.1` config files and `input/v7.0/mode_params_estimated.yaml` (2024-2026);
  https://github.com/matsim-scenarios/matsim-berlin . Other scenarios: matsim-leipzig @ 18c6b02, matsim-kelheim @ d9135c6,
  matsim-lausitz @ b45d8f4, matsim-duesseldorf @ 7429a2b, matsim-metropole-ruhr @ f8b8711 (files and lines in 3.2, 3.4).
- matsim-libs tag `2026.0`: `contribs/vsp/src/main/java/org/matsim/contrib/vsp/pt/fare/*.java`,
  `contribs/vsp/src/main/java/playground/vsp/simpleParkingCostHandler/*`, `contribs/vsp/pom.xml`;
  https://repo.matsim.org/repository/matsim/org/matsim/contrib/vsp/2026.0/ (jar and pom present).

Local files:

- `C:\Users\bienzeisler\Documents\GitHub\matsim-cablecar\scenarios\siouxfalls\config.xml` L49-50, L63-96 (2026).
- `...\matsim-cablecar\scenarios\siouxfalls\PROVENANCE.md`; `...\src\main\java\org\matsim\contrib\cablecar\Cablecar.java`,
  `supply\CablecarServiceIndex.java` L137-145, `config\CablecarConfigGroup.java`; `...\output\siouxfalls-example\` (100-iteration run
  of 2026-10-29: `output_trips.csv.zst`, `output_legs.csv.zst`, `modestats.csv`).
- ptopt @ `a580ee21af6e` (2026): `docs/S3-RESULTS.md`, `docs/CALIBRATION-RESULTS.md`, `docs/superpowers/specs/2026-09-28-siouxfalls-2026-design.md`,
  `docs/research/2026-09-25-av-feeder/D1-literature-scoring.md`, `python/calibrate.py`,
  `src/main/java/de/tubs/ptopt/RunSiouxFallsCalibration.java`, `README.md` (Calibration section), `CLAUDE.md`.
- ptopt venv: `.venv/Lib/site-packages/matsim/calibration/{__init__,base,calib_asc,analysis}.py` (matsim-tools 0.0.22).
- ptopt run data (read-only): `.claude/worktrees/av-drt-feeder/calibration/sf26-d13-case1/{study.json,params/run0..7.yaml,runs/007/*}` and
  `sf26-d13-stationarity/runs/000/*` (2026-10-01 to 2026-10-03).
- Bytecode: `~/.m2/repository/org/matsim/matsim/2026.0/matsim-2026.0.jar` (`javap -c -p`).

---------------------------------------------------------------------------------------------------------------------------------

## Appendix A. Commands and reconstructed logic

Commands (JDK 25 from `C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot`, as `scripts/env.ps1`):

```
J=~/.m2/repository/org/matsim/matsim/2026.0/matsim-2026.0.jar
javap -c -p -classpath $J org.matsim.core.scoring.functions.CharyparNagelLegScoring
javap -c -p -classpath $J org.matsim.core.scoring.functions.CharyparNagelMoneyScoring
javap -c -p -classpath $J org.matsim.core.scoring.ScoringFunctionsForPopulation
javap -v -p -constants -classpath $J 'org.matsim.core.config.groups.ScoringConfigGroup$ModeParams'
javap -c -p -classpath $J org.matsim.core.router.costcalculators.RandomizingTimeDistanceTravelDisutilityFactory
curl -G "https://data.transportation.gov/resource/ekg5-frzt.json" --data-urlencode "$where=upper(agency) like '%SIOUX FALLS%'"
```

Reconstructed scoring logic of `CharyparNagelLegScoring.handleTrip` in MATSim 2026.0 (from bytecode; field and method names as in the
class, control flow simplified):

```
handleTrip(trip):
  modesForTripConstants = new HashSet()            // per trip
  lineSwitchCounter = new AtomicInteger()          // per trip
  tripScore = 0
  for leg in trip.legsOnly():
    s = leg.travelTime * modeParams(leg).marginalUtilityOfTraveling_s
      + (mUDist_m != 0 || monetaryRate != 0 ? route.distance * (mUDist_m + monetaryRate * marginalUtilityOfMoney) : 0)
      + calcWaitScore(leg)                         // PassengerRoute: (boarding - departure) * (waitingPt_s - mUT_s)
      + calcTripConstant(leg, modesForTripConstants)   // constant once per distinct leg mode in this trip
      + calcDailyConstant(leg, this.modesAlreadyConsideredForDailyConstants)   // field: once per person and day and mode
          // = dailyUtilityConstant + dailyMonetaryConstant * marginalUtilityOfMoney
      + calcLineSwitch(leg, lineSwitchCounter)     // utilityOfLineSwitch for 2nd+ leg with mode in transit.transitModes
    tripScore += s
  this.score += tripScore
```

Python helpers that produced the numbers in 1.5, 5.7 and 6.3 are in the scratchpad (`web/trips007.py`, `java/TripStats.java`,
`java/PtPersons.java`, `java/LegModes.java`); they only read the run files.
