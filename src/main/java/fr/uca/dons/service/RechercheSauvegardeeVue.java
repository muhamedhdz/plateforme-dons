package fr.uca.dons.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.RechercheSauvegardee;
import java.time.Instant;
import org.springframework.hateoas.server.core.Relation;

@Relation(itemRelation = "recherche", collectionRelation = "recherches")
public record RechercheSauvegardeeVue(Long id, String nom, String texte, String zoneGeographique,
                                      EtatObjet etatObjet, String motCle, Boolean mainPropre,
                                      Boolean envoiPossible, boolean notificationsActives,
                                      Instant dateCreation, @JsonIgnore Long utilisateurId) {
    static RechercheSauvegardeeVue depuis(RechercheSauvegardee recherche) {
        return new RechercheSauvegardeeVue(recherche.getId(), recherche.getNom(), recherche.getTexte(),
                recherche.getZoneGeographique(), recherche.getEtatObjet(), recherche.getMotCle(),
                recherche.getMainPropre(), recherche.getEnvoiPossible(), recherche.isNotificationsActives(),
                recherche.getDateCreation(), recherche.getUtilisateur().getId());
    }
}
