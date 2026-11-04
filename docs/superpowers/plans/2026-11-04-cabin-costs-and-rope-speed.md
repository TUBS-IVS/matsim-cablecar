# Cabin Costs and One Rope Speed Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The cabin fleet of a cable car line enters capital, maintenance and insurance, and a section time that contradicts the rope speed of the line's technology stops the run.

**Architecture:** Five new parameters per cost block (Task 1) feed a signed cabin term in `CostModel.cablecar`, which prices the line's installed cabins against a typical density; `LineCosts` and `cablecar_costs.csv` gain `fleet` (Task 2). Two helpers in `CablecarPresets` (rope speed of a line, length of a section) serve a new `TRAVEL_TIME` rule in `CablecarScenarioValidator` and a warning in `CostModel` for reanalyses (Task 3).

**Tech Stack:** Java, Maven wrapper (offline), JUnit 5, AssertJ, MATSim.

**Spec:** `docs/superpowers/specs/2026-11-04-cabin-costs-and-rope-speed-design.md`. The spec owns the parameter values, units, statuses and sources (its table) and the formulas. This plan points to them and does not copy them.

## Models and effort per task

| Task | Implementer | Reviewer | Why |
|---|---|---|---|
| 1. Cabin parameters in the cost file | Sonnet 5.5, effort medium | Haiku 5.5, effort high | Mostly copying 40 values with sources into 8 blocks; little logic. The reviewer compares every value, status and source against the spec table, a checklist job. |
| 2. Cabin term and `fleet` column | Opus 5.5, effort high | Sonnet 5.5, effort high | Money formulas, the unsourced sets and pinned numbers. A wrong sign or rate gives plausible but wrong costs without any test failing loudly. |
| 3. One rope speed | Sonnet 5.5, effort high | Sonnet 5.5, effort medium | Two shared helpers, one validator rule, one warning. The edge cases are spelled out as tests below. |
| 4. Push and PR | this session (controller), no subagent | – | Needs the owner's go-ahead and the app's PR tools. |
| 5. Final review and fixes | Fable 5.1, effort high | – | The last independent look at the whole branch; it fixes every finding in the branch. |

Tasks 2 and 3 both edit `CostModel.java` (different methods), so the tasks run in order 1, 2, 3, 4, 5.

## Global Constraints

- Work only in the executing session's own worktree, on its branch that starts from `feat/cabin-cost-consistency` (the commit with the spec and this plan). Never switch branches in the main checkout and never run a bare `git stash`.
- Every cost parameter has a value, a unit, a status and a source. The source of a sourced or derived value names register ids of `docs/costs.md` (`CostParametersReaderTest#everySourceResolvesToAIdOfTheRegisterInTheDocs`); an unsourced one starts with "Unsourced:". A token like `L1` or `L2` in a source text parses as a register id and fails that test: write "Cablebus line 1".
- Cabins are never rounded: fleet = cabins in service x (1 + `cabinSpareRatio`), a fractional number.
- The travel-time tolerance is 1 s and inclusive: |t - length / v| <= 1 passes. The code is `TRAVEL_TIME`.
- The column `fleet` comes last in `cablecar_costs.csv`.
- Per task, run only the named test classes with `./mvnw -o -q test -Dtest=<Classes>`. No full local suite: CI decides.
- A task that changes analysis outputs regenerates the fingerprint: `./mvnw -o -q test -Dtest=AnalysisOutputInvarianceTest -Dcablecar.outputs.update=true` (it fails on purpose), then the same without the property (PASS). The commit message says why the outputs changed.
- Commit messages: `type: summary` in English, ending with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Docs state each fact once. The parameter tables of `docs/costs.md` own the values; other pages link there.

## Review Focus

1. **A user technology without the cabin parameters**, for example in an older run's `output_cablecarCosts.xml` that a reanalysis reads: the reader names each missing parameter when the run starts (test in Task 1).
2. **A line with fewer cabins than the typical density, down to none** (headway 0): the cabin term is negative, but capital, maintenance and insurance stay positive (test in Task 2).
3. **A file technology `MDG` based on `MDG` without its own speed**: the rope speed is the built-in 6.0 m/s, and the chain walk ends (test in Task 3).
4. **A section with a geometry and without `distanceMeters`, its time computed from the rope speed**: it passes, because the check measures the geometry as the expansion does (test in Task 3).
5. **An older run whose section time contradicts its technology**: a reanalysis warns instead of failing, and the energy takes the technology's rope speed (test in Task 3).

---

### Task 1: The five cabin parameters in every cable car block

**Files:**
- Modify: `src/main/java/org/matsim/contrib/cablecar/costs/CostParameters.java` (constants after `ELECTRICITY_PRICE_PER_KWH`, `REQUIRED_CABLECAR`, accessors on `CablecarCosts`)
- Modify: `src/main/resources/cablecar/cablecar-costs.xml` (all eight `cablecar` blocks)
- Modify: `src/test/java/org/matsim/contrib/cablecar/costs/CostParametersReaderTest.java`
- Modify: `docs/costs.md` (section "The parameter file" and the two cable car parameter tables)
- Regenerate: `src/test/resources/cablecar/grid-analysis-outputs.txt`

