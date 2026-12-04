package fr.uca.dons.securite;

import fr.uca.dons.domaine.Utilisateur;
import java.time.Instant;

public record UtilisateurPrincipal(Long id, String nom, String email, Instant dateCreation) {
    public static UtilisateurPrincipal depuis(Utilisateur utilisateur) {
        return new UtilisateurPrincipal(utilisateur.getId(), utilisateur.getNom(),
                utilisateur.getEmail(), utilisateur.getDateCreation());
    }
}
