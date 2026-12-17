package vn.iotstar.models;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Buoc 3: body cua POST /auth/signup. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class RegisterUserModel {
    @NotBlank
    @Email
    @Size(max = 100)
    private String email;

    @NotBlank
    @Size(min = 6, max = 72) // BCrypt chi dung 72 byte dau
    private String password;

    @NotBlank
    @Size(max = 50)
    private String fullName;
}
