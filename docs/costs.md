# Costs

[← Documentation index](README.md)

This page describes the cost parameters of matsim-cablecar: the parameter file, every default with its value, status and source, the conversion to one currency, and the doubts. The last part before the doubts, [the cost model](#the-cost-model), turns them into the daily costs and energy of every transit line and says what the output files hold.

A cost model observes only. Nothing in it enters the agents' scores.

## The parameter file

The defaults ship with the contrib as the resource `cablecar/cablecar-costs.xml`. The config parameter `cablecar.costsFile` (relative to the config file) points to a user file. The user file replaces the defaults key by key; everything it does not mention keeps the default value. `CostParametersReader.read(url)` reads both and returns a `CostParameters`.

The format has version 1. Its DTD is `cablecar_costs_v1.dtd`, which the contrib ships in `src/main/resources/dtd/` (on the classpath as `dtd/cablecar_costs_v1.dtd`). The shipped defaults and `output_cablecarCosts.xml` declare it with `<!DOCTYPE costParameters SYSTEM "cablecar_costs_v1.dtd">`, and a user file may. The reader validates a file that declares it against the DTD, as the readers of MATSim do, with the DTD from the classpath. The DTD gives the elements and the names of their attributes and makes every attribute optional, so the content problems below are still all reported together. A file without the DOCTYPE is read without the DTD. A file that declares another DTD is a format error.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE costParameters SYSTEM "cablecar_costs_v1.dtd">
<costParameters currency="USD" priceYear="2025">
	<finance interestRate="0.017" daysPerYear="365" status="derived" source="..."/>
	<cablecar technology="MDG" priceLevel="EU|US" energyMode="physics|perCabinHour|kwPerKm" regeneration="false|true">
		<param name="capexPerKmAllIn" value="20000000" unit="USD/km" status="sourced|derived|unsourced" source="..."/>
	</cablecar>
	<busType id="diesel40ft_US">
		<param name="purchasePrice" value="456000" unit="USD" status="derived" source="..."/>
	</busType>
	<lineType vehicleType="Bus MAN NL323F" busType="diesel40ft_US"/>
	<scenario cablecarPriceLevel="US" defaultTechnology="MDG" defaultBusType="diesel40ft_US"/>
</costParameters>
```

| Element | Keys that a user file replaces | Notes |
|---|---|---|
| `finance` | `interestRate` (with its `status` and `source`), `daysPerYear` | One real rate for the annuity of cable car and bus alike. Capital and insurance are counted per calendar day: annual amount / `daysPerYear`. A user file that gives `interestRate` must give its `status` and `source`. |
| `cablecar` | technology + `priceLevel` + `param` name; technology + `priceLevel` + the attributes `energyMode` and `regeneration` | Technologies in the defaults: `MDG`, `BDG`, `TDG`, `TDG_TRI`, each at `EU` and `US`. A user file may add a technology; its block must then be complete: the eighteen cost parameters of every block (capex, the three shares and lifetimes, staff, the cost per staff hour, maintenance, insurance, overhead, the electricity price and the five cabin parameters `cabinPrice`, `referenceCabinsPerKm`, `cabinSpareRatio`, `cabinLifetimeYears` and `cabinMaintenanceShareOfPricePerYear`) and the inputs of its energy mode (`physics`: `rollingResistanceBase`, `rollingResistancePerMps`, `driveEfficiency`, `airDragShareOfRolling`, `paxMassKg`, `cabinMassKg`, `ropeMassKgPerM`, `stationAuxKw` and `calibrationFactor`, and `regenEfficiency` with regeneration on; `perCabinHour`: `kwhPerCabinHour`; `kwPerKm`: `kwPerKmOfLine`). The reader checks this when the run starts. The two optional attributes select the energy model of the technology (design section 12.3): `energyMode` is `physics` (the default), `perCabinHour` or `kwPerKm`, and `regeneration` is `false` (the default) or `true`; see [Energy modes and regeneration](#energy-modes-and-regeneration). |
| `busType` | bus type `id` + `param` name | Defaults: `diesel40ft_US`, `battery40ft_US`, `diesel12m_DE`, `battery12m_DE`. |
| `lineType` | `vehicleType` | Maps the vehicle type of a transit line to a bus type. A transit line whose vehicle type is not mapped is costed as the `defaultBusType` of the `scenario` element (`diesel40ft_US` in the shipped file). |
| `scenario` | `cablecarPriceLevel`, `defaultTechnology`, `defaultBusType` | The price level of the cable cars of the scenario. The default is `US`, so that cable car and bus are priced at one level in Sioux Falls. `defaultTechnology` (default `MDG`) costs a cable car line that names no technology; it must be a technology of a `cablecar` element. `defaultBusType` (default `diesel40ft_US`) costs a transit line whose vehicle type no `lineType` maps; it must be a `busType` id. The shipped file states both, and `output_cablecarCosts.xml` writes them. |

A `param` replaces the whole parameter: value, unit, status and source come together from the user file, and all of them are required. The root attributes `currency` and `priceYear` of a user file must equal the defaults', because the reader does not convert.

**Problems.** Everything that is wrong in the content is a validation problem with the code `COSTS` (see [Configuration](reference.md#validation-codes)); all problems are reported together in one `CablecarValidationException`. They are: a missing or non-numeric `value`, a missing `unit` or `source`, a status other than `sourced`, `derived` or `unsourced`, a negative value, a parameter given twice in a block, an unknown price level, a missing required parameter (for a `cablecar` block also an input of its energy mode, named with the mode), shares that do not add up to 1, a lifetime that is not positive, a `lineType` that names an unknown bus type, a `defaultTechnology` that is no technology of a `cablecar` element, a `defaultBusType` that is no `busType` id, an `energyMode` other than `physics`, `perCabinHour` or `kwPerKm`, a `regeneration` other than `true` or `false`, regeneration on with an `energyMode` other than `physics`, and an unknown attribute on any element (`costParameters`, `finance`, `cablecar`, `busType`, `param`, `lineType`, `scenario`). The root may carry the `xmlns` and `xsi` attributes of a schema header. A file that is not well-formed XML is a format error. In a file that declares the DTD, an unknown element or attribute is a format error too, with the line and column, because the DTD finds it first; the DTD declares `xmlns`, `xmlns:xsi`, `xsi:schemaLocation` and `xsi:noNamespaceSchemaLocation` on the root.

**Fallback rate.** The default bus type is a fallback. The first use of it for a vehicle type is logged as a warning, and `CostParameters.busTypeFallbackSummary()` gives the number of lookups by mapping and by default.

## Status

| Status | Meaning |
|---|---|
| `sourced` | Read from a source (a table, an API, a paper). |
| `derived` | Computed from sourced values, converted from another currency or price base, or a judgement based on them. The source text says how. |
| `unsourced` | No source. The source text says so and, where there is one, gives the range that was considered. |

A run can therefore report how much of a total rests on unsourced values.

## Money: one currency and price base

All amounts are USD at the price base 2025.

- A foreign amount is converted at the annual-average exchange rate of the source's price year, then inflated with the US CPI-U from that year to 2025.
- A US amount is inflated with the CPI-U from its price year.
- Wages and maintenance labour are never converted from Germany. US wages come from the National Transit Database (NTD).

| Factor | Value | Source |
|---|---|---|
| USD per EUR, annual average 2016 | 1.1067 | Federal Reserve H.10 via FRED, series EXUSEU |
| USD per EUR, annual average 2019 | 1.1196 | same |
| USD per EUR, annual average 2025 | 1.1299 | same |
| CPI-U annual average (1982-84 = 100) | 2016: 240.007; 2019: 255.657; 2022: 292.655; 2023: 304.702; 2025: 321.943 | BLS via FRED, series CPIAUCNS |
| CPI factor to 2025 | 2016: 1.3414; 2019: 1.2593; 2022: 1.1001; 2023: 1.0566 | derived: 321.943 / CPI of the year |
| **USD 2025 per EUR 2016** | **1.4845** (exactly 1.1067 x 1.3414; the file uses the exact product) | derived |
| USD 2025 per EUR 2019 | 1.4099 | derived |
| USD 2025 per EUR 2025 | 1.1299 | the 2025 rate, CPI factor 1 |

The German tables (Standardisierte Bewertung 2016+) are in EUR at the price base 2016. Construction prices rose faster than the CPI-U (the price ratio 2016 to 2024 is 1.486 against 1.307 for the CPI-U; Kiel report, secondary). Converting a 2016 amount with the construction ratio would give 1.68 USD per EUR instead of 1.4845, 13 % more. The defaults use the CPI-U.

## Defaults

Every value is in USD 2025 where it is an amount. "EU" and "US" are the price levels of the cable car. The source ids in brackets refer to the [source register](#source-register).

### Finance

| Parameter | Value | Status | Source |
|---|---|---|---|
| `interestRate` | 0.017 per year | derived | The Standardisierte Bewertung 2016+ states "Der reale Kalkulationszinssatz beträgt 1,7 %" and its annuity factors reproduce it (A3 pdf p101 / printed p78; A2 Table B-19). That is sourced for Germany; no US table was read, so the same real rate is kept for the US. The alternative in US cost-benefit guidance is 0.03 (secondary). |
| `daysPerYear` | 365 | a calendar fact | |

### Cable car: parameters that do not depend on the technology

| Parameter | EU | US | Status (EU / US) | Source |
|---|---|---|---|---|
| `structuresShare` | 0.60 | 0.60 | unsourced | Split of the all-in capex: stations, pylons, foundations, civil works. |
| `structuresLifetimeYears` | 50 | 50 | derived | Wuppertal NKU 2017 takes 50 years for foundations (A8a pdf p23-24 / printed p17). The German tables give 60 years for station buildings (B-19 row 81, pdf p17 / printed p14) and 30 for supports (row 182) and have no row for foundations. |
| `electromechanicalShare` | 0.25 | 0.25 | unsourced | Split of the all-in capex. |
| `electromechanicalLifetimeYears` | 25 | 25 | sourced | A2 pdf p18 / printed p15, Table B-19 row 181, drive and technical equipment. For the US the German value is used; no US lifetime source was found. |
| `vehiclesAndRopesShare` | 0.15 | 0.15 | unsourced | Split of the all-in capex. |
| `vehiclesAndRopesLifetimeYears` | 15 | 15 | unsourced | The German rows are cabins 25 years (B-15), track rope 30 years (row 183) and haul rope 10 years (row 184). No document gives the split of the 15 % share between them, so the earlier blended 15 is kept. |
| `stationStaffOnDuty` | 1.0 | 4.0 | sourced / derived | EU: "one person per station", and the staff rate covers control room and workshop (A3 pdf p145 / printed p122). US: fitted so that the model reproduces the NTD operating expense of the Portland Aerial Tram and the Telluride gondola (range 1.3 to 9); the weakest value of the file, see the doubts. Unit: persons per station and operating hour. |
| `staffCostPerHour` | 33.3 | 33.3 | derived | NTD Sioux Area Metro RY2023: operators 31.49 USD per hour with fringe, times the CPI factor 1.0566 (C1). German wages are not converted, so the EU level uses the same US wage. |
| `maintenanceShareOfCapexPerYear` | 0.012 | 0.012 | derived | Wuppertal NKU 2017, ropeway technology 1.2 % (A8a pdf p23-24 / printed p17). The German 2016+ rows give 0.9 to 1.5 % per part (B-19 rows 181 to 184) and 3.5 % of the cabin price for cabins (B-13), which now enters through the cabin term (`cabinMaintenanceShareOfPricePerYear`) while this flat rate stays for the capex. Not confirmed for the US: Portland reports only 0.41 % of capex, but that is a contractor allocation. |
| `insuranceShareOfCapexPerYear` | 0.002 | 0.0012 | derived | EU: Burnaby study via Tahmasseby 2021, CAD 200,000 on C$114 M = 0.18 % (B25). Not in the German tables. US: Portland NTD casualty and liability 109,704 USD over a capex of 91.0 M USD 2025 = 0.12 % (range 0.08 to 0.18 %). |
| `overheadShareOfDirectCosts` | 0.0 | 0.21 | derived | EU: the German method has no overhead surcharge, because the staff rate already carries management cost (A3 pdf p145 / printed p122; L pdf p112-113). The earlier default was 10 % and unsourced. US: Portland NTD general administration over direct cost, mean of RY2022 to RY2025 = 0.209. |
| `electricityPricePerKWh` | 0.1781 | 0.13 | derived | EU: 0.12 EUR per kWh net, conventional power, price base 2016 (A2 pdf p16 / printed p13, Table B-18), times 1.4845. US: US commercial average 13.19 cents per kWh, November 2025 (EIA Table 5.6.A, secondary). The NTD utilities per propulsion kWh of Portland, 0.195, is an upper bound. |
| `cabinSpareRatio` | 0.06 | 0.06 | derived | Share of the cabins in service that is added as spare cabins. London Emirates Air Line: 36 cabins, 34 in service, 36 / 34 - 1 = 5.9 % (R1). The same at both levels. |
| `cabinLifetimeYears` | 25 | 25 | sourced | A2 Table B-15: cabins 25 years. The same at both levels. |
| `cabinMaintenanceShareOfPricePerYear` | 0.035 | 0.035 | sourced | A2 Table B-13 col. 3: 35.0 per mille of the cabin purchase price a year (A3 Formblatt 7-3 field 12). The same at both levels. |

The energy model inputs are also in the cable car blocks (they are the same at both price levels):

| Parameter | Value | Status | Source |
|---|---|---|---|
| `rollingResistanceBase` | 0.0096 | sourced | Szlosarek et al. 2019 (B27): μ(v) = 0.0096 + 0.0052 s/m x v |
| `rollingResistancePerMps` | 0.0052 s/m | sourced | same |
| `driveEfficiency` | 0.90 | sourced | same |
| `airDragShareOfRolling` | 0.04 | sourced | same, after Zegg 2010 |
| `paxMassKg` | 80 | sourced | same. The standard method of the Standardisierte Bewertung uses 16 kg per place at full load (A3 pdf p144 / printed p121), which is a different convention. |
| `regenEfficiency` | 0.80 | unsourced | No ropeway measurement was found. Regeneration is off by default. |
| `stationAuxKw` | MDG 15; others 20 | unsourced | The German tables have no auxiliary term. Range 5 to 40 kW per station. |

### Cable car: parameters that depend on the technology

| Parameter | MDG | BDG | TDG | TDG_TRI | Status | Source |
|---|---|---|---|---|---|---|
| `capexPerKmAllIn`, EU | 20 M | 30 M | 40 M | 40 M | MDG, TDG, TDG_TRI derived; BDG unsourced | USD 2025 per km, with stations, cabins, planning and contingency. MDG: median of Ajaccio 14.3, Berlin IGA 13.9, Cablebús 18.4 and 17.6, Câble C1 34.7, Mi Teleférico 31.8, Bonn 46.1 (range 10 to 45). TDG: Toulouse 39.9, Wuppertal 44.6, Koblenz 26.4, Burnaby 72.2 (range 25 to 70). BDG: interpolated, no bicable data (range 15 to 55). TDG_TRI: same as TDG (design call). No German standard value exists; Bonn's 66 M EUR over 3.8 km is 17.4 M EUR per km (price base 2019, including planning and a 30 % buffer, B3). |
| `capexPerKmAllIn`, US | 50 M | 60 M | 70 M | 70 M | MDG, TDG, TDG_TRI derived (judgement); BDG unsourced | Median of the US urban proposals Austin 43, Branson 26, Burnaby 65, Georgetown-Rosslyn 107 is 54, rounded to 50 (range 25 to 110). TDG: Burnaby 58 to 72, Georgetown-Rosslyn 101 to 113, Portland 91 (reversible, upper check; range 45 to 120). BDG: interpolated (range 30 to 110). All are pre-construction estimates. |
| `cabinPrice` (USD per cabin) | 47,545 | 183,359 | 319,173 | 319,173 | MDG, TDG, TDG_TRI derived; BDG unsourced | MDG: Telluride 2016, Doppelmayr option of 18 added cabins for about 638,000 USD (8 seats, step-up boarding) = 35,444 USD a cabin, times 1.3414 (CPI 2016 to 2025); a resort cabin, the only cabin price found (P2, R3). TDG: Wuppertal vehicles 9,460 kEUR (2016) for 44 cabins = 215,000 EUR a cabin (A8a Table 1), times the exact USD 2025 per EUR 2016 factor (1.1067 x 1.3414, rounded 1.4845 in the [money table](#money-one-currency-and-price-base)), without the risk and planning surcharges. BDG: midpoint of MDG and TDG. TDG_TRI: the TDG value (design call). The same at both price levels. |
| `referenceCabinsPerKm` (installed cabins per km of line) | 28.8 | 22.4 | 16.0 | 16.0 | MDG, TDG, TDG_TRI derived; BDG unsourced | The cabin density that `capexPerKmAllIn` already holds (R1). MDG: median of the seven MDG projects of the capex median (Ajaccio 11.3, Creteil Cable 1 23.3, Bonn 26.5, Cablebus line 2 28.8, Cablebus line 1 41.0, Berlin IGA 42.7, Mi Teleferico 44.3; range 11 to 44; Bonn's 95 cabins are read as in service, as the energy calibration reads them, times 1.06). TDG: median of Toulouse 5.6, Wuppertal 16.0, Koblenz 20.2 (Wuppertal's 44 cabins are the ordered fleet, A8a: the vehicle cost covers 44 cabins, so they count as installed, unlike Bonn's). BDG: midpoint. TDG_TRI: the TDG value. The same at both price levels. A file that overrides `capexPerKmAllIn` with the figure of a real project also sets `referenceCabinsPerKm` to that project's installed cabins per km. |
| `cabinMassKg` | 500 | 3,500 | 3,500 | 3,500 | MDG, TDG, TDG_TRI sourced; BDG unsourced | A2 pdf p15 / printed p12, Table B-14: guide values for the Einseilumlaufbahn (500 kg) and the 3S-Bahn (3,500 kg). No 2S row, so BDG takes the TDG value without scaling by cabin size. |
| `ropeMassKgPerM` | 10 | 8 | 8 | 8 | same | A2 pdf p15 / printed p12, Table B-14: Förderseil 10 kg per m, Zugseil 8 kg per m. |
| `kwhPerCabinHour` | 7.0 | 8.0 | 8.5 | 8.5 | MDG, TDG, TDG_TRI derived; BDG unsourced | MDG: Bonn 7.6, ski line 5.75. TDG: Wuppertal 8.6 (A8a pdf p17 / printed p11). BDG: interpolated. |
| `kwPerKmOfLine` | 150 | 140 | 137 | 137 | same | MDG: Doha 125 to 150, Bonn 191. TDG: Wuppertal 2.2 GWh a year over 16 h x 365 on 2.75 km. BDG: interpolated. |
| `calibrationFactor` | 1.70446 | 0.33209 | 0.33209 | 0.33209 | derived | B1, B4 (MDG), A8, A8a (TDG, BDG and TDG_TRI): see "Energy calibration" below |

The cable car cost formulas are those of the design (section 12.2): capital is the sum over the three components of share x capex x AF(*i*, *n*) / 365, with AF(*i*, *n*) = *i* / (1 − (1 + *i*)^−*n*), plus the cabin term (see [Cable car line](#cable-car-line-per-simulated-day)). With the default split and 1.7 % the blended factor is 0.0417 per year. The calibration factors of the energy model are explained under "Energy calibration".

### Energy calibration

The physics model of the hourly energy (design section 12.3, `CablecarEnergyModel`) scales its rolling term (not gravity, not the station auxiliaries, not regeneration) by a `calibrationFactor` per technology, so that it reproduces the average power of its anchor line with that line's inputs: factor = (anchor power x drive efficiency - auxiliary power - gravity power) / rolling power (coordinator's call, 2026-10-30). The factor is computed once from the inputs below and written into the defaults (status `derived`). A test (`CablecarEnergyModelTest.calibrationFactorsReproduceTheAnchors`) recomputes it and checks that the model gives 725 kW (Bonn) and 377 kW (Wuppertal) within 0.5 kW.

| Input | MDG, anchor Bonn (B1, B4) | TDG, anchor Wuppertal (A8, A8a) |
|---|---|---|
| Line length, stations, cabins in service | 3.8 km, 5, 95 | 2.75 km, 3, 44 |
| Rope speed | 6 m/s | 7.5 m/s |
| Hours of operation | 17 | 16 (assumed) |
| Persons per cabin (average over the line) | 1.6 (15,000 a day) | 8 (assumed) |
| Persons on the line at one time | 152 | 352 |
| Flow, both directions together | 864 persons an hour | 3,456 persons an hour |
| Height difference | none given, taken as 0 | 165 m; equal flows up and down, so the net gravity power is 0 |
| Cabin mass, rope mass, auxiliaries per station | 500 kg, 10 kg/m, 15 kW (defaults) | 3,500 kg, 8 kg/m, 20 kW (defaults) |
| Average power of the anchor | 725 kW (4.5 GWh a year) | 377 kW (2.2 GWh a year) |
| Factor | 1.70446 | 0.33209 |

- The Wuppertal anchor runs all 44 ordered cabins (the fleet that A8a prices, counted as installed in the TDG density), and the TDG factor is fitted on that.
- The MDG factor is above 1, as expected for the sourced resistance (design 12.3: the model is 17 to 36 % below Bonn). The TDG factor is below 1: with the Table B-14 cabin mass of 3,500 kg (3S guide value), 44 cabins and the monocable resistance of Szlosarek et al. applied to a tricable line, the uncalibrated model gives about 1,000 kW, 2.7 times the Wuppertal planning figure. The factor absorbs that, so for TDG it is a fitted constant and not a correction of a small gap.
- BDG and TDG_TRI take the TDG factor, because bicable and tricable lines both run on track ropes (design 12.3). BDG masses are the TDG values, unscaled.
- The factors depend on the energy inputs. A user cost file is merged key by key with the defaults, so an overridden mass or the auxiliaries change the model but not the factor; override the factor too. If a cost file overrides a mass or the auxiliaries, the factor still fits the defaults' inputs, not the override.
- The anchors are planning figures (status L), the Wuppertal hours, load and the height flows are assumptions, and Bonn's height difference is unknown.
- Wuppertal: the research notes give a net gravity power of about 14 kW; the symmetric-flow assumption leaves it out, which would lower the TDG factor by about 5 % (0.332 to 0.316: (279.3 - 14) / 841 kW of rolling power).
- The uncalibrated TDG model gives about 1,000 kW, which lies inside the 600 to 1,000 kW that the Wuppertal review quotes. So the 377 kW anchor itself is a doubt, and the TDG factor of 0.33 may fit a low planning figure.
- The hourly power `pElKw` is signed. With regeneration on, a negative hour is net feed-in; a cost model sums the signed kWh and credits them at the electricity price.
- The modes `perCabinHour` and `kwPerKm` do not use the factor.

### Energy modes and regeneration

Each `cablecar` block of the cost file selects the energy model of its technology and price level with two optional attributes (design section 12.3). A block that leaves them out keeps the value it has (the defaults' value for a block of the defaults), and the shipped defaults give `energyMode="physics"` and `regeneration="false"` on every block, so a run without these attributes computes as before they existed.

| Attribute | Values | Energy of a clock hour |
|---|---|---|
| `energyMode` | `physics` (default) | The physics model above, with the calibration factor. |
| | `perCabinHour` | a power, `kwhPerCabinHour` x the cabins in service, times the operating time of the hour, a quick estimate. |
| | `kwPerKm` | `kwPerKmOfLine` x the line length in km, over the operating time of the hour, a quick estimate. |
| `regeneration` | `false` (default) | Nothing is fed back: `regenerated` is 0, and `P_el` is at least the station auxiliaries over the drive efficiency. |
| | `true` | In an hour whose passengers going down outweigh the calibrated rolling power, `regenEfficiency` x that surplus is fed back and subtracted from `P_el`, which can then be negative (net feed-in, a credit at the electricity price). Only with `energyMode="physics"`; with another mode it is a `COSTS` problem. |

Regeneration is off by default because no ropeway measurement of it was found, and `regenEfficiency` (0.80) is unsourced. The run writes both attributes of every block into `output_cablecarCosts.xml`, so a reanalysis computes the energy as the run did, and the dashboard's settings table shows them.

```xml
<costParameters currency="USD" priceYear="2025">
	<!-- MDG lines at the US level are estimated per cabin-hour; TDG lines feed back power on downhill-heavy hours -->
	<cablecar technology="MDG" priceLevel="US" energyMode="perCabinHour"/>
	<cablecar technology="TDG" priceLevel="US" regeneration="true"/>
</costParameters>
```

### Buses

| Parameter | `diesel40ft_US` | `battery40ft_US` | `diesel12m_DE` | `battery12m_DE` |
|---|---|---|---|---|
| `purchasePrice` (USD) | 456,000 (derived) | 1,089,000 (derived) | 350,269 (derived) | 655,342 (derived) |
| `chargingInfrastructurePerBus` (USD) | | 154,000 (derived) | | |
| `vehicleLifetimeYears` | 12 (sourced) | 12 (sourced) | 12 (sourced) | 12 (sourced) |
| `spareRatio` | 0.20 (unsourced) | 0.20 (unsourced) | 0.20 (unsourced) | 0.20 (unsourced) |
| `overheadShareOfDirectCosts` | 0.30 (derived) | 0.30 (derived) | 0.30 (unsourced) | 0.30 (unsourced) |
| `vehicleOperationsPerRevenueHour` (USD) | 62.6 (derived) | 62.6 (unsourced) | none | none |
| `vehicleMaintenancePerRevenueMile` (USD) | 2.47 (sourced) | 2.47 (unsourced) | | |
| `facilityMaintenancePerRevenueMile` (USD) | 1.61 (sourced) | 1.61 (unsourced) | | |
| `fuelLitresPer100km` | 42.2 (derived) | | 32.0 (sourced) | |
| `fuelPricePerLitre` (USD) | 0.957 (derived) | | 1.1134 (derived) | |
| `kwhPerKm` | | 1.4 (unsourced) | | 1.96 (sourced) |
| `electricityPricePerKWh` (USD) | | 0.13 (derived) | | 0.1781 (derived) |

A bus type must give four common parameters (`purchasePrice`, `vehicleLifetimeYears`, `spareRatio`, `overheadShareOfDirectCosts`) and one complete energy set (diesel: litres and price; battery: kWh and price). Its labour is optional: `vehicleOperationsPerRevenueHour` and one maintenance set (the two rates per revenue mile, or the rate per vehicle-year and per vehicle-km; a bus type that gives both sets is a `COSTS` problem). The German presets have no labour, because labour is never converted from Germany. `BusCosts.missingLabourParameters()` lists what a bus type lacks; a cost model reports a `COSTS` problem for a transit line that is mapped to such a bus type, so a German scenario supplies its own maintenance and operations in its cost file. `chargingInfrastructurePerBus` is optional.

Sources and derivations:

- **`purchasePrice`, US.** Diesel: the base price of 414,391 USD of the Arkansas joint contract (April 2022, C4) times the CPI factor 1.1001; options are extra, so it is a lower bound. Battery: 990,359 USD per bus (Rock Region 2022, C4) times 1.1001, and 700,000 USD of charging infrastructure per five buses, 154,000 per bus.
- **`purchasePrice`, German.** 310,000 EUR (diesel) and 580,000 EUR (battery) for a 12 m solo bus, data year 2025 (PwC E-Bus-Radar, C2), times 1.1299. The Standardisierte Bewertung has no bus prices.
- **`vehicleLifetimeYears`.** 12 years, annuity factor 0.0928 at 1.7 % (A2 pdf p15 / printed p12, Table B-15).
- **`vehicleOperationsPerRevenueHour`, `...MaintenancePerRevenueMile`, `overheadShareOfDirectCosts`.** NTD Sioux Area Metro RY2025 (C1): vehicle operations 70.41 USD per revenue hour less 7.80 for fuel; vehicle maintenance 2.47 and facility maintenance 1.61 USD per revenue mile; administration 1,677,671 over direct costs 5,618,746 = 0.299. The shipped US values give 7,272,372 USD for 48,266 revenue hours and 543,914 revenue miles (operations 3,021,452; maintenance 2,219,169; fuel 353,511; overhead 30 %), against the NTD operating expense of 7.30 M USD (7,296,417): -0.33 %. The gap is the fuel, computed as litres times price here and as 7.80 USD per hour in the NTD split, and rounding of the rates. The cost model pins the figure.
- **Fuel.** 5.57 miles per US gallon in RY2025 (C1) is 42.2 l per 100 km; the Midwest (PADD II) retail diesel price of 3.621 USD per gallon in 2025 (C12) is 0.957 USD per litre.
- **German presets.** A2 pdf p12-13 / printed p9-10, Table B-12, Standardbus: 0.32 l per km in the city (diesel); 1.96 kWh per km in the city (battery, maximum 200 km a day). The table's maintenance rates (diesel 8,400 EUR per vehicle-year and 0.39 EUR per vehicle-km; battery 11,200 EUR and 0.35 EUR, price base 2016) are labour and are not in the file. Diesel 0.75 EUR per litre and electricity 0.12 EUR per kWh (A2 pdf p16 / printed p13, Table B-18, net, 2016), times 1.4845. The articulated bus (Gelenkbus, 18 m) has other rows (0.44 l per km; battery 2.70 kWh per km) and is not a preset.
- **The German presets have no labour.** Wages and maintenance labour are never converted from Germany (design section 12.1), so `diesel12m_DE` and `battery12m_DE` give no `vehicleOperationsPerRevenueHour` and no maintenance rates. A German scenario supplies them in its own cost file. The overhead share 0.30 of the German presets is the US NTD value reused (`unsourced`).

## The cost model

`CostModel` turns the parameters and the operation of an iteration into the daily costs of every cable car line and of every other transit line that ran (design section 12). `TransitOperationAnalysis` reads the operation from the events. It only observes.

### Operation from the events

Every transit line gets `vehicleKm`, `vehicleHours`, `peakVehicles`, `passengers` and `passengerKm` from the events: `TransitDriverStartsEvent`, the arrivals and departures at facilities, and the persons entering and leaving the vehicle. The distance of a run is the length of the route's network links from the first stop to the last stop reached (no link events are needed). The hours of a run are its last arrival after its first departure minus that departure; the vehicle is in service in the same interval, and the peak is the most intervals that overlap. The cabin-km and cabin-hours of a cable car line therefore equal those of `cablecar_stats.csv` (a grid test checks it). A driver is not a passenger.

Buses see the persons of the simulation only. In a sample below 100 % the cost model multiplies the passengers, the passenger-km and the fare revenue of a bus line by 1 / `cablecar.sampleSize`, so that the cost per passenger is not inflated. The cable car passengers come from the ride analysis, which already has the scale of the full population (companions included); the fare revenue of a cable car line is scaled like the buses'.

### Cable car line (per simulated day)

| Component | Formula |
|---|---|
| `capital` | (blended factor x capex + AF(i, `cabinLifetimeYears`) x cabinCapex) / days; blended factor = sum over the three components of share x AF(i, n); capex = `capexPerKmAllIn` x line length in km; AF(i, n) = i / (1 - (1 + i)^-n); cabinCapex = `cabinPrice` x (fleet - `referenceCabinsPerKm` x line length in km), signed, with fleet = cabins in service x (1 + `cabinSpareRatio`), not rounded |
| `staff` | operating hours x stations x `stationStaffOnDuty` x `staffCostPerHour` |
| `maintenance` | (`maintenanceShareOfCapexPerYear` x capex + `cabinMaintenanceShareOfPricePerYear` x cabinCapex) / days |
| `insurance` | `insuranceShareOfCapexPerYear` x (capex + cabinCapex) / days |
| `energy` | kWh of the day x `electricityPricePerKWh`; the kWh are the signed sum over the clock hours (a negative hour is net feed-in and a credit) |
| `overhead` | `overheadShareOfDirectCosts` x (staff + maintenance + insurance + energy) |

With the default split at 1.7 % the blended factor is 0.0417 per year. The inputs that the specification and the run give:

- **Line length** is the sum of the section lengths, taken from the network links that the supply builder set to the section distances. Stations are the distinct stations of the line's routes.
- **Operating hours** are those of the specification: the first departure of the first route to the last departure plus the travel time, over all routes of the line. Staff uses the exact hours. The energy model works per clock hour of that span, over the operating part of the hour, which is the whole hour except in the first and the last one: the powers of `cablecar_energy.csv` are the averages over the operating part, and the kWh are that power times the operating time. The persons of an hour and their climb therefore count in full however much of the hour the line runs, and the rope, the cabins and the auxiliaries count for the time it runs.
- **Cabins in service** are the round-trip time over the headway of the line (design sections 7.1 and 12.3), from the specification and the schedule, not from the events. The round trip is the sum over the line's routes of the arrival offset of the last stop (the first stop's dwell and rope coupling and every section after it). A line with a single route, one direction only, has a round trip of twice that route's one-way time, because its cabins come back on the same rope. A line runs at one headway all day, as in daily operation, and the validator enforces it (see [Configuration](reference.md#validation-codes)), so the cabins in service are the same in every hour of the span. An assumption for the edges: the cabins are put on the rope before the first departure and taken off after the last run, so the first and the last hour count all of them, over their operating time. The Sioux Falls reference line (two directions of 710 s at 12 s, from 06:00 to the last arrival at 20:11:50) has (710 + 710) / 12 = 118.3 cabins and 118.3 x 14.2 h = 1,680.0 cabin-hours a day. Their installed fleet enters capital, maintenance and insurance through the signed cabin term above, priced against the typical fleet that `capexPerKmAllIn` already holds, so a slower rope at the same headway pays for its extra cabins and a line at the typical density costs its capex alone.
- **The line runs through its whole span**, from the first departure to the last arrival: the rope, the cabins, the station auxiliaries and the staff, also in an hour in which neither direction departs (for example when the two directions run at different times of the day). A stop of the line inside its span would be an operator's choice that the specification does not show. `CostModelTest.theRopeTheCabinsTheStationsAndTheStaffRunThroughTheSpan` pins this.
- **Rope speed** comes from the technology (a technology of the file, its `basedOn` chain, then the built-in ones); a section time that contradicts it stops a new run ([Configuration](configuration.md#technologies), Travel time), and a reanalysis of an older run warns and takes the rope speed. Without one the rope speed is the line length over the sum of the section travel times, and the run logs it.
- **Heights.** A section's height difference is the difference of the stations' `z` in the specification. A section whose stations lack `z` is flat (difference 0). The run logs how many sections have heights and how many are flat. The two directions of a section are merged into one load per section and hour, "up" being towards the higher station (towards the section's `to` station if flat).
- **A line without a technology is costed as the `defaultTechnology`** of the `scenario` element (`MDG` in the shipped file; design section 7.1). The run logs this once per line, with the number of lines costed by their own technology and by the default. A technology that the cost file does not know (a user technology) is costed with the first technology of its `basedOn` chain that the file knows, else with the `defaultTechnology`. Only that final fallback is logged per line; the lines resolved down a `basedOn` chain are counted in an INFO summary.

### Bus line (per simulated day)

| Component | Formula |
|---|---|
| `capital` | peak vehicles x (1 + `spareRatio`) x (`purchasePrice` + `chargingInfrastructurePerBus`) x AF(i, `vehicleLifetimeYears`) / days |
| `staff` | the vehicle operations: vehicle-hours x `vehicleOperationsPerRevenueHour` |
| `maintenance` | vehicle-miles x (`vehicleMaintenancePerRevenueMile` + `facilityMaintenancePerRevenueMile`), or, with the other set, fleet x `maintenancePerVehicleYear` / days + vehicle-km x `maintenancePerVehicleKm` |
| `insurance` | 0 |
| `energy` | diesel: vehicle-km x `fuelLitresPer100km` / 100 x `fuelPricePerLitre`; battery: vehicle-km x `kwhPerKm` x `electricityPricePerKWh` (then `kWh` is the electricity; for diesel it is empty) |
| `overhead` | `overheadShareOfDirectCosts` x (operations + maintenance + energy) |

Vehicle-miles are the vehicle-km divided by 1.609344. The bus type comes from the vehicle type of the line's first departure, through the `lineType` mapping; an unmapped type falls back to the `defaultBusType` (`diesel40ft_US` in the shipped file; logged, with the rate, see above). A line whose bus type lacks the operations rate or a maintenance set (the German presets) is a `COSTS` problem, reported when the run starts: the labour is never costed at 0.

### Unsourced share

Every cost component rests on a set of parameters:

| Component | Parameters |
|---|---|
| cable car capital | `capexPerKmAllIn`, the three shares and lifetimes, the interest rate, `cabinPrice`, `referenceCabinsPerKm`, `cabinSpareRatio`, `cabinLifetimeYears` |
| cable car staff | `stationStaffOnDuty`, `staffCostPerHour` |
| cable car maintenance | `capexPerKmAllIn`, `maintenanceShareOfCapexPerYear`, `cabinPrice`, `referenceCabinsPerKm`, `cabinSpareRatio`, `cabinMaintenanceShareOfPricePerYear` |
| cable car insurance | `capexPerKmAllIn`, `insuranceShareOfCapexPerYear`, `cabinPrice`, `referenceCabinsPerKm`, `cabinSpareRatio` |
| cable car energy | the price and the inputs of the block's energy mode: in `physics` the resistance terms, efficiency, air share, the three masses, `stationAuxKw` and `calibrationFactor`, and `regenEfficiency` with regeneration on (off in the defaults); in `perCabinHour` `kwhPerCabinHour`; in `kwPerKm` `kwPerKmOfLine` |
| bus capital | price, charging infrastructure (if any), lifetime, `spareRatio`, the interest rate |
| bus operations, maintenance, energy | the rates of the set the bus type uses (and `spareRatio` for the per-vehicle-year maintenance set) |
| overhead | its own share and the parameters of the components it is charged on |

A component is unsourced if any parameter of its set has the status `unsourced`, the cabin parameters also on a line whose cabin term is 0. `unsourcedShare` is the sum of the unsourced components over the sum of the positive cost components of the line; it is empty if that sum is 0. A credit (an energy cost below 0 from a net feed-in, see [Energy modes](#energy-modes-and-regeneration)) is in neither sum, so the share always lies in [0, 1]. Without a credit the sum is the line's total. The default diesel bus is unsourced only through the `spareRatio`, so its share is the capital's share of its total.

### Checks

- **NTD, Sioux Area Metro 2025.** 48,266 revenue hours, 543,914 revenue miles, 18 buses at peak, the shipped US diesel rates: the operating cost (everything but the capital) is 7,272,372 USD a year, 0.33 % under the NTD operating expense of 7,296,417 USD. The difference is the fuel, here litres x price (42.2 l per 100 km x 0.957) against the NTD 7.80 USD per hour, and rounding of the rates. `CostModelTest.ntdCheckReproducesSiouxAreaMetro` pins 7,272,372 +- 1 and the 0.5 % band.
- **Bonn, EU level.** Inputs: Bonn's own capex, 155 M EUR x 1.1299 = 175,134,500 USD on 3.8 km (`capexPerKmAllIn` overridden, and `referenceCabinsPerKm` set to Bonn's own installed density, the Bonn entry of the R1 list: 95 cabins in service x 1.06 / 3.8 km = 26.5 per km, so the cabin term is 0; everything else the EU `MDG` defaults), 5 stations, 17 hours a day (06:00 to 23:00), 95 cabins, 864 persons an hour on the line (the anchor of the energy calibration, 725 kW and so 12,325 kWh a day). The operating cost (without capital) is 4,286,221 USD a year (staff 1,033,133, maintenance 2,101,614, insurance 350,269, energy about 801,200; overhead 0 at the EU level), 2.7 % below Bonn's planning figure of 3.9 M EUR = 4,406,610 USD. `CostModelTest.bonnCheck` pins 4,286,221 +- 1. The capital adds about 7.3 M USD a year (175.1 M USD at the blended factor 0.0417). **Side figure:** the generic EU `MDG` capex of 20 M USD per km on a line of Bonn's size (76 M USD) gives 2,882,963 USD a year; it is far below Bonn because Bonn's own capex is 2.3 times the generic one. Its cabin term is negative: 95 x 1.06 = 100.7 installed cabins against 28.8 x 3.8 = 109.44 typical ones, so -8.74 cabins x 47,545 USD at 3.5 % maintenance and 0.2 % insurance a year, -15,375 USD (`CostModelTest.genericMdgCapexOnALineOfBonnsSize`). The design stated 4.72 M USD (+7 %) for the Appendix A defaults; see doubt 4. **The route times of the check are constructed, not Bonn data:** two directions of 760 s at a headway of 16 s, a round trip of 1,520 s chosen so that 1,520 / 16 = 95 cabins (Bonn's own headway is about 13 s, research note `2026-10-30-v2-german-cost-tables.md`).
- **Simulated against real service.** The simulated Sioux Falls bus network runs much more service than the real one, so its simulated cost is higher than the NTD value.

### Output files

Both files are written in the iterations that write per-iteration files (see [Analysis](analysis.md#files)), into `ITERS/it.N`, with `global.defaultDelimiter`. All amounts are USD at the price base of the cost file, per simulated day; `capital` and `insurance` are the annual amount over `finance.daysPerYear` (365 by default). With `cablecar.analysis` off nothing is written. A run without a cable car (`--no-cablecar`) writes `cablecar_costs.csv` for its buses; there is no `cablecar_energy.csv`. At startup the run writes the effective cost parameters (the defaults merged with `cablecar.costsFile`) as `output_cablecarCosts.xml`, like `output_cablecar.xml`. The reanalysis of a run reads that file, so a relative `costsFile` cannot break it, and writes both files with the fare revenue of a fare handler that sees the events again (without a population it cannot read ages, so a fare with age classes gives the general fare there, which is logged). A run from before the parameter file existed has none: the reanalysis then uses the shipped defaults and logs a warning.

**`cablecar_costs.csv`**, one row per cable car line and per transit line that ran:

| Column | Meaning |
|---|---|
| `mode` | `cablecar`, or the transport mode of the transit line |
| `line` | the specification line id for a cable car, else the transit line id |
| `capital`, `staff`, `maintenance`, `insurance`, `energy`, `overhead`, `total` | The components above. `staff` is the vehicle operations of a bus. `energy` can be negative (net feed-in). |
| `vehicleKm`, `vehicleHours` | From the events. |
| `passengers`, `passengerKm` | Boardings and passenger-km (see above for the scale). |
| `costPerPassenger`, `costPerPassengerKm` | `total` over the passengers or passenger-km; empty at 0. |
| `kWh`, `kWhPerPassengerKm` | Electric energy of the day, signed; empty for a diesel bus. |
| `fareRevenue` | The line's share of the fares from `PtFareHandler.revenueByLine()` (design section 9), 0 without a fare. |
| `unsourcedShare` | See above. |
| `fleet` | The installed vehicles, not rounded: for a cable car line the cabins in service x (1 + `cabinSpareRatio`), for a bus line the peak vehicles x (1 + `spareRatio`), the fleets that the capital uses. |

**`cablecar_energy.csv`**, one row per cable car line and clock hour: `line`, `hour`, `P_roll`, `P_grav`, `P_aux`, `P_el`, `regenerated` (kW) and `kWh`, as the energy model gives them. The powers are averages over the operating part of the hour and `kWh` is `P_el` times the operating time, so in the first and the last hour `kWh` is less than `P_el` (see "Operating hours" above).

The KPI file `cablecar_stats.csv` has `costPerDay` (the `total`) and `kWh` of every cable car line at the end of its columns, in every iteration.

## Doubts

1. **The mixed price level.** Appendix A of the design priced the cable car at European levels and the bus at US levels. The US level exists to make the comparison in Sioux Falls consistent, but the two price levels differ by a factor of 2 to 2.5 in capex. Which one a scenario uses is its decision (`scenario`).
2. **Capex spans an order of magnitude.** The EU level spans 10 to 45 M USD per km for MDG, the US level 25 to 110. The defaults are medians of heterogeneous projects, not estimates for a specific line. Every US figure is a pre-construction estimate; Portland ran 3.7 times over its first budget. Price years and lengths are assumed for Georgetown-Rosslyn (2016), Austin (2017), Burnaby (the C$210 M listing shows no year) and Branson (8 miles); the Branson length changes the per-km value by a factor of 1.5 either way.
3. **Staff per station is the weakest and most influential value.** The US value of 4.0 (range 1.3 to 9) is fitted to two plants (Portland: 94 % of its NTD cost is a contractor; Mountain Village: no cost split), so it is a calibration, not a test. A new automated urban line may be nearer 1.3 to 2. The US operating cost carries a band of about plus or minus 50 %. The EU value of 1.0 follows the German method; for automated systems without local staff the method asks for a separately agreed rate.
4. **The EU defaults changed against the design's Appendix A.** The Standardisierte Bewertung tables were read after Appendix A was written, and the tables win: one person per station (was 1.3), no overhead surcharge (was 10 %), the electricity price of Table B-18 (was 0.12 USD, unsourced), cabin and rope masses of Table B-14 (were unsourced), and the lifetimes. The Bonn check moved in three steps: the design stated 4.72 M USD a year against Bonn's planning figure of 3.9 M EUR = 4.41 M USD (+7 %); Task 31 re-estimated about 4.22 M USD (-4 %) with the new values; the cost model gives 4.29 M USD (-2.7 %). The estimates priced the capex-based items on Bonn's own capex (155 M EUR = 175.1 M USD), which is what the check does too. The generic MDG capex of 20 M USD per km would give only 2.88 M USD on a line of Bonn's size, because Bonn costs 2.3 times the generic value.
5. **Lifetimes.** The design's structures at 50 years rest on one NKU (Wuppertal) and sit between the German 30 (supports) and 60 (stations). The 15 years for cabins and ropes is a blend of unsourced weight: German rows are 25, 30 and 10. The German table has no row for foundations. The NTD useful-life flag for Telluride shows that US operators run cabins beyond 25 years (52 of 71 cabins after 29 years).
6. **Maintenance.** One flat 1.2 % comes from a 2006 price-base NKU that is not comparable with the 2016+ tables. The German 2016+ rates are 0.9 to 1.5 % per part, and cabins 3.5 % of the cabin price. The Bonn NKU poster implies 0.71 % of 66 M EUR for the fixed infrastructure, on a different definition.
7. **The German presets are incomplete on purpose.** Labour (operations and maintenance) is never converted from Germany, so the German bus types lack it; a scenario that maps a line to such a type must supply the rates, and the cost model reports a `COSTS` problem otherwise. The Standardisierte Bewertung maintenance rates (Table B-12) are recorded in the research note `2026-10-30-v2-german-cost-tables.md` for a scenario author who wants to use them.
8. **Insurance and overhead.** No German table has insurance. The EU overhead of 0.0 rests on the German staff rate (39 EUR per hour) carrying management cost; the EU level uses the US loaded wage of 33.3 USD per hour instead (German wages are not converted), which may not carry it. The EU default is therefore biased towards a lower operating cost than the earlier 10 %. The US overhead of 0.21 comes from one contractor-run agency; the bus overhead of 0.30 from another.
9. **Energy.** The sourced μ values come from ski ropeways at 3 to 5 m/s. Station auxiliaries, regeneration and (for BDG) masses have no source. The standard method of the Standardisierte Bewertung (A3 Formula 52) is a full-load figure and lies 25 % (Bonn) to 80 % (Wuppertal) above the planning figures; its fraction layout was garbled in the extraction, so it is not used. Bonn's 4.5 GWh a year is a planning basis; Wuppertal's 2.2 GWh a year is a derivation from Koblenz.
10. **NTD operating cost includes the contractor.** RY2024 and RY2025 expenses of Sioux Area Metro are 97 % purchased transportation; the cost split by function is a contract allocation. The simulated Sioux Falls bus network runs much more service than the real one, so its simulated cost is higher than the NTD figure.
11. **Fleet and bus class.** Sioux Area Metro has 26 buses for 18 in peak service (spare ratio 0.44, the default is 0.20), and the NTD bus class is 35 to 40 ft.
12. **Currency.** The CPI-U understates construction price growth (+13 % on 2016 values if the construction index is used, see above).
13. **Sources that were not fully read.** Several US sources are search-tool summaries (Austin, Burnaby, LA ART, SMART, ggwash) or Wikipedia and are marked secondary; no US feasibility study PDF was read. Roosevelt Island is not an NTD reporter. The Bonn poster (B3) was read from a text extraction in which the labels and numbers were matched by order and by sums.
14. **Correction to the earlier notes.** The first research note counted "86 M EUR after a 30 % surcharge" for Bonn. The poster says the 66 M EUR (net, including planning, price base 2019) already contains the 30 % buffer, so 86 M double-counts it.
15. **Cabin prices and densities.** The MDG cabin price rests on one resort cabin, the TDG price on one planning table, and BDG and TDG_TRI are not sourced (a midpoint and the TDG value). The reference densities are medians of 7 (MDG) and 3 (TDG) projects, with ranges of 11 to 44 and 6 to 20 cabins per km, so the sign and size of a line's cabin term depend on which projects stand for the typical density.

## Source register

The register of the research notes has 60 entries; these are the ones the defaults cite. Mode: D read directly (page or API), B read in the browser, S only through a search tool's text extraction (not verified page by page), P a PDF read in full by text extraction. The full register is in the research notes of the design history, which lives in the Sioux Falls study: [`2026-10-29-v2-costs-energy.md`](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/design-history/matsim-cablecar/research/2026-10-29-v2-costs-energy.md) (section 1.9); the notes [`2026-10-30-v2-german-cost-tables.md`](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/design-history/matsim-cablecar/research/2026-10-30-v2-german-cost-tables.md) and [`2026-10-30-v2-us-cable-car-costs.md`](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/design-history/matsim-cablecar/research/2026-10-30-v2-us-cable-car-costs.md) add the German tables and the US values.

| Id | Mode | Source | Used for |
|---|---|---|---|
| A2 | P | Standardisierte Bewertung 2016+, Anhang 1 "Datenvorgaben, Kosten- und Wertansätze", Stand 12.07.2022. https://www.bmv.de/SharedDocs/DE/Anlage/E/standardisierte-bewertung-2016plus-anhang-1-datenvorgaben-kosten-und-wertansaetze.pdf?__blob=publicationFile | Tables B-12 (buses), B-13 (cable car maintenance, the cabin maintenance rate, energy factor), B-14 (masses), B-15 (lifetimes, the cabin lifetime, staff cost), B-18 (energy prices), B-19 (infrastructure lifetimes and maintenance) |
| A3 | P | Standardisierte Bewertung 2016+, Verfahrensanleitung. https://www.bmv.de/SharedDocs/DE/Anlage/E/standardisierte-bewertung-2016plus-verfahrensanleitung.pdf?__blob=publicationFile | Real interest rate 1.7 % (p101), price base 2016 (glossary), one person per station and no overhead (p145), energy formulas (pp. 144-145) |
| L | P | BMV, Leitfaden "Urbane Seilbahnen im öffentlichen Nahverkehr" (Drees & Sommer, VWI). https://www.bmv.de/SharedDocs/DE/Publikationen/G/leitfaden-urbane-seilbahnen-im-oeffentlichen-nahverkehr.pdf?__blob=publicationFile | Method statements, chapter 7 (pp. 111-113): cabins as vehicles with 25 years, planning surcharge 10 % |
| A8, A8a | P | Wuppertal Seilbahn NKU: Anlage 03 "Standardisierte Bewertung, Nutzen-Kosten-Untersuchung", March 2017 (price base 2006); AE5 "Erwartbare Investitions- und Betriebskosten I" (2016); OPB Stellungnahme. https://www.wuppertal.de/pdf/Anlage_03_Standardisierte_Bewertung__Nutzen-Kosten-Untersuchung_.pdf | Maintenance 1.2 %, foundation lifetime 50 years, staffing, energy 2.2 GWh, TDG cabin price (Table 1, vehicles) |
| B1 | D | SWB Bus und Bahn, "Neuer Sachstand zur Bonner Seilbahn". https://www.swb-busundbahn.de/aktuelle-meldungen/details/neuer-sachstand-zur-bonner-seilbahn/ | Bonn 2026 figures (3.9 M EUR a year) |
| B3 | S | Bonn, info poster "Nutzen-Kosten-Untersuchung, Die Rechnung". https://www.bonn.de/medien-global/amt-61/seilbahn/infoplakate/Seilbahn_Infoplakat_Nutzen-Kosten-Untersuchung_Rechnung.pdf | Bonn 2019: 66 M EUR including the 30 % buffer |
| B4 | S | Bonn city page "Sicherheit, Betrieb und Technik". https://www.bonn.de/themen-entdecken/verkehr-mobilitaet/seilbahn/inhaltsseiten/zu-sicherheit-betrieb-und-technik-.php (the page returns 403; read through a search tool's text extraction) | Bonn energy (about 4.5 GWh a year, 725 kW average) and hours (17 h a day) |
| B25 | B | Tahmasseby (2021), Doha cable car study, Journal of Unmanned Vehicle Systems. https://cdnsciencepub.com/doi/full/10.1139/juvs-2020-0028 | Insurance (Burnaby), Doha energy per km |
| B27 | B | Szlosarek et al. (2019), Public Transport 11: 617-635. https://link.springer.com/article/10.1007/s12469-019-00212-1 | Energy model: μ, efficiency 0.90, 4 % air resistance, 80 kg per person |
| C1 | D | NTD, data.transportation.gov, Sioux Area Metro (NTD ID 80002): `ekg5-frzt`, `wwdp-t4re`, `dkxx-zjd6`, `j5uj-anzx`, `8ehq-7his`, `nimp-626k`, `uyv8-9jek`, filtered by `ntd_id=80002` | Bus operations, maintenance, fuel economy, overhead, wages |
| C2 | D | PwC E-Bus-Radar via boerse-online.de (dpa, 15.03.2026) and electrive.net (02.04.2026) | German bus prices |
| C4 | D | Arkansas Democrat-Gazette, 27.04.2022. https://www.nwaonline.com/news/2022/apr/27/rock-region-metro-approves-56m-purchase-of-its/ | US bus prices |
| R1 | D, S | Research note `2026-10-29-v2-costs-energy.md`, section 1.2a: capex of the European projects (Ajaccio, Berlin IGA, Cablebús, Câble C1, Mi Teleférico, Bonn, Toulouse, Wuppertal, Koblenz, Burnaby) | Capex per km, EU; reference cabin density (MDG, TDG); cabin spare ratio (London) |
| R2 | D, S | Research note `2026-10-29-v2-costs-energy.md`, section 1.4b: observed energy (Bonn 7.6 kWh per cabin-hour, ski line 5.75, Doha 125-150 kW per km, Wuppertal) | Energy rates per cabin-hour and per km |
| R3 | D (secondary) | Research note `2026-10-30-v2-us-cable-car-costs.md`, sections 2 and 3: US and Canadian capex per km and the proposed US parameter set | Capex per km, US; MDG cabin price (Telluride, with P2) |
| B23 | S | Burnaby Mountain gondola transit feasibility study, TransLink 2018. https://www.translink.ca/-/media/translink/documents/plans-and-projects/rapid-transit/burnaby-mountain-gondola/2018-burnaby-mountain-gondola-transit-feasibility-study.pdf | Burnaby capex and insurance |
| C6 | D | sustainable-bus.com, "Electric bus range: focus on electricity consumption". https://www.sustainable-bus.com/news/electric-bus-range-focus-on-electricity-consumption-a-sum-up/ | Battery bus kWh per km |
| C12 | S | FRED GASDESMWA (Midwest diesel) and EIA state electricity profile | Diesel price |
| D1, D2 | D | FRED: EXUSEU (annual USD per EUR) and CPIAUCNS (CPI-U annual average). https://fred.stlouisfed.org/graph/fredgraph.csv?id=EXUSEU and `id=CPIAUCNS` | Conversion factors |
| N1, N2, N3, N4, N5, N6 | D | NTD mode TR (aerial tramway), data.transportation.gov: `ekg5-frzt`, `wwdp-t4re`, `dkxx-zjd6`, `j5uj-anzx`, `8ehq-7his`, `nimp-626k`; Portland Streetcar (00058) and Town of Mountain Village (80256) | US cable car operating cost, insurance, overhead |
| P1 | D (secondary) | LiftBlog, 2016-11-08, "Georgetown-Rosslyn gondola is viable". https://liftblog.com/2016/11/08/georgetown-rosslyn-gondola-is-viable-study-says/ | US capex |
| P2 | D (secondary) | LiftBlog, 2016-11-07, "Telluride weighs future of Mountain Village gondola". https://liftblog.com/2016/11/07/telluride-weighs-future-of-mountain-village-gondola/ | Telluride capex, cabin price |
| P3 | D (secondary) | KY3, "Plans for $260 million gondola project move forward in Branson". https://www.ky3.com/content/news/Plans-for-260-million-gondola-project-move-forward-in-Branson--485966931.html | Branson capex |
| P4 | D (secondary) | Wikipedia: Portland Aerial Tram; Roosevelt Island Tramway | Portland, Roosevelt Island capex |
| P5 | S | Search summaries: Community Impact, Bond Buyer, KXAN (Austin); BIV, BurnabyNow, TransLink (Burnaby); LA City Clerk and press (LA ART) | US capex (secondary) |
