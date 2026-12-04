package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminPhotoDto;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.PhotoModerationRequest;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.PhotoStatusUpdateRequest;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.domain.service.feed.PhotoFeedPublisher;
import website.pelsmi11.bodasbackendcore.domain.service.feed.PhotoReadUrlService;
import website.pelsmi11.bodasbackendcore.domain.service.photo.PhotoThumbnailService;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Administrative operations for photo moderation and lifecycle.
 */
@Service
public class AdminPhotoService {

    private final PhotoRepository photoRepository;
    private final PhotoFeedPublisher photoFeedPublisher;
    private final website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository eventRepository;
    private final PhotoThumbnailService photoThumbnailService;
    private final PhotoReadUrlService photoReadUrlService;
    private final AdminAuditService audit;

    public AdminPhotoService(
            PhotoRepository photoRepository,
            PhotoFeedPublisher photoFeedPublisher,
            website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository eventRepository,
            PhotoThumbnailService photoThumbnailService,
            PhotoReadUrlService photoReadUrlService,
            AdminAuditService audit
    ) {
        this.photoRepository = photoRepository;
        this.photoFeedPublisher = photoFeedPublisher;
        this.eventRepository = eventRepository;
        this.photoThumbnailService = photoThumbnailService;
        this.photoReadUrlService = photoReadUrlService;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page<AdminPhotoDto> findByEvent(Integer eventId, ModerationStatus status, boolean includeDeleted, Pageable pageable) {
        if (!eventRepository.existsById(eventId)) {
            throw CustomErrorException.handlerCustomError("Event not found", HttpStatus.NOT_FOUND);
        }
        Page<Photo> page;
        if (status != null) {
            page = photoRepository.findByEventIdAndStatusAndDeletedAtIsNullOrderByUploadedAtDesc(eventId, status, pageable);
        } else if (includeDeleted) {
            page = photoRepository.findByEventIdOrderByUploadedAtDesc(eventId, pageable);
        } else {
            page = photoRepository.findByEventIdAndDeletedAtIsNullOrderByUploadedAtDesc(eventId, pageable);
        }
        return page.map(this::toDto);
    }

    @Transactional(readOnly = true)
    public Page<AdminPhotoDto> findPending(Pageable pageable) {
        return photoRepository.findByStatusAndDeletedAtIsNullOrderByUploadedAtDesc(ModerationStatus.PENDING, pageable)
                .map(this::toDto);
    }

    @Transactional(readOnly = true)
    public AdminPhotoDto findById(UUID id) {
        return toDto(photoRepository.findById(id).orElseThrow(AdminPhotoService::notFound));
    }

    @Transactional
    public AdminPhotoDto updateStatus(String adminSub, UUID photoId, PhotoStatusUpdateRequest request) {
        Photo photo = lockAll(List.of(photoId)).get(0);
        applyDecision(photo, request.getStatus(), adminSub, request.getReason());
        return toDto(photo);
    }

    @Transactional
    public List<AdminPhotoDto> moderate(String adminSub, PhotoModerationRequest request) {
        ModerationStatus target = request.getAction() == PhotoModerationRequest.ModerationAction.APPROVE
                ? ModerationStatus.APPROVED
                : ModerationStatus.REJECTED;
        List<Photo> photos = lockAll(request.getPhotoIds());
        photos.forEach(photo -> applyDecision(photo, target, adminSub, request.getReason()));
        return photos.stream().map(this::toDto).toList();
    }

    @Transactional
    public int softDelete(String adminSub, String ids) {
        if (ids == null || ids.isBlank()) {
            throw CustomErrorException.handlerCustomError("Parameter 'ids' is required", HttpStatus.BAD_REQUEST);
        }
        List<UUID> photoIds = parseIds(ids);
        if (photoIds.isEmpty()) {
            return 0;
        }
        List<Photo> photos = lockAll(photoIds).stream().filter(photo -> photo.getDeletedAt() == null).toList();
        OffsetDateTime now = OffsetDateTime.now();
        for (Photo photo : photos) {
            photo.setDeletedAt(now);
            audit.record(adminSub, AdminAction.PHOTO_DELETED, photo.getEvent().getId(), photo.getId().toString());
            if (photo.getStatus() == ModerationStatus.APPROVED) {
                photoFeedPublisher.publishRemovedPhoto(photo);
            }
        }
        return photos.size();
    }

    private List<Photo> lockAll(List<UUID> ids) {
        Set<UUID> distinctIds = new HashSet<>(ids);
        List<Photo> photos = photoRepository.findByIdInForUpdate(distinctIds);
        if (photos.size() != distinctIds.size()) {
            throw notFound();
        }
        return photos;
    }

    /** The photo must be row-locked. Repeating the current status changes nothing and publishes nothing. */
    private void applyDecision(Photo photo, ModerationStatus next, String adminSub, String reason) {
        if (photo.getDeletedAt() != null) {
            throw CustomErrorException.handlerCustomError("Photo was deleted", HttpStatus.CONFLICT);
        }
        ModerationStatus previous = photo.getStatus();
        if (previous == next) {
            return;
        }
        photo.setStatus(next);
        photo.setModeratedAt(OffsetDateTime.now());
        photo.setModeratedBy(adminSub);
        photo.setModerationDetails(buildDetails(reason, "admin-manual", previous));
        audit.record(adminSub, switch (next) {
            case APPROVED -> AdminAction.PHOTO_APPROVED;
            case REJECTED -> AdminAction.PHOTO_REJECTED;
            case PENDING -> AdminAction.PHOTO_REOPENED;
        }, photo.getEvent().getId(), photo.getId().toString());

        if (next == ModerationStatus.APPROVED) {
            photoThumbnailService.ensureThumbnail(photo);
            photoFeedPublisher.publishApprovedPhoto(photo);
        } else if (previous == ModerationStatus.APPROVED) {
            photoFeedPublisher.publishRemovedPhoto(photo);
        }
    }

    private static CustomErrorException notFound() {
        return CustomErrorException.handlerCustomError("Photo not found", HttpStatus.NOT_FOUND);
    }

    private List<UUID> parseIds(String ids) {
        try {
            return Arrays.stream(ids.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(UUID::fromString)
                    .toList();
        } catch (IllegalArgumentException ex) {
            throw CustomErrorException.handlerCustomError("Invalid UUID format in 'ids'", HttpStatus.BAD_REQUEST);
        }
    }

    private Map<String, Object> buildDetails(String reason, String source, ModerationStatus previous) {
        Map<String, Object> details = new HashMap<>();
        details.put("source", source);
        if (reason != null && !reason.isBlank()) {
            details.put("reason", reason);
        }
        if (previous != null) {
            details.put("previousStatus", previous.name());
        }
        return details;
    }

    private AdminPhotoDto toDto(Photo photo) {
        String imageUrl = photoReadUrlService.createReadUrl(photo.getS3Key());
        boolean hasThumbnail = photo.getThumbnailS3Key() != null;
        return new AdminPhotoDto(
                photo.getId(),
                photo.getS3Key(),
                photo.getStatus(),
                photo.getUser() != null ? photo.getUser().getName() : null,
                photo.getUser() != null ? photo.getUser().getCognitoId() : null,
                photo.getDevice() != null ? photo.getDevice().getGuestUuid() : null,
                photo.getEvent() != null ? photo.getEvent().getToken() : null,
                photo.getEvent() != null ? photo.getEvent().getId() : null,
                photo.getUploadedAt(),
                photo.getModeratedAt(),
                photo.getModeratedBy(),
                photo.getModerationDetails(),
                photo.getDeletedAt(),
                imageUrl,
                hasThumbnail ? photoReadUrlService.createReadUrl(photo.getThumbnailS3Key()) : imageUrl,
                hasThumbnail ? photo.getThumbnailWidth() : null,
                hasThumbnail ? photo.getThumbnailHeight() : null
        );
    }
}
