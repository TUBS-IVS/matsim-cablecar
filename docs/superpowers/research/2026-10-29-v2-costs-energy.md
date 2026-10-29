# Cable car vs. bus: unit costs and energy figures for a configurable operating-cost and energy model

Research notes v2, written 2026-10-29 for the owner of `matsim-cablecar` (Institut für Verkehr und Stadtbauwesen, TU Braunschweig).
No repository was edited. All currency conversions to USD 2025 are my own arithmetic (method in 1.7).

Order of this file, as requested: **1. Tables** (with source register at the end), **2. Recommended structure and defaults**, **3. Open doubts**.

---

# 1. Tables

## 1.0 Legend, access limits, process notes

**Confidence codes** (last column of every table)

| Code | Meaning |
|---|---|
| H | Read directly from the primary data source or primary publication (HTML or open API). |
| M | Read directly from a secondary source (press release, city or operator page, trade press, Wikipedia), or a primary PDF value that came only through the search tool's text extraction but is consistent with a second source. |
| L | Single secondary source, advocacy or opponent source, a PDF value seen only through search-tool extraction without a second source, or my own derivation from assumptions. |
| D | Derived by me from sourced numbers (arithmetic shown). Not a source value. |
| U | Unsourced modelling judgement. Only used in section 2, always flagged there. |

**Access limits that affect confidence (important)**

