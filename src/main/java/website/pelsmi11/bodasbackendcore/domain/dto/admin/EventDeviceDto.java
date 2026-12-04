package website.pelsmi11.bodasbackendcore.domain.dto.admin;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A participant's device within one event; {@code blockedAt} is null when it may upload. */
public record EventDeviceDto(
        UUID guestUuid,
        Integer userId,
        String name,
        String email,
        OffsetDateTime lastActive,
        long photoCount,
        OffsetDateTime blockedAt
) {
}
