package fr.uca.dons.service;

import fr.uca.dons.depot.AnnonceRepository;
import fr.uca.dons.depot.LotRepository;
import fr.uca.dons.domaine.*;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ServiceLotTest {
    private final AnnonceRepository annonces = mock(AnnonceRepository.class);
    private final ServiceLot service = new ServiceLot(mock(LotRepository.class), annonces, Clock.systemUTC());

    private void creer(List<Long> ids) {
        service.creer(7L, new ServiceLot.Saisie("Meubles", "Bureau et chaise", ids, null));
    }

    @Test
    void exigeDeuxIdentifiantsDistinctsEtNonNuls() {
        assertThatThrownBy(() -> creer(null)).isInstanceOf(RequeteInvalideException.class);
        assertThatThrownBy(() -> creer(List.of(1L, 1L))).isInstanceOf(RequeteInvalideException.class);
        assertThatThrownBy(() -> creer(Arrays.asList(1L, null))).isInstanceOf(RequeteInvalideException.class);
        verifyNoInteractions(annonces);
    }

    @Test
    void distingueAnnonceAbsenteAutreDonneurIndisponibiliteEtLotExistant() {
        var donneur = mock(Utilisateur.class);
        when(donneur.getId()).thenReturn(7L);
        var autre = mock(Utilisateur.class);
        when(autre.getId()).thenReturn(8L);
        var chaise = new Annonce();
        chaise.setDonneur(donneur);
        chaise.setStatut(StatutAnnonce.DISPONIBLE);
        var table = new Annonce();
        table.setDonneur(autre);
        var ids = List.of(1L, 2L);
        when(annonces.verrouillerComposition(null, Set.copyOf(ids))).thenReturn(List.of(chaise));
        assertThatThrownBy(() -> creer(ids)).isInstanceOf(RessourceIntrouvableException.class);
        when(annonces.verrouillerComposition(null, Set.copyOf(ids))).thenReturn(List.of(chaise, table));
        assertThatThrownBy(() -> creer(ids)).isInstanceOf(AccesInterditException.class);
        table.setDonneur(donneur);
        table.setStatut(StatutAnnonce.RESERVEE);
        assertThatThrownBy(() -> creer(ids)).isInstanceOf(ConflitMetierException.class);
        table.setStatut(StatutAnnonce.DISPONIBLE);
        table.setLot(new Lot());
        assertThatThrownBy(() -> creer(ids)).isInstanceOf(ConflitMetierException.class);
    }
}
