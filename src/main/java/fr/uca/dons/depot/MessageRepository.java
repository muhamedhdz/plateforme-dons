package fr.uca.dons.depot;

import fr.uca.dons.domaine.Message;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageRepository extends JpaRepository<Message, Long> {
}
