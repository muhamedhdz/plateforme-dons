package fr.uca.dons.web;

import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.service.ServiceAuthentification;
import java.net.URI;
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
import static org.hamcrest.Matchers.*;
import static org.springframework.http.HttpHeaders.*;
import static org.springframework.http.MediaType.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AnnonceControllerTest {
    private static final String HAL = "application/hal+json";
    private static final String SAISIE = """
            {"titre":"Banc","description":"En chêne","zoneGeographique":"Riom","etatObjet":"BON",
             "mainPropre":true,"envoiPossible":false,"motsCles":[" Bois ","BOIS"]}
            """;
    @Autowired MockMvc mvc;
    @Autowired ServiceAuthentification comptes;
    @Autowired ServiceJwt jwt;

    private String porteur() {
        var utilisateur = comptes.inscrire("Camille", UUID.randomUUID() + "@example.org", "mot de passe");
        return "Bearer " + jwt.creer(utilisateur.id());
    }

    private ResultActions appeler(MockHttpServletRequestBuilder demande) throws Exception {
        return mvc.perform(demande).andExpect(resultat -> {
            assertThat(resultat.getRequest().getSession(false)).isNull();
            assertThat(resultat.getResponse().getHeaders(VARY)).contains("Accept, Cookie, Authorization");
        });
    }

    private String creer(String porteur) throws Exception {
        var reponse = appeler(post("/annonces").accept(HAL).contentType(APPLICATION_JSON)
                .header(AUTHORIZATION, porteur).content(SAISIE))
                .andExpect(status().isCreated()).andExpect(content().contentTypeCompatibleWith(HAL))
                .andExpect(jsonPath("$.statut").value("DISPONIBLE"))
                .andExpect(jsonPath("$.motsCles", contains("bois")))
                .andExpect(jsonPath("$._links.edit.href").isString())
                .andReturn().getResponse();
        return URI.create(reponse.getHeader(LOCATION)).getPath();
    }

    @Test
    void cycleJsonAvecLiensEtRequetesConditionnelles() throws Exception {
        String donneur = porteur();
        String chemin = creer(donneur);
        var publicJson = appeler(get(chemin).accept(APPLICATION_JSON)).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(APPLICATION_JSON))
                .andExpect(jsonPath("$._links.self.href", endsWith(chemin)))
                .andExpect(jsonPath("$._links.collection.href", endsWith("/annonces")))
                .andExpect(jsonPath("$._links.edit").doesNotExist()).andExpect(jsonPath("$._links.delete").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist()).andExpect(jsonPath("$.motDePasseHash").doesNotExist())
                .andExpect(header().string(CACHE_CONTROL, "public, max-age=60")).andReturn().getResponse();
        String etag = publicJson.getHeader(ETAG);
        appeler(get(chemin).accept(HAL).header(IF_NONE_MATCH, "W/" + etag)).andExpect(status().isNotModified());
        appeler(get(chemin).accept(HAL).header(IF_MODIFIED_SINCE, publicJson.getHeader(LAST_MODIFIED)))
                .andExpect(status().isNotModified());
        appeler(get(chemin).accept(HAL).header(AUTHORIZATION, donneur).header(IF_NONE_MATCH, etag))
                .andExpect(status().isOk()).andExpect(header().string(CACHE_CONTROL, "private, no-cache"))
                .andExpect(jsonPath("$._links.delete.href", endsWith(chemin)));

        var liste = appeler(get("/annonces").accept(HAL)).andExpect(status().isOk())
                .andExpect(jsonPath("$._links.self.href", endsWith("/annonces")))
                .andExpect(jsonPath("$._links.create.href", endsWith("/annonces")))
                .andExpect(jsonPath("$._embedded.annonces[*]._links.self.href", hasItem(endsWith(chemin))))
                .andExpect(jsonPath("$._embedded.annonces[*]._links.favori.href", hasItem(endsWith(chemin.replace("annonces","favoris")))))
                .andExpect(jsonPath("$._embedded.annonces[*]._links.donneur.href", hasItem(containsString("/utilisateurs/"))))
                .andReturn().getResponse();
        appeler(get("/annonces").accept(HAL).header(IF_NONE_MATCH, liste.getHeader(ETAG)))
                .andExpect(status().isNotModified());

        appeler(patch(chemin).accept(HAL).contentType(APPLICATION_JSON).header(AUTHORIZATION, donneur)
                .header(IF_MATCH, etag).content("{\"statut\":\"RESERVEE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("RESERVEE"))
                .andExpect(jsonPath("$.titre").value("Banc")).andExpect(jsonPath("$.motsCles", contains("bois")));
        appeler(delete(chemin).accept(HAL).header(AUTHORIZATION, donneur).header(IF_MATCH, etag))
                .andExpect(status().isPreconditionFailed());
        appeler(put(chemin).accept(HAL).contentType(APPLICATION_JSON).header(AUTHORIZATION, donneur).content(SAISIE))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("RESERVEE"));
        appeler(patch(chemin).accept(HAL).contentType(APPLICATION_JSON).header(AUTHORIZATION, donneur)
                .content("{\"motsCles\":[]}")).andExpect(status().isOk()).andExpect(jsonPath("$.motsCles").isEmpty());
        appeler(get("/annonces").accept(HAL).header(IF_NONE_MATCH, liste.getHeader(ETAG))).andExpect(status().isOk());
        appeler(delete(chemin).accept(HAL).header(AUTHORIZATION, donneur).header(IF_MATCH, "*"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        appeler(get(chemin).accept(HAL)).andExpect(status().isNotFound());
    }

    @Test
    void leProxyDetermineLocationEtLesLiensEtLeCacheHtmlConserveSesEntetes() throws Exception {
        var reponse = appeler(post("/annonces").accept(HAL).contentType(APPLICATION_JSON)
                .header(AUTHORIZATION, porteur()).header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "dons.example.org").header("X-Forwarded-Prefix", "/partage")
                .content(SAISIE)).andExpect(status().isCreated())
                .andExpect(header().string(LOCATION, startsWith("https://dons.example.org/partage/annonces/")))
                .andExpect(jsonPath("$._links.collection.href").value("https://dons.example.org/partage/annonces"))
                .andReturn().getResponse();
        String chemin = URI.create(reponse.getHeader(LOCATION)).getPath().substring("/partage".length());
        var page = appeler(get(chemin).accept(TEXT_HTML)).andExpect(status().isOk()).andReturn().getResponse();
        appeler(get(chemin).accept(TEXT_HTML).header(IF_NONE_MATCH, page.getHeader(ETAG)))
                .andExpect(status().isNotModified()).andExpect(content().string(""))
                .andExpect(header().string(ETAG, page.getHeader(ETAG)))
                .andExpect(header().string(CACHE_CONTROL, "public, max-age=60"));
    }

    @Test
    void formulairesHtmlDeCreationEditionEtSuppression() throws Exception {
        String donneur = porteur();
        appeler(get("/annonces").accept(TEXT_HTML)).andExpect(status().isOk())
                .andExpect(content().string(containsString("/annonces/nouvelle")));
        appeler(get("/annonces/nouvelle").accept(TEXT_HTML).header(AUTHORIZATION, donneur))
                .andExpect(status().isOk()).andExpect(content().string(containsString("name=\"etatObjet\"")));
        var creation = appeler(post("/annonces").accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED)
                .header(AUTHORIZATION, donneur).param("titre", "Table").param("description", "Table en pin")
                .param("etatObjet", "BON").param("zoneGeographique", "Riom")
                .param("envoiPossible", "true").param("motsCles", " bois , PIN, Bois"))
                .andExpect(status().isSeeOther()).andReturn().getResponse();
        String chemin = URI.create(creation.getHeader(LOCATION)).getPath();
        appeler(get(chemin).accept(TEXT_HTML)).andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Table en pin"), containsString("bois, pin"),
                        containsString("Camille"), not(containsString("Supprimer")))));
        appeler(get(chemin).accept(TEXT_HTML).header(AUTHORIZATION, donneur))
                .andExpect(content().string(allOf(containsString(chemin + "/edition"), containsString("Supprimer"))));
        appeler(get(chemin + "/edition").accept(TEXT_HTML).header(AUTHORIZATION, donneur)).andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("value=\"Table\""), containsString("value=\"PUT\""))));
        appeler(post(chemin).accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED)
                .header(AUTHORIZATION, donneur).param("_method", "PUT").param("titre", "Petite table")
                .param("description", "Table basse").param("etatObjet", "CORRECT").param("zoneGeographique", "Riom")
                .param("mainPropre", "true").param("statut", "DONNEE")).andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, endsWith(chemin)));
        appeler(get(chemin).accept(HAL)).andExpect(jsonPath("$.titre").value("Petite table"))
                .andExpect(jsonPath("$.statut").value("DONNEE")).andExpect(jsonPath("$.envoiPossible").value(false));
        appeler(post(chemin).accept(TEXT_HTML).contentType(APPLICATION_FORM_URLENCODED)
                .header(AUTHORIZATION, donneur).param("_method", "DELETE")).andExpect(status().isSeeOther())
                .andExpect(header().string(LOCATION, endsWith("/annonces")));
        appeler(get(chemin).accept(TEXT_HTML)).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {HAL, "text/html"})
    void erreursDeValidationEtAutorisations(String format) throws Exception {
        String donneur = porteur();
        String tiers = porteur();
        String chemin = creer(donneur);
        boolean html = "text/html".equals(format);
        var type = html ? APPLICATION_FORM_URLENCODED : APPLICATION_JSON;
        appeler(post("/annonces").accept(format).contentType(type)).andExpect(status().isUnauthorized());
        appeler(get("/annonces/nouvelle").accept(format)).andExpect(status().isUnauthorized());
        appeler(get(chemin + "/edition").accept(TEXT_HTML).header(AUTHORIZATION, tiers)).andExpect(status().isForbidden());
        appeler(patch(chemin).accept(format).contentType(type).content(html ? "" : "{}"))
                .andExpect(status().isUnauthorized());
        appeler(delete(chemin).accept(format)).andExpect(status().isUnauthorized());
        appeler(delete(chemin).accept(format).header(AUTHORIZATION, tiers)).andExpect(status().isForbidden());
        appeler(put(chemin).accept(format).contentType(type).content(html ? "" : "{}").header(AUTHORIZATION, tiers))
                .andExpect(status().isForbidden());
        appeler(delete("/annonces/9223372036854775807").accept(format).header(AUTHORIZATION, donneur))
                .andExpect(status().isNotFound());
        var invalide = patch(chemin).accept(format).contentType(type).header(AUTHORIZATION, donneur);
        if (html) {
            invalide.param("mainPropre", "false");
        } else {
            invalide.content("{\"mainPropre\":false}");
        }
        appeler(invalide).andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("au moins un mode de remise")));
        appeler(get(chemin).accept(HAL)).andExpect(jsonPath("$.mainPropre").value(true));
    }
}
