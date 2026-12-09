package fr.uca.dons.depot;

import fr.uca.dons.domaine.Annonce;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface RechercheAnnonceRepository extends Repository<Annonce, Long>, JpaSpecificationExecutor<Annonce> {
    @EntityGraph(attributePaths = "motsCles")
    List<Annonce> findAllWithMotsClesByIdIn(Collection<Long> ids);

    @Query("select max(a.dateModification) from Annonce a")
    Optional<Instant> derniereModification();

    @Query(value = "select derniere_suppression from catalogue_annonces where id = 1", nativeQuery = true)
    Instant derniereSuppression();
}
