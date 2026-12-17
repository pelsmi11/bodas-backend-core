package website.pelsmi11.bodasbackendcore.persistence.repository;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import website.pelsmi11.bodasbackendcore.domain.service.admin.AdminAuditService;
import website.pelsmi11.bodasbackendcore.domain.service.session.SessionBootstrapService;
import website.pelsmi11.bodasbackendcore.persistence.model.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the admin panel queries against a real PostgreSQL with every Flyway migration applied. */
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=validate"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SessionBootstrapService.class, AdminAuditService.class})
class AdminPanelIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private EventRepository events;
    @Autowired
    private UserRepository users;
    @Autowired
    private UserDeviceRepository devices;
    @Autowired
    private PhotoRepository photos;
    @Autowired
    private EventParticipantRepository participants;
    @Autowired
    private EventDeviceBlockRepository blocks;
    @Autowired
    private AdminAuditService audit;
    @Autowired
    private SessionBootstrapService bootstrap;
    @Autowired
    private EntityManager entityManager;

    private Event event;
    private Event otherEvent;
    private User anonymous;
    private UserDevice device;

    @BeforeEach
    void seed() {
        event = saveEvent("one");
        otherEvent = saveEvent("two");
        anonymous = users.save(new User());
        device = new UserDevice();
        device.setGuestUuid(UUID.randomUUID());
        device.setUser(anonymous);
        device.setLastActive(OffsetDateTime.now());
        device = devices.save(device);
        savePhoto("k1", ModerationStatus.APPROVED, null);
        savePhoto("k2", ModerationStatus.APPROVED, OffsetDateTime.now());
        participants.upsertParticipant(event.getId(), anonymous.getId());
        participants.upsertParticipant(otherEvent.getId(), anonymous.getId());
        reload();
    }

    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }

    private Event saveEvent(String token) {
        Event saved = new Event();
        saved.setName("Boda " + token);
        saved.setToken(token);
        saved.setAdminId("creator-" + token);
        return events.save(saved);
    }

    private Photo savePhoto(String key, ModerationStatus status, OffsetDateTime deletedAt) {
        Photo photo = new Photo();
        photo.setEvent(event);
        photo.setUser(anonymous);
        photo.setDevice(device);
        photo.setS3Key(key);
        photo.setStatus(status);
        photo.setUploadedAt(OffsetDateTime.now());
        photo.setDeletedAt(deletedAt);
        return photos.save(photo);
    }

    @Test
    void adminListShowsEventsWithUnmoderatedPhotosFirst() {
        Event waiting = saveEvent("waiting");
        waiting.setToken("qwe-rtyu-iop");
        events.save(waiting);
        Photo stuck = savePhoto("k3", ModerationStatus.PENDING, null);
        stuck.setEvent(waiting);
        photos.save(stuck);
        reload();

        var all = events.findForAdmin("", "", null, ModerationStatus.PENDING, PageRequest.of(0, 10));
        var searched = events.findForAdmin("BODA T", "BODA T", EventStatus.ACTIVE, ModerationStatus.PENDING, PageRequest.of(0, 10));
        var byCode = events.findForAdmin("QWERTYUIOP", "qwe-rtyu-iop", null, ModerationStatus.PENDING, PageRequest.of(0, 10));

        assertThat(all.getContent()).extracting(Event::getToken).first().isEqualTo("qwe-rtyu-iop");
        assertThat(all.getTotalElements()).isEqualTo(3);
        assertThat(searched.getContent()).extracting(Event::getToken).containsExactly("two");
        assertThat(byCode.getContent()).extracting(Event::getName).containsExactly("Boda waiting");
    }

    @Test
    void anonymousGuestIsListedAndBlockedInOneEventOnly() {
        UUID uuid = device.getGuestUuid();
        var listed = devices.findEventDevices(event.getId(), PageRequest.of(0, 1));
        assertThat(listed.getTotalElements()).isEqualTo(1);
        assertThat(listed.getContent().get(0).photoCount()).isEqualTo(1);
        assertThat(listed.getContent().get(0).blockedAt()).isNull();
        assertThat(devices.countEventDevices(event.getId(), List.of(uuid, UUID.randomUUID()))).isEqualTo(1);

        assertThat(blocks.block(event.getId(), uuid, "admin")).isEqualTo(1);
        assertThat(blocks.block(event.getId(), uuid, "admin")).isZero();

        assertThat(blocks.existsByEventIdAndGuestUuid(event.getId(), uuid)).isTrue();
        assertThat(blocks.existsByEventIdAndGuestUuid(otherEvent.getId(), uuid)).isFalse();
        assertThat(devices.findEventDevices(event.getId(), PageRequest.of(0, 5)).getContent().get(0).blockedAt()).isNotNull();
        assertThat(blocks.unblock(event.getId(), uuid)).isEqualTo(1);
    }

    @Test
    void photoQueriesIgnoreDeleted() {
        assertThat(photos.findS3Keys(event.getId(), ModerationStatus.APPROVED)).containsExactly("k1");
        assertThat(photos.countByEventIdAndDeletedAtIsNull(event.getId())).isEqualTo(1);
        var hours = photos.countUploadsPerHour(event.getId());
        assertThat(hours).hasSize(1);
        assertThat(hours.get(0).getUploads()).isEqualTo(1);
        assertThat(hours.get(0).getHour()).isNotNull();
        var ids = photos.findAll().stream().map(Photo::getId).toList();
        assertThat(photos.findByIdInForUpdate(ids)).hasSize(2);
    }

    @Test
    void participantQueriesAcceptNullRole() {
        assertThat(users.findParticipants(null, PageRequest.of(0, 5)).getContent()).hasSize(1);
        assertThat(users.searchParticipants("nobody", null, PageRequest.of(0, 5)).getContent()).isEmpty();
    }

    @Test
    void auditIsListedWithAndWithoutEventFilter() {
        audit.record("admin-sub", AdminAction.EVENT_UPDATED, event.getId(), "x");
        audit.record("admin-sub", AdminAction.ADMIN_GRANTED, null, "a@example.com");
        audit.record("other-sub", AdminAction.EVENT_UPDATED, event.getId(), "y");

        assertThat(audit.search(null, null, PageRequest.of(0, 1)).getTotalElements()).isEqualTo(3);
        assertThat(audit.search(event.getId(), null, PageRequest.of(0, 5)).getContent())
                .hasSize(2).allSatisfy(entry -> assertThat(entry.eventName()).isEqualTo("Boda one"));
        assertThat(audit.search(event.getId(), "admin-sub", PageRequest.of(0, 5)).getContent())
                .singleElement().extracting("adminSub").isEqualTo("admin-sub");
        assertThat(audit.search(null, " ", PageRequest.of(0, 5)).getTotalElements()).isEqualTo(3);
    }

    @Test
    void anonymousParticipantMergesIntoExistingAccountOnLogin() {
        User account = new User();
        account.setCognitoId("sub-1");
        users.save(account);
        reload();

        bootstrap.reconcile("sub-1", false, "a@example.com", device.getGuestUuid(), null);
        reload();

        assertThat(users.findById(anonymous.getId())).isEmpty();
        assertThat(participants.findByUserId(account.getId())).hasSize(2);
        assertThat(photos.findFirstByS3Key("k1").orElseThrow().getUser().getId()).isEqualTo(account.getId());
    }

    @Test
    void adminSessionListsEveryEvent() {
        var session = bootstrap.reconcile("new-admin", true, null, UUID.randomUUID(), null);
        assertThat(session.getEvents()).hasSize(2);
    }
}
