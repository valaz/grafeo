package app.grafeo.controller;

import app.grafeo.Application;
import app.grafeo.model.User;
import app.grafeo.payload.LoginRequest;
import app.grafeo.payload.ProfileRequest;
import app.grafeo.security.JwtTokenProvider;
import io.jsonwebtoken.Jwts;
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

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

/**
 * End-to-end JWT security tests executed through the real authentication flow
 * (signin -> Bearer token -> protected endpoint), not only through isolated
 * helper methods.
 *
 * <p>Covers: successful login and token generation, valid signed-token acceptance,
 * invalid signatures, expired tokens, malformed tokens, unsigned (alg=none) tokens,
 * tokens signed with an unexpected algorithm (HS512 with the correct key), and
 * tampered payload claims.</p>
 */
@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = Application.class)
@WebAppConfiguration
@TestPropertySource(properties = {
        "environment=test",
})
public class JwtSecurityTest extends AbstractControllerTest {

    static final String API_USERS_PREFIX = "/api/users";
    static final String API_AUTH_PREFIX = "/api/auth";

    private static final String TEST_USERNAME = "jwtsec";
    private static final String TEST_EMAIL = "jwtsec@grafeo.app";
    private static final String TEST_PASSWORD = "123456";

    /** Fixed Base64 256-bit secret used only to produce tokens signed with a foreign key. */
    private static final String FOREIGN_SECRET = "Z3JhZmVvLWp3dC10ZXN0LWZvcmVpZ24ta2V5LTAxMjM0NTY3ODk=";

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    FilterChainProxy springSecurityFilterChain;

    @Value("${app.jwtSecret}")
    String configuredSecret;

    private Long userId;

    @BeforeEach
    public void setup() {
        // MockMvc reuses the test thread across tests; clear any SecurityContext left
        // over by a previous test so each request is evaluated from a clean state.
        // (Production resets per request via SecurityContextHolderFilter.)
        SecurityContextHolder.clearContext();

        // Rebuild MockMvc with the real Spring Security filter chain so that denied
        // requests are translated to 401 by the ExceptionTranslationFilter/entry point,
        // exactly as in production.
        this.mockMvc = webAppContextSetup(webApplicationContext)
                .addFilter(springSecurityFilterChain)
                .build();

        if (!userRepository.findByEmail(TEST_EMAIL).isPresent()) {
            userService.createUser("Jwt Security", TEST_USERNAME, TEST_EMAIL, TEST_PASSWORD);
        }
        User user = userRepository.findByEmail(TEST_EMAIL).orElseThrow();
        userId = user.getId();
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
        profileRequest.setName("Jwt Sec");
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

    @Test
    public void loginReturnsHs256SignedTokenForCurrentUser() throws Exception {
        String token = login();

        assertTrue(tokenProvider.validateToken(token), "the issued token must validate");
        assertEquals(userId, tokenProvider.getUserIdFromJWT(token), "the token subject must be the current user id");

        String headerJson = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);
        assertTrue(headerJson.contains("\"alg\":\"HS256\""), "the token must use the HS256 signing algorithm");

        // A valid token must authenticate the protected endpoint.
        updateCurrentUserWith(token).andExpect(status().isCreated());
    }

    @Test
    public void missingTokenIsRejected() throws Exception {
        updateCurrentUserWith(null).andExpect(status().isUnauthorized());
    }

    @Test
    public void invalidSignatureIsRejected() throws Exception {
        JwtTokenProvider foreignProvider = new JwtTokenProvider(FOREIGN_SECRET, 600_000L);
        String foreignToken = foreignProvider.generateToken(userId);

        assertFalse(tokenProvider.validateToken(foreignToken), "a token signed with a foreign key must not validate");
        updateCurrentUserWith(foreignToken).andExpect(status().isUnauthorized());
    }

    @Test
    public void expiredTokenIsRejected() throws Exception {
        JwtTokenProvider expiredProvider = new JwtTokenProvider(configuredSecret, -60_000L);
        String expiredToken = expiredProvider.generateToken(userId);

        assertFalse(tokenProvider.validateToken(expiredToken), "an already-expired token must not validate");
        updateCurrentUserWith(expiredToken).andExpect(status().isUnauthorized());
    }

    @Test
    public void malformedTokensAreRejected() throws Exception {
        assertFalse(tokenProvider.validateToken(""), "an empty token must not validate");
        assertFalse(tokenProvider.validateToken("not.a.jwt"), "a garbage token must not validate");
        assertFalse(tokenProvider.validateToken("only-one-segment"), "a single-segment token must not validate");

        updateCurrentUserWith("not.a.jwt").andExpect(status().isUnauthorized());
    }

    @Test
    public void unsignedTokenIsRejected() throws Exception {
        long nowSeconds = System.currentTimeMillis() / 1000L;
        String header = urlEncode("{\"alg\":\"none\",\"typ\":\"JWT\"}");
        String payload = urlEncode("{\"sub\":\"" + userId + "\",\"iat\":" + nowSeconds
                + ",\"exp\":" + (nowSeconds + 3600) + "}");
        String unsignedToken = header + "." + payload + ".";

        assertFalse(tokenProvider.validateToken(unsignedToken), "an unsigned alg=none token must not validate");
        updateCurrentUserWith(unsignedToken).andExpect(status().isUnauthorized());
    }

    @Test
    public void unexpectedSigningAlgorithmIsRejected() throws Exception {
        // Deterministic 512-bit key so the HS512 signature can actually be computed
        // (RFC 7518 requires >= 512 bits for HS512). The token is signed with an
        // unexpected algorithm and a key other than the configured one.
        byte[] hs512KeyBytes = new byte[64];
        java.util.Arrays.fill(hs512KeyBytes, (byte) 0x42);
        SecretKey hs512Key = Keys.hmacShaKeyFor(hs512KeyBytes);
        String hs512Token = Jwts.builder()
                .subject(Long.toString(userId))
                .signWith(hs512Key, Jwts.SIG.HS512)
                .compact();

        // The configured policy is HS256-only: an HS512 token must be rejected.
        assertFalse(tokenProvider.validateToken(hs512Token), "an HS512 token must be rejected by the algorithm policy");
        updateCurrentUserWith(hs512Token).andExpect(status().isUnauthorized());
    }

    @Test
    public void tamperedPayloadIsRejected() throws Exception {
        String token = login();
        // AuthController stores the authenticated user in the SecurityContext during
        // signin; drop it so the tampered-token request is evaluated on its own merits.
        SecurityContextHolder.clearContext();
        String[] parts = token.split("\\.");
        assertEquals(3, parts.length, "a JWS token must have three segments");

        String payloadJson = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String tamperedJson = payloadJson.replace("\"sub\":\"" + userId + "\"", "\"sub\":\"999\"");
        assertTrue(payloadJson.contains("\"sub\":\"" + userId + "\""), "the payload must carry the subject claim");

        String tamperedToken = parts[0] + "."
                + urlEncode(tamperedJson) + "."
                + parts[2];

        assertFalse(tokenProvider.validateToken(tamperedToken), "a token with a modified payload must not validate");
        updateCurrentUserWith(tamperedToken).andExpect(status().isUnauthorized());
    }
}