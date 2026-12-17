package website.pelsmi11.bodasbackendcore.persistence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import website.pelsmi11.bodasbackendcore.persistence.model.Event;
import website.pelsmi11.bodasbackendcore.persistence.model.EventStatus;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;

import java.util.Optional;

public interface EventRepository extends JpaRepository<Event, Integer> {

    Optional<Event> findFirstByToken(String token);

    boolean existsByToken(String token);

    Page<Event> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /**
     * Admin list: events with photos still waiting for moderation first, then newest.
     * {@code search} matches the name, {@code code} the access code; empty strings match all.
     */
    @Query(value = """
            select e from Event e
            where (:status is null or e.status = :status)
              and (lower(e.name) like lower(concat('%', :search, '%'))
                   or lower(e.token) like lower(concat('%', :code, '%')))
            order by case when exists (
                select 1 from Photo p where p.event = e and p.status = :waiting and p.deletedAt is null
            ) then 0 else 1 end, e.createdAt desc
            """,
            countQuery = """
            select count(e) from Event e
            where (:status is null or e.status = :status)
              and (lower(e.name) like lower(concat('%', :search, '%'))
                   or lower(e.token) like lower(concat('%', :code, '%')))
            """)
    Page<Event> findForAdmin(@Param("search") String search, @Param("code") String code, @Param("status") EventStatus status,
                             @Param("waiting") ModerationStatus waiting, Pageable pageable);
}
