package fr.uca.dons.web;

import fr.uca.dons.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolationException;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

@ControllerAdvice
public class GestionnaireErreurs {
    private final SpringTemplateEngine vues;
    private final Navigation navigation;

    public GestionnaireErreurs(SpringTemplateEngine vues, Navigation navigation) {
        this.vues = vues;
        this.navigation = navigation;
    }

    public record Erreur(int statut, String message) {
    }

    @ExceptionHandler(value = {ExceptionMetier.class, BindException.class, ConstraintViolationException.class,
            HandlerMethodValidationException.class, HttpMessageNotReadableException.class},
            produces = {"application/hal+json", "application/json"})
    public ResponseEntity<Erreur> json(Exception exception) {
        Erreur erreur = traduire(exception);
        return ResponseEntity.status(erreur.statut()).body(erreur);
    }

    @ExceptionHandler(value = {ExceptionMetier.class, BindException.class, ConstraintViolationException.class,
            HandlerMethodValidationException.class, HttpMessageNotReadableException.class}, produces = "text/html")
    public ResponseEntity<String> html(Exception exception, HttpServletRequest requete, HttpServletResponse reponse) {
        Erreur erreur = traduire(exception);
        // Contexte web : les liens @{...} du gabarit commun suivent le chemin de contexte (et X-Forwarded-Prefix).
        var echange = JakartaServletWebApplication.buildApplication(requete.getServletContext())
                .buildExchange(requete, reponse);
        WebContext contexte = new WebContext(echange, Locale.FRENCH);
        contexte.setVariable("erreur", erreur);
        contexte.setVariable(Navigation.ATTRIBUT, navigation.etatCourant());
        String chemin = requete.getRequestURI().substring(requete.getContextPath().length());
        String vue = switch (chemin) {
            case "/connexion" -> "connexion";
            case "/inscription" -> "inscription";
            default -> "erreur";
        };
        return ResponseEntity.status(erreur.statut()).header("Content-Type", "text/html;charset=UTF-8")
                .body(vues.process(vue, contexte));
    }

    private Erreur traduire(Exception exception) {
        HttpStatus statut = switch (exception) {
            case RessourceIntrouvableException e -> HttpStatus.NOT_FOUND;
            case AccesInterditException e -> HttpStatus.FORBIDDEN;
            case ConflitMetierException e -> HttpStatus.CONFLICT;
            case PreconditionEchoueeException e -> HttpStatus.PRECONDITION_FAILED;
            case IdentifiantsInvalidesException e -> HttpStatus.UNAUTHORIZED;
            default -> HttpStatus.BAD_REQUEST;
        };
        String message = exception instanceof ExceptionMetier ? exception.getMessage() : "Les données sont invalides.";
        return new Erreur(statut.value(), message);
    }
}
