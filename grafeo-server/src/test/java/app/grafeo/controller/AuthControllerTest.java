package app.grafeo.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import app.grafeo.Application;
import app.grafeo.model.User;
import app.grafeo.payload.DemoLoginRequest;
import app.grafeo.payload.LoginRequest;
import app.grafeo.payload.SignUpRequest;
import app.grafeo.service.DemoService;
import app.grafeo.service.RecaptchaService;

import java.util.Optional;


import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = Application.class)
@WebAppConfiguration
@TestPropertySource(properties = {
        "environment=test",
})
public class AuthControllerTest extends AbstractControllerTest {

    static final String API_AUTH_PREFIX = "/api/auth";

    @Autowired
    ApplicationContext context;

    @MockitoBean
    RecaptchaService recaptchaService;

    @MockitoBean
    DemoService demoService;

    @Test
    public void loginTest() throws Exception {
        userService.createUser("Auth Test", "auth",
                "auth@grafeo.me", "123456");
        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail("auth");
        loginRequest.setPassword("123456");

        mockMvc.perform(post(API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andExpect(status().isOk());
    }

    @Test
    public void signupTest() throws Exception {
        SignUpRequest signUpRequest = new SignUpRequest();
        signUpRequest.setName("Signup Test");
        signUpRequest.setUsername("signup");
        signUpRequest.setEmail("signup@grafeo.me");
        signUpRequest.setPassword("123456");

        mockMvc.perform(post(API_AUTH_PREFIX + "/signup")
                .content(json(signUpRequest))
                .contentType(contentType))
                .andExpect(status().isCreated());

        Optional<User> signupUser = userRepository.findByUsername("signup");
        assertTrue(signupUser.isPresent());
        assertEquals("Signup Test", signupUser.get().getName());
        assertEquals("signup@grafeo.me", signupUser.get().getEmail());
        assertTrue(passwordEncoder.matches("123456", signupUser.get().getPassword()));
    }

    @Test
    public void signupLocationHeaderTest() throws Exception {
        // Regression test for CodeQL alert #7 (XSS in Location URI construction):
        // the 201 response must expose the new user's Location URL built from
        // the current request context path, with the username kept unmodified
        // for ordinary usernames.
        SignUpRequest signUpRequest = new SignUpRequest();
        signUpRequest.setName("Location Test");
        signUpRequest.setUsername("signup_location");
        signUpRequest.setEmail("signup_location@grafeo.me");
        signUpRequest.setPassword("123456");

        mockMvc.perform(post(API_AUTH_PREFIX + "/signup")
                .content(json(signUpRequest))
                .contentType(contentType))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/users/signup_location"));

        Optional<User> signupUser = userRepository.findByUsername("signup_location");
        assertTrue(signupUser.isPresent());
    }

    @Test
    public void signupLocationEncodesUnsafeUsernameCharacters() throws Exception {
        // The username comes from the request body, so characters that are
        // invalid or structurally significant in a URI ("/", "#", "?", "%",
        // whitespace) must be percent-encoded in the Location header instead
        // of being injected into the URL.
        SignUpRequest signUpRequest = new SignUpRequest();
        signUpRequest.setName("Special Char Test");
        signUpRequest.setUsername("a/b#c?d%e f");
        signUpRequest.setEmail("special_char@grafeo.me");
        signUpRequest.setPassword("123456");

        mockMvc.perform(post(API_AUTH_PREFIX + "/signup")
                .content(json(signUpRequest))
                .contentType(contentType))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/users/a%2Fb%23c%3Fd%25e%20f"));

        Optional<User> signupUser = userRepository.findByUsername("a/b#c?d%e f");
        assertTrue(signupUser.isPresent());
    }

    @Test
    public void facebookLoginEndpointRemovedTest() throws Exception {
        // The Facebook login endpoint has been removed: the path must no
        // longer be mapped, so a request to it has to fail with 404 instead
        // of processing Facebook credentials.
        mockMvc.perform(post(API_AUTH_PREFIX + "/fb/login")
                .contentType(contentType))
                .andExpect(status().isNotFound());
    }

    @Test
    public void facebookOnlyUserSigninStillBlockedTest() throws Exception {
        // Historical Facebook-only accounts store a password derived from
        // their publicly known Facebook user id. Password sign-in for such
        // accounts must remain blocked (405) until a password reset or
        // migration flow is provided, so this guard must not regress.
        User facebookUser = userService.createUser("Facebook Login", "fb_signin@grafeo.app",
                "fb_signin@grafeo.app", "123456");
        facebookUser.setFacebookUserId("123456");
        userRepository.save(facebookUser);

        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail("fb_signin@grafeo.app");
        loginRequest.setPassword("123456");

        mockMvc.perform(post(API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    public void demoSigninCreatesDemoUserForValidRecaptchaToken() throws Exception {
        User demoUser = new User("Demo User", "demo_valid@grafeo.app", "demo_valid@grafeo.app", "123456");
        demoUser.setId(123L);
        when(recaptchaService.verify("valid-token"))
                .thenReturn(RecaptchaService.VerificationResult.SUCCESS);
        when(demoService.generateDemoUser()).thenReturn(demoUser);

        DemoLoginRequest request = new DemoLoginRequest();
        request.setRecaptchaToken("valid-token");

        mockMvc.perform(post(API_AUTH_PREFIX + "/demo/signin")
                .content(json(request))
                .contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"));

        verify(recaptchaService).verify("valid-token");
        verify(demoService).generateDemoUser();
    }

    @Test
    public void demoSigninRejectsInvalidRecaptchaToken() throws Exception {
        when(recaptchaService.verify("invalid-token"))
                .thenReturn(RecaptchaService.VerificationResult.INVALID_TOKEN);

        DemoLoginRequest request = new DemoLoginRequest();
        request.setRecaptchaToken("invalid-token");

        mockMvc.perform(post(API_AUTH_PREFIX + "/demo/signin")
                .content(json(request))
                .contentType(contentType))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("reCAPTCHA verification failed"));

        verify(demoService, never()).generateDemoUser();
    }

    @Test
    public void demoSigninRejectsMissingRecaptchaToken() throws Exception {
        mockMvc.perform(post(API_AUTH_PREFIX + "/demo/signin"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("reCAPTCHA verification failed"));

        verifyNoInteractions(recaptchaService);
        verify(demoService, never()).generateDemoUser();
    }

    @Test
    public void demoSigninRejectsBlankRecaptchaToken() throws Exception {
        DemoLoginRequest request = new DemoLoginRequest();
        request.setRecaptchaToken("   ");

        mockMvc.perform(post(API_AUTH_PREFIX + "/demo/signin")
                .content(json(request))
                .contentType(contentType))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verify(recaptchaService, never()).verify(any());
        verify(demoService, never()).generateDemoUser();
    }

    @Test
    public void demoSigninReportsRecaptchaProviderFailure() throws Exception {
        when(recaptchaService.verify("provider-error-token"))
                .thenReturn(RecaptchaService.VerificationResult.PROVIDER_ERROR);

        DemoLoginRequest request = new DemoLoginRequest();
        request.setRecaptchaToken("provider-error-token");

        mockMvc.perform(post(API_AUTH_PREFIX + "/demo/signin")
                .content(json(request))
                .contentType(contentType))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("reCAPTCHA verification is temporarily unavailable"));

        verify(demoService, never()).generateDemoUser();
    }

    @Test
    public void errorSignupTest() throws Exception {
        userService.createUser("Signup Test", "signup_err_username",
                "signup_err_username@grafeo.me", "123456");

        SignUpRequest signUpRequest = new SignUpRequest();
        signUpRequest.setName("Signup Test");
        signUpRequest.setUsername("signup_err_username");
        signUpRequest.setEmail("signup_err_username@grafeo.me");
        signUpRequest.setPassword("123456");

        mockMvc.perform(post(API_AUTH_PREFIX + "/signup")
                .content(json(signUpRequest))
                .contentType(contentType))
                .andExpect(status().isBadRequest());
    }
}