package website.pelsmi11.bodasbackendcore.domain.dto.admin;

import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Admin view of a photo. {@code thumbnailUrl} is meant for lists/grids: it points at the display
 * thumbnail, or at the original when none exists (then width/height are null).
 * {@code imageUrl} always points at the full-size original, for the detail view.
 * Both are short-lived presigned URLs.
 */
public record AdminPhotoDto(
        UUID id,
        String s3Key,
        ModerationStatus status,
        String userName,
        String userCognitoId,
        UUID guestUuid,
        String eventToken,
        Integer eventId,
        OffsetDateTime uploadedAt,
        OffsetDateTime moderatedAt,
        String moderatedBy,
        Map<String, Object> moderationDetails,
        OffsetDateTime deletedAt,
        String imageUrl,
        String thumbnailUrl,
        Integer thumbnailWidth,
        Integer thumbnailHeight
) {
    public AdminPhotoDto(
            UUID id,
            String s3Key,
            ModerationStatus status,
            String userName,
            String userCognitoId,
            UUID guestUuid,
            String eventToken,
            Integer eventId,
            OffsetDateTime uploadedAt,
            OffsetDateTime moderatedAt,
            String moderatedBy,
            Map<String, Object> moderationDetails,
            OffsetDateTime deletedAt
    ) {
        this(id, s3Key, status, userName, userCognitoId, guestUuid, eventToken, eventId, uploadedAt,
                moderatedAt, moderatedBy, moderationDetails, deletedAt, null, null, null, null);
    }
}
