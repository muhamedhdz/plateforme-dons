package fr.uca.dons.web;

import com.jayway.jsonpath.JsonPath;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAnnonce;
import fr.uca.dons.service.ServiceAuthentification;
import fr.uca.dons.service.ServiceLot;
import fr.uca.dons.service.ServiceRechercheSauvegardee;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.HttpHeaders.*;
import static org.springframework.http.MediaType.APPLICATION_FORM_URLENCODED;
import static org.springframework.http.MediaType.TEXT_HTML;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class InterfaceWebTest {
    private static final String HAL = "application/hal+json";
    private static final List<String> NAVIGATION = List.of("href=\"/style.css\"", "href=\"/\"", "href=\"/annonces\"",
            "href=\"/lots\"", "href=\"/favoris\"", "href=\"/recherches\"", "href=\"/notifications\"",
            "href=\"/conversations\"");

    @Autowired MockMvc mvc;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;
    @Autowired ServiceAnnonce annonces;
    @Autowired ServiceLot lots;
    @Autowired ServiceRechercheSauvegardee recherches;

    private Long inscrire(String nom) {
        return comptes.inscrire(nom, UUID.randomUUID() + "@example.org", "mot de passe").id();
    }

    private String porteur(Long id) {
        return "Bearer " + jwt.creer(id);
    }

    private Long annonce(Long donneur, String titre) {
        return annonce(donneur, titre, List.of("bois"));
    }

    private Long annonce(Long donneur, String titre, List<String> motsCles) {
        return annonces.creer(donneur, new ServiceAnnonce.Saisie(titre, "Bon état", EtatObjet.BON, "Riom", true,
                false, motsCles, null)).id();
    }

    private String html(MockHttpServletRequestBuilder demande, int statut) throws Exception {
        return mvc.perform(demande.accept(TEXT_HTML)).andExpect(status().is(statut))
                .andExpect(header().string(VARY, "Accept, Cookie, Authorization"))
                .andReturn().getResponse().getContentAsString();
    }

    /** Soumet le formulaire « Sauvegarder cette recherche » tel que le navigateur l’enverrait. */
    private void sauvegarder(String connecte, String... champs) throws Exception {
        var formulaire = post("/recherches").header(AUTHORIZATION, connecte).accept(TEXT_HTML)
                .contentType(APPLICATION_FORM_URLENCODED).param("notificationsActives", "true");
        for (int i = 0; i < champs.length; i += 2) {
            formulaire.param(champs[i], champs[i + 1]);
        }
        mvc.perform(formulaire).andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, "http://localhost/recherches"));
    }

    /** La seule recherche sauvegardée d’un utilisateur fraîchement inscrit, en JSON. */
    private ResultActions seuleRecherche(String connecte) throws Exception {
        return mvc.perform(get("/recherches").accept(HAL).header(AUTHORIZATION, connecte)).andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.recherches.length()").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/annonces", "/lots", "/connexion", "/inscription"})
    void lesPagesPubliquesPartagentLEnTeteAnonyme(String chemin) throws Exception {
        assertThat(html(get(chemin), 200)).contains(NAVIGATION).contains("href=\"/connexion\"", "href=\"/inscription\"")
                .doesNotContain("action=\"/deconnexion\"", "class=\"pastille\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/moi", "/favoris", "/recherches", "/notifications", "/conversations", "/annonces/nouvelle"})
    void lesPagesPriveesAffichentProfilEtDeconnexion(String chemin) throws Exception {
        assertThat(html(get(chemin).header(AUTHORIZATION, porteur(inscrire("Lina"))), 200)).contains(NAVIGATION)
                .contains("href=\"/moi\"", "action=\"/deconnexion\"").doesNotContain("href=\"/connexion\"");
    }

    @Test
    void lesPagesDErreurUtilisentLeGabaritEtSuiventLeProxy() throws Exception {
        assertThat(html(get("/favoris"), 401)).contains(NAVIGATION).contains("Connexion requise.");
        assertThat(html(get("/annonces/9223372036854775807"), 404)).contains(NAVIGATION);
        assertThat(html(get("/annonces").header("X-Forwarded-Prefix", "/partage"), 200))
                .contains("href=\"/partage/style.css\"", "href=\"/partage/notifications\"");
        assertThat(html(get("/favoris").header("X-Forwarded-Prefix", "/partage"), 401))
                .contains("href=\"/partage/style.css\"", "href=\"/partage/annonces\"");
    }

    @Test
    void laPastilleCompteLesSeulesNotificationsNonLuesDeLUtilisateur() throws Exception {
        Long chercheur = inscrire("Inès");
        Long autre = inscrire("Hugo");
        Long donneur = inscrire("Paul");
        String marque = "lampe" + UUID.randomUUID().toString().substring(0, 8);
        assertThat(html(get("/").header(AUTHORIZATION, porteur(chercheur)), 200)).doesNotContain("class=\"pastille\"");
        recherches.creer(chercheur, new ServiceRechercheSauvegardee.Saisie(marque, marque, null, null, null, null,
                null, true, null, null));
        annonce(donneur, "Grande " + marque);
        annonce(donneur, "Petite " + marque);
        assertThat(html(get("/").header(AUTHORIZATION, porteur(chercheur)), 200))
                .contains("class=\"pastille\"><span>2</span>");
        assertThat(html(get("/").header(AUTHORIZATION, porteur(autre)), 200)).doesNotContain("class=\"pastille\"");
    }

    @Test
    void sansFiltreLaRechercheNEstPasProposeeALaSauvegarde() throws Exception {
        String connecte = porteur(inscrire("Rose"));
        assertThat(html(get("/annonces").param("q", "vélo"), 200)).doesNotContain("Sauvegarder cette recherche");
        String sansFiltre = html(get("/annonces").header(AUTHORIZATION, connecte), 200);
        assertThat(sansFiltre).doesNotContain("Sauvegarder cette recherche")
                .contains("<option value=\"\" selected=\"selected\">Par défaut (disponibles)</option>");
        assertThat(html(get("/annonces").header(AUTHORIZATION, connecte).param("q", "  ").param("zone", "")
                .param("motCle", " ").param("statut", "").param("tri", "titre").param("taille", "5")
                .param("page", "0"), 200)).doesNotContain("Sauvegarder cette recherche");
    }

    @Test
    void unFiltreParStatutEstUnFiltreActif() throws Exception {
        String connecte = porteur(inscrire("Rose"));
        String disponibles = html(get("/annonces").header(AUTHORIZATION, connecte).param("statut", "DISPONIBLE")
                .param("tri", "titre").param("taille", "5").param("page", "0"), 200);
        assertThat(disponibles).contains("Sauvegarder cette recherche", "action=\"/recherches\"",
                "type=\"hidden\" name=\"statut\" value=\"DISPONIBLE\"", "statut : DISPONIBLE")
                .doesNotContain("name=\"texte\" value=", "name=\"motsCles\" value=");

        String filtre = html(get("/annonces").header(AUTHORIZATION, connecte).param("q", " vélo ").param("etat", "BON")
                .param("mainPropre", "true").param("motCle", "sport"), 200);
        assertThat(filtre).contains("Sauvegarder cette recherche", "name=\"texte\" value=\"vélo\"",
                "name=\"etatObjet\" value=\"BON\"", "type=\"hidden\" name=\"motsCles\" value=\"sport\"",
                "name=\"mainPropre\" value=\"true\"", "name=\"nom\" required maxlength=\"255\" value=\"vélo\"")
                .doesNotContain("name=\"zoneGeographique\"", "name=\"envoiPossible\" value=",
                        "type=\"hidden\" name=\"statut\"");
    }

    @Test
    void laRechercheSauvegardeeConserveLeStatut() throws Exception {
        String connecte = porteur(inscrire("Ugo"));
        String reservees = html(get("/annonces").header(AUTHORIZATION, connecte).param("statut", "RESERVEE")
                .param("zone", "Lyon"), 200);
        assertThat(reservees).contains("type=\"hidden\" name=\"statut\" value=\"RESERVEE\"",
                "type=\"hidden\" name=\"zoneGeographique\" value=\"Lyon\"");

        sauvegarder(connecte, "nom", "Lyon", "zoneGeographique", "Lyon", "statut", "RESERVEE");
        seuleRecherche(connecte)
                .andExpect(jsonPath("$._embedded.recherches[0].statut").value("RESERVEE"))
                .andExpect(jsonPath("$._embedded.recherches[0]._links.executer.href")
                        .value("http://localhost/annonces?zone=Lyon&statut=RESERVEE"));
    }

    @Test
    void laRechercheSauvegardeeConserveTousLesMotsCles() throws Exception {
        String connecte = porteur(inscrire("Léa"));
        Long donneur = inscrire("Noé");
        String marque = UUID.randomUUID().toString().substring(0, 8);
        annonce(donneur, "Complet " + marque, List.of("sport", "ville"));
        annonce(donneur, "Partiel " + marque, List.of("sport"));

        String plusieursMots = html(get("/annonces").header(AUTHORIZATION, connecte).param("motCle", "sport", "ville"), 200);
        assertThat(plusieursMots).contains("Sauvegarder cette recherche",
                "type=\"hidden\" name=\"motsCles\" value=\"sport\"", "type=\"hidden\" name=\"motsCles\" value=\"ville\"",
                "mot-clé : sport", "mot-clé : ville");

        sauvegarder(connecte, "nom", "sport", "motsCles", "sport", "motsCles", "ville");
        String executer = "$._embedded.recherches[0]._links.executer.href";
        String adresse = JsonPath.read(seuleRecherche(connecte)
                .andExpect(jsonPath("$._embedded.recherches[0].motsCles[0]").value("sport"))
                .andExpect(jsonPath("$._embedded.recherches[0].motsCles[1]").value("ville"))
                .andExpect(jsonPath(executer).value("http://localhost/annonces?motCle=sport&motCle=ville"))
                .andReturn().getResponse().getContentAsString(), executer);

        mvc.perform(get(adresse).accept(HAL)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Complet " + marque)))
                .andExpect(content().string(not(containsString("Partiel " + marque))));
        assertThat(html(get(adresse).header(AUTHORIZATION, connecte), 200))
                .contains("name=\"motCle\" value=\"sport\"", "name=\"motCle\" value=\"ville\"", "Complet " + marque)
                .doesNotContain("Partiel " + marque);
    }

    @Test
    void actionsContextuellesDuDetailDAnnonceEtDeLot() throws Exception {
        Long donneur = inscrire("Marc");
        Long visiteur = inscrire("Zoé");
        Long chaise = annonce(donneur, "Chaise");
        Long table = annonce(donneur, "Table");
        Long lot = lots.creer(donneur, new ServiceLot.Saisie("Salon", "Ensemble", List.of(chaise, table), null)).id();

        assertThat(html(get("/annonces/" + chaise), 200)).contains("href=\"/connexion\"")
                .doesNotContain("action=\"/conversations\"", "Ajouter aux favoris", "Supprimer");
        assertThat(html(get("/annonces/" + chaise).header(AUTHORIZATION, porteur(donneur)), 200))
                .contains("Supprimer").doesNotContain("Contacter le donneur", "Ajouter aux favoris");
        assertThat(html(get("/annonces/" + chaise).header(AUTHORIZATION, porteur(visiteur)), 200))
                .contains("Contacter le donneur", "name=\"annonceId\" value=\"" + chaise + "\"",
                        "action=\"/favoris/" + chaise + "\"", "name=\"_method\" value=\"PUT\"", "Ajouter aux favoris")
                .doesNotContain("Supprimer");

        assertThat(html(get("/lots/" + lot), 200)).doesNotContain("action=\"/conversations\"");
        assertThat(html(get("/lots/" + lot).header(AUTHORIZATION, porteur(donneur)), 200))
                .doesNotContain("Contacter le donneur");
        assertThat(html(get("/lots/" + lot).header(AUTHORIZATION, porteur(visiteur)), 200))
                .contains("Contacter le donneur", "name=\"lotId\" value=\"" + lot + "\"")
                .doesNotContain("name=\"annonceId\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {HAL, "application/json"})
    void lePointDEntreeExposeToutesLesRessourcesCanoniques(String format) throws Exception {
        var anonyme = mvc.perform(get("/").accept(format)).andExpect(status().isOk())
                .andExpect(header().string(VARY, "Accept, Cookie, Authorization"));
        var connecte = mvc.perform(get("/").accept(format).header(AUTHORIZATION, porteur(inscrire("Yan"))))
                .andExpect(status().isOk()).andExpect(header().string(VARY, "Accept, Cookie, Authorization"))
                .andExpect(header().string(CACHE_CONTROL, "private, no-store"));
        for (String relation : List.of("annonces", "lots", "inscription", "connexion")) {
            anonyme.andExpect(jsonPath("$._links." + relation + ".href").value("http://localhost/" + relation));
            connecte.andExpect(jsonPath("$._links." + relation + ".href").value("http://localhost/" + relation));
        }
        anonyme.andExpect(jsonPath("$._links.self.href").value("http://localhost/"));
        connecte.andExpect(jsonPath("$._links.self.href").value("http://localhost/"));
        for (String relation : List.of("moi", "favoris", "recherches", "notifications", "conversations", "deconnexion")) {
            anonyme.andExpect(jsonPath("$._links." + relation).doesNotExist());
            connecte.andExpect(jsonPath("$._links." + relation + ".href").value("http://localhost/" + relation));
        }
    }

    @Test
    void leDonneurPeutModifierSonAnnonceEtSonLotAvecLEtagHtmlRecu() throws Exception {
        Long donneur = inscrire("Solène");
        String jeton = porteur(donneur);
        Long a1 = annonce(donneur, "Lampe");
        Long a2 = annonce(donneur, "Bureau");
        Long lot = lots.creer(donneur, new ServiceLot.Saisie("Bureau complet", "Ensemble", List.of(a1, a2), null)).id();

        String etagAnnonceHtml = mvc.perform(get("/annonces/" + a1).accept(TEXT_HTML).header(AUTHORIZATION, jeton))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader(ETAG);
        assertThat(etagAnnonceHtml).contains("~");
        mvc.perform(patch("/annonces/" + a1).accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED)
                .header(AUTHORIZATION, jeton).header(IF_MATCH, etagAnnonceHtml.replace("~", "~faux"))
                .param("titre", "Lampe refusée")).andExpect(status().isPreconditionFailed());
        mvc.perform(patch("/annonces/" + a1).accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED)
                .header(AUTHORIZATION, jeton).header(IF_MATCH, etagAnnonceHtml)
                .param("titre", "Lampe modifiée")).andExpect(status().isSeeOther());

        String etagLotHtml = mvc.perform(get("/lots/" + lot).accept(TEXT_HTML).header(AUTHORIZATION, jeton))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader(ETAG);
        assertThat(etagLotHtml).contains("~");
        mvc.perform(patch("/lots/" + lot).accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED)
                .header(AUTHORIZATION, jeton).header(IF_MATCH, etagLotHtml.replace("~", "~faux"))
                .param("titre", "Lot refusé")).andExpect(status().isPreconditionFailed());
        mvc.perform(patch("/lots/" + lot).accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED)
                .header(AUTHORIZATION, jeton).header(IF_MATCH, etagLotHtml)
                .param("titre", "Bureau mis à jour")).andExpect(status().isSeeOther());
    }

    @Test
    void laFeuilleDeStyleEstPubliqueEtMiseEnCache() throws Exception {
        mvc.perform(get("/style.css")).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"))
                .andExpect(header().string(CACHE_CONTROL, "max-age=3600, public"))
                .andExpect(header().exists(LAST_MODIFIED));
    }
}
