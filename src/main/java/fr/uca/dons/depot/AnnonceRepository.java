package fr.uca.dons.depot;

import fr.uca.dons.domaine.Annonce;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnnonceRepository extends JpaRepository<Annonce, Long> {
}
