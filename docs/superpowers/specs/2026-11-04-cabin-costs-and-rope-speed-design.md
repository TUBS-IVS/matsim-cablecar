# Cabin costs and one rope speed: design

Status: approved by the owner in chat on 2026-11-04 (variant B for the cabins). This file writes the approved description
down for the plan; the calls made after the chat are listed at the end.

## Why

The owner compares variants of one cable car line that differ only in the rope speed, at a fixed headway (for example MDG
at 6 and 4 m/s with a 1-minute headway). A slower rope needs more cabins on the line, because the cabins in service are the
round trip over the headway. The energy model already counts their mass. Capital and maintenance do not count them, because
the capex is a flat amount per km "cabins included" (`CostModel.cablecar`). Slower running therefore looks cheaper than it
is.

Second, a section may give an explicit `travelTimeSeconds` that contradicts the rope speed of the line's technology. The
timetable takes the time (`CablecarPresets.expandSection`), the energy takes the speed (`CostModel.ropeSpeed`). A slow
variant made by lowering `ropeSpeedMps` while the old times stay in the file is then silently no slow variant at all.

**Goals**

1. The cabin fleet enters capital, maintenance and insurance: more cabins cost more, fewer cost less.
2. One rope speed for timetable and energy: a contradiction stops the run.

**Non-goals.** A speed that changes over the day (decision B4 stays: one headway and one rope speed per line all day).
Larger garages or stations for more cabins. Rope wear that depends on the speed. The length gap between geometry and
network link (see "Known gap").

**Anti-goals.** A silent fallback that hides a contradiction. A cabin term that moves the costs of a line at typical cabin
density noticeably.

## Part 1: cabins in the investment (variant B)

The all-in capex per km holds a typical fleet: the median cabin density of the same projects that give the capex median.
The cabin term prices the difference between the line's own fleet and that typical fleet.

```
fleet          = cabinsInService x (1 + cabinSpareRatio)        installed cabins, not rounded
referenceFleet = referenceCabinsPerKm x lineLengthM / 1000
cabinCapex     = cabinPrice x (fleet - referenceFleet)          signed: negative below the typical density
capex          = capexPerKmAllIn x lineLengthM / 1000           unchanged

capital     = (blendedAF(i) x capex + AF(i, cabinLifetimeYears) x cabinCapex) / days
maintenance = (maintenanceShareOfCapexPerYear x capex + cabinMaintenanceShareOfPricePerYear x cabinCapex) / days
insurance   = insuranceShareOfCapexPerYear x (capex + cabinCapex) / days
```

The capex keeps its split (structures, electromechanics, cabins and ropes) and its flat maintenance rate. Only the cabin
term gets the cabin rates. `cabinsInService` stays round trip over headway, a fractional number as in the energy model, so
that variants compare smoothly.

**New parameters**, required in every `cablecar` block. EU and US get the same values: the cabins come from the same
manufacturers, and the US projects give almost no cabin counts.

| Parameter | Unit | MDG | BDG | TDG | TDG_TRI | Status (MDG / BDG / TDG / TDG_TRI) | Source |
|---|---|---|---|---|---|---|---|
| `cabinPrice` | USD per cabin | 47,545 | 183,359 | 319,173 | 319,173 | derived / unsourced / derived / derived | MDG: P2, R3, Telluride 2016, Doppelmayr option of 18 added cabins for about 638,000 USD (8 seats, step-up boarding) = 35,444 USD a cabin, x 1.3414 (CPI 2016 to 2025); a resort cabin, the only cabin price found. TDG: A8a Table 1, Wuppertal vehicles 9,460 kEUR (2016) for 44 cabins = 215,000 EUR a cabin, x 1.4845 (USD 2025 per EUR 2016), without the risk and planning surcharges. BDG: midpoint of MDG and TDG. TDG_TRI: the TDG value (design call, as for the capex). |
| `referenceCabinsPerKm` | installed cabins per km of line | 28.8 | 22.4 | 16.0 | 16.0 | derived / unsourced / derived / derived | R1: MDG is the median of the seven MDG projects of the capex median (Ajaccio 11.3, Creteil Cable 1 23.3, Bonn 26.5 (calls 5 and 6), Cablebus line 2 28.8, Cablebus line 1 41.0, Berlin IGA 42.7, Mi Teleferico 44.3; range 11 to 44). TDG is the median of Toulouse 5.6, Wuppertal 16.0, Koblenz 20.2. BDG: midpoint. TDG_TRI: the TDG value. |
| `cabinSpareRatio` | share of the cabins in service | 0.06 | 0.06 | 0.06 | 0.06 | derived | R1: London Emirates Air Line, 36 cabins, 34 in service: 36 / 34 - 1 = 5.9 %. |
| `cabinLifetimeYears` | years | 25 | 25 | 25 | 25 | sourced | A2 Table B-15: cabins 25 years. |
| `cabinMaintenanceShareOfPricePerYear` | share of the cabin price per year | 0.035 | 0.035 | 0.035 | 0.035 | sourced | A2 Table B-13 col. 3: 35.0 per mille of the cabin purchase price a year (A3 Formblatt 7-3 field 12). |

