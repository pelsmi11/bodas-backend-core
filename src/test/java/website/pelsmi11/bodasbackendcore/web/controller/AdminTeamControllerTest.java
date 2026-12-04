package website.pelsmi11.bodasbackendcore.web.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import website.pelsmi11.bodasbackendcore.TestDataFactory;
import website.pelsmi11.bodasbackendcore.TestSecurityConfig;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminMemberDto;
import website.pelsmi11.bodasbackendcore.domain.service.admin.AdminAuditService;
import website.pelsmi11.bodasbackendcore.domain.service.admin.AdminMemberService;
import website.pelsmi11.bodasbackendcore.domain.service.admin.PhotoExportService;
import website.pelsmi11.bodasbackendcore.web.auth.JwtSubjectExtractor;
import website.pelsmi11.bodasbackendcore.web.config.SecurityConfig;
import website.pelsmi11.bodasbackendcore.web.exception.GlobalExceptionHandler;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {AdminTeamController.class, PhotoExportController.class})
@Import({GlobalExceptionHandler.class, SecurityConfig.class, TestSecurityConfig.class, JwtSubjectExtractor.class})
class AdminTeamControllerTest {

    private static final String ADMIN = "Bearer test-jwt";
    private static final String GUEST = "Bearer test-guest";

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private AdminMemberService adminMemberService;
    @MockitoBean
    private AdminAuditService adminAuditService;
    @MockitoBean
    private PhotoExportService photoExportService;

    @Test
    void members_onlyForAdmins() throws Exception {
        when(adminMemberService.findAll()).thenReturn(List.of(new AdminMemberDto("s", "a@example.com")));

        mockMvc.perform(get("/api/v1/admin/members").header("Authorization", ADMIN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].email").value("a@example.com"));
        mockMvc.perform(get("/api/v1/admin/members").header("Authorization", GUEST)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/audit").header("Authorization", GUEST)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/audit").header("Authorization", ADMIN)).andExpect(status().isOk());
    }

    @Test
    void grantAndRevoke() throws Exception {
        mockMvc.perform(post("/api/v1/admin/members").header("Authorization", ADMIN)
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@example.com\"}")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/members").header("Authorization", ADMIN)
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"nope\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/v1/admin/members/abc").header("Authorization", ADMIN)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/admin/members/abc").header("Authorization", GUEST)).andExpect(status().isForbidden());
        verify(adminMemberService).revoke(TestDataFactory.TEST_ADMIN_SUB, "abc");
    }

    @Test
    void export_needsNoJwtButConsumesTheTicket() throws Exception {
        when(photoExportService.redeem("t1")).thenReturn(List.of("uploads/a.jpg"));

        mockMvc.perform(get("/api/v1/exports/t1"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/zip"))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(photoExportService).writeZip(eq(List.of("uploads/a.jpg")), any());
    }
}
