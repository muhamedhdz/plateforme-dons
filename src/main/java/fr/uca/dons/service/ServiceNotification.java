package fr.uca.dons.service;

import fr.uca.dons.depot.NotificationRepository;
import fr.uca.dons.depot.RechercheSauvegardeeRepository;
import fr.uca.dons.domaine.Annonce;
import fr.uca.dons.domaine.Notification;
import fr.uca.dons.domaine.RechercheSauvegardee;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ServiceNotification {
    private final NotificationRepository notifications;
    private final RechercheSauvegardeeRepository recherches;
    private final Clock horloge;

    public ServiceNotification(NotificationRepository notifications,
                               RechercheSauvegardeeRepository recherches,
                               Clock horloge) {
        this.notifications = notifications;
        this.recherches = recherches;
        this.horloge = horloge;
    }

    public void notifierNouvelleAnnonce(Annonce annonce) {
        Long donneurId = annonce.getDonneur().getId();
        Instant maintenant = horloge.instant().truncatedTo(ChronoUnit.MICROS);
        for (RechercheSauvegardee recherche : recherches.findByNotificationsActivesTrueAndUtilisateurIdNot(donneurId)) {
            if (correspond(recherche, annonce)) {
                Notification notification = new Notification();
                notification.setUtilisateur(recherche.getUtilisateur());
                notification.setRecherche(recherche);
                notification.setAnnonce(annonce);
                notification.setMessage("Nouvelle annonce « " + annonce.getTitre()
                        + " » correspondant à la recherche « " + recherche.getNom() + " ».");
                notification.setLue(false);
                notification.setDateCreation(maintenant);
                notifications.save(notification);
            }
        }
    }

    @Transactional(readOnly = true)
    public List<NotificationVue> lister(Long utilisateurId, boolean nonLuesUniquement) {
        var resultat = nonLuesUniquement
                ? notifications.findByUtilisateurIdAndLueFalseOrderByDateCreationDescIdDesc(utilisateurId)
                : notifications.findByUtilisateurIdOrderByDateCreationDescIdDesc(utilisateurId);
        return resultat.stream().map(NotificationVue::depuis).toList();
    }

    public NotificationVue marquerLue(Long id, Long utilisateurId, Boolean lue) {
        Notification notification = notifications.findWithDetailsById(id)
                .orElseThrow(() -> new RessourceIntrouvableException("Notification introuvable."));
        if (!notification.getUtilisateur().getId().equals(utilisateurId)) {
            throw new AccesInterditException("Cette notification ne vous appartient pas.");
        }
        if (Boolean.FALSE.equals(lue)) {
            throw new RequeteInvalideException("Une notification ne peut être marquée que comme lue.");
        }
        notification.setLue(true);
        notifications.flush();
        return NotificationVue.depuis(notification);
    }

    boolean correspond(RechercheSauvegardee recherche, Annonce annonce) {
        if (!recherche.isNotificationsActives()) {
            return false;
        }
        if (recherche.getUtilisateur() != null && annonce.getDonneur() != null
                && Objects.equals(recherche.getUtilisateur().getId(), annonce.getDonneur().getId())) {
            return false;
        }
        if (nonVide(recherche.getTexte())) {
            String texte = recherche.getTexte().strip().toLowerCase(Locale.ROOT);
            boolean dansTitre = annonce.getTitre() != null
                    && annonce.getTitre().toLowerCase(Locale.ROOT).contains(texte);
            boolean dansDescription = annonce.getDescription() != null
                    && annonce.getDescription().toLowerCase(Locale.ROOT).contains(texte);
            if (!dansTitre && !dansDescription) {
                return false;
            }
        }
        if (nonVide(recherche.getZoneGeographique())) {
            String zone = recherche.getZoneGeographique().strip().toLowerCase(Locale.ROOT);
            if (annonce.getZoneGeographique() == null
                    || !annonce.getZoneGeographique().toLowerCase(Locale.ROOT).contains(zone)) {
                return false;
            }
        }
        if (recherche.getEtatObjet() != null && recherche.getEtatObjet() != annonce.getEtatObjet()) {
            return false;
        }
        if (nonVide(recherche.getMotCle())) {
            String mot = recherche.getMotCle().strip().toLowerCase(Locale.ROOT);
            if (annonce.getMotsCles() == null || annonce.getMotsCles().stream()
                    .noneMatch(m -> m != null && m.toLowerCase(Locale.ROOT).equals(mot))) {
                return false;
            }
        }
        if (recherche.getMainPropre() != null && recherche.getMainPropre() != annonce.isMainPropre()) {
            return false;
        }
        if (recherche.getEnvoiPossible() != null && recherche.getEnvoiPossible() != annonce.isEnvoiPossible()) {
            return false;
        }
        return true;
    }

    private static boolean nonVide(String valeur) {
        return valeur != null && !valeur.isBlank();
    }
}
