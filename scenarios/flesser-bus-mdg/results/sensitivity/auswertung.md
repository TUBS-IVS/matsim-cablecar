# Wie empfindlich ist die Gondelbelegung gegenüber den drei Modellparametern?

Bei 225 Umsteigern je Metro und fünf Minuten Takt entsteht der größte Unterschied im unteren Bereich des Schlangendrucks β. Schon bei β = 0,2 war in allen fünf Läufen die Schlange vor jeder weiteren Metro abgebaut. Die Stärke des Effekts hängt davon ab, wie viele Menschen gleichzeitig eintreffen und wie bereitwillig sie eine volle Kabine akzeptieren.

[Alle zwölf Abbildungen als PDF](sensitivitaet.pdf) · [243 Parameterkombinationen und Betriebsfälle mit Ergebnissen](cells.csv) · [Effekte in Minuten, Personen und Prozentpunkten](paired-effects.csv)

## Was ändert sich gegenüber der Treppenregel?

Bei der Metro im Fünf-Minuten-Takt ergeben die Treppenregel und das aktuelle Druckmodell fast die gleiche Wartezeit. Die Verteilung der Belegung unterscheidet sich dennoch. Im Druckmodell sind rund zehn Prozentpunkte mehr der besetzten Gondeln voll. Beim Bus bleibt unter der Treppenregel in diesem Takt jede besetzte Kabine unter acht Personen.

| Zubringer alle 5 min | Treppenregel | Zufall ohne Druck | Zufall mit Standarddruck |
|---|---:|---:|---:|
| Bus, Anteil voller besetzter Kabinen | 0,0 % | 9,1 % | 18,9 % |
| BRT, Anteil voller besetzter Kabinen | 40,0 % | 13,8 % | 62,0 % |
| Metro, Anteil voller besetzter Kabinen | 79,7 % | 19,4 % | 89,6 % |

![Wartezeiten und volle Kabinen bei allen neun Fahrplänen](betriebsvergleich.png)

Auch das Ausweichen auf eine andere Kabine reagiert auf Druck. Bei der Metro mit fünf Minuten Takt sinkt der Anteil der persönlich nachgewiesenen Fälle von **16,38 %** der Umsteiger bei β = 0 über **0,50 %** bei β = 1,4 auf **0,09 %** bei β = 2,8. Beim Bus sind es **10,67 %, 5,42 % und 2,33 %**, beim BRT **14,67 %, 1,80 % und 0,40 %**. Pro Kabine gemessen ergibt sich ein anderes Bild. Beim Bus fahren selbst unter Standarddruck 33 % der besetzten Gondeln mit freien Plätzen ab, während noch Menschen auf den Beginn ihres Einstiegs warten. [Abfahrten und personenbezogenes Ausweichen](einstieg.png)

## Erreicht der Anteil voller Kabinen 100 Prozent?

Im Fünf-Minuten-Takt erreicht keiner der drei Zubringer die 100-Prozent-Linie. 60 ergänzende Läufe variieren β von 5,6 bis 320 bei α = 2,6 und γ = 4. Am oberen Ende sind durchschnittlich **38,7 %** der besetzten Kabinen beim Bus voll, **67,6 %** beim BRT und **91,9 %** bei der Metro. Bei β = 320 akzeptiert jede Person mit mindestens einem Wartenden hinter sich einen freien Platz. Für die letzte Person ist der Druckterm null. Dazu kommen die begrenzten und überlappenden Einstiegszeiten. In allen 60 Läufen war die Schlange vor dem nächsten Zubringer abgebaut. [Zusatzläufe mit Belegungszahlen](pressure-limit.csv) · [Grafik bis zur Sättigung](../../../../docs/img/boarding-occupancy.png)

## Wo entsteht Rückstau?

Die folgende Auswertung hält die Grundbereitschaft α bei 2,6 und die Abneigung gegen volle Kabinen γ bei 4. Das 95. Perzentil ist die Zeit, innerhalb derer 95 % der Fahrgäste mit dem Einstieg beginnen. Angegeben ist der Mittelwert der fünf laufweisen Perzentile. Nach der ersten Ankunft gibt es je Lauf elf weitere Metro-Ankünfte, insgesamt also 55 Gelegenheiten für eine Restschlange.

