/* =====================================================================
   BT10 - JWT voi Spring Boot 3 / Security 6
   Giai doan 3 (nhanh bai3-quanly-token-db): quan ly token trong DB
   Chay database_stage1.sql truoc, sau do chay file nay trong SSMS (F5).
   Script chay lai nhieu lan van an toan (idempotent).
   ===================================================================== */

USE BT10;
GO

/* ---------- refresh_tokens: chi luu SHA-256 cua token, khong luu token goc ---------- */
IF OBJECT_ID(N'dbo.refresh_tokens', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.refresh_tokens (
        id                 BIGINT IDENTITY(1,1) NOT NULL,
        user_id            INT                  NOT NULL,
        token_hash         VARCHAR(64)          NOT NULL,   -- SHA-256 dang hex
        family_id          VARCHAR(36)          NOT NULL,   -- chung cho moi token cua 1 lan dang nhap
        access_jti         VARCHAR(36)          NOT NULL,   -- access token cap cung luc
        access_expires_at  DATETIMEOFFSET(6)    NOT NULL,
        created_at         DATETIMEOFFSET(6)    NOT NULL,
        expires_at         DATETIMEOFFSET(6)    NOT NULL,   -- 7 ngay
        revoked_at         DATETIMEOFFSET(6)    NULL,       -- khac NULL: da xoay vong / thu hoi
        CONSTRAINT PK_refresh_tokens PRIMARY KEY (id),
        CONSTRAINT FK_refresh_tokens_users FOREIGN KEY (user_id) REFERENCES dbo.users (id)
    );
    CREATE UNIQUE INDEX UK_refresh_tokens_hash    ON dbo.refresh_tokens (token_hash);
    CREATE INDEX        IX_refresh_tokens_family  ON dbo.refresh_tokens (family_id);
    CREATE INDEX        IX_refresh_tokens_user    ON dbo.refresh_tokens (user_id);
    CREATE INDEX        IX_refresh_tokens_expires ON dbo.refresh_tokens (expires_at);
END
GO

/* ---------- revoked_access_tokens: blacklist access token theo jti ---------- */
IF OBJECT_ID(N'dbo.revoked_access_tokens', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.revoked_access_tokens (
        jti         VARCHAR(36)        NOT NULL,
        expires_at  DATETIMEOFFSET(6)  NOT NULL,   -- het han thi job @Scheduled xoa
        revoked_at  DATETIMEOFFSET(6)  NOT NULL,
        CONSTRAINT PK_revoked_access_tokens PRIMARY KEY (jti)
    );
    CREATE INDEX IX_revoked_access_tokens_expires ON dbo.revoked_access_tokens (expires_at);
END
GO

/* ---------- Xem trang thai token ---------- */
SELECT id, user_id, LEFT(token_hash, 12) + '...' AS token_hash, family_id, created_at, expires_at, revoked_at
FROM dbo.refresh_tokens ORDER BY id DESC;

SELECT jti, expires_at, revoked_at FROM dbo.revoked_access_tokens ORDER BY revoked_at DESC;
GO
