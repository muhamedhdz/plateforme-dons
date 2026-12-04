package fr.uca.dons.web;

import java.net.URI;
import org.springframework.hateoas.Link;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

final class Liens {
    private Liens() {
    }

    static URI adresse(String chemin) {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path(chemin).build().toUri();
    }

    static Link vers(String relation, String chemin) {
        return Link.of(adresse(chemin).toString(), relation);
    }
}
