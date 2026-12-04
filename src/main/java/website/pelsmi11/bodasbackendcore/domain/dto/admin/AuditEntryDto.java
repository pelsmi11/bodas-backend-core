package website.pelsmi11.bodasbackendcore.domain.dto.admin;

import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;

import java.time.OffsetDateTime;

public record AuditEntryDto(
        Long id,
        String adminSub,
        String adminEmail,
        AdminAction action,
        Integer eventId,
        String eventName,
        String target,
        OffsetDateTime createdAt
) {
}
