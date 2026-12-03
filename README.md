# BetterJobs v0.1.0

BetterJobs ist die Grundlage für auswählbare Berufe auf Paper. Spieler können Holzfäller und Bergarbeiter nachschlagen, beitreten und sie wieder verlassen. Mitgliedschaften liegen in MySQL; standardmäßig sind zwei Jobs gleichzeitig erlaubt.

Dieser erste Stand enthält noch keine Tätigkeitswertung, Level oder Geldauszahlungen. Diese werden im nächsten Entwicklungsschritt ergänzt. Die öffentliche EconomySystem-API ist bereits angebunden.

## Einrichten

Du brauchst Paper/Purpur 26.3, Java 25, MySQL ab 8.0 und EconomySystem mit öffentlicher EconomyApi. Verwende die Paper-JAR. Folia wird nicht unterstützt.

Nach dem ersten Start die Zugangsdaten in plugins/BetterJobs/config/general.yml eintragen und den Server normal neu starten. Der MySQL-Nutzer benötigt Rechte zum Anlegen und Lesen der BetterJobs-Tabellen sowie zum Einfügen, Ändern und Löschen von Datensätzen. Bei einem Verbindungsfehler bleiben Hilfe, Jobkatalog und Diagnose verfügbar; Beitritte werden gesperrt.

## Benutzen

<!-- COMMAND-QUICKSTART -->
Mit `/betterjobs` oder `/betterjobs help [Seite]` siehst du die für deine Rechte verfügbaren Befehle. Die Verwaltung folgt `/betterjobs version`, `reload`, `diagnostics` und `update`. Ein Aufruf ohne Unterbefehl zeigt die Hilfe.
<!-- /COMMAND-QUICKSTART -->

Die Aliase /jobs und /bj verwenden dieselben Unterbefehle. Mit /jobs list siehst du die verfügbaren Berufe. /jobs join woodcutter tritt dem Holzfäller bei, /jobs join miner dem Bergarbeiter. /jobs profile zeigt die gespeicherten Mitgliedschaften; /jobs leave woodcutter beendet den Beruf.

## Betrieb und Updates

Vor einem Update MySQL und den Plugin-Datenordner gemeinsam sichern. Änderungen an Jobkatalog, Limit, Texten und Update-Einstellungen können mit /betterjobs reload übernommen werden. Eine geänderte Datenbankverbindung braucht einen Neustart. Ein ungültiger Reload erhält die bisherigen Werte.

<!-- SHARED:readme-update-note -->
Lies vor einem Update den [Changelog](docs/index.html#/changelog). [Speicherung und Sicherungen](docs/index.html#/speicher) nennt die zusammengehörigen Daten; [Betrieb und Updates](docs/index.html#/betrieb) beschreibt Vorbereitung, Neustart und Wiederherstellung.
<!-- /SHARED:readme-update-note -->

## Nachlesen

Das [Online-Handbuch](https://thelightrixx.github.io/BetterJobs/) entspricht der lokalen Datei.

<!-- SHARED:readme-help -->
Die lokale Datei [docs/index.html](docs/index.html) enthält Inhalte, Suche, Schriften und Beispiele. Sie funktioniert offline und lässt sich über den Browser drucken. Downloads und externe Referenzen brauchen eine Internetverbindung.

Direkt zu [Installation](docs/index.html#/installation), [Schnellstart](docs/index.html#/schnellstart), [Befehlen](docs/index.html#/befehle), [Berechtigungen](docs/index.html#/rechte), [Konfiguration](docs/index.html#/config-uebersicht), [Fehlerbehebung](docs/index.html#/fehlerbehebung) und [Entwicklung](docs/index.html#/projektstandard).
<!-- /SHARED:readme-help -->

## Download und eigener Build

[BetterJobs v0.1.0 herunterladen](https://github.com/thelightrixx/BetterJobs/releases/tag/v0.1.0)

<!-- SHARED:readme-build -->
Zum Bauen brauchst du JDK 25 oder neuer und Python ab 3.10. Unter Windows führt `build_all_jars.bat nobump ci` alle Prüfungen aus und stellt die Ergebnisse in `dist/` bereit. Maven wird gefunden oder als Version 3.9.11 heruntergeladen. Die [Entwicklungsanleitung](docs/index.html#/projektstandard) beschreibt auch den Build unter Linux und macOS. Ein Build erhöht keine Versionsnummer.
<!-- /SHARED:readme-build -->

## Lizenz

Plugin und Quellcode: [MIT](LICENSE). Schriftlizenzen liegen unter [docs/licenses/](docs/licenses/) und sind im [Handbuch](docs/index.html#/lizenz) offline enthalten.
