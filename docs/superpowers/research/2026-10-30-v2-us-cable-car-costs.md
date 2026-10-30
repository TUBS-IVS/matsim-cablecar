# US price level for the cable car (C13)

Research note, 2026-10-30. Task 20 of the cable car v2 plan.
It adds a `US` parameter set next to the `EU` set of `2026-10-29-v2-costs-energy.md` (sections 1.7, 2.1, 2.2) and `2026-10-30-v2-german-cost-tables.md` (section 4). No repository code was changed.

**Method (as in the EU note).** USD 2025. Foreign amounts: FX of the source year times US CPI-U to 2025. US amounts: US CPI-U of the price year only. CPI-U annual averages (FRED CPIAUCNS): 1996 156.850, 2006 201.592, 2008 215.303, 2016 240.007, 2017 245.120, 2018 251.107, 2024 313.689, 2025 321.943. CAD per USD (FRED EXCAUS): 2017 1.2979, 2018 1.2961, 2024 1.3700.

**Status codes.** `sourced` = read from a primary source or API. `derived` = my arithmetic from sourced numbers (shown). `unsourced` = judgement. Where only a search-tool summary or a secondary page was available, I say "secondary".

**Access.** NTD values come straight from the Socrata API on data.transportation.gov. Nothing was written to disk except a throw-away query script and API output in the scratchpad. Several pages returned 403 to the fetch tool (SMART gondola fact sheet, ggwash.org), so those facts come from search-tool summaries and are marked secondary.

## 1. NTD, mode TR (aerial tramway)

Datasets: `ekg5-frzt` (metrics), `wwdp-t4re` (service), `dkxx-zjd6` (cost by function), `j5uj-anzx` (cost by object class), `8ehq-7his` (fuel and energy), `nimp-626k` (vehicles). The API holds report years 2022 to 2025 for this query. Latest year: **RY2025**.

Only two agencies report mode TR:

- **City of Portland, dba Portland Streetcar (NTD 00058)**. Its TR rows are the Portland Aerial Tram (2 vehicles in `nimp-626k`, `aerial_tram` = 2). The tram is owned by the city and operated by OHSU (secondary: Wikipedia), but the NTD reports it as purchased transportation.
- **Town of Mountain Village (NTD 80256)**, the Telluride to Mountain Village gondola. A reduced reporter: no split by function or object class.
- **Roosevelt Island Tramway: not in the NTD.** No agency named Roosevelt Island or RIOC exists in `ekg5-frzt`. Its operator is a state corporation. So there are no NTD figures for it.

### 1.1 Portland Aerial Tram (mode TR, RY2025, nominal USD)

| Item | RY2022 | RY2023 | RY2024 | RY2025 | Dataset |
|---|---|---|---|---|---|
| Operating expense | 3,165,506 | 3,600,335 | 4,156,047 | **4,304,088** | ekg5-frzt |
| Vehicle revenue hours | 523 | 2,920 | 2,894 | **2,885** | wwdp-t4re |
| Vehicle revenue miles | 4,840 | 27,896 | 26,979 | **26,902** | wwdp-t4re |
| Vehicles (VOMS, mode) | 2 | 2 | 2 | **2** | wwdp-t4re, nimp-626k |
| Unlinked passenger trips | 162,349 | 1,091,442 | 1,240,428 | 1,211,001 | ekg5-frzt |
| Cost per revenue hour | 6,053 (service closed part of 2022) | 1,233 | 1,436 | **1,492** | ekg5-frzt |
| Directional route miles | 1.28 | 1.28 | 1.28 | 1.28 | wwdp-t4re |
| Electric propulsion, kWh | 371,000 | 361,200 | 357,200 | **360,821** | 8ehq-7his |

Derived for RY2025 (D): cost per revenue mile 160; 4,472 operating hours a year (254 weekdays x 16 h, 51 Saturdays x 8 h, from NTD service days and the published hours Mon-Fri 5:30-21:30, Sat 9-17); cost per operating hour 962 USD; energy 125 kWh per car revenue hour, 80.7 kWh per operating hour, about 78 kWh per km of line per operating hour (1.03 km line). A "revenue hour" here is moving time only (10 car-hours on a weekday of 16 service hours), so cost per revenue hour is not comparable with a bus.

