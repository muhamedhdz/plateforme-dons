package fr.uca.dons.web;

import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.StatutAnnonce;
import fr.uca.dons.domaine.StatutLot;
import fr.uca.dons.service.AnnonceVue;
import fr.uca.dons.service.LotVue;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;

import static org.assertj.core.api.Assertions.assertThat;

class PersonnalisationCacheTest {
    private static final Instant INSTANT = Instant.parse("2026-06-15T10:30:00Z");
    private static final Instant PLUS_TARD = INSTANT.plusSeconds(90);
    private static final AnnonceVue ANNONCE = new AnnonceVue(12L, "Vélo", "Bon état", EtatObjet.BON,
            StatutAnnonce.DISPONIBLE, INSTANT, INSTANT, "Riom", true, false, List.of("velo"), 1L, "Alice", 3L);
    private static final LotVue LOT = new LotVue(5L, "Salon", "Ensemble", StatutLot.DISPONIBLE, 1L, INSTANT, 0L,
            List.of(ANNONCE));

    private static Navigation.Etat entete(long nonLues, Instant date) {
        return new Navigation.Etat(true, "Bob", nonLues, date);
    }

    private static MockHttpServletResponse lire(MockHttpServletRequest requete,
                                                CacheAnnonces.Personnalisation personnalisation, boolean inchange) {
        var reponse = new MockHttpServletResponse();
        assertThat(CacheAnnonces.detailInchange(new ServletWebRequest(requete, reponse), ANNONCE, 2L, true,
                personnalisation)).isEqualTo(inchange);
        return reponse;
    }

    private static MockHttpServletResponse lireLot(MockHttpServletRequest requete,
                                                   CacheAnnonces.Personnalisation personnalisation) {
        var reponse = new MockHttpServletResponse();
        CacheLots.inchange(new ServletWebRequest(requete, reponse), LOT, 2L, true, personnalisation);
        return reponse;
    }

    @Test
    void lEmpreinteDistingueLesPagesPersonnaliseesSansChangerLaVersion() {
        var favori = CacheAnnonces.Personnalisation.de(2L, entete(0L, INSTANT), true);
        var sansFavori = CacheAnnonces.Personnalisation.de(2L, entete(0L, INSTANT), false);
        assertThat(favori.empreinte()).isNotEqualTo(sansFavori.empreinte())
                .isEqualTo(CacheAnnonces.Personnalisation.de(2L, entete(0L, INSTANT), true).empreinte());
        assertThat(CacheAnnonces.Personnalisation.de(2L, entete(1L, INSTANT), false).empreinte())
                .isNotEqualTo(sansFavori.empreinte());
        assertThat(CacheAnnonces.Personnalisation.de(3L, entete(0L, INSTANT), false).empreinte())
                .isNotEqualTo(sansFavori.empreinte());

        String etiquette = CacheAnnonces.etiquette(12L, 3L, true, false);
        assertThat(favori.etiqueter(etiquette)).startsWith("\"").endsWith("\"").isNotEqualTo(etiquette)
                .isNotEqualTo(sansFavori.etiqueter(etiquette));
        assertThat(favori.borner(INSTANT.minusSeconds(60))).isEqualTo(INSTANT);
        assertThat(favori.borner(PLUS_TARD)).isEqualTo(PLUS_TARD);
        assertThat(new CacheAnnonces.Personnalisation("abc", null).borner(INSTANT)).isEqualTo(INSTANT);
    }

    @Test
    void ifMatchRefuseToutSuffixeQueLeServeurNAJamaisEmis() {
        String etiquette = CacheAnnonces.etiquette(12L, 3L, false, false);
        assertThat(CacheAnnonces.versionsAcceptees(12L, etiquette).test(3L)).isTrue();
        assertThat(CacheAnnonces.versionsAcceptees(12L, etiquette).test(4L)).isFalse();
        assertThat(CacheAnnonces.versionsAcceptees(12L, "W/" + etiquette).test(3L)).isFalse();

        String forgeeJson = etiquette.substring(0, etiquette.length() - 1) + "~inconnu\"";
        String forgeeHtml = "\"annonce-12-3-html-public~inconnu\"";
        assertThat(CacheAnnonces.versionsAcceptees(12L, forgeeJson).test(3L)).isFalse();
        assertThat(CacheAnnonces.versionsAcceptees(12L, forgeeHtml).test(3L)).isFalse();

        var reponse = lireLot(new MockHttpServletRequest("GET", "/lots/5"), null);
        String etiquetteLot = reponse.getHeader(HttpHeaders.ETAG);
        assertThat(CacheLots.versionsAcceptees(etiquetteLot).test(LOT)).isTrue();
        var lotModifie = new LotVue(5L, "Salon", "Ensemble", StatutLot.DONNE, 1L, INSTANT, 1L, List.of(ANNONCE));
        assertThat(CacheLots.versionsAcceptees(etiquetteLot).test(lotModifie)).isFalse();
        String lotForge = etiquetteLot.substring(0, etiquetteLot.length() - 1) + "~inconnu\"";
        assertThat(CacheLots.versionsAcceptees(lotForge).test(LOT)).isFalse();

        var courante = CacheAnnonces.Personnalisation.de(1L, entete(0L, INSTANT), false);
        var autre = CacheAnnonces.Personnalisation.de(1L, entete(1L, PLUS_TARD), false);
        String etagAnnonceHtml = courante.etiqueter(CacheAnnonces.etiquette(12L, 3L, true, true));
        assertThat(CacheAnnonces.versionsAcceptees(12L, etagAnnonceHtml, courante).test(3L)).isTrue();
        assertThat(CacheAnnonces.versionsAcceptees(12L, etagAnnonceHtml, autre).test(3L)).isFalse();
        assertThat(CacheAnnonces.versionsAcceptees(12L, forgeeHtml, courante).test(3L)).isFalse();

        var lotPerso = lireLot(new MockHttpServletRequest("GET", "/lots/5"), courante);
        String etagLotHtml = lotPerso.getHeader(HttpHeaders.ETAG);
        assertThat(CacheLots.versionsAcceptees(etagLotHtml, courante).test(LOT)).isTrue();
        assertThat(CacheLots.versionsAcceptees(etagLotHtml, autre).test(LOT)).isFalse();
        assertThat(CacheLots.versionsAcceptees(lotForge, courante).test(LOT)).isFalse();
    }

