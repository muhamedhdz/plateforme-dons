package fr.uca.dons.web;

import fr.uca.dons.securite.UtilisateurPrincipal;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
public class AccueilControleur {
    @GetMapping(value = "/", produces = "text/html")
    public String accueil() {
        return "index";
    }

    /**
     * Index hypermédia : relations publiques pour tous ; ressources personnelles ({@code moi} compris) et déconnexion
     * une fois authentifié.
     */
    @GetMapping(value = "/", produces = {"application/hal+json", "application/json"})
    @ResponseBody
    public RepresentationModel<?> index(@AuthenticationPrincipal UtilisateurPrincipal courant) {
        var index = new RepresentationModel<>().add(Liens.vers("self", "/"),
                Liens.vers("annonces", "/annonces"), Liens.vers("lots", "/lots"),
                Liens.vers("inscription", "/inscription"), Liens.vers("connexion", "/connexion"));
        if (courant != null) {
            index.add(Liens.vers("moi", "/moi"), Liens.vers("favoris", "/favoris"),
                    Liens.vers("recherches", "/recherches"), Liens.vers("notifications", "/notifications"),
                    Liens.vers("conversations", "/conversations"), Liens.vers("deconnexion", "/deconnexion"));
        }
        return index;
    }
}
