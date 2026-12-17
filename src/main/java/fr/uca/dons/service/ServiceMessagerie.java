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
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ServiceMessagerie {
    public static final int LONGUEUR_MAX_MESSAGE = 2000;

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final AnnonceRepository annonces;
    private final LotRepository lots;
    private final UtilisateurRepository utilisateurs;
    private final Clock horloge;

    public ServiceMessagerie(ConversationRepository conversations,
                             MessageRepository messages,
                             AnnonceRepository annonces,
                             LotRepository lots,
                             UtilisateurRepository utilisateurs,
                             Clock horloge) {
        this.conversations = conversations;
        this.messages = messages;
        this.annonces = annonces;
        this.lots = lots;
        this.utilisateurs = utilisateurs;
        this.horloge = horloge;
    }

    public record Demarrage(Long annonceId, Long lotId, String messageInitial) {}

    public record ResultatDemarrage(ConversationVue conversation, boolean creee) {}

    public record SaisieMessage(String contenu) {}

    @Transactional(readOnly = true)
    public List<ConversationVue> lister(Long utilisateurId) {
        return conversations
                .findByDonneurIdOrDemandeurIdOrderByDateCreationDescIdDesc(utilisateurId, utilisateurId)
                .stream()
                .map(c -> ConversationVue.depuis(c, List.of()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ConversationVue consulter(Long conversationId, Long utilisateurId) {
        Conversation conversation = pourParticipant(conversationId, utilisateurId);
        return vueAvecMessages(conversation);
    }

    public ResultatDemarrage demarrer(Long demandeurId, Demarrage demarrage) {
        if (demarrage == null) {
            throw new RequeteInvalideException("Les données de la conversation sont obligatoires.");
        }
        boolean aAnnonce = demarrage.annonceId() != null;
        boolean aLot = demarrage.lotId() != null;
        if (aAnnonce == aLot) {
            throw new RequeteInvalideException(
                    "Une conversation doit être rattachée à exactement une annonce ou un lot.");
        }
        String texteInitial = null;
        if (demarrage.messageInitial() != null && !demarrage.messageInitial().isBlank()) {
            texteInitial = ServiceAnnonce.texteRequis(
                    demarrage.messageInitial(), "Le message initial", LONGUEUR_MAX_MESSAGE);
        }

        Annonce annonce = null;
        Lot lot = null;
        Utilisateur donneur;
        Optional<Conversation> existante;

        if (aAnnonce) {
            annonce = annonces.findPourModificationById(demarrage.annonceId())
                    .orElseThrow(() -> new RessourceIntrouvableException("Annonce introuvable."));
            donneur = annonce.getDonneur();
            verifierParticipantsDistincts(donneur.getId(), demandeurId);
            existante = conversations.findByDemandeurIdAndAnnonceId(demandeurId, annonce.getId());
        } else {
            lot = lots.findPourModificationById(demarrage.lotId())
                    .orElseThrow(() -> new RessourceIntrouvableException("Lot introuvable."));
            donneur = lot.getDonneur();
            verifierParticipantsDistincts(donneur.getId(), demandeurId);
            existante = conversations.findByDemandeurIdAndLotId(demandeurId, lot.getId());
        }

        if (existante.isPresent()) {
            Conversation conversation = existante.get();
            if (texteInitial != null) {
                enregistrerMessage(conversation, conversation.getDemandeur(), texteInitial);
            }
            return new ResultatDemarrage(vueAvecMessages(conversation), false);
        }

        Utilisateur demandeur = utilisateurs.findById(demandeurId)
                .orElseThrow(() -> new RessourceIntrouvableException("Utilisateur introuvable."));
        Instant maintenant = horloge.instant().truncatedTo(ChronoUnit.MICROS);
        Conversation nouvelle = new Conversation();
        nouvelle.setAnnonce(annonce);
        nouvelle.setLot(lot);
        nouvelle.setDonneur(donneur);
        nouvelle.setDemandeur(demandeur);
        nouvelle.setDateCreation(maintenant);
        Conversation enregistree = conversations.saveAndFlush(nouvelle);

        List<MessageVue> messagesInitiaux = List.of();
        if (texteInitial != null) {
            Message premier = enregistrerMessage(enregistree, demandeur, texteInitial);
            messagesInitiaux = List.of(MessageVue.depuis(premier));
        }
        return new ResultatDemarrage(ConversationVue.depuis(enregistree, messagesInitiaux), true);
    }

    public MessageVue envoyerMessage(Long conversationId, Long auteurId, String contenu) {
        Conversation conversation = pourParticipant(conversationId, auteurId);
        String texte = ServiceAnnonce.texteRequis(contenu, "Le contenu du message", LONGUEUR_MAX_MESSAGE);
        Utilisateur auteur = conversation.getDonneur().getId().equals(auteurId)
                ? conversation.getDonneur()
                : conversation.getDemandeur();
        return MessageVue.depuis(enregistrerMessage(conversation, auteur, texte));
    }

    private Conversation pourParticipant(Long conversationId, Long utilisateurId) {
        Conversation conversation = conversations.findWithDetailsById(conversationId)
                .orElseThrow(() -> new RessourceIntrouvableException("Conversation introuvable."));
        boolean estDonneur = conversation.getDonneur().getId().equals(utilisateurId);
        boolean estDemandeur = conversation.getDemandeur().getId().equals(utilisateurId);
        if (!estDonneur && !estDemandeur) {
            throw new AccesInterditException("Vous n’avez pas accès à cette conversation.");
        }
        return conversation;
    }

    private ConversationVue vueAvecMessages(Conversation conversation) {
        List<MessageVue> liste = messages.findByConversationIdOrderByDateEnvoiAscIdAsc(conversation.getId())
                .stream()
                .map(MessageVue::depuis)
                .toList();
        return ConversationVue.depuis(conversation, liste);
    }

    private Message enregistrerMessage(Conversation conversation, Utilisateur auteur, String texte) {
        Message message = new Message();
        message.setConversation(conversation);
        message.setAuteur(auteur);
        message.setContenu(texte);
        message.setDateEnvoi(horloge.instant().truncatedTo(ChronoUnit.MICROS));
        return messages.saveAndFlush(message);
    }

    private static void verifierParticipantsDistincts(Long donneurId, Long demandeurId) {
        if (donneurId.equals(demandeurId)) {
            throw new ConflitMetierException("Vous ne pouvez pas ouvrir une conversation avec vous-même.");
        }
    }
}
