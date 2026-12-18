package fr.uca.dons.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.RechercheSauvegardee;
import fr.uca.dons.domaine.StatutAnnonce;
import java.time.Instant;
import java.util.List;
import org.springframework.hateoas.server.core.Relation;

@Relation(itemRelation = "recherche", collectionRelation = "recherches")
public record RechercheSauvegardeeVue(Long id, String nom, String texte, String zoneGeographique,
                                      EtatObjet etatObjet, String motCle, Boolean mainPropre,
                                      Boolean envoiPossible, boolean notificationsActives,
                                      Instant dateCreation, @JsonIgnore Long utilisateurId,
                                      List<String> motsCles, StatutAnnonce statut) {
    static RechercheSauvegardeeVue depuis(RechercheSauvegardee recherche) {
        return new RechercheSauvegardeeVue(recherche.getId(), recherche.getNom(), recherche.getTexte(),
                recherche.getZoneGeographique(), recherche.getEtatObjet(), recherche.getMotCle(),
                recherche.getMainPropre(), recherche.getEnvoiPossible(), recherche.isNotificationsActives(),
                recherche.getDateCreation(), recherche.getUtilisateur().getId(),
                List.copyOf(recherche.getMotsCles()), recherche.getStatut());
    }
}
