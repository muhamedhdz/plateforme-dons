package fr.uca.dons.service;

import fr.uca.dons.domaine.EtatObjet;
import fr.uca.dons.domaine.StatutAnnonce;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

public record CriteresRecherche(String q, String zone, EtatObjet etat, List<String> motCle,
                               Boolean mainPropre, Boolean envoiPossible, StatutAnnonce statut,
                               String tri, Integer page, Integer taille) {
    public CriteresRecherche {
        q = q == null ? "" : q.strip();
        zone = zone == null ? "" : zone.strip();
        motCle = motCle == null ? List.of() : motsDistincts(motCle);
        statut = statut == null ? StatutAnnonce.DISPONIBLE : statut;
        tri = tri == null ? "recent" : tri;
        page = page == null ? 0 : page;
        taille = taille == null ? 10 : taille;
    }

    private static List<String> motsDistincts(List<String> mots) {
        var uniques = new LinkedHashMap<String, String>();
        for (String saisie : mots) {
            if (saisie != null && !saisie.isBlank()) {
                String mot = saisie.strip();
                uniques.putIfAbsent(mot.toLowerCase(Locale.ROOT), mot);
            }
        }
        return List.copyOf(uniques.values());
    }

    PageRequest pagination() {
        if (page < 0 || taille < 1 || taille > 50) {
            throw new RequeteInvalideException("La page doit être positive ou nulle et la taille comprise entre 1 et 50.");
        }
        Sort ordre = switch (tri) {
            case "recent" -> Sort.by(Sort.Direction.DESC, "datePublication", "id");
            case "ancien" -> Sort.by(Sort.Direction.ASC, "datePublication", "id");
            case "titre" -> Sort.by(Sort.Order.asc("titre").ignoreCase(), Sort.Order.desc("id"));
            default -> throw new RequeteInvalideException("Le tri doit être recent, ancien ou titre.");
        };
        return PageRequest.of(page, taille, ordre);
    }
}
