package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import website.pelsmi11.bodasbackendcore.TestDataFactory;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminPhotoDto;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.PhotoModerationRequest;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.PhotoStatusUpdateRequest;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.domain.service.feed.PhotoFeedPublisher;
import website.pelsmi11.bodasbackendcore.persistence.model.Event;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** Any ADMIN manages every event (spec 001, amended 2026-12). */
@ExtendWith(MockitoExtension.class)
class AdminPhotoServiceTest {

    private static final String SUB = TestDataFactory.TEST_ADMIN_SUB;
    private static final UUID PHOTO_ID = TestDataFactory.TEST_PHOTO_ID;
    private static final Pageable PAGEABLE = PageRequest.of(0, 20);

    @Mock
    private PhotoRepository photoRepository;
    @Mock
    private PhotoFeedPublisher photoFeedPublisher;
    @Mock
    private website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository eventRepository;
    @Mock
    private website.pelsmi11.bodasbackendcore.domain.service.photo.PhotoThumbnailService photoThumbnailService;
    @Mock
    private website.pelsmi11.bodasbackendcore.domain.service.feed.PhotoReadUrlService photoReadUrlService;

    @Mock
    private AdminAuditService audit;

    @InjectMocks
    private AdminPhotoService adminPhotoService;

    private Photo otherAdminsPhoto(ModerationStatus status) {
        Event event = TestDataFactory.event(1, TestDataFactory.TEST_EVENT_TOKEN, true);
        event.setAdminId("other-admin");
        return TestDataFactory.photo(PHOTO_ID, event, status);
    }

