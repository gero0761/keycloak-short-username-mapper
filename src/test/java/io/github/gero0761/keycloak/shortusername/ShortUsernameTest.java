package io.github.gero0761.keycloak.shortusername;

import static org.junit.jupiter.api.Assertions.*;

import io.github.gero0761.keycloak.shortusername.ShortUsername.Namesake;
import io.github.gero0761.keycloak.shortusername.ShortUsername.Result;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ShortUsernameTest {

    private static Result gen(String first, String last, List<Namesake> ns, Set<String> taken) {
        return ShortUsername.generate(first, last, ns, taken::contains);
    }

    @Test
    void schema() {
        assertEquals("mustermannm", gen("Max", "Mustermann", List.of(), Set.of()).username());
        assertEquals("beispiell", gen("Lena", "Beispiel", List.of(), Set.of()).username());
    }

    @Test
    void normalisierung() {
        assertEquals("muellerluedenscheidtj", gen("Jörg", "Müller-Lüdenscheidt", List.of(), Set.of()).username());
        assertEquals("strassez", gen("Zoë", "Straße", List.of(), Set.of()).username());
        assertEquals("oconnors", gen("Seán", "O'Connor", List.of(), Set.of()).username());
        assertEquals("garciaj", gen("José María", "García", List.of(), Set.of()).username());
    }

    @Test
    void namensvetterVerlaengertVorname() {
        Result r = gen("Marina", "Mustermann", List.of(new Namesake("Max")), Set.of("mustermannm"));
        assertEquals("mustermannmar", r.username());
        assertFalse(r.needsReview());
    }

    @Test
    void ganzerVornameAlsPraefixEinesAnderen() {
        assertEquals("mustermannmax",
                gen("Max", "Mustermann", List.of(new Namesake("Maximilian")), Set.of("mustermannm")).username());
    }

    @Test
    void gleicherVornameNimmtZweitenVornamen() {
        assertEquals("mustermannmaxp",
                gen("Max Peter", "Mustermann", List.of(new Namesake("Max")), Set.of("mustermannm")).username());
    }

    @Test
    void notloesungZahl() {
        Result r = gen("Max", "Mustermann", List.of(new Namesake("Max")), Set.of("mustermannm"));
        assertEquals("mustermannmax", r.username());
        assertTrue(r.needsReview());
        Result r2 = gen("Max", "Mustermann", List.of(new Namesake("Max"), new Namesake("Max")), Set.of("mustermannm", "mustermannmax"));
        assertEquals("mustermannmax2", r2.username());
        assertTrue(r2.needsReview());
    }

    @Test
    void vergebenerNameOhneNamensvetter() {
        // z. B. ein Konto, das nicht dem Schema folgt, hält den Namen schon
        assertEquals("mustermannma", gen("Max", "Mustermann", List.of(), Set.of("mustermannm")).username());
    }

    @Test
    void fehlendeNamen() {
        assertNull(gen("", "Mustermann", List.of(), Set.of()));
        assertNull(gen("Max", null, List.of(), Set.of()));
    }
}
