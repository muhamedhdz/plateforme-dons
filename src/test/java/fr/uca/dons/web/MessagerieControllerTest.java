package fr.uca.dons.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAnnonce;
import fr.uca.dons.service.ServiceAuthentification;
import fr.uca.dons.service.ServiceLot;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.http.HttpHeaders.*;
import static org.springframework.http.MediaType.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class MessagerieControllerTest {
    private static final String HAL = "application/hal+json";
    private static final String CACHE_PRIVE = "private, no-store";
    private static final String EN_TETE_VARY = "Accept, Cookie, Authorization";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;
    @Autowired ServiceAnnonce annonces;
    @Autowired ServiceLot lots;

    private Long inscrire(String nom) {
        return comptes.inscrire(nom, UUID.randomUUID() + "@example.org", "mot de passe").id();
    }

    private String porteur(Long id) {
        return "Bearer " + jwt.creer(id);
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

    @Test
    void accesAnonymeRefuseAvecCachePriveEtVary() throws Exception {
        mvc.perform(get("/conversations").accept(HAL))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY))
                .andExpect(cookie().doesNotExist("JSESSIONID"))
                .andExpect(res -> assertThat(res.getRequest().getSession(false)).isNull());

        mvc.perform(get("/conversations").accept(TEXT_HTML))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY));

        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .content("{\"annonceId\":1}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE));

        mvc.perform(get("/conversations/1").accept(HAL))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/conversations/1/messages").contentType(APPLICATION_JSON).accept(HAL)
                .content("{\"contenu\":\"Bonjour\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void conversationSurAnnonceEchangeBidirectionnelDeduplicationEtControleAcces() throws Exception {
        Long donneur = inscrire("Alice");
        Long demandeur = inscrire("Bob");
        Long tiers = inscrire("Charlie");
        String jetonDonneur = porteur(donneur);
        String jetonDemandeur = porteur(demandeur);
        String jetonTiers = porteur(tiers);

        Long annonceId = creerAnnonce(donneur, "Vélo pliable");

        // Auto-conversation rejetée (409)
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDonneur)
                .content("{\"annonceId\":" + annonceId + ",\"messageInitial\":\"Moi-même\"}"))
                .andExpect(status().isConflict())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY));

        // Création d'une conversation par le demandeur avec message initial -> 201 Created
        var creation = mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"annonceId\":" + annonceId + ",\"messageInitial\":\"Bonjour, est-il disponible ?\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY))
                .andExpect(header().string(LOCATION, containsString("/conversations/")))
                .andExpect(jsonPath("$.annonceId").value(annonceId))
                .andExpect(jsonPath("$.annonceTitre").value("Vélo pliable"))
                .andExpect(jsonPath("$.lotId").value(nullValue()))
                .andExpect(jsonPath("$.donneurId").value(donneur))
                .andExpect(jsonPath("$.donneurNom").value("Alice"))
                .andExpect(jsonPath("$.demandeurId").value(demandeur))
                .andExpect(jsonPath("$.demandeurNom").value("Bob"))
                .andExpect(jsonPath("$.donneurEmail").doesNotExist())
                .andExpect(jsonPath("$.motDePasseHash").doesNotExist())
                .andExpect(jsonPath("$._embedded.messages", hasSize(1)))
                .andExpect(jsonPath("$._embedded.messages[0].contenu").value("Bonjour, est-il disponible ?"))
                .andExpect(jsonPath("$._embedded.messages[0].auteurId").value(demandeur))
                .andExpect(jsonPath("$._embedded.messages[0].dateEnvoi").isNotEmpty())
                .andExpect(jsonPath("$._links.self.href", containsString("/conversations/")))
                .andExpect(jsonPath("$._links.collection.href", endsWith("/conversations")))
                .andExpect(jsonPath("$._links.annonce.href", endsWith("/annonces/" + annonceId)))
                .andExpect(jsonPath("$._links.lot").doesNotExist())
                .andExpect(jsonPath("$._links.messages.href", endsWith("/messages")))
                .andReturn().getResponse();

        String chemin = URI.create(creation.getHeader(LOCATION)).getPath();
        Long conversationId = json.readTree(creation.getContentAsString()).get("id").asLong();

        // Pas de doublon : relancer POST /conversations pour (demandeur, annonce) réutilise la conversation (200)
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"annonceId\":" + annonceId + "}"))
                .andExpect(status().isOk())
                .andExpect(header().string(LOCATION, endsWith(chemin)))
                .andExpect(jsonPath("$.id").value(conversationId))
                .andExpect(jsonPath("$._embedded.messages", hasSize(1)));

        // Réutilisation avec un nouveau messageInitial : l'ajoute sans créer de doublon
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"annonceId\":" + annonceId + ",\"messageInitial\":\"Je peux passer demain.\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(LOCATION, endsWith(chemin)))
                .andExpect(jsonPath("$.id").value(conversationId))
                .andExpect(jsonPath("$._embedded.messages", hasSize(2)));

        // Le donneur répond via POST /conversations/{id}/messages -> 201 Created
        mvc.perform(post(chemin + "/messages").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDonneur)
                .content("{\"contenu\":\"Oui, demain à 18h devant la gare.\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY))
                .andExpect(header().string(LOCATION, endsWith(chemin)))
                .andExpect(jsonPath("$.auteurId").value(donneur))
                .andExpect(jsonPath("$.auteurNom").value("Alice"))
                .andExpect(jsonPath("$.contenu").value("Oui, demain à 18h devant la gare."))
                .andExpect(jsonPath("$.dateEnvoi").isNotEmpty())
                .andExpect(jsonPath("$._links.conversation.href", endsWith(chemin)));

        // Le demandeur répond à son tour -> ordre chronologique respecté
        mvc.perform(post(chemin + "/messages").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"contenu\":\"Parfait, à demain !\"}"))
                .andExpect(status().isCreated());

        // Consultation du détail par le donneur (HAL+JSON) : 4 messages dans l'ordre chronologique
        mvc.perform(get(chemin).accept(HAL).header(AUTHORIZATION, jetonDonneur))
                .andExpect(status().isOk())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY))
                .andExpect(jsonPath("$._embedded.messages", hasSize(4)))
                .andExpect(jsonPath("$._embedded.messages[0].contenu").value("Bonjour, est-il disponible ?"))
                .andExpect(jsonPath("$._embedded.messages[1].contenu").value("Je peux passer demain."))
                .andExpect(jsonPath("$._embedded.messages[2].contenu").value("Oui, demain à 18h devant la gare."))
                .andExpect(jsonPath("$._embedded.messages[3].contenu").value("Parfait, à demain !"));

        // GET /conversations/{id}/messages accessible aux participants
        mvc.perform(get(chemin + "/messages").accept(HAL).header(AUTHORIZATION, jetonDemandeur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.messages", hasSize(4)));

        // GET /conversations liste exactement 1 conversation pour le donneur et 1 pour le demandeur (pas de doublon)
        mvc.perform(get("/conversations").accept(HAL).header(AUTHORIZATION, jetonDonneur))
                .andExpect(status().isOk())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY))
                .andExpect(jsonPath("$._embedded.conversations", hasSize(1)))
                .andExpect(jsonPath("$._embedded.conversations[0].id").value(conversationId));
        mvc.perform(get("/conversations").accept(HAL).header(AUTHORIZATION, jetonDemandeur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.conversations", hasSize(1)));

        // Contrôle d'accès strict : le tiers ne voit rien dans sa liste et reçoit 403 sur lecture et écriture
        mvc.perform(get("/conversations").accept(HAL).header(AUTHORIZATION, jetonTiers))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.conversations", empty()));
        mvc.perform(get(chemin).accept(HAL).header(AUTHORIZATION, jetonTiers))
                .andExpect(status().isForbidden())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE));
        mvc.perform(get(chemin).accept(TEXT_HTML).header(AUTHORIZATION, jetonTiers))
                .andExpect(status().isForbidden());
        mvc.perform(get(chemin + "/messages").accept(HAL).header(AUTHORIZATION, jetonTiers))
                .andExpect(status().isForbidden());
        mvc.perform(post(chemin + "/messages").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonTiers)
                .content("{\"contenu\":\"Message non autorisé\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(chemin + "/messages").contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonTiers)
                .param("contenu", "Message HTML non autorisé"))
                .andExpect(status().isForbidden());
    }

    @Test
    void conversationSurLotLiensHypermediaEtReverseProxy() throws Exception {
        Long donneur = inscrire("Léa");
        Long demandeur = inscrire("Milo");
        String jetonDonneur = porteur(donneur);
        String jetonDemandeur = porteur(demandeur);

        Long lotId = creerLot(donneur, "Lot vaisselle");

        // Auto-conversation sur lot rejetée (409)
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDonneur)
                .content("{\"lotId\":" + lotId + "}"))
                .andExpect(status().isConflict());

        // Création sur lot sans message initial
        var creation = mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "dons.example.org")
                .header("X-Forwarded-Prefix", "/partage")
                .content("{\"lotId\":" + lotId + "}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(LOCATION, startsWith("https://dons.example.org/partage/conversations/")))
                .andExpect(jsonPath("$.lotId").value(lotId))
                .andExpect(jsonPath("$.lotTitre").value("Lot vaisselle"))
                .andExpect(jsonPath("$.annonceId").value(nullValue()))
                .andExpect(jsonPath("$._embedded.messages", empty()))
                .andExpect(jsonPath("$._links.lot.href")
                        .value("https://dons.example.org/partage/lots/" + lotId))
                .andExpect(jsonPath("$._links.annonce").doesNotExist())
                .andReturn().getResponse();

        JsonNode corps = json.readTree(creation.getContentAsString());
        Long conversationId = corps.get("id").asLong();

        // Pas de doublon sur (demandeur, lot)
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"lotId\":" + lotId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(conversationId));
    }

    @Test
    void validationsLimitesEtErreursMetier() throws Exception {
        Long donneur = inscrire("Nadia");
        Long demandeur = inscrire("Omar");
        String jetonDemandeur = porteur(demandeur);
        Long annonceId = creerAnnonce(donneur, "Lampe de bureau");
        Long lotId = creerLot(donneur, "Lot livres");

        // Ni annonce ni lot -> 400
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{}"))
                .andExpect(status().isBadRequest());

        // Annonce ET lot -> 400
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"annonceId\":" + annonceId + ",\"lotId\":" + lotId + "}"))
                .andExpect(status().isBadRequest());

        // Annonce / lot / conversation introuvables -> 404
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"annonceId\":9223372036854775807}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"lotId\":9223372036854775807}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/conversations/9223372036854775807").accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur))
                .andExpect(status().isNotFound());

        // Démarrer une conversation valide puis tester la validation des messages
        var creee = mvc.perform(post("/conversations").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"annonceId\":" + annonceId + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse();
        String chemin = URI.create(creee.getHeader(LOCATION)).getPath();

        // Message vide, blanc ou > 2000 car. -> 400
        mvc.perform(post(chemin + "/messages").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"contenu\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(chemin + "/messages").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"contenu\":\"" + "a".repeat(2001) + "\"}"))
                .andExpect(status().isBadRequest());

        // Exactement 2000 car. -> 201 Created
        mvc.perform(post(chemin + "/messages").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonDemandeur)
                .content("{\"contenu\":\"" + "b".repeat(2000) + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contenu").value("b".repeat(2000)));
    }

    @Test
    void renduHtmlFormulairesEtAnnonceSupprimeeDetachee() throws Exception {
        Long donneur = inscrire("Paul");
        Long demandeur = inscrire("Quentin");
        String jetonDonneur = porteur(donneur);
        String jetonDemandeur = porteur(demandeur);
        Long annonceId = creerAnnonce(donneur, "Table basse bois");

        // Démarrage via formulaire HTML -> 303 See Other vers /conversations/{id}
        var creation = mvc.perform(post("/conversations")
                .contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonDemandeur)
                .param("annonceId", annonceId.toString())
                .param("lotId", "")
                .param("messageInitial", "Intéressé par la table"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY))
                .andExpect(header().string(LOCATION, containsString("/conversations/")))
                .andReturn().getResponse();
        String chemin = URI.create(creation.getHeader(LOCATION)).getPath();

        // Envoi d'une réponse via formulaire HTML -> 303 See Other vers /conversations/{id}
        mvc.perform(post(chemin + "/messages")
                .contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonDonneur)
                .param("contenu", "Disponible ce samedi"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, endsWith(chemin)));

        // Rendu HTML liste et détail
        mvc.perform(get("/conversations").accept(TEXT_HTML).header(AUTHORIZATION, jetonDonneur))
                .andExpect(status().isOk())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY))
                .andExpect(content().contentTypeCompatibleWith(TEXT_HTML))
                .andExpect(content().string(containsString("Table basse bois")))
                .andExpect(content().string(containsString("Quentin")));

        mvc.perform(get(chemin).accept(TEXT_HTML).header(AUTHORIZATION, jetonDemandeur))
                .andExpect(status().isOk())
                .andExpect(header().string(CACHE_CONTROL, CACHE_PRIVE))
                .andExpect(header().string(VARY, EN_TETE_VARY))
                .andExpect(content().string(containsString("Table basse bois")))
                .andExpect(content().string(containsString("Intéressé par la table")))
                .andExpect(content().string(containsString("Disponible ce samedi")))
                .andExpect(content().string(containsString("action=\"" + chemin + "/messages\"")));

        // Suppression de l'annonce détache c.annonce = null : la conversation reste lisible en HTML et HAL+JSON
        annonces.supprimer(annonceId, donneur, v -> true);

        mvc.perform(get(chemin).accept(HAL).header(AUTHORIZATION, jetonDemandeur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annonceId").value(nullValue()))
                .andExpect(jsonPath("$._links.annonce").doesNotExist())
                .andExpect(jsonPath("$._embedded.messages", hasSize(2)));

        mvc.perform(get(chemin).accept(TEXT_HTML).header(AUTHORIZATION, jetonDemandeur))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Objet supprimé")))
                .andExpect(content().string(containsString("Disponible ce samedi")));
    }
}
