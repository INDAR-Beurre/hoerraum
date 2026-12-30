# Hörraum

[English](README.md) · **Deutsch**

Kostenlose Android-App für F.A.Z.-Podcasts, FAZ+ und eigene RSS-Feeds. Ohne eigenes Konto und ohne eigenen Server.

<a href="https://xbeurre.github.io/hoerraum/#film-ton"><img src="docs/hoerraum-showcase.webp" alt="Hörraum in 30 Sekunden: Startseite, Player mit Glas-Bedienung, Fortschrittsregler, eine Farbe für jede Sendung, Voice Boost und Mediathek" width="100%"></a>
<p align="center"><a href="https://xbeurre.github.io/hoerraum/#film-ton">▶ Mit Ton ansehen</a></p>

**[APK herunterladen](https://github.com/xBeurre/hoerraum/releases/latest)** · Android 8 oder neuer · [Website](https://xbeurre.github.io/hoerraum/)

- Neue Folgen auf einen Blick, einzeln oder alle zusammen zum Offline-Hören
- Shownotes und Transkripte zum Mitlesen, soweit die Sendung sie anbietet
- Voice Boost, Tempo, Schlaftimer, Zeitmarken und Warteschlange
- Nest, Fernseher und andere Lautsprecher über Google Cast
- Android Auto mit großen Covern, für breite, kleine und hochkante Displays
- FAZ+ mit deinem bestehenden Abo, direkt über FAZ.NET
- Abos, Downloads und Verlauf bleiben auf deinem Gerät
- In 30 Sprachen, auf dem Handy und im Auto

Hörraum ist ein unabhängiges Projekt ohne Verbindung zur F.A.Z. Fehler und Wünsche gern als [Issue](https://github.com/xBeurre/hoerraum/issues).

| Heute | Suche | Player |
| --- | --- | --- |
| [<img src="docs/screenshots/01-heute.png" alt="Startseite mit der neuesten Folge" width="232">](docs/screenshots/01-heute.png) | [<img src="docs/screenshots/02-suche.png" alt="Suche und Cover der Sendungen" width="232">](docs/screenshots/02-suche.png) | [<img src="docs/screenshots/07-player.png" alt="Player mit Tempo, Schlaftimer und Transkript" width="232">](docs/screenshots/07-player.png) |

[Version 3.0](https://github.com/xBeurre/hoerraum/releases/tag/v3.0) · [Alle Screenshots](docs/screenshots/README.md)

## Sprachen

Hörraum spricht die Sprache des Handys. Es gibt sie auf Deutsch, Englisch, Französisch, Spanisch, Italienisch, Portugiesisch, Niederländisch, Polnisch, Tschechisch, Türkisch, Schwedisch, Dänisch, Norwegisch, Finnisch, Ungarisch, Rumänisch, Bulgarisch, Griechisch, Kroatisch, Slowakisch, Ukrainisch, Russisch, Serbisch, Hindi, Vietnamesisch, Japanisch, Koreanisch, vereinfachtem und traditionellem Chinesisch und Indonesisch. Bei allen anderen Sprachen erscheint Englisch. Datum, Komma und Mehrzahl richten sich danach.

Ab Android 13 kannst du nur für Hörraum eine andere Sprache wählen: **Einstellungen → Sprache** in der App. Titel, Shownotes und Transkripte bleiben in der Sprache des Podcasts.

Die Texte stehen in `app/src/main/res/values*/strings.xml`. Verbesserungen von Muttersprachlern sind willkommen.

## Bedienung

**Heute** zeigt zuerst die laufende Folge, die Sendungen und die neuesten Folgen. Halte eine Folge gedrückt, um mehr zu sehen. Zieh die Seite nach unten, um nach neuen Folgen zu suchen. Ist eine Quelle nicht erreichbar, bleiben die gespeicherten Folgen da.

Der Mini-Player wächst unter deinem Finger zum großen Player. Tippe oder zieh oben am Griff, um ihn wieder zu schließen.

Wisch eine Folge nach rechts, um sie als gehört zu markieren, und nach links für ungehört. **Rückgängig** nimmt das zurück. Unter **Einstellungen → Wischgesten** legst du beide Richtungen selbst fest. **Ältere automatisch als gehört** lässt je Sendung nur die zwei neuesten Folgen offen.

## Aussehen

- **Glas:** Bedienelemente aus Glas, die brechen und verwischen, was hinter ihnen liegt. **Einstellungen → Glas** regelt Deckkraft, Brechung, Unschärfe und Farbsaum oder schaltet den Effekt aus. Die Brechung braucht Android 13.
- **Farben:** nach dem **Cover** der Sendung, nach dem **Telefon** (ab Android 12) oder eine **eigene** Farbe.
- **Player:** **Glas** oder **Klassisch**.
- **Vibration:** aus, sanft, mittel oder stark.

## Lautsprecher

Der Knopf oben rechts im Player zeigt die Google-Cast-Geräte im selben WLAN, etwa Nest Audio, Nest Hub und Fernseher. Ein Tipp, und die Folge läuft dort an derselben Stelle weiter. Danach stehen die Geräte auch in Androids eigenem Player: Benachrichtigung öffnen, auf den Ausgabe-Knopf tippen, Lautsprecher wählen. Eigene Aufnahmen und Folgen, die nur im FAZ+ Player laufen, bleiben auf dem Handy.

Das Google Cast SDK [meldet Nutzungsdaten an Google](https://developers.google.com/cast/docs/android_sender/data_disclosure) und lässt sich dabei nicht abschalten. Hörraum schaltet es deshalb erst ein, wenn du zum ersten Mal auf den Knopf tippst.

## Im Auto

[<img src="docs/screenshots/car/01-heute.png" alt="Startseite auf dem Display im Auto" width="49%">](docs/screenshots/car/01-heute.png) [<img src="docs/screenshots/car/03-player.png" alt="Player auf dem Display im Auto" width="49%">](docs/screenshots/car/03-player.png)

In Android Auto findest du **Heute**, **Sendungen**, **Mediathek** und **Suche**. Angefangene Folgen stehen oben, der Fortschritt liegt auf dem Cover. Darunter kommt, was neu und noch nicht gehört ist. Auf breiten Displays stehen die Reiter neben der Seite, auf hohen darüber, und flache Displays bekommen kleinere Cover. Sprachbefehle wie „Spiel Frühdenker“ gehen auch.

Die großen Cover brauchen ein aktuelles Android Auto. Ältere Versionen zeigen dieselben Seiten als einfache Listen. Mit **Einstellungen → Große Cover im Auto** wechselst du von Hand dorthin.

Android Auto versteckt Apps, die nicht aus dem Play Store kommen. Tippe in den Einstellungen von Android Auto mehrmals auf die Versionsnummer, öffne über das Menü oben rechts die Entwicklereinstellungen und schalte **Unbekannte Quellen** ein.

## Eigene Podcasts

Öffne **Mediathek → RSS-Feed**, füge einen öffentlichen oder persönlichen HTTPS-Feed ein und tippe auf **Abonnieren**. Ein persönlicher Link enthält einen Zugangsschlüssel, gib ihn nicht weiter. Hörraum speichert ihn nur auf deinem Gerät.

## Downloads und Shownotes

Der Pfeil lädt eine einzelne Folge, **Alle herunterladen** die ganze Liste, auch über mobile Daten. Unter **Mediathek → Downloads** siehst du den Stand, brichst ab oder löschst. Dein Hörstand bleibt beim Löschen erhalten.

Die **Shownotes** findest du im Player und wenn du eine Folge gedrückt hältst. Eine Zeitangabe am Zeilenanfang springt zu dieser Stelle.

## Voice Boost

Voice Boost macht Stimmen deutlicher: weniger Brummen, gleichmäßigere Lautstärke, weichere Spitzen. Du schaltest es beim Tempo im Player oder in den Einstellungen ein. Die Audiodatei selbst bleibt unverändert. Der FAZ+ Player nutzt seine eigene Tonausgabe.

## Neue Folgen

Etwa alle vier Stunden sucht Hörraum im Hintergrund nach neuen Folgen. Eine Benachrichtigung gibt es nur für Sendungen, die du abonniert hast. **Einstellungen → Neue Folgen melden** schaltet sie aus.

## FAZ+

Melde dich auf der Seite **FAZ+** über das Konto-Symbol an und tippe auf **Fertig**. Hörraum prüft, ob dein Konto Zugang hat. Anmeldung und Ton laufen über FAZ.NET, die Sitzung bleibt auf deinem Gerät. Läuft sie ab, erscheint die Anmeldeseite wieder in der App.

## Mehr

Technische Einzelheiten, der Aufbau des Quelltexts und die Bauanleitung stehen im [englischen README](README.md#build-locally).

## Lizenz

Der eigene Code von Hörraum steht unter der [Apache License 2.0](LICENSE). Für mitgelieferte Bestandteile gelten die [dort genannten Lizenzen](licenses/NOTICE.txt). Namen, Podcast-Titel, Cover, Ton und Transkripte der F.A.Z. sind davon ausgenommen, auch die Cover in den Screenshots. Sie gehören den jeweiligen Rechteinhabern.
