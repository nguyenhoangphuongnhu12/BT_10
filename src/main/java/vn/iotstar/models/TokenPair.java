package vn.iotstar.models;

/** Cap token sau khi dang nhap / lam moi. refreshToken la token goc, chi gui qua cookie. */
public record TokenPair(String accessToken, String refreshToken) {
}
