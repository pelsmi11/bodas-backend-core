package website.pelsmi11.bodasbackendcore.domain.service.feed;

import org.springframework.stereotype.Component;
import website.pelsmi11.bodasbackendcore.domain.dto.PhotoFeedDto;
import website.pelsmi11.bodasbackendcore.domain.dto.PhotoFeedEvent;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;

import java.time.OffsetDateTime;

/**
 * Maps persisted and internal feed records to their public representation.
 */
@Component
public class PhotoFeedMapper {

    private final PhotoReadUrlService photoReadUrlService;

    public PhotoFeedMapper(PhotoReadUrlService photoReadUrlService) {
        this.photoReadUrlService = photoReadUrlService;
    }

    public PhotoFeedEvent toInternalEvent(Photo photo) {
        return new PhotoFeedEvent(
                photo.getId().toString(),
                photo.getS3Key(),
                formatTimestamp(photo.getUploadedAt()),
                photo.getThumbnailS3Key(),
                photo.getThumbnailWidth(),
                photo.getThumbnailHeight()
        );
    }

    public PhotoFeedDto toPublicDto(Photo photo) {
        return toPublicDto(toInternalEvent(photo));
    }

    /** Serves the display thumbnail when it exists, otherwise the original upload. */
    public PhotoFeedDto toPublicDto(PhotoFeedEvent event) {
        if (event.thumbnailS3Key() != null) {
            return new PhotoFeedDto(
                    event.photoId(),
                    photoReadUrlService.createReadUrl(event.thumbnailS3Key()),
                    event.uploadedAt(),
                    event.thumbnailWidth(),
                    event.thumbnailHeight()
            );
        }
        return new PhotoFeedDto(
                event.photoId(),
                photoReadUrlService.createReadUrl(event.s3Key()),
                event.uploadedAt()
        );
    }

    private String formatTimestamp(OffsetDateTime uploadedAt) {
        return uploadedAt != null ? uploadedAt.toString() : null;
    }
}
