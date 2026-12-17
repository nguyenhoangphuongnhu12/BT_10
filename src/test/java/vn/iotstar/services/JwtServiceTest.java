package vn.iotstar.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;

import vn.iotstar.entity.User;
import vn.iotstar.exceptions.InvalidJwtException;
import vn.iotstar.exceptions.InvalidJwtException.Reason;

/** Kiem tra tung buoc verify va thu tu: parse -> alg -> chu ky -> exp -> iss. */
class JwtServiceTest {
    private static final String ISSUER = "vn.iotstar.bt10";
    private static final String EMAIL = "nguyenhoangphuongnhu12@gmail.com";
    private static final long ONE_HOUR = 3600000L;

    private final byte[] key = randomKey(64);
    private JwtService jwtService;

    @BeforeEach
    void setUp() throws JOSEException {
        jwtService = new JwtService(Base64.getEncoder().encodeToString(key), ONE_HOUR, ISSUER);
    }

    private static byte[] randomKey(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    private static User user() {
        User user = new User();
        user.setEmail(EMAIL);
        return user;
    }

    private static JWTClaimsSet claims(String issuer, long expiresInMs) {
        return new JWTClaimsSet.Builder().issuer(issuer).subject(EMAIL)
                .expirationTime(new Date(System.currentTimeMillis() + expiresInMs)).build();
    }

    private static String sign(JWSAlgorithm alg, byte[] signingKey, JWTClaimsSet claims) throws JOSEException {
        SignedJWT jwt = new SignedJWT(new JWSHeader(alg), claims);
        jwt.sign(new MACSigner(signingKey));
        return jwt.serialize();
    }

    private void assertRejected(String token, Reason reason) {
        InvalidJwtException e = catchThrowableOfType(InvalidJwtException.class, () -> jwtService.verifyToken(token));
        assertThat(e).isNotNull();
        assertThat(e.getReason()).isEqualTo(reason);
    }

    @Test
    void generatedToken_hasExpectedHeaderAndClaims() throws Exception {
        String token = jwtService.issueToken(user()).value();

        JWSHeader header = SignedJWT.parse(token).getHeader();
        assertThat(header.getAlgorithm()).isEqualTo(JWSAlgorithm.HS256);
        assertThat(header.getType().getType()).isEqualTo("JWT");

        JWTClaimsSet claims = jwtService.verifyToken(token);
        assertThat(claims.getSubject()).isEqualTo(EMAIL);
        assertThat(claims.getIssuer()).isEqualTo(ISSUER);
        assertThat(UUID.fromString(claims.getJWTID())).isNotNull();
        assertThat(claims.getExpirationTime().getTime() - claims.getIssueTime().getTime()).isEqualTo(ONE_HOUR);
    }

    @Test
    void eachToken_hasUniqueJti() {
        assertThat(jwtService.verifyToken(jwtService.issueToken(user()).value()).getJWTID())
                .isNotEqualTo(jwtService.verifyToken(jwtService.issueToken(user()).value()).getJWTID());
    }

    @Test
    void step1_malformedToken() {
        assertRejected("dfdfdfdfd", Reason.MALFORMED);
        assertRejected("", Reason.MALFORMED);
        assertRejected("a.b.c", Reason.MALFORMED);
    }

    @Test
    void step1_algNone_isRejected() {
        assertRejected(new PlainJWT(claims(ISSUER, ONE_HOUR)).serialize(), Reason.MALFORMED);
    }

    @Test
    void step2_otherAlgorithm_isRejectedEvenWithCorrectKey() throws Exception {
        assertRejected(sign(JWSAlgorithm.HS512, key, claims(ISSUER, ONE_HOUR)), Reason.UNSUPPORTED_ALGORITHM);
    }

    @Test
    void step2_algorithm_isCheckedBeforeSignature() throws Exception {
        assertRejected(sign(JWSAlgorithm.HS512, randomKey(64), claims(ISSUER, ONE_HOUR)),
                Reason.UNSUPPORTED_ALGORITHM);
    }

    @Test
    void step3_signature_isCheckedBeforeExpirationAndIssuer() throws Exception {
        assertRejected(sign(JWSAlgorithm.HS256, randomKey(64), claims("other", -ONE_HOUR)),
                Reason.INVALID_SIGNATURE);
    }

    @Test
    void step4_expiration_isCheckedBeforeIssuer() throws Exception {
        assertRejected(sign(JWSAlgorithm.HS256, key, claims("other", -ONE_HOUR)), Reason.EXPIRED);
    }

    @Test
    void step4_tokenWithoutExp_isRejected() throws Exception {
        JWTClaimsSet noExp = new JWTClaimsSet.Builder().issuer(ISSUER).subject(EMAIL).build();
        assertRejected(sign(JWSAlgorithm.HS256, key, noExp), Reason.EXPIRED);
    }

    @Test
    void step5_wrongOrMissingIssuer() throws Exception {
        assertRejected(sign(JWSAlgorithm.HS256, key, claims("other", ONE_HOUR)), Reason.INVALID_ISSUER);
        assertRejected(sign(JWSAlgorithm.HS256, key, claims(null, ONE_HOUR)), Reason.INVALID_ISSUER);
    }

    @Test
    void shortSecret_failsFast() {
        String weak = Base64.getEncoder().encodeToString(randomKey(16));
        assertThatThrownBy(() -> new JwtService(weak, ONE_HOUR, ISSUER)).isInstanceOf(JOSEException.class);
    }
}
