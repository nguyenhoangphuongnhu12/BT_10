package vn.iotstar.controllers;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.iotstar.entity.User;
import vn.iotstar.exceptions.InvalidRefreshTokenException;
import vn.iotstar.models.LoginResponse;
import vn.iotstar.models.LoginUserModel;
import vn.iotstar.models.RegisterUserModel;
import vn.iotstar.models.TokenPair;
import vn.iotstar.services.AuthenticationService;
import vn.iotstar.services.JwtService;
import vn.iotstar.services.TokenService;

/**
 * Access token tra trong body; refresh token chi gui qua cookie HttpOnly.
 * signup, login, refresh, logout la cong khai; logout-all bat buoc co access token hop le.
 */
@RequestMapping("/auth")
@RestController
public class AuthenticationController {
    private static final String REFRESH_COOKIE = "refresh_token";
    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final AuthenticationService authenticationService;
    private final TokenService tokenService;
    private final Duration refreshExpiration;
    private final boolean secureCookie;

    public AuthenticationController(
            JwtService jwtService,
            AuthenticationService authenticationService,
            TokenService tokenService,
            @Value("${security.jwt.refresh-expiration-time}") long refreshExpiration,
            @Value("${security.jwt.refresh-cookie-secure}") boolean secureCookie) {
        this.jwtService = jwtService;
        this.authenticationService = authenticationService;
        this.tokenService = tokenService;
        this.refreshExpiration = Duration.ofMillis(refreshExpiration);
        this.secureCookie = secureCookie;
    }

    @PostMapping("/signup")
    public ResponseEntity<User> register(@Valid @RequestBody RegisterUserModel registerUser) {
        User registeredUser = authenticationService.signup(registerUser);

        return ResponseEntity.ok(registeredUser);
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> authenticate(@Valid @RequestBody LoginUserModel loginUser) {
        User authenticatedUser = authenticationService.authenticate(loginUser);

        return tokenResponse(tokenService.issue(authenticatedUser));
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        return tokenResponse(tokenService.refresh(refreshToken));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        tokenService.logout(refreshToken, bearerToken(authorization));

        return noContentAndClearCookie();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(
            @AuthenticationPrincipal User currentUser,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        tokenService.logoutAll(currentUser, bearerToken(authorization));

        return noContentAndClearCookie();
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ProblemDetail> invalidRefreshToken(InvalidRefreshTokenException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
        problem.setProperty("description", "Please log in again");

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO))
                .body(problem);
    }

    private ResponseEntity<LoginResponse> tokenResponse(TokenPair tokens) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(tokens.refreshToken(), refreshExpiration))
                .body(new LoginResponse(tokens.accessToken(), jwtService.getExpirationTime()));
    }

    private ResponseEntity<Void> noContentAndClearCookie() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO))
                .build();
    }

    private String refreshCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path("/auth")
                .maxAge(maxAge)
                .build()
                .toString();
    }

    private static String bearerToken(String authorization) {
        return authorization != null && authorization.startsWith(BEARER)
                ? authorization.substring(BEARER.length())
                : null;
    }
}
