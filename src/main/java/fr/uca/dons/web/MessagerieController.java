package fr.uca.dons.web;

import fr.uca.dons.securite.UtilisateurPrincipal;
import fr.uca.dons.service.ConversationVue;
import fr.uca.dons.service.MessageVue;
import fr.uca.dons.service.ServiceMessagerie;
import fr.uca.dons.service.ServiceMessagerie.Demarrage;
import fr.uca.dons.service.ServiceMessagerie.SaisieMessage;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import static org.springframework.hateoas.MediaTypes.HAL_JSON_VALUE;
import static org.springframework.http.MediaType.*;

@Controller
@RequestMapping("/conversations")
public class MessagerieController {
    private final ServiceMessagerie messagerie;

    public MessagerieController(ServiceMessagerie messagerie) {
        this.messagerie = messagerie;
    }

    @GetMapping(produces = TEXT_HTML_VALUE)
    public String liste(@AuthenticationPrincipal UtilisateurPrincipal courant, Model modele) {
        modele.addAttribute("conversations", messagerie.lister(courant.id()));
        modele.addAttribute("utilisateurId", courant.id());
        return "conversations/liste";
    }

    @GetMapping(produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> listeJson(@AuthenticationPrincipal UtilisateurPrincipal courant) {
        var membres = messagerie.lister(courant.id()).stream().map(this::modeleResume).toList();
        return HalModelBuilder.emptyHalModel()
                .embed(membres, LinkRelation.of("conversations"))
                .link(Liens.vers("self", "/conversations"))
                .link(Liens.vers("create", "/conversations"))
                .build();
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE, produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationModel<?>> demarrerJson(
            @RequestBody(required = false) Demarrage demarrage,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var resultat = messagerie.demarrer(courant.id(), demarrage);
        String chemin = "/conversations/" + resultat.conversation().id();
        var corps = modeleDetail(resultat.conversation());
        if (resultat.creee()) {
            return ResponseEntity.created(Liens.adresse(chemin)).body(corps);
        }
        return ResponseEntity.ok().location(Liens.adresse(chemin)).body(corps);
    }

    @PostMapping(consumes = APPLICATION_FORM_URLENCODED_VALUE, produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> demarrer(@ModelAttribute Demarrage demarrage,
                                         @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var resultat = messagerie.demarrer(courant.id(), demarrage);
        return Liens.rediriger("/conversations/" + resultat.conversation().id());
    }

    @GetMapping(value = "/{id:[0-9]+}", produces = TEXT_HTML_VALUE)
    public String detail(@PathVariable Long id,
                         @AuthenticationPrincipal UtilisateurPrincipal courant,
                         Model modele) {
        modele.addAttribute("conversation", messagerie.consulter(id, courant.id()));
        modele.addAttribute("utilisateurId", courant.id());
        return "conversations/detail";
    }

    @GetMapping(value = "/{id:[0-9]+}", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> detailJson(@PathVariable Long id,
                                             @AuthenticationPrincipal UtilisateurPrincipal courant) {
        return modeleDetail(messagerie.consulter(id, courant.id()));
    }

    @GetMapping(value = "/{id:[0-9]+}/messages", produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    @ResponseBody
    public RepresentationModel<?> messagesJson(@PathVariable Long id,
                                               @AuthenticationPrincipal UtilisateurPrincipal courant) {
        var conversation = messagerie.consulter(id, courant.id());
        var membres = conversation.messages().stream().map(this::modeleMessage).toList();
        String chemin = "/conversations/" + id;
        return HalModelBuilder.emptyHalModel()
                .embed(membres, LinkRelation.of("messages"))
                .link(Liens.vers("self", chemin + "/messages"))
                .link(Liens.vers("conversation", chemin))
                .build();
    }

    @GetMapping(value = "/{id:[0-9]+}/messages", produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> messagesHtml(@PathVariable Long id,
                                             @AuthenticationPrincipal UtilisateurPrincipal courant) {
        messagerie.consulter(id, courant.id());
        return Liens.rediriger("/conversations/" + id);
    }

    @PostMapping(value = "/{id:[0-9]+}/messages", consumes = APPLICATION_JSON_VALUE,
            produces = {HAL_JSON_VALUE, APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<MessageVue>> envoyerMessageJson(
            @PathVariable Long id,
            @RequestBody(required = false) SaisieMessage saisie,
            @AuthenticationPrincipal UtilisateurPrincipal courant) {
        String contenu = saisie == null ? null : saisie.contenu();
        var message = messagerie.envoyerMessage(id, courant.id(), contenu);
        return ResponseEntity.created(Liens.adresse("/conversations/" + id)).body(modeleMessage(message));
    }

    @PostMapping(value = "/{id:[0-9]+}/messages", consumes = APPLICATION_FORM_URLENCODED_VALUE,
            produces = TEXT_HTML_VALUE)
    public ResponseEntity<Void> envoyerMessage(@PathVariable Long id,
                                               @ModelAttribute SaisieMessage saisie,
                                               @AuthenticationPrincipal UtilisateurPrincipal courant) {
        String contenu = saisie == null ? null : saisie.contenu();
        messagerie.envoyerMessage(id, courant.id(), contenu);
        return Liens.rediriger("/conversations/" + id);
    }

    private EntityModel<ConversationVue> modeleResume(ConversationVue conversation) {
        String chemin = "/conversations/" + conversation.id();
        var modele = EntityModel.of(conversation,
                Liens.vers("self", chemin),
                Liens.vers("collection", "/conversations"),
                Liens.vers("messages", chemin + "/messages"));
        if (conversation.annonceId() != null) {
            modele.add(Liens.vers("annonce", "/annonces/" + conversation.annonceId()));
        }
        if (conversation.lotId() != null) {
            modele.add(Liens.vers("lot", "/lots/" + conversation.lotId()));
        }
        return modele;
    }

    private RepresentationModel<?> modeleDetail(ConversationVue conversation) {
        String chemin = "/conversations/" + conversation.id();
        var membres = conversation.messages().stream().map(this::modeleMessage).toList();
        var modele = HalModelBuilder.halModelOf(conversation)
                .embed(membres, LinkRelation.of("messages"))
                .link(Liens.vers("self", chemin))
                .link(Liens.vers("collection", "/conversations"))
                .link(Liens.vers("messages", chemin + "/messages"));
        if (conversation.annonceId() != null) {
            modele.link(Liens.vers("annonce", "/annonces/" + conversation.annonceId()));
        }
        if (conversation.lotId() != null) {
            modele.link(Liens.vers("lot", "/lots/" + conversation.lotId()));
        }
        return modele.build();
    }

    private EntityModel<MessageVue> modeleMessage(MessageVue message) {
        String cheminConversation = "/conversations/" + message.conversationId();
        return EntityModel.of(message,
                Liens.vers("conversation", cheminConversation),
                Liens.vers("collection", cheminConversation + "/messages"));
    }
}
