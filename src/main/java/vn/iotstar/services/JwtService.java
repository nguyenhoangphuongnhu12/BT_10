package vn.iotstar.services;

import java.text.ParseException;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import vn.iotstar.exceptions.InvalidJwtException;
import vn.iotstar.exceptions.InvalidJwtException.Reason;

/** Giai doan 2: tao va xac thuc JWT bang nimbus-jose-jwt, ky HMAC-SHA256 (HS256). */
@Service
public class JwtService {
    private static final JWSAlgorithm ALGORITHM = JWSAlgorithm.HS256;

    private final JWSSigner signer;
    private final JWSVerifier verifier;
    private final long jwtExpiration;
    private final String issuer;

    /** Secret ngan hon 256 bit -> MACSigner nem loi, ung dung dung ngay luc khoi dong. */
    public JwtService(
            @Value("${security.jwt.secret-key}") String secretKey,
            @Value("${security.jwt.expiration-time}") long jwtExpiration,
            @Value("${security.jwt.issuer}") String issuer) throws JOSEException {
        byte[] keyBytes = Base64.getDecoder().decode(secretKey);
        this.signer = new MACSigner(keyBytes);
        this.verifier = new MACVerifier(keyBytes);
        this.jwtExpiration = jwtExpiration;
        this.issuer = issuer;
    }

    public long getExpirationTime() {
        return jwtExpiration;
    }

    public String generateToken(UserDetails userDetails) {
        Date now = new Date();

        JWSHeader header = new JWSHeader.Builder(ALGORITHM)
                .type(JOSEObjectType.JWT)
                .build();

        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .jwtID(UUID.randomUUID().toString())
                .issuer(issuer)
                .subject(userDetails.getUsername())
                .issueTime(now)
                .expirationTime(new Date(now.getTime() + jwtExpiration))
                .build();

        SignedJWT signedJWT = new SignedJWT(header, claims);
        try {
            signedJWT.sign(signer);
        } catch (JOSEException e) {
            throw new IllegalStateException("Cannot sign JWT", e);
        }
        return signedJWT.serialize();
    }

    /**
     * Verify theo dung thu tu: parse -> alg -> chu ky -> exp -> iss.
     * Claims chi duoc doc sau khi chu ky da hop le.
     */
    public JWTClaimsSet verifyToken(String token) {
        // 1. Parse
        SignedJWT signedJWT;
        try {
            signedJWT = SignedJWT.parse(token);
        } catch (ParseException e) {
            throw new InvalidJwtException(Reason.MALFORMED, "Invalid JWT format");
        }

        // 2. Chi chap nhan HS256, khong tin alg do client gui len
        if (!ALGORITHM.equals(signedJWT.getHeader().getAlgorithm())) {
            throw new InvalidJwtException(Reason.UNSUPPORTED_ALGORITHM, "Only HS256 is accepted");
        }

        // 3. Chu ky
        try {
            if (!signedJWT.verify(verifier)) {
                throw new InvalidJwtException(Reason.INVALID_SIGNATURE, "JWT signature does not match");
            }
        } catch (JOSEException e) {
            throw new InvalidJwtException(Reason.INVALID_SIGNATURE, "JWT signature cannot be verified");
        }

        JWTClaimsSet claims;
        try {
            claims = signedJWT.getJWTClaimsSet();
        } catch (ParseException e) {
            throw new InvalidJwtException(Reason.MALFORMED, "Invalid JWT claims");
        }

        // 4. Han dung (thieu exp cung bi tu choi)
        Date expiration = claims.getExpirationTime();
        if (expiration == null || !expiration.after(new Date())) {
            throw new InvalidJwtException(Reason.EXPIRED, "JWT expired");
        }

        // 5. Don vi phat hanh
        if (!issuer.equals(claims.getIssuer())) {
            throw new InvalidJwtException(Reason.INVALID_ISSUER, "Unexpected JWT issuer");
        }

        if (claims.getSubject() == null) {
            throw new InvalidJwtException(Reason.MALFORMED, "JWT has no subject");
        }
        return claims;
    }
}
