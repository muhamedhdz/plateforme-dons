package fr.uca.dons.securite;

import fr.uca.dons.depot.UtilisateurRepository;
import fr.uca.dons.service.IdentifiantsInvalidesException;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration
@EnableConfigurationProperties(ProprietesSecurite.class)
public class ConfigurationSecurite {
    @Bean
    Clock horloge() {
        return Clock.systemUTC();
    }

    @Bean
    BCryptPasswordEncoder encodeur() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securite(HttpSecurity http, ServiceJwt jwt, ProprietesSecurite proprietes,
                                 UtilisateurRepository utilisateurs,
                                 @Qualifier("handlerExceptionResolver") HandlerExceptionResolver erreurs)
            throws Exception {
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(a -> a.requestMatchers("/", "/inscription", "/connexion",
                        "/deconnexion", "/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/style.css").permitAll()
                        .requestMatchers(HttpMethod.GET, "/annonces", "/annonces/{id:[0-9]+}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/lots", "/lots/{id:[0-9]+}").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint((requete, reponse, cause) -> {
                    reponse.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    erreurs.resolveException(requete, reponse, null,
                            new IdentifiantsInvalidesException("Connexion requise."));
                }))
                .addFilterBefore(new FiltreJwtStateless(jwt, proprietes.cookieNom(), utilisateurs),
                        UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
