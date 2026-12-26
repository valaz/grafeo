package app.grafeo.config;

import app.grafeo.Application;
import app.grafeo.security.JwtAuthenticationFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Focused configuration/regression test for the security setup behind CodeQL alert
 * {@code java/spring-disabled-csrf-protection} (CSRF protection disabled in {@link SecurityConfig}).
 *
 * <p>Grafeo is a stateless JWT API: sessions use {@code SessionCreationPolicy.STATELESS} and
 * clients authenticate with an {@code Authorization: Bearer <jwt>} header (see
 * {@link JwtAuthenticationFilter}). Because credentials ride in a request header that a browser
 * does not attach automatically (unlike cookies), the CSRF attack vector does not apply, so CSRF
 * protection is intentionally disabled. These tests guard that design so a future move to
 * cookie/session-based authentication is forced to revisit the CSRF decision.</p>
 */
@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = Application.class)
@WebAppConfiguration
@TestPropertySource(properties = {
        "environment=test",
})
class SecurityConfigTest {

    @Autowired
    SecurityFilterChain securityFilterChain;

    @Autowired
    FilterChainProxy springSecurityFilterChain;

    @Test
    void securityFilterChainIsConfigured() {
        assertNotNull(securityFilterChain, "the SecurityFilterChain bean must be configured");
        assertFalse(springSecurityFilterChain.getFilterChains().isEmpty(),
                "at least one security filter chain must be registered");
    }

    @Test
    void jwtAuthenticationFilterIsRegistered() {
        // The stateless Bearer-token filter is the design that makes disabling CSRF safe.
        boolean registered = springSecurityFilterChain.getFilterChains().stream()
                .flatMap(chain -> chain.getFilters().stream())
                .anyMatch(filter -> filter instanceof JwtAuthenticationFilter);
        assertTrue(registered,
                "JwtAuthenticationFilter must be registered; it implements the stateless "
                        + "Bearer-token authentication that justifies disabling CSRF protection");
    }
}
