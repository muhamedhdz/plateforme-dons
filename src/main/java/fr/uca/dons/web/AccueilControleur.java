package fr.uca.dons.web;

import org.springframework.hateoas.RepresentationModel;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
public class AccueilControleur {
    @GetMapping(value = "/", produces = "text/html")
    public String accueil() {
        return "index";
    }

    @GetMapping(value = "/", produces = {"application/hal+json", "application/json"})
    @ResponseBody
    public RepresentationModel<?> index() {
        return new RepresentationModel<>().add(Liens.vers("self", "/"),
                Liens.vers("inscription", "/inscription"), Liens.vers("connexion", "/connexion"),
                Liens.vers("deconnexion", "/deconnexion"), Liens.vers("moi", "/moi"),
                Liens.vers("favoris", "/favoris"), Liens.vers("lots", "/lots"),
                Liens.vers("recherches", "/recherches"), Liens.vers("notifications", "/notifications"));
    }
}
