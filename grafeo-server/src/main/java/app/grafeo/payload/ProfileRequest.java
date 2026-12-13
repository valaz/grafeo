package app.grafeo.payload;

import lombok.Data;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Data
public class ProfileRequest {
    @NotBlank
    @Size(min = 1, max = 40)
    protected String name;

    @NotBlank
    @Size(min = 3, max = 30)
    protected String username;

    @NotBlank
    @Size(max = 40)
    @Email
    protected String email;

    private String password;
}