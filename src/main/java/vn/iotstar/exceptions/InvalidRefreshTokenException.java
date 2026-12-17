package vn.iotstar.exceptions;

/** Refresh token thieu, khong ton tai, het han hoac bi dung lai -> 401. */
public class InvalidRefreshTokenException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public InvalidRefreshTokenException(String message) {
        super(message);
    }
}
