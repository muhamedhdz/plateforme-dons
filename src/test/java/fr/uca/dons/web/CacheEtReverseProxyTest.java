package fr.uca.dons.web;

import com.fasterxml.jackson.databind.JsonNode;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAuthentification;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.hateoas.MediaTypes;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CacheEtReverseProxyTest {
    @LocalServerPort int port;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;

    private TestRestTemplate http;

    @BeforeEach
    void preparerClient() {
        http = new TestRestTemplate(new RestTemplateBuilder()
                .rootUri("http://localhost:" + port)
                .requestFactory(JdkClientHttpRequestFactory.class));
    }

    private String creerJeton(String nom) {
        var utilisateur = comptes.inscrire(nom, UUID.randomUUID() + "@example.org", "mot de passe");
        return jwt.creer(utilisateur.id());
    }

    private static HttpHeaders entetes(MediaType accept, String jeton) {
        var h = new HttpHeaders();
        h.setAccept(List.of(accept));
        if (jeton != null) {
            h.setBearerAuth(jeton);
        }
        return h;
    }

    private String creerAnnonce(String jeton, String titre) {
        var h = entetes(MediaTypes.HAL_JSON, jeton);
        h.setContentType(MediaType.APPLICATION_JSON);
        var corps = Map.of(
                "titre", titre,
                "description", "Objet propre pour test cache",
                "etatObjet", "BON",
                "zoneGeographique", "Clermont-Ferrand",
                "mainPropre", true,
                "envoiPossible", false
        );
        var creation = http.exchange("/annonces", HttpMethod.POST, new HttpEntity<>(corps, h), JsonNode.class);
        assertThat(creation.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        verifierSansSession(creation);
        return "/annonces/" + creation.getBody().get("id").asLong();
    }

    private static void verifierVaryEtSansSession(ResponseEntity<?> reponse) {
        assertThat(reponse.getHeaders().getVary()).contains("Accept", "Cookie", "Authorization");
        verifierSansSession(reponse);
    }

    private static void verifierSansSession(ResponseEntity<?> reponse) {
        List<String> cookies = reponse.getHeaders().get(HttpHeaders.SET_COOKIE);
        if (cookies != null) {
            assertThat(cookies).noneMatch(c -> c.toUpperCase().contains("JSESSIONID"));
        }
    }

    @Test
    void detailAnnonceEmetEtagLastModifiedCacheControlVaryEtGere304PuisInvalidationApresPatch() {
        String donneur = creerJeton("Alice");
        String autre = creerJeton("Bob");
        String chemin = creerAnnonce(donneur, "Chaise en hêtre");

        // 1. Anonyme HAL+JSON -> public, max-age=60 + ETag fort + Last-Modified + Vary
        var anonymeJson = http.exchange(chemin, HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, null)), JsonNode.class);
        assertThat(anonymeJson.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(anonymeJson);
        assertThat(anonymeJson.getHeaders().getCacheControl()).isEqualTo("public, max-age=60");
        assertThat(anonymeJson.getHeaders().getLastModified()).isPositive();
        String etagAnonymeJson = anonymeJson.getHeaders().getETag();
        assertThat(etagAnonymeJson).startsWith("\"").endsWith("\"").doesNotStartWith("W/");

        // 2. Anonyme HTML -> ETag distinct selon Accept
        var anonymeHtml = http.exchange(chemin, HttpMethod.GET,
                new HttpEntity<>(entetes(MediaType.TEXT_HTML, null)), String.class);
        assertThat(anonymeHtml.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(anonymeHtml);
        assertThat(anonymeHtml.getHeaders().getCacheControl()).isEqualTo("public, max-age=60");
        String etagAnonymeHtml = anonymeHtml.getHeaders().getETag();
        assertThat(etagAnonymeHtml).startsWith("\"").endsWith("\"").isNotEqualTo(etagAnonymeJson);

        // 3. Authentifié (donneur et tiers) -> private, no-cache (jamais no-cache seul)
        var donneurJson = http.exchange(chemin, HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, donneur)), JsonNode.class);
        assertThat(donneurJson.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(donneurJson);
        assertThat(donneurJson.getHeaders().getCacheControl()).isEqualTo("private, no-cache");
        String etagDonneurJson = donneurJson.getHeaders().getETag();
        assertThat(etagDonneurJson).startsWith("\"").endsWith("\"").isNotEqualTo(etagAnonymeJson);

        var tiersJson = http.exchange(chemin, HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, autre)), JsonNode.class);
        assertThat(tiersJson.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(tiersJson);
        assertThat(tiersJson.getHeaders().getCacheControl()).isEqualTo("private, no-cache");

        // 4. If-None-Match égal (anonyme + authentifié) -> 304 sans corps, ETag/Cache-Control/Vary conservés
        var reqInmAnonyme = entetes(MediaTypes.HAL_JSON, null);
        reqInmAnonyme.setIfNoneMatch(etagAnonymeJson);
        var notModifiedAnonyme = http.exchange(chemin, HttpMethod.GET, new HttpEntity<>(reqInmAnonyme), String.class);
        assertThat(notModifiedAnonyme.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(notModifiedAnonyme.getBody()).isNull();
        assertThat(notModifiedAnonyme.getHeaders().getETag()).isEqualTo(etagAnonymeJson);
        assertThat(notModifiedAnonyme.getHeaders().getCacheControl()).isEqualTo("public, max-age=60");
        verifierVaryEtSansSession(notModifiedAnonyme);

        var reqInmDonneur = entetes(MediaTypes.HAL_JSON, donneur);
        reqInmDonneur.setIfNoneMatch(etagDonneurJson);
        var notModifiedDonneur = http.exchange(chemin, HttpMethod.GET, new HttpEntity<>(reqInmDonneur), String.class);
        assertThat(notModifiedDonneur.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(notModifiedDonneur.getBody()).isNull();
        assertThat(notModifiedDonneur.getHeaders().getETag()).isEqualTo(etagDonneurJson);
        assertThat(notModifiedDonneur.getHeaders().getCacheControl()).isEqualTo("private, no-cache");
        verifierVaryEtSansSession(notModifiedDonneur);

        // 5. If-Modified-Since égal -> 304 sans corps, ETag/Cache-Control/Vary conservés
        var reqIms = entetes(MediaTypes.HAL_JSON, null);
        reqIms.set(HttpHeaders.IF_MODIFIED_SINCE, anonymeJson.getHeaders().getFirst(HttpHeaders.LAST_MODIFIED));
        var notModifiedDate = http.exchange(chemin, HttpMethod.GET, new HttpEntity<>(reqIms), String.class);
        assertThat(notModifiedDate.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(notModifiedDate.getBody()).isNull();
        assertThat(notModifiedDate.getHeaders().getETag()).isEqualTo(etagAnonymeJson);
        assertThat(notModifiedDate.getHeaders().getCacheControl()).isEqualTo("public, max-age=60");
        verifierVaryEtSansSession(notModifiedDate);

        // 6. PATCH avec If-Match courant -> 200 OK ; re-requête avec ancien If-None-Match -> 200 OK + nouvel ETag
        var reqPatch = entetes(MediaTypes.HAL_JSON, donneur);
        reqPatch.setContentType(MediaType.APPLICATION_JSON);
        reqPatch.setIfMatch(etagDonneurJson);
        var patch = http.exchange(chemin, HttpMethod.PATCH,
                new HttpEntity<>(Map.of("titre", "Chaise restaurée"), reqPatch), JsonNode.class);
        assertThat(patch.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(patch.getBody().get("titre").asText()).isEqualTo("Chaise restaurée");
        verifierVaryEtSansSession(patch);

        var apresPatch = http.exchange(chemin, HttpMethod.GET, new HttpEntity<>(reqInmAnonyme), JsonNode.class);
        assertThat(apresPatch.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(apresPatch.getBody().get("titre").asText()).isEqualTo("Chaise restaurée");
        assertThat(apresPatch.getHeaders().getETag())
                .startsWith("\"").endsWith("\"")
                .isNotEqualTo(etagAnonymeJson);
        verifierVaryEtSansSession(apresPatch);
    }

    @Test
    void listeAnnoncesEmetEtagGuillemeteCacheControlVaryEtGere304() {
        String donneur = creerJeton("Claire");
        creerAnnonce(donneur, "Étagère murale");

        var anonyme = http.exchange("/annonces", HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, null)), JsonNode.class);
        assertThat(anonyme.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(anonyme);
        assertThat(anonyme.getHeaders().getCacheControl()).isEqualTo("public, max-age=60");
        assertThat(anonyme.getHeaders().getLastModified()).isPositive();
        String etagAnonyme = anonyme.getHeaders().getETag();
        assertThat(etagAnonyme).startsWith("\"").endsWith("\"").doesNotStartWith("W/");

        var authentifie = http.exchange("/annonces", HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, donneur)), JsonNode.class);
        assertThat(authentifie.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(authentifie);
        assertThat(authentifie.getHeaders().getCacheControl()).isEqualTo("private, no-cache");
        String etagAuthentifie = authentifie.getHeaders().getETag();
        assertThat(etagAuthentifie).startsWith("\"").endsWith("\"").isNotEqualTo(etagAnonyme);

        var html = http.exchange("/annonces", HttpMethod.GET,
                new HttpEntity<>(entetes(MediaType.TEXT_HTML, null)), String.class);
        assertThat(html.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(html.getHeaders().getCacheControl()).isEqualTo("public, max-age=60");
        assertThat(html.getHeaders().getETag()).startsWith("\"").endsWith("\"").isNotEqualTo(etagAnonyme);

        var reqInm = entetes(MediaTypes.HAL_JSON, donneur);
        reqInm.setIfNoneMatch(etagAuthentifie);
        var notModifiedInm = http.exchange("/annonces", HttpMethod.GET, new HttpEntity<>(reqInm), String.class);
        assertThat(notModifiedInm.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(notModifiedInm.getBody()).isNull();
        assertThat(notModifiedInm.getHeaders().getETag()).isEqualTo(etagAuthentifie);
        assertThat(notModifiedInm.getHeaders().getCacheControl()).isEqualTo("private, no-cache");
        verifierVaryEtSansSession(notModifiedInm);

        var reqIms = entetes(MediaTypes.HAL_JSON, null);
        reqIms.set(HttpHeaders.IF_MODIFIED_SINCE, anonyme.getHeaders().getFirst(HttpHeaders.LAST_MODIFIED));
        var notModifiedIms = http.exchange("/annonces", HttpMethod.GET, new HttpEntity<>(reqIms), String.class);
        assertThat(notModifiedIms.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(notModifiedIms.getBody()).isNull();
        assertThat(notModifiedIms.getHeaders().getETag()).isEqualTo(etagAnonyme);
        assertThat(notModifiedIms.getHeaders().getCacheControl()).isEqualTo("public, max-age=60");
        verifierVaryEtSansSession(notModifiedIms);
    }

    @Test
    void mutationsPutPatchDeleteVerifientIfMatchEtRejettent412SansModifierLaBase() {
        String donneur = creerJeton("David");
        String chemin = creerAnnonce(donneur, "Bureau d'écolier");

        String etagInitial = http.exchange(chemin, HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, donneur)), JsonNode.class).getHeaders().getETag();

        // Première modification valide via PATCH avec If-Match courant -> incrémente la version
        var entetesPatch = entetes(MediaTypes.HAL_JSON, donneur);
        entetesPatch.setContentType(MediaType.APPLICATION_JSON);
        entetesPatch.setIfMatch(etagInitial);
        var patchOk = http.exchange(chemin, HttpMethod.PATCH,
                new HttpEntity<>(Map.of("titre", "Bureau v2"), entetesPatch), JsonNode.class);
        assertThat(patchOk.getStatusCode()).isEqualTo(HttpStatus.OK);

        String etagCourant = http.exchange(chemin, HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, donneur)), JsonNode.class).getHeaders().getETag();
        assertThat(etagCourant).isNotEqualTo(etagInitial);

        // If-Match périmé, faible, vide, blanc ou malformé -> 412 sur PUT, PATCH et DELETE (jamais 500)
        List<String> conditionsInvalides = List.of(
                etagInitial,
                "W/" + etagCourant,
                "",
                "   ",
                "bidon",
                "\"non-ferme"
        );
        var corpsPut = Map.of(
                "titre", "Ne doit pas passer",
                "description", "Modification refusée",
                "etatObjet", "BON",
                "zoneGeographique", "Clermont-Ferrand",
                "mainPropre", true,
                "envoiPossible", false
        );
        for (String condition : conditionsInvalides) {
            var hJson = entetes(MediaTypes.HAL_JSON, donneur);
            hJson.setContentType(MediaType.APPLICATION_JSON);
            hJson.set(HttpHeaders.IF_MATCH, condition);

            var refusPut = http.exchange(chemin, HttpMethod.PUT, new HttpEntity<>(corpsPut, hJson), JsonNode.class);
            assertThat(refusPut.getStatusCode()).as("PUT avec If-Match=[%s]", condition)
                    .isEqualTo(HttpStatus.PRECONDITION_FAILED);

            var refusPatch = http.exchange(chemin, HttpMethod.PATCH,
                    new HttpEntity<>(Map.of("titre", "Refusé"), hJson), JsonNode.class);
            assertThat(refusPatch.getStatusCode()).as("PATCH avec If-Match=[%s]", condition)
                    .isEqualTo(HttpStatus.PRECONDITION_FAILED);

            var hDelete = entetes(MediaTypes.HAL_JSON, donneur);
            hDelete.set(HttpHeaders.IF_MATCH, condition);
            var refusDelete = http.exchange(chemin, HttpMethod.DELETE, new HttpEntity<>(hDelete), JsonNode.class);
            assertThat(refusDelete.getStatusCode()).as("DELETE avec If-Match=[%s]", condition)
                    .isEqualTo(HttpStatus.PRECONDITION_FAILED);
        }

        // Vérifie que la base n'a pas été modifiée
        var verif = http.exchange(chemin, HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, donneur)), JsonNode.class);
        assertThat(verif.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verif.getBody().get("titre").asText()).isEqualTo("Bureau v2");
        assertThat(verif.getHeaders().getETag()).isEqualTo(etagCourant);

        // PUT avec If-Match courant -> 200 OK
        var hPutOk = entetes(MediaTypes.HAL_JSON, donneur);
        hPutOk.setContentType(MediaType.APPLICATION_JSON);
        hPutOk.setIfMatch(etagCourant);
        var putOk = http.exchange(chemin, HttpMethod.PUT, new HttpEntity<>(Map.of(
                "titre", "Bureau v3",
                "description", "Mis à jour",
                "etatObjet", "BON",
                "zoneGeographique", "Clermont-Ferrand",
                "mainPropre", true,
                "envoiPossible", true
        ), hPutOk), JsonNode.class);
        assertThat(putOk.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(putOk.getBody().get("titre").asText()).isEqualTo("Bureau v3");

        String etagApresPut = http.exchange(chemin, HttpMethod.GET,
                new HttpEntity<>(entetes(MediaTypes.HAL_JSON, donneur)), JsonNode.class).getHeaders().getETag();
        assertThat(etagApresPut).isNotEqualTo(etagCourant);

        // DELETE avec If-Match courant -> 204 No Content
        var hDeleteOk = entetes(MediaTypes.HAL_JSON, donneur);
        hDeleteOk.setIfMatch(etagApresPut);
        var deleteOk = http.exchange(chemin, HttpMethod.DELETE, new HttpEntity<>(hDeleteOk), String.class);
        assertThat(deleteOk.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/moi", "/inscription", "/connexion", "/"})
    void ressourcesPriveesEmettentPrivateNoStoreEtVarySansSession(String route) {
        String jeton = creerJeton("Emma");

        for (MediaType format : List.of(MediaTypes.HAL_JSON, MediaType.TEXT_HTML)) {
            var reponse = http.exchange(route, HttpMethod.GET,
                    new HttpEntity<>(entetes(format, jeton)), String.class);
            assertThat(reponse.getStatusCode()).as("GET %s (%s)", route, format).isEqualTo(HttpStatus.OK);
            assertThat(reponse.getHeaders().getCacheControl()).as("Cache-Control %s (%s)", route, format)
                    .isEqualTo("private, no-store");
            verifierVaryEtSansSession(reponse);
        }
    }

    @Test
    void reverseProxyReecritLiensLocationEtPaginationSansSessionSurTomcatReel() {
        String donneur = creerJeton("Farid");
        creerAnnonce(donneur, "Objet pagination 1");

        var entetesProxy = entetes(MediaTypes.HAL_JSON, donneur);
        entetesProxy.setContentType(MediaType.APPLICATION_JSON);
        entetesProxy.set("X-Forwarded-Proto", "https");
        entetesProxy.set("X-Forwarded-Host", "dons.uca.fr");
        entetesProxy.set("X-Forwarded-Prefix", "/plateforme");

        var corps = Map.of(
                "titre", "Table de chevet",
                "description", "En bois massif",
                "etatObjet", "TRES_BON",
                "zoneGeographique", "Aubière",
                "mainPropre", true,
                "envoiPossible", false
        );
        var creation = http.exchange("/annonces", HttpMethod.POST, new HttpEntity<>(corps, entetesProxy), JsonNode.class);
        assertThat(creation.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        verifierVaryEtSansSession(creation);

        long id = creation.getBody().get("id").asLong();
        String urlAttendue = "https://dons.uca.fr/plateforme/annonces/" + id;
        assertThat(creation.getHeaders().getLocation()).hasToString(urlAttendue);
        assertThat(creation.getBody().at("/_links/self/href").asText()).isEqualTo(urlAttendue);
        assertThat(creation.getBody().at("/_links/collection/href").asText())
                .isEqualTo("https://dons.uca.fr/plateforme/annonces");

        // GET /annonces/{id} derrière X-Forwarded-*
        var detail = http.exchange("/annonces/" + id, HttpMethod.GET,
                new HttpEntity<>(entetesProxy), JsonNode.class);
        assertThat(detail.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(detail);
        assertThat(detail.getBody().at("/_links/self/href").asText()).isEqualTo(urlAttendue);
        assertThat(detail.getBody().at("/_links/edit/href").asText()).isEqualTo(urlAttendue);
        assertThat(detail.getBody().at("/_links/delete/href").asText()).isEqualTo(urlAttendue);

        // GET /annonces?taille=1 (pagination) derrière X-Forwarded-*
        var pagination = http.exchange("/annonces?taille=1", HttpMethod.GET,
                new HttpEntity<>(entetesProxy), JsonNode.class);
        assertThat(pagination.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(pagination);
        assertThat(pagination.getBody().at("/_links/self/href").asText())
                .startsWith("https://dons.uca.fr/plateforme/annonces");
        assertThat(pagination.getBody().at("/_links/first/href").asText())
                .startsWith("https://dons.uca.fr/plateforme/annonces");
        assertThat(pagination.getBody().at("/_links/next/href").asText())
                .startsWith("https://dons.uca.fr/plateforme/annonces");
        assertThat(pagination.getBody().at("/_links/last/href").asText())
                .startsWith("https://dons.uca.fr/plateforme/annonces");
        assertThat(pagination.getBody().at("/_links/create/href").asText())
                .isEqualTo("https://dons.uca.fr/plateforme/annonces");
        assertThat(pagination.getBody().at("/_embedded/annonces/0/_links/self/href").asText())
                .startsWith("https://dons.uca.fr/plateforme/annonces/");

        // En-tête standard RFC 7239 Forwarded
        var entetesForwarded = entetes(MediaTypes.HAL_JSON, null);
        entetesForwarded.set("Forwarded", "proto=https;host=dons.uca.fr");
        var detailForwarded = http.exchange("/annonces/" + id, HttpMethod.GET,
                new HttpEntity<>(entetesForwarded), JsonNode.class);
        assertThat(detailForwarded.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifierVaryEtSansSession(detailForwarded);
        assertThat(detailForwarded.getBody().at("/_links/self/href").asText())
                .isEqualTo("https://dons.uca.fr/annonces/" + id);
    }
}
