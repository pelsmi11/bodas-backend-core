package website.pelsmi11.bodasbackendcore.domain.dto;

import java.util.List;

/**
 * The newest approved photos of an event, capped by the feed limit, and how many approved photos it has in all.
 */
public record EventFeedDto(List<PhotoFeedDto> photos, long total) {
}
