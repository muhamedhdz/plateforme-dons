package fr.uca.dons.domaine;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class FavoriId implements Serializable {
    private Long utilisateurId;
    private Long annonceId;

    protected FavoriId() {
    }

    public FavoriId(Long utilisateurId, Long annonceId) {
        this.utilisateurId = utilisateurId;
        this.annonceId = annonceId;
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    public Long getAnnonceId() {
        return annonceId;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof FavoriId cle
                && Objects.equals(utilisateurId, cle.utilisateurId)
                && Objects.equals(annonceId, cle.annonceId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(utilisateurId, annonceId);
    }
}
