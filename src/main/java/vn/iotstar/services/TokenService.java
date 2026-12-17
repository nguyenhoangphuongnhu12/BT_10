package vn.iotstar.services;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.nimbusds.jwt.JWTClaimsSet;

import vn.iotstar.entity.RefreshToken;
import vn.iotstar.entity.RevokedAccessToken;
import vn.iotstar.entity.User;
import vn.iotstar.exceptions.InvalidJwtException;
import vn.iotstar.exceptions.InvalidRefreshTokenException;
import vn.iotstar.models.AccessToken;
import vn.iotstar.models.TokenPair;
import vn.iotstar.repository.RefreshTokenRepository;
import vn.iotstar.repository.RevokedAccessTokenRepository;
import vn.iotstar.repository.UserRepository;

/**
 * Giai doan 3: cap, xoay vong va thu hoi token.
 * Moi thao tac sua token deu khoa dong user truoc (PESSIMISTIC_WRITE), nen cac request cung luc
 * cua mot nguoi dung phai chay lan luot.
 */
@Service
public class TokenService {
    private static final Logger log = LoggerFactory.getLogger(TokenService.class);
    private static final int REFRESH_TOKEN_BYTES = 32; // 256 bit

    private final SecureRandom secureRandom = new SecureRandom();
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RevokedAccessTokenRepository revokedAccessTokenRepository;
    private final TransactionTemplate transaction;
    private final long refreshExpiration;

    public TokenService(
            JwtService jwtService,
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            RevokedAccessTokenRepository revokedAccessTokenRepository,
            PlatformTransactionManager transactionManager,
            @Value("${security.jwt.refresh-expiration-time}") long refreshExpiration) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.revokedAccessTokenRepository = revokedAccessTokenRepository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.refreshExpiration = refreshExpiration;
    }

    /** Dang nhap: mo mot family moi. */
    public TokenPair issue(User user) {
        return transaction.execute(status -> createPair(user, UUID.randomUUID().toString()));
    }

    /**
     * Xoay vong: token cu bi vo hieu, cap token moi cung family.
     * Token cu bi dung lai -> thu hoi ca family trong transaction RIENG roi moi nem loi 401.
     * Transaction xoay vong phai ket thuc truoc: neu long nhau, transaction sau se cho khoa cua transaction truoc.
     */
    public TokenPair refresh(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException("Refresh token is missing");
        }
        Rotation rotation = transaction.execute(status -> rotate(hash(rawToken)));

        if (rotation.reusedFamilyId() != null) {
            transaction.executeWithoutResult(status -> {
                userRepository.lockById(rotation.userId());
                revoke(refreshTokenRepository.findByFamilyId(rotation.reusedFamilyId()));
            });
            log.warn("Refresh token reuse detected: family {} of user {} revoked",
                    rotation.reusedFamilyId(), rotation.userId());
            throw new InvalidRefreshTokenException("Refresh token has already been used or revoked");
        }
        return rotation.pair();
    }

    /** Dang xuat thiet bi hien tai. Token thieu hoac khong hop le thi bo qua. */
    public void logout(String rawToken, String accessToken) {
        if (rawToken != null && !rawToken.isBlank()) {
            String tokenHash = hash(rawToken);
            transaction.executeWithoutResult(status -> refreshTokenRepository.findUserIdByTokenHash(tokenHash)
                    .flatMap(userRepository::lockById)
                    .flatMap(user -> refreshTokenRepository.findByTokenHash(tokenHash))
                    .ifPresent(token -> revoke(refreshTokenRepository.findByFamilyId(token.getFamilyId()))));
        }
        if (accessToken != null) {
            try {
                JWTClaimsSet claims = jwtService.verifyToken(accessToken);
                transaction.executeWithoutResult(status -> userRepository.lockByEmail(claims.getSubject())
                        .ifPresent(user -> blacklist(claims)));
            } catch (InvalidJwtException e) {
                log.debug("Ignored invalid access token on logout: {}", e.getReason());
            }
        }
    }

    /** Dang xuat moi thiet bi: thu hoi toan bo refresh token va access token con han cua user. */
    public void logoutAll(User user, String accessToken) {
        JWTClaimsSet claims = jwtService.verifyToken(accessToken);
        transaction.executeWithoutResult(status -> {
            userRepository.lockById(user.getId());
            revoke(refreshTokenRepository.findByUserId(user.getId()));
            blacklist(claims);
        });
    }

    public boolean isRevoked(String jti) {
        return revokedAccessTokenRepository.existsById(jti);
    }

    private Rotation rotate(String tokenHash) {
        User user = refreshTokenRepository.findUserIdByTokenHash(tokenHash)
                .flatMap(userRepository::lockById)
                .orElseThrow(() -> new InvalidRefreshTokenException("Refresh token is invalid"));
        // Doc token SAU khi da giu khoa de thay ket qua cua request truoc
        RefreshToken token = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new InvalidRefreshTokenException("Refresh token is invalid"));

        if (token.getRevokedAt() != null) {
            return new Rotation(null, user.getId(), token.getFamilyId());
        }
        Instant now = Instant.now();
        if (!token.getExpiresAt().isAfter(now)) {
            throw new InvalidRefreshTokenException("Refresh token has expired");
        }
        token.setRevokedAt(now);
        return new Rotation(createPair(user, token.getFamilyId()), user.getId(), null);
    }

    private TokenPair createPair(User user, String familyId) {
        AccessToken accessToken = jwtService.issueToken(user);

        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Instant now = Instant.now();
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash(hash(rawToken));
        token.setFamilyId(familyId);
        token.setAccessJti(accessToken.jti());
        token.setAccessExpiresAt(accessToken.expiresAt());
        token.setCreatedAt(now);
        token.setExpiresAt(now.plusMillis(refreshExpiration));
        refreshTokenRepository.save(token);

        return new TokenPair(accessToken.value(), rawToken);
    }

    private void revoke(List<RefreshToken> tokens) {
        Instant now = Instant.now();
        for (RefreshToken token : tokens) {
            if (token.getRevokedAt() == null) {
                token.setRevokedAt(now);
            }
            blacklist(token.getAccessJti(), token.getAccessExpiresAt());
        }
    }

    private void blacklist(JWTClaimsSet claims) {
        blacklist(claims.getJWTID(), claims.getExpirationTime().toInstant());
    }

    private void blacklist(String jti, Instant expiresAt) {
        Instant now = Instant.now();
        if (expiresAt.isAfter(now) && !revokedAccessTokenRepository.existsById(jti)) {
            revokedAccessTokenRepository.save(new RevokedAccessToken(jti, expiresAt, now));
        }
    }

    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** pair khac null: xoay vong thanh cong; reusedFamilyId khac null: token cu bi dung lai. */
    private record Rotation(TokenPair pair, Integer userId, String reusedFamilyId) {
    }
}
