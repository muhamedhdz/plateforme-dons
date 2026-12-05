package fr.uca.dons;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.MediaType.APPLICATION_FORM_URLENCODED;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.TEXT_HTML;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AuthentificationCaracterisationTest {
    private static final String COOKIE = "DONS_TOKEN";
    private static final String MOT_DE_PASSE = "Exemple-confidentiel-74";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Value("${dons.securite.secret-jwt}") String secretDeTest;

    static List<MediaType> formats() {
        return List.of(APPLICATION_JSON, TEXT_HTML);
    }

    private String nouvelleAdresse() {
        return UUID.randomUUID() + "@example.org";
    }

    private ResultActions appeler(MockHttpServletRequestBuilder requete) throws Exception {
        return mvc.perform(requete).andExpect(resultat -> {
            var demande = resultat.getRequest();
            var reponse = resultat.getResponse();
            String chemin = demande.getRequestURI();
            assertThat(demande.getSession(false)).as("Aucune session HTTP sur %s", chemin).isNull();
            assertThat(reponse.getHeaders(HttpHeaders.SET_COOKIE))
                    .as("Aucun Set-Cookie de session sur %s", chemin)
                    .noneMatch(valeur -> valeur.stripLeading().regionMatches(true, 0, "JSESSIONID=", 0, 11));
            if (List.of("/moi", "/inscription", "/connexion").contains(chemin)) {
                assertThat(directives(reponse, HttpHeaders.CACHE_CONTROL))
                        .as("Cache privé sans stockage sur %s", chemin).contains("private", "no-store");
                assertThat(directives(reponse, HttpHeaders.VARY)).as("Variantes de %s", chemin)
                        .contains("accept", "cookie", "authorization");
            }
        });
    }

    private List<String> directives(MockHttpServletResponse reponse, String entete) {
        return reponse.getHeaders(entete).stream()
                .flatMap(ligne -> Arrays.stream(ligne.split(",")))
                .map(directive -> directive.strip().toLowerCase(Locale.ROOT)).toList();
    }

    private ResultActions soumettre(String chemin, MediaType format, Map<String, String> champs) throws Exception {
        var requete = post(chemin).accept(format);
        if (format.equals(APPLICATION_JSON)) {
            requete.contentType(APPLICATION_JSON).content(json.writeValueAsBytes(champs));
        } else {
            requete.contentType(APPLICATION_FORM_URLENCODED);
            champs.forEach((nom, valeur) -> requete.param(nom, valeur));
        }
        return appeler(requete);
    }

    private ResultActions inscription(MediaType format, String nom, String email, String motDePasse) throws Exception {
        var resultat = soumettre("/inscription", format,
                Map.of("nom", nom, "email", email, "motDePasse", motDePasse))
                .andExpect(content().string(not(containsString("motDePasseHash"))));
        if (!motDePasse.isEmpty()) {
            resultat.andExpect(content().string(not(containsString(motDePasse))));
        }
        return resultat;
    }

    private String inscrire(MediaType format, String nom, String email) throws Exception {
        var creation = inscription(format, nom, email, MOT_DE_PASSE)
                .andExpect(cookie().httpOnly(COOKIE, true))
                .andExpect(cookie().attribute(COOKIE, "SameSite", "Lax"))
                .andExpect(cookie().value(COOKIE, not(blankOrNullString())));
        if (format.equals(TEXT_HTML)) {
            return creation.andExpect(status().is3xxRedirection()).andExpect(header().exists(HttpHeaders.LOCATION))
                    .andReturn().getResponse().getCookie(COOKIE).getValue();
        }
        creation.andExpect(status().isCreated());
        return jetonJson(creation);
    }

    private String jetonJson(ResultActions resultat) throws Exception {
        var reponse = resultat.andExpect(content().contentTypeCompatibleWith(APPLICATION_JSON))
                .andExpect(jsonPath("$.jeton").isString()).andExpect(jsonPath("$.jeton", not(blankOrNullString())))
                .andReturn().getResponse();
        return json.readTree(reponse.getContentAsByteArray()).get("jeton").textValue();
    }

    @ParameterizedTest
    @MethodSource("formats")
    void inscriptionPuisConflitPourChaqueVarianteDeLaMemeAdresse(MediaType format) throws Exception {
        String email = nouvelleAdresse();
        inscrire(format, "Camille", email);
        for (String doublon : List.of(email, email.toUpperCase(Locale.ROOT), "  " + email + "  ")) {
            inscription(format, "Dominique", doublon, MOT_DE_PASSE).andExpect(status().isConflict());
        }
    }

    @ParameterizedTest
    @MethodSource("formats")
    void chaqueChampInvalideSuffitPourRefuserLInscription(MediaType format) throws Exception {
        inscription(format, "Camille", "sans-arobase", MOT_DE_PASSE).andExpect(status().isBadRequest());
        inscription(format, "", nouvelleAdresse(), MOT_DE_PASSE).andExpect(status().isBadRequest());
        inscription(format, "Camille", nouvelleAdresse(), "").andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @MethodSource("formats")
    void connexionFournitUnJetonUtilisableSurLeProfil(MediaType format) throws Exception {
        String email = nouvelleAdresse();
        inscrire(format, "Camille", email);
        var connexion = soumettre("/connexion", format, Map.of("email", email, "motDePasse", MOT_DE_PASSE));
        var profil = get("/moi").accept(format);
        if (format.equals(APPLICATION_JSON)) {
            String jeton = jetonJson(connexion.andExpect(status().isOk()));
            profil.header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton);
        } else {
            var reponse = connexion.andExpect(status().is3xxRedirection()).andExpect(header().exists(HttpHeaders.LOCATION))
                    .andExpect(cookie().exists(COOKIE)).andReturn().getResponse();
            profil.cookie(reponse.getCookie(COOKIE));
        }
        verifierProfil(profil, format, email);
    }

    @ParameterizedTest
    @MethodSource("formats")
    void lesDeuxEchecsDeConnexionOntLeMemeMessage(MediaType format) throws Exception {
        String email = nouvelleAdresse();
        inscrire(format, "Camille", email);
        String messageConnu = messageDeRefus(format, email);
        String messageInconnu = messageDeRefus(format, nouvelleAdresse());
        assertThat(messageInconnu).as("Le message de connexion ne doit pas révéler si l’adresse existe")
                .isEqualTo(messageConnu);
    }

    private String messageDeRefus(MediaType format, String email) throws Exception {
        var refus = soumettre("/connexion", format, Map.of("email", email, "motDePasse", "Autre-secret-74"))
                .andExpect(status().isUnauthorized()).andExpect(content().contentTypeCompatibleWith(format));
        if (format.equals(APPLICATION_JSON)) {
            var reponse = refus.andExpect(jsonPath("$.message", not(blankOrNullString()))).andReturn().getResponse();
            return json.readTree(reponse.getContentAsByteArray()).get("message").textValue();
        }
        String page = refus.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        var alerte = Pattern.compile("<[^>]+role=[\"']alert[\"'][^>]*>(.*?)</", Pattern.DOTALL).matcher(page);
        assertThat(alerte.find()).as("Le formulaire de connexion doit afficher le message de refus").isTrue();
        String message = alerte.group(1).strip();
        assertThat(message).as("Le message de refus HTML doit être lisible").isNotBlank();
        return message;
    }

    @ParameterizedTest
    @MethodSource("formats")
    void formulairesPrivesDuPointDeVueDuCacheEtProfilAnonymeRefuse(MediaType format) throws Exception {
        for (String chemin : List.of("/inscription", "/connexion")) {
            appeler(get(chemin).accept(format)).andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(format));
        }
        appeler(get("/moi").accept(format)).andExpect(status().isUnauthorized());
        appeler(get("/moi").accept(format).header(HttpHeaders.AUTHORIZATION, "Bearer"))
                .andExpect(status().isUnauthorized());
        appeler(get("/moi").accept(format).header(HttpHeaders.AUTHORIZATION, "Bearer sans-trois-segments"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @MethodSource("formats")
    void profilRefuseUneSignatureAltereeUnAutreSecretEtUnJetonExpire(MediaType format) throws Exception {
        String email = nouvelleAdresse();
        String jeton = inscrire(format, "Camille", email);
        String[] parties = jeton.split("\\.");
        String contenu = parties[0] + "." + parties[1];
        String signature = parties[2];
        String alteree = (signature.startsWith("A") ? "B" : "A") + signature.substring(1);
        appeler(get("/moi").accept(format).cookie(new Cookie(COOKIE, contenu + "." + alteree)))
                .andExpect(status().isUnauthorized());
        appeler(get("/moi").accept(format).header(HttpHeaders.AUTHORIZATION,
                "Bearer " + signer(contenu, "autre-cle-de-test-pour-la-signature-hs256")))
                .andExpect(status().isUnauthorized());

        // Vérifie d’abord la clé et le sujet avec le même signataire et le jeton encore valide.
        verifierProfil(get("/moi").accept(format).header(HttpHeaders.AUTHORIZATION,
                "Bearer " + signer(contenu, secretDeTest)), format, email);
        var donnees = (ObjectNode) json.readTree(Base64.getUrlDecoder().decode(parties[1]));
        donnees.put("exp", Instant.now().minusSeconds(3600).getEpochSecond());
        String contenuExpire = parties[0] + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.writeValueAsBytes(donnees));
        appeler(get("/moi").accept(format).header(HttpHeaders.AUTHORIZATION,
                "Bearer " + signer(contenuExpire, secretDeTest))).andExpect(status().isUnauthorized());
    }

    private String signer(String contenu, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] signature = mac.doFinal(contenu.getBytes(StandardCharsets.US_ASCII));
        return contenu + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
    }

    @ParameterizedTest
    @MethodSource("formats")
    void deconnexionEffaceLeCookieEtLePorteurResteValide(MediaType format) throws Exception {
        String email = nouvelleAdresse();
        String jeton = inscrire(format, "Camille", email);
        var sortie = appeler(post("/deconnexion").accept(format).cookie(new Cookie(COOKIE, jeton)));
        sortie.andExpect(format.equals(TEXT_HTML) ? status().is3xxRedirection() : status().is2xxSuccessful())
                .andExpect(cookie().maxAge(COOKIE, 0));
        appeler(get("/moi").accept(format)).andExpect(status().isUnauthorized());
        // Sans session serveur, la déconnexion efface le cookie. Le Bearer reste valide jusqu’à son expiration.
        verifierProfil(get("/moi").accept(format).header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton), format, email);
    }

    @ParameterizedTest
    @MethodSource("formats")
    void lesProfilsSuiventLePorteurDeChaqueRequete(MediaType format) throws Exception {
        String alice = nouvelleAdresse();
        String bilal = nouvelleAdresse();
        String jetonAlice = inscrire(format, "Alice", alice);
        String jetonBilal = inscrire(format, "Bilal", bilal);
        verifierProfil(get("/moi").accept(format).cookie(new Cookie(COOKIE, jetonAlice)), format, alice)
                .andExpect(content().string(not(containsString(bilal))));
        verifierProfil(get("/moi").accept(format).header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonBilal), format, bilal)
                .andExpect(content().string(not(containsString(alice))));
        verifierProfil(get("/moi").accept(format).header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonAlice), format, alice)
                .andExpect(content().string(not(containsString(bilal))));
    }

    private ResultActions verifierProfil(MockHttpServletRequestBuilder requete, MediaType format, String email)
            throws Exception {
        var profil = appeler(requete).andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith(format));
        return format.equals(TEXT_HTML) ? profil.andExpect(content().string(containsString(email)))
                : profil.andExpect(jsonPath("$.email").value(email));
    }
}
