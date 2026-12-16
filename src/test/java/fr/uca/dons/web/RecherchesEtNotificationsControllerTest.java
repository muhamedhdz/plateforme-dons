package fr.uca.dons.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAnnonce;
import fr.uca.dons.service.ServiceAuthentification;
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
class RecherchesEtNotificationsControllerTest {
    private static final String HAL = "application/hal+json";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;
    @Autowired ServiceAnnonce annonces;

    private Long inscrire(String nom) {
        return comptes.inscrire(nom, UUID.randomUUID() + "@example.org", "mot de passe").id();
    }

    private String porteur(Long id) {
        return "Bearer " + jwt.creer(id);
    }

    private Long publier(Long donneur, String titre, String description, EtatObjet etat,
                         String zone, boolean mainPropre, boolean envoiPossible, List<String> motsCles) {
        return annonces.creer(donneur, new ServiceAnnonce.Saisie(
                titre, description, etat, zone, mainPropre, envoiPossible, motsCles, null)).id();
    }

    @Test
    void accesAnonymeRefuseEtIsolationEntreUtilisateurs() throws Exception {
        Long alice = inscrire("Alice");
        Long bob = inscrire("Bob");
        String jetonAlice = porteur(alice);
        String jetonBob = porteur(bob);

        mvc.perform(get("/recherches").accept(HAL))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(CACHE_CONTROL, "private, no-store"))
                .andExpect(header().string(VARY, "Accept, Cookie, Authorization"));
        mvc.perform(get("/notifications").accept(HAL))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(CACHE_CONTROL, "private, no-store"))
                .andExpect(header().string(VARY, "Accept, Cookie, Authorization"));

        var creee = mvc.perform(post("/recherches").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonAlice)
                .content("{\"nom\":\"Meubles bois\",\"texte\":\"table\",\"zoneGeographique\":\"Clermont\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(CACHE_CONTROL, "private, no-store"))
                .andExpect(header().string(VARY, "Accept, Cookie, Authorization"))
                .andExpect(jsonPath("$.notificationsActives").value(true))
                .andReturn().getResponse();
        String cheminRecherche = URI.create(creee.getHeader(LOCATION)).getPath();

        // Bob ne peut ni consulter, ni modifier, ni supprimer la recherche d'Alice
        mvc.perform(get(cheminRecherche).accept(HAL).header(AUTHORIZATION, jetonBob))
                .andExpect(status().isForbidden());
        mvc.perform(patch(cheminRecherche).contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonBob).content("{\"notificationsActives\":false}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete(cheminRecherche).accept(HAL).header(AUTHORIZATION, jetonBob))
                .andExpect(status().isForbidden());

        // Recherche introuvable -> 404
        mvc.perform(get("/recherches/9223372036854775807").accept(HAL).header(AUTHORIZATION, jetonAlice))
                .andExpect(status().isNotFound());
        // Nom manquant -> 400
        mvc.perform(post("/recherches").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonAlice).content("{\"nom\":\"   \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cycleCompletRecherchesLienExecuterEtNotificationsAutomatiques() throws Exception {
        Long chercheur = inscrire("Camille");
        Long donneur = inscrire("Léo");
        String jetonChercheur = porteur(chercheur);
        String jetonDonneur = porteur(donneur);
        String tagUnique = "velo-" + UUID.randomUUID().toString().substring(0, 8);

        // 1. Création de la recherche sauvegardée avec critères
        var creation = mvc.perform(post("/recherches").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonChercheur)
                .content("""
                        {
                          "nom": "Vélos Clermont",
                          "texte": "%s",
                          "zoneGeographique": "Clermont",
                          "etatObjet": "BON",
                          "motCle": "Sport",
                          "mainPropre": true,
                          "envoiPossible": false
                        }
                        """.formatted(tagUnique)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.notificationsActives").value(true))
                .andReturn().getResponse();
        String cheminRecherche = URI.create(creation.getHeader(LOCATION)).getPath();
        JsonNode corpsCreation = json.readTree(creation.getContentAsString());
        Long rechercheId = corpsCreation.get("id").asLong();

        // Vérification du lien hypermédia executer en HAL+JSON et sous reverse proxy
        var listeHal = mvc.perform(get("/recherches").accept(HAL).header(AUTHORIZATION, jetonChercheur)
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "dons.example.org"))
                .andExpect(status().isOk())
                .andExpect(header().string(CACHE_CONTROL, "private, no-store"))
                .andExpect(header().string(VARY, "Accept, Cookie, Authorization"))
                .andExpect(jsonPath("$._embedded.recherches", hasSize(1)))
                .andExpect(jsonPath("$._embedded.recherches[0]._links.executer.href",
                        startsWith("https://dons.example.org/annonces?")))
                .andReturn().getResponse();
        String hrefExecuter = json.readTree(listeHal.getContentAsString())
                .at("/_embedded/recherches/0/_links/executer/href").asText();
        assertThat(hrefExecuter)
                .contains("q=" + tagUnique)
                .contains("zone=Clermont")
                .contains("etat=BON")
                .contains("motCle=Sport")
                .contains("mainPropre=true")
                .contains("envoiPossible=false");

        // Vérification du rendu HTML de /recherches
        mvc.perform(get("/recherches").accept(TEXT_HTML).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vélos Clermont")))
                .andExpect(content().string(containsString("/annonces?q=" + tagUnique)));

        // 2. Annonce du même utilisateur -> aucune notification
        publier(chercheur, "Super " + tagUnique, "Mon propre vélo", EtatObjet.BON,
                "Clermont-Ferrand", true, false, List.of("sport"));

        // 3. Annonce d'un autre donneur ne correspondant pas (mauvais état) -> aucune notification
        publier(donneur, "Super " + tagUnique, "État neuf", EtatObjet.NEUF,
                "Clermont-Ferrand", true, false, List.of("sport"));

        // 4. Annonce d'un autre donneur correspondant -> déclenche une notification !
        Long annonceMatch1 = publier(donneur, "Grand " + tagUnique.toUpperCase(), "Très pratique",
                EtatObjet.BON, "Clermont-Ferrand", true, false, List.of("sport", "ville"));

        // Exécuter le lien hypermédia executer retrouve bien l'annonce correspondante
        URI uriExecuter = URI.create(hrefExecuter);
        mvc.perform(get(uriExecuter.getRawPath() + "?" + uriExecuter.getRawQuery()).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.annonces[*].id", hasItem(annonceMatch1.intValue())));

        // 5. Désactivation des notifications via PATCH /recherches/{id}
        mvc.perform(patch(cheminRecherche).contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonChercheur)
                .content("{\"notificationsActives\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationsActives").value(false))
                .andExpect(jsonPath("$.nom").value("Vélos Clermont"));

        // Annonce correspondante publiée alors que notificationsActives = false -> aucune nouvelle notification
        publier(donneur, "Autre " + tagUnique, "Pendant la pause", EtatObjet.BON,
                "Clermont-Ferrand", true, false, List.of("sport"));

        // 6. Réactivation + deuxième annonce correspondante
        mvc.perform(patch(cheminRecherche).contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonChercheur)
                .content("{\"notificationsActives\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationsActives").value(true));

        Long annonceMatch2 = publier(donneur, "Second " + tagUnique, "Deuxième don",
                EtatObjet.BON, "Clermont-Ferrand", true, false, List.of("sport"));

        // 7. Consultation GET /notifications (HAL+JSON, tri plus récentes d'abord, _links vers annonce et recherche)
        var notifsReponse = mvc.perform(get("/notifications").accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(header().string(CACHE_CONTROL, "private, no-store"))
                .andExpect(header().string(VARY, "Accept, Cookie, Authorization"))
                .andExpect(jsonPath("$._embedded.notifications", hasSize(2)))
                .andExpect(jsonPath("$._embedded.notifications[0].annonceId").value(annonceMatch2))
                .andExpect(jsonPath("$._embedded.notifications[1].annonceId").value(annonceMatch1))
                .andExpect(jsonPath("$._embedded.notifications[0].lue").value(false))
                .andExpect(jsonPath("$._embedded.notifications[0]._links.annonce.href",
                        endsWith("/annonces/" + annonceMatch2)))
                .andExpect(jsonPath("$._embedded.notifications[0]._links.recherche.href",
                        endsWith("/recherches/" + rechercheId)))
                .andReturn().getResponse();

        JsonNode notifsJson = json.readTree(notifsReponse.getContentAsString()).at("/_embedded/notifications");
        Long notifRecenteId = notifsJson.get(0).get("id").asLong();
        Long notifAncienneId = notifsJson.get(1).get("id").asLong();

        // Rendu HTML de /notifications
        mvc.perform(get("/notifications").accept(TEXT_HTML).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vélos Clermont")))
                .andExpect(content().string(containsString("/annonces/" + annonceMatch2)));

        // Le donneur n'a reçu aucune notification et ne peut pas acquitter celle du chercheur (403)
        mvc.perform(get("/notifications").accept(HAL).header(AUTHORIZATION, jetonDonneur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.notifications", empty()));
        mvc.perform(patch("/notifications/" + notifRecenteId).accept(HAL)
                .header(AUTHORIZATION, jetonDonneur))
                .andExpect(status().isForbidden());

        // 8. Acquittement PATCH /notifications/{id} (avec corps JSON, puis sans corps -> idempotent)
        mvc.perform(patch("/notifications/" + notifRecenteId).contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonChercheur).content("{\"lue\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lue").value(true));

        // Tenter d'annuler la lecture avec {"lue":false} est refusé (400) et la notification reste lue
        mvc.perform(patch("/notifications/" + notifRecenteId).contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, jetonChercheur).content("{\"lue\":false}"))
                .andExpect(status().isBadRequest());

        // Filtre ?nonLues=true ne retourne plus que la notification encore non lue
        mvc.perform(get("/notifications?nonLues=true").accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.notifications", hasSize(1)))
                .andExpect(jsonPath("$._embedded.notifications[0].id").value(notifAncienneId));

        // Acquittement sans corps en HAL+JSON -> passe à lue = true
        mvc.perform(patch("/notifications/" + notifAncienneId).accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lue").value(true));
        mvc.perform(get("/notifications?nonLues=true").accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.notifications", empty()));

        // 9. Suppression de la recherche sauvegardée purge ses notifications sans erreur de contrainte FK
        mvc.perform(delete(cheminRecherche).accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isNoContent());
        mvc.perform(get(cheminRecherche).accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isNotFound());
        mvc.perform(get("/notifications").accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.notifications", empty()));
    }

    @Test
    void actionsFormulairesHtmlRecherchesEtNotifications() throws Exception {
        Long chercheur = inscrire("Nora");
        Long donneur = inscrire("Tom");
        String jetonChercheur = porteur(chercheur);
        String motUnique = "guitare-" + UUID.randomUUID().toString().substring(0, 8);

        // Création via formulaire HTML
        mvc.perform(post("/recherches").contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonChercheur)
                .param("nom", "Musique")
                .param("texte", motUnique)
                .param("zoneGeographique", "Clermont")
                .param("etatObjet", "BON")
                .param("mainPropre", "true")
                .param("notificationsActives", "true"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, endsWith("/recherches")));

        var liste = mvc.perform(get("/recherches").accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        Long rechercheId = json.readTree(liste.getContentAsString()).at("/_embedded/recherches/0/id").asLong();

        // Détail HTML d'une recherche : expose un formulaire PATCH d'édition pré-rempli avec les critères
        String htmlDetail = mvc.perform(get("/recherches/" + rechercheId).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(htmlDetail)
                .contains("Musique")
                .contains("action=\"/recherches/" + rechercheId + "\"")
                .contains("name=\"zoneGeographique\"")
                .contains("value=\"Clermont\"")
                .contains("name=\"texte\"")
                .contains("name=\"etatObjet\"")
                .contains("name=\"motCle\"")
                .contains("name=\"mainPropre\"")
                .contains("name=\"envoiPossible\"");

        // Publication d'une annonce correspondante -> notification acquittée via formulaire HTML (_method=PATCH)
        publier(donneur, "Belle " + motUnique, "Acoustique", EtatObjet.BON, "Clermont-Ferrand", true, true, List.of());
        var notifs = mvc.perform(get("/notifications").accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        Long notifId = json.readTree(notifs.getContentAsString()).at("/_embedded/notifications/0/id").asLong();

        mvc.perform(post("/notifications/" + notifId).contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonChercheur).param("_method", "PATCH"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, endsWith("/notifications")));
        mvc.perform(get("/notifications?nonLues=true").accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(jsonPath("$._embedded.notifications", empty()));

        // Mise à jour des critères via le formulaire HTML (_method=PATCH) : zone Clermont -> Vichy, effacement texte/etatObjet/mainPropre
        mvc.perform(post("/recherches/" + rechercheId).contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonChercheur)
                .param("_method", "PATCH")
                .param("nom", "Musique Vichy")
                .param("texte", "   ")
                .param("zoneGeographique", "Vichy")
                .param("etatObjet", "")
                .param("motCle", "acoustique")
                .param("mainPropre", "")
                .param("envoiPossible", "true")
                .param("notificationsActives", "false"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, endsWith("/recherches")));
        mvc.perform(get("/recherches/" + rechercheId).accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Musique Vichy"))
                .andExpect(jsonPath("$.texte").value(nullValue()))
                .andExpect(jsonPath("$.zoneGeographique").value("Vichy"))
                .andExpect(jsonPath("$.etatObjet").value(nullValue()))
                .andExpect(jsonPath("$.motCle").value("acoustique"))
                .andExpect(jsonPath("$.mainPropre").value(nullValue()))
                .andExpect(jsonPath("$.envoiPossible").value(true))
                .andExpect(jsonPath("$.notificationsActives").value(false));

        // Bascule seule des notifications via le bouton dédié : conserve les critères existants
        mvc.perform(post("/recherches/" + rechercheId).contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonChercheur)
                .param("_method", "PATCH")
                .param("notificationsActives", "true"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, endsWith("/recherches")));
        mvc.perform(get("/recherches/" + rechercheId).accept(HAL).header(AUTHORIZATION, jetonChercheur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zoneGeographique").value("Vichy"))
                .andExpect(jsonPath("$.envoiPossible").value(true))
                .andExpect(jsonPath("$.notificationsActives").value(true));

        // Suppression via formulaire HTML (_method=DELETE)
        mvc.perform(post("/recherches/" + rechercheId).contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, jetonChercheur).param("_method", "DELETE"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, endsWith("/recherches")));
    }
}
