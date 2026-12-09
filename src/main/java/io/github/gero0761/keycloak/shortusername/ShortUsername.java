package io.github.gero0761.keycloak.shortusername;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Erzeugt Benutzernamen nach dem Schema nachname + Anfang des Vornamens.
 *
 * <ol>
 *   <li>Normalisieren: klein, ä→ae ö→oe ü→ue ß→ss, Akzente weg, nur a-z und 0-9.</li>
 *   <li>Vorschlag: Nachname + so viele Buchstaben des (ersten) Vornamens, dass sich der Anfang von den Vornamen
 *       aller Namensvettern (gleicher Nachname) unterscheidet. Ohne Namensvettern: ein Buchstabe.
 *       Max existiert, Marina kommt → "mustermannmar".</li>
 *   <li>Ganzer Vorname gleich: Anfangsbuchstaben weiterer Vornamen anhängen ("mustermannmaxp").</li>
 *   <li>Notlösung: Zahl anhängen ("mustermannmax2"); {@link Result#needsReview()} ist dann true.</li>
 * </ol>
 * Reine Logik ohne Keycloak-Abhängigkeit, damit sie ohne Server testbar ist.
 */
public final class ShortUsername {

    private ShortUsername() {}

    /** Ein vorhandenes Konto mit (normalisiert) gleichem Nachnamen. */
    public record Namesake(String firstName) {}

    public record Result(String username, boolean needsReview) {}

    public static String normalize(String s) {
        if (s == null) return "";
        String t = s.toLowerCase(Locale.ROOT)
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return t.replaceAll("[^a-z0-9]", "");
    }

    /**
     * @param givenName  Vorname(n) wie vom IdP geliefert, z. B. "Max Peter"
     * @param familyName Nachname
     * @param namesakes  vorhandene Konten mit gleichem normalisiertem Nachnamen (ohne die Person selbst)
     * @param taken      true, wenn ein Benutzername schon vergeben ist
     * @return null, wenn Vor- oder Nachname fehlen
     */
    public static Result generate(String givenName, String familyName, List<Namesake> namesakes, Predicate<String> taken) {
        String last = normalize(familyName);
        String[] parts = givenName == null ? new String[0] : givenName.trim().split("[\\s]+");
        String first = parts.length > 0 ? normalize(parts[0]) : "";
        if (last.isEmpty() || first.isEmpty()) return null;

        // 1. kürzester Vornamensanfang, der sich von allen Namensvettern unterscheidet und frei ist
        for (int k = 1; k <= first.length(); k++) {
            String prefix = first.substring(0, k);
            boolean whole = k == first.length();
            // Kollision, wenn ein Namensvetter-Vorname genauso anfängt. Ist der ganze eigene Vorname erreicht
            // ("max" gegen "maximilian"), unterscheidet er sich trotzdem, solange die Vornamen nicht gleich sind.
            boolean clash = namesakes.stream().map(n -> normalize(firstToken(n.firstName())))
                    .anyMatch(other -> other.startsWith(prefix) && !(whole && !other.equals(first)));
            String cand = last + prefix;
            if (!clash && !taken.test(cand)) return new Result(cand, false);
        }

        // 2. ganzer Vorname gleich: weitere Vornamen (Anfangsbuchstaben)
        StringBuilder extra = new StringBuilder();
        for (int i = 1; i < parts.length; i++) {
            String p = normalize(parts[i]);
            if (p.isEmpty()) continue;
            extra.append(p.charAt(0));
            String cand = last + first + extra;
            if (!taken.test(cand)) return new Result(cand, false);
        }

        // 3. Notlösung: Zahl
        String base = last + first + extra;
        if (!taken.test(base)) return new Result(base, true);
        for (int n = 2; n < 1000; n++) {
            String cand = base + n;
            if (!taken.test(cand)) return new Result(cand, true);
        }
        throw new IllegalStateException("Kein freier Benutzername für " + base);
    }

    private static String firstToken(String given) {
        if (given == null) return "";
        String[] p = given.trim().split("[\\s]+");
        return p.length > 0 ? p[0] : "";
    }
}
