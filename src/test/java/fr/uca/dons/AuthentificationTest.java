package fr.uca.dons;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.uca.dons.depot.UtilisateurRepository;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.MediaType.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AuthentificationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UtilisateurRepository utilisateurs;
    @Autowired BCryptPasswordEncoder encodeur;

    private ResultActions appeler(MockHttpServletRequestBuilder requete) throws Exception {
        return mvc.perform(requete)
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(header().string("Vary", "Accept, Cookie, Authorization"))
                .andExpect(cookie().doesNotExist("JSESSIONID"))
                .andExpect(resultat -> assertThat(resultat.getRequest().getSession(false)).isNull());
    }

    private MockHttpServletRequestBuilder envoyer(String chemin, Map<String, String> donnees) throws Exception {
        return post(chemin).contentType(APPLICATION_JSON).accept(APPLICATION_JSON)
                .content(json.writeValueAsBytes(donnees));
    }

    @Test
    void parcoursJsonAvecCookieEtPorteur() throws Exception {
        var demande = Map.of("nom", "Lou", "email", "  LoU@example.org  ", "motDePasse", "passe à vérifier");
        var reponse = appeler(envoyer("/inscription", demande))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.utilisateur.email").value("lou@example.org"))
                .andExpect(jsonPath("$.utilisateur.motDePasseHash").doesNotExist())
                .andExpect(jsonPath("$._links.moi.href").exists())
                .andExpect(cookie().httpOnly("DONS_TOKEN", true))
                .andExpect(cookie().attribute("DONS_TOKEN", "SameSite", "Lax"))
                .andExpect(cookie().path("DONS_TOKEN", "/")).andReturn().getResponse();
        Cookie cookie = reponse.getCookie("DONS_TOKEN");
        assertThat(json.readTree(reponse.getContentAsByteArray()).path("jeton").asText()).isEqualTo(cookie.getValue());
        var compte = utilisateurs.findByEmail("lou@example.org").orElseThrow();
        assertThat(encodeur.matches(demande.get("motDePasse"), compte.getMotDePasseHash())).isTrue();

        appeler(get("/moi").accept(APPLICATION_JSON).cookie(cookie)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(compte.getId())).andExpect(jsonPath("$.motDePasseHash").doesNotExist());
        appeler(envoyer("/inscription", Map.of("nom", "Autre", "email", "lou@example.org", "motDePasse", "autre")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.statut").value(409));
        appeler(envoyer("/connexion", Map.of("email", "lou@example.org", "motDePasse", "incorrect")))
                .andExpect(status().isUnauthorized()).andExpect(cookie().doesNotExist("DONS_TOKEN"));
        var identifiants = Map.of("email", "LOU@example.org", "motDePasse", demande.get("motDePasse"));
        var connexion = appeler(envoyer("/connexion", identifiants)).andExpect(status().isOk())
                .andExpect(cookie().httpOnly("DONS_TOKEN", true)).andReturn().getResponse();
        String jeton = json.readTree(connexion.getContentAsByteArray()).path("jeton").asText();
        appeler(get("/moi").accept(APPLICATION_JSON).header("Authorization", "Bearer " + jeton))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nom").value("Lou"));
        appeler(get("/moi").accept(APPLICATION_JSON).header("Authorization", "Bearer invalide").cookie(cookie))
                .andExpect(status().isUnauthorized());
        appeler(post("/deconnexion").accept(APPLICATION_JSON).cookie(cookie)).andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("DONS_TOKEN", 0)).andExpect(cookie().value("DONS_TOKEN", ""));
        appeler(get("/moi").accept(APPLICATION_JSON)).andExpect(status().isUnauthorized());
    }

    @Test
    void parcoursHtmlAvecFormulairesEtRedirections() throws Exception {
        var inscription = post("/inscription").contentType(APPLICATION_FORM_URLENCODED).accept(TEXT_HTML)
                .param("email", "bea@example.org").param("nom", "Béa").param("motDePasse", "secret");
        var cookie = appeler(inscription).andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("http://localhost/moi")).andReturn().getResponse().getCookie("DONS_TOKEN");
        appeler(get("/moi").accept(TEXT_HTML).cookie(cookie)).andExpect(status().isOk())
                .andExpect(content().string(containsString("bea@example.org")));
        appeler(inscription).andExpect(status().isConflict()).andExpect(content().string(containsString("<form")));
        appeler(post("/connexion").accept(TEXT_HTML).param("email", "bea@example.org").param("motDePasse", "secret"))
                .andExpect(status().isSeeOther()).andExpect(cookie().httpOnly("DONS_TOKEN", true));
        appeler(post("/deconnexion").accept(TEXT_HTML).cookie(cookie)).andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("http://localhost/")).andExpect(cookie().maxAge("DONS_TOKEN", 0));
    }

    @Test
    void pagesPubliquesEtProfilAnonymeNegocies() throws Exception {
        for (String chemin : List.of("/", "/connexion", "/inscription")) {
            appeler(get(chemin).accept(TEXT_HTML)).andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(TEXT_HTML));
            for (MediaType type : List.of(APPLICATION_JSON, valueOf("application/hal+json"))) {
                appeler(get(chemin).accept(type)).andExpect(status().isOk())
                        .andExpect(content().contentTypeCompatibleWith(type)).andExpect(jsonPath("$._links.self.href").exists());
            }
        }
        for (MediaType type : List.of(APPLICATION_JSON, valueOf("application/hal+json"))) {
            appeler(get("/moi").accept(type)).andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(type)).andExpect(jsonPath("$.statut").value(401));
        }
        appeler(get("/moi").accept(TEXT_HTML)).andExpect(status().isUnauthorized())
                .andExpect(content().string(containsString("Connexion requise")));
    }

    @Test
    void accueilParDefautEtLiensDerriereLeProxy() throws Exception {
        appeler(get("/")).andExpect(status().isOk());
        appeler(get("/moi")).andExpect(status().isUnauthorized());
        appeler(get("/").accept(APPLICATION_JSON)
                .header("X-Forwarded-Proto", "https").header("X-Forwarded-Host", "dons.example.org")
                .header("X-Forwarded-Prefix", "/partage")).andExpect(status().isOk())
                .andExpect(jsonPath("$._links.annonces.href").value("https://dons.example.org/partage/annonces"))
                .andExpect(jsonPath("$._links.moi").doesNotExist());
        var cookie = appeler(envoyer("/inscription",
                Map.of("nom", "Nora", "email", "nora@example.org", "motDePasse", "mot de passe")))
                .andExpect(status().isCreated()).andReturn().getResponse().getCookie("DONS_TOKEN");
        appeler(get("/").accept(APPLICATION_JSON).cookie(cookie)
                .header("X-Forwarded-Proto", "https").header("X-Forwarded-Host", "dons.example.org")
                .header("X-Forwarded-Prefix", "/partage")).andExpect(status().isOk())
                .andExpect(jsonPath("$._links.moi.href").value("https://dons.example.org/partage/moi"));
    }

    @Test
    void saisiesInvalidesEtEchecsDeConnexion() throws Exception {
        appeler(envoyer("/connexion", Map.of("email", "absent@example.org", "motDePasse", "faux")))
                .andExpect(status().isUnauthorized()).andExpect(cookie().doesNotExist("DONS_TOKEN"));
        appeler(post("/connexion").accept(TEXT_HTML).param("email", "absent@example.org").param("motDePasse", "faux"))
                .andExpect(status().isUnauthorized()).andExpect(content().string(containsString("Identifiants invalides")));
        appeler(envoyer("/inscription", Map.of("nom", "", "email", "invalide", "motDePasse", "")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.statut").value(400));
        appeler(envoyer("/inscription", Map.of("nom", "Max", "email", "max@example.org", "motDePasse", "é".repeat(37))))
                .andExpect(status().isBadRequest());
        appeler(post("/connexion").contentType(APPLICATION_JSON).accept(APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
        appeler(post("/inscription").accept(TEXT_HTML).param("email", "invalide"))
                .andExpect(status().isBadRequest()).andExpect(content().string(containsString("Les données sont invalides")));
    }
}
