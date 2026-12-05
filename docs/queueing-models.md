# Warteschlangenmodelle der Gondelstation

Wer vorne steht, bekommt als Erstes die Gelegenheit einzusteigen. Ob diese Person den letzten freien Platz nimmt, hängt von der eingestellten Einstiegsregel ab. Im stochastischen Modell kann eine Achtergondel auch dann voll werden, wenn hinter der letzten Person niemand mehr wartet. Je länger die Schlange hinter ihr ist, desto wahrscheinlicher wird das Teilen der Kabine.

[Documentation index](README.md) · [Konfigurationsbeispiele](../README.md#configure-stochastic-sharing) · [Sensitivitätsanalyse für Bus, BRT und Metro](../README.md#how-sensitive-are-the-results)

## Eine Schlange für mehrere Kabinen

An jeder Station gibt es pro Fahrtrichtung eine gemeinsame Schlange in Ankunftsreihenfolge (FIFO). Jede Kabine hat einen eigenen Einstiegskanal, der jeweils eine Person bedient. Stehen zwei Kabinen gleichzeitig offen, kann in beide parallel eingestiegen werden.

Für Person $i$ seien $a_i$ der Zeitpunkt des Eintritts in die Schlange, $s_i$ der Zeitpunkt des Einstiegsbeginns und $d_i$ die Einstiegsdauer, jeweils in Sekunden. Bis zum Einstiegsbeginn zählt die Person als wartend. Daraus ergeben sich ihre Wartezeit und die Zahl der gleichzeitig Wartenden.

$$
w_i=s_i-a_i, \qquad W(t)=\sum_i \mathbf{1}\{a_i\le t<s_i\}.
$$

Beispiel: 50 Personen kommen gleichzeitig an, zwei beginnen sofort mit dem Einstieg. Nach diesen beiden Starts stehen noch 48 in der Schlange. Für die Entscheidung über den **ersten** Einstieg standen 49 hinter der vordersten Person. Die Kurve der Wartenden und der Druck am Einstieg können deshalb zum selben Zeitstempel unterschiedliche Werte zeigen.

Die Simulation kann eine Person ab dem Zeitpunkt berücksichtigen, zu dem eine Kabine am Halt sie erstmals als wartend erfasst. Für die Einstiegsentscheidung bezeichnet $W_{\rm obs}$ die Zahl der zu diesem Entscheidungszeitpunkt erfassten Personen, deren Einstieg noch aussteht, einschließlich der vordersten Person. Bei einer begrenzten Wartefläche zählen auch die draußen Wartenden zum Druck. Ihr Weg zum Einstieg kann den frühesten Start verzögern. [Warteflächen und Gehzeit](model.md#waiting-area-limit)

Ein Einstieg braucht einen freien Platz und muss **vollständig** vor oder beim Schließen der Kabine enden. Für Kabine $v$ mit Einstiegsschluss $c_v$ muss also $s_i+d_i\le c_v$ gelten. Der früheste Start berücksichtigt die Türöffnung, den freien Kanal nach vorherigen Vorgängen, die Gehzeit, den vorherigen Einstiegsbeginn an der Station und die Einstiegsregel. Unter den geeigneten Kabinen erhält die Person diejenige mit dem frühesten möglichen Start. Bei Gleichstand entscheidet der frühere Einstiegsschluss, danach die Fahrzeug-ID. Passt die vorderste Person in keine Kabine, behalten alle ihren Platz in der Schlange. [Bedienung paralleler Kabinen](model.md#parallel-boarding)

## Vier Einstellungen und ihre Konfiguration

| Einstellung | Entscheidung bei freiem Platz und genügend Zeit | Aktivierung |
|---|---|---|
| Nur Kapazität (Standard) | Die vorderste Person steigt ein. | Beide Sharing-Einstellungen weglassen. |
| Treppenregel | Die aktuelle Belegung muss unter der erlaubten Belegung $L(q)$ liegen. | In `cablecar.xml` eine `sharingRule` definieren und ihre ID am einsteigenden Routenhalt referenzieren. |
| Stochastisch ohne Druck | Wie weit die Kabine gefüllt wird, variiert von Besuch zu Besuch. Die Länge der Schlange beeinflusst die Akzeptanz eines Platzes nicht. | In der MATSim-`config.xml` im Modul `cablecar` den Parametersatz `stochasticSharing` mit `beta=0` setzen. |
| Stochastisch mit Druck | Je mehr Menschen hinter der vordersten Person warten, desto eher wird ein weiterer Platz akzeptiert. | Gleicher Parametersatz mit `beta` größer null. |

Eine lokale Treppenregel hat am jeweiligen Halt Vorrang vor dem globalen stochastischen Modell. Die Regeln bilden das gemeinsame Nutzen einer Kabine ab. Einzelne Reisegruppen haben im Modell keine eigene Identität. [XML der Treppenregel](configuration.md#sharing-rule-element) · [XML der stochastischen Regel](configuration.md#parameter-set-stochasticsharing)

### Wie die Treppenregel zählt

Seien $C$ die Kabinenkapazität und $b_v$ die Zahl der Personen, die bei diesem Besuch bereits mit dem Einstieg in diese Kabine begonnen haben. Die Regel zählt $q=W_{\rm obs}+b_v$. Steigt jemand aus der Schlange ein, wechselt er in dieser Summe nur die Seite. Durchfahrende Fahrgäste zählen zur aktuellen Belegung $n$, tragen aber nichts zu $q$ bei.

Mit der Grundbelegung $g$ (`partySize`), der unteren Schwelle $q_a$ (`aloneUpToQueue`) und der oberen Schwelle $q_f$ (`fullFromQueue`) lautet die zulässige Belegung

$$
L(q)=
\begin{cases}
g & q\le q_a,\\
g+\left\lfloor (C-g)\dfrac{q-q_a}{q_f-q_a}\right\rfloor & q_a<q<q_f,\\
C & q\ge q_f.
\end{cases}
$$

Die vorderste Person darf einsteigen, wenn $n<L(q)$. Für acht Plätze, $g=2$, $q_a=5$ und $q_f=20$ ergibt sich bei 16 Personen eine Grenze von $2+\lfloor 6\cdot 11/15\rfloor=6$. Kommen vor Einstiegsschluss vier weitere Personen hinzu, steigt die Grenze auf acht. [Implementierung der Belegungsgrenze](../src/main/java/org/matsim/contrib/cablecar/qsim/FillLimit.java)

### Wie der stochastische Druck wirkt

Hier zählt die Schlange **hinter** der Person, die gerade einsteigen möchte: $Q=W_{\rm obs}-1$. Wer mit dem Einstieg begonnen hat, trägt keinen Druck mehr bei. Durchfahrende Fahrgäste und bereits belegte oder für einen laufenden Einstieg beanspruchte Plätze zählen zur Belegung $n$. Bei einer Stichprobensimulation zählen die modellierten Begleitpersonen wie Fahrgäste. [Begleitpersonen im Modell](model.md#samples-below-100-)

Für $1\le n<C$ errechnet sich die Akzeptanz des nächsten Platzes über Kabinenbesuche hinweg als

$$
F(Q)=\beta\,\frac{Q}{C}, \qquad
z=\alpha+F(Q)-\gamma\,\frac{n}{C-1}, \qquad
P(n,Q)=\frac{1}{1+\exp(-z)}.
$$

| Größe | Bedeutung am Einstieg |
|---|---|
| $\alpha$ | Grundbereitschaft zum Teilen. Ein höherer Wert erhöht die Akzeptanz für alle weiteren Plätze. |
| $\beta$ | Stärke des Schlangendrucks. Eine zusätzliche Person hinter der vordersten erhöht $z$ um $\beta/C$. Eine ganze Kabinenladung Wartender erhöht $z$ um $\beta$. |
| $\gamma$ | Einfluss der Enge. Beim letzten freien Platz ist $n=C-1$, sodass der volle Wert $\gamma$ abgezogen wird. |

$F$ ist der additive Schlangendruck auf der Log-Odds-Skala. Das Verhältnis $P/(1-P)$ wird mit jeder zusätzlichen Person hinter der vordersten um den Faktor $\exp(\beta/C)$ größer. Die logistische Funktion übersetzt das Ergebnis in eine Wahrscheinlichkeit. Bei $z=0$ beträgt sie genau 50 %. Der erste Platz einer leeren Kabine ist immer akzeptabel. Das gilt auch bei $C=1$. Eine volle Kabine nimmt keine weitere Person auf.

**Was wird ausgelost?** Jeder Kabinenbesuch erhält eine einzige gleichverteilte Zufallszahl $U_v$ zwischen 0 und 1. Der Platz ist akzeptabel, wenn $U_v<P(n,Q)$. Dieselbe Zahl gilt für alle Plätze und für erneute Entscheidungen bei diesem Besuch. Seed, Fahrzeug, Station und planmäßige Ankunft bestimmen die Ziehung. $\alpha$ ist ein fester Konfigurationswert für alle Personen. Neue Wartende können bei positivem $\beta$ die Akzeptanz über die bereits gezogene Schwelle heben, solange das Einstiegsfenster reicht. [Berechnung der Akzeptanz](../src/main/java/org/matsim/contrib/cablecar/config/StochasticSharing.java) · [Entscheidung beim Kabinenbesuch](../src/main/java/org/matsim/contrib/cablecar/qsim/CablecarStopService.java)

## Rechenbeispiel mit acht Plätzen

Das mitgelieferte BRT-Beispiel setzt $\alpha=2{,}6$, $\beta=1{,}4$ und $\gamma=4$. Bei sieben besetzten Plätzen vereinfacht sich die Gleichung zu $z=-1{,}4+1{,}4\,Q/8$. Stehen hinter der vordersten Person acht weitere, ist $z=0$. Der letzte Platz ist bei der Hälfte der möglichen Besuchsziehungen akzeptabel. Für die eingebaute Einstellung $\beta=2{,}8$ reichen dafür schon vier Personen hinter der vordersten. Diese Koeffizienten sind Szenarioannahmen. [BRT-Beispielkonfiguration](../src/main/resources/cablecar/examples/grouping-brt/config.xml)

Wie oft fährt nun eine **ganze** Kabine voll ab? Betrachten wir eine einzelne leere Achtergondel. Alle $m$ Personen warten bereits, es kommt niemand hinzu, der Einstieg hat genügend Zeit und keine andere Kabine bedient die Schlange. Vor Platz $k$ sind $k-1$ Plätze belegt und $m-k$ Personen stehen hinter der vordersten. Jeder weitere Platz ist unter diesen Bedingungen höchstens so leicht zu akzeptieren wie der vorherige. Da dieselbe Ziehung für alle Plätze gilt, reicht es für eine volle Kabine, die Schwelle für **Platz acht** zu unterschreiten.

| Anfangs wartend $m$ | Hinter der Person für Platz acht $Q$ | Nur Kapazität, Belegung | Treppenregel, Belegung | Voll bei $\beta=0$ | Voll bei $\beta=1{,}4$ | Voll bei $\beta=2{,}8$ |
|---:|---:|---:|---:|---:|---:|---:|
| 8 | 0 | 8 | 3 | 19,8 % | 19,8 % | 19,8 % |
| 16 | 8 | 8 | 6 | 19,8 % | 50,0 % | 80,2 % |
| 24 | 16 | 8 | 8 | 19,8 % | 80,2 % | 98,5 % |

**Und bei einer 60er-Gondel?** Für den letzten Platz ist $n/(C-1)=1$ bei jeder Kabinengröße. Warten anfangs genau 60 Menschen an der leeren 60er-Gondel, steht hinter der Person für den letzten Platz niemand mehr. Unter denselben Bedingungen beträgt die Chance auf eine volle Kabine ebenfalls 19,8 %. Für 50 % muss bei den BRT-Koeffizienten $Q/C=1$ gelten. Dafür braucht es anfangs 120 Wartende, sodass beim letzten Platz noch 60 hinter der vordersten Person stehen.

Für eine gewünschte Akzeptanz $p$ mit $0<p<1$ lässt sich die nötige Schlange auch direkt berechnen. Beim letzten freien Platz und $\beta>0$ muss $\alpha+\beta Q/C-\gamma$ mindestens $\ln(p/(1-p))$ erreichen. Auf ganze Personen aufgerundet ergibt das

$$
Q_{\min}=\max\left(0,\left\lceil\frac{C}{\beta}
\left[\ln\left(\frac{p}{1-p}\right)-\alpha+\gamma\right]\right\rceil\right).
$$

Für mindestens 80 % beim letzten Platz einer Achtergondel braucht es mit den BRT-Koeffizienten demnach 16 Menschen **hinter** der vordersten Person. Bei $\beta=0$ bleibt die Akzeptanz des letzten Platzes für jede Schlangenlänge gleich.

So lässt sich auch die Verteilung der **Teilbelegungen** berechnen. Für mindestens eine wartende Person sei $K=\min(m,C)$ die maximal erreichbare Belegung. Setze $p_1=1$, $p_k=P(k-1,m-k)$ für $2\le k\le K$ und $p_{K+1}=0$. Für die Zahl $N$ der Fahrgäste bei Abfahrt folgt aus der gemeinsamen Ziehung

$$
\Pr(N\ge k)=p_k,\qquad
\Pr(N=k)=p_k-p_{k+1}\quad (1\le k\le K),\qquad
\mathbb{E}[N]=\sum_{k=1}^{K}p_k.
$$

Damit lässt sich die Frage nach 100 % präzise beantworten. **Einzelne Kabinen können schon bei $Q=0$ voll abfahren.** Bei endlichen Koeffizienten und endlichem $Q$ liegt die theoretische Akzeptanz eines weiteren Platzes unter 100 %. In einer endlichen Stichprobe können trotzdem alle beobachteten Kabinen voll sein. Im laufenden Betrieb hängen die tatsächlich erreichten Belegungen zusätzlich von Ankunftswellen, parallelen Kabinen und der verfügbaren Einstiegszeit ab.

## Was im Stundenlauf in Valley passiert

[![BRT-Beispiel in Valley von 07:30 bis 08:30 Uhr. Untereinander stehen die Wartenden, der Druck bei Einstiegsbeginn und die Belegung jeder abfahrenden Gondel.](img/grouping-hour.png)](img/grouping-hour.png)

Im Lauf mit Seed 4711 bringen zwölf BRT-Fahrzeuge jeweils 50 Personen. Beim ersten Einstieg der ersten Welle ist $Q=49$ und der Druckterm beträgt $1{,}4\cdot49/8=8{,}575$. Die gelben Punkte zeigen diesen Term jeweils bei einem tatsächlichen Einstiegsbeginn. Magenta zeigt die Belegung bei Abfahrt. Zwischen den Bussen fährt die Gondelbahn weiter.

| Kennzahl von 07:30 bis vor 08:30 Uhr | Berechnung | Ergebnis |
|---|---|---:|
| Volle unter den besetzten Abfahrten | 50 volle / 95 besetzte Kabinen | 52,6 % |
| Volle unter allen Abfahrten | 50 volle / 450 abgefahrene Kabinen | 11,1 % |
| Nutzung aller angebotenen Plätze | 600 Fahrgäste / (450 Kabinen × 8 Plätze) | 16,7 % |

Die erste Zahl beantwortet „Wie oft wird eine genutzte Gondel voll?“, die letzte „Wie viel der angebotenen Kapazität wird gebraucht?“. Die 600 Personen warten im Mittel **18,4 s** bis zum Einstiegsbeginn, das 95. Perzentil beträgt **42,5 s**. Wie sich diese Werte mit anderen Zubringern, Takten und Koeffizienten verschieben, zeigt die Sensitivitätsanalyse. [Stundenlauf reproduzieren](visualization.md#one-hour-at-valley) · [Vergleich der Einstellungen](../README.md#how-sensitive-are-the-results)
