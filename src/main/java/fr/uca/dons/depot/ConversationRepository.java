package fr.uca.dons.depot;

import fr.uca.dons.domaine.Conversation;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {
    @EntityGraph(attributePaths = {"annonce", "lot", "donneur", "demandeur"})
    List<Conversation> findByDonneurIdOrDemandeurIdOrderByDateCreationDescIdDesc(Long donneurId, Long demandeurId);

    @EntityGraph(attributePaths = {"annonce", "lot", "donneur", "demandeur"})
    Optional<Conversation> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"annonce", "lot", "donneur", "demandeur"})
    Optional<Conversation> findByDemandeurIdAndAnnonceId(Long demandeurId, Long annonceId);

    @EntityGraph(attributePaths = {"annonce", "lot", "donneur", "demandeur"})
    Optional<Conversation> findByDemandeurIdAndLotId(Long demandeurId, Long lotId);
}