**Interfaces:**
- Produces: the constants `CABIN_PRICE = "cabinPrice"`, `REFERENCE_CABINS_PER_KM = "referenceCabinsPerKm"`, `CABIN_SPARE_RATIO = "cabinSpareRatio"`, `CABIN_LIFETIME_YEARS = "cabinLifetimeYears"` and `CABIN_MAINTENANCE_SHARE_OF_PRICE_PER_YEAR = "cabinMaintenanceShareOfPricePerYear"` in `CostParameters`, all five in `REQUIRED_CABLECAR`. The accessors `Param cabinPrice()`, `Param referenceCabinsPerKm()`, `Param cabinSpareRatio()`, `Param cabinLifetimeYears()` and `Param cabinMaintenanceShareOfPricePerYear()` on `CostParameters.CablecarCosts`.

- [ ] **Step 1: Write the failing tests in `CostParametersReaderTest`**

```java
/** The cabin parameters of the spec table, the same at both price levels. */
@Test
void theCabinParametersHaveTheSpecValues() {
	CostParameters costs = CostParametersReader.readDefaults();
	for (PriceLevel level : PriceLevel.values()) {
		List<CablecarCosts> blocks = List.of(costs.cablecar("MDG", level), costs.cablecar("BDG", level),
				costs.cablecar("TDG", level), costs.cablecar("TDG_TRI", level));
		assertThat(blocks).extracting(c -> c.cabinPrice().value()).containsExactly(47_545.0, 183_359.0, 319_173.0, 319_173.0);
		assertThat(blocks).extracting(c -> c.cabinPrice().status())
				.containsExactly(Status.DERIVED, Status.UNSOURCED, Status.DERIVED, Status.DERIVED);
		assertThat(blocks).extracting(c -> c.referenceCabinsPerKm().value()).containsExactly(28.8, 22.4, 16.0, 16.0);
		assertThat(blocks).extracting(c -> c.referenceCabinsPerKm().status())
				.containsExactly(Status.DERIVED, Status.UNSOURCED, Status.DERIVED, Status.DERIVED);
		for (CablecarCosts c : blocks) {
			assertThat(c.cabinSpareRatio().value()).isEqualTo(0.06);
			assertThat(c.cabinLifetimeYears().value()).isEqualTo(25.0);
			assertThat(c.cabinLifetimeYears().status()).isEqualTo(Status.SOURCED);
			assertThat(c.cabinMaintenanceShareOfPricePerYear().value()).isEqualTo(0.035);
			assertThat(c.cabinMaintenanceShareOfPricePerYear().status()).isEqualTo(Status.SOURCED);
		}
	}
}
```

Add the five parameters to `COSTS_OF_A_TECHNOLOGY` (status `derived`, source `test`; values 47545, 28.8, 0.06, 25, 0.035) and change the comment "the 13 cost parameters alone" to 18. Then add review focus 1 to `aUserTechnologyMustBeCompleteForItsEnergyMode`:

```java
// a missing cabin parameter is named like any other cost parameter
assertThat(problems(userTechnology("y-cabin.xml", "Y", "energyMode=\"perCabinHour\"",
		COSTS_OF_A_TECHNOLOGY.replaceAll("(?m)^.*\"cabinPrice\".*\\R", "") + KWH_PER_CABIN_HOUR)))
		.singleElement().satisfies(m -> assertThat(m).contains("missing parameter 'cabinPrice'"));
```

- [ ] **Step 2: Run the tests and see them fail**

Run: `./mvnw -o -q test -Dtest=CostParametersReaderTest`
Expected: compilation failure, `cannot find symbol` for `cabinPrice()`.

- [ ] **Step 3: Add the constants, the `REQUIRED_CABLECAR` entries and the five accessors to `CostParameters`**

`KNOWN_CABLECAR` is built from `REQUIRED_CABLECAR` and needs no change. `checkLifetimes` already checks `cabinLifetimeYears`, because its name ends in `LifetimeYears`. Give each accessor a Javadoc line with its unit.

- [ ] **Step 4: Add the five parameters to every block of `cablecar-costs.xml`**

Put them after `vehiclesAndRopesLifetimeYears` in each of the eight blocks (four technologies, EU and US), with the values, units, statuses and sources of the spec table. EU and US are equal.

- [ ] **Step 5: Run the tests and see them pass**

Run: `./mvnw -o -q test -Dtest=CostParametersReaderTest+CostModelTest`
Expected: PASS. The cost model does not use the parameters yet, and `CostModelTest#writtenParametersReadBackEqual` shows that the writer carries them.

- [ ] **Step 6: Update `docs/costs.md`**

