package fr.uca.dons.service;

import fr.uca.dons.domaine.Annonce;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.SetJoin;
import java.util.ArrayList;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

final class SpecificationAnnonce {
    private SpecificationAnnonce() {}

    static Specification<Annonce> selon(CriteresRecherche criteres) {
        return (annonce, requete, cb) -> {
            if (Annonce.class.equals(requete.getResultType())) {
                annonce.fetch("donneur");
            }
            var conditions = new ArrayList<Predicate>();
            conditions.add(cb.equal(annonce.get("statut"), criteres.statut()));
            if (!criteres.q().isEmpty()) {
                String motif = motifPartiel(criteres.q());
                conditions.add(cb.or(cb.like(cb.lower(annonce.get("titre")), motif, '!'),
                        cb.like(cb.lower(annonce.get("description")), motif, '!')));
            }
            if (!criteres.zone().isEmpty()) {
                conditions.add(cb.like(cb.lower(annonce.get("zoneGeographique")), motifPartiel(criteres.zone()), '!'));
            }
            if (criteres.etat() != null) {
                conditions.add(cb.equal(annonce.get("etatObjet"), criteres.etat()));
            }
            if (criteres.mainPropre() != null) {
                conditions.add(cb.equal(annonce.get("mainPropre"), criteres.mainPropre()));
            }
            if (criteres.envoiPossible() != null) {
                conditions.add(cb.equal(annonce.get("envoiPossible"), criteres.envoiPossible()));
            }
            for (String mot : criteres.motCle()) {
                var presence = requete.subquery(Integer.class);
                SetJoin<Annonce, String> mots = presence.correlate(annonce).joinSet("motsCles");
                presence.select(cb.literal(1)).where(cb.equal(cb.lower(mots), mot.toLowerCase(Locale.ROOT)));
                conditions.add(cb.exists(presence));
            }
            return cb.and(conditions.toArray(Predicate[]::new));
        };
    }

    private static String motifPartiel(String texte) {
        return "%" + texte.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
