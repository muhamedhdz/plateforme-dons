package fr.uca.dons;

import fr.uca.dons.depot.FavoriRepository;
import fr.uca.dons.domaine.*;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class ModeleInitialTest {
    @Autowired EntityManager entites;
    @Autowired FavoriRepository favoris;

    @Test
    void relireUneAnnonceSesMotsClesEtLaCleComposeeDuFavori() {
        Instant maintenant = Instant.parse("2026-02-01T10:00:00Z");
        Utilisateur donneur = new Utilisateur();
        donneur.setEmail("modele@example.org");
        donneur.setNom("Alex");
        donneur.setMotDePasseHash("empreinte de test");
        donneur.setDateCreation(maintenant);
        entites.persist(donneur);

        Lot lot = new Lot();
        lot.setDonneur(donneur);
        lot.setTitre("Mobilier");
        lot.setDescription("Un ensemble de meubles");
        lot.setStatut(StatutLot.DISPONIBLE);
        lot.setDateCreation(maintenant);
        lot.setDateModification(maintenant);
        entites.persist(lot);

        Annonce annonce = new Annonce();
        annonce.setDonneur(donneur);
        annonce.setLot(lot);
        annonce.setTitre("Chaise");
        annonce.setDescription("Chaise en bois");
        annonce.setZoneGeographique("Clermont");
        annonce.setEtatObjet(EtatObjet.BON);
        annonce.setStatut(StatutAnnonce.DISPONIBLE);
        annonce.setDatePublication(maintenant);
        annonce.setDateModification(maintenant);
        annonce.setMainPropre(true);
        annonce.getMotsCles().addAll(Set.of("bois", "mobilier"));
        entites.persist(annonce);

        Favori favori = new Favori();
        favori.setAnnonce(annonce);
        favori.setUtilisateur(donneur);
        favori.setDateAjout(maintenant);
        favoris.saveAndFlush(favori);
        entites.clear();

        var relu = favoris.findById(new FavoriId(donneur.getId(), annonce.getId())).orElseThrow();
        assertThat(relu.getDateAjout()).isEqualTo(maintenant);
        var objet = relu.getAnnonce();
        assertThat(objet.getMotsCles()).containsExactlyInAnyOrder("bois", "mobilier");
        assertThat(objet.getLot().getStatut()).isEqualTo(StatutLot.DISPONIBLE);
        assertThat(objet.getEtatObjet()).isEqualTo(EtatObjet.BON);
        long version = objet.getVersion();
        objet.setStatut(StatutAnnonce.RESERVEE);
        entites.flush();
        assertThat(objet.getVersion()).isGreaterThan(version);
    }
}