Cost split by function (dkxx-zjd6):

| Function | RY2022 | RY2023 | RY2024 | RY2025 | RY2025 share |
|---|---|---|---|---|---|
| Vehicle operations | 2,229,814 | 2,816,254 | 2,928,670 | 3,090,752 | 71.8 % |
| Vehicle maintenance | 106,668 | 145,158 | 126,827 | 152,457 | 3.5 % |
| Facility maintenance | 283,718 | 83,761 | 395,610 | 222,744 | 5.2 % |
| General administration | 545,306 | 555,162 | 704,940 | 838,135 | 19.5 % |

Cost split by object class (j5uj-anzx), RY2025: purchased transportation **4,026,860 (93.6 %)**; casualty and liability 109,704; utilities 70,365; services 31,335; other salaries 31,563; paid absences 7,633; fringe 21,726; miscellaneous 4,902. Because 94 % is the contractor, the function split is an allocation by the contract, not a staff count.

Ratios (D): administration / direct cost = 0.208, 0.182, 0.204, 0.242 for RY2022 to RY2025 (mean 0.209). Casualty and liability 0.12 % of capex (capex USD 2025 91.0 M, section 2). Vehicle plus facility maintenance 375,201 = 0.41 % of capex. Opex 4.7 % of capex. Utilities per propulsion kWh 0.195 USD, an upper bound for the electricity price because utilities also cover non-propulsion items.

### 1.2 Mountain Village gondola (mode TR, RY2025)

| Item | RY2022 | RY2023 | RY2024 | RY2025 |
|---|---|---|---|---|
| Operating expense (reduced reporter, no split) | 4,444,797 | 4,738,950 | 5,255,277 | **5,616,408** |
| Vehicle revenue hours (cabin-hours) | 358,763 | 352,728 | 369,094 | **367,567** |
| Vehicle revenue miles | 4,010,970 | 3,943,499 | 4,126,465 | **4,034,863** |
| Vehicles (VOMS, mode) | 71 | 71 | 71 | **71** |
| Unlinked passenger trips | 3,061,765 | 3,114,789 | 3,126,851 | 3,078,914 |
| Cost per vehicle revenue hour | 12.39 | 13.44 | 14.24 | **15.28** |
| Average speed (mph) | 11.18 | 11.18 | 11.18 | 10.98 |

`nimp-626k` RY2025: 71 aerial tram vehicles, 52 of them beyond the useful-life benchmark (a 1996 plant). Derived (D): 5,177 cabin-hours per cabin a year (about 19 h x 275 days, consistent with the 2016 LiftBlog article); cost per cabin-mile 1.39 USD; cost per operating hour of the line 1,085 USD; cost per km a year about 1.65 M USD (3.4 km, section 3). Ridership 3.1 M a year, free fares (secondary: LiftBlog 2016). No energy row for this agency. The cost per cabin-hour of 15.3 USD is about twice the Bonn-like EU value of 8.0 USD (EU note 2.6), but the plant is old, hilly, three-section and heavily staffed.

## 2. US and Canadian capex, urban or transit-like projects

All values are published estimates (not outturn) unless stated. USD 2025 conversions are my arithmetic. Per-km values use the length in the "Length" column.