**Unsourced share.** The cabin parameters join the parameter sets of capital (price, density, spare ratio, lifetime),
maintenance (price, density, spare ratio, cabin maintenance rate) and insurance (price, density, spare ratio).

**Own project figures.** A user who overrides `capexPerKmAllIn` with the figure of a real project also sets
`referenceCabinsPerKm` to that project's installed cabins per km. The Bonn check does so: 95 x 1.06 / 3.8 = 26.5, so its
cabin term is 0 and its pinned values stay.

**New column `fleet`** at the end of `cablecar_costs.csv`: for a cable car line the installed cabins (`fleet` above), for a
bus line the peak vehicles x (1 + `spareRatio`), the fleet its capital already uses.

**Effect, rough.** 3 km, 1-minute headway, MDG: 4 instead of 6 m/s adds about 8 to 9 installed cabins at about 4,000 USD
a year each (capital and maintenance), together about 90 USD a day against an energy saving of roughly 390 USD a day.
The Sioux Falls reference line (12 s, 118 cabins in service, 3.85 km) is close to the typical density and moves by about
1 % at the EU level and about 0.45 % at the US level, the scenario's (call 7).

## Part 2: one rope speed

**Validation** at the start of a run (`CablecarScenarioValidator`, code `TRAVEL_TIME`). If the technology chain of a line
gives a rope speed v, every section with a positive `travelTimeSeconds` t must satisfy |t - length / v| <= 1 s. The length
is the one the expansion uses for a computed time: `distanceMeters`, else the 2-D length of the geometry, else the straight
line between the stations. Computed times, ceil(length / v), always pass. The message names t, v, the technology, the length
and ceil(length / v), and says to give that time, to leave `travelTimeSeconds` out, or to change `ropeSpeedMps`.

Lines without a technology, or whose technology chain gives no rope speed, are not checked. The energy keeps taking the line
length over the sum of the section travel times for them.

**Reanalysis** does not run the validator. The cost model logs the same finding as a warning and costs the energy at the
rope speed of the technology.

**One resolution of the chain.** The rope speed of a line is resolved as the expansion resolves technologies: a technology of
the specification before the built-in of the same id, `basedOn` followed, and a technology X based on X, where X is a
built-in, continues with the built-in X. One helper serves the validator and the cost model.

This changes the documented precedence ("an explicit attribute beats the technology ... the `travelTimeSeconds` of a
section"): an explicit time must now agree with the rope speed.

## Known gap, not in this change

The network link of a section has the length `distanceMeters`, else the straight line; it ignores the geometry
(`CablecarSupplyBuilder`). A section with a geometry and without `distanceMeters` on a technology line therefore gets its
time from the geometry length but its energy and capex from the straight line. Raised with the owner as a possible
follow-up.

## Done

Both parts implemented. Tests in `costs/`, `supply/` and `specification/` cover the main paths. `docs/costs.md`,
`docs/configuration.md`, `docs/reference.md` and the internals pages 2 and 4 are updated, and the output fingerprint is
regenerated. A PR is open and CI decides. Afterwards the submodule bump in `matsim-siouxfalls-cablecar` is proposed as a
step of its own.

## Calls made after the chat

1. `cabinSpareRatio` is 0.06, not the 5 % of the chat: 36 / 34 - 1 = 5.9 %.
2. Exact values instead of the rounded chat values: `cabinPrice` MDG 47,545 (chat: 47,000), TDG 319,173 (about 320,000),
   BDG 183,359 (about 180,000); `referenceCabinsPerKm` MDG 28.8 (29), BDG 22.4 (22).
3. The parameter names of the table.
4. The check sits in the validator, not in the expansion, so that a reanalysis of an older run warns instead of failing.
5. The `referenceCabinsPerKm` source writes "Creteil Cable 1" where the chat's table said "Cable C1": `C1` is the register id
   of the NTD Sioux Area Metro data in `docs/costs.md`, and the register test would read it as that source.
6. Bonn's 95 cabins are read as cabins in service, as the energy calibration and the Bonn check do, so the density list
   carries Bonn as 26.5 (95 x 1.06 / 3.8), not 25.0; the MDG median stays 28.8 and the range 11 to 44.
7. The Sioux Falls reference line moves by about 1 % at the EU level, not "well under 1 %": 118 x 1.06 = 125.1 installed
   cabins against 28.8 x 3.85 = 110.9 typical ones, 14.2 cabins x 47,545 USD, about 58,000 USD a year in capital,
   maintenance and insurance, against a line total of roughly 5.5 M USD a year at the EU MDG defaults (about 1 %); at the
   US level, the scenario's, the cabin term is about 63,000 USD a year, because the 21 % overhead also falls on its
   maintenance and insurance, against a line total of about 14 M USD (about 0.45 %).
8. Wuppertal's 44 cabins are read as the ordered fleet (A8a: the vehicle cost covers 44 cabins), so they count as
   installed and the TDG density stays 16.0 (44 / 2.75); the TDG calibration runs all 44.
