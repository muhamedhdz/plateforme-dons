package fr.uca.dons.depot;

import fr.uca.dons.domaine.RechercheSauvegardee;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RechercheSauvegardeeRepository extends JpaRepository<RechercheSauvegardee, Long> {
    @EntityGraph(attributePaths = "motsCles")
    List<RechercheSauvegardee> findByUtilisateurIdOrderByDateCreationDescIdDesc(Long utilisateurId);

    @EntityGraph(attributePaths = "motsCles")
    List<RechercheSauvegardee> findByNotificationsActivesTrueAndUtilisateurIdNot(Long utilisateurId);
}
