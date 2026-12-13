package fr.uca.dons.depot;

import fr.uca.dons.domaine.Lot;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LotRepository extends JpaRepository<Lot, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Lot> findPourModificationById(Long id);
}
