package fr.uca.dons.service;

import fr.uca.dons.depot.AnnonceRepository;
import fr.uca.dons.depot.ConversationRepository;
import fr.uca.dons.depot.LotRepository;
import fr.uca.dons.depot.MessageRepository;
import fr.uca.dons.depot.UtilisateurRepository;
import fr.uca.dons.domaine.Annonce;
import fr.uca.dons.domaine.Conversation;
import fr.uca.dons.domaine.Lot;
import fr.uca.dons.domaine.Message;
import fr.uca.dons.domaine.Utilisateur;
import fr.uca.dons.service.ServiceMessagerie.Demarrage;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ServiceMessagerieTest {
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final MessageRepository messages = mock(MessageRepository.class);
    private final AnnonceRepository annonces = mock(AnnonceRepository.class);
    private final LotRepository lots = mock(LotRepository.class);
    private final UtilisateurRepository utilisateurs = mock(UtilisateurRepository.class);
    private final Instant instantBrut = Instant.parse("2026-04-01T10:15:30.123456789Z");
    private final Instant instantMicros = Instant.parse("2026-04-01T10:15:30.123456Z");
    private final ServiceMessagerie service = new ServiceMessagerie(
            conversations, messages, annonces, lots, utilisateurs,
            Clock.fixed(instantBrut, ZoneOffset.UTC));

    private static Utilisateur utilisateur(Long id, String nom) {
        Utilisateur u = mock(Utilisateur.class);
        when(u.getId()).thenReturn(id);
        when(u.getNom()).thenReturn(nom);
        return u;
    }

    private static Annonce annonce(Long id, String titre, Utilisateur donneur) {
        Annonce a = mock(Annonce.class);
        when(a.getId()).thenReturn(id);
        when(a.getTitre()).thenReturn(titre);
        when(a.getDonneur()).thenReturn(donneur);
        return a;
    }

    private static Lot lot(Long id, String titre, Utilisateur donneur) {
        Lot l = mock(Lot.class);
        when(l.getId()).thenReturn(id);
        when(l.getTitre()).thenReturn(titre);
        when(l.getDonneur()).thenReturn(donneur);
        return l;
    }

    private static Conversation conversation(Long id, Annonce a, Lot l, Utilisateur donneur,
                                             Utilisateur demandeur, Instant creation) {
        Conversation c = mock(Conversation.class);
        when(c.getId()).thenReturn(id);
        when(c.getAnnonce()).thenReturn(a);
        when(c.getLot()).thenReturn(l);
        when(c.getDonneur()).thenReturn(donneur);
        when(c.getDemandeur()).thenReturn(demandeur);
        when(c.getDateCreation()).thenReturn(creation);
        return c;
    }

    @Test
    void demarrerExigeExactementUneAnnonceOuUnLot() {
        assertThatThrownBy(() -> service.demarrer(2L, null))
                .isInstanceOf(RequeteInvalideException.class);
        assertThatThrownBy(() -> service.demarrer(2L, new Demarrage(null, null, null)))
                .isInstanceOf(RequeteInvalideException.class);
        assertThatThrownBy(() -> service.demarrer(2L, new Demarrage(10L, 20L, "Bonjour")))
                .isInstanceOf(RequeteInvalideException.class);
    }

    @Test
    void demarrerRefuseRessourceInconnueEtAutoConversation() {
        Utilisateur alice = utilisateur(1L, "Alice");
        when(annonces.findPourModificationById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.demarrer(2L, new Demarrage(99L, null, null)))
                .isInstanceOf(RessourceIntrouvableException.class);

        when(lots.findPourModificationById(88L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.demarrer(2L, new Demarrage(null, 88L, null)))
                .isInstanceOf(RessourceIntrouvableException.class);

        Annonce a = annonce(10L, "Chaise", alice);
        when(annonces.findPourModificationById(10L)).thenReturn(Optional.of(a));
        assertThatThrownBy(() -> service.demarrer(1L, new Demarrage(10L, null, null)))
                .isInstanceOf(ConflitMetierException.class);

        Lot l = lot(20L, "Lot chaises", alice);
        when(lots.findPourModificationById(20L)).thenReturn(Optional.of(l));
        assertThatThrownBy(() -> service.demarrer(1L, new Demarrage(null, 20L, null)))
                .isInstanceOf(ConflitMetierException.class);
    }

    @Test
    void demarrerRefuseMessageInitialTropLongEtIgnoreMessageBlanc() {
        assertThatThrownBy(() -> service.demarrer(2L, new Demarrage(10L, null, "a".repeat(2001))))
                .isInstanceOf(RequeteInvalideException.class);

        Utilisateur alice = utilisateur(1L, "Alice");
        Utilisateur bob = utilisateur(2L, "Bob");
        Annonce a = annonce(10L, "Chaise", alice);
        when(annonces.findPourModificationById(10L)).thenReturn(Optional.of(a));
        when(conversations.findByDemandeurIdAndAnnonceId(2L, 10L)).thenReturn(Optional.empty());
        when(utilisateurs.findById(2L)).thenReturn(Optional.of(bob));
        when(conversations.saveAndFlush(any(Conversation.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        var resultat = service.demarrer(2L, new Demarrage(10L, null, "   "));

        assertThat(resultat.creee()).isTrue();
        assertThat(resultat.conversation().dateCreation()).isEqualTo(instantMicros);
        assertThat(resultat.conversation().messages()).isEmpty();
        verify(messages, never()).saveAndFlush(any());
    }

    @Test
    void demarrerReutiliseConversationExistanteEtEnregistreMessageInitialSiFourni() {
        Utilisateur alice = utilisateur(1L, "Alice");
        Utilisateur bob = utilisateur(2L, "Bob");
        Annonce a = annonce(10L, "Lampe", alice);
        Conversation existante = conversation(50L, a, null, alice, bob, instantMicros);

        when(annonces.findPourModificationById(10L)).thenReturn(Optional.of(a));
        when(conversations.findByDemandeurIdAndAnnonceId(2L, 10L)).thenReturn(Optional.of(existante));
        when(messages.saveAndFlush(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));
        Message m = new Message();
        m.setConversation(existante);
        m.setAuteur(bob);
        m.setContenu("Toujours dispo ?");
        m.setDateEnvoi(instantMicros);
        when(messages.findByConversationIdOrderByDateEnvoiAscIdAsc(50L)).thenReturn(List.of(m));

        var resultat = service.demarrer(2L, new Demarrage(10L, null, "  Toujours dispo ?  "));

        assertThat(resultat.creee()).isFalse();
        assertThat(resultat.conversation().id()).isEqualTo(50L);
        assertThat(resultat.conversation().messages()).hasSize(1);
        verify(conversations, never()).saveAndFlush(any());
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messages).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getContenu()).isEqualTo("Toujours dispo ?");
        assertThat(captor.getValue().getDateEnvoi()).isEqualTo(instantMicros);
    }

    @Test
    void consulterEtEnvoyerMessageAppliquentControleAccesEtValidationContenu() {
        Utilisateur alice = utilisateur(1L, "Alice");
        Utilisateur bob = utilisateur(2L, "Bob");
        Conversation conv = conversation(50L, null, null, alice, bob, instantMicros);

        when(conversations.findWithDetailsById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.consulter(999L, 1L))
                .isInstanceOf(RessourceIntrouvableException.class);
        assertThatThrownBy(() -> service.envoyerMessage(999L, 1L, "Salut"))
                .isInstanceOf(RessourceIntrouvableException.class);

        when(conversations.findWithDetailsById(50L)).thenReturn(Optional.of(conv));
        assertThatThrownBy(() -> service.consulter(50L, 3L))
                .isInstanceOf(AccesInterditException.class);
        assertThatThrownBy(() -> service.envoyerMessage(50L, 3L, "Intrusion"))
                .isInstanceOf(AccesInterditException.class);

        // Conversation avec annonce et lot détachés (null) ne provoque pas de NPE
        when(messages.findByConversationIdOrderByDateEnvoiAscIdAsc(50L)).thenReturn(List.of());
        ConversationVue vue = service.consulter(50L, 1L);
        assertThat(vue.annonceId()).isNull();
        assertThat(vue.lotId()).isNull();

        // Validation du contenu
        assertThatThrownBy(() -> service.envoyerMessage(50L, 1L, null))
                .isInstanceOf(RequeteInvalideException.class);
        assertThatThrownBy(() -> service.envoyerMessage(50L, 1L, "   "))
                .isInstanceOf(RequeteInvalideException.class);
        assertThatThrownBy(() -> service.envoyerMessage(50L, 1L, "x".repeat(2001)))
                .isInstanceOf(RequeteInvalideException.class);

        when(messages.saveAndFlush(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));
        MessageVue envoye = service.envoyerMessage(50L, 1L, "  " + "x".repeat(2000) + "  ");
        assertThat(envoye.auteurId()).isEqualTo(1L);
        assertThat(envoye.auteurNom()).isEqualTo("Alice");
        assertThat(envoye.contenu()).hasSize(2000);
        assertThat(envoye.dateEnvoi()).isEqualTo(instantMicros);
    }
}