1. The web fetch tool returned raw PDF bytes for every PDF I tried (BMV, DBU, WKO, Wuppertal, even arXiv). **No PDF could be read page by page.** Where a number from a PDF appears below, it came from the web-search tool's text extraction ("S" in the source register). Such values are marked L or M and carry the PDF table number only when the extraction showed it. This hits the German core sources hardest: the Standardisierte Bewertung Anhang 1, the BMDV Leitfaden, the DBU report, the fops reports, the Wuppertal and Bonn NKU documents.
2. HTML pages and open APIs were read directly: NTD datasets on data.transportation.gov (Socrata API), FRED CSV series, Springer (Szlosarek 2019), MDPI (Flesser and Friedrich 2022), cdnsciencepub (Doha), BMV, SWB Bonn, Wikipedia, trade press. Several pages returned 403 to the fetch tool; I read some of them in the Browser pane (IDFM, SI Magazin, Springer, cdnsciencepub, MDPI).
3. Not bypassed: Cloudflare challenge on enotrans.org (Eno bus price explorer) and a CAPTCHA on ScienceDirect ("By air or land?", Research in Transportation Economics 103, 2024). ASCE Library (Alshalalfah et al. 2012) shows the abstract only. The auto-mode classifier blocked one attempt to read a PDF through a third-party text proxy; I did not retry.
4. **Process note on "no downloads":** (a) the fetch tool saved some fetched PDF/CSV bytes into the harness folder `...\.claude\projects\...\tool-results\` by itself. I tried once to read one of these PDFs (BMV Anhang 1) with the Read tool; it failed because no PDF renderer is installed, and I did not try any other way (no text-extraction tools on PDFs, no installs). Long page texts from the Browser pane were also stored there by the harness; I searched those text files with a small Python script kept in the scratchpad folder. (b) One attempt to open the BMV PDF in the Browser pane produced a "save file" dialog for the user instead of showing the PDF; I did not save anything and did not retry. If a dialog is still open in the app, it can be cancelled.
5. The Browser pane session appears to run on the TU Braunschweig network (Springer showed "Access provided by Technische Universität Braunschweig"). I only read HTML article text, no PDF downloads.

## 1.1 Standardisierte Bewertung (Version 2016+): method, ropeway coverage, parameters

| # | Item | Value | Unit | Currency / year | Source and location | Conf. | Note |
|---|---|---|---|---|---|---|---|
| 1 | Current version and documents | Version 2016+, in force since 01.07.2022. Verfahrensanleitung dated 21.03.2023. Anhang 1 "Datenvorgaben, Kosten- und Wertansätze" dated 12.07.2022. | – | – | [A1] BMV page, document list | H | The BMV page itself contains no sentence on Seilbahnen. |
| 2 | Are ropeways covered explicitly? | **Yes.** The 2016+ update covers all GVFG-eligible measures, named: electrification, interchange facilities, Seilbahnen. | – | – | [A4] omnibusrevue 04.07.2022; [A2] table of contents as seen by the search tool: **Table B-13** "Einheitssätze für Unterhaltungskosten, Energieverbrauch und Lebenszyklusemissionen bei der Herstellung für Seilbahnen" (listed on p. 12) and **Table B-19** "Nutzungsdauern, Unterhaltungskostensätze, Annuitätsfaktoren der ortsfesten Infrastruktur" (Seilbahn included) | M | **The numeric values of B-13 and B-19 could not be read.** I do not state them. Funicular, H-Bahn and maglev are different: the Verfahrensanleitung says they can in principle be assessed but rules and rates must be agreed with the funders [A3]. |
| 3 | Method | Annuity method. Each plant component gets a lifetime and a residual value; its investment becomes an annual capital service (Kapitaldienst) at the calculation interest rate, depending on construction time. Maintenance is a percentage of investment (infrastructure) or a unit rate (vehicles). | – | – | [A3] Verfahrensanleitung (search extraction); [A6] Bremen report on the method | M | Formula in section 2. |
| 4 | Calculation interest rate | **1.7** | % per year | – | [A2] Anhang 1 tables labelled "1,7 %" (Annuitäts- and Aufzinsungsfaktoren), search extraction | L | Whether it is a real rate is not confirmed in what I could read; the rate was not verified from the running text of the Verfahrensanleitung. |
| 5 | Annuity factors at 1.7 % | n=10: 0.1096; 12: 0.0928; 15: 0.0761; 17: 0.0682; 20: 0.0594; 25: 0.0494; 30: 0.0428; 40: 0.0347; 50: 0.0298 | 1/year | – | own calculation, AF = i / (1 − (1+i)^−n) | D | Same at 3 %: 12 a: 0.1005, 25 a: 0.0574, 50 a: 0.0389. |
| 6 | Price base of all cost and benefit rates | **2016** (Preisstand 2016) | – | EUR 2016 | [A5] Kiel report converts 317.6 M€ (Preisstand 2024) back to 213.7 M€ (Preisstand 2016) with Destatis indices; [A7] expert opinion states all rates refer to Preisstand 2016 | M | Implied price ratio 2016→2024: 1.486 (D). US CPI-U ratio over the same years: 1.307 (D). |
| 7 | Vehicle lifetimes | Bus 12 years, rail vehicles 30 years | years | – | [A6] Bremen report (search extraction); BBSR document (search extraction) | M | No ropeway lifetimes obtained. |
| 8 | Ropeway practice in the Wuppertal NKU (2017, "in Anlehnung an" the Verfahrensanleitung) | Seilbahntechnik maintenance 1.2 % of investment per year; concrete column foundations 50 years; the Verfahrensanleitung of that time had lifetimes only for conventional systems, so experience values were used for the ropeway | %/yr; years | – | [A8] Wuppertal Anlage 03 and Obermeyer review (search extraction) | L | Older than 2016+. Useful as a practice example, not as the current rate. |
| 9 | Bus maintenance and energy rates in Anhang 1 (ÖSPV-Bus) | Standardbus: 8,400 €/vehicle·year time-dependent plus 0.39 €/vehicle-km, energy 0.32 l diesel/vehicle-km. Gelenkbus: 9,600 plus 0.45, 0.44 l/km. Buszug regional: 13,400 plus 0.62, 0.42 l/km. Standardbus (Batterie): 11,200 plus 0.35, 1.96 kWh/vehicle-km. | €/veh·a; €/veh-km; l/km; kWh/km | EUR, price level not confirmed (probably 2016) | [A2] "Unterhaltungskosten" table of Anhang 1 (table number not seen), search extraction | L (diesel rows: two extractions agree; battery row: one extraction only) | Column headings are inferred from the row layout. Check in the PDF. |
| 10 | Older bus rates | 0.28 €/vehicle-km; 40 l diesel/100 km | – | EUR, version 2006 | [A6] Bremen report | L | Not comparable with 2016+. |

## 1.2 Cable car capital cost

### 1.2a Project data (all-in, as published). USD 2025 columns are my conversions (1.7).

| Project | Technology | Length km | Stations | Cabins | Capex as published | Price year | USD 2025 (M) | USD 2025 per km (M) | Source and location | Conf. | Note |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Bonn Venusberg–Ramersdorf** (planned, opening 2032) | monocable, 10 seats | 3.8 | 5 | 95 | **€155 M net** (estimate), 22 pylons; city share €17.6 M | 2026 (press release 24.03.2026) | 175.1 | 46.1 | [B1] SWB press release | M | Includes cabins; Rhine crossing; NKI 1.79. |
| Bonn, earlier NKU | monocable | 4.3 | n/a | n/a | €66 M net incl. planning (Preisstand 2019); €86 M after a 30 % surcharge | 2019 | 93.1 (for 66) | 21.6 | [B2] seilbahnbonn.de quoting the NKU; [B3] Bonn info poster (search extraction) | L | Shows cost growth: €66 M (2019) → €155 M (2026), a factor 2.35 nominal. Whether the 30 % is inside the 66 M is unclear on the page. |
| **Wuppertal** (not built) | tricable, 32 seats | 2.75 | 3 | 44 | €52.2 M technical equipment; with 10 % risk (5.2), 5.2 for facilities, 20 % planning and 0.15 acceptance the total is **≈ €82.7 M** at 2016 prices | 2016 | 122.8 | 44.6 | [A8] city and NKU documents (search extraction); [B6] opponents' site | L | The extraction does not show every component (the listed items add up to about €75 M; the rest is not visible). Press later: €88.9 M. Height difference about 165 m, 7.5 m/s, 3,500 persons/h/direction. |
| Wuppertal stations | tricable | – | drive 12.2 / intermediate 10.4 / return 7.2 | – | €29.8 M for three stations | 2016 | 44.2 | – | [A8] city presentation (search extraction) | L | Stations = 57 % of the technical equipment, 36 % of the total (D). |
| **Toulouse Téléo** | tricable | 2.7 | 3 | 15 | €92.97 M | about 2022 | 107.8 | 39.9 | [B8] transbus.org | M | |
| **Câble C1 Créteil** | monocable, 10 seats (CWA Omega V) | 4.5 | 5 | 105 | **€138 M** incl. cabins and interchange hubs (€125 M excl. VAT in the 2020 decision) | 2025 | 155.9 | 34.7 | [B9] IDFM FAQ (updated 17.12.2025); [B10] fr.wikipedia | M | Includes stations, forecourts, bus stops. |
| Ajaccio Angelo | monocable, 12 seats | about 3.0 | 4 | 34 | €38 M (2026 inauguration report); €30 M (2017 estimate, excluding ancillary works) | 2025/26 | 42.9 | 14.3 | [B11] (search extraction); [B8] lists "about 27 M€ HT" | L | Sources disagree. |
| Berlin IGA (Leitner) | monocable, 10 seats | 1.5 | 3 | 64 | ≈ €14 M (built by Leitner) | 2017 | 20.8 | 13.9 | [B12] taz, Leitner press (search extraction) | L | Park/event line, no urban hub. |
| Koblenz | tricable, 35 seats | 0.89 | 2 | 18 | ≈ €12 M | 2010 | 23.5 | 26.4 | [B7] de.wikipedia | M | |
| München Frankfurter Ring (study) | tricable recommended | n/a | n/a | n/a | €433 M gross excluding land | 2021/22 | 608.8 | – | [B13] zfk.de 17.02.2022 | M | Study judged cable car second to express bus (€19 M). |
| Heidenheim (stopped 2023) | n/a | n/a | n/a | n/a | €35 M | about 2022 | 40.6 | – | [B14] abgeordnetenwatch (search extraction) | L | NKV below 1; operating €2.6 M/yr. |
| Stuttgart Vaihingen pilot | n/a | – | – | – | no cost found | 2026 | – | – | [B15] city press release June 2026 | M | Route dropped for a negative benefit-cost factor. |
| Köln Rheinpendel | tricable, 26 seats, 1,500 persons/h | – | – | – | no cost found | – | – | – | [B16] city of Köln | M | Cost estimate exists in the Sept. 2023 committee paper; not accessible. |
| Hamburg, Düsseldorf, Frankfurt | – | – | – | – | **no study with cost figures found** | – | – | – | searches returned nothing usable | – | |
| London Emirates Air Line | monocable | 1.1 | 2 | 34 in service (36) | £60 M (of which £45 M construction) | 2012 | 133.4 | 121.3 | [B22] en.wikipedia | M | River crossing, 10 seats. |
| Mi Teleférico phase 1 (Red, Yellow, Green) | monocable, 10 seats | ≈ 10.0 | 11 | 443 | US$234 M | 2014 | 318.2 | 31.8 | [B19] Los Tiempos / Correo del Sur (search extraction) | L | Full network of 30.7 km: US$740 M to more than US$800 M (opinion piece and AFP, not verified). |
| Cablebús Línea 1 (Doppelmayr) | monocable, 10 seats | 9.2 | 6 | 377 | MXN 2,925.5 M | 2020/21 | 169.3 | 18.4 | [B20] El Universal, ADN40 (search extraction) | L | Line 2 (Leitner-Poma): MXN 3,189 M, 10.6 km, 7 stations, 305 cabins → USD 186.8 M, 17.6 M per km. |
| TransMiCable Bogotá | monocable | 3.34 | 4 | 163 | COP 164,000 M (2015 tender), 209,000 M (2017), 240,000 M (La Jornada) | 2015–18 | not converted (no FX retrieved) | – | [B21] Semana, La Jornada (search extraction) | L | Sources disagree. |
| Burnaby Mountain (proposal) | tricable, 33 seats | 2.7 | – | – | C$197 M (2018 study); C$114 M (2011 estimate) | 2018 | 194.9 | 72.2 | [B23] TransLink 2018 study (search extraction) | L | CAD. |
| Portland Aerial Tram | reversible tramway | 1.0 | 2 | 2 (78 seats) | US$57 M | about 2006 | 91.0 | 91 | [B22] en.wikipedia | M | Not a circulating system. |
| Težak et al. 2016 (cited in Doha paper) | monocable | – | 2 | 100 | US$11 M, 3,000 persons/h, 20 pylons, no intermediate stations | n/a | – | – | [B25] Section 4.5 | M | Equipment-only style estimate. |

### 1.2b Generic ranges per km

| Item | Value | Unit | Currency / year | Source and location | Conf. | Note |
|---|---|---|---|---|---|---|
| Urban cable cars, Germany | 10 to 20 | M€/km | EUR, 2022 study | [B17] PwC study via zfk.de 15.08.2022, firmenauto.de 18.08.2022, SI Magazin 24.08.2022 | M | "Comparable to a tramway". Equals roughly USD 12 to 23 M/km at 2025 prices (D). |
| Cable cars, economic analysis in a trade magazine | 3.5 to 19 | M€/km | EUR | SI Magazin "Was kostet eine Seilbahn? Eine ökonomische Analyse" (https://www.simagazin.com/en/?p=7332, search extraction; the page itself was not readable) | L | Tram 11 to 22, metro 45 to 133 M€/km in the same text. |
| Latin American cable cars | from 19 (Medellín, Mexico City) up to 32 (Guayaquil) | USD M/km | USD, price year not stated | [B18] World Bank blog 16.09.2021 (study "Teleféricos Urbanos como Sistemas de Transporte Público", 2020) | M | Blog summary of a World Bank study; the study itself was not read. |
| US gondola projects | 14 to 133 per project; 8 to 132 per mile (= 5 to 82 per km) | USD M | USD, about 2014 | [B24] FTA "Forgotten Modes" (search extraction) | L | |
| Capital cost split of a monocable line (Doha) | equipment (pylons, cabins, ropes, power supply, AC, carriage, telecom): QR 9.4 M/km; civil works: QR 2.8 M/km; drive terminal propulsion QR 4.4 M; return terminal propulsion QR 3.1 M; terminal civil works QR 2.8 M each; contingency 20 %; land excluded | QR (pegged 3.65 per USD) | price year not stated (vendor quotes, paper 2021) | [B25] Section 4.5 | M | = USD 2.58 M/km equipment, 0.77 M/km civil, 1.21 M drive, 0.85 M return, 0.77 M terminal (D). |
| Technology factor | tricable equipment = **2.1 ×** monocable equipment | factor | – | [B25] Section 4.5 | M | |
| Capacity by technology | monocable 2,000 to 3,000; bicable about 4,000; tricable above 5,000 persons/h/direction | persons/h/dir. | – | Qatar University conference paper [B25b] (search extraction); Bavarian ministry [B26b]: EUB 6 m/s up to 4,500; 2S 7 m/s up to 5,000; 3S 8 m/s up to 6,000 | M | Bavarian page read directly (H for its own table). |
| Price per **cabin** | **no reliable source found** | – | – | consumer FAQ sites give EUR 25,000 to 100,000, unreliable | – | All-in capex divided by installed cabins gives 0.3 to 2.8 M USD (2025) per cabin (Berlin and Cablebús at the low end, Wuppertal at the high end); that is not a cabin price. |
| Price per **bicable** line | **no urban data found** | – | – | – | – | |

### 1.2c Lifetimes of components

| Item | Value | Unit | Source and location | Conf. | Note |
|---|---|---|---|---|---|
| Rope of a gondola ("Kabinenbahn") | 17 | years | [B28] AfA-Tabelle "Seilschwebebahnen und Schlepplifte" of 17.10.1997, pos. 1.1 | M | Tax depreciation, not service life. Chairlift rope: 12 years (pos. 1.2). Only these two entries were visible. |
| Project life and replacement cycles (monocable) | project life 30 years; sheave assemblies and cabin carriages replaced twice (about every 10 years); cabins and rope replaced once; capital reserve fund at 2 % | years | [B25] Sections 4.6 and 5 | M | |
| Concrete column foundations | 50 | years | [A8] Wuppertal NKU (search extraction) | L | |
| Whole system, critic's reserve calculation | 25 | years | [B2] seilbahnbonn.de, opponents' claim | L | |
| Safety-relevant electronic components (Austria) | 20 | years | [B29] Austrian guideline R 8/25 (search extraction) | L | |
| Standardisierte Bewertung Table B-19 | not read | – | [A2] | – | |

## 1.3 Cable car operating costs

| Item | Value | Unit | Currency / year | Source and location | Conf. | Note |
|---|---|---|---|---|---|---|
| Bonn, operation + maintenance | **≈ 3.9** (total annual expenses 5.2 incl. 1.3 capital service of the city share) | M€/year | EUR, 2026 | [B1] SWB press release | M | 3.8 km, 5 stations, 95 cabins, up to 15,000 passengers/day. |
| Bonn, derived | 1.03 M€/km·year; 2.5 % of capex per year; €6.6 per cabin-hour (95 cabins × 17 h × 365); €0.33 per cabin-km at 19.8 km/h | – | EUR, 2026 | D from [B1], [B4] | D | 17 h/day from the Bonn city page; 19.8 km/h = 5.5 m/s average (my assumption). |
| Bonn, critics (before 2026) | electricity and personnel alone 5.2 | M€/year | EUR | [B2] "Behauptung" | L | Advocacy debate; do not use. |
| Wuppertal NKU 2017, total operating cost | **1.6** (1.0 excluding building and lift maintenance) | M€/year | EUR, 2017 | [A8] (search extraction); [B6] | L | City figure in the participation process: 1.8. |
| Wuppertal, fixed infrastructure maintenance | 0.68 | M€/year | EUR, 2017 | [A8] via press (WZ) | L | = 1.3 % of the €52.2 M technical equipment, 0.8 % of €82.7 M (D). |
| Wuppertal, opponents | 2.3 to 2.4 (studies 2012/13), over 3.6 (counter-calculation, other studies) | M€/year | EUR | [B6] | L | Advocacy source. Shows the uncertainty band: factor 1.5 to 2.3 above the NKU. |
| Wuppertal staffing | 1 to 2 persons per station per 8-hour shift (drive station: machinist + attendant; other stations: 1) | persons | – | [A8] city presentation (search extraction) | L | Opponents claim 7 per shift (Luxembourg study) and about 24 staff in two shifts [B6]. |
| Heidenheim | 2.6 | M€/year | EUR | [B14] | L | |
| Ajaccio | about 2.5 (critic: 25 M€ over 10 years); Poma operates the line for 10 years | M€/year | EUR | [B11] | L | |
| Berlin IGA | about €15 M secured in the state budget for the contract 2023 to 2033; press: "well above 2 M€ per year" | M€ | EUR | [B12] (search extraction) | L | Subsidy side only. |
| Burnaby Mountain | 3 to 3.5 (2011); 4.1 (direct route, 2020); operating hours 06:00 to 01:00 daily | M C$/year | CAD, 2011 / 2020 | [B23] (search extraction) | L | |
| Portland Aerial Tram | 0.915 originally estimated; 1.7 now expected; 2.1 (city estimate) | M US$/year | USD, mixed | [B22] en.wikipedia; [B24] | M/L | |
| London | operating contract (Mace) £5.5 M for the first three years | M£ | GBP, 2011 | [B22] | L | |
| Maintenance and service (Doha MDG) | QR 250 to 550 per hour of operation (Warren 2011); QR 400 used | QR/hour | QR, year unclear | [B25] Section 4.6 | M | = USD 68 to 151 per hour; USD 110 at QR 400 (D, nominal). |
| Personnel (Doha) | 2 persons at the stations; QR 20,000 per month each, all-in (≈ USD 5,500) | persons; QR/month | QR | [B25] Section 4.6 | M | |
| Insurance | CAD 200,000 per year (Burnaby study, Tupper 2009); QR 575,000 in Doha | CAD; QR | 2009 | [B25] Section 4.6 | M | = 0.18 % of the 2011 Burnaby capex of C$114 M (D). Doha = USD 158,000. |
| Capital reserve (Doha) | QR 526,000 per year at 2 % interest over 30 years | QR/year | QR | [B25] Section 4.6 | M | Replaces component renewals; not needed if component annuities are used. |
| Energy (Doha) | 350 kWh per operating hour at 2-minute headway, 10-seat air-conditioned cabins; tariff QR 0.32/kWh | kWh/h | QR | [B25] Section 4.6 | M | |
| Operating hours examples | Bonn 17 h × 365 d; Doha 14 h × 9 months; Mi Teleférico 17 h/day; Burnaby 19 h/day (06:00 to 01:00). **Wuppertal: no operating hours found; 16 h/day is my assumption** and is used only in the derived intensities. | h/day | – | [B4]; [B25]; [B19]; [B23] | M/L | |
| Derived intensity | Wuppertal: 0.58 M€/km·year; €6.2 per cabin-hour; €0.23 per cabin-km at 27 km/h (7.5 m/s) | – | EUR, 2017 | D from [A8], with 16 h/day assumed | D | Bonn and Wuppertal agree within 6 % per cabin-hour in nominal euros. |

**Not found (stated plainly):** annual operating cost of Koblenz, Cologne Rheinseilbahn, La Paz, Medellín, Cablebús, TransMiCable, Toulouse Téléo, Câble C1, Brest, Saint-Denis (Réunion); any German per-cabin-km maintenance rate; any published inspection or general-revision (Generalrevision) cost; BMDV Leitfaden cost tables (chapters 7.2.1, 7.2.2, 6.2.7 per the table of contents seen in search results) because the PDF was unreadable.

## 1.4 Cable car energy

### 1.4a Physics (steady-state model of a monocable ropeway)

Source for all rows in this table: [B27] Szlosarek, Yan, Kröger, Nußbaumer, "Energy efficiency of ropeways: a model-based analysis", Public Transport 11 (2019) 617–635, doi 10.1007/s12469-019-00212-1 (TU Bergakademie Freiberg; read in full in the Browser pane). Equation and table numbers are the paper's.

| Item | Value | Unit | Location | Conf. | Note |
|---|---|---|---|---|---|
| Electrical power | P = (F_c · v + P_s) · η as printed in Eq. (5). F_c circumferential force at the drive bullwheel, v rope speed, P_s station auxiliaries | W | Eq. (5) | H | The printed form multiplies by η. For a motoring drive the physically consistent form divides by η (η = 0.9 means 10 % loss). I use division. |
| Resistance of sheaves and bullwheels | F_R = μ · F_N (smeared rolling resistance of all sheaves at a tower) | N | Eq. (4) | H | μ lumps bearing friction, rope bending, elastomer insert deformation. |
| μ, DIN EN 12930 | 0.03 constant | – | Section 2 | H | Standard value; overestimates below 4 m/s, underestimates above. |
| μ, Engel (1986) | 0.024 to 0.03 | – | Section 2 | H | |
| μ, Richter (1989) | μ = μ_s + v · μ_v with μ_s = 0.03, μ_v = 0.001 to 0.0024 s/m | – | Eq. (6), Section 3 | H | |
| μ, regression to modern sheaves | **μ_s = 0.0096, μ_v = 0.0052 s/m** → μ(5 m/s) ≈ 0.0356 | – | Section 4 | H | Fitted to measurements of a Salzburg cabin ropeway and a chairlift. |
| Drive efficiency η | 0.90 (motor, inverter, gearbox) | – | Section 4 (from Zegg et al. 2010) | H | |
| Station auxiliaries P_s | 10 kW for the whole ski ropeway | kW | Section 4 | H | Chairlift stations. No value for urban stations with lighting, heating, air conditioning, lifts or escalators was found. |
| Power split, chairlift at 65 % load (Zegg 2010) | passengers lifted 40 %, rolling resistance 40 %, drive losses 11 %, station infrastructure 5 %, air resistance 4 % | % | Table 1 | H | |
| Power split, example at 67 % load | lifting 48 %, rolling resistance 40 %, drive loss about 10 %, stations small | % | Table 4 | H | |
| Passenger mass | 80 kg | kg | Section 5 | H | |
| Example, total power | 84 vehicles, 4 persons each, 5 m/s: **483 kW** | kW | Section 5 | H | Ski cabin ropeway. |
| Speed dependence at 1,167 persons/h | 5 m/s: 414 kW; 4 m/s: 349 kW; 3 m/s: 297 kW | kW | Section 5 | H | Lower speed saves 28 % at the same throughput. |
| Vehicle count dependence at 1,167 persons/h, 5 m/s | 84 vehicles: 414 kW; 63: 400 kW; 42: 387 kW | kW | Section 5 | H | |
| Daily energy of the example | 3,044 kWh for 9,055 persons in 7 h (435 kWh/h); with speed and vehicle count control 2,379 kWh (−21.8 %) | kWh | Section 6 | H | |
| Regenerative braking | **not modelled in the paper**; no ropeway-specific measurement found | – | – | – | Occupied downhill cabins return potential energy in principle (lifting is 40 to 48 % of power in the paper's examples). Treat regeneration as an option, default off. |
| Cabin mass, 35-seat tricable cabin incl. running gear (Koblenz) | 3.5 t | t | [B7] | M | |
| Cabin mass, 10-seat monocable cabin | **not found** (payload about 0.75 t for the Omega V cabin on Câble C1 [B10]) | – | – | – | |
| Rope mass per metre, haul rope | **not found**. A manufacturer table lists 48 mm locked-coil track rope at 13.5 kg/m (search extraction, not a haul rope) | kg/m | ArcelorMittal aerial ropes table | L | |

### 1.4b Observed or published consumption of urban and tourist lines

| Line / source | Technology, geometry | Value as published | Unit | Derived intensity (D) | Source | Conf. |
|---|---|---|---|---|---|---|
| Bonn (planning basis) | monocable, 3.8 km, 5 stations, 95 cabins | about 4.5 GWh/year for 365 days × 17 h; plus a worst-case first operating hour of about 650 kWh | GWh/yr | 725 kWh/h (191 kW/km); 7.6 kWh/cabin-h; 0.39 kWh/cabin-km at 19.8 km/h | [B4] Bonn city page (search extraction; page returns 403) | L |
| Wuppertal | tricable, 2.75 km, 165 m height difference, 44 cabins, 3,500 persons/h/dir | about 2.2 GWh/year, derived by the Schweiger office from tricable operating data | GWh/yr | 377 kWh/h on an assumed 16 h × 365 (137 kW/km); 8.6 kWh/cabin-h; 0.32 kWh/cabin-km at 27 km/h | [A8] (search extraction) | L |
| Wuppertal, ProBahn text | "average about 1,500 kWh per hour" | kWh/h | not consistent with 2.2 GWh/yr unless it is installed power | – | [A8] search extraction of ProBahn document | L |
| Koblenz | tricable, 0.89 km, 112 m, 18 × 35 seats, 4.5 m/s | 956 kW motor rating; 1,046 MWh during the 2011 Bundesgartenschau | kW; MWh | about 565 kW average if 185 days × 10 h (D); 635 kW/km | [B7] de.wikipedia | M |
| Doha study (monocable) | typical monocable gondola | 125 to 150 kWh per km of line (per hour of operation); case: 350 kWh/h | kWh/km·h | 125 to 150 kW/km | [B25] Section 4.6 | M |
| Ski cabin ropeway (Salzburg) | monocable, 84 cabins, 5 m/s | 483 kW at 67 % load; 435 kWh/h as day average | kW | 5.75 kWh/cabin-h; 0.32 kWh/cabin-km | [B27] | H |
| Installed drive power | Koblenz (tricable, 890 m); Portland Aerial Tram (reversible, 1.0 km, 152 m climb, 78 seats, plus diesel standby drives) | 956 kW (Koblenz); 450 kW (Portland) | kW | none; no installed power found for Bonn, Wuppertal, Câble C1 or Mi Teleférico | [B7]; [B22] | M |
| PwC 2022 | cable car vs metro vs tram | **5.8** vs 11.6 vs 12.5 kWh per 100 passenger-km | kWh/100 pkm | none; method and load factor unknown, probably high occupancy | [B17] | M |
| Bonn at stated demand (D) | 15,000 passengers/day | 4.5 GWh/yr ÷ (15,000 × 365 passenger trips) = 0.82 kWh per passenger trip | kWh/trip | at an assumed 2.5 km average trip: 0.33 kWh/pkm (D, assumption on trip length) | D | L |
| Austria, all ropeways | 750 GWh/yr incl. snowmaking (1.2 % of national electricity); 18 kWh per skier-day for the whole ski operation | – | – | not usable for urban lines | [B30] weekend.at article 22.11.2022 | M |

Reading of the table: at **low load** the per-passenger-km figure of a real urban line (Bonn, 0.33 kWh/pkm at an assumed 2.5 km trip) is **five to six times** the PwC figure of 0.058, because rolling resistance and station auxiliaries do not fall with passengers. Per cabin-hour, all three lines are within 5.8 to 8.6 kWh.

## 1.5 Buses

### 1.5a Capital cost and lifetime

| Item | Value | Unit | Currency / year | Source and location | Conf. | Note |
|---|---|---|---|---|---|---|
| 12 m solo bus, battery-electric, Germany | **580,000** | € | EUR, data year 2025 | [C2] PwC E-Bus-Radar (8th ed.) via boerse-online.de dpa 15.03.2026 and electrive.net 02.04.2026 | M | Unchanged from 2024. Two press reports agree. |
| 12 m solo bus, diesel, Germany | **310,000** (2024: 260,000) | € | EUR, 2025 | [C2] | M | |
| Articulated bus, BEV / diesel | 780,000 / 410,000 (diesel 2024: 360,000) | € | EUR, 2025 | [C2] | M | |
| E-bus fleet study (BMWK) | solo average 577,000 (range 403,000 to 718,000); articulated average 779,000 (606,000 to 910,000); average battery 350 kWh (2023); e-bus daily mileage 172 km vs diesel 150 km (2023); lifecycle cost premium about +25 % | € | EUR, data end of 2023 | [C3] electrive.net 12.12.2024 (PwC Begleituntersuchung) | M | |
| Standardisierte Bewertung example (Kiel 2025) | electric standard bus 612,900 (2024) ↔ 527,000 (2016); a larger bus (probably articulated, not confirmed) 847,700 (2024) ↔ 729,000 (2016) | € | EUR | [A5] (search extraction) | L | Gives a bus price ratio 2016→2024 of 1.163. |
| Other German ranges | solo with depot charging 520,000 to 650,000; articulated opportunity charging 650,000 to 850,000 (NOW Leitfaden, date unclear); total cost 673,000 to 674,500 solo and 876,000 to 887,000 articulated at 65,000 km/year, lifetime 14 years (E-Bus-Standard 2018) | € | EUR | [C14] (search extraction) | L | |
| 40-ft bus, **USA**, diesel | **414,391** base price under the Arkansas joint contract | USD | USD, April 2022 | [C4] nwaonline.com 27.04.2022 | M | Base price, options extra. |
| 40-ft bus, **USA**, battery-electric | **990,358.60** each (5 Proterra ZX5 Max); charging infrastructure 700,000 for the order | USD | USD, April 2022 | [C4] | M | |
| US national medians (Eno Center explorer) | BEB 1,074 k; CNG 657 k; diesel hybrid 890 k | USD | USD 2023, 2015–2025 data | [C5] (search extraction; dashboard blocked by bot check) | L | No diesel-only median seen. |
| Bus lifetime | 12 years | years | – | [A6], BBSR (see 1.1) | M | E-Bus-Standard assumes 14 years [C14]. No battery replacement source retrieved. |
| Bus annual mileage assumption | 60,000 km for diesel buses | km/year | – | [C13] VDV via Bundestag WD 5-011/23 (search extraction) | L | Converts 8,400 €/year to 0.14 €/km (D). |

### 1.5b Operating cost, energy and prices

| Item | Value | Unit | Currency / year | Source and location | Conf. | Note |
|---|---|---|---|---|---|---|
| Standardisierte Bewertung maintenance, Standardbus | 8,400 €/year + 0.39 €/km = **0.53 €/km** at 60,000 km/year | €/km | EUR (Preisstand probably 2016) | [A2] via search | L | In USD 2025: 0.53 € × 1.4845 USD/€ ÷ 0.6214 = about 1.27 USD/mile (D). |
| NTD vehicle maintenance, Sioux Area Metro | 1,345,261 per 543,914 revenue miles = **2.47 USD/revenue mile** (1.54 USD/km) | USD | USD, RY2025 | [C1] dkxx-zjd6 | H | 1.9 × the German rate; includes contractor labour, margin, small fleet. |
| Driver wage, Germany | about 1,750 €/month (stage 3, 2008); annual working time about 1,650 h | – | EUR 2008 | [C9] Frank, Friedrich, Schlaich 2007/2008 (search extraction) | L | Outdated. No current TV-N figure retrieved. |
| Regular bus cost, Wuppertal (WSW estimate quoted by opponents) | about 4.20 €/km (≈ 250,000 €/year at 60,000 km) | €/km | EUR, about 2016/17 | [B6] | L | |
| Driver wage, USA | mean 28.78 USD/h nationally (May 2023); urban transit systems 24.87 | USD/h | USD 2023 | [C11] BLS OEWS 53-3052 (search extraction) | L | Sioux Falls value not obtained. |
| Implied driver cost, Sioux Area Metro RY2023 | operators' wages + paid absences 1,832,808 ÷ 80,754 operator hours = 22.70 USD/h; with fringe 38.7 % = **31.49 USD/h** | USD/h | USD 2023 | [C1] j5uj-anzx, uyv8-9jek | D | = 33.27 USD/h in 2025 USD. |
| Diesel consumption, Germany | Standardisierte Bewertung: **0.32 l/km** solo, 0.44 l/km articulated; VDV 2025: solo diesel 981 g CO₂/km → 31 to 37 l/100 km (D, at 3.14 / 2.64 kg CO₂ per l) | l/km | – | [A2]; [C8] ZfK article on the VDV paper | L | |
| Diesel consumption, Sioux Area Metro | 5.57 mpg in RY2025 = **42.2 l/100 km** (RY2022: 46.7; 2023: 44.0; 2024: 50.0) | l/100 km | – | [C1] 8ehq-7his | H (D for l/100 km) | Fleet average of 40-ft class buses incl. deadhead. |
| Battery-electric consumption, 12 m, Germany/NL | 1.15 kWh/km average of 79 buses (ViriCiti); best case 0.8; winter at −10 °C 2.3 to 2.5 with electric heating, about 1.5 with diesel heater; Bonn Ebus test 2019: 1.0 to 1.4 (diesel heater), up to 2.35 (electric heating); Hannover ÜSTRA: drive 0.88 kWh/km plus heating up to 1.08 kWh/km on cold days | kWh/km | – | [C6] sustainable-bus.com; [C7] DLR position paper (search extraction) | M | |
| Battery-electric, from the VDV paper | solo e-bus 425 g CO₂/km at 0.363 kg CO₂/kWh → **1.17 kWh/km** (D) | kWh/km | – | [C8] | D | |
| Battery-electric, Standardisierte Bewertung | 1.96 kWh/vehicle-km (Standardbus Batterie) | kWh/km | – | [A2] | L | One extraction only. |
| Diesel price, Midwest | PADD II retail on-highway diesel: **3.621 USD/gal in 2025** (3.696 in 2024) = 0.957 USD/l | USD/gal | USD, annual average | [C12] FRED/EIA series GASDESMWA (search extraction) | M | |
| Diesel price implied by NTD | (fuel and lube 391,959) ÷ (42,654 + 64,674 gal) = 3.65 USD/gal | USD/gal | USD 2023 | [C1] j5uj-anzx, 8ehq-7his | D | |
| Electricity price, South Dakota | all-sector average retail 10.87 ¢/kWh (2024); a third-party site quotes 11.70 ¢/kWh commercial (March 2026); US commercial 13.19 ¢/kWh (Nov. 2025, EIA Table 5.6.A) | ¢/kWh | USD | [C12] EIA state profile and Table 5.6.A (search extraction) | L | No demand charges included. |

## 1.6 National Transit Database, Sioux Area Metro (NTD ID 80002), Sioux Falls, SD

Primary data source for every row: Socrata API on data.transportation.gov, read directly (H). Latest report year in the API: **RY2025** (datasets updated Oct. 2026). The FTA agency-profile PDFs for RY2022 to RY2024 exist but were blocked (HTTP 403) and cannot be read by the tool; the API values are the same data.

**Bus (mode MB) is the relevant mode. Demand response (DR) is shown only where needed.**

| Item | RY2022 | RY2023 | RY2024 | RY2025 | Dataset and field |
|---|---|---|---|---|---|
| Reporting entity | Su Tran LLC dba SAM (private operator reporting for the city) | City of Sioux Falls dba SAM (operating) | City of Sioux Falls (purchased transport) | City of Sioux Falls (purchased transport) | [C1] all |
| Peak buses in service (VOMS), mode MB | 16 | 16 | 18 | **18** | wwdp-t4re `mode_voms` |
| Agency VOMS, all modes | 31 | 31 | 36 | 41 | `agency_voms` |
| Revenue miles, MB | 487,831 | 515,790 | 540,645 | **543,914** | ekg5-frzt `vehicle_revenue_miles` |
| Revenue hours, MB | 39,697 | 43,451 | 46,097 | **48,266** | `vehicle_revenue_hours` |
| Unlinked passenger trips, MB | 385,565 | 499,713 | 496,460 | 573,421 | `unlinked_passenger_trips` |
| Passenger miles, MB | 1,482,957 | 1,731,121 | 1,550,629 | 1,689,456 | `passenger_miles` |
| Average speed (revenue miles per revenue hour) | 12.3 mph | 11.9 mph | 11.7 mph | **11.3 mph (18.1 km/h)** | D |
| Operating expenses, MB | 5,902,222 | 6,295,106 | 7,216,243 | **7,296,417** | ekg5-frzt `total_operating_expenses`; dkxx-zjd6 `total` |
| **Cost per revenue hour** | 148.68 | 144.88 | 156.54 | **151.17** | `cost_per_hour` |
| **Cost per revenue mile** | 12.10 | 12.21 | 13.35 | **13.42** | D (opex ÷ revenue miles) |
| Cost per passenger trip | 15.31 | 12.60 | 14.54 | 12.72 | `cost_per_passenger` |
| Fare revenue, MB | 271,797 | 369,203 | 256,102 | 257,312 | `fare_revenues_earned`; farebox share 3.5 % in RY2025 |
| Diesel (and biodiesel) gallons, MB | 106,361 | 107,328 (42,654 diesel + 64,674 biodiesel) | 116,877 | **104,011** | 8ehq-7his `diesel_gal`, `bio_diesel_gal` |
| Miles in the fuel dataset | 536,316 | 574,494 | 549,669 | 579,709 | `diesel` (miles) |
| Fuel economy | 5.04 mpg | 5.35 mpg | 4.70 mpg | **5.57 mpg** | `diesel_mpg` |
| Fuel use | 46.7 l/100 km | 44.0 | 50.0 | **42.2** | D |
| Electric or CNG propulsion, MB | none reported | none | none | none | 8ehq-7his (all other fuel fields 0) |
| Weekday service, MB | 156 h, 1,913 mi (255 days) | 170 h, 2,024 mi (255 d) | 171 h, 1,977 mi (257 d) | **178 h, 2,001 mi (255 d)**; Saturday 48 h, 679 mi (52 d); no Sunday service | wwdp-t4re (annual = 255 × 178 + 52 × 48 h = 47,886 h ≈ reported 48,266, D) |

**Fleet (NTD vehicles dataset nimp-626k, H):** RY2025: 65 revenue vehicles = 26 buses (all 26 reported; 6 beyond the useful-life benchmark), 6 vans, 17 cutaways, 16 minivans; 5 service vehicles. RY2024: 55 (26 buses). RY2023: 47 (26 buses). The 26 buses are the NTD class "bus" (standard 35 to 40 ft). Fuel type of the bus fleet: **diesel only** (some biodiesel in RY2023). Peak requirement (VOMS) of the bus mode: 18, so the spare ratio is 26/18 = 1.44.

**Cost structure.** The RY2023 object-class split (last year before purchased transportation) is the only one that shows the cost mix:

| Class (MB, RY2023) | USD | Share |
|---|---|---|
| Operators' wages + paid absences | 1,832,808 | 29.1 % |
| Other salaries and absences | 1,179,981 | 18.7 % |
| Fringe benefits | 1,167,168 | 18.5 % |
| Services | 396,644 | 6.3 % |
| Fuel and lube | 391,959 | 6.2 % |
| Tires | 41,435 | 0.7 % |
| Other materials and supplies | 488,809 | 7.8 % |
| Utilities | 98,741 | 1.6 % |
| Casualty and liability | 421,202 | 6.7 % |
| Taxes | 253,354 | 4.0 % |
| Miscellaneous | 23,005 | 0.4 % |

In RY2025, 97.0 % of MB expense is purchased transportation (7,080,322 of 7,296,417), so only the functional split is informative:

| Function (MB) | RY2022 | RY2023 | RY2024 | RY2025 | RY2025 per revenue hour | RY2025 per revenue mile |
|---|---|---|---|---|---|---|
| Vehicle operations | 60.9 % | 59.9 % | 45.4 % | 46.6 % (3,398,555) | 70.41 | 6.25 |
| Vehicle maintenance | 15.5 % | 16.2 % | 18.0 % | 18.4 % (1,345,261) | 27.87 | 2.47 |
| Facility maintenance | 6.1 % | 5.6 % | 12.8 % | 12.0 % (874,930) | 18.13 | 1.61 |
| General administration | 17.5 % | 18.3 % | 23.8 % | 23.0 % (1,677,671) | 34.76 | 3.08 |

Labour hours, MB, RY2023 (uyv8-9jek): full-time 53.5 employees and 101,035 hours (vehicle operations 43 employees, 79,818 h; vehicle maintenance 4.25; facility 2.75; administration 3.5); part-time 1.5 employees, 936 h. Hours of vehicle-operations staff per revenue hour: 80,754 ÷ 43,451 = 1.86 (D).

## 1.7 Currency and price base

**Sources:** FRED annual averages of the Federal Reserve H.10 exchange rates (series EXUSEU, EXUSUK, EXCAUS, EXMXUS) and of BLS CPI-U not seasonally adjusted (series CPIAUCNS), read as CSV from fred.stlouisfed.org (H). Qatari riyal: peg of about 3.65 per USD as stated in [B25]. Row "EUR → USD 2025" is FX × CPI(2025)/CPI(year) (D).

| Year | USD per EUR | CPI-U (1982–84 = 100) | CPI factor to 2025 | **USD 2025 per 1 EUR of that year** |
|---|---|---|---|---|
| 2010 | 1.3276 | 218.056 | 1.4764 | 1.960 |
| 2012 | 1.2864 | 229.594 | 1.4022 | 1.804 |
| 2014 | 1.3289 | 236.736 | 1.3599 | 1.807 |
| 2016 | 1.1067 | 240.007 | 1.3414 | **1.485** |
| 2017 | 1.1297 | 245.120 | 1.3134 | 1.484 |
| 2018 | 1.1815 | 251.107 | 1.2821 | 1.515 |
| 2019 | 1.1196 | 255.657 | 1.2593 | 1.410 |
| 2020 | 1.1413 | 258.811 | 1.2439 | 1.420 |
| 2021 | 1.1834 | 270.970 | 1.1881 | 1.406 |
| 2022 | 1.0538 | 292.655 | 1.1001 | 1.159 |
| 2023 | 1.0817 | 304.702 | 1.0566 | 1.143 |
| 2024 | 1.0818 | 313.689 | 1.0263 | 1.110 |
| 2025 | 1.1299 | 321.943 | 1.0000 | **1.130** |

Other rates used: GBP 2012 1.5856 USD; CAD 2011 0.9890 CAD per USD, 2018 1.2961; MXN 2020 21.4995 per USD, 2021 20.2815; QAR 3.65 per USD.

**Method suggested for the model (details in section 2.1):**

- One currency, **USD**, one price base, **2025** (latest complete year with annual FX and CPI averages; RY2025 NTD data and the 2025/26 European estimates are at this level).
- Convert foreign amounts with the **annual-average market rate of the source's price year**, then inflate with **US CPI-U** to 2025. Document the source year with every value.
- Capital goods that are traded internationally (ropeways, buses) may be converted at market FX. **Do not convert wages or maintenance labour from Germany**; use US wages (NTD, section 1.6) for the Sioux Falls scenario.
- Construction prices rose faster than CPI: Standardisierte Bewertung price ratio 2016→2024 = 1.486 (Kiel, [A5]) against 1.307 for CPI-U (D). Converting a 2016 Standardisierte Bewertung amount with the construction ratio and 2025 FX gives 1.68 USD per EUR instead of 1.485 (+13 %). Keep a separate `capexEscalationFactor` knob.
- The marginal utility of money (0.062 per USD) belongs to scoring. It must not scale operator costs. If operator costs are put into the score for a welfare comparison, use utils = 0.062 × USD.

## 1.8 Coverage of the sources named in the request

| Source or author | Result |
|---|---|
| BMDV Leitfaden "Urbane Seilbahnen im öffentlichen Nahverkehr" (2022, Drees & Sommer, VWI Stuttgart) | Exists (BMV, Bonn and fops.de copies). Table of contents seen: 7.2.1 Ermittlung der Investitionen, 7.2.2 Ermittlung der Betriebskosten, 6.2.7 Total Cost of Ownership. **PDF unreadable, no numbers obtained.** Companion: fops "Schlussbericht der Studie für urbane Seilbahnen im ÖPNV" (70982). |
| DBU final report AZ 35869 "Seilschwebebahnen als Ergänzung des ÖPNV im urbanen Raum" | 143 pages, German. **PDF unreadable.** Search listing shows a section on ecological indicators and drive systems. |
| Bavarian "Leitfaden für die Entwicklung von Seilbahnen an urbanen Standorten" (2021) | PDF unreadable. The ministry's HTML page was read (technology table, 1.2b). |
| Machbarkeitsstudien Bonn, Wuppertal, München, Stuttgart, Köln | Numbers in 1.2 to 1.4 from press, city pages and search extraction. Hamburg, Düsseldorf, Frankfurt: no study with figures found. Berlin IGA is a realised park line. Koblenz: construction cost and 2011 energy only. |
| CEREMA / CERTU / STRMTG | A 2011 CERTU/STRMTG day on cable transport exists (piles.cerema.fr, only cover and objectives extracted). No cost numbers obtained. French project numbers come from IDFM and transbus.org (1.2a). |
| Shalaby / Alshalalfah | ASCE Library 2012 and 2014 articles are behind a paywall; abstract only. Doha paper [B25] compiles their O&M approach (cites Alshalalfah 2011 and Jacobs 2016). |
| Weidmann, Clément-Werny (ETC 2011 "Cableways as urban public transport systems?"), Monheim | No accessible full text found. Clément-Werny is cited in [B31]. |
| Flesser and Friedrich (2022), "Are We Taking Off?", Sustainability 14(20):13560 | Read in full: systematic review of 54 studies; **qualitative, no cost or energy parameters**. It notes that cost estimates for urban cable cars are hard because architecture and development raise costs. |
| La Paz, Medellín, Cablebús, TransMiCable | Capex only (1.2a, 1.2b). No operating cost or energy found. |

## 1.9 Source register

Codes: **D** read directly (HTML/API/CSV), **B** read in the Browser pane, **S** only through the search tool's text extraction (PDF or blocked page, not verified page by page).

**A. Standardisierte Bewertung and German guidance**

| ID | Mode | URL | What was used |
|---|---|---|---|
| A1 | D | https://www.bmv.de/SharedDocs/DE/Artikel/E/schiene-schienenpersonenverkehr/gemeindeverkehrsfinanzierungsgesetz-gvfg.html | Document list and dates |
| A2 | S | https://www.bmv.de/SharedDocs/DE/Anlage/E/standardisierte-bewertung-2016plus-anhang-1-datenvorgaben-kosten-und-wertansaetze.pdf?__blob=publicationFile | Table of contents (B-13, B-19), bus rows, 1.7 % tables |
| A3 | S | https://www.bmv.de/SharedDocs/DE/Anlage/E/standardisierte-bewertung-2016plus-verfahrensanleitung.pdf?__blob=publicationFile | Annuity method, systems needing agreed rules |
| A4 | D | https://www.omnibusrevue.de/nachrichten/management/standardisierte-bewertung-2016-fortschreibung-in-kraft-gesetzt-3197322 | Seilbahnen covered, 04.07.2022 |
| A5 | S | https://www.kiel.de/de/umwelt_verkehr/_dokumente_stadtbahn/Anlage_6_Bericht_Standardisierte_Bewertung_IBS_1.pdf | Preisstand 2016 conversion, e-bus prices |
| A6 | S | https://bau.bremen.de/sixcms/media.php/13/1705%20Linie%201%20Bericht%20Formblaetter.pdf | Method, bus 12 years, 0.28 €/km |
| A7 | S | https://www.openpetition.de/pdf/blog/keine-verlaengerung-der-turmbergbahn-in-durlach_erschleichung-von-foerdermitteln-verstoss-gegen-landesseilbahngesetz-und-mangelnde-alternativpruefun_1683224141.pdf | Preisstand 2016 statement (expert opinion in a petition) |
| A8 | S | https://www.wuppertal.de/pdf/Anlage_03_Standardisierte_Bewertung__Nutzen-Kosten-Untersuchung_.pdf ; https://www.wuppertal.de/microsite/buergerbeteiligung/medien/bindata/AE5_Erwartbare_Investitions_und_Betriebskosten_I.pdf ; https://www.wuppertal.de/pdf/Seilbahn_OPB_Stellungnahme.pdf | Wuppertal cost, staffing, energy |

**B. Cable cars**

| ID | Mode | URL | What was used |
|---|---|---|---|
| B1 | D | https://www.swb-busundbahn.de/aktuelle-meldungen/details/neuer-sachstand-zur-bonner-seilbahn/ | Bonn 2026 figures |
| B2 | D | https://www.seilbahnbonn.de/faktencheck-final/ | Bonn NKU figures (project-side site) |
| B3 | S | https://www.bonn.de/medien-global/amt-61/seilbahn/infoplakate/Seilbahn_Infoplakat_Nutzen-Kosten-Untersuchung_Rechnung.pdf | Bonn 2019 figures |
| B4 | S | https://www.bonn.de/themen-entdecken/verkehr-mobilitaet/seilbahn/inhaltsseiten/zu-sicherheit-betrieb-und-technik-.php | Bonn energy and hours (page returns 403) |
| B6 | D | https://seilbahnfreies-wuppertal.de/category/seilbahn/faktencheck/ | Opponents' Wuppertal figures |
| B7 | D | https://de.wikipedia.org/wiki/Seilbahn_Koblenz | Koblenz data |
| B8 | D | https://www.transbus.org/dossiers/telepherique.html | Téléo, Ajaccio, Marseille |
| B9 | B | https://www.iledefrance-mobilites.fr/le-reseau/projets/cablec1/questions/combien-coutera-ce-projet- | Câble C1 €138 M |
| B10 | D | https://fr.wikipedia.org/wiki/Câble_C1 | C1 technical data |
| B11 | S | https://www.linfodurable.fr/environnement/ajaccio-un-telepherique-urbain-face-au-tout-voiture-53264 | Ajaccio cost |
| B12 | S | https://taz.de/Seilbahn-in-Marzahn/!5608551/ ; https://www.berliner-zeitung.de/article/iga-attraktion-wird-die-seilbahn-doch-noch-oeffentliches-verkehrsmittel-53966 | Berlin IGA |
| B13 | D | https://www.zfk.de/mobilitaet/oepnv/gondeln-sind-nicht-die-beste-option | München €433 M |
| B14 | S | https://www.abgeordnetenwatch.de/profile/daniel-rolfs/fragen-antworten/warum-nutzt-der-landkreis-heidenheim-nicht-das-sondervermoegen-infrastruktur-und-klimaneutralitaet-500-0 | Heidenheim |
| B15 | S | https://www.stuttgart.de/service/aktuelle-meldungen/2026/juni/urbane-seilbahn-stadt-stuttgart-nimmt-trasse-zum-robert-bosch-krankenhaus-in-den-blick | Stuttgart outcome |
| B16 | S | https://www.stadt-koeln.de/politik-und-verwaltung/presseservice/rheinpendel | Köln technology |
| B17 | D/B | https://www.zfk.de/mobilitaet/oepnv/studie-deshalb-koennen-seilbahnen-alternativen-sein ; https://www.simagazin.com/en/si-urban-en/topics-urban/cities/seilbahnen-stadtverkehr-der-zukunft/ | PwC 2022 study |
| B18 | D | https://blogs.worldbank.org/es/latinamerica/los-telefericos-un-medio-de-transporte-publico-economicamente-viable-en-AmLat | World Bank per-km costs |
| B19 | D/S | https://en.wikipedia.org/wiki/Mi_Teleférico ; https://correodelsur.com/opinion/20260928/de-telefericos-y-huevos.html | Lines, phase-1 cost |
| B20 | S | https://www.eluniversal.com.mx/metropoli/linea-1-y-2-del-cablebus-iniciaran-operaciones-en-julio-obras-cdmx/ | Cablebús costs |
| B21 | S | https://www.semana.com/nacion/articulo/con-transmicable-bogota-ya-tiene-otro-sistema-de-transporte-publico/596240 | TransMiCable |
| B22 | D | https://en.wikipedia.org/wiki/Emirates_Air_Line_(cable_car) ; https://en.wikipedia.org/wiki/Portland_Aerial_Tram | London, Portland |
| B23 | S | https://www.translink.ca/-/media/translink/documents/plans-and-projects/rapid-transit/burnaby-mountain-gondola/2018-burnaby-mountain-gondola-transit-feasibility-study.pdf | Burnaby |
| B24 | S | https://www.transit.dot.gov/sites/fta.dot.gov/files/5.14_1530_Forgotten_Modes.pdf | FTA gondola ranges |
| B25 | B | https://cdnsciencepub.com/doi/full/10.1139/juvs-2020-0028 | Tahmasseby 2021, Doha (open access): Sections 4.5, 4.6 |
| B25b | S | https://journals.qu.edu.qa/index.php/CIC/article/download/3954/2626/11875 | Technology capacities |
| B26b | D | https://stmb.bayern.de/vum/seilbahn/urbane_seilbahnen/grundlagen/index.php | Technology table |
| B27 | B | https://link.springer.com/article/10.1007/s12469-019-00212-1 | Szlosarek et al. 2019 |
| B28 | D | https://www.waldlandwelt.de/cgi-bin/afa-tabellen.pl?Seil= | AfA rope lifetimes |
| B29 | S | https://www.bmimi.gv.at/dam/jcr:c86a3b8f-9714-4038-9df0-5b5b1e80f63b/Richtlinie_Gebrauchsdauer_R825.pdf | Austrian 20-year rule |
| B30 | D | https://www.weekend.at/chronik/energieverbrauch-seilbahnen-oesterreich | Austrian totals |
| B31 | B | https://www.mdpi.com/2071-1050/14/20/13560 | Flesser and Friedrich 2022 (qualitative) |

**C. Buses, energy prices, NTD**

| ID | Mode | URL | What was used |
|---|---|---|---|
| C1 | D | https://data.transportation.gov/resource/ekg5-frzt.json?ntd_id=80002 (metrics); https://data.transportation.gov/resource/wwdp-t4re.json?_5_digit_ntd_id=80002 (service); https://data.transportation.gov/resource/dkxx-zjd6.json?ntd_id=80002 (opex by function); https://data.transportation.gov/resource/j5uj-anzx.json?ntd_id=80002 (opex by type); https://data.transportation.gov/resource/8ehq-7his.json?ntd_id=80002 (fuel and energy); https://data.transportation.gov/resource/nimp-626k.json?ntd_id=80002 (vehicles); https://data.transportation.gov/resource/uyv8-9jek.json?ntd_id=80002 (employees) | All NTD values |
| C2 | D | https://www.boerse-online.de/dpa-afx/studie-elektrobusflotte-im-oepnv-weiter-gewachsen-509726.html ; https://www.electrive.net/2026/04/02/e-bus-radar-2026-deutschland-zaehlt-ueber-600-wasserstoffbusse/ | PwC E-Bus-Radar prices |
| C3 | D | https://www.electrive.net/2024/12/12/e-busse-koennten-2025-15-prozent-im-bestand-ausmachen/ | PwC Begleituntersuchung |
| C4 | D | https://www.nwaonline.com/news/2022/apr/27/rock-region-metro-approves-56m-purchase-of-its/ | Arkansas bus prices |
| C5 | S | https://enotrans.org/transit-bus-procurement-explorer | Eno medians (page blocked) |
| C6 | D | https://www.sustainable-bus.com/news/electric-bus-range-focus-on-electricity-consumption-a-sum-up/ | E-bus kWh/km |
| C7 | S | https://dlr.de/de/fk/medien/downloads/2019-02-27_positionspapier-ths_final.pdf/@@download/file | ÜSTRA heating |
| C8 | D | https://www.zfk.de/mobilitaet/oepnv/vdv-elektrobusse-vergleich-umweltfreundlich-klimabilanz | VDV CO₂ per km |
| C9 | S | https://www.isv.uni-stuttgart.de/vuv/publikationen/downloads/200709_Fr-JS-GS-Buskosten.pdf | Frank, Friedrich, Schlaich |
| C11 | S | https://www.bls.gov/oes/2023/may/oes533052.htm | BLS wages |
| C12 | S | https://fred.stlouisfed.org/series/GASDESMWA ; https://www.eia.gov/electricity/state/southdakota/ | Diesel and electricity prices |
| C13 | S | https://www.bundestag.de/resource/blob/942420/23f2bfaed565bee2be1b2c0b7d2bb2ce/WD-5-011-23-pdf-data.pdf | 60,000 km/year |
| C14 | S | https://edocs.tib.eu/files/e01fb17/894771914.pdf ; https://www.now-gmbh.de/wp-content/uploads/2021/03/Leitfaden-fuer-Busse-mit-alternativen-Antrieben_NOW.pdf | E-bus ranges |

**D. Currency**

| ID | Mode | URL | What was used |
|---|---|---|---|
| D1 | D | https://fred.stlouisfed.org/graph/fredgraph.csv?id=EXUSEU&cosd=2008-01-01&coed=2025-12-31&fq=Annual&fam=avg (also EXUSUK, EXCAUS, EXMXUS) | Annual FX |
| D2 | D | https://fred.stlouisfed.org/graph/fredgraph.csv?id=CPIAUCNS&cosd=2005-01-01&coed=2026-12-31&fq=Annual&fam=avg | Annual CPI-U |

---

# 2. Recommended model structure and defaults

## 2.1 Principles

1. **Everything is a parameter with provenance.** Each parameter carries `value`, `unit`, `currency`, `priceYear`, `status` (`sourced`, `derived`, `unsourced`) and `sourceId` (register in 1.9). The YAML below shows the defaults. Entries marked `unsourced` are modelling judgement, not literature.
2. **One money unit.** USD, price base 2025. Convert at annual-average FX of the source year, then inflate with US CPI-U (1.7). Keep a per-parameter `capexEscalationFactor` for construction-type items.
3. **Costs per simulated day, split into the five components you asked for:** capital annuity per day, staff per operating hour, maintenance, energy, overhead. Insurance is part of the cable car "direct" costs.
4. **Fixed costs by calendar day, variable costs by simulated operation.** Capital annuity and insurance are divided by 365 whatever the operating hours. Staff, energy and the variable part of maintenance follow the simulated day.
5. **Same method for both modes.** Capital: annuity at the same interest rate. The two modes differ only in the preset values, so a change of interest rate moves both.
6. **Calibrate to published anchors** (2.6): Bonn (O&M 3.9 M€/year, 4.5 GWh/year), Wuppertal (1.6 M€/year, 2.2 GWh/year), Sioux Area Metro (NTD RY2025).

## 2.2 Parameter file with defaults

```yaml
money:
  currency: USD
  priceBaseYear: 2025
  marginalUtilityOfMoneyPerUSD: 0.062      # scoring only, never applied to operator costs
  fxUsdPerEur: {2016: 1.1067, 2019: 1.1196, 2022: 1.0538, 2024: 1.0818, 2025: 1.1299}   # FRED/Fed H.10 [D1]
  cpiUS:       {2016: 240.007, 2019: 255.657, 2022: 292.655, 2024: 313.689, 2025: 321.943} # BLS via FRED [D2]
  capexEscalationFactor: 1.0               # unsourced; set 1.13 on EUR 2016 values to follow the construction index (1.7)

