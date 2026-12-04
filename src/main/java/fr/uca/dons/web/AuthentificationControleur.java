package fr.uca.dons.web;

import fr.uca.dons.securite.ProprietesSecurite;
import fr.uca.dons.securite.ServiceJwt;
import fr.uca.dons.securite.UtilisateurPrincipal;
import fr.uca.dons.service.ServiceAuthentification;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
public class AuthentificationControleur {
    private final ServiceAuthentification comptes;
    private final ServiceJwt jwt;
    private final ProprietesSecurite proprietes;

    public AuthentificationControleur(ServiceAuthentification comptes, ServiceJwt jwt, ProprietesSecurite proprietes) {
        this.comptes = comptes;
        this.jwt = jwt;
        this.proprietes = proprietes;
    }

    public record Inscription(@NotBlank @Size(max = 255) String nom,
                              @NotBlank @Email @Size(max = 255) String email, @NotBlank String motDePasse) {
        public Inscription {
            email = email == null ? null : email.strip();
        }
    }

    public record Connexion(@NotBlank @Email @Size(max = 255) String email, @NotBlank String motDePasse) {
        public Connexion {
            email = email == null ? null : email.strip();
        }
    }

    public record Authentification(String jeton, UtilisateurPrincipal utilisateur) {
    }

    @GetMapping(value = "/inscription", produces = "text/html")
    public String inscription() {
        return "inscription";
    }

    @GetMapping(value = "/connexion", produces = "text/html")
    public String connexion() {
        return "connexion";
    }

    @GetMapping(value = "/inscription", produces = {"application/hal+json", "application/json"})
    @ResponseBody
    public RepresentationModel<?> formulaireInscription() {
        return new RepresentationModel<>().add(Liens.vers("self", "/inscription"), Liens.vers("connexion", "/connexion"));
    }

    @GetMapping(value = "/connexion", produces = {"application/hal+json", "application/json"})
    @ResponseBody
    public RepresentationModel<?> formulaireConnexion() {
        return new RepresentationModel<>().add(Liens.vers("self", "/connexion"), Liens.vers("inscription", "/inscription"));
    }

    @PostMapping(value = "/inscription", produces = "text/html")
    public ResponseEntity<Void> inscrire(@Valid @ModelAttribute Inscription demande) {
        return redirigerAuthentifie(comptes.inscrire(demande.nom(), demande.email(), demande.motDePasse()));
    }

    @PostMapping(value = "/inscription", consumes = "application/json", produces = {"application/hal+json", "application/json"})
    public ResponseEntity<EntityModel<Authentification>> inscrireJson(@Valid @RequestBody Inscription demande) {
        var utilisateur = comptes.inscrire(demande.nom(), demande.email(), demande.motDePasse());
        return authentificationJson(utilisateur, HttpStatus.CREATED);
    }

    @PostMapping(value = "/connexion", produces = "text/html")
    public ResponseEntity<Void> connecter(@Valid @ModelAttribute Connexion demande) {
        return redirigerAuthentifie(comptes.connecter(demande.email(), demande.motDePasse()));
    }

    @PostMapping(value = "/connexion", consumes = "application/json", produces = {"application/hal+json", "application/json"})
    public ResponseEntity<EntityModel<Authentification>> connecterJson(@Valid @RequestBody Connexion demande) {
        return authentificationJson(comptes.connecter(demande.email(), demande.motDePasse()), HttpStatus.OK);
    }

    @GetMapping(value = "/moi", produces = "text/html")
    public String profil(@AuthenticationPrincipal UtilisateurPrincipal utilisateur, Model modele) {
        modele.addAttribute("utilisateur", utilisateur);
        return "profil";
    }

    @GetMapping(value = "/moi", produces = {"application/hal+json", "application/json"})
    @ResponseBody
    public EntityModel<UtilisateurPrincipal> profilJson(@AuthenticationPrincipal UtilisateurPrincipal utilisateur) {
        return EntityModel.of(utilisateur, Liens.vers("self", "/moi"), Liens.vers("deconnexion", "/deconnexion"));
    }

    @PostMapping(value = "/deconnexion", produces = "text/html")
    public ResponseEntity<Void> deconnecter() {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(Liens.adresse("/"))
                .header(HttpHeaders.SET_COOKIE, cookie("", 0)).build();
    }

    @PostMapping(value = "/deconnexion", produces = {"application/hal+json", "application/json"})
    public ResponseEntity<Void> deconnecterJson() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", 0)).build();
    }

    private ResponseEntity<Void> redirigerAuthentifie(UtilisateurPrincipal utilisateur) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(Liens.adresse("/moi"))
                .header(HttpHeaders.SET_COOKIE, cookie(jwt.creer(utilisateur.id()), proprietes.dureeJetonSecondes())).build();
    }

    private ResponseEntity<EntityModel<Authentification>> authentificationJson(UtilisateurPrincipal utilisateur, HttpStatus statut) {
        String jeton = jwt.creer(utilisateur.id());
        var entetes = ResponseEntity.status(statut)
                .header(HttpHeaders.SET_COOKIE, cookie(jeton, proprietes.dureeJetonSecondes()));
        if (statut == HttpStatus.CREATED) {
            entetes.location(Liens.adresse("/moi"));
        }
        return entetes.body(EntityModel.of(new Authentification(jeton, utilisateur), Liens.vers("moi", "/moi")));
    }

    private String cookie(String valeur, long duree) {
        return ResponseCookie.from(proprietes.cookieNom(), valeur).httpOnly(true).sameSite("Lax")
                .secure(proprietes.cookieSecure()).path("/").maxAge(duree).build().toString();
    }
}