In "The parameter file", "the thirteen cost parameters of every block (...)" becomes eighteen and names the five cabin parameters. Add rows for `cabinSpareRatio`, `cabinLifetimeYears` and `cabinMaintenanceShareOfPricePerYear` to "Cable car: parameters that do not depend on the technology", and rows for `cabinPrice` and `referenceCabinsPerKm` to "Cable car: parameters that depend on the technology", in the style of the existing rows and with the spec's values and sources. The `referenceCabinsPerKm` row also carries the spec's rule for own project figures: a file that overrides `capexPerKmAllIn` with a real project's figure sets `referenceCabinsPerKm` to that project's installed cabins per km.

- [ ] **Step 7: Regenerate the output fingerprint**

Run the two fingerprint commands of the Global Constraints.
Expected: `git diff src/test/resources/cablecar/grid-analysis-outputs.txt` changes only the line of `output_cablecarCosts.xml`.

- [ ] **Step 8: Commit**

```bash
git add src/main/java/org/matsim/contrib/cablecar/costs/CostParameters.java src/main/resources/cablecar/cablecar-costs.xml src/test/java/org/matsim/contrib/cablecar/costs/CostParametersReaderTest.java docs/costs.md src/test/resources/cablecar/grid-analysis-outputs.txt
git commit -m "feat: add the cabin cost parameters to every cable car block" -m "The effective cost file of a run gains the five parameters, so the fingerprint of output_cablecarCosts.xml is regenerated."
```

### Task 2: The cabin term in capital, maintenance and insurance, and the `fleet` column

**Files:**
- Modify: `src/main/java/org/matsim/contrib/cablecar/costs/CostModel.java` (`LineCosts`, `cablecar(CablecarInputs, double)`, `bus(LineOperation, BusCosts, double)`, the class Javadoc paragraph "Cable car line", the Javadoc of `cablecar`)
- Modify: `src/main/java/org/matsim/contrib/cablecar/costs/CostWriter.java` (`COSTS_COLUMNS`, `writeCosts`)
- Modify: `src/test/java/org/matsim/contrib/cablecar/costs/CostModelTest.java`
- Modify: `docs/costs.md`, `docs/internals/4-costs-energy-fare.md`
- Regenerate: `src/test/resources/cablecar/grid-analysis-outputs.txt`

**Interfaces:**
- Consumes: the Task 1 accessors.
- Produces: `record LineCosts(String mode, String lineId, double capital, double staff, double maintenance, double insurance, double energy, double overhead, double total, double kWh, double fareRevenue, double unsourcedShare, double fleet)`, and the last column `fleet` of `cablecar_costs.csv`.

- [ ] **Step 1: Write the failing tests in `CostModelTest`**

