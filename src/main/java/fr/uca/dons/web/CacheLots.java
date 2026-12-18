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
        return inchange(requete, lot, courant, html, null);
    }

    static boolean inchange(ServletWebRequest requete, LotVue lot, Long courant, boolean html,
                            CacheAnnonces.Personnalisation personnalisation) {
        Instant modification = lot.dateModification();
        for (var annonce : lot.annonces()) {
            if (annonce.dateModification().isAfter(modification)) {
                modification = annonce.dateModification();
            }
        }
        String etag = etiquette(lot, html, lot.donneurId().equals(courant));
        if (personnalisation != null) {
            etag = personnalisation.etiqueter(etag);
            modification = personnalisation.borner(modification);
        }
        return CacheAnnonces.verifier(requete, etag, modification, courant);
    }

    static Predicate<LotVue> versionsAcceptees(String condition) {
        return versionsAcceptees(condition, null);
    }

    static Predicate<LotVue> versionsAcceptees(String condition, CacheAnnonces.Personnalisation personnalisation) {
        if (condition == null) {
            return lot -> true;
        }
        String nettoye = condition.strip();
        if (nettoye.isEmpty()) {
            return lot -> false;
        }
        if ("*".equals(nettoye)) {
            return lot -> true;
        }
        List<ETag> etiquettes;
        try {
            etiquettes = ETag.parse(nettoye);
        } catch (IllegalArgumentException e) {
            return lot -> false;
        }
        if (etiquettes.isEmpty()) {
            return lot -> false;
        }
        return lot -> {
            String htmlDonneur = etiquette(lot, true, true);
            String htmlPublic = etiquette(lot, true, false);
            var variantes = personnalisation == null
                    ? List.of(htmlDonneur, htmlPublic, etiquette(lot, false, true), etiquette(lot, false, false))
                    : List.of(htmlDonneur, htmlPublic, etiquette(lot, false, true), etiquette(lot, false, false),
                            personnalisation.etiqueter(htmlDonneur), personnalisation.etiqueter(htmlPublic));
            return etiquettes.stream().anyMatch(e -> !e.weak() && variantes.contains(e.formattedTag()));
        };
    }
}
