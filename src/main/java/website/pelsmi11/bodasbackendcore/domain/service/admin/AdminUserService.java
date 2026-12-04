package website.pelsmi11.bodasbackendcore.domain.service.admin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.EventDeviceDto;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventDeviceBlockRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminDeviceDto;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminUserDto;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.DeviceBlockRequest;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.persistence.model.User;
import website.pelsmi11.bodasbackendcore.persistence.model.UserDevice;
import website.pelsmi11.bodasbackendcore.persistence.model.UserRole;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.UserDeviceRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.UserRepository;


/**
 * Administrative operations for users and device management.
 */
@Service
public class AdminUserService {

    private final UserRepository userRepository;
    private final UserDeviceRepository userDeviceRepository;
    private final EventRepository eventRepository;
    private final EventDeviceBlockRepository eventDeviceBlockRepository;
    private final AdminAuditService audit;

    public AdminUserService(
            UserRepository userRepository,
            UserDeviceRepository userDeviceRepository,
            EventRepository eventRepository,
            EventDeviceBlockRepository eventDeviceBlockRepository,
            AdminAuditService audit
    ) {
        this.userRepository = userRepository;
        this.userDeviceRepository = userDeviceRepository;
        this.eventRepository = eventRepository;
        this.eventDeviceBlockRepository = eventDeviceBlockRepository;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page<AdminUserDto> findAllUsers(String search, UserRole role, Pageable pageable) {
        Page<User> page = search != null && !search.isBlank()
                ? userRepository.searchParticipants(search, role, pageable)
                : userRepository.findParticipants(role, pageable);
        return page.map(this::toUserDto);
    }

    @Transactional(readOnly = true)
    public AdminUserDto findUserById(Integer id) {
        return toUserDto(userRepository.findById(id).orElseThrow(AdminUserService::userNotFound));
    }

    @Transactional(readOnly = true)
    public Page<AdminDeviceDto> findDevicesByUser(Integer userId, Pageable pageable) {
        if (!userRepository.existsById(userId)) {
            throw userNotFound();
        }
        return userDeviceRepository.findByUserIdOrderByLastActiveDesc(userId, pageable)
                .map(this::toDeviceDto);
    }

    @Transactional(readOnly = true)
    public Page<EventDeviceDto> findEventDevices(Integer eventId, Pageable pageable) {
        requireEvent(eventId);
        return userDeviceRepository.findEventDevices(eventId, pageable);
    }

    /** Blocks or unblocks devices in one event only; returns how many actually changed. */
    @Transactional
    public int setBlocked(String adminSub, Integer eventId, DeviceBlockRequest request, boolean blocked) {
        requireEvent(eventId);
        Set<UUID> guestUuids = new HashSet<>(request.getGuestUuids());
        if (userDeviceRepository.countEventDevices(eventId, guestUuids) != guestUuids.size()) {
            throw CustomErrorException.handlerCustomError("Device not found in this event", HttpStatus.NOT_FOUND);
        }
        int changed = 0;
        for (UUID guestUuid : guestUuids) {
            int rows = blocked
                    ? eventDeviceBlockRepository.block(eventId, guestUuid, adminSub)
                    : eventDeviceBlockRepository.unblock(eventId, guestUuid);
            if (rows > 0) {
                audit.record(adminSub, blocked ? AdminAction.DEVICE_BLOCKED : AdminAction.DEVICE_UNBLOCKED,
                        eventId, guestUuid.toString());
                changed++;
            }
        }
        return changed;
    }

    private void requireEvent(Integer eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw CustomErrorException.handlerCustomError("Event not found", HttpStatus.NOT_FOUND);
        }
    }

    private static CustomErrorException userNotFound() {
        return CustomErrorException.handlerCustomError("User not found", HttpStatus.NOT_FOUND);
    }

    private AdminUserDto toUserDto(User user) {
        long deviceCount = user.getDevices() != null ? user.getDevices().size() : 0;
        long photoCount = user.getPhotos() != null ? user.getPhotos().size() : 0;
        return new AdminUserDto(
                user.getId(),
                user.getCognitoId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getCreatedAt(),
                user.getLastLoginAt(),
                deviceCount,
                photoCount
        );
    }

    private AdminDeviceDto toDeviceDto(UserDevice device) {
        long photoCount = device.getPhotos() != null ? device.getPhotos().size() : 0;
        return new AdminDeviceDto(
                device.getGuestUuid(),
                device.getUser() != null ? device.getUser().getId() : null,
                device.getUser() != null ? device.getUser().getCognitoId() : null,
                device.getLastActive(),
                photoCount
        );
    }
}