finance:
  realInterestRate: 0.017                  # derived/L: Standardisierte Bewertung 2016+ tables [A2]; alternative 0.03 (USDOT BCA guidance, secondary)
  daysPerYear: 365                         # unsourced

cablecar:
  common:
    stationStaffOnDuty: 1.3                # persons per station per operating hour. derived: Wuppertal 1+1+2 = 4 persons per shift for 3 stations [A8]
    staffCostPerHour: 33.3                 # USD 2025, loaded. derived: NTD RY2023 operators 31.49 USD/h x CPI 1.0566 [C1]
    maintenanceShareOfCapexPerYear: 0.012  # derived/L: Wuppertal NKU 1.2 % for Seilbahntechnik [A8]; Bonn total O&M implies 2.5 % incl. staff and energy [B1]
    maintenancePerOperatingHour: null      # optional alternative: Doha 68 to 151 USD/h nominal [B25]; not default
    insuranceShareOfCapexPerYear: 0.002    # derived/L: Burnaby CAD 200,000 on C$114 M = 0.18 % [B25, B23]
    overheadShareOfDirectCosts: 0.10       # unsourced; NTD bus value is 0.22 to 0.30 (see bus)
    electricityPricePerKWh: 0.12           # unsourced; EIA SD all-sector 10.87 c/kWh 2024, commercial about 11.7 c [C12]
    operatingHoursPerDay: from_simulation
    structuresShare: 0.60                  # unsourced split of all-in capex: stations, pylons, foundations, civil
    structuresLifetimeYears: 50            # L: Wuppertal NKU concrete foundations 50 a [A8]
    electromechanicalShare: 0.25           # unsourced
    electromechanicalLifetimeYears: 25     # unsourced; Bonn critic 25 a [B2]; Austrian electronics 20 a [B29]
    vehiclesAndRopesShare: 0.15            # unsourced; Doha: cabins and rope replaced once in 30 a, carriages twice [B25]
    vehiclesAndRopesLifetimeYears: 15      # L: Doha cycle, AfA rope 17 a [B25, B28]
    stationShareOfCapex: 0.36              # derived: Wuppertal 29.8 of 82.7 M€ [A8]
    stationWeights: {drive: 1.23, intermediate: 1.05, return: 0.72}   # derived: Wuppertal 12.2 : 10.4 : 7.2 relative to the mean 9.93 M€ [A8]
  presets:
    MDG:                                   # monocable detachable gondola
      capexPerKmAllIn: 20.0e6              # USD 2025 per km incl. stations, cabins, planning, contingency. derived: median of Ajaccio 14.3, Berlin 13.9, Cablebús 18.4/17.6, C1 34.7, Mi Teleférico 31.8, Bonn 46.1 (range 10 to 45)
      capexRange: [10e6, 45e6]
      capacityPerCabin: 10
      ropeSpeedMps: 6.0                    # L: Bavarian ministry 6 m/s [B26b]; Mi Teleférico 5 to 6 [B19]
      energyMode: physics                  # physics | perCabinHour | kwPerKm
      physics:
        mu_s: 0.0096                       # sourced [B27]
        mu_v: 0.0052                       # s/m, sourced [B27]
        driveEfficiency: 0.90              # sourced [B27]
        stationAuxKW: 15                   # UNSOURCED; chairlift reference 10 kW for whole line [B27]; set 5 to 40
        ropeMassKgPerM: 9.5                # UNSOURCED (no haul-rope table found)
        cabinMassKg: 550                   # UNSOURCED (10-seat cabin incl. grip)
        paxMassKg: 80                      # sourced [B27]
        airDragFactorOnRolling: 0.04       # sourced share (4 %) [B27] from Zegg 2010
        regenEnabled: false                # unsourced
        regenEfficiency: 0.80              # unsourced
        calibrationFactor: 1.0
      kwhPerCabinHour: 7.0                 # derived: Bonn 7.6, ski example 5.75 [B4, B27]
      kwPerKmOfLine: 150                   # derived: Doha 125 to 150 [B25], Bonn 191 [B4]
    BDG:                                   # bicable detachable gondola (2S)
      capexPerKmAllIn: 30.0e6              # UNSOURCED interpolation between MDG and TDG; no urban BDG cost data found
      capexRange: [15e6, 55e6]
      capacityPerCabin: 15
      ropeSpeedMps: 7.0                    # L: Bavarian ministry [B26b]
      energyMode: kwPerKm
      kwPerKmOfLine: 140                   # UNSOURCED interpolation
      kwhPerCabinHour: 8.0                 # UNSOURCED interpolation
    TDG:                                   # tricable detachable gondola (3S)
      capexPerKmAllIn: 40.0e6              # derived: Toulouse 39.9, Wuppertal 44.6 (28.2 equipment only), Koblenz 26.4, Burnaby 72.2 (CAD)
      capexRange: [25e6, 70e6]
      capacityPerCabin: 30                 # 26 (Köln), 32 (Wuppertal), 33 (Burnaby), 35 (Koblenz)
      ropeSpeedMps: 7.5                    # Wuppertal 7.5 [A8]; Bavarian 8 [B26b]
      energyMode: kwPerKm
      kwPerKmOfLine: 137                   # derived: Wuppertal 2.2 GWh/year on 16 h x 365 [A8]
      kwhPerCabinHour: 8.5                 # derived: Wuppertal 8.6 [A8]; Koblenz 31 is an outlier (short, heavily loaded)
      physics:
        mu_eff: 0.016                      # derived back-calculation from Wuppertal, see 2.6; not a literature value
