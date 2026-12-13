package fr.uca.dons.depot;

import fr.uca.dons.domaine.Annonce;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AnnonceRepository extends JpaRepository<Annonce, Long> {
    @EntityGraph(attributePaths = {"donneur", "motsCles"})
    Optional<Annonce> findWithDetailsById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Annonce> findPourModificationById(Long id);

    @EntityGraph(attributePaths = {"donneur", "motsCles"})
    List<Annonce> findByLotIdOrderById(Long lotId);

    @EntityGraph(attributePaths = {"donneur", "motsCles"})
    List<Annonce> findByLotIsNotNullOrderById();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Annonce a where a.id in :ids or a.lot.id = :lotId order by a.id")
    List<Annonce> verrouillerComposition(Long lotId, Collection<Long> ids);

    @Modifying
    @Query(value = "update catalogue_annonces set derniere_suppression = greatest(derniere_suppression, :date) where id = 1",
            nativeQuery = true)
    void daterSuppression(Instant date);

    @Modifying
    @Query("delete from Favori f where f.annonce.id = :id")
    void retirerDesFavoris(Long id);

    @Modifying
    @Query("delete from Notification n where n.annonce.id = :id")
    void retirerDesNotifications(Long id);

    @Modifying
    @Query("update Conversation c set c.annonce = null where c.annonce.id = :id")
    void detacherDesConversations(Long id);
}
