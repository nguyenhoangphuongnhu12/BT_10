package vn.iotstar.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Mot refresh token da cap. Chi luu ban bam SHA-256, khong luu token goc.
 * Cac token sinh ra tu cung mot lan dang nhap co chung familyId.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "refresh_tokens", indexes = {
        @Index(name = "UK_refresh_tokens_hash", columnList = "token_hash", unique = true),
        @Index(name = "IX_refresh_tokens_family", columnList = "family_id"),
        @Index(name = "IX_refresh_tokens_user", columnList = "user_id"),
        @Index(name = "IX_refresh_tokens_expires", columnList = "expires_at")
})
public class RefreshToken {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "token_hash", length = 64, nullable = false, updatable = false)
    private String tokenHash;

    @Column(name = "family_id", length = 36, nullable = false, updatable = false)
    private String familyId;

    /** jti + han cua access token cap cung luc, de thu hoi duoc access token o thiet bi khac. */
    @Column(name = "access_jti", length = 36, nullable = false, updatable = false)
    private String accessJti;

    @Column(name = "access_expires_at", nullable = false, updatable = false)
    private Instant accessExpiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    /** Khac NULL: da duoc xoay vong hoac da bi thu hoi. */
    @Column(name = "revoked_at")
    private Instant revokedAt;
}