| Project | Technology, geometry | Capex as published | Price year | USD 2025 (M) | Length km | USD 2025 per km (M) | Source | Status |
|---|---|---|---|---|---|---|---|---|
| **Georgetown-Rosslyn** (study 2016, not built) | 3,500 ft, 4 towers of 130-150 ft in or near the river, about 23 cabins, 2,400 p/h; two terminals, most alignments need an angle station (+about 7 M) | **80-90 M USD** order of magnitude; opex 3.2-3.25 M a year, farebox recovery 37 % | 2016 (assumed = study year) | 107-121 (mid 114) | 1.07 | **101-113** (mid 107) | LiftBlog 2016-11-08 (read), ZGF study as reported; ggwash, Patch (search summaries) | derived (secondary) |
| **Austin** (Wire One proposal, not built) | about 8 to 8.7 miles, 19 stations | **290-600 M USD**; opex 3-6 M a year (proponent) | about 2017 (assumed) | 381-788 | 12.9-14.0 | **27-61** (mid 43) | Community Impact 2017, Bond Buyer, KXAN (search summaries) | derived (secondary, proponent figures) |
| **Burnaby Mountain** (TransLink, proposed) | tricable, 33 seats, 2.7 km (EU note) | C$193 M (2017), C$197 M (2018), **C$210 M** (current TransLink listing, price year not shown); opex C$5.6 M a year (BurnabyNow, date not shown) | 2017 / 2018 / 2024? | 195 / 195 / 157 | 2.7 | **72 / 72 / 58** | BIV, BurnabyNow, TransLink listing (search summaries); EU note 1.2a | derived (secondary) |
| **Branson** (proposal 2018) | 10 terminals along Highway 76; length not stated | **260 M USD** (KY3, 19.06.2018); earlier 130 M, then 160-200 M at 20-25 M per mile (2016 analysis) | 2018 | 333 | about 12.9 (**assumed 8 miles**: 160-200 M / 20-25 M per mile) | **26** (17-21 for the 2016 figures) | KY3 (read); mobikefed / News-Leader and LiftBlog (search summaries) | derived, length unsourced |
| **LA ART, Dodger Stadium** (not built) | 1.2 miles, one intermediate stop, 5,500 p/h; stadium access, not general transit | 125 M USD (2018, private); later 300-500 M (building trades) and about 900 M (2024 report, builders) | 2018 | 160 for the 2018 figure | 1.93 | 83 (2018 figure); several times higher at 500 M | search summaries only (EIR, press) | derived (secondary); poor fit, not used for the median |
| **Portland Aerial Tram** (built 2006) | reversible, 2 cars of 78, 1.0 km, 152 m climb, 450 kW drive | **57 M USD**; first budget 15.5 M (2002) so a factor 3.7 overrun | 2006 | 91.0 | 1.0 | **91** | Wikipedia (read, secondary) | derived; not a circulating system |
| **Roosevelt Island Tramway** (modernisation 2010) | reversible, 2 cars of 110, 0.96 km | 25 M USD budget (RIOC 10 M, State 15 M); drive and cabins only | 2008 (budget year) | 37.4 | 0.96 | 39 (renewal, not new build) | Wikipedia (read), search summary | derived; renewal only |
| **Telluride - Mountain Village** (built 1996) | three sections, 59 cabins in 2016, about 2.1 miles, 4 to 5 stations, 11 mph | **16 M USD** (1996); 6 M overhaul 2007-08; rebuild options 2016: 18-24.7 M excluding terminal buildings | 1996 / 2008 / 2016 | 32.8 / 9.0 / 24.1-33.1 | 3.4 (D from 2.1 miles; 12-13 min at 11 mph agrees) | **9.7** (1996 plant); 7-10 for a 2016 rebuild | LiftBlog 2016-11-07 (read); length from one search summary | derived; resort technology |
| Mammoth Lakes | no urban or transit-like cost estimate found | - | - | - | - | - | search found only ski and ticket pages | not found |

Other facts (D, secondary):

