package fr.uca.dons.depot;

import fr.uca.dons.domaine.Favori;
import fr.uca.dons.domaine.FavoriId;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FavoriRepository extends JpaRepository<Favori, FavoriId> {
    @EntityGraph(attributePaths = {"annonce.donneur", "annonce.motsCles"})
    List<Favori> findByUtilisateurIdOrderByDateAjoutDescAnnonceIdAsc(Long utilisateurId);
}