| Schlangendruck β | Wartezeit am 95. Perzentil | Weitere Metro-Ankünfte mit Restschlange |
|---:|---:|---:|
| 0 | 16,14 min | 55 von 55 |
| 0,025 | 7,21 min | 55 von 55 |
| 0,05 | 5,21 min | 50 von 55 |
| 0,10 | 4,34 min | 2 von 55 |
| 0,20 | 3,88 min | 0 von 55 |
| 0,70 | 3,51 min | 0 von 55 |
| 2,80 | 3,41 min | 0 von 55 |

Die Beobachtungen grenzen den Übergang für diese Nachfrage und diese fünf Zufallsstarts ein. Bei β = 0,025 blieb die Schlange bis zum nächsten Zug stets bestehen, obwohl die Wartezeit bereits deutlich sank. Bei β = 0,10 betraf der Rückstau nur einen der fünf Läufe und umfasste höchstens neun Personen. Jenseits von β = 0,2 konnte stärkerer Druck weiterhin die Wartezeit innerhalb einer Ankunftswelle verkürzen.

![Wartezeit und Rückstau der Metro für neun Druckwerte](metro-druck.png)

## Wie greifen Grundbereitschaft und Abneigung gegen Fülle ineinander?

Bei der fünfminütigen Metro und β = 0 ergaben die neun Kombinationen von α und γ Wartezeiten am 95. Perzentil zwischen **4,08 und 56,55 Minuten**. Bei β = 1,4 lagen dieselben neun Kombinationen zwischen **3,41 und 3,50 Minuten**. Eine lange Schlange kann im Modell so viel Druck ausüben, dass sehr unterschiedliche Einstellungen für den Komfort nahezu dieselbe Wartezeit erzeugen.

Dabei ist der letzte Sitzplatz allein mehrdeutig. Wenn α und γ gemeinsam um jeweils eins steigen, vom Paar 1,6 und 3 über 2,6 und 4 auf 3,6 und 5, ergeben sich bei β = 0 jedes Mal rund 20 % Annahmewahrscheinlichkeit für Platz acht. Für die früheren Plätze unterscheiden sich die Annahmewahrscheinlichkeiten. Entsprechend liegen die beobachteten Wartezeiten bei **25,15**, **16,14** und **10,63 Minuten**. Wer α und γ an einer Station schätzen möchte, braucht also Beobachtungen bei mehreren Belegungsständen.

![Wahrscheinlichkeit je Platz und Verteilung der tatsächlichen Abfahrtsbelegung](platzverteilung.png)

## Welcher Parameter zählt in welchem Betrieb?

Bei fünf Minuten Takt erklärt β für sich genommen **44 %** der Streuung der 27 Wartezeitmittel beim Bus, **61 %** beim BRT und **43 %** bei der Metro. Beim Bus trägt α fast ebenso viel bei wie β. Bei der Metro ist entscheidend, welche Werte gleichzeitig gelten. Rund 39 % ihrer Streuung entfallen auf Wechselwirkungen, vor allem auf α mit β (27 Prozentpunkte) und β mit γ (9 Prozentpunkte). Bei α = 2,6 und γ = 4 senkt der Wechsel von β = 0 auf β = 2,8 die Metro-Wartezeit am 95. Perzentil je nach gepaartem Zufallsstart um 10,25 bis 14,16 Minuten. [Parameter und Wechselwirkungen in allen neun Betriebsfällen](einfluss.png)

| Zubringer alle 5 min | Spanne des Wartezeit-P95 über die 27 Variantenmittel | Volle besetzte Kabinen | Anteil an der P95-Streuung durch α / β / γ / Wechselwirkungen |
|---|---:|---:|---:|
| Bus | 11–46 s | 2–36 % | 37 / 44 / 8 / 11 % |
| BRT | 39–125 s | 3–72 % | 15 / 61 / 4 / 20 % |
| Metro | 3,41–56,55 min | 4–92 % | 14 / 43 / 4 / 39 % |

