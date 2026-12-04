package website.pelsmi11.bodasbackendcore.persistence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;

import jakarta.persistence.LockModeType;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PhotoRepository extends JpaRepository<Photo, UUID> {

    Optional<Photo> findFirstByS3Key(String s3Key);

    /** Row-locked read so an AI verdict cannot overwrite a concurrent admin decision. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Photo p WHERE p.s3Key = :s3Key")
    Optional<Photo> findByS3KeyForUpdate(@Param("s3Key") String s3Key);

    List<Photo> findByEventTokenAndStatusAndDeletedAtIsNullOrderByUploadedAtDesc(
            String eventToken,
            ModerationStatus status,
            Pageable pageable
    );

    @Modifying
    @Query(value = """
            INSERT INTO photos (id, event_id, user_id, device_uuid, s3_key, status)
            VALUES (:id, :eventId, :userId, :deviceUuid, :s3Key, 'PENDING'::moderation_status)
            ON CONFLICT (s3_key) DO NOTHING
            """, nativeQuery = true)
    int insertPendingIfAbsent(
            @Param("id") UUID id,
            @Param("eventId") Integer eventId,
            @Param("userId") Integer userId,
            @Param("deviceUuid") UUID deviceUuid,
            @Param("s3Key") String s3Key
    );

    Page<Photo> findByEventIdAndDeletedAtIsNullOrderByUploadedAtDesc(Integer eventId, Pageable pageable);

    Page<Photo> findByEventIdOrderByUploadedAtDesc(Integer eventId, Pageable pageable);

    Page<Photo> findByEventIdAndStatusAndDeletedAtIsNullOrderByUploadedAtDesc(Integer eventId, ModerationStatus status, Pageable pageable);

    Page<Photo> findByStatusAndDeletedAtIsNullOrderByUploadedAtDesc(ModerationStatus status, Pageable pageable);

    long countByEventIdAndDeletedAtIsNull(Integer eventId);

    long countByEventIdAndStatusAndDeletedAtIsNull(Integer eventId, ModerationStatus status);

    long countByEventIdAndDeletedAtIsNotNull(Integer eventId);

    /** Row-locked so concurrent admins and the AI verdict cannot overwrite each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Photo p WHERE p.id IN :ids ORDER BY p.id")
    List<Photo> findByIdInForUpdate(@Param("ids") java.util.Collection<UUID> ids);

    @Query("""
            SELECT p.s3Key FROM Photo p
            WHERE p.event.id = :eventId AND p.status = :status AND p.deletedAt IS NULL
            ORDER BY p.uploadedAt
            """)
    List<String> findS3Keys(@Param("eventId") Integer eventId, @Param("status") ModerationStatus status);

    @Query(value = """
            SELECT date_trunc('hour', uploaded_at) AS hour, COUNT(*) AS uploads
            FROM photos
            WHERE event_id = :eventId AND deleted_at IS NULL
            GROUP BY 1 ORDER BY 1
            """, nativeQuery = true)
    List<UploadsPerHour> countUploadsPerHour(@Param("eventId") Integer eventId);

    interface UploadsPerHour {
        java.time.Instant getHour();

        long getUploads();
    }

    /** Events where the device uploaded photos (participation reconciliation). */
    @org.springframework.data.jpa.repository.Query(
            "SELECT DISTINCT p.event.id FROM Photo p WHERE p.device.guestUuid = :guestUuid AND p.deletedAt IS NULL")
    List<Integer> findDistinctEventIdsByDeviceUuid(@Param("guestUuid") UUID guestUuid);

    /** T2 transfer: re-point anonymous photos to the account user. */
    @Modifying
    @Query("UPDATE Photo p SET p.user.id = :toUserId WHERE p.user.id = :fromUserId")
    int transferPhotosBetweenUsers(@Param("fromUserId") Integer fromUserId, @Param("toUserId") Integer toUserId);

}