    @Test
    void unePagePersonnaliseeInchangeeSeRevalideParLaDate() {
        var personnalisation = CacheAnnonces.Personnalisation.de(2L, entete(0L, PLUS_TARD), false);
        var premiere = lire(new MockHttpServletRequest("GET", "/annonces/12"), personnalisation, false);
        String etag = premiere.getHeader(HttpHeaders.ETAG);
        assertThat(premiere.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("private, no-cache");
        assertThat(premiere.getDateHeader(HttpHeaders.LAST_MODIFIED)).isEqualTo(PLUS_TARD.toEpochMilli());

        var parDate = new MockHttpServletRequest("GET", "/annonces/12");
        parDate.addHeader(HttpHeaders.IF_MODIFIED_SINCE, premiere.getHeader(HttpHeaders.LAST_MODIFIED));
        assertThat(lire(parDate, personnalisation, true).getStatus()).isEqualTo(304);

        var parEtiquette = new MockHttpServletRequest("GET", "/annonces/12");
        parEtiquette.addHeader(HttpHeaders.IF_NONE_MATCH, etag);
        var revalidee = lire(parEtiquette, personnalisation, true);
        assertThat(revalidee.getStatus()).isEqualTo(304);
        assertThat(revalidee.getHeader(HttpHeaders.ETAG)).isEqualTo(etag);

        var lot = lireLot(new MockHttpServletRequest("GET", "/lots/5"), personnalisation);
        var lotParDate = new MockHttpServletRequest("GET", "/lots/5");
        lotParDate.addHeader(HttpHeaders.IF_MODIFIED_SINCE, lot.getHeader(HttpHeaders.LAST_MODIFIED));
        assertThat(lireLot(lotParDate, personnalisation).getStatus()).isEqualTo(304);
    }

    @Test
    void unChangementDeFavoriOuDePastilleInvalideLaDateEtLEtiquette() {
        var avant = CacheAnnonces.Personnalisation.de(2L, entete(0L, INSTANT), false);
        var premiere = lire(new MockHttpServletRequest("GET", "/annonces/12"), avant, false);
        String dernierChangement = premiere.getHeader(HttpHeaders.LAST_MODIFIED);
        String etag = premiere.getHeader(HttpHeaders.ETAG);

        var favoriAjoute = CacheAnnonces.Personnalisation.de(2L, entete(0L, PLUS_TARD), true);
        var notificationRecue = CacheAnnonces.Personnalisation.de(2L, entete(1L, PLUS_TARD), false);
        for (var apres : List.of(favoriAjoute, notificationRecue)) {
            var parDate = new MockHttpServletRequest("GET", "/annonces/12");
            parDate.addHeader(HttpHeaders.IF_MODIFIED_SINCE, dernierChangement);
            var relue = lire(parDate, apres, false);
            assertThat(relue.getStatus()).isEqualTo(200);
            assertThat(relue.getDateHeader(HttpHeaders.LAST_MODIFIED)).isEqualTo(PLUS_TARD.toEpochMilli());

            var parEtiquette = new MockHttpServletRequest("GET", "/annonces/12");
            parEtiquette.addHeader(HttpHeaders.IF_NONE_MATCH, etag);
            assertThat(lire(parEtiquette, apres, false).getStatus()).isEqualTo(200);
        }

        var lot = lireLot(new MockHttpServletRequest("GET", "/lots/5"), avant);
        var lotParDate = new MockHttpServletRequest("GET", "/lots/5");
        lotParDate.addHeader(HttpHeaders.IF_MODIFIED_SINCE, lot.getHeader(HttpHeaders.LAST_MODIFIED));
        assertThat(lireLot(lotParDate, notificationRecue).getStatus()).isEqualTo(200);
    }
}