- **Cabin price.** Doppelmayr option in the 2016 Telluride study: 18 more cabins for about 638,000 USD, 35,000 USD each (step-up boarding, 2016), about **47,000 USD (2025)** per cabin. This is the first cabin price in the notes. A level-boarding cabin replacement (59 cabins, 14-18 M USD) includes boarding work.
- **Cost growth.** Portland x3.7 from the first budget to the final cost (2002 to 2006); Bonn x2.35 (EU note). Pre-bid US estimates are a floor, not a ceiling.
- **Opex over capex of the new-line estimates (D):** Georgetown-Rosslyn 3.25/85 = 3.8 %; Portland (NTD RY2025 over capex in 2025 USD) 4.7 %; Mountain Village 5.6/41.8 = 13 % (old plant, capex in 2025 USD = 16 M x 2.05 + 6 M x 1.50). EU Bonn: 2.5 %.
- **Wire One opex 3-6 M a year** for 8+ miles is not consistent with the other opex figures (0.4 to 1.6 M per km a year); treat as proponent marketing.

## 3. Proposed `US` parameter set

Same names and units as the EU set (`2026-10-29-v2-costs-energy.md` 2.2, `2026-10-30-v2-german-cost-tables.md` 4), so that Task 31 can put the sets side by side.

| Parameter | US value | Unit | Status | Source and derivation | EU value for comparison |
|---|---|---|---|---|---|
| `money.currency`, `priceBaseYear` | USD, 2025 | - | sourced | as EU | same |
| `finance.realInterestRate` | 0.017 | 1/year | derived | no US table read; kept at the German real rate. Alternative 0.03 (EU note, USDOT BCA, secondary) | 0.017 |
| `cablecar.MDG.capexPerKmAllIn` | **50e6** (range 25e6 to 110e6) | USD 2025 per km | derived, judgement | Median of the circulating urban proposals Austin 43, Branson 26, Burnaby 65, Georgetown-Rosslyn 107 is 54; rounded to 50 because Austin and Branson are pre-bid and Georgetown-Rosslyn is a short river crossing. Telluride 9.7 (1996 resort) is the low outlier | 20e6 (10-45) |
| `cablecar.BDG.capexPerKmAllIn` | 60e6 (range 30e6 to 110e6) | USD 2025 per km | **unsourced** | interpolation, no US bicable data | 30e6 |
| `cablecar.TDG.capexPerKmAllIn` | **70e6** (range 45e6 to 120e6) | USD 2025 per km | derived | Burnaby 58-72 (tricable), Georgetown-Rosslyn 101-113 (technology not verified), Portland 91 (reversible, so only an upper check) | 40e6 (25-70) |
| `cablecar.common.stationShareOfCapex` | 0.36 | share | derived | EU Wuppertal value kept; no US breakdown found | 0.36 |
| `structuresShare` / `electromechanicalShare` / `vehiclesAndRopesShare` | 0.60 / 0.25 / 0.15 | share | unsourced | kept from EU. The only US hint is the Telluride overhaul of 6 M USD (2008) after 12 years on a 16 M plant (1996) | same |
| Lifetimes: drive 25, supports 30, track rope 30, haul rope 10, stations 60, cabins 25 | German rows, B-13 and B-19 | years | sourced (German), not checked for US | `2026-10-30-v2-german-cost-tables.md` 3.1-3.3. No US lifetime source; NTD useful-life benchmark shows 52 of 71 Telluride cabins are beyond it after 29 years | as German tables |
| `maintenanceShareOfCapexPerYear` | 0.012 | share per year | derived (EU), not confirmed for US | Portland reports vehicle plus facility maintenance of only 0.41 % of capex, but that is a contractor allocation. Telluride's 6 M USD overhaul is about 2.3 % a year over 12 years, but that is renewal | 0.012 |
| `insuranceShareOfCapexPerYear` | **0.0012** (range 0.0008-0.0018) | share per year | derived | Portland NTD casualty and liability 109,704 over capex 91.0 M = 0.12 %; RY2023 and RY2022 give 0.08 % and 0.08 %; Burnaby 0.18 % (EU note) | 0.002 |
| `stationStaffOnDuty` | **4.0** (range 1.3-9) | persons per station per operating hour | derived, calibration | Fit that reproduces reported total cost with the EU maintenance, insurance and energy and the US overhead of 0.21: Mountain Village 4.3 per station (5 stations), 7.2 (3 stations); Portland 7.5 per station. NTD vehicle operations alone imply 20.8 persons on duty for Portland (3,090,752 / 33.27 / 4,472 h). Includes contractor, security, ticketing and supervision | 1.3 |
| `staffCostPerHour` | **33.3** | USD 2025 per hour, loaded | derived | NTD Sioux Area Metro RY2023 operators 31.49 USD/h x 1.0566 (EU note 1.5a). No cable car wage in NTD (contractor) | 33.3 (same value; the EU set already used US wages) |
| `overheadShareOfDirectCosts` | **0.21** | share of direct cost | derived | Portland general administration / direct cost, mean of RY2022-RY2025 = 0.209 (0.208, 0.182, 0.204, 0.242). EU default 0.10 was unsourced | 0.10 |
| `electricityPricePerKWh` | **0.13** | USD per kWh | derived, secondary | US commercial average 13.19 cents per kWh, Nov 2025 (EIA Table 5.6.A via the EU note, secondary). Portland utilities / propulsion kWh gives 0.195 as an upper bound | 0.12 |
| `energy.kwPerKmOfLine` (reference only) | Portland: 78 kWh per km and operating hour | kW per km | derived | 360,821 kWh / 4,472 h / 1.03 km. A reversible, counterbalanced tram; **not** a gondola value. Keep the EU values 125-150 for gondolas | 125-150 |
| `cabinPrice` (reference only) | 47,000 | USD 2025 per cabin | derived, secondary | Telluride 2016 option: 35,000 USD per added cabin (step-up boarding, 8-seat) x 1.3414 | none |