```java
/** Spec part 1: at one headway a slower rope needs more cabins, and they cost their price at the cabin rates. */
@Test
void aSlowerRopeAtTheSameHeadwayPaysItsExtraCabinsAtTheCabinRates() {
	CostParameters costs = CostParametersReader.readDefaults();
	CablecarCosts mdg = costs.cablecar("MDG");
	// 3 km, two directions, 60 s headway: one way 500 s at 6 m/s or 750 s at 4 m/s; the same span, so the staff is equal
	CablecarInputs fast = new CablecarInputs("L", "MDG", 3000, 3, 6 * 3600, 20 * 3600, 6.0, 1000, 60, List.of(), Map.of());
	CablecarInputs slow = new CablecarInputs("L", "MDG", 3000, 3, 6 * 3600, 20 * 3600, 4.0, 1500, 60, List.of(), Map.of());
	LineCosts f = new CostModel(costs).cablecar(fast, 0).costs();
	LineCosts s = new CostModel(costs).cablecar(slow, 0).costs();

	double spare = 1 + mdg.cabinSpareRatio().value();
	double extraCapex = (1500 / 60.0 - 1000 / 60.0) * spare * mdg.cabinPrice().value();
	int days = costs.finance().daysPerYear();
	assertThat(f.fleet()).isCloseTo(1000 / 60.0 * spare, within(1e-9));
	assertThat(s.fleet()).isCloseTo(1500 / 60.0 * spare, within(1e-9));
	assertThat(s.capital() - f.capital()).isCloseTo(
			CostModel.annuityFactor(costs.finance().interestRate(), mdg.cabinLifetimeYears().value()) * extraCapex / days, within(1e-6));
	assertThat(s.maintenance() - f.maintenance())
			.isCloseTo(mdg.cabinMaintenanceShareOfPricePerYear().value() * extraCapex / days, within(1e-6));
	assertThat(s.insurance() - f.insurance()).isCloseTo(mdg.insuranceShareOfCapexPerYear().value() * extraCapex / days, within(1e-6));
	assertThat(s.staff()).isEqualTo(f.staff());
}

/** Spec part 1: the cabin term is the fleet against the reference density; at that density the capex formulas hold alone. */
@Test
void theCabinTermIsTheFleetAgainstTheReferenceDensity() throws IOException {
	CostParameters costs = CostParametersReader.read(file("reference.xml", """
			<costParameters currency="USD" priceYear="2025">
				<cablecar technology="MDG" priceLevel="US">
					<param name="cabinSpareRatio" value="0" unit="share of the cabins in service" status="derived" source="test"/>
					<param name="referenceCabinsPerKm" value="20" unit="installed cabins per km of line" status="derived" source="test"/>
				</cablecar>
			</costParameters>"""));
	CablecarCosts mdg = costs.cablecar("MDG", CostParameters.PriceLevel.US);
	int days = costs.finance().daysPerYear();
	double capex = mdg.capexPerKmAllIn().value(); // a line of 1 km
	// a round trip of 400 s at 20 s: 20 cabins, the reference fleet of 1 km
	LineCosts typical = new CostModel(costs).cablecar(
			new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 16 * 3600, 6.0, 400, 20, List.of(), Map.of()), 0).costs();
	assertThat(typical.capital()).isCloseTo(
			CostModel.blendedAnnuityFactor(mdg, costs.finance().interestRate()) * capex / days, within(1e-6));
	assertThat(typical.maintenance()).isCloseTo(mdg.maintenanceShareOfCapexPerYear().value() * capex / days, within(1e-9));
	assertThat(typical.insurance()).isCloseTo(mdg.insuranceShareOfCapexPerYear().value() * capex / days, within(1e-9));
	// a round trip of 200 s: 10 cabins, 10 below the reference
	LineCosts sparse = new CostModel(costs).cablecar(
			new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 16 * 3600, 6.0, 200, 20, List.of(), Map.of()), 0).costs();
	double cabinCapex = -10 * mdg.cabinPrice().value();
	assertThat(sparse.maintenance()).isCloseTo((mdg.maintenanceShareOfCapexPerYear().value() * capex
			+ mdg.cabinMaintenanceShareOfPricePerYear().value() * cabinCapex) / days, within(1e-9));
	assertThat(sparse.insurance()).isCloseTo(mdg.insuranceShareOfCapexPerYear().value() * (capex + cabinCapex) / days, within(1e-9));
}

/** Review focus 2: a line without cabins has a negative cabin term, but its capital, maintenance and insurance stay positive. */
@Test
void aLineWithoutCabinsKeepsPositiveCapitalMaintenanceAndInsurance() {
	LineCosts l = new CostModel(CostParametersReader.readDefaults()).cablecar(
			new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 16 * 3600, 6.0, 0, 0, List.of(), Map.of()), 0).costs();
	assertThat(l.fleet()).isZero();
	assertThat(l.capital()).isPositive();
	assertThat(l.maintenance()).isPositive();
	assertThat(l.insurance()).isPositive();
}

/** The spec's parameter sets: an unsourced cabin price makes capital, maintenance and insurance unsourced. */
@Test
void anUnsourcedCabinPriceMakesCapitalMaintenanceAndInsuranceUnsourced() throws IOException {
	CostParameters costs = CostParametersReader.read(file("unsourced-cabin.xml", """
			<costParameters currency="USD" priceYear="2025">
				<cablecar technology="MDG" priceLevel="US">
					<param name="cabinPrice" value="47545" unit="USD per cabin" status="unsourced" source="Unsourced: test"/>
				</cablecar>
			</costParameters>"""));
	LineCosts l = new CostModel(costs).cablecar(
			new CablecarInputs("L", "MDG", 1000, 2, 6 * 3600, 16 * 3600, 6.0, 400, 20, List.of(), Map.of()), 0).costs();
	// at the US level the energy and the overhead are unsourced anyway; staff is the only component left that is not
	assertThat(l.unsourcedShare()).isCloseTo((l.total() - l.staff()) / l.total(), within(1e-12));
}
```

Change the existing tests:
- `bonnCheck`: the user file also gives `<param name="referenceCabinsPerKm" value="26.5" unit="installed cabins per km of line" status="derived" source="test: Bonn 95 cabins x 1.06 over 3.8 km, so the cabin term is 0"/>`. Add that to the Javadoc in one clause. The assertions stay.
- `genericMdgCapexOnALineOfBonnsSize`: expect `2_882_963` within 1.5. Comment: 95 x 1.06 = 100.7 installed cabins against 28.8 x 3.8 = 109.44 typical ones, so -8.74 cabins x 47,545 USD at 3.5 % maintenance and 0.2 % insurance a year, -15,375 USD.
- `ntdCheckReproducesSiouxAreaMetro`: `assertThat(c.fleet()).isCloseTo(18 * (1 + costs.busType("diesel40ft_US").spareRatio().value()), within(1e-9));`
- `fileHeadersAreThePinnedOnes`: `new LineCosts("cablecar", "L1", 1, 2, 3, 4, 5, 6, 21, 100, 7, 0.5, 12.5)`. The header ends `;unsourcedShare;fleet` and the row ends `;0.5;12.5`.
- The Javadoc of `cabinsInServiceAreTheRoundTripOverTheHeadwayAllDay`: replace "The fleet does not enter: the capital of a cable car is its capex per km." with a pointer to `aSlowerRopeAtTheSameHeadwayPaysItsExtraCabinsAtTheCabinRates`.

- [ ] **Step 2: Run the tests and see them fail**

