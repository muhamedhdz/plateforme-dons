package fr.uca.dons.depot;

import fr.uca.dons.domaine.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {
}
