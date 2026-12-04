package website.pelsmi11.bodasbackendcore.persistence.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A device that may not upload to one specific event. */
@Getter
@NoArgsConstructor
@Entity
@Table(name = "event_device_blocks")
public class EventDeviceBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Integer eventId;

    @Column(name = "guest_uuid", nullable = false)
    private UUID guestUuid;

    @Column(name = "blocked_by", nullable = false)
    private String blockedBy;

    @Column(name = "blocked_at", nullable = false)
    private OffsetDateTime blockedAt;
}