Check against the two US plants (D, not calibration data), using the EU formulas with US values:

- **Portland** (91.0 M, 2 stations, 4,472 h, 361 MWh): staff 2 x 4.0 x 4,472 x 33.3 = 1.19 M; maintenance 1.09 M; insurance 0.11 M; energy 0.05 M; direct 2.44 M; overhead 0.51 M; total 2.95 M against 4.30 M reported (-31 %). With 7.5 persons per station it reaches the reported figure by construction.
- **Mountain Village** (41.8 M, 5 stations, 5,225 h, 71 cabins x 7 kWh x 5,177 h = 2.6 GWh assumed): staff 5 x 4.0 x 5,225 x 33.3 = 3.48 M; maintenance 0.50 M; insurance 0.05 M; energy 0.33 M; direct 4.36 M; overhead 0.92 M; total 5.3 M against 5.6 M reported (-6 %). With 3 stations instead of 5 the same staff factor would leave a -30 % gap.
- With **EU** values the same check gives 1.9 M for Portland (-57 %) and 2.2 M for Mountain Village (-60 %). The US set closes the gap, but only because staff per station was fitted to these two plants (a calibration, not a test).

## 4. Doubts

1. **Every US and Canadian capex figure is a pre-construction estimate.** Only Portland, Roosevelt Island and Telluride were built, and none is a modern circulating urban line. Portland ran 3.7 times over its first budget. The proposals' numbers have contingency of unknown size.
2. **Capex dispersion is a factor of 4.** Per km: 26 (Branson) to 113 (Georgetown-Rosslyn) for circulating lines. Telluride, 9.7, is a resort line of the 1990s. A US MDG of 50 M per km is 2.5 times the EU default of 20 M. Whether that reflects Buy America, labour, river crossings and contingency or only estimate habits is not resolved. The ratio EU/US is about 2 on the same kind of median, so a single US factor on EU values would not be far off.
3. **Price years and lengths are assumed in four rows.** Georgetown-Rosslyn (2016 = study year), Austin (2017), Burnaby C$210 M (2024? the listing shows no year) and Branson (8 miles). Telluride length (2.1 miles) comes from one search summary; the 12-13 min at 11 mph check gives 3.5 km. Each is a swing of 5 to 15 % in the per-km value, except the Branson length (a factor 1.5 in either direction).
4. **Staff per station is the weakest value and the most influential.** NTD reports contractor cost for Portland (94 % purchased transportation) and no split for Mountain Village. The calibrated 4.0 (range 1.3-9) mixes operators, security, ticketing, supervision and contractor margin with the EU-based maintenance, which itself is not confirmed for the US. A new automated urban line would plausibly be nearer 1.3 to 2. The US model therefore has a +/- 50 % band on total operating cost.
5. **Portland is a reversible tram.** Operating hours (4,472 h), the energy figure and the cost per revenue hour (moving time only) are not comparable with a circulating gondola. NTD "revenue hours" for Portland count running time of the two cars only.
6. **Mountain Village is a free resort-town gondola** with 3.1 M trips, funded by the town, ski company and owners' association, with an old plant (52 of 71 cabins past the useful-life benchmark). Its cost per cabin-hour of 15.3 USD is an upper bound for a new line. The 2016 LiftBlog article gives 59 cabins and about 4 million USD a year; NTD gives 71 vehicles and 5.6 M (2025), possibly because the NTD counts the Market Plaza connection and the parking section.
7. **Roosevelt Island is not an NTD reporter.** The only cost numbers are historic (1977 opex about 1 M USD, insurance 0.9 M) or capex (25 M renewal in 2008 USD); no current opex was found.
8. **Georgetown-Rosslyn opex 3.25 M (2016) = 4.36 M USD 2025** on 1.07 km is 4.1 M per km a year, high for a short line. It assumes 365 days and includes the angle station.
9. **Search-tool summaries.** The SMART fact sheet and ggwash returned 403. Their facts are not used except where a second page agrees. LiftBlog, KY3 and Wikipedia were read directly but are secondary. No US feasibility study PDF was read (Georgetown-Rosslyn ZGF, TransLink 2018, Austin).
10. **Electricity** is a national commercial average. Utility rates in Sioux Falls, Portland and Telluride differ (Telluride buys wind power from San Miguel Power Association, secondary).
11. **Lifetimes, interest and the component shares** are German or unsourced. No US document for ropeway lifetimes was found. The NTD useful-life flag for Telluride cabins (52 of 71 after 29 years) shows that US operators run cabins well beyond 25 years.
12. **Mammoth Lakes and a US ropeway study with a published operating cost per hour** were not found. Operating cost data therefore rest on two NTD agencies and one proposal (Georgetown-Rosslyn).

