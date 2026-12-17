/* =====================================================================
   BT10 - JWT voi Spring Boot 3 / Security 6
   Giai doan 1 (nhanh bai1-jwt-coban): database BT10 + bang users
   Chay toan bo file trong SQL Server Management Studio (SSMS) - F5.
   Script chay lai nhieu lan van an toan (idempotent).
   ===================================================================== */

IF DB_ID(N'BT10') IS NULL
    CREATE DATABASE BT10;
GO

USE BT10;
GO

/* ---------- Bang users (khop voi entity vn.iotstar.entity.User) ---------- */
IF OBJECT_ID(N'dbo.users', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.users (
        id          INT IDENTITY(1,1)  NOT NULL,
        full_name   NVARCHAR(50)       NOT NULL,
        email       VARCHAR(100)       NOT NULL,
        images      NVARCHAR(500)      NOT NULL
                    CONSTRAINT DF_users_images DEFAULT N'/images/avatar.svg',
        password    VARCHAR(255)       NOT NULL,   -- mat khau da bam BCrypt
        created_at  DATETIME2(6)       NULL,
        updated_at  DATETIME2(6)       NULL,
        CONSTRAINT PK_users PRIMARY KEY (id),
        CONSTRAINT UK_users_email UNIQUE (email)
    );
END
GO

/* Sua loi slide: ban ghi cu co images NULL -> gan anh mac dinh (file that trong static/images) */
UPDATE dbo.users SET images = N'/images/avatar.svg' WHERE images IS NULL OR images = N'';
GO

/* ---------- Du lieu mau ----------
   Ho ten   : Nguyễn Hoàng Phương Như
   Email    : nguyenhoangphuongnhu12@gmail.com
   Mat khau : 123456  (chi la tai khoan demo; luu duoi dang BCrypt)       */
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE email = 'nguyenhoangphuongnhu12@gmail.com')
    INSERT INTO dbo.users (full_name, email, images, password, created_at, updated_at)
    VALUES (N'Nguyễn Hoàng Phương Như',
            'nguyenhoangphuongnhu12@gmail.com',
            N'/images/avatar.svg',
            '$2a$10$nypWb.LfxRnG08jVHgsxMult.PvoRYB/yKI7RFI3D2iWZfbrLSLMm',
            SYSDATETIME(), SYSDATETIME());
GO

SELECT id, full_name, email, images, created_at FROM dbo.users;
GO
