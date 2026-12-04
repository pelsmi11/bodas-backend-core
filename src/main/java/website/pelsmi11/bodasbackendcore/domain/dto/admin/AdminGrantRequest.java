package website.pelsmi11.bodasbackendcore.domain.dto.admin;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AdminGrantRequest {

    @NotBlank
    @Email
    private String email;
}