Run: `./mvnw -o -q test -Dtest=CostModelTest`
Expected: compilation failure, `cannot find symbol` for `fleet()`.

- [ ] **Step 3: Implement the cabin term in `CostModel.cablecar` and the `fleet` of both line kinds**

Use the spec's formulas (part 1) for capital, maintenance and insurance. Add the cabin parameters to the three parameter sets of the unsourced share, as the spec lists them. `LineCosts.fleet` is the spec's `fleet` for a cable car line, and the existing local `fleet` of `bus`. In the class Javadoc and in the Javadoc of `cablecar`, drop "cabins included, so the fleet does not enter" and describe the cabin term in one sentence.

- [ ] **Step 4: Append the column `fleet` in `CostWriter`**

Append `"fleet"` to `COSTS_COLUMNS` and `Csv.number(c.fleet())` as the last cell of the row.

- [ ] **Step 5: Run the tests and see them pass**

Run: `./mvnw -o -q test -Dtest=CostModelTest+CostParametersReaderTest`
Expected: PASS.

- [ ] **Step 6: Update the docs**

`docs/costs.md`:
- "Cable car line (per simulated day)": the rows `capital` and `maintenance`, `insurance` take the spec's formulas.
- The bullet "Cabins in service": replace "The fleet does not enter the costs: the capital of a cable car is its capex per km, cabins included." with one sentence on the cabin term.
- "Unsourced share": the three cable car rows gain the cabin parameters, as the spec lists them.
- "Checks": the Bonn check names its `referenceCabinsPerKm` of 26.5, and the side figure becomes 2,882,963 USD, with the reason from the test comment.
- "Output files": a row for `fleet`.
- "Doubts": one new item. The MDG cabin price rests on one resort cabin, the TDG price on one planning table, and BDG and TDG_TRI are not sourced. The reference densities are medians of 7 and 3 projects, with ranges of 11 to 44 and 6 to 20 cabins per km.

`docs/internals/4-costs-energy-fare.md`: the table row `capex` ("cabins included") gets a row for the cabin term next to it. The sentence "The fleet does not enter: the cabins are part of the capex per km." goes. `LineCosts` gains `fleet` in the outputs of section 3. The unsourced sets of section 7 and the column table gain the cabin parameters and `fleet`. "Pinned by" names the four new tests.

- [ ] **Step 7: Regenerate the output fingerprint**

Run the two fingerprint commands of the Global Constraints.
Expected: only the lines of `cablecar_stats.csv` (its `costPerDay`) and of the two `cablecar_costs.csv` change.

- [ ] **Step 8: Commit**

```bash
git add src/main/java/org/matsim/contrib/cablecar/costs/CostModel.java src/main/java/org/matsim/contrib/cablecar/costs/CostWriter.java src/test/java/org/matsim/contrib/cablecar/costs/CostModelTest.java docs/costs.md docs/internals/4-costs-energy-fare.md src/test/resources/cablecar/grid-analysis-outputs.txt
git commit -m "feat: cost the cabin fleet against a typical density" -m "Capital, maintenance and insurance get a signed cabin term, and cablecar_costs.csv gains the column fleet. The costs change, so the output fingerprint is regenerated."
```

### Task 3: One rope speed for the timetable and the energy

**Files:**
- Modify: `src/main/java/org/matsim/contrib/cablecar/specification/CablecarPresets.java`
- Modify: `src/main/java/org/matsim/contrib/cablecar/supply/CablecarScenarioValidator.java` (`checkLine` and the new method)
- Modify: `src/main/java/org/matsim/contrib/cablecar/costs/CostModel.java` (`ropeSpeed` and the constructor loop over the lines)
- Test: `src/test/java/org/matsim/contrib/cablecar/specification/CablecarPresetsTest.java`, `src/test/java/org/matsim/contrib/cablecar/supply/CablecarScenarioValidatorTest.java`, `src/test/java/org/matsim/contrib/cablecar/costs/CostModelTest.java`
- Modify: `docs/configuration.md` (the `section` row, "Precedence", "Travel time"), `docs/reference.md` (`TRAVEL_TIME`), `docs/internals/2-input-and-supply.md` (`TRAVEL_TIME`), `docs/costs.md` (the bullet "Rope speed"), `docs/internals/4-costs-energy-fare.md` (section 4, step 2)

**Interfaces:**
- Produces:
  - `public static OptionalDouble CablecarPresets.ropeSpeedMps(CablecarSpecification spec, Line line)`: the first `ropeSpeedMps` on the line's technology chain, resolved as the spec describes; empty without a technology or without a speed on the chain.
  - `public static double CablecarPresets.sectionLengthMeters(CablecarSpecification spec, Section section)`: `distanceMeters`, else the 2-D geometry length, else the beeline; `NaN` if a station it needs is unknown.
  - `public static List<ValidationProblem> CablecarScenarioValidator.travelTimeProblems(CablecarSpecification spec, Line line)`: code `TRAVEL_TIME`, location `line <line id>, section <section id>`.

