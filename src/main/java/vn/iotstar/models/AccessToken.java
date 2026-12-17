package vn.iotstar.models;

import java.time.Instant;

/** Access token vua ky, kem jti va han dung de luu DB. */
public record AccessToken(String value, String jti, Instant expiresAt) {
}
