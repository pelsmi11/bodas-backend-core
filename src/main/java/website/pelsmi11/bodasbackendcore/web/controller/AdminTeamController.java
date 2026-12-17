package website.pelsmi11.bodasbackendcore.web.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import website.pelsmi11.bodasbackendcore.domain.dto.ApiResponse;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminGrantRequest;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminMemberDto;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AuditEntryDto;
import website.pelsmi11.bodasbackendcore.domain.service.admin.AdminAuditService;
import website.pelsmi11.bodasbackendcore.domain.service.admin.AdminMemberService;
import website.pelsmi11.bodasbackendcore.web.auth.JwtSubjectExtractor;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin Team", description = "ADMIN group membership and audit log")
public class AdminTeamController {

    private final AdminMemberService adminMemberService;
    private final AdminAuditService adminAuditService;
    private final JwtSubjectExtractor jwtSubjectExtractor;

    public AdminTeamController(
            AdminMemberService adminMemberService,
            AdminAuditService adminAuditService,
            JwtSubjectExtractor jwtSubjectExtractor
    ) {
        this.adminMemberService = adminMemberService;
        this.adminAuditService = adminAuditService;
        this.jwtSubjectExtractor = jwtSubjectExtractor;
    }

    @GetMapping("/members")
    public ApiResponse<List<AdminMemberDto>> findMembers() {
        return ApiResponse.ok(adminMemberService.findAll());
    }

    @PostMapping("/members")
    public ApiResponse<AdminMemberDto> grant(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AdminGrantRequest request) {
        return ApiResponse.ok(adminMemberService.grant(jwtSubjectExtractor.requireSub(jwt), request.getEmail()));
    }

    @DeleteMapping("/members/{sub}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable String sub) {
        adminMemberService.revoke(jwtSubjectExtractor.requireSub(jwt), sub);
    }

    @GetMapping("/audit")
    public ApiResponse<Page<AuditEntryDto>> findAudit(
            @RequestParam(required = false) Integer eventId,
            @RequestParam(required = false) String adminSub,
            @PageableDefault(size = 30) Pageable pageable
    ) {
        return ApiResponse.ok(adminAuditService.search(
                eventId, adminSub, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())));
    }
}
