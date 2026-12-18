package fr.uca.dons.service;

import fr.uca.dons.depot.NotificationRepository;
import fr.uca.dons.depot.RechercheSauvegardeeRepository;
import fr.uca.dons.depot.UtilisateurRepository;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.RechercheSauvegardee;
import fr.uca.dons.domaine.StatutAnnonce;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ServiceRechercheSauvegardee {
    private final RechercheSauvegardeeRepository recherches;
    private final NotificationRepository notifications;
    private final UtilisateurRepository utilisateurs;
    private final Clock horloge;

    public ServiceRechercheSauvegardee(RechercheSauvegardeeRepository recherches,
                                       NotificationRepository notifications,
                                       UtilisateurRepository utilisateurs,
                                       Clock horloge) {
        this.recherches = recherches;
        this.notifications = notifications;
        this.utilisateurs = utilisateurs;
        this.horloge = horloge;
    }

    /**
     * {@code motCle} (un mot) et {@code motsCles} (plusieurs) se cumulent ; le statut reproduit celui filtré dans
     * /annonces, de sorte qu’une recherche sauvegardée conserve tous les critères actifs.
     */
    public record Saisie(String nom, String texte, String zoneGeographique, EtatObjet etatObjet,
                         String motCle, Boolean mainPropre, Boolean envoiPossible, Boolean notificationsActives,
                         List<String> motsCles, StatutAnnonce statut) {}

    @Transactional(readOnly = true)
    public List<RechercheSauvegardeeVue> lister(Long utilisateurId) {
        return recherches.findByUtilisateurIdOrderByDateCreationDescIdDesc(utilisateurId).stream()
                .map(RechercheSauvegardeeVue::depuis).toList();
    }

    @Transactional(readOnly = true)
    public RechercheSauvegardeeVue consulter(Long id, Long utilisateurId) {
        return RechercheSauvegardeeVue.depuis(pourUtilisateur(id, utilisateurId));
    }

    public RechercheSauvegardeeVue creer(Long utilisateurId, Saisie saisie) {
        if (saisie == null) {
            throw new RequeteInvalideException("Les données de la recherche sont obligatoires.");
        }
        RechercheSauvegardee recherche = new RechercheSauvegardee();
        recherche.setUtilisateur(utilisateurs.getReferenceById(utilisateurId));
        recherche.setNom(ServiceAnnonce.texteRequis(saisie.nom(), "Le nom", 255));
        recherche.setTexte(texteOptionnel(saisie.texte(), "Le texte", 255));
        recherche.setZoneGeographique(texteOptionnel(saisie.zoneGeographique(), "La zone géographique", 255));
        recherche.setEtatObjet(saisie.etatObjet());
        recherche.setMotsCles(motsCles(saisie));
        recherche.setStatut(saisie.statut());
        recherche.setMainPropre(saisie.mainPropre());
        recherche.setEnvoiPossible(saisie.envoiPossible());
        recherche.setNotificationsActives(saisie.notificationsActives() == null || saisie.notificationsActives());
        recherche.setDateCreation(horloge.instant().truncatedTo(ChronoUnit.MICROS));
        return RechercheSauvegardeeVue.depuis(recherches.saveAndFlush(recherche));
    }

    public RechercheSauvegardeeVue modifier(Long id, Long utilisateurId, Saisie saisie) {
        return modifier(id, utilisateurId, saisie, false, false, false, false);
    }

    public RechercheSauvegardeeVue modifier(Long id, Long utilisateurId, Saisie saisie,
                                            boolean effacerEtatObjet, boolean effacerMainPropre,
                                            boolean effacerEnvoiPossible, boolean effacerStatut) {
        RechercheSauvegardee recherche = pourUtilisateur(id, utilisateurId);
        if (saisie != null) {
            if (saisie.nom() != null) {
                recherche.setNom(ServiceAnnonce.texteRequis(saisie.nom(), "Le nom", 255));
            }
            if (saisie.texte() != null) {
                recherche.setTexte(texteOptionnel(saisie.texte(), "Le texte", 255));
            }
            if (saisie.zoneGeographique() != null) {
                recherche.setZoneGeographique(texteOptionnel(saisie.zoneGeographique(), "La zone géographique", 255));
            }
            if (saisie.etatObjet() != null || effacerEtatObjet) {
                recherche.setEtatObjet(saisie.etatObjet());
            }
            if (saisie.motCle() != null || saisie.motsCles() != null) {
                recherche.setMotsCles(motsCles(saisie));
            }
            if (saisie.statut() != null || effacerStatut) {
                recherche.setStatut(saisie.statut());
            }
            if (saisie.mainPropre() != null || effacerMainPropre) {
                recherche.setMainPropre(saisie.mainPropre());
            }
            if (saisie.envoiPossible() != null || effacerEnvoiPossible) {
                recherche.setEnvoiPossible(saisie.envoiPossible());
            }
            if (saisie.notificationsActives() != null) {
                recherche.setNotificationsActives(saisie.notificationsActives());
            }
            recherches.flush();
        }
        return RechercheSauvegardeeVue.depuis(recherche);
    }

    public void supprimer(Long id, Long utilisateurId) {
        RechercheSauvegardee recherche = pourUtilisateur(id, utilisateurId);
        notifications.supprimerParRechercheId(id);
        recherches.delete(recherche);
        utilisateurs.personnalisationModifiee(utilisateurId, horloge.instant());
    }

    /** Mots-clés distincts sans tenir compte de la casse, comme les critères de /annonces. */
    private static List<String> motsCles(Saisie saisie) {
        var mots = new ArrayList<String>();
        if (saisie.motsCles() != null) {
            mots.addAll(saisie.motsCles());
        }
        if (saisie.motCle() != null) {
            mots.add(saisie.motCle());
        }
        var uniques = new LinkedHashMap<String, String>();
        for (String saisi : mots) {
            String mot = texteOptionnel(saisi, "Le mot-clé", 255);
            if (mot != null) {
                uniques.putIfAbsent(mot.toLowerCase(Locale.ROOT), mot);
            }
        }
        return List.copyOf(uniques.values());
    }

    private RechercheSauvegardee pourUtilisateur(Long id, Long utilisateurId) {
        RechercheSauvegardee recherche = recherches.findById(id)
                .orElseThrow(() -> new RessourceIntrouvableException("Recherche sauvegardée introuvable."));
        if (!recherche.getUtilisateur().getId().equals(utilisateurId)) {
            throw new AccesInterditException("Cette recherche sauvegardée ne vous appartient pas.");
        }
        return recherche;
    }

    private static String texteOptionnel(String valeur, String champ, int maximum) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        String texte = valeur.strip();
        if (texte.length() > maximum) {
            throw new RequeteInvalideException(champ + " dépasse la limite de " + maximum + " caractères.");
        }
        return texte;
    }
}
