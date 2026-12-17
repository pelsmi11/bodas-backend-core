package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AuditEntryDto;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAuditEntry;
import website.pelsmi11.bodasbackendcore.persistence.repository.AdminAuditRepository;

/** Who did what: entries commit or roll back together with the action they describe. */
@Service
public class AdminAuditService {

    private final AdminAuditRepository adminAuditRepository;

    public AdminAuditService(AdminAuditRepository adminAuditRepository) {
        this.adminAuditRepository = adminAuditRepository;
    }

    @Transactional
    public void record(String adminSub, AdminAction action, Integer eventId, String target) {
        adminAuditRepository.save(new AdminAuditEntry(adminSub, action, eventId, target));
    }

    @Transactional(readOnly = true)
    /** Both filters are optional: by wedding, by team member, or both. */
    public Page<AuditEntryDto> search(Integer eventId, String adminSub, Pageable pageable) {
        return adminAuditRepository.search(eventId, adminSub == null || adminSub.isBlank() ? null : adminSub, pageable);
    }
}
