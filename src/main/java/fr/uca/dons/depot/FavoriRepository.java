package fr.uca.dons.depot;

import fr.uca.dons.domaine.Favori;
import fr.uca.dons.domaine.FavoriId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FavoriRepository extends JpaRepository<Favori, FavoriId> {
}
