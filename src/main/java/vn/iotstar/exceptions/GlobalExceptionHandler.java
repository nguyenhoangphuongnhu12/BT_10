package vn.iotstar.exceptions;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.SignatureException;

/**
 * Buoc 10 (bai giang) - ma loi theo dung BANG o slide 30:
 *   Sai email/mat khau (BadCredentials) -> 401
 *   Tai khoan bi khoa (AccountStatus)   -> 403
 *   Khong du quyen (AccessDenied)       -> 403
 *   JWT sai chu ky (Signature)          -> 401  (code slide tra 403)
 *   JWT het han (ExpiredJwt)            -> 401  (code slide tra 403)
 *   JWT sai dinh dang                   -> 401  (slide 31 tra 500)
 * Bo sung: email trung -> 409, du lieu sai -> 400.
 * Thieu token -> 403 do SecurityConfiguration xu ly (khong di qua day).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BadCredentialsException.class)
    public ProblemDetail badCredentials(BadCredentialsException e) {
        return problem(HttpStatus.UNAUTHORIZED, e.getMessage(), "The username or password is incorrect");
    }

    @ExceptionHandler(AccountStatusException.class)
    public ProblemDetail accountStatus(AccountStatusException e) {
        return problem(HttpStatus.FORBIDDEN, e.getMessage(), "The account is locked");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail accessDenied(AccessDeniedException e) {
        return problem(HttpStatus.FORBIDDEN, e.getMessage(), "You are not authorized to access this resource");
    }

    @ExceptionHandler(SignatureException.class)
    public ProblemDetail signature(SignatureException e) {
        return problem(HttpStatus.UNAUTHORIZED, e.getMessage(), "The JWT signature is invalid");
    }

    @ExceptionHandler(ExpiredJwtException.class)
    public ProblemDetail expired(ExpiredJwtException e) {
        return problem(HttpStatus.UNAUTHORIZED, "JWT expired", "The JWT token has expired");
    }

    @ExceptionHandler(JwtException.class)
    public ProblemDetail malformed(JwtException e) {
        return problem(HttpStatus.UNAUTHORIZED, e.getMessage(), "The JWT token is invalid");
    }

    @ExceptionHandler(UsernameNotFoundException.class)
    public ProblemDetail userNotFound(UsernameNotFoundException e) {
        return problem(HttpStatus.UNAUTHORIZED, e.getMessage(), "The user of this token no longer exists");
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ProblemDetail emailExists(EmailAlreadyExistsException e) {
        return problem(HttpStatus.CONFLICT, e.getMessage(), "Email has already been registered");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalidBody(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .reduce((a, b) -> a + "; " + b).orElse("Invalid request body");
        return problem(HttpStatus.BAD_REQUEST, detail, "Invalid request data");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail unreadable(HttpMessageNotReadableException e) {
        return problem(HttpStatus.BAD_REQUEST, "Malformed JSON request", "Invalid request data");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail other(Exception e) {
        if (e instanceof ErrorResponse er) {
            // Loi chuan cua Spring MVC (404, 405, 415...) giu nguyen ma trang thai
            return er.getBody();
        }
        log.error("Unhandled exception", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", "Unknown internal server error.");
    }

    private static ProblemDetail problem(HttpStatus status, String detail, String description) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setProperty("description", description);
        return pd;
    }
}
