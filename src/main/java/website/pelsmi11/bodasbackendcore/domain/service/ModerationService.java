package website.pelsmi11.bodasbackendcore.domain.service;

import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import website.pelsmi11.bodasbackendcore.domain.dto.ModerationWebhookRequest;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.domain.service.feed.PhotoFeedPublisher;
import website.pelsmi11.bodasbackendcore.domain.service.photo.PhotoThumbnailService;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;

import java.util.Map;

/**
 * Applies AI moderation decisions to persisted photos.
 */
@Service
public class ModerationService {

    private final PhotoRepository photoRepository;
    private final PhotoFeedPublisher photoFeedPublisher;
    private final PhotoThumbnailService photoThumbnailService;

    public ModerationService(
            PhotoRepository photoRepository,
            PhotoFeedPublisher photoFeedPublisher,
            PhotoThumbnailService photoThumbnailService
    ) {
        this.photoRepository = photoRepository;
        this.photoFeedPublisher = photoFeedPublisher;
        this.photoThumbnailService = photoThumbnailService;
    }

    /**
     * Applies the webhook verdict to a photo still pending; late or repeated verdicts are ignored.
     */
    @Transactional
    public void processModerationResult(ModerationWebhookRequest request) {
        Photo photo = photoRepository.findByS3KeyForUpdate(request.s3Key())
                .orElseThrow(() -> CustomErrorException.handlerCustomError("Photo not found", HttpStatus.NOT_FOUND));

        boolean decided = photo.getStatus() != null && photo.getStatus() != ModerationStatus.PENDING;
        if (decided || photo.getDeletedAt() != null) {
            return;
        }

        ModerationStatus status = request.isApproved() ? ModerationStatus.APPROVED : ModerationStatus.REJECTED;
        photo.setStatus(status);

        if (request.reason() != null && !request.reason().isBlank()) {
            photo.setModerationDetails(Map.of(
                    "reason", request.reason(),
                    "source", "lambda-webhook"
            ));
        }

        if (status == ModerationStatus.APPROVED) {
            photoThumbnailService.ensureThumbnail(photo);
        }

        photoRepository.save(photo);

        if (status == ModerationStatus.APPROVED) {
            photoFeedPublisher.publishApprovedPhoto(photo);
        }
    }
}
