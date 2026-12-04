package website.pelsmi11.bodasbackendcore.domain.service.feed;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import website.pelsmi11.bodasbackendcore.domain.dto.PhotoFeedEvent;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;

/**
 * Publishes approved photo events to the Redis pub/sub channel consumed by
 * the live SSE feed. Shared by webhook-driven and admin-driven moderation.
 */
@Component
public class PhotoFeedPublisher {

    public static final String FEED_CHANNEL_PREFIX = "event-feed:";
    public static final String REMOVED_CHANNEL_PREFIX = "event-removed:";

    private final PhotoFeedMapper photoFeedMapper;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    public PhotoFeedPublisher(
            PhotoFeedMapper photoFeedMapper,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher
    ) {
        this.photoFeedMapper = photoFeedMapper;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Queues an APPROVED photo for the event feed channel; sent only if the caller's transaction
     * commits, and never sent when called outside a transaction.
     */
    public void publishApprovedPhoto(Photo photo) {
        try {
            PhotoFeedEvent payload = photoFeedMapper.toInternalEvent(photo);
            String jsonMessage = objectMapper.writeValueAsString(payload);
            String channel = FEED_CHANNEL_PREFIX + photo.getEvent().getToken();
            eventPublisher.publishEvent(new FeedMessage(channel, jsonMessage));
        } catch (JsonProcessingException exception) {
            throw CustomErrorException.handlerCustomError("Failed to serialize feed event", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /** Queues the removal of a photo from open walls; same commit semantics as approval. */
    public void publishRemovedPhoto(Photo photo) {
        eventPublisher.publishEvent(new FeedMessage(
                REMOVED_CHANNEL_PREFIX + photo.getEvent().getToken(), photo.getId().toString()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(FeedMessage message) {
        redisTemplate.convertAndSend(message.channel(), message.body());
    }

    /** Serialized inside the transaction so no lazy association is read after commit. */
    public record FeedMessage(String channel, String body) {
    }
}