bus:
  common:
    spareRatio: 0.20                       # unsourced; SAM observed 26 buses / 18 peak = 0.44 [C1]
    vehicleLifetimeYears: 12               # M: Standardisierte Bewertung [A6]
    realInterestRate: finance.realInterestRate
    overheadShareOfDirectCosts: 0.30       # derived: NTD RY2025 administration 1,677,671 / direct 5,618,746 = 0.299; in-house RY2023 0.223 [C1]
  diesel40ft_US:
    purchasePrice: 456000                  # USD 2025. derived: 414,391 base price (Arkansas 2022) x CPI 1.1001 [C4]; lower bound, options extra
    vehicleOperationsPerRevenueHour: 62.6  # USD 2025. derived: NTD RY2025 vehicle operations 70.41 less fuel 7.80 per hour [C1]
    vehicleMaintenancePerRevenueMile: 2.47 # USD 2025. NTD RY2025 [C1]
    facilityMaintenancePerRevenueMile: 1.61 # USD 2025. NTD RY2025 [C1]
    fuelLitresPer100km: 42.2               # NTD RY2025 (range 42 to 50 over four years) [C1]
    fuelPricePerLitre: 0.957               # USD 2025. PADD II 2025 average 3.621 USD/gal [C12]
  battery40ft_US:
    purchasePrice: 1089000                 # USD 2025. derived: 990,359 (Rock Region 2022) x CPI 1.1001 [C4]
    chargingInfrastructurePerBus: 154000   # USD 2025. derived: 700,000 per five buses [C4]
    vehicleOperationsPerRevenueHour: 62.6  # same as diesel (assumption)
    vehicleMaintenancePerRevenueMile: 2.47 # assumption: Standardisierte Bewertung rates for battery bus are within 15 % of diesel [A2]
    facilityMaintenancePerRevenueMile: 1.61
    kwhPerKm: 1.4                          # UNSOURCED mid value: ViriCiti 1.15 [C6], Std. Bew. 1.96 [A2], cold-climate winter 2.3 [C6]
    electricityPricePerKWh: 0.12           # unsourced
  diesel12m_DE:                            # alternative preset for German scenarios
    purchasePrice: 350000                  # USD 2025 = EUR 310,000 x 1.1299 [C2]
    maintenance: {perVehicleYear: 8400, perKm: 0.39, currency: EUR, priceYear: 2016}   # [A2], L
    fuelLitresPer100km: 32                 # [A2], L
  battery12m_DE:
    purchasePrice: 655000                  # USD 2025 = EUR 580,000 x 1.1299 [C2]
    kwhPerKm: 1.2                          # derived: VDV 1.17, ViriCiti 1.15 [C6, C8]
