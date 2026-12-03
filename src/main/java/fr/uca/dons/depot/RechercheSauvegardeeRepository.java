package fr.uca.dons.depot;

import fr.uca.dons.domaine.RechercheSauvegardee;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RechercheSauvegardeeRepository extends JpaRepository<RechercheSauvegardee, Long> {
}
