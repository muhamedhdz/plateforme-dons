package fr.uca.dons.service;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.hibernate.BaseSessionEventListener;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
@Sql("/recherche-annonces.sql")
class RequetesRechercheAnnonceTest {
    @Autowired ServiceRechercheAnnonce service;
    @Autowired ServiceRechercheSauvegardee recherches;
    @Autowired ServiceAuthentification comptes;
    @Autowired EntityManager entites;

    private static class CompteurSql extends BaseSessionEventListener {
        int requetes;

        @Override
        public void jdbcExecuteStatementStart() {
            requetes++;
        }
    }

    @Test
    void chargerLesMotsClesCouteAutantDeRequetesPourUneOuTroisAnnonces() {
        var compteur = new CompteurSql();
        entites.unwrap(Session.class).addEventListeners(compteur);
        int petitePage = mesurer(1, compteur);
        int grandePage = mesurer(3, compteur);
        assertThat(petitePage).isPositive();
        assertThat(grandePage).isEqualTo(petitePage);
    }

    @Test
    void listerLesRecherchesSauvegardeesChargeLesMotsClesEnNombreConstantDeRequetes() {
        Long utilisateur = comptes.inscrire("Milo", UUID.randomUUID() + "@example.org", "mot de passe").id();
        recherches.creer(utilisateur, new ServiceRechercheSauvegardee.Saisie("R1", null, null, null, null, null, null,
                true, List.of("velo", "urbain"), null));
        var compteur = new CompteurSql();
        entites.unwrap(Session.class).addEventListeners(compteur);
        int uneRecherche = mesurerRecherches(utilisateur, 1, compteur);

        recherches.creer(utilisateur, new ServiceRechercheSauvegardee.Saisie("R2", null, null, null, null, null, null,
                true, List.of("sport", "ville"), null));
        recherches.creer(utilisateur, new ServiceRechercheSauvegardee.Saisie("R3", null, null, null, null, null, null,
                true, List.of("bois"), null));
        int troisRecherches = mesurerRecherches(utilisateur, 3, compteur);

        assertThat(uneRecherche).isEqualTo(1);
        assertThat(troisRecherches).isEqualTo(uneRecherche);
    }

    private int mesurerRecherches(Long utilisateurId, int attendu, CompteurSql compteur) {
        entites.flush();
        entites.clear();
        int avant = compteur.requetes;
        var liste = recherches.lister(utilisateurId);
        assertThat(liste).hasSize(attendu)
                .allSatisfy(recherche -> assertThat(recherche.motsCles()).isNotEmpty());
        return compteur.requetes - avant;
    }

    private int mesurer(int taille, CompteurSql compteur) {
        entites.clear();
        int avant = compteur.requetes;
        var criteres = new CriteresRecherche(null, null, null, null, null, null, null, null, 0, taille);
        var page = service.rechercher(criteres).annonces();
        assertThat(page.getContent()).hasSize(taille)
                .allSatisfy(annonce -> assertThat(annonce.motsCles()).contains("été & A+B"));
        return compteur.requetes - avant;
    }
}
