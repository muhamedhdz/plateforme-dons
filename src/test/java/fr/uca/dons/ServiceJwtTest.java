package fr.uca.dons;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.uca.dons.securite.ProprietesSecurite;
import fr.uca.dons.securite.ServiceJwt;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ServiceJwtTest {
    private static final Instant DEBUT = Instant.parse("2026-01-01T00:00:00Z");
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private ServiceJwt service(String secret, Instant instant) {
        return new ServiceJwt(new ProprietesSecurite(secret, 60, "DONS_TOKEN", false),
                new ObjectMapper(), Clock.fixed(instant, ZoneOffset.UTC));
    }

    @Test
    void jetonHs256ValideAvantSonExpiration() throws Exception {
        String jeton = service(SECRET, DEBUT).creer(17);
        String[] parties = jeton.split("\\.");
        assertThat(parties).hasSize(3);
        assertThat(jeton).doesNotContain("=");
        var json = new ObjectMapper();
        assertThat(json.readTree(Base64.getUrlDecoder().decode(parties[0])).get("alg").asText()).isEqualTo("HS256");
        assertThat(json.readTree(Base64.getUrlDecoder().decode(parties[1])).get("exp").asLong())
                .isEqualTo(DEBUT.plusSeconds(60).getEpochSecond());
        assertThat(service(SECRET, DEBUT.plusSeconds(59)).verifier(jeton)).contains(17L);
    }

    @Test
    void expirationDesLaSecondeIndiquee() {
        String jeton = service(SECRET, DEBUT).creer(17);
        assertThat(service(SECRET, DEBUT.plusSeconds(60)).verifier(jeton)).isEmpty();
    }

    @Test
    void modificationDeChargeOuDeSignatureRefusee() {
        ServiceJwt jwt = service(SECRET, DEBUT);
        String[] parties = jwt.creer(17).split("\\.");
        String autreCharge = jwt.creer(18).split("\\.")[1];
        assertThat(jwt.verifier(String.join(".", parties[0], autreCharge, parties[2]))).isEmpty();
        String signature = (parties[2].startsWith("A") ? "B" : "A") + parties[2].substring(1);
        assertThat(jwt.verifier(String.join(".", parties[0], parties[1], signature))).isEmpty();
    }

    @Test
    void secretDifferentEtJetonsMalformesRefuses() {
        ServiceJwt jwt = service(SECRET, DEBUT);
        assertThat(jwt.verifier(service(SECRET + "bis", DEBUT).creer(17))).isEmpty();
        assertThat(jwt.verifier(null)).isEmpty();
        assertThat(jwt.verifier("abc.!.?")).isEmpty();
        assertThat(jwt.verifier("incomplet")).isEmpty();
    }
}
