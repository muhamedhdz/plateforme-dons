package fr.uca.dons.web;

import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.StatutAnnonce;
import fr.uca.dons.service.AnnonceVue;
import fr.uca.dons.service.ServiceRechercheAnnonce.PageAnnonces;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;

import static org.assertj.core.api.Assertions.assertThat;

class CacheAnnoncesTest {
    private static final Instant INSTANT = Instant.parse("2026-06-15T10:30:00Z");

    private static AnnonceVue annonce(long id, long version, long donneurId) {
        return new AnnonceVue(id, "Vélo", "Bon état", EtatObjet.BON, StatutAnnonce.DISPONIBLE,
                INSTANT, INSTANT, "Clermont-Ferrand", true, false, List.of("velo"), donneurId, "Alice", version);
    }

    @Test
    void etiquetteEstGuillemeteeEtVarieSelonAcceptEtProprietaire() {
        String htmlPublic = CacheAnnonces.etiquette(7L, 2L, true, false);
        String htmlDonneur = CacheAnnonces.etiquette(7L, 2L, true, true);
        String jsonPublic = CacheAnnonces.etiquette(7L, 2L, false, false);
        String jsonDonneur = CacheAnnonces.etiquette(7L, 2L, false, true);

        assertThat(List.of(htmlPublic, htmlDonneur, jsonPublic, jsonDonneur))
                .allSatisfy(tag -> {
                    assertThat(tag).startsWith("\"").endsWith("\"");
                    assertThat(tag).doesNotStartWith("W/");
                })
                .doesNotHaveDuplicates();
    }

    @Test
    void listeInchangeeProduitUnEtagGuillemeteEtCacheControlAdapte() {
        var page = new PageAnnonces(new PageImpl<>(List.of(annonce(5L, 1L, 10L)), PageRequest.of(0, 20), 1), INSTANT);

        var reqAnonymeJson = new MockHttpServletRequest("GET", "/annonces");
        var repAnonymeJson = new MockHttpServletResponse();
        assertThat(CacheAnnonces.listeInchangee(new ServletWebRequest(reqAnonymeJson, repAnonymeJson),
                page, "http://localhost/annonces", null, false)).isFalse();
        String etagAnonymeJson = repAnonymeJson.getHeader(HttpHeaders.ETAG);
        assertThat(etagAnonymeJson).startsWith("\"").endsWith("\"").doesNotStartWith("W/");
        assertThat(repAnonymeJson.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("public, max-age=60");

        var reqAnonymeHtml = new MockHttpServletRequest("GET", "/annonces");
        var repAnonymeHtml = new MockHttpServletResponse();
        assertThat(CacheAnnonces.listeInchangee(new ServletWebRequest(reqAnonymeHtml, repAnonymeHtml),
                page, "http://localhost/annonces", null, true)).isFalse();
        assertThat(repAnonymeHtml.getHeader(HttpHeaders.ETAG)).isNotEqualTo(etagAnonymeJson);

        var reqDonneurJson = new MockHttpServletRequest("GET", "/annonces");
        var repDonneurJson = new MockHttpServletResponse();
        assertThat(CacheAnnonces.listeInchangee(new ServletWebRequest(reqDonneurJson, repDonneurJson),
                page, "http://localhost/annonces", 10L, false)).isFalse();
        String etagDonneurJson = repDonneurJson.getHeader(HttpHeaders.ETAG);
        assertThat(etagDonneurJson).startsWith("\"").endsWith("\"").isNotEqualTo(etagAnonymeJson);
        assertThat(repDonneurJson.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("private, no-cache");

        var reqConditionnelle = new MockHttpServletRequest("GET", "/annonces");
        reqConditionnelle.addHeader(HttpHeaders.IF_NONE_MATCH, etagDonneurJson);
        var repConditionnelle = new MockHttpServletResponse();
        assertThat(CacheAnnonces.listeInchangee(new ServletWebRequest(reqConditionnelle, repConditionnelle),
                page, "http://localhost/annonces", 10L, false)).isTrue();
        assertThat(repConditionnelle.getStatus()).isEqualTo(304);
        assertThat(repConditionnelle.getHeader(HttpHeaders.ETAG)).isEqualTo(etagDonneurJson);
        assertThat(repConditionnelle.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("private, no-cache");
    }

    @Test
    void versionsAccepteesAutoriseAbsenceWildcardEtEtagFortCourant() {
        assertThat(CacheAnnonces.versionsAcceptees(12L, null).test(3L)).isTrue();
        assertThat(CacheAnnonces.versionsAcceptees(12L, "*").test(3L)).isTrue();
        assertThat(CacheAnnonces.versionsAcceptees(12L, CacheAnnonces.etiquette(12L, 3L, false, false)).test(3L)).isTrue();
        assertThat(CacheAnnonces.versionsAcceptees(12L, CacheAnnonces.etiquette(12L, 3L, false, true)).test(3L)).isTrue();
        assertThat(CacheAnnonces.versionsAcceptees(12L, CacheAnnonces.etiquette(12L, 3L, true, false)).test(3L)).isTrue();
        assertThat(CacheAnnonces.versionsAcceptees(12L, CacheAnnonces.etiquette(12L, 3L, true, true)).test(3L)).isTrue();
        assertThat(CacheAnnonces.versionsAcceptees(12L, "\"autre\", " + CacheAnnonces.etiquette(12L, 3L, false, true))
                .test(3L)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "bidon",
            "\"non-ferme",
            ",",
            "\"\"",
            "W/*",
            "W/\"annonce-12-3-json-donneur\"",
            "W/\"annonce-12-3-json-public\"",
            "\"annonce-12-2-json-donneur\"",
            "\"annonce-99-3-json-donneur\""
    })
    void versionsAccepteesRejetteConditionVideMalformeeFaibleOuPerimee(String condition) {
        assertThat(CacheAnnonces.versionsAcceptees(12L, condition).test(3L)).isFalse();
    }
}
