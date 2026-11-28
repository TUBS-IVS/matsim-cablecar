# Internals 4: costs, energy and fare

[Internals index](../README.md) | User pages: [Costs](../costs.md), [Configuration: Pt fare](../configuration.md#pt-fare)

Package names are relative to `org.matsim.contrib.cablecar`. "Design" means [`specs/2026-10-29-cablecar-v2-design.md`](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/design-history/matsim-cablecar/specs/2026-10-29-cablecar-v2-design.md) in the design history of the Sioux Falls study.

## In plain words

After every simulated day the contrib answers two money questions, and a third one runs during the day.

1. **What did the day cost the operator?** For each cable car line and each bus line the contrib adds up: paying off the building (capital), station staff or bus drivers, maintenance, insurance, electricity or fuel, and a share for overhead. This is only a report. It never changes what the simulated people do.
2. **How much electricity did the cable car use?** The contrib runs a small physics formula for every clock hour: moving the cabins and the rope, lifting the passengers uphill, and keeping the stations powered.
3. **What do the passengers pay?** (The only part that acts during the day.) When a simulated person first boards a bus or cabin on a trip, the contrib charges the fare once for the whole trip, plus an optional extra for trips that use a cable car. Charging means a money message that lowers the person's score. At the end of the day the same fares are split over the lines the person rode, to show each line's revenue next to its costs.

A small example (illustrative numbers, not output of a run). A 3 km cable car line at the US level costs 50 million USD per km to build, so 150 million. The contrib turns that into a yearly payment (about 4.17 % of 150 M = 6.25 M per year) and divides by 365: about 17,100 USD per day. Staff, maintenance, insurance and electricity are added the same way, day by day. A person who rides a bus (4 km) and then the cable car (1 km) pays a trip fare of 1.50 plus a cable car surcharge of 0.50. The fare is split 4:1 by distance: the bus line books 1.20, the cable car line books 0.30 plus the whole 0.50 surcharge, 0.80.

Terms used on this page, explained once:

- **Agent**: a simulated person. **Event**: a timestamped message that the simulation writes, for example "person P entered vehicle V at 07:12:03". Most code here only listens to events.
- **Capex**: the investment cost of building. **Annuity factor** (AF): the share of an investment that is paid per year when it is paid off over its lifetime at an interest rate; the formula is in section 3.
- **Headway**: the time between two cabins (or buses) of a line.
- **Revenue hour / vehicle-hour**: one hour that a vehicle is in service. **Passenger-km**: one passenger carried one kilometre.
- **Sample**: a run with only a share *f* of the population (for example 25 %). `cablecar.sampleSize` carries *f*; numbers that count people must be scaled back by 1/*f*.
- **Status** of a cost parameter: `sourced` (read from a source), `derived` (computed from sourced values or a judgement based on them), `unsourced` (no source, and the source text says so).

## Classes at a glance

| Class (package-relative path) | Role | Key methods |
|---|---|---|
| `costs/CostParameters` | Immutable holder of all cost parameters (finance, cable car blocks per technology and price level, bus types, line type mapping, scenario defaults). Names of all parameters are its constants. Counts bus type lookups. | `cablecar(tech[, level])`, `busType(id)`, `busTypeOfVehicleType(vt)`, `cablecarEnergyParameters(mode, regen)`, records `Param`, `Finance`, `CablecarCosts`, `BusCosts`, enums `Status`, `PriceLevel` |
| `costs/CostParametersReader` | Reads the default file plus an optional user file, merges key by key, validates, collects `COSTS` problems. | `readDefaults()`, `read(URL userFile)`, `read(URL base, URL user)`, `Content#overrideWith`, `Content#build` |
| `costs/CostParametersWriter` | Writes the effective parameters of a run as `output_cablecarCosts.xml`. | `write(costs, file)` |
| `costs/CostParametersListener` | Startup listener that calls the writer. | `notifyStartup` |
| `costs/CostModel` | Cost formulas for cable car and bus lines; reads the scenario once; `compute` turns an iteration's operation into costs. | `cablecar(CablecarInputs, revenue)`, `bus(op, type, revenue)`, `compute(...)`, `annuityFactor`, `blendedAnnuityFactor` |
| `costs/CablecarEnergyModel` | Hourly electric energy of a cable car line (three modes). | `perHour(EnergyInputs, EnergyParameters)`, `EnergyParameters.of(costs, tech)` |
| `costs/TransitOperationAnalysis` | Event handler: vehicle-km, vehicle-hours, peak vehicles, passengers, passenger-km per transit line. | `startIteration`, `finish`, the five `handleEvent` methods |
| `costs/CostAnalysis` | Glue for one iteration: operation + model + fare revenue. | `startIteration`, `finish(rides, operation)` |
| `costs/CostWriter` | Writes `cablecar_costs.csv` and `cablecar_energy.csv`. | `writeCosts`, `writeEnergy` |
| `costs/CostModule` | Guice module: binds parameters, operation analysis, model, analysis, fare revenue. | `install`, `costParameters`, `costModel`, inner `PtFareRevenue` |
| `costs/CostListener` | Writes `cablecar_costs.csv` in a run without a cable car. | `notifyIterationStarts`, `notifyIterationEnds` |
| `costs/FareRevenue` | One-method interface: revenue by transit line id; `NONE`. | `byLine()` |
| `fare/FareModule` | Binds the fare handler and, under conditions, the routing surcharge. | `install` |
| `fare/PtFareHandler` | Charges fares, throws money events, accumulates revenue by line. | `handleEvent` (five types), `revenueByLine`, `reset` |
| `fare/CablecarFareInVehicleCostCalculator` | Adds the surcharge to the router's in-vehicle cost of a cabin. | `getInVehicleCost` |
| `config/CablecarConfigGroup.FareParameterSet`, `FareClassParameterSet` | The `fare` and `fareClass` config parameter sets (full list on page 5). | `chargesAnything`, `getFareClasses`, `checkConsistency` |

Resources: `src/main/resources/cablecar/cablecar-costs.xml` (defaults), `src/main/resources/dtd/cablecar_costs_v1.dtd`.

## 1. The cost parameter file

### In plain words

All prices, lifetimes and rates sit in one XML file that ships with the contrib. Every number carries its unit, a status and a source text, so you can always see how well a number is backed. A user may supply a second file that replaces single numbers; everything it does not mention keeps its default. The run writes down what it really used, so a later re-analysis uses the same numbers.

### Under the hood

*Where.* `costs/CostParametersReader#read`, `#parse`, `Content#overrideWith`, `Content#build`; `costs/CostParameters`; `costs/CostParametersWriter#write`; `costs/CostParametersListener#notifyStartup`; `costs/CostModule#costParameters`.

*How it is computed (in order).*

1. `CostModule#costParameters` resolves `cablecar.costsFile` against the config file (`CablecarConfigGroup#getCostsFileURL`; null when blank, then defaults only) and calls `CostParametersReader.read(url)`.
2. The reader parses the defaults (`/cablecar/cablecar-costs.xml`; missing resource: `CablecarFormatException`), then the user file. Parsing uses `MatsimXmlParser` with `DTD_ONLY` validation. A file that declares a DOCTYPE other than `cablecar_costs_v1.dtd` is a `CablecarFormatException` (`setDoctype`). Not well-formed XML, a wrong root (must be `costParameters`) or a DTD violation (unknown element or attribute in a file with the DOCTYPE) are also `CablecarFormatException`, with line and column where known. The DTD makes every attribute optional and lets the children come in any order.
3. Everything else that is wrong is a `ValidationProblem` with code `COSTS`. The reader collects all of them and throws one `CablecarValidationException` at the end. Checks per element:
   - Root: only `currency` and `priceYear` (and `xmlns`, `xmlns:*`, `xsi:*`) allowed. `priceYear` must be a whole number.
   - `finance`: attributes `interestRate`, `status`, `source`, `daysPerYear`. If `interestRate` is given, its `status` (one of `sourced|derived|unsourced`) and non-blank `source` are required.
   - `cablecar`: needs `technology` (non-blank) and `priceLevel` (`EU` or `US`); optional `energyMode` (`physics|perCabinHour|kwPerKm`) and `regeneration` (exactly `true` or `false`). Key = `technology/LEVEL`.
   - `busType`: needs `id`. `lineType`: needs `vehicleType` and `busType`; a vehicle type given twice in one file is a problem. `scenario`: `cablecarPriceLevel`, optional `defaultTechnology`, `defaultBusType`.
   - Every `param`: `name` (must be in `KNOWN_CABLECAR` or `KNOWN_BUS`, not given twice in one block), `value` (finite number, **not negative**; a negative value is reported and the parameter dropped), non-blank `unit`, valid `status`, non-blank `source`.
4. Merge (`overrideWith`): `currency` and `priceYear` of the user file must equal the defaults', otherwise a `COSTS` problem (the reader never converts money). The finance rate, with its status and source together, is replaced if the user gives `interestRate`; `daysPerYear` separately. For each cable car key, bus type id and line type the user's parameters replace the default ones by name (`putAll`); a replaced parameter takes value, unit, status and source together. `energyMode` and `regeneration` replace the default only when the user block states them. `scenario` values replace when given.
5. Build checks (`Content#build`):
   - `interestRate` in [0, 1); `daysPerYear` >= 1; a scenario element with `cablecarPriceLevel` must exist.
   - Each cable car block (`checkCablecar`): all of `REQUIRED_CABLECAR` present (18 names: capex, three shares, three lifetimes, staff on duty, staff cost, maintenance share, insurance share, overhead share, electricity price, and the five cabin parameters `cabinPrice`, `referenceCabinsPerKm`, `cabinSpareRatio`, `cabinLifetimeYears`, `cabinMaintenanceShareOfPricePerYear`); plus the inputs of its energy mode (`CostParameters.cablecarEnergyParameters`): `physics` needs `rollingResistanceBase`, `rollingResistancePerMps`, `driveEfficiency`, `airDragShareOfRolling`, `paxMassKg`, `cabinMassKg`, `ropeMassKgPerM`, `stationAuxKw`, `calibrationFactor`, and `regenEfficiency` if regeneration is on; `perCabinHour` needs `kwhPerCabinHour`; `kwPerKm` needs `kwPerKmOfLine`. The three shares must add up to 1 within 1e-6 (`SHARE_TOLERANCE`). `regeneration="true"` with a mode other than `physics` is a problem.
   - Each bus type (`checkBus`): `purchasePrice`, `vehicleLifetimeYears`, `spareRatio`, `overheadShareOfDirectCosts` required; at most one complete maintenance set (US: `vehicleMaintenancePerRevenueMile` + `facilityMaintenancePerRevenueMile`; German: `maintenancePerVehicleYear` + `maintenancePerVehicleKm`); at least one complete energy set (diesel: `fuelLitresPer100km` + `fuelPricePerLitre`; battery: `kwhPerKm` + `electricityPricePerKWh`). Operations rate and maintenance are optional here (see section 6).
   - Every parameter whose name ends in `LifetimeYears` must be > 0.
   - `defaultTechnology` (else `CostModel.DEFAULT_TECHNOLOGY` = `MDG`) must have a cable car block at the scenario price level; `defaultBusType` (else `CostParameters.DEFAULT_BUS_TYPE` = `diesel40ft_US`) must be a bus type; every `lineType` must name a known bus type.
6. `CostParametersListener#notifyStartup` writes the merged result as `output_cablecarCosts.xml` (`CostParametersWriter.FILE`; `controller.runId` prefixes it as usual): DOCTYPE line, a comment, `finance`, every `cablecar` block with `energyMode` and `regeneration` also where they are defaults, every `busType`, every `lineType`, and `scenario`. Params are written sorted by name. Reading the file back gives equal parameters.

*Inputs and outputs.* Input: `cablecar.costsFile`; defaults resource. Output: `output_cablecarCosts.xml`.

*When it runs.* Parameters are read when Guice first needs them (singleton `@Provides`). The file is written at startup (`StartupListener`), before the first iteration. The listener is bound in every `CostModule`, including the standalone one.

*Pinned by.* `CostParametersReaderTest`: `defaultsLoadAndEveryParameterHasProvenance`, `typedAccessorsGiveTheEnergyInputsAndLifetimes`, `aUserFileReplacesDefaultsKeyByKey`, `aMissingParameterOrUnknownStatusIsAProblem`, `aBusTypeWithBothMaintenanceSetsIsAProblem`, `sharesThatDoNotAddUpAPriceBaseMismatchAndALifetimeAreProblems`, `aUserTechnologyMustBeCompleteForItsEnergyMode`, `theEnergyModeAndTheRegenerationAreSetPerBlock`, `anUnknownEnergyModeOrRegenerationValueIsAProblem`, `everyElementRejectsUnknownAttributes`, `theScenarioNamesTheDefaultTechnologyAndBusType`, `anUnknownDefaultTechnologyOrBusTypeIsAProblem`, `aDefaultTechnologyMustExistAtTheScenarioPriceLevel`, `aSchemaHeaderOnTheRootIsNotAnUnknownAttribute`, `theDefaultsAndTheWrittenFileDeclareTheDtd`, `aFileWithTheDoctypeStillCollectsItsProblems`, `theDtdRejectsAnUnknownAttributeOfAFileWithTheDoctype`, `anotherVersionOfTheFormatFails`, `aUserFileThatSetsOneDefaultKeepsTheOther`. `CostModelTest`: `writtenParametersReadBackEqual`, `writtenEnergyModesAndRegenerationReadBackEqual`.

*Limits.* A parameter's status is only checked for being one of three words; the code does not check that an `unsourced` value says so in its source text. No currency conversion in code. See [limitations](../limitations.md#costs-and-energy).

## 2. Price levels and money

### In plain words

The contrib knows two price worlds for a cable car: `EU` (European project costs) and `US`. One scenario uses one of them. All money in the files is US dollars at the price level of 2025. The conversion from euros and from older years was done by hand when the defaults were written; the code never converts anything.

### Under the hood

*Where.* `costs/CostParameters.PriceLevel`, `CostParameters#cablecarPriceLevel`, `#cablecar(String)`; the reader's `scenario` handling; the currency and price year check in `CostParametersReader`.

*How it is computed.*

1. The `scenario` element's `cablecarPriceLevel` selects the block: `costs.cablecar(technology)` = `costs.cablecar(technology, cablecarPriceLevel)`. In the defaults it is `US`. A technology without a block at that level throws `IllegalArgumentException` ("no cost parameters for the cable car technology ...").
2. The defaults hold 8 cable car blocks: `MDG`, `BDG`, `TDG`, `TDG_TRI` at `EU` and at `US`. Main differences (all in `cablecar-costs.xml`):

| Technology / level | capexPerKmAllIn (USD/km) | stationStaffOnDuty | insurance share | overhead share | electricity (USD/kWh) | calibrationFactor |
|---|---|---|---|---|---|---|
| MDG EU | 20 M | 1 | 0.002 | 0 | 0.1781 | 1.70446 |
| BDG EU | 30 M | 1 | 0.002 | 0 | 0.1781 | 0.33209 |
| TDG EU, TDG_TRI EU | 40 M | 1 | 0.002 | 0 | 0.1781 | 0.33209 |
| MDG US | 50 M | 4 | 0.0012 | 0.21 | 0.13 | 1.70446 |
| BDG US | 60 M | 4 | 0.0012 | 0.21 | 0.13 | 0.33209 |
| TDG US, TDG_TRI US | 70 M | 4 | 0.0012 | 0.21 | 0.13 | 0.33209 |

   Shared by all eight: shares 0.6 / 0.25 / 0.15, lifetimes 50 / 25 / 15 years, maintenance share 0.012, staff cost 33.3 USD/h, `energyMode="physics"`, `regeneration="false"`. Cabin mass / rope mass / station auxiliary power: MDG 500 kg / 10 kg per m / 15 kW; BDG, TDG, TDG_TRI 3500 kg / 8 kg per m / 20 kW. Sources, statuses and doubts are on [Costs](../costs.md).
3. Finance: `interestRate` 0.017 (status derived), `daysPerYear` 365, currency `USD`, price year 2025.

*Inputs and outputs.* Parameter file only.

*When it runs.* At parameter read (section 1) and whenever a cost formula asks for a block.

*Pinned by.* `CostParametersReaderTest#aDefaultTechnologyMustExistAtTheScenarioPriceLevel`, `#defaultsLoadAndEveryParameterHasProvenance`, `#sharesThatDoNotAddUpAPriceBaseMismatchAndALifetimeAreProblems` (currency and price year mismatch); `CostModelTest#theDefaultsArePhysicsWithoutRegeneration`.

*Limits.* Conversion factors are in the docs, not in code ([Costs](../costs.md#money-one-currency-and-price-base)).

## 3. Cable car cost model

### In plain words

A cable car line costs money every day, even when nobody rides. The building is paid off over its lifetime like a mortgage (capital). Each station needs staff for every hour the line runs. Maintenance and insurance are a fixed share of the building cost per year. The building cost assumes a typical number of cabins: a line with more (for example a slower rope at the same headway) pays for the extra ones in all three, a line with fewer pays less. Electricity comes from the energy model (section 5). Overhead is an extra share of the running costs. The total is the sum.

### Under the hood

*Where.* `costs/CostModel#cablecar(CablecarInputs, double)`, `#annuityFactor`, `#blendedAnnuityFactor`, record `CablecarInputs`, record `LineCosts`.

*How it is computed.* Let `c` = the block of the line's technology at the scenario level, `i` = `finance.interestRate`, `days` = `finance.daysPerYear`, `L` = line length in m, `S` = number of stations, `T` = operating hours (section 4). All amounts are USD per simulated day.

| Quantity | Formula | Meaning |
|---|---|---|
| AF(i, n) | i / (1 - (1 + i)^(-n)); 1 / n if i = 0; n must be > 0 | The yearly payment per unit invested, over n years |
| blended AF | sum over structures, electromechanics, cabinsAndRopes of share x AF(i, lifetime) | One factor for the mix of components |
| capex | `capexPerKmAllIn` x L / 1000 | Building cost of the line, with a typical fleet of cabins |
| fleet | `CablecarInputs#cabinsInService` x (1 + `cabinSpareRatio`) | Installed cabins, not rounded; 0 without a positive headway |
| cabinCapex | `cabinPrice` x (fleet - `referenceCabinsPerKm` x L / 1000) | The cabin term: signed, negative below the typical density |
| capital | (blended AF x capex + AF(i, `cabinLifetimeYears`) x cabinCapex) / days | Daily share of the yearly payment |
| staff | T x S x `stationStaffOnDuty` x `staffCostPerHour` | Persons on duty per station and hour times wage |
| maintenance | (`maintenanceShareOfCapexPerYear` x capex + `cabinMaintenanceShareOfPricePerYear` x cabinCapex) / days | |
| insurance | `insuranceShareOfCapexPerYear` x (capex + cabinCapex) / days | |
| kWh | sum of the signed kWh of all clock hours (section 5) | Net electricity of the day |
| energy | kWh x `electricityPricePerKWh` | Negative when the day is a net feed-in (a credit) |
| overhead | `overheadShareOfDirectCosts` x (staff + maintenance + insurance + energy) | Capital is not charged overhead |
| total | capital + staff + maintenance + insurance + energy + overhead | |

The values of the cabin parameters and the case of a file with a project's own capex are in [costs](../costs.md#cable-car-parameters-that-depend-on-the-technology). With the default shares and 1.7 %: AF(50) = 0.02985, AF(25) = 0.04944, AF(15) = 0.07604, blended = 0.6 x 0.02985 + 0.25 x 0.04944 + 0.15 x 0.07604 = 0.04168 per year.

*Worked example (illustrative).* MDG, US level, L = 3,000 m, S = 4, T = 14 h, a fleet at the typical density (cabinCapex 0). capex = 50,000,000 x 3 = 150 M. capital = 0.04168 x 150 M / 365 = about 17,130. staff = 14 x 4 x 4 x 33.3 = 7,459. maintenance = 0.012 x 150 M / 365 = 4,932. insurance = 0.0012 x 150 M / 365 = 493.

*Inputs and outputs.* Inputs: `CablecarInputs` (section 4), parameters, revenue. Output: `LineCosts(mode="cablecar", lineId, capital, staff, maintenance, insurance, energy, overhead, total, kWh, fareRevenue, unsourcedShare, fleet)` plus the list of `HourEnergy`.

*When it runs.* Inside `CostModel#compute`, once per cable car line at the end of each iteration (section 9).

*Pinned by.* `CostModelTest`: `bonnCheck`, `genericMdgCapexOnALineOfBonnsSize`, `blendedAnnuityFactor`, `theRopeTheCabinsTheStationsAndTheStaffRunThroughTheSpan`, `aSlowerRopeAtTheSameHeadwayPaysItsExtraCabinsAtTheCabinRates`, `theCabinTermIsTheFleetAgainstTheReferenceDensity`, `aLineWithoutCabinsKeepsPositiveCapitalMaintenanceAndInsurance`, `anUnsourcedCabinPriceMakesCapitalMaintenanceAndInsuranceUnsourced`.

*Limits.* Staff counts every station for the whole span. The cabin term counts the installed cabins of the line (round trip over headway, plus spares), not how many cabins ran in an hour. See [limitations](../limitations.md#costs-and-energy).

## 4. Line data for the cost model (length, hours, cabins, rope speed, heights)

### In plain words

The cost model does not measure the line from the simulation; it reads the plan. The length is the sum of the sections. The operating hours run from the first departure to the last arrival. The number of cabins on the rope follows from how long one round trip takes and how often a cabin leaves. Example: a round trip of 1,420 s and a cabin every 12 s means 1,420 / 12 = about 118 cabins on the rope.

### Under the hood

*Where.* `costs/CostModel` constructor (scenario-aware), `#costTechnology`, `#ropeSpeed`, `#build`, `#section`, `#sectionInfo`, `#hasHeights`, `#inputs`; records `CablecarLine`, `SectionInfo`, `CablecarInputs` (`operatingHours`, `operatingSeconds(hour)`, `cabinsInService`, `firstHour`, `lastHour`).

*How it is computed.* Read once when the `CostModel` is created (`CostModule#costModel`, which passes `cablecar.sampleSize`), then fixed:

1. For every line of the `CablecarSpecification`, the cost technology: start at the line's technology; the first id on its `basedOn` chain (at most 20 steps; definitions from the specification, then `CablecarPresets.builtIns()`) that has a cost block at the scenario level. None found, or no technology: `costs.defaultTechnology()` and a warning ("names no technology (or none with cost parameters) ... costed as ..."). An INFO line counts lines by technology and by default.
2. Rope speed: `CablecarPresets.ropeSpeedMps`, the same chain as the expansion and the validator. A section time that contradicts it (`CablecarScenarioValidator#travelTimeProblems`) is logged as a warning per section, and the energy takes the rope speed. Without one: line length / sum of the `travelTimeSeconds` of the line's sections that its routes use (step 3), with a warning per line. If still not > 0: `IllegalStateException`.
3. Per route of the line (`build`):
   - All routes must have the same headway as the first route, else `IllegalStateException` (the validator reports the same rule as `HEADWAY`).
   - `start` = minimum of the routes' `firstDeparture`; `end` = maximum of (`lastDeparture` + travel). Travel = arrival offset of the last stop of the transit route in the schedule (`CablecarIds.route(route.id())`), 0 if the route is missing.
   - `roundTrip` = sum over routes of that travel time; if the line has exactly one route, `roundTrip` x 2 (the cabins come back on the same rope).
   - Stations: the distinct station ids over all routes. Sections: for each consecutive stop pair the specification section between the two stations (either direction); its length is the length of network link `CablecarIds.link(route.id(), k + 1)` of the first route that has the section (missing link: `IllegalStateException`). Line length = sum of distinct section lengths.
   - A line with no routes: `start = end = 0`, headway 0.
4. Heights: for a section whose two stations both have `z`, height difference = |z_to - z_from| and the "up end" is the higher station (`to` if equal); otherwise 0 (flat) with `to` as up end. The constructor logs how many sections have heights and how many are flat.
5. Derived values:
   - operating hours T = (end - start) / 3600.
   - `operatingSeconds(h)` = max(0, min(end, (h+1) x 3600) - max(start, h x 3600)).
   - `firstHour` = floor(start / 3600); `lastHour` = max(firstHour, ceil(end / 3600) - 1) (the end of an hour belongs to the hour before it).
   - cabins in service = roundTrip / headway; 0 if headway <= 0. Not a whole number in general, and the same in every hour of the span.
6. Per iteration (`inputs`): the section-hour passengers from `CablecarOperationAnalysis.Result#sectionHours()` (page 3) are merged per (section, hour): both directions in one `SectionHourLoad`; `toStation` equal to the up end counts as "up", else "down". Section hours of other lines or unknown sections are skipped.

*Inputs and outputs.* Specification, network, transit schedule, section hours. Config: `cablecar.sampleSize` (only for the bus scaling, section 9).

*When it runs.* Constructor: when Guice first builds the `CostModel` (before the first iteration; it fails early on bad data). `inputs`: each iteration end.

*Pinned by.* `CostModelTest`: `cabinsInServiceAreTheRoundTripOverTheHeadwayAllDay`, `theCostModelTakesTheCabinsInServiceFromTheScheduleAndASingleRouteLineRoundTripIsTwiceItsOneWayTime`, `theRopeTheCabinsTheStationsAndTheStaffRunThroughTheSpan`, `stationHeightsGiveTheUpDirectionOfTheMergedLoads`, `aPartlyUsedHourCountsWithItsFraction`, `aPartlyCoveredHourCountsItsPassengersOnce`.

*Limits.* One headway all day; the line is assumed to run through its whole span; a missing station height means a flat section. See [limitations](../limitations.md#costs-and-energy).

## 5. Energy model

### In plain words

A cable car needs electricity for three things: pulling the cabins and the rope against friction, lifting passengers uphill (and getting some back when more people ride downhill), and running the stations. The model works hour by hour. In each hour it asks how many passengers were on the rope on average, computes the power in kilowatts, and multiplies by the time the line ran in that hour. Two quick modes skip the physics: "so many kWh per cabin-hour" and "so many kW per km of line".

### Under the hood

*Where.* `costs/CablecarEnergyModel#perHour`, `#physics`, `#empirical`, `#warnAboutLoads`; records `EnergyInputs`, `EnergyParameters`, `HourEnergy`, `SectionHourLoad`; enum `Mode`. Called from `CostModel#cablecar`.

*How it is computed.*

Constants: `G = 9.81` m/s^2 and 3600 s per hour (both private in `CablecarEnergyModel`).

Mode and regeneration come from the technology's cost block (`energyMode`, default `physics`; `regeneration`, default off). `EnergyParameters.of(costs, tech)` reads the block at the scenario level; a parameter the block does not have is `NaN`, and its mode never reads it.

For each clock hour `h` from `firstHour` to `lastHour`, with `t(h)` = operating seconds of the hour (3600 for a whole hour):

- If `t(h)` is not > 0: row of zeros (no power, no energy).
- **`physics`** (steady-state model of Szlosarek et al. 2019, calibrated; see [Costs](../costs.md#energy-calibration)), with `v` the rope speed in m/s:

| Step | Formula | Meaning |
|---|---|---|
| passengers on the line | sum over the section loads of the hour: (up + down) / t(h) x section length / v | persons per second times the seconds one trip through the section takes |
| passengers per cabin | passengers on line / cabins in service; 0 if no cabins | |
| moving mass (kg) | ropeMassKgPerM x 2 x L + cabins x (cabinMassKg + passengersPerCabin x paxMassKg) | the rope runs in both directions, hence 2 L |
| rolling resistance mu | rollingResistanceBase + rollingResistancePerMps x v | grows with speed |
| P_roll (kW) | mu x G x mass x v x (1 + airDragShareOfRolling) / 1000 | friction plus air drag; reported before calibration |
| net climb (person-m) | sum over sections of (up - down) x height difference | passengers lifted minus passengers lowered |
| P_grav (kW) | G x paxMassKg x net climb / t(h) / 1000 | negative when more go down |
| P_aux (kW) | stations x stationAuxKw | |
| mechanical (kW) | calibrationFactor x P_roll + P_grav | the calibration factor scales the rolling term only |
| regenerated (kW) | regenEfficiency x max(-mechanical, 0) if regeneration is on, else 0 | |
| P_el (kW) | (max(mechanical, 0) + P_aux) / driveEfficiency - regenerated | signed; negative is net feed-in |
| kWh | P_el x t(h) / 3600 | |

  The powers are averages over the operating part of the hour. The passengers of the hour count once, whatever part of the hour the line runs (they are divided by `t(h)`, not by 3600).
- **`perCabinHour`**: P_el = `kwhPerCabinHour` x cabins in service (a kWh per cabin-hour is a kW per cabin); kWh = P_el x t(h) / 3600. P_roll, P_grav, P_aux, regenerated are 0.
- **`kwPerKm`**: P_el = `kwPerKmOfLine` x L / 1000; kWh as above. The other columns are 0.

Loads of hours outside `firstHour..lastHour` are ignored with a warning (with their count). A load whose section has no height entry (only checked when the height map is not empty) is taken as flat with a warning; the cost model gives every section of the line a height entry (0 if flat), so this cannot arise there. Input checks (`EnergyInputs`): rope speed > 0, `firstHour <= lastHour`, cabins finite and >= 0, operating seconds in [0, 3600]; violations throw `IllegalArgumentException`.

*Worked example (kwPerKm, illustrative).* L = 3.8 km, `kwPerKmOfLine` = 150: P_el = 570 kW. Over 17 whole hours: 9,690 kWh; at 0.1781 USD/kWh the day's energy cost is about 1,726 USD.

The calibration factors (1.70446 for MDG, 0.33209 for BDG, TDG, TDG_TRI) are constants in the defaults file. The code does not compute them; `CablecarEnergyModelTest#calibrationFactorsReproduceTheAnchors` recomputes them from the anchor inputs and checks that the model gives 725 kW (Bonn) and 377 kW (Wuppertal) within 0.5 kW. A user who overrides masses or auxiliary power must override the factor too (it is not recomputed).

*Inputs and outputs.* Inputs: `EnergyInputs` (line length, stations, cabins, operating seconds per hour, rope speed, section loads, height differences, first and last hour) and `EnergyParameters` from the cost block. Output: `HourEnergy(hour, pRollKw, pGravKw, pAuxKw, pElKw, regeneratedKw, kWh)`, written to `cablecar_energy.csv` (section 10).

*When it runs.* Inside `CostModel#cablecar`, each iteration end, before the energy cost is computed.

*Pinned by.* `CablecarEnergyModelTest`: `rollingPowerFollowsTheFormula`, `gravityUsesNetUpwardFlows`, `regenerationOnlyWhenSwitchedOn`, `calibrationFactorsReproduceTheAnchors`, `theEmpiricalModesUseTheirRates`, `inputsAreChecked`, `loadsOutsideTheHoursAreIgnoredAndSectionsWithoutHeightAreFlat`, `aCleanRunWarnsAboutNothing`. `CostModelTest`: `eachEnergyModeGivesItsEnergy`, `regenerationFeedsBackOnADownhillHour`, `aPartlyCoveredHourCountsItsPassengersOnce`.

*Limits.* Section loads count passengers by clock hour. The anchors of the calibration are weak ([limitations](../limitations.md#costs-and-energy)). The loads come from the operation analysis, so they include whoever that analysis counts (companions in samples, page 3).

## 6. Bus cost model

### In plain words

A bus line is costed from what the buses did: how many ran at the same time (fleet), how many hours and kilometres they drove. Capital is the fleet (plus spares) paid off over the bus lifetime. The column "staff" holds the drivers' cost per vehicle-hour. Fuel or electricity follows from the kilometres. A bus type from the German presets has no wages, so it cannot be costed until the scenario supplies them.

### Under the hood

*Where.* `costs/CostModel#bus`; bus type choice in the constructor and `#vehicleTypeOf`; `costs/CostParameters#busTypeOfVehicleType`, `BusCosts#missingLabourParameters`.

*How it is computed.* With `op` = the line's `LineOperation` (section 8), `type` its `BusCosts`:

| Quantity | Formula |
|---|---|
| fleet | `op.peakVehicles` x (1 + `spareRatio`) |
| capital | fleet x (`purchasePrice` + `chargingInfrastructurePerBus` (0 if absent)) x AF(i, `vehicleLifetimeYears`) / days |
| staff (operations) | `op.vehicleHours` x `vehicleOperationsPerRevenueHour` |
| maintenance, US set | `op.vehicleKm` / 1.609344 x (`vehicleMaintenancePerRevenueMile` + `facilityMaintenancePerRevenueMile`); `KM_PER_MILE = 1.609344` |
| maintenance, German set | fleet x `maintenancePerVehicleYear` / days + `op.vehicleKm` x `maintenancePerVehicleKm` |
| energy, diesel (`isDiesel`: both litre parameters present, checked first) | `op.vehicleKm` x `fuelLitresPer100km` / 100 x `fuelPricePerLitre`; kWh = NaN |
| energy, battery | kWh = `op.vehicleKm` x `kwhPerKm`; energy = kWh x `electricityPricePerKWh` |
| insurance | 0 |
| overhead | `overheadShareOfDirectCosts` x (staff + maintenance + energy) |
| total | capital + staff + maintenance + energy + overhead |

The US set is used if both US rates are present, otherwise the German set. If a type has both a complete diesel and a complete battery set, diesel is used.

Which bus type a line gets (constructor): for every transit line of the schedule that is not a cable car line, the vehicle type is that of the first departure (routes and departures in map iteration order) whose vehicle exists in the transit vehicles; "(none)" if there is none. `costs.busTypeOfVehicleType(vt)` returns the `lineType` mapping for `vt`; if there is none, the file's `defaultBusType`. The first fallback for each vehicle type logs a warning with the counts of mapped and defaulted lookups so far. If the chosen type has missing labour (`vehicleOperationsPerRevenueHour`, or no complete maintenance set), the constructor collects a `COSTS` problem for the line and throws one `CablecarValidationException` after all lines are checked. `bus()` repeats the check and throws too.

*Worked example (illustrative).* `diesel40ft_US` (price 456,000; life 12 y; spare 0.2; operations 62.6 USD/h; maintenance 2.47 + 1.61 USD per mile; 42.2 l per 100 km at 0.957 USD/l; overhead 0.3). A line with 10 peak buses, 120 vehicle-hours and 1,609.344 vehicle-km (1,000 miles): fleet 12; capital = 12 x 456,000 x 0.09283 / 365 = about 1,392; staff = 120 x 62.6 = 7,512; maintenance = 1,000 x 4.08 = 4,080; energy = 1,609.344 x 0.422 x 0.957 = about 650; overhead = 0.3 x (7,512 + 4,080 + 650) = about 3,673.

*Inputs and outputs.* `LineOperation`, `BusCosts`, revenue. Config: `cablecar.costsFile` for `lineType` mappings and labour. Output: `LineCosts`.

*When it runs.* Constructor: model creation. `bus()`: `compute`, each iteration end.

*Pinned by.* `CostModelTest`: `ntdCheckReproducesSiouxAreaMetro`, `aLineMappedToABusTypeWithoutLabourIsACostsProblem`, `busPassengersPassengerKmAndRevenueAreScaledWithTheSample`. `CostParametersReaderTest`: `theDefaultBusTypeIsAFallbackWhoseRateIsReported`, `aMappedVehicleTypeGivesItsBusTypeAndCountsAsMapped`.

*Limits.* Fleet is the peak of vehicles in service, not a depot size. German presets lack wages by design (design section 12.1). The bus kWh column is empty for diesel.

## 7. Unsourced share

### In plain words

Every cost item rests on some numbers. If any of those numbers is marked "unsourced" (a guess), the whole item counts as shaky. The unsourced share says what part of the line's total cost is shaky. Example: capital 60, staff 20, others 20, total 100; capital is shaky: share 0.60.

### Under the hood

*Where.* `costs/CostModel#cablecar`, `#bus` (the `*Unsourced` booleans), `#unsourced`, `#share`.

*How it is computed.* A component is unsourced if the finance status is `unsourced` (capital only) or any parameter of its set has status `unsourced`. `unsourcedShare` = (sum of the unsourced components' positive amounts) / (sum of all positive components); `NaN` (an empty cell) if that sum is 0. Parameter sets:

| Component | Parameters |
|---|---|
| cable car capital | finance status; capex, three shares, three lifetimes; `cabinPrice`, `referenceCabinsPerKm`, `cabinSpareRatio`, `cabinLifetimeYears` |
| cable car staff | `stationStaffOnDuty`, `staffCostPerHour` |
| cable car maintenance | `capexPerKmAllIn`, maintenance share; `cabinPrice`, `referenceCabinsPerKm`, `cabinSpareRatio`, `cabinMaintenanceShareOfPricePerYear` |
| cable car insurance | `capexPerKmAllIn`, insurance share; `cabinPrice`, `referenceCabinsPerKm`, `cabinSpareRatio` |
| cable car energy | electricity price + the inputs of the block's mode (`CablecarCosts#energyParameters`, section 1) |
| cable car overhead | own share, or any of staff, maintenance, insurance, energy unsourced |
| bus capital | finance status; price, lifetime, spare ratio, charging infrastructure (if present) |
| bus operations | operations rate |
| bus maintenance | the two rates of the used set; with the German set also `spareRatio` |
| bus energy | the two parameters of the diesel or battery set |
| bus overhead | own share, or operations, maintenance, energy unsourced |

A credit (a negative amount, the energy of a net feed-in) is in neither sum: the numerator counts an unsourced component with `max(0, amount)` and the denominator is the sum of the positive components (`#positive`), so the share lies in [0, 1]. Without a credit the denominator is the total.

*Inputs and outputs.* Parameter statuses. Output column `unsourcedShare`.

*When it runs.* With each line's costs.

*Pinned by.* `CostModelTest#unsourcedShareCountsUnsourcedParameters`, `#theUnsourcedShareStaysInTheUnitIntervalWithAnEnergyCredit`, `#anUnsourcedCabinPriceMakesCapitalMaintenanceAndInsuranceUnsourced`.

*Limits.* Status is a label, not an uncertainty range.

## 8. Transit operation analysis (vehicle-km, hours, peak, passengers)

### In plain words

To cost a bus line the contrib must know what the buses did. It watches the day's messages: when a vehicle starts a run, when it arrives at and leaves a stop, who gets in and out. From that it counts kilometres, hours, the most buses on the road at once, and passengers.

### Under the hood

*Where.* `costs/TransitOperationAnalysis`: `handleEvent` for `TransitDriverStartsEvent`, `VehicleArrivesAtFacilityEvent`, `VehicleDepartsAtFacilityEvent`, `PersonEntersVehicleEvent`, `PersonLeavesVehicleEvent`; `startIteration`, `finish`, `buildGeometry`, `peak`; inner `Run`, `Summary`, `RouteGeometry`.

*How it is computed.*

1. A run starts at `TransitDriverStartsEvent`. If the same vehicle already has a run it is closed first. Unknown line or route: warning, event ignored. The route's geometry is built once per line/route: the network links are `startLink + linkIds + endLink`; each stop is searched on these links in order, starting from the position of the previous stop (so a link passed twice is handled); the cumulative distance of stop *k* is the sum of link lengths from the first stop's link (excluded) up to stop *k*'s link (included). A stop not on the links takes the distance of the stop before it (warning for the first such stop). A route without a network route has all distances 0 (warning).
2. `VehicleArrivesAtFacilityEvent`: the run's position becomes the next stop after the current one with that facility. No such stop: counted as unmatched (warning at `finish`). If the first departure has happened, the arrival time is stored as `lastArrival`.
3. `VehicleDepartsAtFacilityEvent`: the first one of a run sets `firstDeparture`.
4. `PersonEntersVehicleEvent`: if the person is not the run's driver: passengers + 1; boarding stop = current position (at least 0).
5. `PersonLeavesVehicleEvent`: for a person on board, passenger-meters += distance between the boarding stop and the current position (0 if the position is before the boarding stop).
6. Per run (`Run#summary`): km = cumulative distance of the current position / 1000; hours = (lastArrival - firstDeparture) / 3600 if both exist, else 0; passenger-km = closed rides plus, for persons still on board, the distance from their boarding stop to the current position.
7. `finish()` groups the summaries by line (sorted by id) and sums km, hours, passengers and passenger-km. `peakVehicles` = largest overlap of the intervals [firstDeparture, lastArrival] over the runs (sorted by time, an end before a start at the same time, so a vehicle that ends when another starts is not an overlap; runs without both times are skipped). `mode` is the transport mode of the first summary of the line (finished runs first, then runs in progress by vehicle id).

Runs and persons are kept in `TreeMap`s so that floating point sums are identical live and in a re-analysis.

*Inputs and outputs.* Events above; scenario schedule and network. Output: `List<LineOperation(mode, lineId, vehicleKm, vehicleHours, peakVehicles, passengers, passengerKm)>`. No config.

*When it runs.* As an event handler during the mobsim (bound by `CostModule`). `startIteration` clears the state (called by `CostAnalysis#startIteration`, not by MATSim's `reset`); `finish` runs at iteration end and does not change the state.

*Pinned by.* `TransitOperationAnalysisTest`: `kmHoursPeakAndPassengersFromEvents`, `aRunThatEndsWhenAnotherStartsIsNotAnOverlapAndStateIsCleared`, `aPassengerStillOnBoardRidesToTheLastStopReached`.

*Limits.* No link events are used, so a vehicle that never reaches the last stop counts only up to its last arrival. The warning counters `stopsWithoutPosition` and `routesWithoutNetworkRoute` are not reset per iteration, so those warnings appear once per analysis instance. The class comment of `LineOperation` says the mode is that of the line's first route; the code takes the mode of the first run summary.

## 9. Putting an iteration together, and sample scaling

### In plain words

At the end of each day the contrib collects the counts for every line, adds the fare revenue, and computes all cost rows. If the run uses only a share of the population (a sample), the people-based numbers of bus lines and all fare revenue are multiplied up by 1/share, so cost per passenger stays comparable. Vehicle numbers are not scaled.

### Under the hood

*Where.* `costs/CostAnalysis#startIteration`, `#finish`; `costs/CostModel#compute`; `costs/FareRevenue`.

*How it is computed.* `CostAnalysis#finish(rides, cablecarOperation)`:

1. `operations = TransitOperationAnalysis#finish()`.
2. `cablecarRides` = for each `CablecarRideAnalysis.LineRides`: `Rides(rides, passengerKm)` by specification line id (empty without a cable car).
3. Section hours from `CablecarOperationAnalysis.Result#sectionHours()` (empty list without one).
4. Revenue map = `FareRevenue#byLine()` (empty map for `NONE`).
5. `CostModel#compute`, with `scale = 1 / sampleSize`:
   - For each cable car line of the specification (a row exists even if nothing ran): transit line id `CablecarIds.line(line.id())`. Its `LineOperation` from the events supplies only the displayed vehicleKm, vehicleHours, peakVehicles (0 if it did not run). Displayed passengers and passenger-km are the ride analysis's (`rides`, `passengerKm`), which already hold the full population: companions of a sample are in those events (page 3). Revenue = `revenueByTransitLine[line] x scale` (0 if absent). The costs themselves come from the specification, not from these counts (section 3).
   - For each other line in `operations` (so only lines that ran): bus type from the constructor's map (default bus type if the line is unknown); `passengers` = `Math.round(passengers x scale)`, `passengerKm x scale`, revenue x scale; vehicleKm, vehicleHours, peakVehicles unscaled.
6. The result is `Result(entries, energyRows)`; cable car rows first (specification order), then bus rows (line id order).

Worked example: sample 25 %, a bus line counted 300 boardings and revenue 450.00 in the simulation: the row shows 1,200 passengers and 1,800.00 revenue. Vehicle-hours stay as counted.

*Inputs and outputs.* Config `cablecar.sampleSize` (read in `CostModule#costModel`; the formula-only constructor `CostModel(CostParameters)` uses 1.0). `CablecarIterationWriter` calls `CostAnalysis#finish` in every iteration (the KPI columns `costPerDay` and `kWh` of `cablecar_stats.csv` need it); files are written only in writing iterations (section 10).

*When it runs.* `CablecarIterationWriter#startIteration` calls `CostAnalysis#startIteration`; `#finishIteration` calls `CostAnalysis#finish`. In a run without a cable car `CostListener` calls `CostAnalysis#startIteration` in every iteration, but `CostAnalysis#finish(null, null)` only in writing iterations (`OutputGates.isAnalysisIteration`), right before it writes the file. The re-analysis (`analysis/CablecarReanalysis`) builds the same objects (section 11).

*Pinned by.* `CostModelTest#busPassengersPassengerKmAndRevenueAreScaledWithTheSample`.

*Limits.* Scaling by 1/f assumes the sample is representative. Bus vehicle counts are unscaled; roads and vehicles are scaled elsewhere (page 5). See [samples](../samples.md).

## 10. Output files

### In plain words

Two tables per day: one row per line with all cost items and some ratios, and one row per cable car line and hour with the energy details. Empty cells mean "not defined" (for example cost per passenger with no passengers).

### Under the hood

*Where.* `costs/CostWriter#writeCosts`, `#writeEnergy`; `evaluation/Csv#number` (NaN is an empty cell; a whole number below 1e15 has no decimals; otherwise `Double.toString`, which may use E notation such as `1.0E-4`).

*How it is computed.* The delimiter is `global.defaultDelimiter`. Unit: USD at the price base of the cost file, per simulated day.

`cablecar_costs.csv` (`CostWriter.COSTS_FILE`), columns in this order:

| Column | Content |
|---|---|
| `mode` | `cablecar` or the transport mode of the transit line |
| `line` | specification line id (cable car) or transit line id |
| `capital`, `staff`, `maintenance`, `insurance`, `energy`, `overhead`, `total` | the amounts of sections 3 and 6 (`staff` = bus operations; `insurance` 0 for buses; `energy` can be negative) |
| `vehicleKm`, `vehicleHours` | from `TransitOperationAnalysis` |
| `passengers`, `passengerKm` | section 9 (integer count, then km) |
| `costPerPassenger`, `costPerPassengerKm` | total / passengers, total / passenger-km; empty if the denominator is 0 |
| `kWh` | signed kWh of the day; empty for a diesel bus |
| `kWhPerPassengerKm` | kWh / passenger-km; empty if passenger-km is 0 or kWh is empty |
| `fareRevenue` | the line's revenue (scaled, section 9) |
| `unsourcedShare` | section 7; empty if the sum of the positive components is 0 |
| `fleet` | `LineCosts#fleet`: the cable car fleet of section 3, the bus fleet of section 6; not rounded |

`cablecar_energy.csv` (`CostWriter.ENERGY_FILE`): `line, hour, P_roll, P_grav, P_aux, P_el, regenerated, kWh` (kW and kWh of `HourEnergy`). The header orders are fixed by the arrays `COSTS_COLUMNS` and `ENERGY_COLUMNS`.

*Inputs and outputs.* See above. Files go to `ITERS/it.N/` (with a `controller.runId` prefix as usual). With `cablecar.analysis` off nothing is written (the cost module is not installed). A run without a cable car writes only `cablecar_costs.csv`, for its buses.

*When it runs.* In iterations that `OutputGates.isAnalysisIteration` selects (first, last, every `writeAnalysisInterval`-th; 0 switches off): from `CablecarIterationWriter#finishIteration` with a cable car, from `CostListener#notifyIterationEnds` without one.

*Pinned by.* `CostModelTest#fileHeadersAreThePinnedOnes`.

*Limits.* Per simulated day only; no multi-day aggregation.

## 11. Wiring: CostModule, listeners, re-analysis

### In plain words

The cost part plugs in automatically with the cable car module. In a run without a cable car the runner plugs it in on its own, so buses still get a cost table. The re-analysis tool rebuilds the same parts from a finished run's files.

### Under the hood

*Where.* `costs/CostModule#install`; `CablecarModule#installAnalysis`; `Cablecar#install`; `analysis/CablecarReanalysis`.

*How it is computed.* `CostModule(standalone)#install`:

1. Binds `TransitOperationAnalysis` (singleton, also as event handler), `CostAnalysis` (singleton) and `CostParametersListener`.
2. If `fare.chargesAnything()`, binds `FareRevenue` to inner `PtFareRevenue` (singleton). It does not inject `PtFareHandler`; it asks the injector with `getExistingBinding` whether a module bound it (so Guice cannot silently create a second handler that sees no events). If none did: warning, and `byLine()` is empty. Without a fare: `FareRevenue.NONE`.
3. `standalone = true` also binds `CostListener`.
4. `@Provides` `CostParameters` (section 1) and `CostModel` (section 4; `sampleSize` from the config group).

`CablecarModule#installAnalysis` (only when `cablecar.analysis` is on) installs `CostModule(false)`; `CablecarAnalysisListener` passes the `CostAnalysis` to `CablecarIterationWriter`. `Cablecar#install`: with a cable car it adds `CablecarModule` (which itself installs `FareModule(true)`); without one it adds `CostModule(true)` if analysis is on, and `FareModule(false)`.

Re-analysis: reads the run's `output_cablecarCosts.xml` (`readCostParameters`; if absent: warning and the shipped defaults, "a run from before it was written"), builds `TransitOperationAnalysis`, `CostModel` (with the run's `cablecar.sampleSize`) and, if the fare charges anything, a `PtFareHandler` whose events go to a throwaway events manager. With age classes configured, a warning says that the general fare is used, because the re-analysis has no population (`ageOf` finds no person, so `fareOf` returns the general fare).

*Inputs and outputs.* Config: `cablecar.analysis`, `cablecar.costsFile`, `cablecar.sampleSize`, `cablecar.fare.*`, `cablecar.writeAnalysisInterval`.

*When it runs.* Module install time (bindings); `StartupListener` for the parameter file; iteration start and end listeners.

*Pinned by.* `CostModuleTest`: `anUnboundFareHandlerIsDetectedBeforeGuiceMakesOne`, `withoutTheFareModuleAFareWarnsAndTheRevenueIsZero`, `withTheFareModuleThereIsNoWarningAndTheRevenueIsPositive`, `aFareClassAloneChargesAndHasRevenue`.

*Limits.* The re-analysis fare revenue with age classes can differ from the live file.

## 12. Fare module: when a fare handler exists

### In plain words

If no price is set, no fare machinery runs at all. As soon as the fare, the surcharge or any fare class is above zero, a handler listens to the day and charges.

### Under the hood

*Where.* `fare/FareModule#install`; `config/CablecarConfigGroup.FareParameterSet#chargesAnything`.

*How it is computed.* `chargesAnything()` = `fare > 0` or `cablecarSurcharge > 0` or any `fareClass` fare > 0. If true, `FareModule` binds `PtFareHandler` as a singleton and as event handler. Additionally, `CablecarFareInVehicleCostCalculator` is bound as `RaptorInVehicleCostCalculator` only if all hold: the scenario has a cable car (constructor argument `cablecars`), `swissRailRaptor.useCapacityConstraints` is off, `cablecarSurcharge > 0`, and `surchargeInRouting` is on. The module must be an overriding module for that binding to win. `CablecarModule` installs `FareModule(true)`; `Cablecar#install` without a cable car installs `FareModule(false)`. Do not install `FareModule` next to `CablecarModule`: the handler would be bound twice.

*Inputs and outputs.* Config `cablecar.fare.{fare, cablecarSurcharge, surchargeInRouting, transactionPartner, classAttribute}` and `fareClass{minAge, maxAge, fare}` sets (defaults 0, 0, true, `pt operator`, `age`; class: min age 0, max age unlimited, fare 0). The config check (`FareParameterSet#checkConsistency`) refuses negative amounts, a blank class attribute and classes whose age ranges overlap.

*When it runs.* Module install (binding). The capacity-learning warning with code `FARE` is logged once by `supply/CablecarSupplyBuilder#addCablecars`, not by this module (MATSim may call `install` several times).

*Pinned by.* `PtFareHandlerTest#fareOffBindsNoHandler`; `SurchargeRoutingTest`: `theSurchargeStaysOutOfRoutingWhenSwitchedOff`, `capacityLearningKeepsTheSurchargeOutOfRoutingAndWarns`, `theCapacityLearningWarningIsLoggedOnce`.

*Limits.* See [configuration](../configuration.md#pt-fare).

## 13. Charging the fare: one per trip

### In plain words

A trip is everything between two real activities (home, work, shop). Changing from bus to cabin in the middle of a trip is free. The fare is charged when the person first boards any bus or cabin on that trip. If the trip includes a cable car, a surcharge is charged at the first cabin boarding. Drivers never pay, and a trip that is only walking pays nothing.

### Under the hood

*Where.* `fare/PtFareHandler#handleEvent(PersonEntersVehicleEvent)`, `#handleEvent(ActivityStartEvent)`, `#handleEvent(TransitDriverStartsEvent)`, `#charge`, `#fareOf`.

*How it is computed.*

1. `TransitDriverStartsEvent`: the driver id is remembered as a driver; the vehicle's run (line, route) is stored; the vehicle's visit counts are cleared.
2. `PersonEntersVehicleEvent` for a vehicle with a run and a person who is not a driver:
   - The person's open trip is created if needed. Trip number *n* = (real activities the person has started so far in the iteration) + 1.
   - If the trip has no ride yet: `trip.fare = fareOf(person)`, and a `PersonMoneyEvent(time, person, -fare, "pt fare", transactionPartner, "trip n")` is thrown if fare > 0.
   - A ride is recorded (line, route, vehicle, boarding facility = the vehicle's last arrival, and the visit count there).
   - If the line is a cable car line (ids from the specification via `CablecarIds.line`) and the trip has no surcharge yet: `trip.surcharge = cablecarSurcharge`, `surchargeLine` = the line, and a `PersonMoneyEvent(time, person, -surcharge, "cablecar surcharge", partner, "trip n")` is thrown if > 0. The surcharge does not depend on the fare class.
3. `ActivityStartEvent`: stage activities (`TripStructureUtils.isStageActivityType`, for example `pt interaction`) and drivers are skipped. Otherwise the person's trip counter is incremented and the open trip is closed and booked into the revenue (section 14).
4. The score then changes by `marginalUtilityOfMoney` x the (negative) amount. This is MATSim's scoring, not code of the contrib.

Constants: `PtFareHandler.PURPOSE_FARE = "pt fare"`, `PURPOSE_SURCHARGE = "cablecar surcharge"`.

*Worked example.* Fare 1.50, surcharge 0.50. A person goes home to work by bus, a walk transfer and the cable car: at the bus boarding -1.50 `pt fare` "trip 1"; at the cabin boarding -0.50 `cablecar surcharge` "trip 1". Work to home by car: no event, but the trip counter rises, so the next transit trip is "trip 3".

*Inputs and outputs.* Reads `TransitDriverStartsEvent`, `VehicleArrivesAtFacilityEvent`, `PersonEntersVehicleEvent`, `PersonLeavesVehicleEvent`, `ActivityStartEvent`. Throws `PersonMoneyEvent` (amount negative, purpose, transaction partner, reference). Config: section 12.

*When it runs.* During the mobsim, as event handler. `reset(iteration)` logs a summary of the iteration before (trips charged, split by km versus equally, rides without route length, unreadable ages) if at least one trip was charged or one ride had no route length, and clears all state.

*Pinned by.* `PtFareHandlerTest`: `onePtTripPaysOneFareWhateverItsTransfers`, `aNewTripAfterARealActivityPaysAgain`, `walkOnlyTripsRoutedAsPtPayNothing`, `theSurchargeIsChargedOncePerTripWithACablecarRide`, `aTripWithoutACablecarRideHasNoSurcharge`, `theSurchargeAppliesWhateverTheFareClass`, `transitDriversNeverPay`, `resetClearsTheIteration`, `theScoreChangesByTheMarginalUtilityOfMoneyTimesTheFare`.

*Limits.* The fare is a trip price, not distance based. Companions (sample runs) are not MATSim agents and pay nothing; the revenue is scaled by 1/f instead (section 9).

## 14. Fare revenue by line

### In plain words

The operator wants to know which line earned what. The trip fare is split over the rides of the trip by distance travelled; the surcharge goes entirely to the cable car line. Example: fare 1.50, bus ride 4 km, cabin ride 1 km: bus 1.20, cable car 0.30, plus the surcharge 0.50 to the cable car.

### Under the hood

*Where.* `fare/PtFareHandler#revenueByLine`, `#book`, `#metersOf`, `#routeMeters`, `#visitOf`, `#indexFrom`; the `costs/FareRevenue` contract (through `CostModule.PtFareRevenue`).

*How it is computed.*

1. A ride's meters = sum of the network link lengths of the transit route's network route from the link of the boarding stop (excluded) to the link of the alighting stop (included). The route's links are `startLink + linkIds + endLink`. Each route stop is placed on those links in order, searching from the position of the stop before (a route passing a link twice is read correctly). The boarding stop is the visit of the boarding facility at which the ride boarded; the alighting stop is the visit of the alighting facility at which the vehicle stands now. Visits are counted from the vehicle's arrival events in its run, so a route that visits a stop twice (a loop) works. For a cable car the links are the section links.
2. At `PersonLeavesVehicleEvent` the person's open rides in that vehicle are closed with `metersOf(ride, lastArrival of the vehicle)`. Missing route, network route, stop, visit or link: -1, which counts as 0 meters and, at close, as "ride without a route length" for the log.
3. `book(trip, revenue)`: for rides still open, the meters are computed up to the vehicle's last arrival. total = sum of meters. If total > 0, ride *i* gets `fare x meters_i / total` (counted as split by km); otherwise every ride gets `fare / number of rides` (split equally, the fallback; counted and logged at the next `reset`). Revenue accumulates per transit line id (`line.toString()`); the surcharge is added to `surchargeLine`. A trip without rides adds nothing.
4. Closed trips go into `closedRevenue` at the next real activity start. `revenueByLine()` returns a sorted copy of `closedRevenue` plus the open trips as of now; it does not change the state.

*Inputs and outputs.* Output: map transit line id to revenue (in the money unit of the fare), consumed by `CostAnalysis` as `FareRevenue#byLine`. Column `fareRevenue` of `cablecar_costs.csv` (scaled by 1/f).

*When it runs.* Booking happens during the mobsim; `revenueByLine()` is called at iteration end by `CostAnalysis#finish`.

*Pinned by.* `PtFareHandlerTest`: `revenueIsSplitByPassengerKm`, `aRideOnALoopIsMeasuredFromTheVisitItBoardedAt`, `theSurchargeGoesToTheCablecarLine`, `aRideStillOnBoardCountsItsKmUpToTheLastArrival`, `aTripStillOpenCountsInTheRevenueAndAskingChangesNothing`.

*Limits.* The fare amounts are in the money unit of the config and are not converted; the cost columns are USD. The code does not relate the two.

## 15. Fare classes

### In plain words

Different people may pay different fares by age. Each class has an age range and a fare. A person without an age, or with an age outside all classes, pays the general fare. Example: general fare 1.50; class 0 to 17 pays 0.75; class 65 and older pays 0. A 70-year-old pays nothing (no money event), a 30-year-old pays 1.50.

### Under the hood

*Where.* `fare/PtFareHandler#fareOf`, `#ageOf`; `config/CablecarConfigGroup.FareClassParameterSet`.

*How it is computed.* `fareOf(person)`: no classes configured: `fare`. Else `age = ageOf(person)`; for the classes in config order, the first with `minAge <= age <= maxAge` gives its `fare`; if the age is unknown or no class matches: `fare`. `ageOf`: the person is looked up in the scenario's population; the attribute named by `fare.classAttribute` (default `age`); a `Number` gives `intValue()` (fractions are cut off); any other value is parsed as an integer after `trim`; a text that is not a whole number gives no age and a warning (the first per iteration, with person and value; all are counted). The config check guarantees that classes do not overlap, so "first match" is the only match.

*Inputs and outputs.* Person attribute (`age` by default); config `fareClass` sets. Money event as in section 13.

*When it runs.* At the first boarding of a trip.

*Pinned by.* `PtFareHandlerTest`: `fareClassesFollowTheAgeAttribute`, `fareClassesFollowTheConfiguredAttribute`; `CostModuleTest#aFareClassAloneChargesAndHasRevenue`.

*Limits.* Ages come from the population in the scenario; the re-analysis has none (section 11).

## 16. Surcharge in routing, and capacity learning

### In plain words

People choose routes by cost. If the surcharge is on, the router should know that a cabin ride is more expensive; otherwise people ride the cable car and are surprised by the bill. So the contrib adds the surcharge to the router's cost of every cabin ride. Only the surcharge is added, not the general fare. There is one catch: SwissRailRaptor's crowding tracker (capacity learning) would turn the same extra cost into a second score penalty, so with capacity learning on, the surcharge stays out of routing.

### Under the hood

*Where.* `fare/CablecarFareInVehicleCostCalculator#getInVehicleCost`; binding in `FareModule#install`; `supply/CablecarServiceIndex#isCablecarVehicle`.

*How it is computed.* In the constructor: `surchargeUtils = cablecarSurcharge x scoring.marginalUtilityOfMoney` (the global value; values of single subpopulations are ignored). `getInVehicleCost(...)` = the default calculator's cost (`DefaultRaptorInVehicleCostCalculator`), plus `surchargeUtils` if the vehicle is not null and is a cabin (`index.isCablecarVehicle`). SwissRailRaptor passes the vehicle and takes the result as the cost of the whole ride from boarding, so the constant counts once per cabin boarding. The calculator keeps no state (the router factory is shared by all routing threads).

Binding conditions: section 12. With capacity learning on, SwissRailRaptor's `OccupancyTracker` would turn the difference to the default cost into a `PersonScoreEvent` (kind `pt-occupancy`; read from the bytecode of MATSim 2026.0), so the surcharge would enter the score twice (next to the money event). Hence the calculator is not bound then; the money event stays, so revenue is unchanged.

*Inputs and outputs.* Config `cablecarSurcharge`, `surchargeInRouting`, `scoring.marginalUtilityOfMoney`, `swissRailRaptor.useCapacityConstraints`. No events.

*When it runs.* During routing (initial routing and replanning), in all routing threads.

*Pinned by.* `CablecarFareInVehicleCostCalculatorTest`: `aCabinCostsTheDefaultPlusSurchargeTimesMarginalUtilityOfMoney`, `aBusCostsWhatTheDefaultSays`, `aMissingVehicleCostsWhatTheDefaultSays`. `SurchargeRoutingTest`: `aHighSurchargeMovesTheTripToTheBus`, `theSurchargeStaysOutOfRoutingWhenSwitchedOff`, `theTravellerStillTakesTheCableCarWithCapacityLearningOn`, `capacityLearningKeepsTheSurchargeOutOfRoutingAndWarns`, `theCapacityLearningWarningIsLoggedOnce`.

*Limits.* The router charges the surcharge once per cabin boarding; the handler charges it once per trip. A trip with two separate cabin boardings is therefore estimated with two surcharges in routing but pays one (an approximation, as in the design: a trip of two cable car rides is rare, and the router does not know the trip's earlier boardings; stated in [limitations](../limitations.md#surcharge-in-routing-is-per-ride)). With capacity learning on, the router does not see the surcharge at all ([limitations](../limitations.md#samples-companions-and-capacity-learning)).

## Data flow

```
 cost file(s) --CostParametersReader--> CostParameters --(startup)--> output_cablecarCosts.xml
                                         |      \
 spec + network + schedule + vehicles    |       \--> EnergyParameters
        |                                v
        +-------------------------> CostModel <---- Rides (ride analysis, incl. companions)
 events --> TransitOperationAnalysis -->  |  <---- SectionHours (operation analysis) --> CablecarEnergyModel
 events --> PtFareHandler --revenueByLine--+                  (hour rows: P_roll ... kWh)
        \--> PersonMoneyEvent -> score                       |
                                          v                  v
                                  CostAnalysis#finish --> CostWriter --> cablecar_costs.csv, cablecar_energy.csv
                                          \--> KPIs costPerDay, kWh (cablecar_stats.csv)
 router: CablecarFareInVehicleCostCalculator (surcharge only, if no capacity learning)
```

## Discrepancies found

None open. The items found while writing this page were fixed on 2026-10-31 (fallback wording and `daysPerYear` in `docs/costs.md`, `perCabinHour` wording, `LineOperation#mode` comment, `unsourcedShare` in [0, 1]); the routing surcharge is per cable car ride while the charge is per trip, an approximation kept on purpose and stated in `docs/limitations.md`.

