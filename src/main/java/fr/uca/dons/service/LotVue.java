package fr.uca.dons.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import fr.uca.dons.domaine.Lot;
import fr.uca.dons.domaine.StatutLot;
import java.time.Instant;
import java.util.List;

public record LotVue(Long id, String titre, String description, StatutLot statut, Long donneurId,
                     Instant dateModification, @JsonIgnore Long version, @JsonIgnore List<AnnonceVue> annonces) {
    static LotVue depuis(Lot lot, List<AnnonceVue> annonces) {
        return new LotVue(lot.getId(), lot.getTitre(), lot.getDescription(), lot.getStatut(), lot.getDonneur().getId(),
                lot.getDateModification(), lot.getVersion(), annonces);
    }
}
