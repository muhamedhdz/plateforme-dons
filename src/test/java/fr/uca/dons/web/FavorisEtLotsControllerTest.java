package fr.uca.dons.web;

import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAnnonce;
import fr.uca.dons.service.ServiceAuthentification;
import java.net.URI;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.http.HttpHeaders.*;
import static org.springframework.http.MediaType.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class FavorisEtLotsControllerTest {
    private static final String HAL = "application/hal+json";
    @Autowired MockMvc mvc;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;
    @Autowired ServiceAnnonce annonces;

    private Long inscrire() {
        return comptes.inscrire("Lou", UUID.randomUUID() + "@example.org", "mot de passe").id();
    }

    private Long annonce(Long donneur, String titre) {
        return annonces.creer(donneur, new ServiceAnnonce.Saisie(titre, "Mobilier", EtatObjet.BON,
                "Riom", true, false, null, null)).id();
    }

    private String porteur(Long id) {
        return "Bearer " + jwt.creer(id);
    }

    @Test
    void lesFavorisSontPrivesIdempotentsEtPropresAuCompte() throws Exception {
        Long id = inscrire();
        String titulaire = porteur(id);
        String tiers = porteur(inscrire());
        Long chaise = annonce(id, "Chaise pliante");
        String chemin = "/favoris/" + chaise;
        mvc.perform(get("/favoris").accept(HAL)).andExpect(status().isUnauthorized())
                .andExpect(header().string(CACHE_CONTROL, "private, no-store"));
        mvc.perform(put("/favoris/9223372036854775807").header(AUTHORIZATION, titulaire).accept(HAL))
                .andExpect(status().isNotFound());
        mvc.perform(post(chemin).header(AUTHORIZATION, titulaire).accept(TEXT_HTML))
                .andExpect(status().isSeeOther()).andExpect(header().string(LOCATION, endsWith("/favoris")));
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(chemin).accept(HAL).header(AUTHORIZATION, titulaire)).andExpect(status().isNoContent());
        }
        mvc.perform(delete(chemin).accept(HAL).header(AUTHORIZATION, tiers)).andExpect(status().isNoContent());
        mvc.perform(get("/favoris").accept(HAL).header(AUTHORIZATION, titulaire))
                .andExpect(header().string(CACHE_CONTROL, "private, no-store"))
                .andExpect(header().string(VARY, "Accept, Cookie, Authorization"))
                .andExpect(jsonPath("$._embedded.annonces", hasSize(1)))
                .andExpect(jsonPath("$._embedded.annonces[0]._links.self.href", endsWith("/annonces/" + chaise)));
        mvc.perform(get("/favoris").accept(TEXT_HTML).header(AUTHORIZATION, titulaire))
                .andExpect(content().string(containsString("Chaise pliante")));
        mvc.perform(get("/favoris").accept(APPLICATION_JSON).header(AUTHORIZATION, tiers))
                .andExpect(content().string(not(containsString("Chaise pliante"))));
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(chemin).accept(HAL).header(AUTHORIZATION, titulaire)).andExpect(status().isNoContent());
        }
        mvc.perform(get("/favoris").accept(TEXT_HTML).header(AUTHORIZATION, titulaire))
                .andExpect(content().string(not(containsString("Chaise pliante"))));
    }

    private String saisie(Long premier, Long second) {
        return """
                {"titre":"Salle à manger","description":"Mobilier en bois","annonceIds":[%d,%d]}
                """.formatted(premier, second);
    }

    @Test
    void creationEtSuppressionParFormulaireConserventLesAnnonces() throws Exception {
        Long id = inscrire();
        String donneur = porteur(id);
        Long table = annonce(id, "Table de cuisine");
        Long chaise = annonce(id, "Chaise de cuisine");
        var reponse = mvc.perform(post("/lots").contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .header(AUTHORIZATION, donneur).param("titre", "Cuisine").param("description", "Bois massif")
                .param("annonceIds", table + "," + chaise)).andExpect(status().isSeeOther()).andReturn().getResponse();
        String chemin = URI.create(reponse.getHeader(LOCATION)).getPath();
        mvc.perform(delete("/annonces/" + table).accept(HAL).header(AUTHORIZATION, donneur))
                .andExpect(status().isConflict());
        mvc.perform(patch("/annonces/" + chaise).accept(HAL).contentType(APPLICATION_JSON)
                .header(AUTHORIZATION, donneur).content("{\"statut\":\"DONNEE\"}")).andExpect(status().isConflict());
        mvc.perform(post(chemin).accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED)
                .header(AUTHORIZATION, donneur).param("_method", "DELETE")).andExpect(status().isSeeOther());
        mvc.perform(post("/lots").accept(HAL).contentType(APPLICATION_JSON).header(AUTHORIZATION, donneur)
                .content(saisie(table, chaise))).andExpect(status().isCreated());
    }

    @Test
    void lotConditionnelClotureGroupeeEtDetachement() throws Exception {
        Long id = inscrire();
        Long autre = inscrire();
        String donneur = porteur(id);
        Long table = annonce(id, "Table");
        Long chaise = annonce(id, "Chaise");
        Long banc = annonce(id, "Banc");
        mvc.perform(post("/lots").contentType(APPLICATION_JSON).accept(HAL).header(AUTHORIZATION, donneur)
                .content(saisie(table, annonce(autre, "Fauteuil")))).andExpect(status().isForbidden());
        var creation = mvc.perform(post("/lots").contentType(APPLICATION_JSON).accept(HAL)
                .header(AUTHORIZATION, donneur).content(saisie(table, chaise))).andExpect(status().isCreated())
                .andExpect(jsonPath("$._links.annonce", hasSize(2))).andReturn().getResponse();
        String chemin = URI.create(creation.getHeader(LOCATION)).getPath();
        mvc.perform(post("/lots").contentType(APPLICATION_JSON).accept(HAL).header(AUTHORIZATION, donneur)
                .content(saisie(chaise, banc))).andExpect(status().isConflict());
        mvc.perform(get("/lots").accept(HAL)).andExpect(jsonPath("$._embedded.lots[*]._links.self.href",
                hasItem(endsWith(chemin))));
        mvc.perform(get("/lots").accept(TEXT_HTML)).andExpect(content().string(containsString(chemin)));
        mvc.perform(get(chemin).accept(TEXT_HTML).header(AUTHORIZATION, donneur))
                .andExpect(content().string(containsString("Supprimer le lot")));
        var lecture = mvc.perform(get(chemin).accept(HAL)).andExpect(status().isOk())
                .andExpect(header().string(CACHE_CONTROL, "public, max-age=60"))
                .andExpect(header().exists(LAST_MODIFIED)).andReturn().getResponse();
        String version = lecture.getHeader(ETAG);
        mvc.perform(get(chemin).accept(HAL).header(IF_NONE_MATCH, version)).andExpect(status().isNotModified());
        mvc.perform(get(chemin).accept(HAL).header(IF_MODIFIED_SINCE, lecture.getHeader(LAST_MODIFIED)))
                .andExpect(status().isNotModified());
        mvc.perform(delete(chemin).header(AUTHORIZATION, porteur(autre)).accept(HAL)).andExpect(status().isForbidden());
        mvc.perform(patch(chemin).accept(HAL).contentType(APPLICATION_JSON).header(IF_MATCH, version)
                .header(AUTHORIZATION, donneur).content("{\"annonceIds\":[" + table + "," + banc + "]}"))
                .andExpect(status().isOk());
        mvc.perform(patch(chemin).accept(HAL).contentType(APPLICATION_JSON).header(IF_MATCH, version)
                .header(AUTHORIZATION, donneur).content("{\"statut\":\"DONNE\"}")).andExpect(status().isPreconditionFailed());
        mvc.perform(post(chemin).accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED).header(AUTHORIZATION, donneur)
                .param("_method", "PATCH").param("statut", "DONNE")).andExpect(status().isSeeOther());
        mvc.perform(get(chemin).accept(APPLICATION_JSON)).andExpect(jsonPath("$.statut").value("DONNE"))
                .andExpect(jsonPath("$._embedded.annonces[*].statut", contains("DONNEE", "DONNEE")));
        mvc.perform(delete(chemin).accept(HAL).header(AUTHORIZATION, donneur).header(IF_MATCH, version))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(delete(chemin).accept(HAL).header(AUTHORIZATION, donneur)).andExpect(status().isNoContent());
        mvc.perform(get(chemin).accept(HAL)).andExpect(status().isNotFound());
        mvc.perform(get("/annonces/" + banc).accept(HAL)).andExpect(jsonPath("$.statut").value("DONNEE"));
        mvc.perform(get("/annonces/" + chaise).accept(HAL)).andExpect(jsonPath("$.statut").value("DISPONIBLE"));
    }
}
