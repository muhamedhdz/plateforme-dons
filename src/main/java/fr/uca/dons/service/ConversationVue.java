package fr.uca.dons.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import fr.uca.dons.domaine.Conversation;
import java.time.Instant;
import java.util.List;
import org.springframework.hateoas.server.core.Relation;

@Relation(itemRelation = "conversation", collectionRelation = "conversations")
public record ConversationVue(
        Long id,
        Long annonceId,
        String annonceTitre,
        Long lotId,
        String lotTitre,
        Long donneurId,
        String donneurNom,
        Long demandeurId,
        String demandeurNom,
        Instant dateCreation,
        @JsonIgnore List<MessageVue> messages) {

    static ConversationVue depuis(Conversation conversation, List<MessageVue> messages) {
        var annonce = conversation.getAnnonce();
        var lot = conversation.getLot();
        return new ConversationVue(
                conversation.getId(),
                annonce == null ? null : annonce.getId(),
                annonce == null ? null : annonce.getTitre(),
                lot == null ? null : lot.getId(),
                lot == null ? null : lot.getTitre(),
                conversation.getDonneur().getId(),
                conversation.getDonneur().getNom(),
                conversation.getDemandeur().getId(),
                conversation.getDemandeur().getNom(),
                conversation.getDateCreation(),
                List.copyOf(messages));
    }
}
