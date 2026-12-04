package fr.uca.dons.service;

import fr.uca.dons.depot.UtilisateurRepository;
import fr.uca.dons.domaine.Utilisateur;
import fr.uca.dons.securite.UtilisateurPrincipal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServiceAuthentification {
    private final UtilisateurRepository utilisateurs;
    private final BCryptPasswordEncoder encodeur;
    private final Clock horloge;

    public ServiceAuthentification(UtilisateurRepository utilisateurs, BCryptPasswordEncoder encodeur, Clock horloge) {
        this.utilisateurs = utilisateurs;
        this.encodeur = encodeur;
        this.horloge = horloge;
    }

    @Transactional
    public UtilisateurPrincipal inscrire(String nom, String email, String motDePasse) {
        verifierLongueur(motDePasse);
        Utilisateur utilisateur = new Utilisateur();
        utilisateur.setNom(nom.strip());
        utilisateur.setEmail(email.strip().toLowerCase(Locale.ROOT));
        utilisateur.setDateCreation(horloge.instant());
        utilisateur.setMotDePasseHash(encodeur.encode(motDePasse));
        try {
            return UtilisateurPrincipal.depuis(utilisateurs.saveAndFlush(utilisateur));
        } catch (DataIntegrityViolationException e) {
            throw new ConflitMetierException("Cette adresse électronique est déjà utilisée.");
        }
    }

    @Transactional(readOnly = true)
    public UtilisateurPrincipal connecter(String email, String motDePasse) {
        verifierLongueur(motDePasse);
        return utilisateurs.findByEmail(email.strip().toLowerCase(Locale.ROOT))
                .filter(u -> encodeur.matches(motDePasse, u.getMotDePasseHash()))
                .map(UtilisateurPrincipal::depuis)
                .orElseThrow(() -> new IdentifiantsInvalidesException("Identifiants invalides."));
    }

    private void verifierLongueur(String motDePasse) {
        if (motDePasse.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new RequeteInvalideException("Le mot de passe dépasse la limite de 72 octets.");
        }
    }
}
