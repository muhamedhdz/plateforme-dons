package fr.uca.dons.securite;

import fr.uca.dons.depot.UtilisateurRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class FiltreJwtStateless extends OncePerRequestFilter {
    private final ServiceJwt jwt;
    private final String nomCookie;
    private final UtilisateurRepository utilisateurs;

    public FiltreJwtStateless(ServiceJwt jwt, String nomCookie, UtilisateurRepository utilisateurs) {
        this.jwt = jwt;
        this.nomCookie = nomCookie;
        this.utilisateurs = utilisateurs;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain chaine)
            throws IOException, ServletException {
        reponse.setHeader(HttpHeaders.VARY, "Accept, Cookie, Authorization");
        reponse.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        jwt.verifier(lireJeton(requete)).flatMap(utilisateurs::findById).map(UtilisateurPrincipal::depuis)
                .ifPresent(utilisateur -> {
                    var contexte = SecurityContextHolder.createEmptyContext();
                    contexte.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                            utilisateur, null, List.of()));
                    SecurityContextHolder.setContext(contexte);
                });
        chaine.doFilter(requete, reponse);
    }

    private String lireJeton(HttpServletRequest requete) {
        String entete = requete.getHeader(HttpHeaders.AUTHORIZATION);
        if (entete != null && entete.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return entete.substring(7);
        }
        if (requete.getCookies() != null) {
            for (Cookie cookie : requete.getCookies()) {
                if (nomCookie.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
