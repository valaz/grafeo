package app.grafeo.payload;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class DemoLoginRequest {

    @NotBlank
    private String recaptchaToken;
}