- [ ] **Step 1: Write the failing tests**

In `CablecarPresetsTest`:

```java
/** Spec part 2: the rope speed of a line is the first on its technology chain, resolved as the expansion resolves it. */
@Test
void theRopeSpeedOfALineIsTheFirstOnItsTechnologyChain() throws IOException {
	CablecarSpecification builtIn = mdg();
	assertThat(CablecarPresets.ropeSpeedMps(builtIn, builtIn.lines().get(0))).hasValue(6.0);
	CablecarSpecification slow = CablecarPresets.expand(raw("slow.xml",
			"<technology id=\"slow\" basedOn=\"MDG\" ropeSpeedMps=\"4\"/>\n", line("technology=\"slow\"", "")));
	assertThat(CablecarPresets.ropeSpeedMps(slow, slow.lines().get(0))).hasValue(4.0);
	// review focus 3: a file MDG based on MDG continues with the built-in MDG
	CablecarSpecification self = CablecarPresets.expand(raw("self-speed.xml",
			"<technology id=\"MDG\" basedOn=\"MDG\" capacity=\"6\"/>\n", line("technology=\"MDG\"", "")));
	assertThat(CablecarPresets.ropeSpeedMps(self, self.lines().get(0))).hasValue(6.0);
}

/** The length that a computed travel time uses: distanceMeters, else the geometry, else the beeline. */
@Test
void theSectionLengthIsItsDistanceElseItsGeometryElseTheBeeline() throws IOException {
	CablecarSpecification fallback = fallbackLine();
	List<Section> sections = fallback.lines().get(0).sections();
	assertThat(CablecarPresets.sectionLengthMeters(fallback, sections.get(0)))
			.isCloseTo(Math.hypot(300, 400) + 600 + Math.hypot(300, 1606 - 1000), within(1e-9));
	assertThat(CablecarPresets.sectionLengthMeters(fallback, sections.get(1))).isCloseTo(3847 - 1606, within(1e-9));
	assertThat(CablecarPresets.sectionLengthMeters(fallback, new Section("X", "S", "M", 100, OptionalDouble.of(1234), Optional.empty())))
			.isEqualTo(1234.0);
	assertThat(CablecarPresets.sectionLengthMeters(fallback, new Section("Y", "S", "nowhere", 100, OptionalDouble.empty(), Optional.empty())))
			.isNaN();
}
```

In `CablecarScenarioValidatorTest`, with a helper `withTechnology(CablecarSpecification s, String id)` that puts `Optional.of(id)` on every line (built like `mapSection`):

```java
/** Spec part 2: a section time that contradicts the rope speed of the line's technology stops the run, naming the fitting time. */
@Test
void aTravelTimeThatContradictsTheRopeSpeedOfTheTechnologyFails() throws Exception {
	init();
	assertThat(CablecarPresets.ropeSpeedMps(spec, spec.lines().get(0))).isEmpty(); // the grid line names no technology
	// AB: 240 s for 1540 m, at 6 m/s 257 s; BC: 240 s for the beeline of 1486.6 m, at 6 m/s 248 s
	spec = withTechnology(spec, "MDG");
	assertOnly(Code.TRAVEL_TIME, "line L1, section AB");
	assertThat(problemsOfAddCablecars()).filteredOn(p -> p.location().equals("line L1, section AB")).singleElement()
			.satisfies(p -> assertThat(p.message()).contains("travelTimeSeconds 240 ").contains("6.0 m/s").contains("'MDG'")
					.contains("1540 m").contains("257 s"));
}

/** Within 1 s of length over rope speed passes, on both sides of it. */
@Test
void aTravelTimeWithinOneSecondOfLengthOverRopeSpeedPasses() throws Exception {
	init();
	spec = mapSection(withTechnology(spec, "MDG"), "BC",
			s -> new Section(s.id(), s.fromStation(), s.toStation(), 248, s.distanceMeters(), s.geometry()));
	for (double ab : List.of(256.0, 257.0)) { // 1540 / 6 = 256.7
		CablecarSpecification fitting = mapSection(spec, "AB",
				s -> new Section(s.id(), s.fromStation(), s.toStation(), ab, s.distanceMeters(), s.geometry()));
		assertThat(CablecarScenarioValidator.validateSpecification(fitting)).noneMatch(p -> p.code() == Code.TRAVEL_TIME);
	}
	CablecarSpecification off = mapSection(spec, "AB",
			s -> new Section(s.id(), s.fromStation(), s.toStation(), 258, s.distanceMeters(), s.geometry()));
	assertThat(CablecarScenarioValidator.validateSpecification(off)).extracting(ValidationProblem::location)
			.containsExactly("line L1, section AB");
}

/** Review focus 4: a section without distanceMeters is measured along its geometry, as the expansion measures it. */
@Test
void aSectionWithOnlyAGeometryIsCheckedAgainstTheGeometryLength() throws Exception {
	init();
	spec = mapSection(withTechnology(spec, "MDG"), "BC",
			s -> new Section(s.id(), s.fromStation(), s.toStation(), 248, s.distanceMeters(), s.geometry()));
	// A (1050, 2000) to (1050, 2500) to B (2500, 2500): 1950 m, 325 s at 6 m/s; the beeline of 1533.8 m would take 256 s
	Geometry bent = new Geometry(List.of(new StationVertex("A"),
			new PointVertex(1050, 2500, OptionalDouble.empty(), OptionalDouble.empty()), new StationVertex("B")));
	CablecarSpecification alongGeometry = mapSection(spec, "AB",
			s -> new Section(s.id(), s.fromStation(), s.toStation(), 325, OptionalDouble.empty(), Optional.of(bent)));
	assertThat(CablecarScenarioValidator.validateSpecification(alongGeometry)).noneMatch(p -> p.code() == Code.TRAVEL_TIME);
	CablecarSpecification beeline = mapSection(spec, "AB",
			s -> new Section(s.id(), s.fromStation(), s.toStation(), 256, OptionalDouble.empty(), Optional.of(bent)));
	assertThat(CablecarScenarioValidator.validateSpecification(beeline)).extracting(ValidationProblem::location)
			.containsExactly("line L1, section AB");
}
```