    @Test
    void findPending_coversEveryEvent() {
        when(photoRepository.findByStatusAndDeletedAtIsNullOrderByUploadedAtDesc(
                ModerationStatus.PENDING, PAGEABLE))
                .thenReturn(new PageImpl<>(List.of(otherAdminsPhoto(ModerationStatus.PENDING))));

        Page<AdminPhotoDto> result = adminPhotoService.findPending(PAGEABLE);
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void findById_owned_returns() {
        when(photoRepository.findById(PHOTO_ID)).thenReturn(Optional.of(otherAdminsPhoto(ModerationStatus.PENDING)));
        AdminPhotoDto dto = adminPhotoService.findById(PHOTO_ID);
        assertThat(dto.id()).isEqualTo(PHOTO_ID);
    }

    @Test
    void findById_withThumbnail_listsThumbnailAndKeepsOriginalForDetail() {
        Photo photo = otherAdminsPhoto(ModerationStatus.APPROVED);
        photo.setThumbnailS3Key("thumbnails/k.jpg");
        photo.setThumbnailWidth(1080);
        photo.setThumbnailHeight(720);
        when(photoRepository.findById(PHOTO_ID)).thenReturn(Optional.of(photo));
        when(photoReadUrlService.createReadUrl(photo.getS3Key())).thenReturn("https://s3/original");
        when(photoReadUrlService.createReadUrl("thumbnails/k.jpg")).thenReturn("https://s3/thumb");

        AdminPhotoDto dto = adminPhotoService.findById(PHOTO_ID);

        assertThat(dto.imageUrl()).isEqualTo("https://s3/original");
        assertThat(dto.thumbnailUrl()).isEqualTo("https://s3/thumb");
        assertThat(dto.thumbnailWidth()).isEqualTo(1080);
        assertThat(dto.thumbnailHeight()).isEqualTo(720);
    }

    @Test
    void findById_withoutThumbnail_fallsBackToOriginal() {
        Photo photo = otherAdminsPhoto(ModerationStatus.PENDING);
        when(photoRepository.findById(PHOTO_ID)).thenReturn(Optional.of(photo));
        when(photoReadUrlService.createReadUrl(photo.getS3Key())).thenReturn("https://s3/original");

        AdminPhotoDto dto = adminPhotoService.findById(PHOTO_ID);

        assertThat(dto.imageUrl()).isEqualTo("https://s3/original");
        assertThat(dto.thumbnailUrl()).isEqualTo("https://s3/original");
        assertThat(dto.thumbnailWidth()).isNull();
        assertThat(dto.thumbnailHeight()).isNull();
    }


    private void lock(Photo... photos) {
        when(photoRepository.findByIdInForUpdate(any())).thenReturn(List.of(photos));
    }

    private AdminPhotoDto update(ModerationStatus status) {
        PhotoStatusUpdateRequest request = new PhotoStatusUpdateRequest();
        request.setStatus(status);
        return adminPhotoService.updateStatus(SUB, PHOTO_ID, request);
    }

    @Test
    void updateStatus_approve_publishesAndAudits() {
        Photo photo = otherAdminsPhoto(ModerationStatus.PENDING);
        lock(photo);

        assertThat(update(ModerationStatus.APPROVED).status()).isEqualTo(ModerationStatus.APPROVED);

        verify(photoThumbnailService).ensureThumbnail(photo);
        verify(photoFeedPublisher).publishApprovedPhoto(photo);
        verify(audit).record(SUB, AdminAction.PHOTO_APPROVED, 1, PHOTO_ID.toString());
    }

    @Test
    void updateStatus_sameStatus_publishesNothing() {
        lock(otherAdminsPhoto(ModerationStatus.APPROVED));

        update(ModerationStatus.APPROVED);

        verifyNoInteractions(photoFeedPublisher, audit);
    }

    @Test
    void updateStatus_rejectApproved_removesFromWalls() {
        Photo photo = otherAdminsPhoto(ModerationStatus.APPROVED);
        lock(photo);

        update(ModerationStatus.REJECTED);

        verify(photoFeedPublisher).publishRemovedPhoto(photo);
        verify(photoFeedPublisher, never()).publishApprovedPhoto(any());
    }

    @Test
    void updateStatus_rejectPending_publishesNothing() {
        lock(otherAdminsPhoto(ModerationStatus.PENDING));

        update(ModerationStatus.REJECTED);

        verifyNoInteractions(photoFeedPublisher);
    }

    @Test
    void updateStatus_deletedPhoto_returns409() {
        Photo photo = otherAdminsPhoto(ModerationStatus.PENDING);
        photo.setDeletedAt(java.time.OffsetDateTime.now());
        lock(photo);

        assertThatThrownBy(() -> update(ModerationStatus.APPROVED))
                .isInstanceOf(CustomErrorException.class)
                .hasMessageContaining("deleted");
        verifyNoInteractions(photoFeedPublisher);
    }

    @Test
    void moderate_missingPhoto_returns404() {
        lock();
        PhotoModerationRequest request = new PhotoModerationRequest();
        request.setPhotoIds(List.of(PHOTO_ID));
        request.setAction(PhotoModerationRequest.ModerationAction.APPROVE);

        assertThatThrownBy(() -> adminPhotoService.moderate(SUB, request))
                .isInstanceOf(CustomErrorException.class)
                .hasMessageContaining("Photo not found");
    }

    @Test
    void moderate_repeatedIds_decidesOnce() {
        Photo photo = otherAdminsPhoto(ModerationStatus.PENDING);
        lock(photo);
        PhotoModerationRequest request = new PhotoModerationRequest();
        request.setPhotoIds(List.of(PHOTO_ID, PHOTO_ID));
        request.setAction(PhotoModerationRequest.ModerationAction.APPROVE);

        assertThat(adminPhotoService.moderate(SUB, request)).hasSize(1);
        verify(photoFeedPublisher, times(1)).publishApprovedPhoto(photo);
    }

    @Test
    void softDelete_approved_removesFromWalls_onlyOnce() {
        Photo photo = otherAdminsPhoto(ModerationStatus.APPROVED);
        lock(photo);

        assertThat(adminPhotoService.softDelete(SUB, PHOTO_ID.toString())).isEqualTo(1);
        assertThat(adminPhotoService.softDelete(SUB, PHOTO_ID.toString())).isZero();

        verify(photoFeedPublisher, times(1)).publishRemovedPhoto(photo);
        verify(audit, times(1)).record(SUB, AdminAction.PHOTO_DELETED, 1, PHOTO_ID.toString());
    }
}
