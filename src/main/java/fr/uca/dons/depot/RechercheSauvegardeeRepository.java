package fr.uca.dons.depot;

import fr.uca.dons.domaine.RechercheSauvegardee;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RechercheSauvegardeeRepository extends JpaRepository<RechercheSauvegardee, Long> {
    List<RechercheSauvegardee> findByUtilisateurIdOrderByDateCreationDescIdDesc(Long utilisateurId);

    List<RechercheSauvegardee> findByNotificationsActivesTrueAndUtilisateurIdNot(Long utilisateurId);
}
