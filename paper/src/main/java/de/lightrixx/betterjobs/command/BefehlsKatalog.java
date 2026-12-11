package de.lightrixx.betterjobs.command;

import java.util.List;

/** Aus scripts/project.json erzeugt; mit sync-standard.py aktualisieren. */
public final class BefehlsKatalog {
    private BefehlsKatalog() { }
    public static final String WURZEL = "betterjobs";
    public static final List<FamilienBefehle.Eintrag> EINTRAEGE = List.of(
            new FamilienBefehle.Eintrag("help", "help [Seite]", List.of("betterjobs.help"), List.of(), false, 0, 1, List.of("help"), List.of("hilfe")),
            new FamilienBefehle.Eintrag("version", "version", List.of("betterjobs.version"), List.of(), false, 0, 0, List.of("version"), List.of()),
            new FamilienBefehle.Eintrag("menu", "menu", List.of("betterjobs.use"), List.of(), true, 0, 0, List.of("menu"), List.of()),
            new FamilienBefehle.Eintrag("top", "top <Job>", List.of("betterjobs.use"), List.of(), false, 1, 1, List.of("top"), List.of()),
            new FamilienBefehle.Eintrag("payments", "payments", List.of("betterjobs.use"), List.of(), true, 0, 0, List.of("payments"), List.of()),
            new FamilienBefehle.Eintrag("list", "list", List.of("betterjobs.use"), List.of(), false, 0, 0, List.of("list"), List.of()),
            new FamilienBefehle.Eintrag("info", "info <Job>", List.of("betterjobs.use"), List.of(), false, 1, 1, List.of("info"), List.of()),
            new FamilienBefehle.Eintrag("join", "join <Job>", List.of("betterjobs.use"), List.of(), true, 1, 1, List.of("join"), List.of()),
            new FamilienBefehle.Eintrag("leave", "leave <Job>", List.of("betterjobs.use"), List.of(), true, 1, 1, List.of("leave"), List.of()),
            new FamilienBefehle.Eintrag("profile", "profile", List.of("betterjobs.use"), List.of(), true, 0, 0, List.of("profile"), List.of()),
            new FamilienBefehle.Eintrag("reload", "reload", List.of("betterjobs.reload"), List.of(), false, 0, 0, List.of("reload"), List.of()),
            new FamilienBefehle.Eintrag("diagnostics", "diagnostics", List.of("betterjobs.diagnostics"), List.of(), false, 0, 0, List.of("diagnostics"), List.of()),
            new FamilienBefehle.Eintrag("update", "update [status|check|apply confirm]", List.of("betterjobs.update"), List.of(), false, 0, 2, List.of("update"), List.of()));
}
