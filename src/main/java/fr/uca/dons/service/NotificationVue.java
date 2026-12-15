package fr.uca.dons.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import fr.uca.dons.domaine.Notification;
import java.time.Instant;
import org.springframework.hateoas.server.core.Relation;

@Relation(itemRelation = "notification", collectionRelation = "notifications")
public record NotificationVue(Long id, Long annonceId, String annonceTitre, Long rechercheId,
                              String rechercheNom, String message, boolean lue,
                              Instant dateCreation, @JsonIgnore Long utilisateurId) {
    static NotificationVue depuis(Notification notification) {
        return new NotificationVue(notification.getId(), notification.getAnnonce().getId(),
                notification.getAnnonce().getTitre(), notification.getRecherche().getId(),
                notification.getRecherche().getNom(), notification.getMessage(), notification.isLue(),
                notification.getDateCreation(), notification.getUtilisateur().getId());
    }
}
