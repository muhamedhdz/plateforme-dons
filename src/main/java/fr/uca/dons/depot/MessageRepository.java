package fr.uca.dons.depot;

import fr.uca.dons.domaine.Message;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageRepository extends JpaRepository<Message, Long> {
    @EntityGraph(attributePaths = {"auteur"})
    List<Message> findByConversationIdOrderByDateEnvoiAscIdAsc(Long conversationId);
}
