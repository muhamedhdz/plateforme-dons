package fr.uca.dons.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import fr.uca.dons.domaine.Annonce;
import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.StatutAnnonce;
import java.time.Instant;
import java.util.List;
import org.springframework.hateoas.server.core.Relation;

@Relation(itemRelation = "annonce", collectionRelation = "annonces")
public record AnnonceVue(Long id, String titre, String description, EtatObjet etatObjet, StatutAnnonce statut,
                         Instant datePublication, Instant dateModification, String zoneGeographique,
                         boolean mainPropre, boolean envoiPossible, List<String> motsCles,
                         Long donneurId, String donneurNom, @JsonIgnore Long version) {
    static AnnonceVue depuis(Annonce annonce) {
        return new AnnonceVue(annonce.getId(), annonce.getTitre(), annonce.getDescription(), annonce.getEtatObjet(),
                annonce.getStatut(), annonce.getDatePublication(), annonce.getDateModification(),
                annonce.getZoneGeographique(), annonce.isMainPropre(), annonce.isEnvoiPossible(),
                annonce.getMotsCles().stream().sorted().toList(), annonce.getDonneur().getId(),
                annonce.getDonneur().getNom(), annonce.getVersion());
    }

    public boolean appartientA(Long utilisateurId) {
        return donneurId.equals(utilisateurId);
    }
}
