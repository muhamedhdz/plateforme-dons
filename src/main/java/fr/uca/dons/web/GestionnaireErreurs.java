package fr.uca.dons.web;

import fr.uca.dons.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

@ControllerAdvice
public class GestionnaireErreurs {
    private final SpringTemplateEngine vues;

    public GestionnaireErreurs(SpringTemplateEngine vues) {
        this.vues = vues;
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
    public ResponseEntity<String> html(Exception exception, HttpServletRequest requete) {
        Erreur erreur = traduire(exception);
        Context contexte = new Context(Locale.FRENCH);
        contexte.setVariable("erreur", erreur);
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