In `CostModelTest` (review focus 5; the fixture line runs AB in 60 s, about 25 m/s):

```java
/** A reanalysis does not run the validator: a contradicting time is a warning, and the energy takes the technology's rope speed. */
@Test
void aTravelTimeThatContradictsTheTechnologyIsAWarningInTheCostModel() throws IOException {
	Scenario scenario = fixtureScenario("contradiction", false);
	CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
	Line l = spec.lines().get(0);
	CablecarSpecification mdg = new CablecarSpecification(spec.geoAnchor(), spec.cabinTypes(), spec.profiles(),
			spec.sharingRules(), spec.stations(),
			List.of(new Line(l.id(), l.cabinTypeId(), Optional.of("MDG"), l.sections(), l.routes())), spec.technologies());
	assertThat(CablecarScenarioValidator.travelTimeProblems(mdg, mdg.lines().get(0))).isNotEmpty();

	CostModel model = new CostModel(CostParametersReader.readDefaults(), mdg, scenario.getNetwork(),
			scenario.getTransitSchedule(), scenario.getTransitVehicles(), 1.0);
	HourEnergy h = model.compute(List.of(new LineOperation("cablecar", "cc_L1", 1, 1, 99, 0, 0)), Map.of(), List.of(),
			Map.of()).energy().getFirst().hour();

	double lengthM = scenario.getNetwork().getLinks().get(Id.createLinkId("cc_AB_1")).getLength();
	EnergyInputs atSixMps = new EnergyInputs(lengthM, 2, 2 * 68 / 12.0, 6.0, List.of(), Map.of(), 0, 0);
	HourEnergy e = CablecarEnergyModel.perHour(atSixMps, EnergyParameters.of(CostParametersReader.readDefaults(), "MDG")).getFirst();
	assertThat(h.pRollKw()).isCloseTo(e.pRollKw(), within(1e-9));
}
```

- [ ] **Step 2: Run the tests and see them fail**

Run: `./mvnw -o -q test -Dtest=CablecarPresetsTest+CablecarScenarioValidatorTest+CostModelTest`
Expected: compilation failure, `cannot find symbol` for `ropeSpeedMps`, `sectionLengthMeters` and `travelTimeProblems`.

- [ ] **Step 3: Add the two helpers to `CablecarPresets`**

`ropeSpeedMps`: start at `line.technology()`. Look each id up in `spec.technologies()` first, else in `builtIns()`, and take the first present `ropeSpeedMps`. Follow `basedOn`. A specification technology X based on X, where X is a built-in, continues with the built-in X, as `Expansion.resolve` does. A repeated or unknown id ends the walk with empty (the expansion reports those).

`sectionLengthMeters`: move the body of `Expansion.distance(RawSection, String)` into a private static `length(OptionalDouble distanceMeters, Optional<Geometry> geometry, String from, String to, Function<String, Station> stations)`. It returns `NaN` where the endpoint stations of the beeline are missing, and skips an unknown station vertex of a geometry, as today. `Expansion.distance` calls it with its `station(id, where)` lookup, which keeps reporting unknown stations, and maps `NaN` to 0 as today. `sectionLengthMeters` calls it with a lookup over `spec.stations()` that gives `null` for an unknown id (`spec.station(id)` throws instead). The tests `theDistanceFallsBackToTheLengthOfTheGeometry` and `theDistanceFallsBackToTheBeeline` pin that the expansion is unchanged.

- [ ] **Step 4: Add `travelTimeProblems` to `CablecarScenarioValidator` and call it from `checkLine`**

Without a rope speed there are no problems. Skip a section whose time is not positive (the existing rule reports it) or whose length is not finite and positive. A section fails if |t - length / v| > 1. The message, with `Locale.ROOT`:

