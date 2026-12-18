package fr.uca.dons.service;

import fr.uca.dons.depot.AnnonceRepository;
import fr.uca.dons.depot.UtilisateurRepository;
import fr.uca.dons.domaine.Annonce;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.StatutAnnonce;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ServiceAnnonce {
    private final AnnonceRepository annonces;
    private final UtilisateurRepository utilisateurs;
    private final Clock horloge;
    private final ServiceNotification notifications;

    public ServiceAnnonce(AnnonceRepository annonces, UtilisateurRepository utilisateurs, Clock horloge) {
        this(annonces, utilisateurs, horloge, null);
    }

    @Autowired
    public ServiceAnnonce(AnnonceRepository annonces, UtilisateurRepository utilisateurs, Clock horloge,
                          ServiceNotification notifications) {
        this.annonces = annonces;
        this.utilisateurs = utilisateurs;
        this.horloge = horloge;
        this.notifications = notifications;
    }

    public record Saisie(String titre, String description, EtatObjet etatObjet, String zoneGeographique,
                        Boolean mainPropre, Boolean envoiPossible, List<String> motsCles, StatutAnnonce statut) {}

    @Transactional(readOnly = true)
    public AnnonceVue consulter(Long id) {
        return annonces.findWithDetailsById(id).map(AnnonceVue::depuis).orElseThrow(ServiceAnnonce::introuvable);
    }

    @Transactional(readOnly = true)
    public AnnonceVue editer(Long id, Long utilisateurId) {
        AnnonceVue vue = consulter(id);
        verifierDonneur(vue.donneurId(), utilisateurId);
        return vue;
    }

    public AnnonceVue creer(Long utilisateurId, Saisie saisie) {
        Annonce annonce = new Annonce();
        renseigner(annonce, saisie, false);
        annonce.setDonneur(utilisateurs.getReferenceById(utilisateurId));
        annonce.setDatePublication(annonce.getDateModification());
        annonce.setStatut(StatutAnnonce.DISPONIBLE);
        Annonce enregistree = annonces.saveAndFlush(annonce);
        if (notifications != null) {
            notifications.notifierNouvelleAnnonce(enregistree);
        }
        return AnnonceVue.depuis(enregistree);
    }

    public AnnonceVue modifier(Long id, Long utilisateurId, Saisie saisie, boolean partielle,
                               Predicate<Long> versionAcceptee) {
        Annonce annonce = pourEcriture(id, utilisateurId, versionAcceptee);
        if (annonce.getLot() != null && saisie.statut() != null && saisie.statut() != annonce.getStatut()) {
            throw new ConflitMetierException("Le statut de cette annonce dépend du lot.");
        }
        renseigner(annonce, saisie, partielle);
        if (saisie.statut() != null) {
            annonce.setStatut(saisie.statut());
        }
        annonces.flush();
        return AnnonceVue.depuis(annonce);
    }

    public void supprimer(Long id, Long utilisateurId, Predicate<Long> versionAcceptee) {
        Annonce annonce = pourEcriture(id, utilisateurId, versionAcceptee);
        if (annonce.getLot() != null) {
            throw new ConflitMetierException("Détachez cette annonce du lot avant de la supprimer.");
        }
        annonces.retirerDesFavoris(id);
        utilisateurs.personnalisationModifieePourAnnonce(id, horloge.instant());
        annonces.retirerDesNotifications(id);
        annonces.detacherDesConversations(id);
        annonces.delete(annonce);
        annonces.daterSuppression(horloge.instant());
    }

    private Annonce pourEcriture(Long id, Long utilisateurId, Predicate<Long> versionAcceptee) {
        Annonce annonce = annonces.findPourModificationById(id).orElseThrow(ServiceAnnonce::introuvable);
        verifierDonneur(annonce.getDonneur().getId(), utilisateurId);
        if (!versionAcceptee.test(annonce.getVersion())) {
            throw new PreconditionEchoueeException("La version de l’annonce a changé.");
        }
        return annonce;
    }

    private static RessourceIntrouvableException introuvable() {
        return new RessourceIntrouvableException("Annonce introuvable.");
    }

    private static void verifierDonneur(Long donneurId, Long utilisateurId) {
        if (!donneurId.equals(utilisateurId)) {
            throw new AccesInterditException("Seul le donneur peut modifier ou supprimer cette annonce.");
        }
    }

    private void renseigner(Annonce annonce, Saisie saisie, boolean partielle) {
        if (!partielle || saisie.titre() != null) {
            annonce.setTitre(texteRequis(saisie.titre(), "Le titre", 255));
        }
        if (!partielle || saisie.description() != null) {
            annonce.setDescription(texteRequis(saisie.description(), "La description", Integer.MAX_VALUE));
        }
        if (!partielle || saisie.zoneGeographique() != null) {
            annonce.setZoneGeographique(texteRequis(saisie.zoneGeographique(), "La zone géographique", 255));
        }
        if (!partielle || saisie.etatObjet() != null) {
            if (saisie.etatObjet() == null) {
                throw new RequeteInvalideException("L’état de l’objet est obligatoire.");
            }
            annonce.setEtatObjet(saisie.etatObjet());
        }
        if (!partielle || saisie.mainPropre() != null) {
            annonce.setMainPropre(Boolean.TRUE.equals(saisie.mainPropre()));
        }
        if (!partielle || saisie.envoiPossible() != null) {
            annonce.setEnvoiPossible(Boolean.TRUE.equals(saisie.envoiPossible()));
        }
        if (!annonce.isMainPropre() && !annonce.isEnvoiPossible()) {
            throw new RequeteInvalideException("Choisissez au moins un mode de remise.");
        }
        if (!partielle || saisie.motsCles() != null) {
            var mots = new LinkedHashSet<String>();
            if (saisie.motsCles() != null) {
                for (String brut : saisie.motsCles()) {
                    if (brut != null && !brut.isBlank()) {
                        mots.add(texteRequis(brut.strip().toLowerCase(Locale.ROOT), "Le mot-clé", 255));
                    }
                }
            }
            annonce.getMotsCles().clear();
            annonce.getMotsCles().addAll(mots);
        }
        annonce.setDateModification(horloge.instant().truncatedTo(ChronoUnit.MICROS));
    }

    static String texteRequis(String valeur, String champ, int maximum) {
        if (valeur == null || valeur.isBlank()) {
            throw new RequeteInvalideException(champ + " est obligatoire.");
        }
        String texte = valeur.strip();
        if (texte.length() > maximum) {
            throw new RequeteInvalideException(champ + " dépasse la limite de " + maximum + " caractères.");
        }
        return texte;
    }
}
