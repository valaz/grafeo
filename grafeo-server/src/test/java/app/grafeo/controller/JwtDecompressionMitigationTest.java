package app.grafeo.controller;

import app.grafeo.Application;
import app.grafeo.model.User;
import app.grafeo.payload.LoginRequest;
import app.grafeo.payload.ProfileRequest;
import app.grafeo.security.JwtTokenProvider;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.security.core.context.SecurityContextHolder;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

/**
 * Focused regression tests for the CVE-2026-142242 mitigation in
 * {@link JwtTokenProvider#parseSignedJwt}: the production parser empties its
 * {@code zip()} registry ({@code zip().clear()}) so JWT payload decompression
 * (DEF/GZIP) is disabled, while HS256 signature verification and claim handling
 * stay untouched.
 *
 * <p>Covers: (1) HS256-signed JWTs are still issued and parsed; (2) claims,
 * subject, and expiration are unchanged; (3) DEF/GZIP-compressed payloads are
 * rejected by the production parser <em>before</em> decompression (with a
 * default-configured reference parser as a control proving the payloads really
 * are valid compressed claims); (4) the rejection holds through the real
 * security filter chain; (5) JWE-shaped tokens are documented as unsupported —
 * the app's parser has no decryption key, so they fail at key location before
 * any decompression could occur. All payloads are small (tens of bytes); no
 * decompression-bomb payloads are generated.</p>
 */
@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = Application.class)
@WebAppConfiguration
@TestPropertySource(properties = {
        "environment=test",
})
public class JwtDecompressionMitigationTest extends AbstractControllerTest {

    static final String API_USERS_PREFIX = "/api/users";
    static final String API_AUTH_PREFIX = "/api/auth";

    private static final String TEST_USERNAME = "jwtdecomp";
    private static final String TEST_EMAIL = "jwtdecomp@grafeo.app";
    private static final String TEST_PASSWORD = "123456";

    /** zip header values registered by default in jjwt 0.13.0. */
    private static final String ZIP_DEF = "DEF";
    private static final String ZIP_GZIP = "GZIP";

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    FilterChainProxy springSecurityFilterChain;

    @Value("${app.jwtSecret}")
    String configuredSecret;

    private Long userId;

    /** Raw signing key derived from the configured Base64 secret (same bytes the provider uses). */
    private SecretKey signingKey;

