package fr.uca.dons.web;

import fr.uca.dons.service.LotVue;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
import org.springframework.stereotype.Component;

@Component
public class AssembleurLot {
    private final AssembleurAnnonce annonces;

    public AssembleurLot(AssembleurAnnonce annonces) {
        this.annonces = annonces;
    }

    public RepresentationModel<?> detail(LotVue lot, Long utilisateurId) {
        String chemin = "/lots/" + lot.id();
        var modele = HalModelBuilder.halModelOf(lot)
                .embed(lot.annonces().stream().map(a -> annonces.detail(a, utilisateurId)).toList(),
                        LinkRelation.of("annonces"))
                .link(Liens.vers("self", chemin)).link(Liens.vers("collection", "/lots"))
                .link(Liens.vers("donneur", "/utilisateurs/" + lot.donneurId()));
        lot.annonces().forEach(a -> modele.link(Liens.vers("annonce", "/annonces/" + a.id())));
        if (lot.donneurId().equals(utilisateurId)) {
            modele.link(Liens.vers("edit", chemin)).link(Liens.vers("delete", chemin));
        }
        return modele.build();
    }
}
