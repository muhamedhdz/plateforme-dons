package fr.uca.dons.web;

import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.StatutAnnonce;
import fr.uca.dons.securite.UtilisateurPrincipal;
import fr.uca.dons.service.RechercheSauvegardeeVue;
import fr.uca.dons.service.ServiceRechercheSauvegardee;
import fr.uca.dons.service.ServiceRechercheSauvegardee.Saisie;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.propertyeditors.CustomCollectionEditor;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;

import static org.springframework.hateoas.MediaTypes.HAL_JSON_VALUE;
import static org.springframework.http.MediaType.*;

@Controller
@RequestMapping("/recherches")
public class RechercheSauvegardeeController {
    private final ServiceRechercheSauvegardee recherches;

    public RechercheSauvegardeeController(ServiceRechercheSauvegardee recherches) {
        this.recherches = recherches;
    }

    /** Chaque champ motsCles porte un seul mot-clé, même s’il contient une virgule. */
    @InitBinder
    void lier(WebDataBinder donnees) {
        donnees.registerCustomEditor(List.class, new CustomCollectionEditor(List.class));
    }

    @GetMapping(produces = TEXT_HTML_VALUE)
    public String liste(@AuthenticationPrincipal UtilisateurPrincipal courant, Model modele) {
        var liste = recherches.lister(courant.id());
        remplirModele(modele, liste, false);
        return "recherches/liste";
    }

    @GetMapping(produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> listeJson(@AuthenticationPrincipal UtilisateurPrincipal courant) {
        var membres = recherches.lister(courant.id()).stream().map(this::modele).toList();
        return HalModelBuilder.emptyHalModel()
                .embed(membres, LinkRelation.of("recherches"))
                .link(Liens.vers("self", "/recherches"))
                .link(Liens.vers("create", "/recherches"))
                .build();
    }

    @GetMapping(value = "/{id:[0-9]+}", produces = TEXT_HTML_VALUE)
    public String detail(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal courant, Model modele) {
        var recherche = recherches.consulter(id, courant.id());
        remplirModele(modele, List.of(recherche), true);
        return "recherches/liste";
    }

    @GetMapping(value = "/{id:[0-9]+}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public EntityModel<RechercheSauvegardeeVue> detailJson(@PathVariable Long id,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        return modele(recherches.consulter(id, courant.id()));
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE, produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<RechercheSauvegardeeVue>> creerJson(@RequestBody Saisie saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var recherche = recherches.creer(courant.id(), saisie);
        return ResponseEntity.created(Liens.adresse("/recherches/" + recherche.id())).body(modele(recherche));
    }

    @PostMapping(consumes = APPLICATION_FORM_URLENCODED_VALUE, produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> creer(@ModelAttribute Saisie saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        recherches.creer(courant.id(), saisie);
        return Liens.rediriger("/recherches");
    }

    @PatchMapping(value = "/{id}", consumes = APPLICATION_JSON_VALUE, produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public EntityModel<RechercheSauvegardeeVue> modifierJson(@PathVariable Long id, @RequestBody Saisie saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        return modele(recherches.modifier(id, courant.id(), saisie));
    }

    @PatchMapping(value = "/{id}", consumes = APPLICATION_FORM_URLENCODED_VALUE, produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> modifier(@PathVariable Long id, @ModelAttribute Saisie saisie,
            @RequestParam Map<String, String> parametres,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        recherches.modifier(id, courant.id(), saisie,
                estVide(parametres, "etatObjet"),
                estVide(parametres, "mainPropre"),
                estVide(parametres, "envoiPossible"),
                estVide(parametres, "statut"));
        return Liens.rediriger("/recherches");
    }

    private static boolean estVide(Map<String, String> parametres, String cle) {
        return parametres.containsKey(cle) && parametres.get(cle).isBlank();
    }

    @DeleteMapping(value = "/{id}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<Void> supprimerJson(@PathVariable Long id,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        recherches.supprimer(id, courant.id());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(value = "/{id}", produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> supprimer(@PathVariable Long id,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        recherches.supprimer(id, courant.id());
        return Liens.rediriger("/recherches");
    }

    private void remplirModele(Model modele, List<RechercheSauvegardeeVue> liste, boolean detail) {
        Map<Long, String> liensExecuter = new LinkedHashMap<>();
        for (var recherche : liste) {
            liensExecuter.put(recherche.id(), Liens.urlExecutionRecherche(recherche));
        }
        modele.addAttribute("recherches", liste);
        modele.addAttribute("liensExecuter", liensExecuter);
        modele.addAttribute("etats", EtatObjet.values());
        modele.addAttribute("statuts", StatutAnnonce.values());
        modele.addAttribute("detail", detail);
    }

    private EntityModel<RechercheSauvegardeeVue> modele(RechercheSauvegardeeVue recherche) {
        String chemin = "/recherches/" + recherche.id();
        return EntityModel.of(recherche,
                Liens.vers("self", chemin),
                Liens.vers("collection", "/recherches"),
                Link.of(Liens.urlExecutionRecherche(recherche), "executer"),
                Liens.vers("edit", chemin),
                Liens.vers("delete", chemin));
    }
}
