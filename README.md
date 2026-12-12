# BetterJobs v0.2.1

In BetterJobs wählen Spieler bis zu zwei Berufe gleichzeitig. Beim Arbeiten sammeln sie Erfahrung und steigen bis Level 50 auf. Mit jedem Level steigt der Lohn. EconomySystem schreibt ihn automatisch gut.

Zur Wahl stehen Holzfäller, Bergarbeiter, Landwirt, Fischer, Jäger, Tierzüchter, Schäfer, Entdecker und Schatzsucher. [Alle Tätigkeiten und Löhne](docs/index.html#/berufe) lassen sich im Handbuch nachschlagen.

## Einrichten

Du brauchst Paper/Purpur 26.3, Java 25, MySQL ab 8.0 und EconomySystem mit öffentlicher EconomyApi. Verwende die Paper-JAR. Folia wird nicht unterstützt.

Nach dem ersten Start die Zugangsdaten in plugins/BetterJobs/config/general.yml eintragen und den Server normal neu starten. Der MySQL-Nutzer benötigt Rechte zum Anlegen und Lesen der BetterJobs-Tabellen sowie zum Einfügen, Ändern und Löschen von Datensätzen. Bei einem Verbindungsfehler bleiben Hilfe, Jobkatalog und Diagnose verfügbar; Beitritte werden gesperrt.

## Benutzen

<!-- COMMAND-QUICKSTART -->
Mit `/betterjobs` oder `/betterjobs help [Seite]` siehst du die für deine Rechte verfügbaren Befehle. Die Verwaltung folgt `/betterjobs version`, `reload`, `diagnostics` und `update`. Ein Aufruf ohne Unterbefehl zeigt die Hilfe.
<!-- /COMMAND-QUICKSTART -->

Öffne im Spiel `/jobs menu`. Mit Linksklick trittst du bei, mit Rechtsklick verlässt du einen Beruf. Umschalt + Linksklick zeigt seine Rangliste. Die Aliase `/jobs` und `/bj` unterstützen alle Unterbefehle.

1. Mit `/jobs list` und `/jobs info miner` siehst du die Berufe und den Startlohn.
2. Tritt mit `/jobs join miner` bei und baue im Überlebensmodus zehn Erze mit Drops ab. Mit den Standardwerten erreichst du Level 2. Das nächste Erz bringt 1,05 statt 1,00.
3. In `/jobs profile` und `/jobs menu` siehst du, wie viele Aktionen dir zum Aufstieg fehlen und wie viel du danach verdienst. Deine Rangliste findest du mit `/jobs top miner`.
4. Prüfe mit `/jobs payments` deine letzten zehn Buchungen. Bei offenen Beträgen siehst du den letzten bekannten Stand und wann ein weiterer Versuch frühestens möglich ist.
5. Mit `/jobs leave miner` gibst du den Platz frei. Im Menü siehst du vor dem Wiedereinstieg dein gespeichertes Level, deine XP und den Lohn zum aktuellen Tarif.

## Betrieb und Updates

**Update von v0.2.0** · Sichere deine Daten, ersetze die Paper-JAR bei gestopptem Server und starte ihn neu. Das MySQL-Schema bleibt unverändert. Neue Texte liest BetterJobs aus der JAR, wenn sie in deiner `messages.yml` fehlen.

**Update von v0.1.0** · Stoppe alle beteiligten Server. Sichere MySQL, EconomySystem, Welten und Plugin-Daten gemeinsam. Beim Start ergänzt BetterJobs das Schema auf Version 2 und behält die Mitgliedschaften. Vorhandene `jobs.yml` bleiben unverändert. Übernimm die zusätzlichen Berufe aus der [Standarddatei](paper/src/main/resources/config/jobs.yml) und prüfe die Löhne vor dem Start. Bestehende Berufe erhalten auch ohne neue Felder XP und Geld.

Mit `/betterjobs reload` übernimmst du Jobkatalog, Limit, Texte und Update-Einstellungen. Eine geänderte Datenbankverbindung braucht einen Neustart. Ein ungültiger Reload erhält die bisherigen Werte. `/betterjobs diagnostics` prüft die Anbindungen und zählt offene Buchungen.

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

[BetterJobs v0.2.1 herunterladen](https://github.com/thelightrixx/BetterJobs/releases/tag/v0.2.1)

<!-- SHARED:readme-build -->
Zum Bauen brauchst du JDK 25 oder neuer und Python ab 3.10. Unter Windows führt `build_all_jars.bat nobump ci` alle Prüfungen aus und stellt die Ergebnisse in `dist/` bereit. Maven wird gefunden oder als Version 3.9.11 heruntergeladen. Die [Entwicklungsanleitung](docs/index.html#/projektstandard) beschreibt auch den Build unter Linux und macOS. Ein Build erhöht keine Versionsnummer.
<!-- /SHARED:readme-build -->

## Lizenz

Plugin und Quellcode: [MIT](LICENSE). Schriftlizenzen liegen unter [docs/licenses/](docs/licenses/) und sind im [Handbuch](docs/index.html#/lizenz) offline enthalten.
