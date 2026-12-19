package fr.uca.dons.web;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings.Redirects;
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
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Parcours HTTP réel sur Tomcat embarqué : deux identités isolées par leur seul cookie DONS_TOKEN, liens suivis
 * depuis les réponses, et vérification sur chaque réponse (redirections comprises) de Vary et de l’absence de session.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ParcoursCompletTest {
    private static final Map<String, String> LIENS_PUBLICS = Map.of("self", "/", "annonces", "/annonces",
            "lots", "/lots", "inscription", "/inscription", "connexion", "/connexion");
    /** Relations réservées aux utilisateurs connectés. */
    private static final List<String> LIENS_CONNECTES =
            List.of("moi", "favoris", "recherches", "notifications", "conversations", "deconnexion");

    @LocalServerPort int port;

    private TestRestTemplate http;

    @BeforeEach
    void preparerClient() {
        http = new TestRestTemplate(new RestTemplateBuilder()
                .rootUri("http://localhost:" + port)
                .redirects(Redirects.DONT_FOLLOW)
                .requestFactory(JdkClientHttpRequestFactory.class));
    }

    private <T> ResponseEntity<T> echanger(HttpMethod methode, String adresse, HttpHeaders entetes, Object corps,
                                           Class<T> type) {
        var reponse = http.exchange(adresse, methode, new HttpEntity<>(corps, entetes), type);
        assertThat(reponse.getHeaders().getVary()).as("Vary de %s %s", methode, adresse)
                .contains("Accept", "Cookie", "Authorization");
        List<String> cookies = reponse.getHeaders().getOrEmpty(HttpHeaders.SET_COOKIE);
        assertThat(cookies).as("Set-Cookie de %s %s", methode, adresse)
                .noneMatch(c -> c.toUpperCase().contains("JSESSIONID"));
        return reponse;
    }

    private static HttpHeaders entetes(MediaType accept, String cookie) {
        var entetes = new HttpHeaders();
        entetes.setAccept(List.of(accept));
        if (cookie != null) {
            entetes.set(HttpHeaders.COOKIE, cookie);
        }
        return entetes;
    }

    private static HttpHeaders json(String cookie) {
        var entetes = entetes(MediaTypes.HAL_JSON, cookie);
        entetes.setContentType(MediaType.APPLICATION_JSON);
        return entetes;
    }

    private static HttpHeaders formulaire(String cookie) {
        var entetes = entetes(MediaType.TEXT_HTML, cookie);
        entetes.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        return entetes;
    }

    private static LinkedMultiValueMap<String, String> champs(String... clesValeurs) {
        var champs = new LinkedMultiValueMap<String, String>();
        for (int i = 0; i < clesValeurs.length; i += 2) {
            champs.add(clesValeurs[i], clesValeurs[i + 1]);
        }
        return champs;
    }

    private static String cookieJeton(ResponseEntity<?> reponse) {
        String cookie = reponse.getHeaders().getOrEmpty(HttpHeaders.SET_COOKIE).stream()
                .filter(c -> c.startsWith("DONS_TOKEN=")).findFirst().orElseThrow();
        assertThat(cookie).contains("HttpOnly", "SameSite=Lax", "Path=/");
        return cookie.split(";", 2)[0];
    }

    private static String chemin(URI adresse) {
        return adresse.getRawQuery() == null ? adresse.getRawPath() : adresse.getRawPath() + "?" + adresse.getRawQuery();
    }

    private static String chemin(String adresse) {
        return chemin(URI.create(adresse));
    }

    private String publier(String cookie, String titre, String zone) {
        var corps = Map.of("titre", titre, "description", "Don entre particuliers", "etatObjet", "BON",
                "zoneGeographique", zone, "mainPropre", true, "envoiPossible", false, "motsCles", List.of("velo"));
        var creation = echanger(HttpMethod.POST, "/annonces", json(cookie), corps, JsonNode.class);
        assertThat(creation.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(creation.getHeaders().getLocation()).hasToString(creation.getBody().at("/_links/self/href").asText());
        return chemin(creation.getHeaders().getLocation());
    }

    @Test
    void parcoursDonneurEtDemandeurDeBoutEnBout() {
        String marque = "velo" + UUID.randomUUID().toString().substring(0, 8);

        // 1. Inscriptions : le donneur par formulaire HTML (303), le demandeur en JSON (201).
        var inscriptionDonneur = echanger(HttpMethod.POST, "/inscription", formulaire(null),
                champs("nom", "Donatien", "email", marque + "-donneur@example.org", "motDePasse", "mot de passe"),
                String.class);
        assertThat(inscriptionDonneur.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
        assertThat(inscriptionDonneur.getHeaders().getLocation()).hasToString("http://localhost:" + port + "/moi");
        String donneur = cookieJeton(inscriptionDonneur);
        var inscriptionDemandeur = echanger(HttpMethod.POST, "/inscription", json(null),
                Map.of("nom", "Delphine", "email", marque + "-demandeur@example.org", "motDePasse", "mot de passe"),
                JsonNode.class);
        assertThat(inscriptionDemandeur.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String demandeur = cookieJeton(inscriptionDemandeur);
        var profil = echanger(HttpMethod.GET, chemin(inscriptionDemandeur.getHeaders().getLocation()),
                entetes(MediaType.TEXT_HTML, demandeur), null, String.class);
        assertThat(profil.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(profil.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        assertThat(profil.getBody()).contains(marque + "-demandeur@example.org", "action=\"/deconnexion\"");

        // 2. Feuille de style publique, cache statique et revalidation par date.
        var css = echanger(HttpMethod.GET, "/style.css", entetes(MediaType.valueOf("text/css"), null), null, String.class);
        assertThat(css.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(css.getHeaders().getContentType().isCompatibleWith(MediaType.valueOf("text/css"))).isTrue();
        assertThat(css.getHeaders().getCacheControl()).contains("public", "max-age=3600").doesNotContain("no-store");
        assertThat(css.getHeaders().getLastModified()).isPositive();
        assertThat(css.getBody()).contains("#004C7A", "#C25934", "max-width: 1040px", "ui-monospace, monospace")
                .doesNotContain("linear-gradient", "backdrop-filter", "@import", "@keyframes", "url(http");
        var cssConditionnelle = entetes(MediaType.valueOf("text/css"), null);
        cssConditionnelle.set(HttpHeaders.IF_MODIFIED_SINCE, css.getHeaders().getFirst(HttpHeaders.LAST_MODIFIED));
        var cssIntacte = echanger(HttpMethod.GET, "/style.css", cssConditionnelle, null, String.class);
        assertThat(cssIntacte.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(cssIntacte.getBody()).isNull();

        // 3. Point d’entrée HAL+JSON (anonyme puis connecté) et accueil HTML avec l’en-tête commun.
        var indexAnonyme = echanger(HttpMethod.GET, "/", entetes(MediaTypes.HAL_JSON, null), null, JsonNode.class);
        assertThat(indexAnonyme.getStatusCode()).isEqualTo(HttpStatus.OK);
        var index = echanger(HttpMethod.GET, "/", entetes(MediaType.APPLICATION_JSON, demandeur), null, JsonNode.class);
        assertThat(index.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        LIENS_PUBLICS.forEach((relation, cheminAttendu) -> {
            assertThat(indexAnonyme.getBody().at("/_links/" + relation + "/href").asText()).as("lien anonyme %s", relation)
                    .isEqualTo("http://localhost:" + port + cheminAttendu);
            assertThat(index.getBody().at("/_links/" + relation + "/href").asText()).as("lien connecté %s", relation)
                    .isEqualTo("http://localhost:" + port + cheminAttendu);
        });
        for (String relation : LIENS_CONNECTES) {
            assertThat(indexAnonyme.getBody().at("/_links/" + relation).isMissingNode()).as("lien anonyme %s", relation)
                    .isTrue();
            assertThat(index.getBody().at("/_links/" + relation + "/href").asText()).as("lien connecté %s", relation)
                    .isEqualTo("http://localhost:" + port + "/" + relation);
        }
        var accueil = echanger(HttpMethod.GET, "/", entetes(MediaType.TEXT_HTML, demandeur), null, String.class);
        assertThat(accueil.getBody()).contains("href=\"/style.css\"", "href=\"/annonces\"", "href=\"/lots\"",
                "href=\"/favoris\"", "href=\"/recherches\"", "href=\"/notifications\"", "href=\"/conversations\"",
                "href=\"/moi\"", "action=\"/deconnexion\"").doesNotContain("href=\"/connexion\"");

        // 4. Première annonce, puis recherche sauvegardée depuis le formulaire pré-rempli de /annonces filtré.
        String annonce1 = publier(donneur, "Vélo de ville " + marque, "Clermont-Ferrand");
        String recherche = chemin(index.getBody().at("/_links/annonces/href").asText()) + "?q=" + marque + "&zone=Clermont";
        var listeAnonyme = echanger(HttpMethod.GET, recherche, entetes(MediaType.TEXT_HTML, null), null, String.class);
        assertThat(listeAnonyme.getBody()).contains("Vélo de ville " + marque).doesNotContain("Sauvegarder cette recherche");
        var liste = echanger(HttpMethod.GET, recherche, entetes(MediaType.TEXT_HTML, demandeur), null, String.class);
        assertThat(liste.getHeaders().getCacheControl()).isEqualTo("private, no-cache");
        assertThat(liste.getBody()).contains("Sauvegarder cette recherche", "action=\"/recherches\"",
                "name=\"texte\" value=\"" + marque + "\"", "name=\"zoneGeographique\" value=\"Clermont\"");
        var sauvegarde = echanger(HttpMethod.POST, "/recherches", formulaire(demandeur),
                champs("nom", marque, "texte", marque, "zoneGeographique", "Clermont", "notificationsActives", "true"),
                String.class);
        assertThat(sauvegarde.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
        assertThat(sauvegarde.getHeaders().getLocation().getPath()).isEqualTo("/recherches");

        // 5. La seconde annonce correspondante notifie le demandeur, qui acquitte la notification.
        String annonce2 = publier(donneur, "Vélo enfant " + marque, "Clermont-Ferrand");
        var notifications = echanger(HttpMethod.GET, index.getBody().at("/_links/notifications/href").asText(),
                entetes(MediaTypes.HAL_JSON, demandeur), null, JsonNode.class);
        assertThat(notifications.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        JsonNode notification = notifications.getBody().at("/_embedded/notifications");
        assertThat(notification).hasSize(1);
        assertThat(notification.get(0).get("lue").asBoolean()).isFalse();
        assertThat(chemin(notification.get(0).at("/_links/annonce/href").asText())).isEqualTo(annonce2);
        var avecPastille = echanger(HttpMethod.GET, "/notifications", entetes(MediaType.TEXT_HTML, demandeur), null,
                String.class);
        assertThat(avecPastille.getBody()).contains("class=\"pastille\"><span>1</span>", "Vélo enfant " + marque);
        var acquittement = echanger(HttpMethod.PATCH, notification.get(0).at("/_links/self/href").asText(),
                json(demandeur), Map.of("lue", true), JsonNode.class);
        assertThat(acquittement.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(acquittement.getBody().get("lue").asBoolean()).isTrue();
        var sansPastille = echanger(HttpMethod.GET, "/notifications", entetes(MediaType.TEXT_HTML, demandeur), null,
                String.class);
        assertThat(sansPastille.getBody()).doesNotContain("class=\"pastille\"");

        // 6. Mise en favori depuis le détail : la page personnalisée change d’ETag, puis redevient 304.
        var detail = echanger(HttpMethod.GET, annonce2, entetes(MediaType.TEXT_HTML, demandeur), null, String.class);
        assertThat(detail.getBody()).contains("Ajouter aux favoris", "Contacter le donneur", "action=\"/conversations\"",
                "name=\"annonceId\" value=\"" + annonce2.substring("/annonces/".length()) + "\"");
        String etagAvantFavori = detail.getHeaders().getETag();
        var favori = echanger(HttpMethod.PUT, annonce2.replace("/annonces/", "/favoris/"),
                entetes(MediaTypes.HAL_JSON, demandeur), null, String.class);
        assertThat(favori.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        var conditionnel = entetes(MediaType.TEXT_HTML, demandeur);
        conditionnel.setIfNoneMatch(etagAvantFavori);
        var detailFavori = echanger(HttpMethod.GET, annonce2, conditionnel, null, String.class);
        assertThat(detailFavori.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(detailFavori.getBody()).contains("Retirer des favoris").doesNotContain("Ajouter aux favoris");
        assertThat(detailFavori.getHeaders().getETag()).isNotEqualTo(etagAvantFavori);
        conditionnel.setIfNoneMatch(detailFavori.getHeaders().getETag());
        var detailIntact = echanger(HttpMethod.GET, annonce2, conditionnel, null, String.class);
        assertThat(detailIntact.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(detailIntact.getBody()).isNull();
        var parDate = entetes(MediaType.TEXT_HTML, demandeur);
        parDate.set(HttpHeaders.IF_MODIFIED_SINCE, detailFavori.getHeaders().getFirst(HttpHeaders.LAST_MODIFIED));
        var detailIntactParDate = echanger(HttpMethod.GET, annonce2, parDate, null, String.class);
        assertThat(detailIntactParDate.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(detailIntactParDate.getBody()).isNull();
        var favoris = echanger(HttpMethod.GET, index.getBody().at("/_links/favoris/href").asText(),
                entetes(MediaTypes.HAL_JSON, demandeur), null, JsonNode.class);
        assertThat(favoris.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        assertThat(chemin(favoris.getBody().at("/_embedded/annonces/0/_links/self/href").asText())).isEqualTo(annonce2);

        // 7. Le donneur regroupe ses deux annonces dans un lot.
        var creationLot = echanger(HttpMethod.POST, "/lots", json(donneur), Map.of("titre", "Lot vélos " + marque,
                "description", "Deux vélos", "annonceIds", List.of(idDe(annonce1), idDe(annonce2))), JsonNode.class);
        assertThat(creationLot.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String lot = chemin(creationLot.getHeaders().getLocation());
        var lotDonneur = echanger(HttpMethod.GET, lot, entetes(MediaType.TEXT_HTML, donneur), null, String.class);
        assertThat(lotDonneur.getBody()).contains("Supprimer le lot").doesNotContain("Contacter le donneur");
        var lotDemandeur = echanger(HttpMethod.GET, lot, entetes(MediaType.TEXT_HTML, demandeur), null, String.class);
        assertThat(lotDemandeur.getBody()).contains("Contacter le donneur", "action=\"/conversations\"",
                "name=\"lotId\" value=\"" + idDe(lot) + "\"").doesNotContain("Supprimer le lot");

        // 8. Échange de messages dans les deux sens à partir du formulaire du lot.
        var contact = echanger(HttpMethod.POST, "/conversations", formulaire(demandeur),
                champs("lotId", String.valueOf(idDe(lot)), "messageInitial", "Bonjour, le lot est-il disponible ?"),
                String.class);
        assertThat(contact.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
        String conversation = chemin(contact.getHeaders().getLocation());
        assertThat(conversation).matches("/conversations/[0-9]+");
        var reponse = echanger(HttpMethod.POST, conversation + "/messages", json(donneur),
                Map.of("contenu", "Oui, passez samedi."), JsonNode.class);
        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var relance = echanger(HttpMethod.POST, conversation + "/messages", formulaire(demandeur),
                champs("contenu", "Parfait, à samedi."), String.class);
        assertThat(relance.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
        var filDonneur = echanger(HttpMethod.GET, conversation, entetes(MediaTypes.HAL_JSON, donneur), null,
                JsonNode.class);
        assertThat(filDonneur.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        assertThat(filDonneur.getBody().at("/_embedded/messages")).hasSize(3);
        assertThat(chemin(filDonneur.getBody().at("/_links/lot/href").asText())).isEqualTo(lot);
        var filDemandeur = echanger(HttpMethod.GET, conversation, entetes(MediaType.TEXT_HTML, demandeur), null,
                String.class);
        assertThat(filDemandeur.getBody()).contains("Bonjour, le lot est-il disponible ?", "Oui, passez samedi.",
                "Parfait, à samedi.");

        // 9. Clôture du lot sous condition If-Match : 304 avec l’ETag courant, 412 avec l’ancien.
        var lecture = echanger(HttpMethod.GET, lot, entetes(MediaTypes.HAL_JSON, null), null, JsonNode.class);
        assertThat(lecture.getHeaders().getCacheControl()).isEqualTo("public, max-age=60");
        String etagLot = lecture.getHeaders().getETag();
        var lectureConditionnelle = entetes(MediaTypes.HAL_JSON, null);
        lectureConditionnelle.setIfNoneMatch(etagLot);
        var lotIntact = echanger(HttpMethod.GET, lot, lectureConditionnelle, null, String.class);
        assertThat(lotIntact.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(lotIntact.getBody()).isNull();
        assertThat(lotIntact.getHeaders().getETag()).isEqualTo(etagLot);
        var cloture = json(donneur);
        cloture.setIfMatch(etagLot.substring(0, etagLot.length() - 1) + "~inconnu\"");
        var forge = echanger(HttpMethod.PATCH, lot, cloture, Map.of("statut", "DONNE"), JsonNode.class);
        assertThat(forge.getStatusCode()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
        cloture.setIfMatch(etagLot);
        var lotDonne = echanger(HttpMethod.PATCH, lot, cloture, Map.of("statut", "DONNE"), JsonNode.class);
        assertThat(lotDonne.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(lotDonne.getBody().get("statut").asText()).isEqualTo("DONNE");
        var perime = echanger(HttpMethod.PATCH, lot, cloture, Map.of("titre", "Trop tard"), JsonNode.class);
        assertThat(perime.getStatusCode()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
        var lotModifie = echanger(HttpMethod.GET, lot, lectureConditionnelle, null, JsonNode.class);
        assertThat(lotModifie.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(lotModifie.getHeaders().getETag()).isNotEqualTo(etagLot);
        assertThat(lotModifie.getBody().at("/_embedded/annonces/0/statut").asText()).isEqualTo("DONNEE");
        assertThat(lotModifie.getBody().at("/_embedded/annonces/1/statut").asText()).isEqualTo("DONNEE");

        // 10. Déconnexion HTML : redirection vers l’accueil et effacement du cookie.
        var deconnexion = echanger(HttpMethod.POST, "/deconnexion", formulaire(demandeur), champs(), String.class);
        assertThat(deconnexion.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
        assertThat(deconnexion.getHeaders().getLocation().getPath()).isEqualTo("/");
        assertThat(deconnexion.getHeaders().getOrEmpty(HttpHeaders.SET_COOKIE)).singleElement().asString()
                .startsWith("DONS_TOKEN=;").contains("Max-Age=0");
    }

    private static long idDe(String chemin) {
        return Long.parseLong(chemin.substring(chemin.lastIndexOf('/') + 1));
    }
}
