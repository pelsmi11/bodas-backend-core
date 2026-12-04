package website.pelsmi11.bodasbackendcore.persistence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import website.pelsmi11.bodasbackendcore.persistence.model.EventDeviceBlock;

import java.util.UUID;

public interface EventDeviceBlockRepository extends JpaRepository<EventDeviceBlock, Long> {

    boolean existsByEventIdAndGuestUuid(Integer eventId, UUID guestUuid);

    /** Returns 0 when the device was already blocked in the event. */
    @Modifying
    @Query(value = """
            INSERT INTO event_device_blocks (event_id, guest_uuid, blocked_by)
            VALUES (:eventId, :guestUuid, :blockedBy)
            ON CONFLICT (event_id, guest_uuid) DO NOTHING
            """, nativeQuery = true)
    int block(@Param("eventId") Integer eventId, @Param("guestUuid") UUID guestUuid, @Param("blockedBy") String blockedBy);

    @Modifying
    @Query("DELETE FROM EventDeviceBlock b WHERE b.eventId = :eventId AND b.guestUuid = :guestUuid")
    int unblock(@Param("eventId") Integer eventId, @Param("guestUuid") UUID guestUuid);
}
