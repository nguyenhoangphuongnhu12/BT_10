package vn.iotstar.models;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Buoc 3: body cua POST /auth/login. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class LoginUserModel {
    @NotBlank
    private String email;
    @NotBlank
    private String password;
}
