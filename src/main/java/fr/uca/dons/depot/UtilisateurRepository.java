package fr.uca.dons.depot;

import fr.uca.dons.domaine.Utilisateur;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UtilisateurRepository extends JpaRepository<Utilisateur, Long> {
    interface InstantanePersonnel {
        long getNonLues();

        Instant getDateModification();

        boolean isFavori();
    }

    Optional<Utilisateur> findByEmail(String email);

    @Query("""
            select (select count(n) from Notification n where n.utilisateur.id = u.id and n.lue = false) as nonLues,
                   u.datePersonnalisation as dateModification,
                   false as favori
            from Utilisateur u
            where u.id = :utilisateurId
            """)
    Optional<InstantanePersonnel> instantanePersonnel(Long utilisateurId);

    @Query("""
            select (select count(n) from Notification n where n.utilisateur.id = u.id and n.lue = false) as nonLues,
                   u.datePersonnalisation as dateModification,
                   (case when exists (select 1 from Favori f where f.id.utilisateurId = u.id and f.id.annonceId = :annonceId)
                         then true else false end) as favori
            from Utilisateur u
            where u.id = :utilisateurId
            """)
    Optional<InstantanePersonnel> instantanePersonnelPourAnnonce(Long utilisateurId, Long annonceId);

    @Modifying(flushAutomatically = true)
    @Query("update Utilisateur u set u.datePersonnalisation = :date where u.id = :id")
    void personnalisationModifiee(Long id, Instant date);

    @Modifying(flushAutomatically = true)
    @Query("update Utilisateur u set u.datePersonnalisation = :date where u.id in "
            + "(select n.utilisateur.id from Notification n where n.annonce.id = :annonceId and n.lue = false)")
    void personnalisationModifieePourAnnonce(Long annonceId, Instant date);
}
