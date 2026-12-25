package app.grafeo.payload;

import lombok.Data;

import jakarta.validation.constraints.NotBlank;

@Data
public class FBLoginRequest {
    @NotBlank
    private String userId;

    @NotBlank
    private String token;
}