    @BeforeEach
    public void setup() {
        SecurityContextHolder.clearContext();

        this.mockMvc = webAppContextSetup(webApplicationContext)
                .addFilter(springSecurityFilterChain)
                .build();

        if (!userRepository.findByEmail(TEST_EMAIL).isPresent()) {
            userService.createUser("Jwt Decomp", TEST_USERNAME, TEST_EMAIL, TEST_PASSWORD);
        }
        User user = userRepository.findByEmail(TEST_EMAIL).orElseThrow();
        userId = user.getId();

        signingKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(configuredSecret));
    }

    @AfterEach
    public void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private String login() throws Exception {
        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail(TEST_USERNAME);
        loginRequest.setPassword(TEST_PASSWORD);

        String response = mockMvc.perform(post(API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Map<?, ?> parsed = gson.fromJson(response, Map.class);
        return (String) parsed.get("accessToken");
    }

    private ProfileRequest profileRequest() {
        ProfileRequest profileRequest = new ProfileRequest();
        profileRequest.setName("Jwt Decomp");
        profileRequest.setUsername(TEST_USERNAME);
        profileRequest.setEmail(TEST_EMAIL);
        profileRequest.setPassword(TEST_PASSWORD);
        return profileRequest;
    }

    private ResultActions updateCurrentUserWith(String token) throws Exception {
        var request = post(API_USERS_PREFIX + "/me")
                .content(json(profileRequest()))
                .contentType(contentType);
        if (token != null) {
            request = request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private static String urlEncode(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String urlEncode(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static byte[] hmac256(SecretKey key, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getEncoded(), "HmacSHA256"));
        return mac.doFinal(data.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] compress(byte[] data, String zipAlgorithm) throws IOException {
        if (ZIP_GZIP.equals(zipAlgorithm)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
                gzip.write(data);
            }
            return out.toByteArray();
        }
        // Deflate (raw DEFLATE, no zlib wrapper) — matches jjwt's DEF algorithm.
        Deflater deflater = new Deflater();
        deflater.setInput(data);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[64];
        while (!deflater.finished()) {
            int n = deflater.deflate(buf);
            out.write(buf, 0, n);
        }
        deflater.end();
        return out.toByteArray();
    }

    /**
     * Builds a small three-segment JWS token whose header declares a {@code zip}
     * compression algorithm and whose payload is the compressed form of a valid
     * claims JSON, signed with the application's own HS256 key (so the signature
     * is valid and rejection can only come from the zip/decompression stage).
     */
    private String compressedJwsToken(String zipAlgorithm, long nowSeconds) throws Exception {
        String claimsJson = "{\"sub\":\"" + userId + "\",\"iat\":" + nowSeconds
                + ",\"exp\":" + (nowSeconds + 3600) + "}";
        String headerJson = "{\"alg\":\"HS256\",\"zip\":\"" + zipAlgorithm
                + "\",\"typ\":\"JWT\"}";
        String header = urlEncode(headerJson);
        String payload = urlEncode(compress(claimsJson.getBytes(StandardCharsets.UTF_8), zipAlgorithm));
        String signingInput = header + "." + payload;
        byte[] signature = hmac256(signingKey, signingInput);
        return header + "." + payload + "." + urlEncode(signature);
    }

    /** Mirrors the production parser configuration (zip registry cleared). */
    private JwtParser productionEquivalentParser() {
        return Jwts.parser()
                .verifyWith(signingKey)
                .zip()
                .clear()
                .and()
                .build();
    }

    /** Reference parser with jjwt defaults (zip registry populated: DEF + GZIP). */
    private JwtParser defaultConfiguredParser() {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build();
    }

    @Test
    public void hs256SignedTokenIsStillIssuedAndParsed() throws Exception {
        String token = login();

        assertTrue(tokenProvider.validateToken(token), "an issued HS256 token must still validate");
        assertEquals(userId, tokenProvider.getUserIdFromJWT(token), "the token subject must be the current user id");

        String headerJson = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);
        assertTrue(headerJson.contains("\"alg\":\"HS256\""), "the token must still use the HS256 signing algorithm");
        assertFalse(headerJson.contains("\"zip\""), "issued tokens must not carry a zip header");

        // A valid token must authenticate the protected endpoint.
        updateCurrentUserWith(token).andExpect(status().isCreated());
    }

    @Test
    public void claimsSubjectAndExpirationAreUnchanged() throws Exception {
        String token = tokenProvider.generateToken(userId);

        Claims claims = defaultConfiguredParser().parseSignedClaims(token).getPayload();
        assertEquals(userId.toString(), claims.getSubject(), "the subject claim must be the user id");
        assertNotNull(claims.getIssuedAt(), "the issued-at claim must be present");
        assertNotNull(claims.getExpiration(), "the expiration claim must be present");
        assertTrue(claims.getExpiration().after(claims.getIssuedAt()),
                "the expiration must be after the issued-at time");

        // The production parser must agree on the same claims.
        assertEquals(userId, tokenProvider.getUserIdFromJWT(token), "the production parser must read the subject claim");
        assertTrue(tokenProvider.validateToken(token), "the production parser must accept the token");
    }

    @Test
    public void compressedJwsPayloadsAreNotDecompressedByProductionParser() throws Exception {
        long nowSeconds = System.currentTimeMillis() / 1000L;

        for (String zipAlgorithm : new String[]{ZIP_DEF, ZIP_GZIP}) {
            String token = compressedJwsToken(zipAlgorithm, nowSeconds);

            // Production parser (zip cleared): rejected before decompression.
            assertFalse(tokenProvider.validateToken(token),
                    "a " + zipAlgorithm + "-compressed payload must not validate under the production parser");

            UnsupportedJwtException ex = assertThrows(UnsupportedJwtException.class,
                    () -> productionEquivalentParser().parseSignedClaims(token),
                    "the production-equivalent parser must reject the " + zipAlgorithm + " token");
            assertTrue(ex.getMessage().contains("decompression is disabled"),
                    "the rejection must come from the disabled zip registry, but was: " + ex.getMessage());

            // Control: the default-configured parser still decompresses the very same
            // token — proving the payload really is a valid compressed claims JSON and
            // that the production rejection is caused solely by the cleared zip registry.
            Claims claims = defaultConfiguredParser().parseSignedClaims(token).getPayload();
            assertEquals(userId.toString(), claims.getSubject(),
                    "the control parser must decompress the " + zipAlgorithm + " payload to valid claims");
        }
    }

    @Test
    public void compressedPayloadIsRejectedThroughSecurityFilterChain() throws Exception {
        long nowSeconds = System.currentTimeMillis() / 1000L;
        String compressedToken = compressedJwsToken(ZIP_DEF, nowSeconds);

        updateCurrentUserWith(compressedToken).andExpect(status().isUnauthorized());
    }

    @Test
    public void jweShapedTokenIsRejectedBeforeDecompression() throws Exception {
        // The app issues and parses signed JWS tokens only — no JWE decryption key is
        // configured. A 5-segment JWE-shaped token must therefore fail at JWE key
        // location, i.e. before any decompression could occur. Documents the actual
        // supported parser behaviour for JWE input.
        String header = urlEncode("{\"alg\":\"RSA-OAEP\",\"enc\":\"A256GCM\",\"zip\":\""
                + ZIP_DEF + "\",\"typ\":\"JWT\"}");
        String encryptedKey = urlEncode(new byte[32]);
        String iv = urlEncode(new byte[16]);
        String cipherText = urlEncode(new byte[16]);
        String tag = urlEncode(new byte[16]);
        String jweToken = header + "." + encryptedKey + "." + iv + "." + cipherText + "." + tag;

        assertFalse(tokenProvider.validateToken(jweToken), "a JWE-shaped token must not validate (no decryption key)");

        UnsupportedJwtException ex = assertThrows(UnsupportedJwtException.class,
                () -> productionEquivalentParser().parseSignedClaims(jweToken),
                "the production-equivalent parser must reject the JWE-shaped token");
        assertNotNull(ex.getMessage(), "the rejection must carry an explanatory message");
    }
}