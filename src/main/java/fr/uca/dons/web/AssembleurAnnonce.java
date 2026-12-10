package fr.uca.dons.web;

import fr.uca.dons.service.AnnonceVue;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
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

    public record MetadonneesPage(int page, int taille, long totalElements, int totalPages) {}

    public RepresentationModel<?> liste(Page<AnnonceVue> page, Long utilisateurId, Map<String, String> liens) {
        var meta = new MetadonneesPage(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
        var modele = HalModelBuilder.halModelOf(meta)
                .embed(page.stream().map(a -> detail(a, utilisateurId)).toList(), LinkRelation.of("annonces"))
                .link(Liens.vers("create", "/annonces"));
        liens.forEach((relation, adresse) -> modele.link(Link.of(adresse, relation)));
        return modele.build();
    }
}
