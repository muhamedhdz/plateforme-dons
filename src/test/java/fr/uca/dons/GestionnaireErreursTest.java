package fr.uca.dons;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.uca.dons.service.AccesInterditException;
import fr.uca.dons.service.ExceptionMetier;
import fr.uca.dons.service.PreconditionEchoueeException;
import fr.uca.dons.service.RessourceIntrouvableException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class GestionnaireErreursTest {
    @Autowired @Qualifier("handlerExceptionResolver") HandlerExceptionResolver gestionnaire;
    @Autowired ObjectMapper json;

    @Test
    void erreursMetierRenduesEnHtmlEtEnJson() throws Exception {
        Map<ExceptionMetier, Integer> cas = Map.of(
                new AccesInterditException("Accès interdit."), 403,
                new RessourceIntrouvableException("Ressource introuvable."), 404,
                new PreconditionEchoueeException("Version périmée."), 412);
        for (var casErreur : cas.entrySet()) {
            var exception = casErreur.getKey();
            var requete = new MockHttpServletRequest("GET", "/");
            requete.addHeader("Accept", "text/html");
            var html = new MockHttpServletResponse();
            gestionnaire.resolveException(requete, html, null, exception);
            assertThat(html.getStatus()).isEqualTo(casErreur.getValue());
            assertThat(html.getContentAsString()).contains(exception.getMessage());

            requete.removeHeader("Accept");
            requete.addHeader("Accept", "application/json");
            var reponse = new MockHttpServletResponse();
            gestionnaire.resolveException(requete, reponse, null, exception);
            assertThat(reponse.getStatus()).isEqualTo(casErreur.getValue());
            assertThat(json.readTree(reponse.getContentAsByteArray()).path("message").asText())
                    .isEqualTo(exception.getMessage());
        }
    }
}
