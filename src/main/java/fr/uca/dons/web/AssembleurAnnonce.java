package fr.uca.dons.web;

import fr.uca.dons.service.AnnonceVue;
import java.util.List;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.stereotype.Component;

@Component
public class AssembleurAnnonce {
    public EntityModel<AnnonceVue> detail(AnnonceVue annonce, Long utilisateurId) {
        String chemin = "/annonces/" + annonce.id();
        var modele = EntityModel.of(annonce, Liens.vers("self", chemin), Liens.vers("collection", "/annonces"),
                Liens.vers("donneur", "/utilisateurs/" + annonce.donneurId()),
                Liens.vers("favori", "/favoris/" + annonce.id()));
        if (annonce.appartientA(utilisateurId)) {
            modele.add(Liens.vers("edit", chemin), Liens.vers("delete", chemin));
        }
        return modele;
    }

    public CollectionModel<EntityModel<AnnonceVue>> liste(List<AnnonceVue> annonces, Long utilisateurId) {
        return CollectionModel.of(annonces.stream().map(a -> detail(a, utilisateurId)).toList(),
                Liens.vers("self", "/annonces"), Liens.vers("create", "/annonces"));
    }
}
