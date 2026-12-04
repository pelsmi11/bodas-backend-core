package website.pelsmi11.bodasbackendcore.domain.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import website.pelsmi11.bodasbackendcore.TestDataFactory;
import website.pelsmi11.bodasbackendcore.domain.dto.ModerationWebhookRequest;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.domain.service.feed.PhotoFeedPublisher;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ModerationServiceTest {

    @Mock
    private PhotoRepository photoRepository;
    @Mock
    private PhotoFeedPublisher photoFeedPublisher;
    @Mock
    private website.pelsmi11.bodasbackendcore.domain.service.photo.PhotoThumbnailService photoThumbnailService;

    @InjectMocks
    private ModerationService moderationService;

    @Test
    void processModerationResult_approvedWithReason_setsStatusAndPublishes() {
        Photo photo = TestDataFactory.photo();
        when(photoRepository.findByS3KeyForUpdate(photo.getS3Key())).thenReturn(Optional.of(photo));
        when(photoRepository.save(any(Photo.class))).thenAnswer(inv -> inv.getArgument(0));

        moderationService.processModerationResult(
                new ModerationWebhookRequest(photo.getS3Key(), true, "inappropriate content"));

        assertThat(photo.getStatus()).isEqualTo(ModerationStatus.APPROVED);
        assertThat(photo.getModerationDetails()).containsEntry("reason", "inappropriate content");
        assertThat(photo.getModerationDetails()).containsEntry("source", "lambda-webhook");
        verify(photoThumbnailService).ensureThumbnail(photo);
        verify(photoFeedPublisher).publishApprovedPhoto(photo);
    }

    @Test
    void processModerationResult_rejected_doesNotPublish() {
        Photo photo = TestDataFactory.photo();
        when(photoRepository.findByS3KeyForUpdate(photo.getS3Key())).thenReturn(Optional.of(photo));
        when(photoRepository.save(any(Photo.class))).thenAnswer(inv -> inv.getArgument(0));

        moderationService.processModerationResult(
                new ModerationWebhookRequest(photo.getS3Key(), false, "rejected reason"));

        assertThat(photo.getStatus()).isEqualTo(ModerationStatus.REJECTED);
        verify(photoFeedPublisher, never()).publishApprovedPhoto(any());
        verify(photoThumbnailService, never()).ensureThumbnail(any());
    }

    @Test
    void processModerationResult_blankReason_doesNotSetDetails() {
        Photo photo = TestDataFactory.photo();
        when(photoRepository.findByS3KeyForUpdate(photo.getS3Key())).thenReturn(Optional.of(photo));
        when(photoRepository.save(any(Photo.class))).thenAnswer(inv -> inv.getArgument(0));

        moderationService.processModerationResult(
                new ModerationWebhookRequest(photo.getS3Key(), true, "  "));

        assertThat(photo.getStatus()).isEqualTo(ModerationStatus.APPROVED);
        assertThat(photo.getModerationDetails()).isNull();
    }

    @Test
    void processModerationResult_nullReason_doesNotSetDetails() {
        Photo photo = TestDataFactory.photo();
        when(photoRepository.findByS3KeyForUpdate(photo.getS3Key())).thenReturn(Optional.of(photo));
        when(photoRepository.save(any(Photo.class))).thenAnswer(inv -> inv.getArgument(0));

        moderationService.processModerationResult(
                new ModerationWebhookRequest(photo.getS3Key(), true, null));

        assertThat(photo.getStatus()).isEqualTo(ModerationStatus.APPROVED);
        assertThat(photo.getModerationDetails()).isNull();
    }

    @Test
    void processModerationResult_photoNotFound_throws404() {
        when(photoRepository.findByS3KeyForUpdate("missing-key")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> moderationService.processModerationResult(
                new ModerationWebhookRequest("missing-key", true, null)))
                .isInstanceOf(CustomErrorException.class)
                .hasMessage("Photo not found");

        verify(photoFeedPublisher, never()).publishApprovedPhoto(any());
    }

    @Test
    void processModerationResult_alreadyDecided_isIgnored() {
        Photo photo = TestDataFactory.photo();
        photo.setStatus(ModerationStatus.REJECTED);
        when(photoRepository.findByS3KeyForUpdate(photo.getS3Key())).thenReturn(Optional.of(photo));

        moderationService.processModerationResult(new ModerationWebhookRequest(photo.getS3Key(), true, "ok"));

        assertThat(photo.getStatus()).isEqualTo(ModerationStatus.REJECTED);
        verify(photoRepository, never()).save(any());
        verifyNoInteractions(photoFeedPublisher, photoThumbnailService);
    }

    @Test
    void processModerationResult_deletedPhoto_isIgnored() {
        Photo photo = TestDataFactory.photo();
        photo.setDeletedAt(java.time.OffsetDateTime.now());
        when(photoRepository.findByS3KeyForUpdate(photo.getS3Key())).thenReturn(Optional.of(photo));

        moderationService.processModerationResult(new ModerationWebhookRequest(photo.getS3Key(), true, "ok"));

        assertThat(photo.getStatus()).isEqualTo(ModerationStatus.PENDING);
        verifyNoInteractions(photoFeedPublisher, photoThumbnailService);
    }
}
