package vn.iotstar.exceptions;

import lombok.Getter;

/** Token khong vuot qua buoc verify trong JwtService hoac da bi thu hoi -> 401 Unauthorized. */
@Getter
public class InvalidJwtException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** Cac ly do, xep theo dung thu tu kiem tra. */
    @Getter
    public enum Reason {
        MALFORMED("The JWT token is malformed"),
        UNSUPPORTED_ALGORITHM("The JWT algorithm is not supported"),
        INVALID_SIGNATURE("The JWT signature is invalid"),
        EXPIRED("The JWT token has expired"),
        INVALID_ISSUER("The JWT issuer is invalid"),
        REVOKED("The JWT token has been revoked");

        private final String description;

        Reason(String description) {
            this.description = description;
        }
    }

    private final Reason reason;

    public InvalidJwtException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }
}
