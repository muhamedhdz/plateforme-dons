package fr.uca.dons.securite;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("dons.securite")
public record ProprietesSecurite(@NotBlank String secretJwt, @Positive long dureeJetonSecondes,
                                @NotBlank String cookieNom, boolean cookieSecure) {
    @Override
    public String toString() {
        return "Configuration de sécurité";
    }
}
