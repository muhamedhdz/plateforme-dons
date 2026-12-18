package fr.uca.dons.web;

import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.StatutAnnonce;
import fr.uca.dons.securite.UtilisateurPrincipal;
import fr.uca.dons.service.AnnonceVue;
import fr.uca.dons.service.CriteresRecherche;
import fr.uca.dons.service.ServiceAnnonce;
import fr.uca.dons.service.ServiceAnnonce.Saisie;
import fr.uca.dons.service.ServiceRechercheAnnonce;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import org.springframework.beans.propertyeditors.CustomBooleanEditor;
import org.springframework.beans.propertyeditors.CustomCollectionEditor;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ExtendedServletRequestDataBinder;

import static org.springframework.hateoas.MediaTypes.HAL_JSON_VALUE;
import static org.springframework.http.MediaType.APPLICATION_FORM_URLENCODED_VALUE;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.http.MediaType.TEXT_HTML_VALUE;

@Controller
@RequestMapping("/annonces")
public class AnnonceController {
    private final ServiceAnnonce service;
    private final ServiceRechercheAnnonce recherche;
    private final AssembleurAnnonce assembleur;
    private final Navigation navigation;

    public AnnonceController(ServiceAnnonce service, ServiceRechercheAnnonce recherche, AssembleurAnnonce assembleur,
                             Navigation navigation) {
        this.service = service;
        this.recherche = recherche;
        this.assembleur = assembleur;
        this.navigation = navigation;
    }

    public record Formulaire(String titre, String description, EtatObjet etatObjet, String zoneGeographique,
                             Boolean mainPropre, Boolean envoiPossible, String motsCles, StatutAnnonce statut) {
        Saisie saisie() {
            return new Saisie(titre, description, etatObjet, zoneGeographique, mainPropre, envoiPossible,
                    motsCles == null ? null : Arrays.asList(motsCles.split(",")), statut);
        }
    }

    @InitBinder("criteres")
    void lierCriteres(ExtendedServletRequestDataBinder donnees) {
        donnees.setDeclarativeBinding(true);
        donnees.setHeaderPredicate(nom -> false);
        donnees.registerCustomEditor(Boolean.class, new CustomBooleanEditor("true", "false", true));
        // Chaque occurrence de motCle représente un seul mot-clé, même s’il contient une virgule.
        donnees.registerCustomEditor(List.class, new CustomCollectionEditor(List.class));
    }

    @GetMapping(produces = TEXT_HTML_VALUE)
    public String liste(@ModelAttribute("criteres") CriteresRecherche criteres, Model modele,
                        ServletWebRequest requete, @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var liste = recherche.rechercher(criteres);
        var liens = Liens.pagination(liste.annonces(), requete.getParameterMap());
        var entete = navigation.etat(courant);
        var personnalisation = courant == null ? null : CacheAnnonces.Personnalisation.de(courant.id(), entete);
        if (CacheAnnonces.listeInchangee(requete, liste, liens.get("self"), idDe(courant), true, personnalisation)) {
            return null;
        }
        // Le statut est un filtre dès qu’il est demandé explicitement (sinon DISPONIBLE par défaut, non sauvegardé).
        String statut = requete.getParameter("statut");
        StatutAnnonce statutFiltre = statut == null || statut.isBlank() ? null : criteres.statut();
        modele.addAttribute(Navigation.ATTRIBUT, entete);
        modele.addAttribute("statutFiltre", statutFiltre);
        modele.addAttribute("sauvegardable", courant != null && (statutFiltre != null || filtresActifs(criteres)));
        modele.addAttribute("nomRecherche", nomSuggere(criteres));
        modele.addAttribute("annonces", liste.annonces().getContent());
        modele.addAttribute("liens", liens);
        modele.addAttribute("etats", EtatObjet.values());
        modele.addAttribute("statuts", StatutAnnonce.values());
        return "annonces/liste";
    }

