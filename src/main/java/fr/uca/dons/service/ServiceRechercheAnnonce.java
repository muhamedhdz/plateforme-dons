package fr.uca.dons.service;

import fr.uca.dons.depot.RechercheAnnonceRepository;
import fr.uca.dons.domaine.Annonce;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ServiceRechercheAnnonce {
    private final RechercheAnnonceRepository annonces;

    public ServiceRechercheAnnonce(RechercheAnnonceRepository annonces) {
        this.annonces = annonces;
    }

    public record PageAnnonces(Page<AnnonceVue> annonces, Instant dateModification) {}

    public PageAnnonces rechercher(CriteresRecherche criteres) {
        var pagination = criteres.pagination();
        var filtre = SpecificationAnnonce.selon(criteres);
        // JPA exprime le décalage de la première ligne avec un entier signé.
        Page<Annonce> page = pagination.getOffset() > Integer.MAX_VALUE
                ? new PageImpl<>(List.of(), pagination, annonces.count(filtre))
                : annonces.findAll(filtre, pagination);
        if (!page.isEmpty()) {
            annonces.findAllWithMotsClesByIdIn(page.stream().map(Annonce::getId).toList());
        }
        Instant suppression = annonces.derniereSuppression();
        Instant modification = annonces.derniereModification().filter(date -> date.isAfter(suppression)).orElse(suppression);
        return new PageAnnonces(page.map(AnnonceVue::depuis), modification);
    }
}
