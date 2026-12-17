package fr.uca.dons.service;

import fr.uca.dons.domaine.Message;
import java.time.Instant;
import org.springframework.hateoas.server.core.Relation;

@Relation(itemRelation = "message", collectionRelation = "messages")
public record MessageVue(Long id, Long conversationId, Long auteurId, String auteurNom,
                         String contenu, Instant dateEnvoi) {
    static MessageVue depuis(Message message) {
        return new MessageVue(
                message.getId(),
                message.getConversation().getId(),
                message.getAuteur().getId(),
                message.getAuteur().getNom(),
                message.getContenu(),
                message.getDateEnvoi());
    }
}
