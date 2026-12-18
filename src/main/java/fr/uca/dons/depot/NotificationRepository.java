package fr.uca.dons.depot;

import fr.uca.dons.domaine.Notification;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    @EntityGraph(attributePaths = {"annonce", "recherche"})
    List<Notification> findByUtilisateurIdOrderByDateCreationDescIdDesc(Long utilisateurId);

    @EntityGraph(attributePaths = {"annonce", "recherche"})
    List<Notification> findByUtilisateurIdAndLueFalseOrderByDateCreationDescIdDesc(Long utilisateurId);

    @EntityGraph(attributePaths = {"annonce", "recherche"})
    Optional<Notification> findWithDetailsById(Long id);

    long countByUtilisateurIdAndLueFalse(Long utilisateurId);

    @Modifying
    @Query("delete from Notification n where n.recherche.id = :rechercheId")
    void supprimerParRechercheId(Long rechercheId);
}
