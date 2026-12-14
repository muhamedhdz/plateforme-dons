package fr.uca.dons.web;

import fr.uca.dons.service.LotVue;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.function.Predicate;
import org.springframework.http.ETag;
import org.springframework.util.DigestUtils;
import org.springframework.web.context.request.ServletWebRequest;

final class CacheLots {
    private CacheLots() {}

    private static String etiquette(LotVue lot, boolean html, boolean proprietaire) {
        var valeur = new StringBuilder();
        for (var annonce : lot.annonces()) {
            valeur.append('-').append(annonce.id()).append('.').append(annonce.version());
        }
        String composition = DigestUtils.md5DigestAsHex(valeur.toString().getBytes(StandardCharsets.UTF_8));
        return "\"lot-" + lot.id() + "-" + lot.version() + "-" + composition + (html ? "-html" : "-json")
                + (proprietaire ? "-donneur\"" : "-public\"");
    }

    static boolean inchange(ServletWebRequest requete, LotVue lot, Long courant, boolean html) {
        Instant modification = lot.dateModification();
        for (var annonce : lot.annonces()) {
            if (annonce.dateModification().isAfter(modification)) {
                modification = annonce.dateModification();
            }
        }
        return CacheAnnonces.verifier(requete, etiquette(lot, html, lot.donneurId().equals(courant)),
                modification, courant);
    }

    static Predicate<LotVue> versionsAcceptees(String condition) {
        if (condition == null || condition.strip().equals("*")) {
            return lot -> true;
        }
        List<ETag> etiquettes;
        try {
            etiquettes = ETag.parse(condition);
        } catch (IllegalArgumentException e) {
            return lot -> false;
        }
        return lot -> {
            var variantes = List.of(etiquette(lot, true, true), etiquette(lot, true, false),
                    etiquette(lot, false, true), etiquette(lot, false, false));
            return etiquettes.stream().anyMatch(e -> !e.weak() && variantes.contains(e.formattedTag()));
        };
    }
}
