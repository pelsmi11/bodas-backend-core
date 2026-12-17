package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.EventCreateRequest;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.EventPhotoStatsDto;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.EventResponse;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.EventTokenRegenerateResponse;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.EventUpdateRequest;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.UploadsPerHourDto;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.persistence.model.Event;
import website.pelsmi11.bodasbackendcore.persistence.model.EventStatus;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;

import java.util.List;

/**
 * Administrative operations for event lifecycle management.
 */
@Service
public class AdminEventService {

    private final EventRepository eventRepository;
    private final PhotoRepository photoRepository;
    private final EventTokenGenerator tokenGenerator;
    private final AdminAuditService audit;

    public AdminEventService(
            EventRepository eventRepository,
            PhotoRepository photoRepository,
            EventTokenGenerator tokenGenerator,
            AdminAuditService audit
    ) {
        this.eventRepository = eventRepository;
        this.photoRepository = photoRepository;
        this.tokenGenerator = tokenGenerator;
        this.audit = audit;
    }

    @Transactional
    public EventResponse create(EventCreateRequest request, String adminSub) {
        Event event = new Event();
        event.setName(request.getName());
        event.setToken(tokenGenerator.generateUniqueToken());
        // Created-by only: every admin manages every event. Always derives from the authenticated JWT sub; any
        // browser-supplied adminId is ignored (FR-013).
        event.setAdminId(adminSub);
        event.setEventDate(request.getEventDate());
        event.setDescription(request.getDescription());
        event.setStatus(EventStatus.ACTIVE);
        event.setIsActive(true);

        Event saved = eventRepository.save(event);
        audit.record(adminSub, AdminAction.EVENT_CREATED, saved.getId(), saved.getName());
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public Page<EventResponse> findAll(String search, EventStatus status, Pageable pageable) {
        String text = search == null ? "" : search.trim();
        Page<Event> page = eventRepository.findForAdmin(
                text, EventTokenGenerator.normalize(text), status, ModerationStatus.PENDING, pageable);
        return page.map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public EventResponse findById(Integer id) {
        return toResponse(requireEvent(id));
    }

    @Transactional
    public EventResponse update(String adminSub, Integer id, EventUpdateRequest request) {
        Event event = requireEvent(id);
        if (request.getName() != null) event.setName(request.getName());
        if (request.getEventDate() != null) event.setEventDate(request.getEventDate());
        if (request.getDescription() != null) event.setDescription(request.getDescription());
        if (request.getStatus() != null) event.setStatus(parseStatus(request.getStatus()));
        Event saved = eventRepository.save(event);
        audit.record(adminSub, AdminAction.EVENT_UPDATED, id, saved.getName());
        return toResponse(saved);
    }

    @Transactional
    public EventTokenRegenerateResponse regenerateToken(String adminSub, Integer id) {
        Event event = requireEvent(id);
        event.setToken(tokenGenerator.generateUniqueToken());
        eventRepository.save(event);
        audit.record(adminSub, AdminAction.EVENT_TOKEN_REGENERATED, id, event.getName());
        return new EventTokenRegenerateResponse(event.getToken());
    }

    @Transactional
    public EventResponse setActive(String adminSub, Integer id, boolean active) {
        Event event = requireEvent(id);
        event.setIsActive(active);
        if (!active) {
            event.setStatus(EventStatus.ARCHIVED);
        } else if (event.getStatus() == EventStatus.ARCHIVED) {
            event.setStatus(EventStatus.ACTIVE);
        }
        Event saved = eventRepository.save(event);
        audit.record(adminSub, active ? AdminAction.EVENT_ACTIVATED : AdminAction.EVENT_DEACTIVATED, id, saved.getName());
        return toResponse(saved);
    }

    @Transactional
    public void delete(String adminSub, Integer id) {
        Event event = requireEvent(id);
        event.setIsActive(false);
        event.setStatus(EventStatus.ARCHIVED);
        eventRepository.save(event);
        audit.record(adminSub, AdminAction.EVENT_ARCHIVED, id, event.getName());
    }

    @Transactional(readOnly = true)
    public EventPhotoStatsDto getStats(Integer eventId) {
        Event event = requireEvent(eventId);
        return new EventPhotoStatsDto(
                photoRepository.countByEventIdAndDeletedAtIsNull(event.getId()),
                photoRepository.countByEventIdAndStatusAndDeletedAtIsNull(event.getId(), ModerationStatus.PENDING),
                photoRepository.countByEventIdAndStatusAndDeletedAtIsNull(event.getId(), ModerationStatus.APPROVED),
                photoRepository.countByEventIdAndStatusAndDeletedAtIsNull(event.getId(), ModerationStatus.REJECTED),
                photoRepository.countByEventIdAndDeletedAtIsNotNull(event.getId()));
    }

    /** Hours (UTC) that had uploads, oldest first. */
    @Transactional(readOnly = true)
    public List<UploadsPerHourDto> getUploadsPerHour(Integer eventId) {
        requireEvent(eventId);
        return photoRepository.countUploadsPerHour(eventId).stream()
                .map(row -> new UploadsPerHourDto(row.getHour(), row.getUploads()))
                .toList();
    }

    private Event requireEvent(Integer id) {
        return eventRepository.findById(id)
                .orElseThrow(() -> CustomErrorException.handlerCustomError("Event not found", HttpStatus.NOT_FOUND));
    }

    private EventResponse toResponse(Event event) {
        // shortcut: three counts per listed event (60 small queries for a page of 20); group them if the list grows.
        long photoCount = photoRepository.countByEventIdAndDeletedAtIsNull(event.getId());
        long pendingCount = photoRepository.countByEventIdAndStatusAndDeletedAtIsNull(event.getId(), ModerationStatus.PENDING);
        long rejectedCount = photoRepository.countByEventIdAndStatusAndDeletedAtIsNull(event.getId(), ModerationStatus.REJECTED);
        return new EventResponse(
                event.getId(),
                event.getName(),
                event.getToken(),
                event.getAdminId(),
                event.getEventDate(),
                event.getDescription(),
                event.getStatus(),
                event.getIsActive(),
                event.getCreatedAt(),
                event.getUpdatedAt(),
                photoCount,
                pendingCount,
                rejectedCount
        );
    }

    private EventStatus parseStatus(String status) {
        try {
            return EventStatus.valueOf(status.toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw CustomErrorException.handlerCustomError("Invalid event status: " + status, HttpStatus.BAD_REQUEST);
        }
    }
}
