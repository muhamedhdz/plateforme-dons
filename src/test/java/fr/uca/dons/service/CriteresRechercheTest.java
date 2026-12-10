package fr.uca.dons.service;

import fr.uca.dons.domaine.StatutAnnonce;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

class CriteresRechercheTest {
    @Test
    void rechercheParDefautEtOrdreStable() {
        var criteres = new CriteresRecherche(null, null, null, null, null, null, null, null, null, null);
        var pagination = criteres.pagination();
        assertThat(criteres.statut()).isEqualTo(StatutAnnonce.DISPONIBLE);
        assertThat(pagination.getPageNumber()).isZero();
        assertThat(pagination.getPageSize()).isEqualTo(10);
        assertThat(pagination.getSort()).containsExactly(Sort.Order.desc("datePublication"), Sort.Order.desc("id"));
    }

    @Test
    void conserveLaPremiereGraphieDeChaqueMotEtIgnoreLesChampsBlancs() {
        var criteres = new CriteresRecherche(" ", " Riom ", null, List.of(" ÉTÉ ", "  ", "été", "Sport"),
                null, null, null, "titre", 2, 50);
        assertThat(criteres.q()).isEmpty();
        assertThat(criteres.zone()).isEqualTo("Riom");
        assertThat(criteres.motCle()).containsExactly("ÉTÉ", "Sport");
        assertThat(criteres.pagination().getSort()).containsExactly(Sort.Order.asc("titre").ignoreCase(), Sort.Order.desc("id"));
    }
}
