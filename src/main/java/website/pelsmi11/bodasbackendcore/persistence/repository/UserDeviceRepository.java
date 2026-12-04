package website.pelsmi11.bodasbackendcore.persistence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.EventDeviceDto;
import website.pelsmi11.bodasbackendcore.persistence.model.UserDevice;

import java.util.Collection;
import java.util.UUID;

public interface UserDeviceRepository extends JpaRepository<UserDevice, UUID> {

    Page<UserDevice> findByUserIdOrderByLastActiveDesc(Integer userId, Pageable pageable);

    @Query(value = """
            SELECT new website.pelsmi11.bodasbackendcore.domain.dto.admin.EventDeviceDto(
                d.guestUuid, u.id, u.name, u.email, d.lastActive,
                (SELECT COUNT(p) FROM Photo p
                 WHERE p.device = d AND p.event.id = :eventId AND p.deletedAt IS NULL),
                b.blockedAt)
            FROM UserDevice d
            JOIN d.user u
            JOIN EventParticipant ep ON ep.userId = u.id AND ep.eventId = :eventId
            LEFT JOIN EventDeviceBlock b ON b.guestUuid = d.guestUuid AND b.eventId = :eventId
            ORDER BY d.lastActive DESC, d.guestUuid
            """,
            countQuery = """
            SELECT COUNT(d) FROM UserDevice d
            JOIN EventParticipant ep ON ep.userId = d.user.id AND ep.eventId = :eventId
            """)
    Page<EventDeviceDto> findEventDevices(@Param("eventId") Integer eventId, Pageable pageable);

    @Query("""
            SELECT COUNT(d) FROM UserDevice d
            JOIN EventParticipant ep ON ep.userId = d.user.id AND ep.eventId = :eventId
            WHERE d.guestUuid IN :guestUuids
            """)
    long countEventDevices(@Param("eventId") Integer eventId, @Param("guestUuids") Collection<UUID> guestUuids);
}
