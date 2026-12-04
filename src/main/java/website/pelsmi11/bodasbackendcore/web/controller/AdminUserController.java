package website.pelsmi11.bodasbackendcore.web.controller;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;
import website.pelsmi11.bodasbackendcore.domain.dto.ApiResponse;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminDeviceDto;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminUserDto;
import website.pelsmi11.bodasbackendcore.domain.service.admin.AdminUserService;
import website.pelsmi11.bodasbackendcore.persistence.model.UserRole;


@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin Users & Devices", description = "Participants and their devices")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping("/users")
    public ApiResponse<Page<AdminUserDto>> findAllUsers(@RequestParam(required = false) String search,
            @RequestParam(required = false) UserRole role,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ApiResponse.ok(adminUserService.findAllUsers(search, role, pageable));
    }

    @GetMapping("/users/{id}")
    public ApiResponse<AdminUserDto> findUserById(@PathVariable Integer id) {
        return ApiResponse.ok(adminUserService.findUserById(id));
    }

    @GetMapping("/users/{id}/devices")
    public ApiResponse<Page<AdminDeviceDto>> findUserDevices(@PathVariable Integer id,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ApiResponse.ok(adminUserService.findDevicesByUser(id, pageable));
    }

    // PATCH /users/{id}/role RETIRED (spec 001): users.role is an informational
    // mirror of cognito:groups, written ONLY by the trusted bootstrap.
}
