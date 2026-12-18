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

    /**
     * Ce qui personnalise une page HTML pour l’utilisateur connecté (pastille, favori) : une empreinte qui
     * distingue l’ETag et la date de son dernier changement, qui borne Last-Modified.
     */
    record Personnalisation(String empreinte, Instant date) {
        static Personnalisation de(Long utilisateurId, Navigation.Etat entete, Object... complements) {
            var composantes = new StringBuilder().append(utilisateurId).append('|').append(entete.nonLues());
            for (Object complement : complements) {
                composantes.append('|').append(complement);
            }
            String empreinte = DigestUtils.md5DigestAsHex(composantes.toString().getBytes(StandardCharsets.UTF_8));
            return new Personnalisation(empreinte.substring(0, 16), entete.dateModification());
        }

        String etiqueter(String etiquette) {
            return etiquette.substring(0, etiquette.length() - 1) + "~" + empreinte + "\"";
        }

        Instant borner(Instant modification) {
            return date != null && date.isAfter(modification) ? date : modification;
        }
    }

    static String etiquette(long id, long version, boolean html, boolean proprietaire) {
        return "\"annonce-" + id + "-" + version + (html ? "-html" : "-json")
                + (proprietaire ? "-donneur\"" : "-public\"");
    }

    static Predicate<Long> versionsAcceptees(long id, String condition) {
        return versionsAcceptees(id, condition, null);
    }

    static Predicate<Long> versionsAcceptees(long id, String condition, Personnalisation personnalisation) {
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
            String htmlDonneur = etiquette(id, version, true, true);
            String htmlPublic = etiquette(id, version, true, false);
            var courantes = personnalisation == null
                    ? List.of(htmlDonneur, htmlPublic, etiquette(id, version, false, true),
                            etiquette(id, version, false, false))
                    : List.of(htmlDonneur, htmlPublic, etiquette(id, version, false, true),
                            etiquette(id, version, false, false),
                            personnalisation.etiqueter(htmlDonneur), personnalisation.etiqueter(htmlPublic));
            return etiquettes.stream().anyMatch(e -> !e.weak() && courantes.contains(e.formattedTag()));
        };
    }

    static boolean detailInchange(ServletWebRequest requete, AnnonceVue annonce, Long utilisateurId, boolean html) {
        return detailInchange(requete, annonce, utilisateurId, html, null);
    }

    static boolean detailInchange(ServletWebRequest requete, AnnonceVue annonce, Long utilisateurId, boolean html,
                                  Personnalisation personnalisation) {
        String etag = etiquette(annonce.id(), annonce.version(), html, annonce.appartientA(utilisateurId));
        Instant modification = annonce.dateModification();
        if (personnalisation != null) {
            etag = personnalisation.etiqueter(etag);
            modification = personnalisation.borner(modification);
        }
        return verifier(requete, etag, modification, utilisateurId);
    }

    static boolean listeInchangee(ServletWebRequest requete, PageAnnonces liste, String adresse,
                                 Long utilisateurId, boolean html) {
        return listeInchangee(requete, liste, adresse, utilisateurId, html, null);
    }

    static boolean listeInchangee(ServletWebRequest requete, PageAnnonces liste, String adresse,
                                 Long utilisateurId, boolean html, Personnalisation personnalisation) {
        var page = liste.annonces();
        var etat = new StringBuilder(html ? "html" : "json").append('|').append(adresse).append('|')
                .append(page.getNumber()).append('|').append(page.getSize()).append('|')
                .append(page.getTotalElements()).append('|').append(page.getTotalPages());
        for (AnnonceVue annonce : liste.annonces()) {
            etat.append(etiquette(annonce.id(), annonce.version(), html, annonce.appartientA(utilisateurId)));
        }
        Instant modification = liste.dateModification();
        if (personnalisation != null) {
            etat.append('|').append(personnalisation.empreinte());
            modification = personnalisation.borner(modification);
        }
        String etag = "\"" + DigestUtils.md5DigestAsHex(etat.toString().getBytes(StandardCharsets.UTF_8)) + "\"";
        return verifier(requete, etag, modification, utilisateurId);
    }

    static boolean verifier(ServletWebRequest requete, String etag, Instant modification, Long utilisateurId) {
        requete.getResponse().setHeader(HttpHeaders.CACHE_CONTROL,
                utilisateurId == null ? "public, max-age=60" : "private, no-cache");
        return requete.checkNotModified(etag, modification.toEpochMilli());
    }
}
