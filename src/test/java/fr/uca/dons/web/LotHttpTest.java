package fr.uca.dons.web;

import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAnnonce;
import fr.uca.dons.service.ServiceAuthentification;
import fr.uca.dons.service.ServiceLot;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.hateoas.MediaTypes;
import org.springframework.http.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LotHttpTest {
    @Autowired TestRestTemplate http;
    @Autowired ServiceLot lots;
    @Autowired ServiceAnnonce annonces;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;

    @Test
    void leCacheConditionnelEtLesLiensDuLotTraversentLeProxy() {
        Long id = comptes.inscrire("Lou", UUID.randomUUID() + "@example.org", "mot de passe").id();
        var saisie = new ServiceAnnonce.Saisie("Chaise", "En pin", EtatObjet.BON, "Riom", true, false, null, null);
        var membres = List.of(annonces.creer(id, saisie).id(), annonces.creer(id, saisie).id());
        var lot = lots.creer(id, new ServiceLot.Saisie("Deux chaises", "Ensemble", membres, null));
        String chemin = "/lots/" + lot.id();
        var entetes = new HttpHeaders();
        entetes.setAccept(List.of(MediaTypes.HAL_JSON));
        entetes.set("X-Forwarded-Proto", "https");
        entetes.set("X-Forwarded-Host", "dons.example.org");
        entetes.set("X-Forwarded-Prefix", "/partage");
        var lecture = http.exchange(chemin, HttpMethod.GET, new HttpEntity<>(entetes), String.class);
        assertThat(lecture.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(lecture.getBody()).contains("https://dons.example.org/partage" + chemin);
        assertThat(lecture.getHeaders().getVary()).contains("Accept", "Cookie", "Authorization");
        assertThat(lecture.getHeaders().getLastModified()).isPositive();
        String version = lecture.getHeaders().getETag();
        assertThat(version).isNotBlank();
        entetes.setIfNoneMatch(version);
        var intact = http.exchange(chemin, HttpMethod.GET, new HttpEntity<>(entetes), String.class);
        assertThat(intact.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(intact.getBody()).isNull();
        entetes.remove(HttpHeaders.IF_NONE_MATCH);
        entetes.setBearerAuth(jwt.creer(id));
        lots.modifier(lot.id(), id, new ServiceLot.Saisie("Paire de chaises", null, null, null), courant -> true);
        entetes.setIfMatch(version);
        var refus = http.exchange(chemin, HttpMethod.DELETE, new HttpEntity<>(entetes), String.class);
        assertThat(refus.getStatusCode()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
    }
}
