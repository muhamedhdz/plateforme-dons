package fr.uca.dons;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthentificationHttpTest {
    @Autowired TestRestTemplate http;

    @Test
    void cookieSansSessionEtLiensPublicsDerriereLeProxy() {
        HttpHeaders entetes = new HttpHeaders();
        entetes.setAccept(List.of(MediaType.parseMediaType("application/hal+json")));
        entetes.set("X-Forwarded-Host", "dons.example.org");
        entetes.set("X-Forwarded-Proto", "https");
        entetes.set("X-Forwarded-Prefix", "/partage");
        var accueil = http.exchange("/", HttpMethod.GET, new HttpEntity<>(entetes), JsonNode.class);
        assertThat(accueil.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(accueil.getBody().at("/_links/annonces/href").asText())
                .isEqualTo("https://dons.example.org/partage/annonces");
        assertThat(accueil.getBody().at("/_links/moi").isMissingNode()).isTrue();

        entetes.setContentType(MediaType.APPLICATION_JSON);
        var demande = Map.of("nom", "Camille", "email", "camille@example.org", "motDePasse", "mot de passe");
        var creation = http.exchange("/inscription", HttpMethod.POST, new HttpEntity<>(demande, entetes), JsonNode.class);
        assertThat(creation.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(creation.getHeaders().getLocation()).hasToString("https://dons.example.org/partage/moi");
        var cookies = creation.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(cookies).singleElement().asString().startsWith("DONS_TOKEN=").contains("HttpOnly", "SameSite=Lax", "Path=/");
        entetes.set(HttpHeaders.COOKIE, cookies.getFirst().split(";", 2)[0]);
        var accueilConnecte = http.exchange("/", HttpMethod.GET, new HttpEntity<>(entetes), JsonNode.class);
        assertThat(accueilConnecte.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(accueilConnecte.getBody().at("/_links/moi/href").asText())
                .isEqualTo("https://dons.example.org/partage/moi");
        var profil = http.exchange("/moi", HttpMethod.GET, new HttpEntity<>(entetes), JsonNode.class);
        assertThat(profil.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(profil.getBody().path("email").asText()).isEqualTo("camille@example.org");
        assertThat(profil.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        assertThat(profil.getHeaders().getVary()).contains("Accept", "Authorization", "Cookie");
        assertThat(profil.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();

        entetes.remove(HttpHeaders.COOKIE);
        entetes.setAccept(List.of(MediaType.TEXT_HTML));
        var anonyme = http.exchange("/moi", HttpMethod.GET, new HttpEntity<>(entetes), String.class);
        assertThat(anonyme.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(anonyme.getBody()).contains("Connexion requise.");
        assertThat(anonyme.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
    }
}
