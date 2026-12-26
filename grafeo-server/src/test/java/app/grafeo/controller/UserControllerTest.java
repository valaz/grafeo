package app.grafeo.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MvcResult;
import app.grafeo.Application;
import app.grafeo.model.Indicator;
import app.grafeo.model.User;
import app.grafeo.payload.IndicatorResponse;
import app.grafeo.payload.LoginRequest;
import app.grafeo.payload.PagedResponse;
import app.grafeo.payload.ProfileRequest;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = Application.class)
@WebAppConfiguration
@TestPropertySource(properties = {
        "environment=test",
})
public class UserControllerTest extends AbstractControllerTest {

    private static final String API_USERS_PREFIX = "/api/users";

    @Test
    public void updateCurrentUser() throws Exception {
        userService.createUser("James Bond", "agent007",
                "agent@007.com", "123456");
        assertTrue(!userRepository.findAll().isEmpty());
        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail("agent007");
        loginRequest.setPassword("123456");

        String response = mockMvc.perform(post(AuthControllerTest.API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andReturn().getResponse().getContentAsString();
        System.out.println(response);

        mockMvc.perform(get(API_USERS_PREFIX + "/me"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType));


        ProfileRequest profileRequest = new ProfileRequest();
        profileRequest.setName("James");
        profileRequest.setUsername("agent007");
        profileRequest.setEmail("agent@007.ln");
        profileRequest.setPassword("");

        mockMvc.perform(post(API_USERS_PREFIX + "/me")
                .content(json(profileRequest))
                .contentType(contentType))
                .andExpect(status().isCreated());
        Optional<User> agent007 = userRepository.findByUsername("agent007");

        assertTrue(agent007.isPresent());
        assertEquals("agent@007.ln", agent007.get().getEmail());
    }

    @Test
    public void updateCurrentUserLocationHeaderTest() throws Exception {
        // Regression test for CodeQL alert #8 (XSS in Location URI
        // construction): the 201 response must expose the updated user's
        // Location URL built from the current request context path, with the
        // username kept unmodified for ordinary usernames.
        userService.createUser("Location Test", "loc_normal",
                "loc_normal@grafeo.me", "123456");

        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail("loc_normal");
        loginRequest.setPassword("123456");
        mockMvc.perform(post(AuthControllerTest.API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andExpect(status().isOk());

        ProfileRequest profileRequest = new ProfileRequest();
        profileRequest.setName("Location Test");
        profileRequest.setUsername("loc_normal");
        profileRequest.setEmail("loc_normal@grafeo.me");
        profileRequest.setPassword("");

        mockMvc.perform(post(API_USERS_PREFIX + "/me")
                .content(json(profileRequest))
                .contentType(contentType))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/users/loc_normal"));
    }

    @Test
    public void updateCurrentUserLocationEncodesUnsafeUsernameCharacters() throws Exception {
        // The username comes from the request body, so characters that are
        // invalid or structurally significant in a URI ("/", "#", "?", "%",
        // whitespace) must be percent-encoded in the Location header instead
        // of being injected into the URL.
        userService.createUser("Special Char Test", "loc_special",
                "loc_special@grafeo.me", "123456");

        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail("loc_special");
        loginRequest.setPassword("123456");
        mockMvc.perform(post(AuthControllerTest.API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andExpect(status().isOk());

        ProfileRequest profileRequest = new ProfileRequest();
        profileRequest.setName("Special Char Test");
        // A username distinct from the one used in
        // AuthControllerTest.signupLocationEncodesUnsafeUsernameCharacters:
        // the test suite shares one in-memory database, so reusing the exact
        // same username would violate the users.username unique constraint
        // depending on test execution order.
        profileRequest.setUsername("x/y#z?w%v u");
        profileRequest.setEmail("loc_special@grafeo.me");
        profileRequest.setPassword("");

        mockMvc.perform(post(API_USERS_PREFIX + "/me")
                .content(json(profileRequest))
                .contentType(contentType))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/users/x%2Fy%23z%3Fw%25v%20u"));
    }

    @Test
    public void getCurrentUser() throws Exception {
        userService.createUser("Current User", "currentuser", "currentuser@grafeo.app", "123456");

        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail("currentuser");
        loginRequest.setPassword("123456");

        mockMvc.perform(post(AuthControllerTest.API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andExpect(status().isOk());

        mockMvc.perform(get(API_USERS_PREFIX + "/me")
                .contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("name").value("Current User"))
                .andExpect(jsonPath("username").value("currentuser"))
                .andExpect(jsonPath("email").value("currentuser@grafeo.app"))
                .andExpect(jsonPath("isSocialLogin").value("false"));

    }

    @Test
    public void getUserProfile() throws Exception {
        userService.createUser("User Profile", "userprofile", "userprofile@test.com", "123456");

        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail("userprofile");
        loginRequest.setPassword("123456");

        mockMvc.perform(post(AuthControllerTest.API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andExpect(status().isOk());

        mockMvc.perform(get(API_USERS_PREFIX + "/profile")
                .contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("name").value("User Profile"))
                .andExpect(jsonPath("username").value("userprofile"))
                .andExpect(jsonPath("email").value("userprofile@test.com"))
                .andExpect(jsonPath("indicatorCount").value("0"))
                .andExpect(jsonPath("recordCount").value("0"));

    }

    @Test
    public void checkUsernameAvailability() throws Exception {
        userService.createUser("Username check", "usernameAvailability", "usernameAvailability@test.com", "123456");

        mockMvc.perform(get(API_USERS_PREFIX + "/checkUsernameAvailability")
                .param("username", "usernameAvailability")
                .contentType(contentType))
                .andExpect(content().contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("available").value("false"));

        mockMvc.perform(get(API_USERS_PREFIX + "/checkUsernameAvailability")
                .param("username", " usernameAvailability  ")
                .contentType(contentType))
                .andExpect(content().contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("available").value("false"));

        mockMvc.perform(get(API_USERS_PREFIX + "/checkUsernameAvailability")
                .param("username", "USERNameAVAILABILITY")
                .contentType(contentType))
                .andExpect(content().contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("available").value("false"));
    }

    @Test
    public void checkEmailAvailability() throws Exception {
        userService.createUser("Email check", "emailAvailability", "emailAvailability@test.com", "123456");

        mockMvc.perform(get(API_USERS_PREFIX + "/checkEmailAvailability")
                .param("email", "emailAvailability@test.com")
                .contentType(contentType))
                .andExpect(content().contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("available").value("false"));

        mockMvc.perform(get(API_USERS_PREFIX + "/checkEmailAvailability")
                .param("email", " emailAvailability@test.com ")
                .contentType(contentType))
                .andExpect(content().contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("available").value("false"));

        mockMvc.perform(get(API_USERS_PREFIX + "/checkEmailAvailability")
                .param("email", "EMAILAvailability@test.com")
                .contentType(contentType))
                .andExpect(content().contentType(contentType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("available").value("false"));
    }

    @Test
    public void getIndicatorsCreatedBy() throws Exception {
        User user = userService.createUser("User Profile", "user_c_3@grafeo.app", "user_c_3@grafeo.app", "123456");

        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setUsernameOrEmail("user_c_3@grafeo.app");
        loginRequest.setPassword("123456");

        mockMvc.perform(post(AuthControllerTest.API_AUTH_PREFIX + "/signin")
                .content(json(loginRequest))
                .contentType(contentType))
                .andExpect(status().isOk());

        IndicatorResponse createIndicatorResponse = submitNewIndicator("Test Name", "TT", user);
        Optional<Indicator> initialIndicator = indicatorRepository.findById(createIndicatorResponse.getId());
        assertTrue(initialIndicator.isPresent());
        long indicatorId = initialIndicator.get().getId();

        MvcResult mvcResult = mockMvc.perform(get(API_USERS_PREFIX + "/" + user.getId() + "/indicators")
                .contentType(contentType))
                .andExpect(status().isOk())
                .andReturn();

        String jsonResponse = mvcResult.getResponse().getContentAsString();
        PagedResponse pagedResponse = gson.fromJson(jsonResponse, PagedResponse.class);

        assertNotNull(pagedResponse);
        List content = pagedResponse.getContent();

        assertEquals(1, content.size());
        Map<String, Object> indicatorResponse = (Map<String, Object>) content.get(0);

        assertEquals(indicatorId, ((Double) indicatorResponse.get("id")).longValue(), 0);
        assertEquals(initialIndicator.get().getName(), indicatorResponse.get("name"));
        assertEquals(initialIndicator.get().getUnit(), indicatorResponse.get("unit"));

    }
}