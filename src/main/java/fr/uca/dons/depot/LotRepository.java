package fr.uca.dons.depot;

import fr.uca.dons.domaine.Lot;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LotRepository extends JpaRepository<Lot, Long> {
}
