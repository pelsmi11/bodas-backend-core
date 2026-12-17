package website.pelsmi11.bodasbackendcore.persistence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AuditEntryDto;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAuditEntry;

public interface AdminAuditRepository extends JpaRepository<AdminAuditEntry, Long> {

    @Query(value = """
            SELECT new website.pelsmi11.bodasbackendcore.domain.dto.admin.AuditEntryDto(
                a.id, a.adminSub, u.email, a.action, a.eventId, e.name, a.target, a.createdAt)
            FROM AdminAuditEntry a
            LEFT JOIN User u ON u.cognitoId = a.adminSub
            LEFT JOIN Event e ON e.id = a.eventId
            WHERE (:eventId IS NULL OR a.eventId = :eventId)
              AND (:adminSub IS NULL OR a.adminSub = :adminSub)
            ORDER BY a.createdAt DESC, a.id DESC
            """,
            countQuery = """
            SELECT COUNT(a) FROM AdminAuditEntry a
            WHERE (:eventId IS NULL OR a.eventId = :eventId)
              AND (:adminSub IS NULL OR a.adminSub = :adminSub)
            """)
    Page<AuditEntryDto> search(@Param("eventId") Integer eventId, @Param("adminSub") String adminSub, Pageable pageable);
}
