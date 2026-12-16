package fr.uca.dons.web;

import fr.uca.dons.securite.UtilisateurPrincipal;
import fr.uca.dons.service.NotificationVue;
import fr.uca.dons.service.ServiceNotification;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import static org.springframework.hateoas.MediaTypes.HAL_JSON_VALUE;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.http.MediaType.TEXT_HTML_VALUE;

@Controller
@RequestMapping("/notifications")
public class NotificationController {
    private final ServiceNotification notifications;

    public NotificationController(ServiceNotification notifications) {
        this.notifications = notifications;
    }

    public record Acquittement(Boolean lue) {}

    @GetMapping(produces = TEXT_HTML_VALUE)
    public String liste(@RequestParam(name = "nonLues", defaultValue = "false") boolean nonLues,
                        @AuthenticationPrincipal UtilisateurPrincipal courant, Model modele) {
        modele.addAttribute("notifications", notifications.lister(courant.id(), nonLues));
        modele.addAttribute("nonLues", nonLues);
        return "notifications/liste";
    }

    @GetMapping(produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> listeJson(@RequestParam(name = "nonLues", defaultValue = "false") boolean nonLues,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var membres = notifications.lister(courant.id(), nonLues).stream().map(this::modele).toList();
        String urlNonLues = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/notifications").queryParam("nonLues", true).build().toUriString();
        String self = nonLues ? urlNonLues : Liens.adresse("/notifications").toString();
        var modele = HalModelBuilder.emptyHalModel()
                .embed(membres, LinkRelation.of("notifications"))
                .link(Link.of(self, "self"))
                .link(Link.of(urlNonLues, "nonLues"));
        if (nonLues) {
            modele.link(Liens.vers("toutes", "/notifications"));
        }
        return modele.build();
    }

    @PatchMapping(value = "/{id}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public EntityModel<NotificationVue> marquerLueJson(@PathVariable Long id,
            @RequestBody(required = false) Acquittement corps,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        Boolean lue = corps == null ? null : corps.lue();
        return modele(notifications.marquerLue(id, courant.id(), lue));
    }

    @PatchMapping(value = "/{id}", produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> marquerLue(@PathVariable Long id,
            @RequestParam(name = "lue", required = false) Boolean lue,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        notifications.marquerLue(id, courant.id(), lue);
        return Liens.rediriger("/notifications");
    }

    private EntityModel<NotificationVue> modele(NotificationVue notification) {
        return EntityModel.of(notification,
                Liens.vers("self", "/notifications/" + notification.id()),
                Liens.vers("collection", "/notifications"),
                Liens.vers("annonce", "/annonces/" + notification.annonceId()),
                Liens.vers("recherche", "/recherches/" + notification.rechercheId()));
    }
}