## 5. Source register

| Id | URL or dataset | Used for |
|---|---|---|
| N1 | https://data.transportation.gov/resource/ekg5-frzt.json (mode TR, ntd_id 00058, 80256) | metrics |
| N2 | https://data.transportation.gov/resource/wwdp-t4re.json (`_5_digit_ntd_id`) | service, hours, route miles |
| N3 | https://data.transportation.gov/resource/dkxx-zjd6.json | cost by function |
| N4 | https://data.transportation.gov/resource/j5uj-anzx.json | cost by object class |
| N5 | https://data.transportation.gov/resource/8ehq-7his.json (`modecd`) | electric propulsion kWh |
| N6 | https://data.transportation.gov/resource/nimp-626k.json | vehicles |
| F1 | https://fred.stlouisfed.org/graph/fredgraph.csv?id=CPIAUCNS and `id=EXCAUS` | CPI-U, CAD |
| P1 | https://liftblog.com/2016/11/08/georgetown-rosslyn-gondola-is-viable-study-says/ | Georgetown-Rosslyn |
| P2 | https://liftblog.com/2016/11/07/telluride-weighs-future-of-mountain-village-gondola/ | Telluride |
| P3 | https://www.ky3.com/content/news/Plans-for-260-million-gondola-project-move-forward-in-Branson--485966931.html | Branson |
| P4 | https://en.wikipedia.org/wiki/Portland_Aerial_Tram ; https://en.wikipedia.org/wiki/Roosevelt_Island_Tramway | Portland, Roosevelt Island |
| P5 | search summaries: Community Impact / Bond Buyer / KXAN (Austin); BIV / BurnabyNow / TransLink (Burnaby); LA City Clerk EIR summary and press (LA ART); mobikefed (Branson) | secondary |
