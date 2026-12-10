package fr.uca.dons.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.sql.Timestamp;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.HttpHeaders.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Sql("/recherche-annonces.sql")
class RechercheAnnonceTest {
    private static final String HAL = "application/hal+json";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate base;

    private ResultActions rechercher(MockHttpServletRequestBuilder demande) throws Exception {
        return mvc.perform(demande.accept(HAL)).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(HAL));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "q|VéL|Antivol/vélo", "q|%_|vélo", "zone|Om n|vélo", "etat|BON|casque/vélo",
            "motCle|RoUe|Antivol/vélo", "motCle|ville,route|vélo", "mainPropre|false|Antivol",
            "mainPropre|true|casque/vélo", "envoiPossible|false|vélo", "envoiPossible|true|casque/Antivol",
            "statut|RESERVEE|Sacoche", "tri|recent|casque/Antivol/vélo", "tri|ancien|vélo/Antivol/casque",
            "tri|titre|Antivol/casque/vélo"
    })
    void chaqueCritereEtChaqueTri(String parametre, String valeur, String titres) throws Exception {
        rechercher(get("/annonces").param(parametre, valeur))
                .andExpect(jsonPath("$._embedded.annonces[*].titre", contains(titres.split("/"))));
    }

    @Test
    void criteresCumulesEtTousLesMotsCles() throws Exception {
        rechercher(get("/annonces").param("q", "vélo").param("zone", "riom").param("etat", "BON")
                .param("mainPropre", "true").param("envoiPossible", "false").param("statut", "RESERVEE")
                .param("motCle", " SPORT ", "ROUE", "sport", " "))
                .andExpect(jsonPath("$._embedded.annonces[*].titre", contains("Sacoche")));
        rechercher(get("/annonces").param("motCle", "SPORT", "ROUE"))
                .andExpect(jsonPath("$._embedded.annonces[*].titre", contains("Antivol", "vélo")));
        rechercher(get("/annonces").param("motCle", "roue", "introuvable"))
                .andExpect(jsonPath("$._embedded.annonces").isEmpty());
    }

    private MockHttpServletRequestBuilder pageIntermediaire() {
        return get("/annonces").param("motCle", "sport", "été & A+B").param("tri", "titre")
                .param("statut", "DISPONIBLE").param("taille", "1").param("page", "1");
    }

    @Test
    void lesLiensConserventLesFiltresEtReproduisentLaPageDemandee() throws Exception {
        var reponse = rechercher(pageIntermediaire())
                .andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.taille").value(1))
                .andExpect(jsonPath("$.totalElements").value(3)).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$._embedded.annonces[*].titre", contains("casque")))
                .andReturn().getResponse();
        var liens = json.readTree(reponse.getContentAsByteArray()).get("_links");
        for (var lien : Map.of("first", 0, "prev", 0, "self", 1, "next", 2, "last", 2).entrySet()) {
            String adresse = liens.at("/" + lien.getKey() + "/href").asText();
            assertThat(adresse).contains("motCle=sport", "motCle=%C3%A9t%C3%A9%20%26%20A%2BB",
                    "tri=titre", "statut=DISPONIBLE", "taille=1", "page=" + lien.getValue());
            rechercher(get(URI.create(adresse))).andExpect(jsonPath("$.page").value(lien.getValue()))
                    .andExpect(jsonPath("$.totalElements").value(3));
        }
    }

    @Test
    void pageParDefautEtAuDelaDesResultats() throws Exception {
        rechercher(get("/annonces")).andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.taille").value(10))
                .andExpect(jsonPath("$.totalElements").value(3)).andExpect(jsonPath("$._links.prev").doesNotExist())
                .andExpect(jsonPath("$._links.next").doesNotExist());
        rechercher(get("/annonces").param("page", "20").param("taille", "2"))
                .andExpect(jsonPath("$._embedded.annonces").isEmpty()).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$._links.last.href", containsString("page=1")))
                .andExpect(jsonPath("$._links.prev.href", containsString("page=1")))
                .andExpect(jsonPath("$._links.next").doesNotExist());
    }

    @Test
    void cacheSelonLaRechercheEtNegociationJson() throws Exception {
        var reponse = rechercher(get("/annonces").param("q", "Vélo")).andReturn().getResponse();
        mvc.perform(get("/annonces").param("q", "Vélo").header(IF_NONE_MATCH, reponse.getHeader(ETAG)).accept(HAL))
                .andExpect(status().isNotModified());
        mvc.perform(get("/annonces").param("q", "Vél").header(IF_NONE_MATCH, reponse.getHeader(ETAG))
                .accept("application/json")).andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.annonces[*].titre", contains("Antivol", "vélo")))
                .andExpect(jsonPath("$._links.self.href").exists());
    }

    @Test
    void cacheInvalideQuandUneAnnonceQuitteLesResultats() throws Exception {
        var reponse = rechercher(get("/annonces").param("q", "Vélo")).andReturn().getResponse();
        long modification = reponse.getDateHeader(LAST_MODIFIED) + 2000;
        base.update("update annonce set statut = 'RESERVEE', date_modification = ? where id = ?",
                new Timestamp(modification), 10002);
        rechercher(get("/annonces").param("q", "Vélo").header(IF_MODIFIED_SINCE, reponse.getHeader(LAST_MODIFIED)))
                .andExpect(header().dateValue(LAST_MODIFIED, modification))
                .andExpect(jsonPath("$._embedded.annonces[*].titre", contains("vélo")));
    }

    @Test
    void liensDeRechercheDerriereLeProxy() throws Exception {
        var reponse = rechercher(get("/annonces").param("q", "Vélo").param("zone", "Riom").param("etat", "BON")
                .param("mainPropre", "true").param("envoiPossible", "false")
                .header("X-Forwarded-Proto", "https").header("X-Forwarded-Host", "dons.example.org")
                .header("X-Forwarded-Prefix", "/partage")).andReturn().getResponse();
        var liens = json.readTree(reponse.getContentAsByteArray()).get("_links");
        for (String relation : new String[]{"self", "first", "last"}) {
            assertThat(liens.at("/" + relation + "/href").asText()).startsWith("https://dons.example.org/partage/annonces?")
                    .contains("q=V%C3%A9lo", "zone=Riom", "etat=BON", "mainPropre=true", "envoiPossible=false");
        }
    }

    @Test
    void formulairePreRempliEtNavigationHtml() throws Exception {
        var html = mvc.perform(pageIntermediaire().accept("text/html")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("name=\"motCle\" value=\"sport\"", "value=\"été &amp; A+B\"",
                        "value=\"titre\" selected", "name=\"taille\" value=\"1\"", ">casque</a>",
                        ">Précédent</a>", ">Suivant</a>")
                .doesNotContain(">Antivol</a>", ">vélo</a>");
    }

    @Test
    void formulaireSansResultatSurLaPremierePage() throws Exception {
        var html = mvc.perform(get("/annonces").param("q", "inexistant").accept("text/html"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("value=\"inexistant\"", "Aucune annonce")
                .doesNotContain(">Précédent</a>", ">Suivant</a>");
    }

    @ParameterizedTest
    @CsvSource({"etat,USAGE", "statut,AUTRE", "tri,nom", "taille,0", "taille,51", "page,-1",
            "page,abc", "mainPropre,oui", "envoiPossible,1"})
    void erreursNegociees(String parametre, String valeur) throws Exception {
        mvc.perform(get("/annonces").param(parametre, valeur).accept(HAL)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statut").value(400));
        mvc.perform(get("/annonces").param(parametre, valeur).accept("text/html")).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("text/html"));
    }
}
