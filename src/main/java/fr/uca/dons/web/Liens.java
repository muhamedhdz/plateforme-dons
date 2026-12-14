package fr.uca.dons.web;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.hateoas.Link;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriUtils;

final class Liens {
    private Liens() {
    }

    static URI adresse(String chemin) {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path(chemin).build().toUri();
    }

    static Link vers(String relation, String chemin) {
        return Link.of(adresse(chemin).toString(), relation);
    }

    static ResponseEntity<Void> rediriger(String chemin) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(adresse(chemin)).build();
    }

    static Map<String, String> pagination(Page<?> page, Map<String, String[]> parametres) {
        var base = ServletUriComponentsBuilder.fromCurrentContextPath().path("/annonces");
        for (String nom : List.of("q", "zone", "etat", "motCle", "mainPropre", "envoiPossible", "statut",
                "tri", "taille", "page")) {
            for (String valeur : parametres.getOrDefault(nom, new String[0])) {
                if (!valeur.isBlank()) {
                    base.queryParam(nom, UriUtils.encode(valeur, StandardCharsets.UTF_8));
                }
            }
        }
        var liens = new LinkedHashMap<String, String>();
        liens.put("self", base.build(true).toUriString());
        int derniere = Math.max(0, page.getTotalPages() - 1);
        liens.put("first", base.replaceQueryParam("page", 0).build(true).toUriString());
        if (page.hasPrevious() && page.getTotalPages() > 0) {
            int precedente = Math.min(page.getNumber() - 1, derniere);
            liens.put("prev", base.replaceQueryParam("page", precedente).build(true).toUriString());
        }
        if (page.getNumber() < derniere) {
            liens.put("next", base.replaceQueryParam("page", page.getNumber() + 1).build(true).toUriString());
        }
        liens.put("last", base.replaceQueryParam("page", derniere).build(true).toUriString());
        return liens;
    }
}