    @GetMapping(produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> listeJson(@ModelAttribute("criteres") CriteresRecherche criteres, ServletWebRequest requete,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var liste = recherche.rechercher(criteres);
        var liens = Liens.pagination(liste.annonces(), requete.getParameterMap());
        Long utilisateurId = idDe(courant);
        if (CacheAnnonces.listeInchangee(requete, liste, liens.get("self"), utilisateurId, false)) {
            return null;
        }
        return assembleur.liste(liste.annonces(), utilisateurId, liens);
    }

    @GetMapping(value = "/{id:[0-9]+}", produces = TEXT_HTML_VALUE)
    public String detail(@PathVariable Long id, Model modele, ServletWebRequest requete,
                         @AuthenticationPrincipal UtilisateurPrincipal courant) {
        AnnonceVue annonce = service.consulter(id);
        boolean proprietaire = annonce.appartientA(idDe(courant));
        var contexte = navigation.etatPourAnnonce(courant, id, proprietaire);
        var entete = contexte.entete();
        boolean favori = contexte.favori();
        var personnalisation = courant == null ? null
                : CacheAnnonces.Personnalisation.de(courant.id(), entete, favori);
        if (CacheAnnonces.detailInchange(requete, annonce, idDe(courant), true, personnalisation)) {
            return null;
        }
        modele.addAttribute(Navigation.ATTRIBUT, entete);
        modele.addAttribute("annonce", annonce);
        modele.addAttribute("proprietaire", proprietaire);
        modele.addAttribute("connecte", courant != null);
        modele.addAttribute("favori", favori);
        return "annonces/detail";
    }

    @GetMapping(value = "/{id:[0-9]+}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public EntityModel<AnnonceVue> detailJson(@PathVariable Long id, ServletWebRequest requete,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        AnnonceVue annonce = service.consulter(id);
        if (CacheAnnonces.detailInchange(requete, annonce, idDe(courant), false)) {
            return null;
        }
        return assembleur.detail(annonce, idDe(courant));
    }

    @GetMapping(value = "/nouvelle", produces = TEXT_HTML_VALUE)
    public String nouvelle() {
        return "annonces/formulaire";
    }

    @GetMapping(value = "/{id}/edition", produces = TEXT_HTML_VALUE)
    public String edition(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal courant, Model modele) {
        modele.addAttribute("annonce", service.editer(id, courant.id()));
        return "annonces/formulaire";
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE, produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceVue>> creerJson(@RequestBody Saisie saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        AnnonceVue annonce = service.creer(courant.id(), saisie);
        return ResponseEntity.created(Liens.adresse("/annonces/" + annonce.id()))
                .body(assembleur.detail(annonce, courant.id()));
    }

    @PostMapping(consumes = APPLICATION_FORM_URLENCODED_VALUE, produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> creer(@ModelAttribute Formulaire formulaire,
                                      @AuthenticationPrincipal UtilisateurPrincipal courant) {
        AnnonceVue annonce = service.creer(courant.id(), formulaire.saisie());
        return rediriger("/annonces/" + annonce.id());
    }

    @RequestMapping(value = "/{id}", method = {RequestMethod.PUT, RequestMethod.PATCH},
            consumes = APPLICATION_JSON_VALUE, produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public EntityModel<AnnonceVue> modifierJson(@PathVariable Long id, @RequestBody Saisie saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant, ServletWebRequest requete) {
        return assembleur.detail(modifier(id, saisie, courant, requete), courant.id());
    }

    @RequestMapping(value = "/{id}", method = {RequestMethod.PUT, RequestMethod.PATCH},
            consumes = APPLICATION_FORM_URLENCODED_VALUE, produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> modifierFormulaire(@PathVariable Long id, @ModelAttribute Formulaire formulaire,
            @AuthenticationPrincipal UtilisateurPrincipal courant, ServletWebRequest requete) {
        modifier(id, formulaire.saisie(), courant, requete);
        return rediriger("/annonces/" + id);
    }

    private AnnonceVue modifier(Long id, Saisie saisie, UtilisateurPrincipal courant, ServletWebRequest requete) {
        return service.modifier(id, courant.id(), saisie, "PATCH".equals(requete.getRequest().getMethod()),
                condition(id, requete.getHeader("If-Match"), courant));
    }

    @DeleteMapping(value = "/{id}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<Void> supprimerJson(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal courant,
            @RequestHeader(value = "If-Match", required = false) String condition) {
        service.supprimer(id, courant.id(), condition(id, condition, courant));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(value = "/{id}", produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> supprimer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal courant,
            @RequestHeader(value = "If-Match", required = false) String condition) {
        service.supprimer(id, courant.id(), condition(id, condition, courant));
        return rediriger("/annonces");
    }

    private Predicate<Long> condition(Long id, String ifMatch, UtilisateurPrincipal courant) {
        var personnalisation = courant != null && ifMatch != null && ifMatch.contains("~")
                ? CacheAnnonces.Personnalisation.de(courant.id(), navigation.etat(courant), false)
                : null;
        return CacheAnnonces.versionsAcceptees(id, ifMatch, personnalisation);
    }

    private static Long idDe(UtilisateurPrincipal courant) {
        return courant == null ? null : courant.id();
    }

    /** Filtres de contenu actifs ; le tri et la pagination n’en sont pas. */
    private static boolean filtresActifs(CriteresRecherche criteres) {
        return !criteres.q().isBlank() || !criteres.zone().isBlank() || criteres.etat() != null
                || !criteres.motCle().isEmpty() || criteres.mainPropre() != null || criteres.envoiPossible() != null;
    }

    private static String nomSuggere(CriteresRecherche criteres) {
        if (!criteres.q().isBlank()) {
            return criteres.q();
        }
        if (!criteres.motCle().isEmpty()) {
            return criteres.motCle().getFirst();
        }
        return criteres.zone().isBlank() ? "Ma recherche" : criteres.zone();
    }

    private static ResponseEntity<Void> rediriger(String chemin) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(Liens.adresse(chemin)).build();
    }
}