```java
String.format(Locale.ROOT, "travelTimeSeconds %.0f does not fit the rope speed %s m/s of technology '%s': %.0f m take %.0f s; "
		+ "give travelTimeSeconds=\"%.0f\", leave it out, or change ropeSpeedMps", t, v, line.technology().get(), length,
		Math.ceil(length / v), Math.ceil(length / v))
```

The Javadoc names the rule as one rope speed for the timetable and the energy (spec part 2).

- [ ] **Step 5: Use the helper in `CostModel` and warn on a contradiction**

`ropeSpeed(spec, line)` maps `CablecarPresets.ropeSpeedMps(spec, line)` to `OptionalSpeed` (present means `fromPreset`). In the constructor loop, after the mixed-headway check, log every `CablecarScenarioValidator.travelTimeProblems(spec, line)` with `LOG.warn("cable car line {}: {}; a new run refuses this (validation code TRAVEL_TIME), the costs take the rope speed of the technology", line.id(), p.message())`.

- [ ] **Step 6: Run the tests and see them pass**

Run: `./mvnw -o -q test -Dtest=CablecarPresetsTest+CablecarScenarioValidatorTest+CostModelTest+AnalysisOutputInvarianceTest`
Expected: PASS. The grid line names no technology, so the outputs do not change.

- [ ] **Step 7: Update the docs**

- `docs/configuration.md`: the `section` row says that on a line whose technology gives a rope speed an explicit `travelTimeSeconds` must lie within 1 s of distance / rope speed (`TRAVEL_TIME`). In "Precedence", `travelTimeSeconds` leaves the list of attributes that beat the technology, and one sentence says it must agree with the rope speed instead. "Travel time" gains the rule and its reason (the timetable and the energy would use different speeds), and says that a reanalysis of an older run only warns.
- `docs/reference.md` and `docs/internals/2-input-and-supply.md`: the `TRAVEL_TIME` row adds "or more than 1 s off the section's distance over the rope speed of the line's technology". The internals row names `CablecarScenarioValidator#travelTimeProblems`, `CablecarPresets#ropeSpeedMps` and `#sectionLengthMeters`.
- `docs/costs.md`, the bullet "Rope speed": one sentence with a link to the configuration rule, plus the warning on a reanalysis.
- `docs/internals/4-costs-energy-fare.md`, section 4, step 2: the rope speed comes from `CablecarPresets.ropeSpeedMps`, and a contradicting section time is logged.

- [ ] **Step 8: Commit**

```bash
git add src/main/java/org/matsim/contrib/cablecar/specification/CablecarPresets.java src/main/java/org/matsim/contrib/cablecar/supply/CablecarScenarioValidator.java src/main/java/org/matsim/contrib/cablecar/costs/CostModel.java src/test/java/org/matsim/contrib/cablecar/specification/CablecarPresetsTest.java src/test/java/org/matsim/contrib/cablecar/supply/CablecarScenarioValidatorTest.java src/test/java/org/matsim/contrib/cablecar/costs/CostModelTest.java docs/configuration.md docs/reference.md docs/internals/2-input-and-supply.md docs/costs.md docs/internals/4-costs-energy-fare.md
git commit -m "feat: one rope speed for the timetable and the energy" -m "A section time that contradicts the rope speed of the line's technology is a TRAVEL_TIME problem; a reanalysis logs it and costs the energy at the rope speed."
```

### Task 4: Push and open the PR (controller)

- [ ] **Step 1: Get the owner's go-ahead to push.** A push happens only on request.
- [ ] **Step 2: Push the branch:** `git push -u origin HEAD`. The `-u` gives the branch its own upstream; a branch cut from `feat/cabin-cost-consistency` may still track `origin/main`.
- [ ] **Step 3: Open the PR:** `gh pr create --base main --head "$(git branch --show-current)" --title "Cabin costs and one rope speed" --body-file <file>`. The body covers both parts, links the spec, names the changed outputs (the column `fleet`, the regenerated fingerprint) and the new tests, and ends with the Claude Code line.
- [ ] **Step 4: Switch Auto-fix on** with `mcp__ccd_pr__set_monitor` (`auto_fix` and `address_comments` true), binding the PR first if `get_status` does not report it.

### Task 5: Final review of the whole branch and fixes

- [ ] **Step 1: Review `git diff origin/main...HEAD` against the spec and this plan.** Check:
  - the signs and rates of the cabin term;
  - the five parameters in all eight blocks;
  - the unsourced sets;
  - the tolerance, the length rule and the chain walk of the validator rule;
  - the warning path;
  - the docs, with one owner per fact;
  - that the fingerprint diff touches only lines that carry costs.
- [ ] **Step 2: Fix every finding in the branch, minor ones included.** Run the affected test classes, commit `fix: ...` and push.
- [ ] **Step 3: Answer every comment of the CI Claude review** with `Fixed in <sha>:` or `Rejected:` and the reason.
- [ ] **Step 4: Hand over.** Give the owner the merge command (`gh pr merge <number> --merge --delete-branch`), and propose the submodule bump in `matsim-siouxfalls-cablecar` as a step of its own.
