package fr.uca.dons.web;

import com.fasterxml.jackson.databind.JsonNode;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAnnonce;
import fr.uca.dons.service.ServiceAuthentification;
import fr.uca.dons.service.ServiceLot;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MessagerieHttpTest {
    @Autowired TestRestTemplate http;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;
    @Autowired ServiceAnnonce annonces;
    @Autowired ServiceLot lots;

    private Long inscrire(String nom) {
        return comptes.inscrire(nom, UUID.randomUUID() + "@example.org", "mot de passe").id();
    }

    private Long creerAnnonce(Long donneurId, String titre) {
        return annonces.creer(donneurId, new ServiceAnnonce.Saisie(
                titre, "Description de " + titre, EtatObjet.BON, "Clermont-Ferrand",
                true, true, List.of("don"), null)).id();
    }

    private Long creerLot(Long donneurId, String titre) {
        Long a1 = creerAnnonce(donneurId, titre + " objet 1");
        Long a2 = creerAnnonce(donneurId, titre + " objet 2");
        return lots.creer(donneurId, new ServiceLot.Saisie(
                titre, "Description du lot", List.of(a1, a2), null)).id();
    }

    private HttpHeaders entetesJsonProxy(Long utilisateurId) {
        var entetes = new HttpHeaders();
        entetes.setBearerAuth(jwt.creer(utilisateurId));
        entetes.setAccept(List.of(MediaType.APPLICATION_JSON));
        entetes.setContentType(MediaType.APPLICATION_JSON);
        entetes.set("X-Forwarded-Proto", "https");
        entetes.set("X-Forwarded-Host", "dons.example.org");
        entetes.set("X-Forwarded-Prefix", "/partage");
        return entetes;
    }

    @Test
    void acceptApplicationJsonEtReverseProxyTraversentTomcat() {
        Long donneur = inscrire("Camille");
        Long demandeur = inscrire("Noé");
        Long lotId = creerLot(donneur, "Lot cuisine");
        var entetes = entetesJsonProxy(demandeur);

        var creation = http.exchange("/conversations", HttpMethod.POST,
                new HttpEntity<>(Map.of("lotId", lotId, "messageInitial", "Bonjour pour le lot"), entetes),
                JsonNode.class);

        assertThat(creation.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(creation.getHeaders().getContentType()).isNotNull();
        assertThat(creation.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        assertThat(creation.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        assertThat(creation.getHeaders().getVary()).contains("Accept", "Cookie", "Authorization");

        JsonNode corps = creation.getBody();
        assertThat(corps).isNotNull();
        long conversationId = corps.get("id").asLong();
        String adresse = "https://dons.example.org/partage/conversations/" + conversationId;
        assertThat(creation.getHeaders().getLocation()).hasToString(adresse);
        assertThat(corps.at("/_links/self/href").asText()).isEqualTo(adresse);
        assertThat(corps.at("/_links/collection/href").asText())
                .isEqualTo("https://dons.example.org/partage/conversations");
        assertThat(corps.at("/_links/lot/href").asText())
                .isEqualTo("https://dons.example.org/partage/lots/" + lotId);
        assertThat(corps.at("/_links/messages/href").asText()).isEqualTo(adresse + "/messages");
        assertThat(corps.at("/_embedded/messages")).hasSize(1);

        var lecture = http.exchange("/conversations/" + conversationId, HttpMethod.GET,
                new HttpEntity<>(entetes), JsonNode.class);
        assertThat(lecture.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(lecture.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        assertThat(lecture.getHeaders().getVary()).contains("Accept", "Cookie", "Authorization");
        assertThat(lecture.getBody().at("/_links/self/href").asText()).isEqualTo(adresse);

        var liste = http.exchange("/conversations", HttpMethod.GET,
                new HttpEntity<>(entetes), JsonNode.class);
        assertThat(liste.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(liste.getBody().at("/_links/self/href").asText())
                .isEqualTo("https://dons.example.org/partage/conversations");
        assertThat(liste.getBody().at("/_embedded/conversations")).hasSize(1);

        var envoi = http.exchange("/conversations/" + conversationId + "/messages", HttpMethod.POST,
                new HttpEntity<>(Map.of("contenu", "Merci beaucoup"), entetesJsonProxy(donneur)),
                JsonNode.class);
        assertThat(envoi.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(envoi.getHeaders().getLocation()).hasToString(adresse);
        assertThat(envoi.getBody().at("/_links/conversation/href").asText()).isEqualTo(adresse);
    }

    @Test
    void deduplicationEstAtomiqueSousAppelsSimultanesSurLotEtAnnonce() throws Exception {
        Long donneur = inscrire("Hélène");
        Long demandeur = inscrire("Léo");
        Long lot1 = creerLot(donneur, "Lot outils");
        Long lot2 = creerLot(donneur, "Lot jardin");
        Long annonce1 = creerAnnonce(donneur, "Lampe atelier");
        Long annonce2 = creerAnnonce(donneur, "Tabouret bois");

        verifierDeduplicationSimultane(demandeur, Map.of("lotId", lot1), 4);
        verifierDeduplicationSimultane(demandeur, Map.of("annonceId", annonce1, "messageInitial", "Intéressé"), 4);

        // Le même demandeur peut ouvrir des conversations distinctes sur d'autres lots et annonces (NULLS DISTINCT)
        var autreLot = http.exchange("/conversations", HttpMethod.POST,
                new HttpEntity<>(Map.of("lotId", lot2), entetesJsonProxy(demandeur)), JsonNode.class);
        assertThat(autreLot.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var autreAnnonce = http.exchange("/conversations", HttpMethod.POST,
                new HttpEntity<>(Map.of("annonceId", annonce2), entetesJsonProxy(demandeur)), JsonNode.class);
        assertThat(autreAnnonce.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        var liste = http.exchange("/conversations", HttpMethod.GET,
                new HttpEntity<>(entetesJsonProxy(demandeur)), JsonNode.class);
        assertThat(liste.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(liste.getBody().at("/_embedded/conversations")).hasSize(4);

        // La suppression de deux annonces détache leurs conversations (annonce_id = NULL) sans conflit d'unicité
        annonces.supprimer(annonce1, donneur, v -> true);
        annonces.supprimer(annonce2, donneur, v -> true);
        var apresSuppression = http.exchange("/conversations", HttpMethod.GET,
                new HttpEntity<>(entetesJsonProxy(demandeur)), JsonNode.class);
        assertThat(apresSuppression.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(apresSuppression.getBody().at("/_embedded/conversations")).hasSize(4);
    }

    private void verifierDeduplicationSimultane(Long demandeurId, Map<String, Object> corpsRequete,
                                                int concurrence) throws Exception {
        var barriere = new CyclicBarrier(concurrence);
        var pool = Executors.newFixedThreadPool(concurrence);
        try {
            List<Callable<ResponseEntity<JsonNode>>> taches = new ArrayList<>();
            for (int i = 0; i < concurrence; i++) {
                taches.add(() -> {
                    var entetes = entetesJsonProxy(demandeurId);
                    barriere.await(5, TimeUnit.SECONDS);
                    return http.exchange("/conversations", HttpMethod.POST,
                            new HttpEntity<>(corpsRequete, entetes), JsonNode.class);
                });
            }
            List<Future<ResponseEntity<JsonNode>>> futurs = new ArrayList<>();
            for (var tache : taches) {
                futurs.add(pool.submit(tache));
            }
            List<ResponseEntity<JsonNode>> reponses = new ArrayList<>();
            for (var futur : futurs) {
                reponses.add(futur.get(15, TimeUnit.SECONDS));
            }

            long creations = reponses.stream()
                    .filter(r -> r.getStatusCode().equals(HttpStatus.CREATED)).count();
            long reutilisation = reponses.stream()
                    .filter(r -> r.getStatusCode().equals(HttpStatus.OK)).count();
            assertThat(creations).isEqualTo(1);
            assertThat(reutilisation).isEqualTo(concurrence - 1);

            Long idCommun = reponses.getFirst().getBody().get("id").asLong();
            String locationCommune = "https://dons.example.org/partage/conversations/" + idCommun;
            for (var reponse : reponses) {
                assertThat(reponse.getBody().get("id").asLong()).isEqualTo(idCommun);
                assertThat(reponse.getHeaders().getLocation()).hasToString(locationCommune);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
