package fr.uca.dons.web;

import fr.uca.dons.service.AnnonceVue;
import fr.uca.dons.service.ServiceRechercheAnnonce.PageAnnonces;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.function.Predicate;
import org.springframework.http.ETag;
import org.springframework.http.HttpHeaders;
import org.springframework.util.DigestUtils;
import org.springframework.web.context.request.ServletWebRequest;

final class CacheAnnonces {
    private CacheAnnonces() {}

    static String etiquette(long id, long version, boolean html, boolean proprietaire) {
        return "\"annonce-" + id + "-" + version + (html ? "-html" : "-json")
                + (proprietaire ? "-donneur\"" : "-public\"");
    }

    static Predicate<Long> versionsAcceptees(long id, String condition) {
        if (condition == null) {
            return version -> true;
        }
        String nettoye = condition.strip();
        if (nettoye.isEmpty()) {
            return version -> false;
        }
        if ("*".equals(nettoye)) {
            return version -> true;
        }
        List<ETag> etiquettes;
        try {
            etiquettes = ETag.parse(nettoye);
        } catch (IllegalArgumentException e) {
            return version -> false;
        }
        if (etiquettes.isEmpty()) {
            return version -> false;
        }
        return version -> {
            var courantes = List.of(etiquette(id, version, true, true), etiquette(id, version, true, false),
                    etiquette(id, version, false, true), etiquette(id, version, false, false));
            return etiquettes.stream().anyMatch(e -> !e.weak() && courantes.contains(e.formattedTag()));
        };
    }

    static boolean detailInchange(ServletWebRequest requete, AnnonceVue annonce, Long utilisateurId, boolean html) {
        String etag = etiquette(annonce.id(), annonce.version(), html, annonce.appartientA(utilisateurId));
        return verifier(requete, etag, annonce.dateModification(), utilisateurId);
    }

    static boolean listeInchangee(ServletWebRequest requete, PageAnnonces liste, String adresse,
                                 Long utilisateurId, boolean html) {
        var page = liste.annonces();
        var etat = new StringBuilder(html ? "html" : "json").append('|').append(adresse).append('|')
                .append(page.getNumber()).append('|').append(page.getSize()).append('|')
                .append(page.getTotalElements()).append('|').append(page.getTotalPages());
        for (AnnonceVue annonce : liste.annonces()) {
            etat.append(etiquette(annonce.id(), annonce.version(), html, annonce.appartientA(utilisateurId)));
        }
        String etag = "\"" + DigestUtils.md5DigestAsHex(etat.toString().getBytes(StandardCharsets.UTF_8)) + "\"";
        return verifier(requete, etag, liste.dateModification(), utilisateurId);
    }

    private static boolean verifier(ServletWebRequest requete, String etag, Instant modification, Long utilisateurId) {
        requete.getResponse().setHeader(HttpHeaders.CACHE_CONTROL,
                utilisateurId == null ? "public, max-age=60" : "private, no-cache");
        return requete.checkNotModified(etag, modification.toEpochMilli());
    }
}
