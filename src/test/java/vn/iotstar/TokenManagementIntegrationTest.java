package vn.iotstar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.Cookie;
import vn.iotstar.entity.RefreshToken;
import vn.iotstar.entity.RevokedAccessToken;
import vn.iotstar.entity.User;
import vn.iotstar.exceptions.InvalidRefreshTokenException;
import vn.iotstar.repository.RefreshTokenRepository;
import vn.iotstar.repository.RevokedAccessTokenRepository;
import vn.iotstar.repository.UserRepository;
import vn.iotstar.services.TokenCleanupJob;
import vn.iotstar.services.TokenService;

/** Giai doan 3: refresh, logout, logout-all, blacklist, reuse, race condition, cleanup. */
@SpringBootTest
@AutoConfigureMockMvc
class TokenManagementIntegrationTest {
    private static final String EMAIL = "nguyenhoangphuongnhu12@gmail.com";
    private static final String OTHER_EMAIL = "other@example.com";
    private static final String PASSWORD = "123456";
    private static final String COOKIE = "refresh_token";

    @DynamicPropertySource
    static void jwtSecret(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        registry.add("security.jwt.secret-key", () -> Base64.getEncoder().encodeToString(key));
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired UserRepository userRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired RevokedAccessTokenRepository revokedAccessTokenRepository;
    @Autowired TokenService tokenService;
    @Autowired TokenCleanupJob cleanupJob;

    /** Trang thai token cua mot thiet bi. */
    private record Session(String access, String refresh) {
    }

    @BeforeEach
    void setUp() throws Exception {
        refreshTokenRepository.deleteAll();
        revokedAccessTokenRepository.deleteAll();
        userRepository.deleteAll();
        signup(EMAIL);
    }

    private void signup(String email) throws Exception {
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD
                        + "\",\"fullName\":\"Nguyễn Hoàng Phương Như\"}"))
                .andExpect(status().isOk());
    }

    private Session session(ResultActions result) throws Exception {
        var response = result.andExpect(status().isOk()).andReturn().getResponse();
        return new Session(om.readTree(response.getContentAsString()).get("token").asText(),
                response.getCookie(COOKIE).getValue());
    }

    private Session login(String email) throws Exception {
        return session(mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}")));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(post("/auth/refresh").cookie(new Cookie(COOKIE, refreshToken)));
    }

    private static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private void expectMe(String accessToken, int expectedStatus) throws Exception {
        mvc.perform(bearer(get("/users/me"), accessToken)).andExpect(status().is(expectedStatus));
    }

    // ===================== Dang nhap =====================

    @Test
    void login_setsHardenedCookie_andDoesNotLeakRefreshTokenInBody() throws Exception {
        var response = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse();

        assertThat(response.getHeader(HttpHeaders.SET_COOKIE))
                .contains("HttpOnly", "SameSite=Strict", "Path=/auth", "Max-Age=604800");
        String raw = response.getCookie(COOKIE).getValue();
        assertThat(Base64.getUrlDecoder().decode(raw)).hasSize(32);
        assertThat(response.getContentAsString()).doesNotContain(raw);
    }

    @Test
    void database_storesOnlySha256Hash_withSevenDayExpiry() throws Exception {
        String raw = login(EMAIL).refresh();

        RefreshToken stored = refreshTokenRepository.findAll().get(0);
        assertThat(stored.getTokenHash()).isNotEqualTo(raw).hasSize(64);
        assertThat(HexFormat.of().parseHex(stored.getTokenHash())).hasSize(32);
        assertThat(Duration.between(stored.getCreatedAt(), stored.getExpiresAt())).isEqualTo(Duration.ofDays(7));
    }

    // ===================== Refresh =====================

    @Test
    void refresh_rotatesToken_inSameFamily() throws Exception {
        Session first = login(EMAIL);
        Session second = session(refresh(first.refresh()));

        assertThat(second.refresh()).isNotEqualTo(first.refresh());
        assertThat(second.access()).isNotEqualTo(first.access());
        expectMe(second.access(), 200);

        List<RefreshToken> tokens = refreshTokenRepository.findAll();
        assertThat(tokens).hasSize(2);
        assertThat(tokens).extracting(RefreshToken::getFamilyId).containsOnly(tokens.get(0).getFamilyId());
        assertThat(tokens).filteredOn(t -> t.getRevokedAt() == null).hasSize(1);
    }

    @Test
    void refresh_reuse_revokesWholeFamily_butNotOtherDevices() throws Exception {
        Session stolen = login(EMAIL);
        Session otherDevice = login(EMAIL);
        Session current = session(refresh(stolen.refresh()));

        String clearCookie = refresh(stolen.refresh()).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Refresh token has already been used or revoked"))
                .andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(clearCookie).contains("Max-Age=0");

        // Viec thu hoi da duoc commit du request tra ve 401
        refresh(current.refresh()).andExpect(status().isUnauthorized());
        expectMe(current.access(), 401);
        expectMe(stolen.access(), 401);

        expectMe(otherDevice.access(), 200);
        refresh(otherDevice.refresh()).andExpect(status().isOk());
    }

    @Test
    void refresh_missingOrUnknownToken_returns401() throws Exception {
        mvc.perform(post("/auth/refresh")).andExpect(status().isUnauthorized());
        refresh("khong-ton-tai").andExpect(status().isUnauthorized());
    }

    @Test
    void refresh_expiredToken_returns401() throws Exception {
        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        refreshTokenRepository.save(token(user, "het-han", Instant.now().minusSeconds(1)));

        refresh("het-han").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Refresh token has expired"));
    }

    @Test
    void refresh_ignoresBrokenAccessToken() throws Exception {
        Session session = login(EMAIL);
        mvc.perform(bearer(post("/auth/refresh"), "dfdfdfdfd").cookie(new Cookie(COOKIE, session.refresh())))
                .andExpect(status().isOk());
    }

    @Test
    void refresh_concurrentRequests_onlyOneSucceeds_andFamilyIsRevoked() throws Exception {
        String raw = login(EMAIL).refresh();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    tokenService.refresh(raw);
                    return true;
                } catch (InvalidRefreshTokenException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> result : results) {
            succeeded += result.get() ? 1 : 0;
        }
        pool.shutdown();

        assertThat(succeeded).isEqualTo(1);
        assertThat(refreshTokenRepository.findAll()).hasSize(2).allMatch(t -> t.getRevokedAt() != null);
    }

    // ===================== Logout =====================

    @Test
    void logout_revokesCurrentDeviceOnly() throws Exception {
        Session phone = login(EMAIL);
        Session laptop = login(EMAIL);

        String setCookie = mvc.perform(bearer(post("/auth/logout"), phone.access())
                .cookie(new Cookie(COOKIE, phone.refresh())))
                .andExpect(status().isNoContent()).andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).contains("Max-Age=0", "Path=/auth");

        mvc.perform(bearer(get("/users/me"), phone.access())).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.description").value("The JWT token has been revoked"));
        refresh(phone.refresh()).andExpect(status().isUnauthorized());
        expectMe(laptop.access(), 200);
    }

    @Test
    void logout_afterRefresh_alsoRevokesOlderAccessToken() throws Exception {
        Session first = login(EMAIL);
        Session second = session(refresh(first.refresh()));

        mvc.perform(post("/auth/logout").cookie(new Cookie(COOKIE, second.refresh())))
                .andExpect(status().isNoContent());
        expectMe(first.access(), 401);
        expectMe(second.access(), 401);
    }

    @Test
    void logout_isIdempotent_andAcceptsMissingOrBrokenTokens() throws Exception {
        Session session = login(EMAIL);
        for (int i = 0; i < 2; i++) {
            mvc.perform(bearer(post("/auth/logout"), session.access())
                    .cookie(new Cookie(COOKIE, session.refresh()))).andExpect(status().isNoContent());
        }
        mvc.perform(post("/auth/logout")).andExpect(status().isNoContent());
        mvc.perform(bearer(post("/auth/logout"), "dfdfdfdfd")).andExpect(status().isNoContent());
    }

    @Test
    void logoutAll_revokesEveryDeviceOfThisUserOnly() throws Exception {
        signup(OTHER_EMAIL);
        Session phone = login(EMAIL);
        Session laptop = login(EMAIL);
        Session otherUser = login(OTHER_EMAIL);

        mvc.perform(bearer(post("/auth/logout-all"), phone.access())).andExpect(status().isNoContent());

        for (Session session : List.of(phone, laptop)) {
            expectMe(session.access(), 401);
            refresh(session.refresh()).andExpect(status().isUnauthorized());
        }
        expectMe(otherUser.access(), 200);
        refresh(otherUser.refresh()).andExpect(status().isOk());
        expectMe(login(EMAIL).access(), 200);
    }

    @Test
    void logoutAll_requiresValidAccessToken() throws Exception {
        Session session = login(EMAIL);
        mvc.perform(post("/auth/logout-all").cookie(new Cookie(COOKIE, session.refresh())))
                .andExpect(status().isForbidden());
        mvc.perform(bearer(post("/auth/logout-all"), "dfdfdfdfd")).andExpect(status().isUnauthorized());
        expectMe(session.access(), 200);
    }

    // ===================== Don dep =====================

    @Test
    void cleanup_deletesOnlyExpiredRows() {
        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        Instant past = Instant.now().minusSeconds(60);
        Instant future = Instant.now().plusSeconds(60);
        refreshTokenRepository.save(token(user, "cu", past));
        refreshTokenRepository.save(token(user, "moi", future));
        revokedAccessTokenRepository.save(new RevokedAccessToken("cu", past, past));
        revokedAccessTokenRepository.save(new RevokedAccessToken("moi", future, past));

        cleanupJob.deleteExpiredTokens();

        assertThat(refreshTokenRepository.findAll()).singleElement()
                .satisfies(t -> assertThat(t.getExpiresAt()).isAfter(Instant.now()));
        assertThat(revokedAccessTokenRepository.findAll()).extracting(RevokedAccessToken::getJti).containsExactly("moi");
    }

    private static RefreshToken token(User user, String raw, Instant expiresAt) {
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash(sha256(raw));
        token.setFamilyId(UUID.randomUUID().toString());
        token.setAccessJti(UUID.randomUUID().toString());
        token.setAccessExpiresAt(expiresAt);
        token.setCreatedAt(Instant.now().minusSeconds(3600));
        token.setExpiresAt(expiresAt);
        return token;
    }

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