```

## 2.3 Formulas

**Annuity.** AF(i, n) = i / (1 − (1 + i)^−n). For a component with investment I_c and lifetime n_c: capital service per year A_c = I_c · AF(i, n_c); per day A_c / 365. With the default split (60 % structures at 50 years, 25 % electromechanical at 25 years, 15 % vehicles and ropes at 15 years) and i = 1.7 %, the blended factor is **0.0417 per year** (D). Bonn's NKU implies 0.034 (2.25 M€ per 66 M€, [B2]); use 0.034 to 0.042 as the plausible band.

**Cable car, per simulated day.**
- Capital: C_cap = Σ_c I_c · AF(i, n_c) / 365, with I = capexPerKmAllIn × L (all-in) and the station split `stationShareOfCapex` only if per-station costs are wanted.
- Staff: C_staff = H_op · (n_stations · stationStaffOnDuty) · staffCostPerHour, H_op = operating hours of the simulated day.
- Maintenance: C_maint = maintenanceShareOfCapexPerYear · I / 365 (fixed). Optional variable form: maintenancePerOperatingHour · H_op.
- Insurance: C_ins = insuranceShareOfCapexPerYear · I / 365.
- Energy: C_en = E_day · electricityPrice, E_day from 2.4.
- Overhead: C_ovh = overheadShare · (C_staff + C_maint + C_ins + C_en).
- Total: C = C_cap + C_staff + C_maint + C_ins + C_en + C_ovh.

**Bus, per simulated day.**
- Fleet: F = ceil(peak vehicles in service · (1 + spareRatio)). Capital: C_cap = F · price · AF(i, 12) / 365 (+ charging infrastructure for electric).
- Staff and operations: C_ops = vehicleOperationsPerRevenueHour · vehicle-revenue-hours.
- Maintenance: C_maint = (vehicleMaintenancePerRevenueMile + facilityMaintenancePerRevenueMile) · vehicle-revenue-miles.
- Energy: diesel litres = fuelLitresPer100km / 100 · vehicle-km · price. Electric: kWh/km · vehicle-km · price.
- Overhead: overheadShare · (C_ops + C_maint + C_en).
- Map simulation outputs to NTD definitions: revenue hours ≈ 98.4 % of vehicle hours, revenue miles ≈ 97.1 % of vehicle miles in RY2025 (D from 48,266/49,036 and 543,914/560,173). If the simulation reports only total vehicle-km and vehicle-hours, apply these ratios or let the user override them.
- Do not add fuel twice: NTD vehicle operations contain fuel; the default 62.6 USD/h is already net of it (fuel 7.80 USD/h).

## 2.4 Cable car energy

Per hour h of the simulated operating window, with inputs from the simulation (cabins in service n_cab(h), rope speed v(h), passengers per cabin, passenger flows per section and direction, section lengths and, later, height differences):

```
m_mov(h)  = q_rope * 2 L + n_cab(h) * (m_cab + pax_per_cabin(h) * m_pax)            [kg]  (rope loop = 2 L)
mu(v)     = mu_s + mu_v * v                                                          [-]
P_roll(h) = mu(v) * g * cos(alpha) * m_mov(h) * v * (1 + airDragFactor)             [W]
P_grav(h) = g * m_pax * sum_over_sections( dh_s * (flow_fwd_s(h) - flow_bwd_s(h)) ) / 3600   [W]  (dh_s > 0 if the forward direction climbs)
P_mech(h) = P_roll(h) + P_grav(h)
P_el(h)   = ( max(P_mech,0) + n_stations * P_aux ) / eta_drive
            - regenEnabled * regenEfficiency * max(-P_mech,0)          # feed-in only if switched on
