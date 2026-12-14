package fr.uca.dons.web;

import fr.uca.dons.domaine.StatutLot;
import fr.uca.dons.securite.UtilisateurPrincipal;
import fr.uca.dons.service.ServiceLot;
import fr.uca.dons.service.ServiceLot.Saisie;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.ServletWebRequest;

import static org.springframework.hateoas.MediaTypes.HAL_JSON_VALUE;
import static org.springframework.http.MediaType.*;

@Controller
@RequestMapping("/lots")
public class LotController {
    private final ServiceLot lots;
    private final AssembleurLot assembleur;

    public LotController(ServiceLot lots, AssembleurLot assembleur) {
        this.lots = lots;
        this.assembleur = assembleur;
    }

    @GetMapping(produces = TEXT_HTML_VALUE)
    public String liste(Model modele, @AuthenticationPrincipal UtilisateurPrincipal courant) {
        modele.addAttribute("lots", lots.lister());
        modele.addAttribute("connecte", courant != null);
        return "lots/liste";
    }

    @GetMapping(produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> listeJson(@AuthenticationPrincipal UtilisateurPrincipal courant) {
        var membres = lots.lister().stream().map(l -> assembleur.detail(l, idDe(courant))).toList();
        return HalModelBuilder.emptyHalModel().embed(membres, LinkRelation.of("lots"))
                .link(Liens.vers("self", "/lots")).build();
    }

    @GetMapping(value = "/{id:[0-9]+}", produces = TEXT_HTML_VALUE)
    public String detail(@PathVariable Long id, Model modele, ServletWebRequest requete,
                         @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var lot = lots.consulter(id);
        if (CacheLots.inchange(requete, lot, idDe(courant), true)) {
            return null;
        }
        modele.addAttribute("lot", lot);
        modele.addAttribute("proprietaire", lot.donneurId().equals(idDe(courant)));
        modele.addAttribute("annonceIds", lot.annonces().stream().map(a -> a.id()).toList());
        modele.addAttribute("statuts", StatutLot.values());
        return "lots/detail";
    }

    @GetMapping(value = "/{id:[0-9]+}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> detailJson(@PathVariable Long id, ServletWebRequest requete,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var lot = lots.consulter(id);
        return CacheLots.inchange(requete, lot, idDe(courant), false) ? null : assembleur.detail(lot, idDe(courant));
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE, produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationModel<?>> creerJson(@RequestBody Saisie saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var lot = lots.creer(courant.id(), saisie);
        return ResponseEntity.created(Liens.adresse("/lots/" + lot.id())).body(assembleur.detail(lot, courant.id()));
    }

    @PostMapping(consumes = APPLICATION_FORM_URLENCODED_VALUE, produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> creer(@ModelAttribute Saisie saisie, @AuthenticationPrincipal UtilisateurPrincipal courant) {
        return Liens.rediriger("/lots/" + lots.creer(courant.id(), saisie).id());
    }

    @PatchMapping(value = "/{id}", consumes = APPLICATION_JSON_VALUE, produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> modifierJson(@PathVariable Long id, @RequestBody Saisie saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant, @RequestHeader(value = "If-Match", required = false) String condition) {
        return assembleur.detail(lots.modifier(id, courant.id(), saisie, CacheLots.versionsAcceptees(condition)), courant.id());
    }

    @PatchMapping(value = "/{id}", consumes = APPLICATION_FORM_URLENCODED_VALUE, produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> modifier(@PathVariable Long id, @ModelAttribute Saisie saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant, @RequestHeader(value = "If-Match", required = false) String condition) {
        lots.modifier(id, courant.id(), saisie, CacheLots.versionsAcceptees(condition));
        return Liens.rediriger("/lots/" + id);
    }

    @DeleteMapping(value = "/{id}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<Void> supprimerJson(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal courant,
            @RequestHeader(value = "If-Match", required = false) String condition) {
        lots.supprimer(id, courant.id(), CacheLots.versionsAcceptees(condition));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(value = "/{id}", produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> supprimer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal courant,
            @RequestHeader(value = "If-Match", required = false) String condition) {
        lots.supprimer(id, courant.id(), CacheLots.versionsAcceptees(condition));
        return Liens.rediriger("/lots");
    }

    private static Long idDe(UtilisateurPrincipal courant) {
        return courant == null ? null : courant.id();
    }
}
