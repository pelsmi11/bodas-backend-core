package website.pelsmi11.bodasbackendcore.domain.service.feed;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import website.pelsmi11.bodasbackendcore.domain.dto.EventFeedDto;
import website.pelsmi11.bodasbackendcore.domain.dto.PublicEventDto;
import website.pelsmi11.bodasbackendcore.domain.service.photo.EventResolver;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;

/**
 * Provides approved photo feed data for event screens.
 */
@Service
public class EventFeedService {

    private final PhotoRepository photoRepository;
    private final EventResolver eventResolver;
    private final PhotoFeedMapper photoFeedMapper;
    private final int feedLimit;

    public EventFeedService(
            PhotoRepository photoRepository,
            EventResolver eventResolver,
            PhotoFeedMapper photoFeedMapper,
            @Value("${app.photos.feed-limit:120}") int feedLimit
    ) {
        this.photoRepository = photoRepository;
        this.eventResolver = eventResolver;
        this.photoFeedMapper = photoFeedMapper;
        this.feedLimit = feedLimit;
    }

    public PublicEventDto getEventDetails(String eventToken) {
        var event = eventResolver.findActiveEvent(eventToken);
        return new PublicEventDto(
                event.getToken(),
                event.getName(),
                event.getEventDate(),
                event.getDescription()
        );
    }

    /**
     * Returns the newest approved photos of an event, newest first, with the count of all approved photos:
     * the wall shows that count, and the list stops at the feed limit.
     */
    public EventFeedDto getApprovedFeed(String eventToken) {
        var event = eventResolver.findActiveEvent(eventToken);
        var photos = photoRepository.findByEventTokenAndStatusAndDeletedAtIsNullOrderByUploadedAtDesc(
                        event.getToken(),
                        ModerationStatus.APPROVED,
                        PageRequest.of(0, feedLimit)
                )
                .stream()
                .map(photoFeedMapper::toPublicDto)
                .toList();
        long total = photoRepository.countByEventIdAndStatusAndDeletedAtIsNull(event.getId(), ModerationStatus.APPROVED);
        return new EventFeedDto(photos, total);
    }
}
