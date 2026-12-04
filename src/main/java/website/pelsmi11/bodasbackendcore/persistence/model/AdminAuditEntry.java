package website.pelsmi11.bodasbackendcore.persistence.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "admin_audit_log")
public class AdminAuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "admin_sub", nullable = false)
    private String adminSub;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 40)
    private AdminAction action;

    @Column(name = "event_id")
    private Integer eventId;

    @Column(name = "target")
    private String target;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public AdminAuditEntry(String adminSub, AdminAction action, Integer eventId, String target) {
        this.adminSub = adminSub;
        this.action = action;
        this.eventId = eventId;
        this.target = target;
        this.createdAt = OffsetDateTime.now();
    }
}
