package app.grafeo.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.util.Base64;
import java.util.Date;

/**
 * Generates and verifies HS256-signed JWT access tokens (JJWT 0.13.x).
 *
 * <p>The signing secret is configured via {@code app.jwtSecret} as a Base64-encoded
 * secret of at least 256 bits (32 bytes). In production it is supplied through the
 * {@code jwt_secret} environment variable; generate a suitable secret with
 * {@code openssl rand -base64 32 | tr -d '\n'}. The decoded key is resolved once at
 * startup and is stable across restarts — it is never regenerated per boot.</p>
 *
 * <p>Token creation and verification go through JJWT's signed-JWT APIs:
 * {@link Jwts#builder()} with an explicit {@link SecretKey} and {@code HS256}
 * algorithm, and {@link Jwts#parser()} with {@code verifyWith(...)} so that every
 * parsed token is signature-verified before any claim is trusted.</p>
 */
@Component
public class JwtTokenProvider {

    private static final Logger logger = LoggerFactory.getLogger(JwtTokenProvider.class);

    /** Minimum signing key size for HS256: 256 bits. */
    static final int MIN_SIGNING_KEY_BYTES = 32;

    private final SecretKey signingKey;
    private final long jwtExpirationInMs;

    public JwtTokenProvider(
            @Value("${app.jwtSecret}") String jwtSecret,
            @Value("${app.jwtExpirationInMs}") long jwtExpirationInMs) {
        this.jwtExpirationInMs = jwtExpirationInMs;
        this.signingKey = resolveSigningKey(jwtSecret);
    }

    private static SecretKey resolveSigningKey(String jwtSecret) {
        if (!StringUtils.hasText(jwtSecret)) {
            throw new IllegalArgumentException(
                    "app.jwtSecret must not be empty. Provide a Base64-encoded secret of at least 256 bits "
                            + "via the jwt_secret environment variable (e.g. `openssl rand -base64 32 | tr -d '\\n'`).");
        }

        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(jwtSecret);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "app.jwtSecret must be a Base64-encoded secret (a non-Base64 value was provided). "
                            + "Generate one with `openssl rand -base64 32 | tr -d '\\n'`.");
        }

        if (keyBytes.length < MIN_SIGNING_KEY_BYTES) {
            throw new IllegalArgumentException(
                    "app.jwtSecret must decode to at least 256 bits (32 bytes) for HS256, but decoded to "
                            + keyBytes.length + " bytes. Generate one with `openssl rand -base64 32 | tr -d '\\n'`.");
        }

        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(Authentication authentication) {

        UserPrincipal userDetails = (UserPrincipal) authentication.getPrincipal();

        return generateToken(userDetails.getId());
    }

    public String generateToken(Long id) {

        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + jwtExpirationInMs);

        return Jwts.builder()
                .subject(Long.toString(id))
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public Long getUserIdFromJWT(String token) {
        Claims claims = parseSignedJwt(token).getPayload();

        return Long.parseLong(claims.getSubject());
    }

    public boolean validateToken(String authToken) {
        try {
            Jws<Claims> jwt = parseSignedJwt(authToken);

            String algorithm = jwt.getHeader().getAlgorithm();
            if (!Jwts.SIG.HS256.getId().equals(algorithm)) {
                logger.error("JWT signed with unexpected algorithm: {}", algorithm);
                return false;
            }

            return true;
        } catch (JwtException ex) {
            logger.error("Invalid JWT token: {}", ex.getMessage());
        } catch (IllegalArgumentException ex) {
            logger.error("JWT token string is null or empty.");
        }
        return false;
    }

    /**
     * Parses the token as a <em>signed</em> JWT and cryptographically verifies the
     * signature with the configured key before any claim is read. Also enforces the
     * standard {@code exp} claim check.
     */
    private Jws<Claims> parseSignedJwt(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                // CVE-2026-142242 (jjwt 0.13.0, High, CWE-409): empty the zip()
                // registry so JWT payload decompression (DEF/GZIP) is disabled. The
                // application only issues and verifies HS256-signed JWS tokens and
                // never consumes compressed payloads, so any token presenting a zip
                // header is rejected with UnsupportedJwtException before decompression,
                // eliminating unbounded memory amplification of hostile compressed
                // payloads. Requires JJWT 0.12.7+; signature verification
                // (verifyWith/sig) and key bytes are untouched.
                .zip()
                .clear()
                .and()
                .build()
                .parseSignedClaims(token);
    }
}