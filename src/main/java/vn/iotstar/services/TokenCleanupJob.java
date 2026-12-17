package vn.iotstar.services;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import vn.iotstar.repository.RefreshTokenRepository;
import vn.iotstar.repository.RevokedAccessTokenRepository;

/** Dinh ky xoa token da het han khoi DB (token het han von da bi tu choi, giu lai chi ton cho). */
@Component
public class TokenCleanupJob {
    private static final Logger log = LoggerFactory.getLogger(TokenCleanupJob.class);

    private final RefreshTokenRepository refreshTokenRepository;
    private final RevokedAccessTokenRepository revokedAccessTokenRepository;

    public TokenCleanupJob(
            RefreshTokenRepository refreshTokenRepository,
            RevokedAccessTokenRepository revokedAccessTokenRepository) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.revokedAccessTokenRepository = revokedAccessTokenRepository;
    }

    @Scheduled(cron = "${security.jwt.cleanup-cron}")
    @Transactional
    public void deleteExpiredTokens() {
        Instant now = Instant.now();
        int refreshTokens = refreshTokenRepository.deleteExpired(now);
        int accessTokens = revokedAccessTokenRepository.deleteExpired(now);
        log.info("Token cleanup: deleted {} refresh tokens, {} blacklist entries", refreshTokens, accessTokens);
    }
}
