package fr.uca.dons.service;

import jakarta.persistence.EntityManager;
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
