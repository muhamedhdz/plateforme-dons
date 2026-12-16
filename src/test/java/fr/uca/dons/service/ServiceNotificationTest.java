package fr.uca.dons.service;

import fr.uca.dons.depot.NotificationRepository;
import fr.uca.dons.depot.RechercheSauvegardeeRepository;
import fr.uca.dons.domaine.Annonce;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.Notification;
import fr.uca.dons.domaine.RechercheSauvegardee;
import fr.uca.dons.domaine.Utilisateur;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ServiceNotificationTest {
    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final RechercheSauvegardeeRepository recherches = mock(RechercheSauvegardeeRepository.class);
    private final Instant date = Instant.parse("2026-03-10T09:30:00Z");
    private final ServiceNotification service = new ServiceNotification(
            notifications, recherches, Clock.fixed(date, ZoneOffset.UTC));

    private static Utilisateur utilisateur(Long id) {
        Utilisateur u = mock(Utilisateur.class);
        when(u.getId()).thenReturn(id);
        return u;
    }

    private static Annonce annonce(Long donneurId) {
        Annonce a = new Annonce();
        a.setTitre("Vélo de ville bleu");
        a.setDescription("Très propre, pneus neufs, idéal Clermont");
        a.setZoneGeographique("Clermont-Ferrand");
        a.setEtatObjet(EtatObjet.TRES_BON);
        a.setMainPropre(true);
        a.setEnvoiPossible(false);
        a.getMotsCles().add("sport");
        a.getMotsCles().add("mobilité");
        a.setDonneur(utilisateur(donneurId));
        return a;
    }

    private static RechercheSauvegardee recherche(Long utilisateurId, boolean actives) {
        RechercheSauvegardee r = new RechercheSauvegardee();
        r.setUtilisateur(utilisateur(utilisateurId));
        r.setNom("Vélos Auvergne");
        r.setNotificationsActives(actives);
        return r;
    }

    @Test
    void creeUneNotificationQuandTousLesCriteresCorrespondentInsensibleALaCasse() {
        Annonce a = annonce(1L);
        RechercheSauvegardee r = recherche(2L, true);
        r.setTexte("VÉLO");
        r.setZoneGeographique("clermont");
        r.setEtatObjet(EtatObjet.TRES_BON);
        r.setMotCle("SPORT");
        r.setMainPropre(true);
        r.setEnvoiPossible(false);

        when(recherches.findByNotificationsActivesTrueAndUtilisateurIdNot(1L)).thenReturn(List.of(r));

        service.notifierNouvelleAnnonce(a);

        ArgumentCaptor<Notification> capture = ArgumentCaptor.forClass(Notification.class);
        verify(notifications).save(capture.capture());
        Notification creee = capture.getValue();
        assertThat(creee.getUtilisateur().getId()).isEqualTo(2L);
        assertThat(creee.getRecherche()).isSameAs(r);
        assertThat(creee.getAnnonce()).isSameAs(a);
        assertThat(creee.isLue()).isFalse();
        assertThat(creee.getDateCreation()).isEqualTo(date);
        assertThat(creee.getMessage()).contains("Vélo de ville bleu").contains("Vélos Auvergne");
    }

    @Test
    void texteCorrespondAussiDansLaDescriptionEtRechercheSansCritereCorrespondATout() {
        Annonce a = annonce(1L);
        RechercheSauvegardee parDescription = recherche(2L, true);
        parDescription.setTexte("PNEUS NEUFS");
        RechercheSauvegardee sansCritere = recherche(3L, true);

        when(recherches.findByNotificationsActivesTrueAndUtilisateurIdNot(1L))
                .thenReturn(List.of(parDescription, sansCritere));

        service.notifierNouvelleAnnonce(a);

        verify(notifications, times(2)).save(any(Notification.class));
    }

    @Test
    void aucuneNotificationSiDesactiveeOuSiDonneurEstProprietaire() {
        Annonce a = annonce(1L);
        RechercheSauvegardee desactivee = recherche(2L, false);
        RechercheSauvegardee memeUtilisateur = recherche(1L, true);

        assertThat(service.correspond(desactivee, a)).isFalse();
        assertThat(service.correspond(memeUtilisateur, a)).isFalse();

        when(recherches.findByNotificationsActivesTrueAndUtilisateurIdNot(1L))
                .thenReturn(List.of(desactivee, memeUtilisateur));

        service.notifierNouvelleAnnonce(a);

        verify(notifications, never()).save(any());
    }

    @Test
    void aucuneNotificationSiUnDesCriteresNeCorrespondPas() {
        Annonce a = annonce(1L);

        RechercheSauvegardee mauvaisTexte = recherche(2L, true);
        mauvaisTexte.setTexte("trottinette");
        assertThat(service.correspond(mauvaisTexte, a)).isFalse();

        RechercheSauvegardee mauvaiseZone = recherche(2L, true);
        mauvaiseZone.setZoneGeographique("Lyon");
        assertThat(service.correspond(mauvaiseZone, a)).isFalse();

        RechercheSauvegardee mauvaisEtat = recherche(2L, true);
        mauvaisEtat.setEtatObjet(EtatObjet.NEUF);
        assertThat(service.correspond(mauvaisEtat, a)).isFalse();

        RechercheSauvegardee motClePartielRefuse = recherche(2L, true);
        motClePartielRefuse.setMotCle("spor");
        assertThat(service.correspond(motClePartielRefuse, a)).isFalse();

        RechercheSauvegardee mauvaisMainPropre = recherche(2L, true);
        mauvaisMainPropre.setMainPropre(false);
        assertThat(service.correspond(mauvaisMainPropre, a)).isFalse();

        RechercheSauvegardee mauvaisEnvoi = recherche(2L, true);
        mauvaisEnvoi.setEnvoiPossible(true);
        assertThat(service.correspond(mauvaisEnvoi, a)).isFalse();

        when(recherches.findByNotificationsActivesTrueAndUtilisateurIdNot(1L))
                .thenReturn(List.of(mauvaisTexte, mauvaiseZone, mauvaisEtat,
                        motClePartielRefuse, mauvaisMainPropre, mauvaisEnvoi));

        service.notifierNouvelleAnnonce(a);

        verify(notifications, never()).save(any());
    }

    @Test
    void marquerLueRefuseUnTiersEtUneNotificationInexistante() {
        when(notifications.findWithDetailsById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.marquerLue(99L, 2L, true))
                .isInstanceOf(RessourceIntrouvableException.class);

        Notification n = new Notification();
        n.setUtilisateur(utilisateur(2L));
        when(notifications.findWithDetailsById(5L)).thenReturn(Optional.of(n));
        assertThatThrownBy(() -> service.marquerLue(5L, 3L, true))
                .isInstanceOf(AccesInterditException.class);
        assertThat(n.isLue()).isFalse();
    }

    @Test
    void marquerLueRefuseAnnulationDeLecture() {
        Notification n = new Notification();
        n.setUtilisateur(utilisateur(2L));
        n.setLue(true);
        when(notifications.findWithDetailsById(5L)).thenReturn(Optional.of(n));

        assertThatThrownBy(() -> service.marquerLue(5L, 2L, false))
                .isInstanceOf(RequeteInvalideException.class);
        assertThat(n.isLue()).isTrue();
        verify(notifications, never()).flush();
    }
}
