package fr.uca.dons.web;

import com.fasterxml.jackson.databind.JsonNode;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAuthentification;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.hateoas.MediaTypes;
import org.springframework.http.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AnnonceHttpTest {
    @Autowired TestRestTemplate http;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;

    @Test
    void leProxyConserveLesLiensPublicsEtLesValidationsConditionnelles() {
        var donneur = comptes.inscrire("Lou", UUID.randomUUID() + "@example.org", "mot de passe");
        var entetes = new HttpHeaders();
        entetes.setBearerAuth(jwt.creer(donneur.id()));
        entetes.setAccept(List.of(MediaTypes.HAL_JSON));
        entetes.setContentType(MediaType.APPLICATION_JSON);
        entetes.set("X-Forwarded-Host", "dons.example.org");
        entetes.set("X-Forwarded-Proto", "https");
        entetes.set("X-Forwarded-Prefix", "/partage");
        var saisie = Map.of("titre", "Lampe", "description", "En métal", "etatObjet", "BON",
                "zoneGeographique", "Issoire", "mainPropre", true);
        var creation = http.exchange("/annonces", HttpMethod.POST, new HttpEntity<>(saisie, entetes), JsonNode.class);
        assertThat(creation.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String chemin = "/annonces/" + creation.getBody().get("id").asLong();
        String adresse = "https://dons.example.org/partage" + chemin;
        assertThat(creation.getHeaders().getLocation()).hasToString(adresse);
        assertThat(creation.getBody().at("/_links/self/href").asText()).isEqualTo(adresse);

        var lecture = http.exchange(chemin, HttpMethod.GET, new HttpEntity<>(entetes), JsonNode.class);
        assertThat(lecture.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(lecture.getHeaders().getVary()).contains("Accept", "Cookie", "Authorization");
        assertThat(lecture.getHeaders().getCacheControl()).isEqualTo("private, no-cache");
        assertThat(lecture.getHeaders().getLastModified()).isPositive();
        String version = lecture.getHeaders().getETag();
        assertThat(version).isNotBlank();
        entetes.setIfNoneMatch(version);
        var intacte = http.exchange(chemin, HttpMethod.GET, new HttpEntity<>(entetes), String.class);
        assertThat(intacte.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(intacte.getHeaders().getETag()).isEqualTo(version);
        assertThat(intacte.getBody()).isNull();

        entetes.remove(HttpHeaders.IF_NONE_MATCH);
        entetes.setIfMatch(version);
        var modifiee = http.exchange(chemin, HttpMethod.PUT, new HttpEntity<>(saisie, entetes), JsonNode.class);
        assertThat(modifiee.getStatusCode()).isEqualTo(HttpStatus.OK);
        var refus = http.exchange(chemin, HttpMethod.DELETE, new HttpEntity<>(entetes), String.class);
        assertThat(refus.getStatusCode()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
    }
}
