package fr.uca.dons.web;

import fr.uca.dons.securite.UtilisateurPrincipal;
import fr.uca.dons.service.ServiceNotification;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

/**
 * État de l’en-tête commun (utilisateur connecté, pastille des notifications non lues), recalculé à chaque
 * requête depuis le jeton : aucune donnée n’est conservée en mémoire entre deux requêtes.
 */
@Component
public class Navigation implements HandlerInterceptor {
    static final String ATTRIBUT = "navigation";

    private final ServiceNotification notifications;

    public Navigation(ServiceNotification notifications) {
        this.notifications = notifications;
    }

    /** {@code dateModification} : dernier changement de la pastille ou des favoris (null si jamais modifiés). */
    public record Etat(boolean connecte, String nom, long nonLues, Instant dateModification) {
        static final Etat ANONYME = new Etat(false, null, 0, null);
    }

    record EtatAnnonce(Etat entete, boolean favori) {}

    Etat etat(UtilisateurPrincipal courant) {
        if (courant == null) {
            return Etat.ANONYME;
        }
        var personnel = notifications.etatPersonnel(courant.id());
        return new Etat(true, courant.nom(), personnel.nonLues(), personnel.dateModification());
    }

    EtatAnnonce etatPourAnnonce(UtilisateurPrincipal courant, Long annonceId, boolean proprietaire) {
        if (courant == null) {
            return new EtatAnnonce(Etat.ANONYME, false);
        }
        var personnel = proprietaire
                ? notifications.etatPersonnel(courant.id())
                : notifications.etatPersonnelPourAnnonce(courant.id(), annonceId);
        return new EtatAnnonce(new Etat(true, courant.nom(), personnel.nonLues(), personnel.dateModification()),
                !proprietaire && personnel.favori());
    }

    Etat etatCourant() {
        var authentification = SecurityContextHolder.getContext().getAuthentication();
        return etat(authentification != null && authentification.getPrincipal() instanceof UtilisateurPrincipal courant
                ? courant : null);
    }

    /** Complète le modèle des seules vues HTML rendues (les réponses JSON et 304 n’ont pas de modèle). */
    @Override
    public void postHandle(HttpServletRequest requete, HttpServletResponse reponse, Object gestionnaire,
                           ModelAndView vue) {
        if (vue != null && vue.hasView() && !vue.getModel().containsKey(ATTRIBUT)) {
            vue.addObject(ATTRIBUT, etatCourant());
        }
    }
}