Der Takt verändert vor allem den ungünstigen Metrofall. Die längste Varianten-Wartezeit am 95. Perzentil steigt von **9,61 Minuten** bei zehn Minuten Takt auf **22,56 Minuten** bei siebeneinhalb und **56,55 Minuten** bei fünf Minuten. Bei Bus und BRT räumte die Schlange in allen untersuchten Einstellungen vor dem jeweils nächsten Zubringer. [Fünf-Minuten-Takt](wartezeit-5min.png) · [Siebeneinhalb-Minuten-Takt](wartezeit-7.5min.png) · [Zehn-Minuten-Takt](wartezeit-10min.png)

## Was wurde verglichen?

Die Achtergondel fährt alle acht Sekunden. Pro Zubringer kommen zeitgleich 20 Menschen im Busfall, 50 im BRT-Fall und 225 im Metrofall. Die Anzahl je Fahrzeug bleibt bei fünf, siebeneinhalb und zehn Minuten Takt gleich. Ein kürzerer Takt erhöht dadurch auch die Nachfrage pro Stunde.

Das vollständige Raster umfasst α ∈ {1,6 / 2,6 / 3,6}, β ∈ {0 / 1,4 / 2,8} und γ ∈ {3 / 4 / 5}. Es gibt pro Betriebsfall 27 Varianten mit je fünf gepaarten Zufallsstarts und eine deterministische Treppenregel. Sechs zusätzliche β-Werte untersuchen die Metro im Fünf-Minuten-Takt. Die Parameterbereiche und Umsteigerzahlen sind Szenarioannahmen. Die fünf Zufallsstarts zeigen die Streuung bei identischen Fahrplänen. Schwankungen der Nachfrage, Verspätungen und unterschiedliche Gehzeiten wurden hier nicht variiert.

Insgesamt umfassen die Vergleiche **1.254 Läufe mit 1.124.120 abgeschlossenen Umstiegen**. Darunter sind 99 wiederverwendete Läufe aus der bestehenden Testbench. Die Kennzahlen dieser Läufe stimmen mit der ursprünglichen Auswertung überein. Für jede Simulation wurden die tatsächlichen Parameter, der Fahrplan, alle Einstiege und Ausstiege, die Warteschlangenbilanz und die Kabinenkapazität geprüft. Die Belegung aus den Abfahrtsereignissen summiert sich in jedem Lauf wieder zur vollständigen Fahrgastzahl.

Für den Anteil voller Kabinen zählen alle besetzten Abfahrten bis zum letzten Einstieg. Freie Plätze trotz Schlange werden aus den Einstiegszeiten rekonstruiert. Wer bei Abfahrt bereits in einer parallel geöffneten Kabine mit dem Einstieg begonnen hat, zählt dabei als bedient. Nachgewiesenes Ausweichen erfordert ein personenbezogenes Zurückstellen wegen der Belegungsregel und den Einstieg derselben Person in eine andere Kabine. Es bildet eine Untergrenze.

Die Effekte in der CSV vergleichen zwei Parameterwerte zunächst innerhalb desselben Zufallsstarts. Sie sind einmal für die beiden anderen Parameter bei Standardwerten und einmal gemittelt über deren neun Kombinationen angegeben. Die Varianzanteile zerlegen die Streuung der 27 Variantenmittel eines Betriebsfalls in die drei Haupteffekte, drei paarweise Interaktionen und eine Dreifachinteraktion. Alle 27 Kombinationen erhalten gleiches Gewicht. Minimum und Maximum über fünf Zufallsstarts beschreiben die beobachtete Spannweite. [NIST zu faktoriellen Versuchen und Interaktionen](https://www.itl.nist.gov/div898/handbook/pri/section4/pri43.htm) · [Alle Varianzanteile](variance.csv) · [Einzelläufe samt Belegung von 1 bis 8 Personen](runs.csv) · [Zusätzliche Metro-Läufe](metro-detail.csv) · [Versuchsaufbau und Startbefehle](../../README.md#sensitivity-of-stochastic-boarding)
