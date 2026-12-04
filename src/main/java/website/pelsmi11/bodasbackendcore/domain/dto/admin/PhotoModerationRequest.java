package website.pelsmi11.bodasbackendcore.domain.dto.admin;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.UUID;

@Data
public class PhotoModerationRequest {

    @NotEmpty
    @Size(max = 50)
    private List<UUID> photoIds;

    @NotNull
    private ModerationAction action;

    private String reason;

    public enum ModerationAction {
        APPROVE,
        REJECT
    }
}
