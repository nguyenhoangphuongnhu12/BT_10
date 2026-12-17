package vn.iotstar.exceptions;

/** Dang ky voi email da ton tai -> 409 Conflict. */
public class EmailAlreadyExistsException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public EmailAlreadyExistsException(String email) {
        super("Email already exists: " + email);
    }
}
