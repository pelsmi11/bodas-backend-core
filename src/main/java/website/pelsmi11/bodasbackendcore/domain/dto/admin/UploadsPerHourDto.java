package website.pelsmi11.bodasbackendcore.domain.dto.admin;

import java.time.Instant;

public record UploadsPerHourDto(Instant hour, long uploads) {
}
