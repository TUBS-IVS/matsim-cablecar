# German cost tables for the EU cost defaults (C13)

Research note, 2026-10-30. Task 19 of the cable car v2 plan.
It replaces the "numbers not read" gaps of `2026-10-29-v2-costs-energy.md` (rows 2, 4, 8, 9) and of spec Appendix A.
No repository code was changed.

## 1. What was read

I downloaded the PDFs (owner's permission of 2026-10-29) into a scratchpad folder outside the repository and extracted the text with `pdftotext` (poppler, already installed). Nothing from the PDFs was executed.

| Id | Document | Size | Read how |
|---|---|---|---|
| A2 | Standardisierte Bewertung 2016+, Anhang 1 "Datenvorgaben, Kosten- und Wertansätze", Stand 12.07.2022 | 35 pages | whole text; tables B-12 to B-20 read twice (layout and raw mode) |
| A3 | Standardisierte Bewertung 2016+, Verfahrensanleitung | 265 pages | searched; the Seilbahn, price base, interest and cost-formula passages read in full |
| L | BMV, Leitfaden "Urbane Seilbahnen im öffentlichen Nahverkehr" (Drees & Sommer, VWI; 122 pages) | 6.7 MB | whole text; chapter 7 (pp. 111-113) read in full |
| B3 | Bonn, info poster "Nutzen-Kosten-Untersuchung, Die Rechnung" | 1 page | whole text |
| A8a | Wuppertal, Anlage 03 "Standardisierte Bewertung, Nutzen-Kosten-Untersuchung", March 2017 | 35 pages | whole text |
| A8b | Wuppertal, AE5 "Erwartbare Investitions- und Betriebskosten I" (Schweiger, 16.09.2016) | 7 slides | whole text |
| A8c | Wuppertal, OPB Stellungnahme (review of the NKU) | 15 pages | searched |

Page numbers below are **PDF page / printed page** where the document prints one. A2 prints page = PDF page - 3; A3 prints page = PDF page - 23; L and A8 differ as stated.
The Leitfaden URL is `https://www.bmv.de/SharedDocs/DE/Publikationen/G/leitfaden-urbane-seilbahnen-im-oeffentlichen-nahverkehr.pdf?__blob=publicationFile` (found on the BMV publication page).

**Not read or only partly read**
- A3: only the passages on Seilbahnen, price base, interest, staffing, energy and the cost forms. The other ~250 pages were not read.
- Formula 52 (Umlaufbahn energy): the fraction layout is garbled in the text extraction and I could not render the page (no image tool). The form in section 3.4 is my reading and is checked only by plausibility. Check it against the printed page 121 before it is coded.
- Leitfaden: it holds **no cost table** for ropeways (no capex per km, no operating cost). Its case studies give technical data only (the "1.04 million" of the Bozen table is passengers per year, not euros). Its value is in the method statements of section 3.6.
- Bonn poster: the row labels and numbers are separated in the extraction. I matched them by their order and by the sums (3,540 = 6,910 - 2,900 - 470; NKV 3,540 / 2,250 = 1.6). The matching of the first benefit rows is not needed here.
- A8c (OPB): only the passages on energy and maintenance.

## 2. Answers to the open questions

| Question | Answer | Source |
|---|---|---|
| Is the 1.7 % a real rate? | **Yes.** "Der reale Kalkulationszinssatz beträgt 1,7 %." The glossary defines Realzins as the rate after deducting expected inflation. The same 1.7 % is called "gesamtwirtschaftliche Diskontrate" for the annuity of vehicles and infrastructure. Table B-19 headers say "(1,7 % Zins)" and the annuity factors reproduce 1.7 % exactly (25 years: 0.0494; 12 years: 0.0928; 30 years: 0.0428). | A3 pdf p101 / printed 78; A3 pdf p17 (glossary); A3 pdf p153 and p160; A2 pdf p17-18 (B-19), p19 (B-20) |
| What is the price base? | **2016.** "Der Preisstand des Standardisierten Bewertungsverfahrens ist das Jahr 2016. Alle Kosten- und Wertansätze beziehen sich auf die Kaufkraft dieses Jahres." Vehicle and infrastructure costs of a project must be converted to 2016 with the price indices of Table B-19 col. 6. Anhang 1 is dated 12.07.2022 but keeps the 2016 price base. | A3 pdf p16 (glossary "Preisstand"); A3 pdf p126 (Formblatt 7-x); A2 title page |
| Are the Wuppertal numbers on the same base? | **No.** The Wuppertal NKU of March 2017 follows the older version and a base year of **2006** ("Preisstand 2006"); its investment (2016 prices) was deflated to 2006. Its 1.2 % maintenance and its wage rates (28 and 22 EUR/h) are therefore not comparable with the 2016+ tables. | A8a pdf p21 and p23 (Kap. 2.5.3) |
| Does Bonn's 66 M EUR include the 30 % surcharge? | **Yes.** "ca. 66 Mio. EUR (netto, inklusive Planungskosten, Preisstand 2019). Zusätzlich ist ein Puffer für eine Kostenerhöhung von 30 % bereits eingerechnet." So 66 M includes planning and the 30 % buffer; the "86 M after a 30 % surcharge" of the earlier note double-counts the buffer. | B3 (1 page) |

## 3. Values

### 3.1 Cable car, Anhang 1 Table B-13 (A2 pdf p15 / printed 12)

"Einheitssätze für Unterhaltungskosten, Energieverbrauch und Lebenszyklusemissionen bei der Herstellung für Seilbahnen".

| Vehicle type | Specific maintenance (time-dependent) | Max daily km | Energy unit | Energy factor *a* | GHG, vehicle production |
|---|---|---|---|---|---|
| Einseilumlaufbahn (MDG) | **35.0 ‰** | 9999 | kWh | **0.21582** | 94 kg/(t empty mass · year) |
| 2S- / 3S-Bahn (BDG, TDG) | **35.0 ‰** | 9999 | kWh | **0.082404** | 94 |
| Pendelbahn | **35.0 ‰** | 9999 | kWh | **0.82404** | 94 |

- **What the 35 ‰ applies to.** The Verfahrensanleitung form for cable car vehicle types defines "spezifische Unterhaltungskosten zeitabhängig [EUR/(vehicle · year)] = B-13 col. 3 x purchase cost of the cabin type" (A3 pdf p129-130, Formblatt 7-3, field 12). So **35 ‰ = 3.5 % of the cabin purchase price per year**. It is not a percentage of the whole investment. Cabins count as vehicles, not as infrastructure.
- There is no mileage-dependent maintenance rate for cable cars (the column does not exist).

### 3.2 Cable car, Table B-14 (A2 pdf p15 / printed 12) and Table B-15

Table B-14, "Richtwerte für Seilbahnen":

| Item | Value |
|---|---|
| Cabin mass, Einseilumlaufbahn | 500 kg per cabin |
| Cabin mass, 3S-Bahn | 3,500 kg per cabin |
| Moving rope, Förderseil | 10 kg/m |
| Moving rope, Zugseil | 8 kg/m |

Table B-15, "Verkehrssystemspezifische Kosten und Wertansätze ÖPNV-Betrieb" (same page; the rows were read in raw mode, so the row order is certain):

| System | Lifetime (vehicles) | Annuity factor (1.7 %) | Staff cost (EUR/h, price base 2016) |
|---|---|---|---|
| SPNV | 30 years | 0.0428 | 46 |
| ÖSPV-Schiene | 30 | 0.0428 | 46 |
| ÖSPV-Bus | 12 | 0.0928 | 39 |
| **Seilbahn** | **25** | **0.0494** | **39** |

### 3.3 Cable car infrastructure, Table B-19 (A2 pdf p17-18 / printed 14-15)

"Nutzungsdauer, Unterhaltungskostensätze und Annuitätsfaktoren für die ortsfeste Infrastruktur". Maintenance is per mille of the investment per year. Price index column: the cable car rows use "Elektrische Ausrüstungen" (drive, ropes) or "Brücken im Straßenbau" (supports).

| Item | Part | Lifetime | Annuity factor (1.7 %) | Maintenance (‰ of investment per year) |
|---|---|---|---|---|
| 181 | Seilbahn: Antrieb und technische Ausrüstung | **25 years** | 0.0494 | **9.0** |
| 182 | Seilbahn: Stützen | **30** | 0.0428 | **14.0** |
| 183 | Seilbahn: Tragseil | **30** | 0.0428 | **15.0** |
| 184 | Seilbahn: Zug-/Förderseil | **10** | 0.1096 | **9.0** |
| 81 | Betriebs-, Verkehrs- und Sozialgebäude (above ground), the station buildings | 60 | 0.0267 | 9.0 |
| 90 | Haltestellenausstattung und Zubehör | 20 | 0.0594 | 18.0 |
| 120 | Fernmelde-, Leitsysteme, Telekom | 12 | 0.0928 | 18.0 |
| 150 | Technische Gebäudeausstattung (lifts, escalators, ventilation) | 15 | 0.0761 | 31.0 |
| 100 | Bahnsteige und Rampen | 50 | 0.0298 | 7.0 |
| 400 | Planungsleistungen | infinite | 0.0170 | 0.0 |
| 10 / 20 | Grunderwerb / einmalige Aufwendungen | infinite | 0.0170 | 0.0 |

- There is no row for ropeway foundations. Wuppertal took 50 years, "corresponding to" the row "Stütz- und Futtermauern aus Beton" of the older Verfahrensanleitung (A8a pdf p23-24 / printed 17).
- Table B-20 (pdf p19 / printed 16): construction-time interest factor for 1.7 %: 1 year 1.0000, 2 years 1.0085, 3 years 1.0171, 5 years 1.0346, 10 years 1.0801.
- The cable car lifetimes of Wuppertal ("experience values") are replaced by these values in the 2016+ tables.

### 3.4 Cable car energy (A3 pdf p144-145 / printed 121-122)

- The Verfahrensanleitung gives a physical formula calibrated on real or planning data (L pdf p113 says the same, "anhand von Real- bzw. Planungsdaten geeicht").
- Energy factor *a* from B-13 col. 6 (table 3.1).
- Inputs: line length L (m), rope speed v (m/s), headway tFz (min), cabin mass QK (kg), cabin capacity P (seats and standing places), mass per metre of moving rope qS (kg/m), operating hours TB (h/year). **16 kg per place** is used as passenger mass (full load).
- **Formula 52, Umlaufbahn**, result in 1,000 kWh per year. My reading of the garbled fraction:

  `E = a * [ L / (v * tFz * 60) * (QK + 16 * P) + L * qS ] * v * TB * 1e-5`

  with L / (v · tFz · 60) the number of cabins on the line. The extraction prints L above the bracket, which cannot be dimensionally right, so the reading above is my reconstruction. Check it on the printed page.
- **Formula 53, Pendelbahn**: `E = [ a * (QK + 16*P + qS*L) * L + (QK + 16*P + qS*L) * v^2 ] * AF * 2.778e-10` (1,000 kWh/year, AF = round trips per year). Read from the text as printed; not used by the contrib.
- **Plausibility check** (my arithmetic, D, not a source value):
  - Bonn, with a = 0.21582, L = 3,800 m, v = 6 m/s, 95 cabins (headway about 13 s), QK = 500, P = 10 (assumed), qS = 10, TB = 17 h x 365: about 5.6 GWh a year. Bonn's planning figure is 4.5 GWh.
  - Wuppertal, with a = 0.082404, L = 2,750 m, v = 7.5 m/s, 44 cabins, QK = 3,500, P = 32, qS = 8, TB = 16 h x 365: about 4.0 GWh a year. The NKU used **2.2 GWh** (Koblenz consumption scaled; A8a pdf p17 / printed 11). The review asks the same question, quoting 3.5 to 5.8 GWh from a continuous 600-1000 kW (A8c pdf p15).
  - So the standard formula is a full-load figure and lies 25 % (Bonn) to 80 % (Wuppertal) above the planning values. The spec's calibration factors (Bonn 725 kW, Wuppertal 377 kW) remain the better anchor; the formula is a cross-check.
- **Energy prices, Table B-18** (A2 pdf p16 / printed 13; net of VAT, price base 2016):

| Energy | Unit | Price (EUR) | CO2 (g per unit) |
|---|---|---|---|
| Strom konventionell | kWh | **0.12** | 414 |
| Strom regenerativ | kWh | 0.14 | 21 |
| Diesel | l | **0.75** | 2,774 |
| Wasserstoff | kg H2 | 5.00 | 938 |

### 3.5 Staffing (A3 pdf p145 / printed 122; L pdf p112)

- "Hierbei ist von einer Person je Station auszugehen." The staff cost rate (39 EUR/h) also covers the control room and the workshop.
- For automated systems without local staff, "abweichende Ansätze sind abzustimmen" (L p113).
- Wuppertal NKU (A8a pdf p16 / printed 10): 17 staffed hours per day for 16 operating hours; three station attendants plus one machinist (18,620 and 6,210 h a year); the standard hourly rates were cut by 15 % because preparation is counted explicitly. Result 500 kEUR a year (2006 prices).

### 3.6 Method statements in the Leitfaden (L pdf p111-113)

- Planning and permitting: **10 % of the investment sum**, flat (Wuppertal used 10 % in the 2006 base and 20 % in the 2016 estimate).
- Cabins are vehicles: capital service and maintenance count as operating cost; **lifetime 25 years**.
- Infrastructure is split into parts, each with lifetime and maintenance rate from the tables; the specific ropeway parts are drive, supports, track rope, haul/hauling rope.
- Other operating cost (staff, energy) enters the evaluation as a "negative benefit".
- Minimum project size for GVFG funding: 30 M EUR, up to 75 % of eligible cost.

### 3.7 Buses, Table B-12 (A2 pdf p12-13 / printed 9-10)

"Einheitssätze ... für Busse". Maintenance time-dependent in EUR per vehicle and year, mileage-dependent in EUR per vehicle-km; energy per vehicle-km. Price base 2016. The first group is "in the city", the second "im Regionalverkehr".

| Vehicle | Time-dependent maint. (EUR/veh·a) | Mileage maint. (EUR/veh-km) | Energy per km, city | Energy per km, regional | GHG, production (kg CO2/a) |
|---|---|---|---|---|---|
| Midibus, diesel | 6,600 | 0.31 | 0.24 l | 0.18 l | 3,600 |
| **Standardbus, diesel** | **8,400** | **0.39** | **0.32 l** | 0.24 l | 4,700 |
| Großraumbus, diesel | 9,300 | 0.43 | 0.40 l | 0.30 l | 5,300 |
| **Gelenkbus, diesel** | **9,600** | **0.45** | **0.44 l** | 0.33 l | 6,800 |
| Doppelgelenkbus, diesel | 10,800 | 0.50 | 0.56 l | 0.42 l | 9,200 |
| Buszug, diesel | 13,400 | 0.62 | 0.56 l | 0.42 l | 8,400 |
| Midibus, battery | 8,800 | 0.28 | 1.47 kWh | 1.10 kWh | 7,800 |
| **Standardbus, battery** | **11,200** | **0.35** | **1.96 kWh** | 1.47 kWh | 10,500 |
| Großraumbus, battery | 12,400 | 0.39 | 2.45 kWh | 1.84 kWh | 11,100 |
| Gelenkbus, battery | 12,800 | 0.40 | 2.70 kWh | 2.02 kWh | 14,300 |
| Doppelgelenkbus, battery | 14,400 | 0.45 | 3.43 kWh | 2.57 kWh | 15,900 |
| Buszug, battery | 17,900 | 0.56 | 3.43 kWh | 2.57 kWh | 14,000 |

- The diesel rows are as in the earlier note (now confirmed by the PDF itself). The battery rows were garbled in the layout extraction (names in one block, values in another); I assigned them in order, and the Standardbus values 11,200 / 0.35 / 1.96 match the earlier search extraction, which gives confidence. Battery buses have a maximum daily distance of 200 km (diesel: 9999 = no limit).
- Hydrogen buses are in the same table (pdf p14); not needed.
- **No bus purchase prices** are in Anhang 1. They come from the project (Formblatt 7-x, at price base 2016); Wuppertal used 285 kEUR per articulated and 185 kEUR per solo bus (A8a pdf p16 / printed 10, Table 3, stand 2015 and 2012).
- **Bus lifetime 12 years**, annuity factor 0.0928 at 1.7 % (table 3.2). This matches the spec's AF(i, 12).
- Standardbus: 8,400 EUR/a + 0.39 EUR/km = 0.53 EUR/km at 60,000 km a year (as in the earlier note), price base 2016.

### 3.8 Project evidence for the capital service and maintenance

| Item | Value | Derived | Source |
|---|---|---|---|
| Bonn, investment | 66 M EUR net, incl. planning and a 30 % buffer, price base 2019 | – | B3 |
| Bonn, capital service of the fixed infrastructure | 2,250 kEUR a year | 3.4 % of 66 M (D) | B3, "Kosten" row |
| Bonn, maintenance of the fixed infrastructure | 470 kEUR a year, "incl. a 30 % cost buffer" | 0.71 % of 66 M (D) | B3 |
| Bonn, balance of operating cost (power, staff, cabins; minus bus savings) | 2,900 kEUR a year | not comparable with the planning figure of 3.9 M EUR (that is gross operating cost) | B3 |
| Bonn, NKV | 1.6 | 3,540 / 2,250 = 1.57 | B3 |
| Wuppertal, investment | 82.7 M EUR (2016): 52.2 M technical equipment, 10 % / 50 % / 30 % risk on parts, 20 % planning, 150 kEUR acceptance | – | A8a pdf p13-14 / printed 7-8, Table 1 |
| Wuppertal, capital service | 2,680 kEUR a year on 60.7 M EUR (2006 prices), 2-year construction | 4.4 % (D) | A8a pdf p23 |
| Wuppertal, maintenance of the ropeway technology | 480 kEUR a year (200 + 60 + 200 + 20: servicing, cabin refurbishing, spare parts, inspections), including the technician, on 41.1 M EUR = **1.2 %** | – | A8a pdf p23-24 / printed 17, Table 8 |
| Wuppertal, maintenance of the whole infrastructure | 680 kEUR a year (2006 prices) | – | A8a pdf p23-24 |
| Wuppertal, staff | 500 kEUR a year (2006 prices) | – | A8a pdf p25 |
| Wuppertal, energy | 2.2 GWh a year; 180 kEUR a year | 0.082 EUR/kWh (D; the 2006 price base) | A8a pdf p17 / printed 11, p25 |

## 4. Table for the EU defaults

Provisional defaults are those of spec section 12.2 and Appendix A. German values are EUR at price base **2016** and are **not yet converted** to USD 2025; the conversion belongs to the plan's cost-file task. Wages are never taken from Germany (spec 12.1); the 39 EUR/h is recorded for reference only.

| parameter | provisional default (spec Appendix A) | new value | source (doc, page, table) |
|---|---|---|---|
| Real interest rate | 1.7 % ("to be checked") | **1.7 %, confirmed as a real rate** (status can go from L to sourced) | A3 pdf p101 (text), p17 (glossary); A2 pdf p17-19 (B-19, B-20) |
| Price base of the German tables | "probably 2016" | **2016** | A3 pdf p16 (glossary); A2 title page (Stand 12.07.2022) |
| Cabin lifetime | 15 years (cabins and ropes together) | **25 years** (AF 0.0494) | A2 pdf p15 / printed 12, Table B-15; L pdf p112 |
| Drive and technical equipment (electromechanics) lifetime | 25 years | **25 years** (AF 0.0494) | A2 pdf p18 / printed 15, Table B-19 row 181 |
| Supports (structures) lifetime | 50 years | **30 years** (AF 0.0428) | A2 pdf p18, Table B-19 row 182 |
| Track rope lifetime | within 15 years | **30 years** (AF 0.0428) | A2 pdf p18, Table B-19 row 183 |
| Haul/hauling rope lifetime | within 15 years | **10 years** (AF 0.1096) | A2 pdf p18, Table B-19 row 184 |
| Station buildings lifetime | within "structures", 50 years | **60 years** (AF 0.0267) | A2 pdf p17 / printed 14, Table B-19 row 81 |
| Foundations lifetime | within "structures", 50 years | **no table row**; 50 years is Wuppertal's own choice | A8a pdf p23-24 / printed 17 |
| Maintenance, drive and technical equipment | 1.2 % of capex per year (all parts) | **0.9 %** of the investment of the part | A2 pdf p18, Table B-19 row 181 (9.0 ‰) |
| Maintenance, supports | 1.2 % | **1.4 %** | A2 pdf p18, row 182 (14.0 ‰) |
| Maintenance, track rope | 1.2 % | **1.5 %** | A2 pdf p18, row 183 (15.0 ‰) |
| Maintenance, haul rope | 1.2 % | **0.9 %** | A2 pdf p18, row 184 (9.0 ‰) |
| Maintenance, station buildings | 1.2 % | **0.9 %** | A2 pdf p17, row 81 (9.0 ‰) |
| Maintenance, cabins | not separate | **3.5 % of the cabin price per year** | A2 pdf p15, Table B-13 col. 3 (35.0 ‰); A3 pdf p129-130, Formblatt 7-3 field 12 |
| Maintenance, one rate for the whole ropeway technology | 1.2 % (Wuppertal NKU) | 1.2 % stays as a project-based all-in rate (Wuppertal, 2006 version); the 2016+ rates above give 0.9-1.5 % per part, cabins 3.5 % | A8a pdf p23-24 / printed 17, Table 8 |
| Insurance | 0.2 % of capex per year | **not in the German tables**; unchanged | – |
| Cabin mass, MDG | 550 kg (unsourced) | **500 kg** (guide value) | A2 pdf p15, Table B-14 |
| Cabin mass, TDG | 3,300 kg (Koblenz 3.5 t) | **3,500 kg** (guide value for 3S) | A2 pdf p15, Table B-14 |
| Rope mass, MDG | 9.5 kg/m (unsourced) | **10 kg/m** (Förderseil, moving rope) | A2 pdf p15, Table B-14 |
| Rope mass, TDG | 9 kg/m (unsourced) | **8 kg/m** (Zugseil, moving rope) | A2 pdf p15, Table B-14 |
| Station auxiliaries | 15 / 20 kW per station | **no value in the tables** (the formula has no separate term) | A3 pdf p144 |
| Energy factor *a*, MDG | none | **0.21582** (Einseilumlaufbahn) | A2 pdf p15, Table B-13 col. 6 |
| Energy factor *a*, BDG / TDG | none | **0.082404** (2S/3S) | A2 pdf p15, Table B-13 col. 6 |
| Passenger mass | 80 kg per person | **16 kg per place, full load** (standard method; not a mean passenger mass) | A3 pdf p144, Formula 52 |
| Energy formula, standard method | not in the spec | Formula 52 (see 3.4); gives 5.6 GWh (Bonn) and 4.0 GWh (Wuppertal) a year, against planning figures 4.5 and 2.2; a cross-check only | A3 pdf p144-145 / printed 121-122; D |
| Electricity price | 0.12 USD/kWh (unsourced) | **0.12 EUR/kWh** (conventional power, net, 2016); 0.14 for renewable | A2 pdf p16 / printed 13, Table B-18 |
| Staff per station | 1.3 persons | **1 person per station**, the rate covers control room and workshop; Wuppertal 1 machinist + 3 attendants over 17 h for 3 stations, plus a relief person | A3 pdf p145 / printed 122; L pdf p112; A8a pdf p16 / printed 10 |
| Staff cost | 33.3 USD/h (NTD) | 39 EUR/h (2016) for Seilbahn and bus; 46 EUR/h for rail. For reference only; US wages come from the NTD | A2 pdf p15, Table B-15 col. 4 |
| Overhead | 10 % of staff + maintenance + insurance + energy | **no overhead surcharge**; the staff rate already carries management cost | A3 pdf p145; L pdf p112-113 |
| Planning surcharge on capex | not stated | **10 % of the investment sum** (Leitfaden); Wuppertal 20 % (2016 estimate) | L pdf p112; A8a pdf p13-14 |
| Capex per km (MDG) | 20 M USD (10-45) | **no German standard value**; Bonn 66 M EUR incl. 30 % buffer and planning (2019) over 3.8 km = 17.4 M EUR/km | B3 |
| Capital service of the whole infrastructure | blended factor about 0.042 per year | **Bonn 3.4 %**, Wuppertal 4.4 % of the investment. Spec split with the German lifetimes: 0.0417 (60 % structures at 50 years, 25 % electromechanics at 25 years, 15 % cabins and ropes at 15 years, at 1.7 %); the German rows would give a higher factor for ropes (10 years: 0.1096) | D from A2 B-19; B3; A8a pdf p23 |
| Bus, Standardbus diesel, maintenance | 8,400 EUR/a + 0.39 EUR/km | **8,400 + 0.39** confirmed | A2 pdf p12 / printed 9, Table B-12 |
| Bus, Standardbus diesel, energy | 0.32 l/km | **0.32 l/km** confirmed (regional 0.24) | A2 pdf p12, Table B-12 |
| Bus, Gelenkbus diesel | 9,600 + 0.45; 0.44 l/km | **confirmed** (regional 0.33) | A2 pdf p12, Table B-12 |
| Bus, Buszug diesel | 13,400 + 0.62; 0.42 l/km | 13,400 + 0.62; **0.56 l/km** in the city, 0.42 regional (the earlier value was the regional one) | A2 pdf p12, Table B-12 |
| Bus, Standardbus battery | 11,200 + 0.35; 1.96 kWh/km | **confirmed** (regional 1.47 kWh/km); max 200 km a day | A2 pdf p13 / printed 10, Table B-12 |
| Bus lifetime / annuity | 12 years, AF(i, 12) | **12 years, 0.0928** at 1.7 % | A2 pdf p15, Table B-15 |
| Bus purchase price | US 414,391 USD (2022); Germany 12 m diesel 310,000 EUR | **no standard price in Anhang 1**; Wuppertal 285 kEUR (articulated, 2015) and 185 kEUR (solo, 2012) | A8a pdf p16 / printed 10, Table 3 |
| Diesel price | EIA 0.957 USD/l (US) | **0.75 EUR/l** net (2016), for the German presets only | A2 pdf p16, Table B-18 |

## 5. Consequences for the spec and the plan

1. **Interest 1.7 % may be marked "sourced and real"**, with price base 2016. The remaining question is only the conversion of 2016 euros to USD 2025 (exchange rate of 2016, US CPI-U to 2025).
2. **Lifetimes of the capital split.** The spec's three classes (structures 50 y, electromechanics 25 y, cabins and ropes 15 y) differ from the German rows: supports and ropes 30 y, haul rope 10 y, cabins 25 y, drive 25 y. The EU price level should follow the German rows; the 60/25/15 split of the capital share is still unsourced and needs a mapping to the German parts (the standard method needs a split of the investment by part, which no document gives for a typical line; Wuppertal Table 1 is the only breakdown, in kEUR 2016: stations 14,300, route 10,375, vehicles 9,460, electrical equipment 2,000, garage 1,000, assembly 5,000, foundations 3,987, buildings 6,100).
3. **Maintenance.** The spec's flat 1.2 % is close to the German parts (0.9-1.5 %), but the cabins carry 3.5 % of their own price. A flat 1.2 % of total capex for all parts is acceptable as a default; per-part rates are available if the owner wants them.
4. **Insurance and overhead stay unsourced**; no German table has them (the German staff rate includes management).
5. **Energy.** The standard formula and the spec's Szlosarek model are different methods; the standard formula is a full-load figure. Use it as an optional cross-check (`kwPerKm`-style alternative), not as the anchor.
6. **Bonn check (Appendix A).** The Bonn NKU gives a 0.71 % maintenance rate and a 3.4 % capital rate on its 66 M EUR including the 30 % buffer; the spec's check against 3.9 M EUR a year uses the SWB operating-cost figure, not the NKU balance of 2.9 M EUR, so the two must not be mixed.
7. **Earlier note, row 54** ("EUR 86 M after a 30 % surcharge"): the poster says the 30 % is inside the 66 M. Correct it when the register is carried into `docs/costs.md`.
8. **Buses, German presets.** The rows needed for "diesel and battery 12 m" are confirmed: Standardbus (12 m) 8,400 EUR/a + 0.39 EUR/km, 0.32 l/km (diesel), 11,200 + 0.35, 1.96 kWh/km (battery); Gelenkbus is the 18 m type. The purchase price is not in the tables.
