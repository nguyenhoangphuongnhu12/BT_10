package vn.iotstar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import vn.iotstar.repository.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
class AuthFlowIntegrationTest {

    static final String NAME = "Nguyễn Hoàng Phương Như";
    static final String EMAIL = "nguyenhoangphuongnhu12@gmail.com";
    static final String PASSWORD = "123456";
    static final byte[] KEY = new byte[32];

    @DynamicPropertySource
    static void jwtSecret(DynamicPropertyRegistry registry) {
        new SecureRandom().nextBytes(KEY);
        registry.add("security.jwt.secret-key", () -> Base64.getEncoder().encodeToString(KEY));
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired UserRepository userRepository;

    @BeforeEach
    void clean() {
        userRepository.deleteAll();
    }

    private String signupJson(String email) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\",\"fullName\":\"" + NAME + "\"}";
    }

    private void signup() throws Exception {
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signupJson(EMAIL)))
                .andExpect(status().isOk());
    }

    private String login() throws Exception {
        String body = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(3600000))
                .andReturn().getResponse().getContentAsString();
        JsonNode node = om.readTree(body);
        return node.get("token").asText();
    }

    @Test
    void signup_returnsUserWithDefaultImageAndNoPassword() throws Exception {
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signupJson(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value(NAME))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.images").value("/images/avatar.svg"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void signup_duplicateEmail_returns409() throws Exception {
        signup();
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signupJson(EMAIL)))
                .andExpect(status().isConflict());
    }

    @Test
    void signup_invalidBody_returns400() throws Exception {
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"1\",\"fullName\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void login_wrongPassword_returns401() throws Exception {
        signup();
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"password\":\"wrong-pass\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.description").value("The username or password is incorrect"));
    }

    @Test
    void token_expiresAfterConfiguredHour() throws Exception {
        signup();
        String token = login();
        var claims = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(KEY)).build()
                .parseSignedClaims(token).getPayload();
        long ttl = claims.getExpiration().getTime() - claims.getIssuedAt().getTime();
        assertThat(ttl).isEqualTo(3600000L);
        assertThat(claims.getSubject()).isEqualTo(EMAIL);
    }

    @Test
    void me_withoutToken_returns403() throws Exception {
        mvc.perform(get("/users/me")).andExpect(status().isForbidden());
        mvc.perform(get("/users")).andExpect(status().isForbidden());
    }

    @Test
    void me_andAllUsers_withToken_return200() throws Exception {
        signup();
        String token = login();
        mvc.perform(get("/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value(NAME))
                .andExpect(jsonPath("$.password").doesNotExist());
        mvc.perform(get("/users").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").value(EMAIL));
        mvc.perform(get("/users/").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void malformedToken_returns401() throws Exception {
        mvc.perform(get("/users/me").header("Authorization", "Bearer dfdfdfdfd"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongSignature_returns401() throws Exception {
        signup();
        byte[] other = new byte[32];
        new SecureRandom().nextBytes(other);
        String forged = Jwts.builder().subject(EMAIL)
                .issuedAt(new Date()).expiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(Keys.hmacShaKeyFor(other), Jwts.SIG.HS256).compact();
        mvc.perform(get("/users/me").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.description").value("The JWT signature is invalid"));
    }

    @Test
    void expiredToken_returns401() throws Exception {
        signup();
        SecretKey key = Keys.hmacShaKeyFor(KEY);
        String expired = Jwts.builder().subject(EMAIL)
                .issuedAt(new Date(System.currentTimeMillis() - 7200000))
                .expiration(new Date(System.currentTimeMillis() - 3600000))
                .signWith(key, Jwts.SIG.HS256).compact();
        mvc.perform(get("/users/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.description").value("The JWT token has expired"));
    }

    @Test
    void viewsAndStaticImage_arePublic() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk());
        mvc.perform(get("/user/profile")).andExpect(status().isOk());
        mvc.perform(get("/images/avatar.svg")).andExpect(status().isOk());
    }
}
