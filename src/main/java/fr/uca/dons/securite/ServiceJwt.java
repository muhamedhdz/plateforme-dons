package fr.uca.dons.securite;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class ServiceJwt {
    private static final Base64.Encoder ENCODEUR = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODEUR = Base64.getUrlDecoder();
    private static final String ENTETE = ENCODEUR.encodeToString(
            "{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));

    private final SecretKeySpec cle;
    private final long duree;
    private final ObjectMapper json;
    private final Clock horloge;

    public ServiceJwt(ProprietesSecurite proprietes, ObjectMapper json, Clock horloge) {
        byte[] secret = proprietes.secretJwt().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalArgumentException("La clé JWT doit contenir au moins 32 octets.");
        }
        this.cle = new SecretKeySpec(secret, "HmacSHA256");
        this.duree = proprietes.dureeJetonSecondes();
        this.json = json;
        this.horloge = horloge;
    }

    public String creer(long utilisateurId) {
        Map<String, Object> donnees = Map.of("sub", Long.toString(utilisateurId),
                "exp", horloge.instant().plusSeconds(duree).getEpochSecond());
        try {
            String contenu = ENTETE + "." + ENCODEUR.encodeToString(json.writeValueAsBytes(donnees));
            return contenu + "." + ENCODEUR.encodeToString(signer(contenu));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Impossible de créer le jeton.", e);
        }
    }

    public Optional<Long> verifier(String jeton) {
        if (jeton == null) {
            return Optional.empty();
        }
        String[] parties = jeton.split("\\.", -1);
        if (parties.length != 3) {
            return Optional.empty();
        }
        try {
            byte[] signature = DECODEUR.decode(parties[2]);
            if (!MessageDigest.isEqual(signer(parties[0] + "." + parties[1]), signature)
                    || !ENCODEUR.encodeToString(signature).equals(parties[2])) {
                return Optional.empty();
            }
            JsonNode entete = json.readTree(DECODEUR.decode(parties[0]));
            JsonNode contenu = json.readTree(DECODEUR.decode(parties[1]));
            JsonNode expiration = contenu.path("exp");
            if (!"HS256".equals(entete.path("alg").textValue()) || !expiration.isIntegralNumber()
                    || !expiration.canConvertToLong() || horloge.instant().getEpochSecond() >= expiration.longValue()
                    || !contenu.path("sub").isTextual()) {
                return Optional.empty();
            }
            return Optional.of(Long.parseLong(contenu.path("sub").textValue()));
        } catch (IllegalArgumentException | IOException e) {
            return Optional.empty();
        }
    }

    private byte[] signer(String contenu) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(cle);
            return mac.doFinal(contenu.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Signature HS256 indisponible.", e);
        }
    }
}
