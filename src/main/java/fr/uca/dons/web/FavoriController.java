package fr.uca.dons.web;

import fr.uca.dons.securite.UtilisateurPrincipal;
import fr.uca.dons.service.ServiceFavori;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import static org.springframework.hateoas.MediaTypes.HAL_JSON_VALUE;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.http.MediaType.TEXT_HTML_VALUE;
import static org.springframework.web.bind.annotation.RequestMethod.*;

@Controller
@RequestMapping("/favoris")
public class FavoriController {
    private final ServiceFavori favoris;
    private final AssembleurAnnonce annonces;

    public FavoriController(ServiceFavori favoris, AssembleurAnnonce annonces) {
        this.favoris = favoris;
        this.annonces = annonces;
    }

    @GetMapping(produces = TEXT_HTML_VALUE)
    public String liste(@AuthenticationPrincipal UtilisateurPrincipal courant, Model modele) {
        modele.addAttribute("annonces", favoris.lister(courant.id()));
        return "favoris/liste";
    }

    @GetMapping(produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> listeJson(@AuthenticationPrincipal UtilisateurPrincipal courant) {
        var membres = favoris.lister(courant.id());
        var modele = HalModelBuilder.emptyHalModel()
                .embed(membres.stream().map(a -> annonces.detail(a, courant.id())).toList(), LinkRelation.of("annonces"))
                .link(Liens.vers("self", "/favoris"));
        membres.forEach(a -> modele.link(Liens.vers("annonce", "/annonces/" + a.id())));
        return modele.build();
    }

    @RequestMapping(value = "/{annonceId}", method = {PUT, POST}, produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<Void> ajouterJson(@PathVariable Long annonceId, @AuthenticationPrincipal UtilisateurPrincipal courant) {
        favoris.ajouter(courant.id(), annonceId);
        return ResponseEntity.noContent().build();
    }

    @RequestMapping(value = "/{annonceId}", method = {PUT, POST}, produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> ajouter(@PathVariable Long annonceId, @AuthenticationPrincipal UtilisateurPrincipal courant) {
        favoris.ajouter(courant.id(), annonceId);
        return Liens.rediriger("/favoris");
    }

    @DeleteMapping(value = "/{annonceId}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<Void> retirerJson(@PathVariable Long annonceId, @AuthenticationPrincipal UtilisateurPrincipal courant) {
        favoris.retirer(courant.id(), annonceId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(value = "/{annonceId}", produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> retirer(@PathVariable Long annonceId, @AuthenticationPrincipal UtilisateurPrincipal courant) {
        favoris.retirer(courant.id(), annonceId);
        return Liens.rediriger("/favoris");
    }
}