E_day     = sum_h P_el(h) * 1 h   (+ standby power of the stations outside operating hours, default 0)
```

- This is the model of [B27] reduced to smeared masses and a single smeared μ. The paper's tower-by-tower iteration and basic rope tension are not reproduced; use `calibrationFactor` to close the gap to a measured line.
- Cabin masses cancel in P_grav because every climbing cabin has a descending one; only passenger flows count.
- Speed enters twice (μ and v), so reduced rope speed in off-peak hours saves energy: 5 m/s → 3 m/s saves 28 % at equal throughput in [B27].
- Two cheaper alternatives for models without section geometry: `perCabinHour`: E_day = Σ_h n_cab(h) · kwhPerCabinHour; `kwPerKm`: E_day = H_op · L · kwPerKmOfLine. Both ignore load dependence.
- Regenerative braking: technically possible with four-quadrant converters, but no ropeway measurement was found. Default **off**. In urban lines with balanced two-way flows the net negative power hours are rare, so the effect is small.
- Station auxiliaries are a constant per station (`stationAuxKW`). The only sourced value is 10 kW for a whole ski line. For urban stations with lighting, heating or cooling, lifts and escalators the default 15 kW is unsourced.

**Model check against Bonn (D, my arithmetic).** MDG, L = 3.8 km, 95 cabins, 6 m/s, 17 h, rope 9.5 kg/m, cabin 550 kg, 1.6 passengers per cabin (derived from 15,000 passengers/day), station auxiliaries 15 kW: m_mov ≈ 136 t, μ(6) = 0.0408, P_roll ≈ 328 kW, plus 4 % air, plus 75 kW auxiliaries, divided by 0.9 gives **about 460 kW**, against 725 kW in the city's planning figure (−36 %). With 40 kW per station: about 600 kW (−17 %). So the physics model with sourced μ underestimates Bonn by a sixth to a third; either the planning figure is conservative or the unsourced rope mass and auxiliaries are too low. Keep `calibrationFactor` available; the `perCabinHour` mode reproduces Bonn by construction.

## 2.5 Presets in one view (USD 2025)

| Parameter | MDG | BDG | TDG | Status |
|---|---|---|---|---|
| All-in capex per km | 20 M (10 to 45) | 30 M (15 to 55) | 40 M (25 to 70) | MDG, TDG derived from project medians; **BDG unsourced** |
| Station share of capex | 36 % | 36 % | 36 % | derived (Wuppertal, one project) |
| Cabin capacity | 10 (12 at Ajaccio) | 15 (**unsourced**) | 26 to 35 (30 default) | MDG and TDG: sourced examples; BDG unsourced |
| Rope speed | 6 m/s | 7 m/s | 7.5 m/s | L |
| Interest | 1.7 % | 1.7 % | 1.7 % | L |
| Blended annuity factor | 0.042 | 0.042 | 0.042 | derived |
| Maintenance | 1.2 % of capex per year | 1.2 % | 1.2 % | derived from one NKU |
| Insurance | 0.2 % of capex per year | 0.2 % | 0.2 % | derived from one study |
| Staff | 1.3 per station × 33.3 USD/h | same | same | derived |
| Energy (empirical) | 7.0 kWh per cabin-hour or 150 kW/km | 140 kW/km | 137 kW/km or 8.5 kWh per cabin-hour | derived from Bonn, Wuppertal, Doha |
| Overhead | 10 % of direct costs | 10 % | 10 % | **unsourced** |
| Electricity | 0.12 USD/kWh | same | same | unsourced |

Bus defaults (USD 2025): diesel 40-ft bus 456,000 (battery 1,089,000 plus 154,000 charger), life 12 years, 62.6 USD per revenue hour operations, 2.47 and 1.61 USD per revenue mile maintenance, 42.2 l/100 km diesel at 0.957 USD/l (battery 1.4 kWh/km), spare ratio 20 %, overhead 30 % of direct costs.

## 2.6 Calibration anchors and worked checks (D)

**Cable car, Bonn-like line.** Capex 155 M€ × 1.1299 = 175.1 M USD. Capital service at 0.0417 = 7.30 M USD/year = **20.0 k USD/day**. Staff 5 stations × 1.3 × 17 h × 33.3 = 3.7 k. Maintenance 1.2 % = 5.8 k. Insurance 0.2 % = 1.0 k. Energy 95 × 17 × 7.0 kWh × 0.12 = 1.4 k. Direct 11.8 k, overhead 10 % = 1.2 k. **Operating total 12.9 k USD/day = 4.72 M USD/year**, against Bonn's 3.9 M€ = 4.41 M USD (+7 %). Operating plus capital: 32.9 k USD/day; at 15,000 passengers/day: 2.19 USD per passenger.

**Tricable calibration of μ.** Wuppertal 2.2 GWh/year on 16 h × 365 = 377 kW average. Assumed: 44 cabins at 3.3 t, 8 passengers per cabin, haul rope loop 5.5 km at 9 kg/m, 3 stations at 20 kW, η = 0.9, 7.5 m/s, net gravity 14 kW. This gives μ_eff ≈ 0.016 (about 0.3 to 0.4 times the monocable value at 6 to 7.5 m/s). It is a back-calculation under my assumptions, not a measurement.

**Bus, Sioux Area Metro RY2025.** Model with default unit costs: operations 62.6 × 48,266 h = 3.02 M; vehicle maintenance 2.47 × 543,914 = 1.34 M; facility maintenance 1.61 × 543,914 = 0.88 M; fuel 0.38 M; direct 5.62 M; overhead 29.9 % = 1.68 M; total **7.30 M USD** = NTD 7.296 M (by construction). Capital not in NTD: 18 peak buses × 1.2 = 21.6 buses × 456,000 × AF(12) 0.0928 = 0.91 M USD/year = **2.5 k USD/day**.

**Comparison point.** NTD cost per revenue hour 151 USD; cable car (Bonn-like) operating cost per cabin-hour about 8.0 USD (4.72 M ÷ (95 × 17 × 365)). Only meaningful when the cable car line capacity is compared with the bus capacity actually offered, not per hour.

## 2.7 Outputs to report per day

For each mode: capital, staff, maintenance, insurance (cable car), energy (kWh and USD), overhead, total; per passenger, per passenger-km, per vehicle-km or cabin-km; energy per passenger-km. Report `status` shares: the fraction of the total that rests on unsourced parameters, so the reader can see how soft the comparison is.

---

# 3. Open doubts

1. **Core German tables unread.** Standardisierte Bewertung Anhang 1 Tables B-13 (Seilbahn maintenance, energy, life-cycle emissions) and B-19 (lifetimes, maintenance rates, annuity factors), and the bus tables, could not be read. The interest rate 1.7 %, the price base 2016 and the bus rows come from search-tool extraction. **Action: read Anhang 1 (PDF, p. 12 and the Unterhaltungskosten table) and replace the derived defaults; check whether 1.7 % is real.**
2. **BMDV Leitfaden, DBU report, fops reports, Wuppertal and Bonn NKU documents unread.** They are the likely home of per-component lifetimes, staffing and maintenance rates. Chapters named in 1.8.
3. **Capex dispersion is an order of magnitude.** The Doha component benchmark gives about USD 3.3 M per km for equipment plus civil works (2020 nominal, before terminals and 20 % contingency); European urban projects give 14 to 46 M USD per km all-in (Ajaccio 14.3, Bonn 46.1 in 2026 and 21.6 for the 2019 version of the same project). Urban civil works, accessibility, planning, risk and a river crossing explain much of the gap, but a Sioux Falls tangent may sit anywhere in between. The central 20, 30, 40 M USD per km are medians of heterogeneous projects, not estimates for a specific line.
4. **No bicable data and no cabin price.** BDG defaults are interpolations. The model should not claim a cabin-level capex.
5. **Operating costs are planning estimates, not accounts.** Bonn (3.9 M€) and Wuppertal (1.6 M€) are NKU or project figures; opponents quote factors 1.5 to 2.3 higher for Wuppertal. Only Portland, London and Mi Teleférico have operating experience, and I found no accounts. Whether Bonn's 3.9 M€ includes insurance, cleaning, lift maintenance and management is not stated.
6. **Energy anchors.** Bonn's 4.5 GWh/year is a planning basis from a page that I could not open; Wuppertal's 2.2 GWh/year is a derivation from tricable data; Koblenz's 1,046 MWh is a season figure of a heavily used event line. The sourced μ values come from ski ropeways at 3 to 5 m/s. The paper's Eq. (5) as printed multiplies by η. Station auxiliaries and rope mass have no urban source. Regeneration has no source.
7. **Mixed price levels in one comparison.** The cable car defaults come from European projects (EUR, German and French construction markets); the bus defaults come from US procurement and NTD costs (purchased transport with contractor margin). Buy America rules, US labour cost and contractor margin all push the bus side up relative to European values. Decide whether the scenario should be priced as a US or a European system, or run both presets.
8. **NTD cost per hour includes the contractor.** RY2024 and RY2025 expenses are 97 % purchased transportation (Via). The functional split in RY2025 is therefore a contract allocation. The RY2022 and RY2023 cost mix (in-house) differs: operations 60 % against 47 %, administration 18 % against 23 %. Sioux Area Metro also redesigned its network (12 fixed routes to nine, per the search results) in 2024 to 2026; RY2025 revenue miles may not describe your 10-route scenario.
9. **Bus fleet vs peak.** 26 buses, 18 in peak service (spare ratio 1.44), 6 buses past their useful-life benchmark; the NTD "bus" class is 35 to 40 ft, not exactly the 12 m bus of the German sources.
10. **Currency.** CPI inflation understates construction price growth (1.307 vs 1.486 for 2016 to 2024). The choice of converting at source-year FX and inflating with US CPI is defensible but not neutral (+13 % on 2016 values if the construction index is used). Wages and maintenance labour must not be converted from Germany.
11. **Marginal utility 0.062 per USD.** It implies 16.1 USD per util. If the scenario keeps MATSim's default marginal utility of performing activities of 6 utils/h, the opportunity cost of an hour is 6 / 0.062 = 97 USD/h; a time coefficient of about 1 util/h would give 16 USD/h. Check the scenario's actual coefficients against this before comparing operator cost with user benefit.
12. **Requested academic sources not reached.** Alshalalfah/Shalaby (paywall), Weidmann, Clément-Werny (ETC 2011), Monheim, CEREMA/STRMTG numbers. Flesser and Friedrich (2022) is qualitative. If the owner has access to the ASCE and ETC texts, the capex per km and O&M tables there would be the best neutral anchor for MDG and tricable.
13. **Process.** One Browser-pane attempt to open a PDF triggered a save dialog (nothing saved by me); harness-saved PDF/CSV bytes exist in the tool-results folder; Cloudflare and CAPTCHA pages were not bypassed (1.0).
