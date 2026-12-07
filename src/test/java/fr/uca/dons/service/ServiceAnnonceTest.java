package fr.uca.dons.service;

import fr.uca.dons.depot.AnnonceRepository;
import fr.uca.dons.depot.UtilisateurRepository;
import fr.uca.dons.domaine.*;
import fr.uca.dons.service.ServiceAnnonce.Saisie;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ServiceAnnonceTest {
    private final AnnonceRepository annonces = mock(AnnonceRepository.class);
    private final UtilisateurRepository utilisateurs = mock(UtilisateurRepository.class);
    private final Instant date = Instant.parse("2026-02-01T12:00:00Z");
    private final ServiceAnnonce service = new ServiceAnnonce(annonces, utilisateurs, Clock.fixed(date, ZoneOffset.UTC));

    private Saisie saisie(boolean mainPropre, List<String> mots) {
        return new Saisie("  Lit ", " En bois  ", EtatObjet.BON, " Nice ", mainPropre, false, mots, StatutAnnonce.DONNEE);
    }

    @Test
    void aucunModeDeRemiseEstRefuse() {
        assertThatThrownBy(() -> service.creer(1L, saisie(false, List.of())))
                .isInstanceOf(RequeteInvalideException.class);
        verifyNoInteractions(annonces);
    }

    @Test
    void laCreationNormaliseLesChampsEtFixeLaDateEtLeStatut() {
        when(utilisateurs.getReferenceById(1L)).thenReturn(mock(Utilisateur.class));
        when(annonces.saveAndFlush(any(Annonce.class))).thenAnswer(appel -> appel.getArgument(0));
        var vue = service.creer(1L, saisie(true, Arrays.asList("  ÉTAGÈRE", null, " ", "étagère ", " Bois ")));
        assertThat(vue.motsCles()).containsExactly("bois", "étagère");
        assertThat(vue.titre()).isEqualTo("Lit");
        assertThat(vue.description()).isEqualTo("En bois");
        assertThat(vue.zoneGeographique()).isEqualTo("Nice");
        assertThat(vue.statut()).isEqualTo(StatutAnnonce.DISPONIBLE);
        assertThat(vue.datePublication()).isEqualTo(date);
        assertThat(vue.dateModification()).isEqualTo(date);
    }

    @Test
    void unMotCleTropLongEstRefuse() {
        assertThatThrownBy(() -> service.creer(1L, saisie(true, List.of("a".repeat(256)))))
                .isInstanceOf(RequeteInvalideException.class);
    }

    @Test
    void leDonneurEstVerifieAvantLaVersionPourLesDeuxMutations() {
        Annonce annonce = new Annonce();
        Utilisateur donneur = mock(Utilisateur.class);
        when(donneur.getId()).thenReturn(11L);
        annonce.setDonneur(donneur);
        when(annonces.findPourModificationById(5L)).thenReturn(Optional.of(annonce));
        assertThatThrownBy(() -> service.modifier(5L, 12L, saisie(true, List.of()), false, version -> false))
                .isInstanceOf(AccesInterditException.class);
        assertThatThrownBy(() -> service.supprimer(5L, 12L, version -> false))
                .isInstanceOf(AccesInterditException.class);
        verify(annonces, never()).delete(any());
    }
}
