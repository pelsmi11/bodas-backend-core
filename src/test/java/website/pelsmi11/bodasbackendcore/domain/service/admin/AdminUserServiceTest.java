package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import website.pelsmi11.bodasbackendcore.TestDataFactory;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.DeviceBlockRequest;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventDeviceBlockRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.UserDeviceRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.UserRepository;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    private static final String SUB = TestDataFactory.TEST_ADMIN_SUB;
    private static final UUID DEVICE = TestDataFactory.TEST_GUEST_UUID;
    private static final Pageable PAGEABLE = PageRequest.of(0, 20);

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserDeviceRepository userDeviceRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private EventDeviceBlockRepository eventDeviceBlockRepository;
    @Mock
    private AdminAuditService audit;

    @InjectMocks
    private AdminUserService adminUserService;

    private DeviceBlockRequest request() {
        DeviceBlockRequest request = new DeviceBlockRequest();
        request.setGuestUuids(List.of(DEVICE));
        return request;
    }

    @Test
    void findAllUsers_withAndWithoutSearch() {
        var page = new PageImpl<>(List.of(TestDataFactory.user()));
        when(userRepository.findParticipants(null, PAGEABLE)).thenReturn(page);
        when(userRepository.searchParticipants("ana", null, PAGEABLE)).thenReturn(page);

        assertThat(adminUserService.findAllUsers(null, null, PAGEABLE)).hasSize(1);
        assertThat(adminUserService.findAllUsers("ana", null, PAGEABLE)).hasSize(1);
    }

    @Test
    void findUserById_foundAndMissing() {
        when(userRepository.findById(1)).thenReturn(Optional.of(TestDataFactory.user()));
        when(userRepository.findById(9)).thenReturn(Optional.empty());

        assertThat(adminUserService.findUserById(1).id()).isEqualTo(1);
        assertThatThrownBy(() -> adminUserService.findUserById(9))
                .isInstanceOf(CustomErrorException.class).hasMessage("User not found");
    }

    @Test
    void findDevicesByUser_foundAndMissing() {
        when(userRepository.existsById(1)).thenReturn(true);
        when(userDeviceRepository.findByUserIdOrderByLastActiveDesc(1, PAGEABLE))
                .thenReturn(new PageImpl<>(List.of(TestDataFactory.userDevice())));

        assertThat(adminUserService.findDevicesByUser(1, PAGEABLE)).hasSize(1);
        assertThatThrownBy(() -> adminUserService.findDevicesByUser(9, PAGEABLE))
                .isInstanceOf(CustomErrorException.class);
    }

    @Test
    void block_auditsOnlyRealChanges() {
        when(eventRepository.existsById(1)).thenReturn(true);
        when(userDeviceRepository.countEventDevices(1, Set.of(DEVICE))).thenReturn(1L);
        when(eventDeviceBlockRepository.block(1, DEVICE, SUB)).thenReturn(1, 0);

        assertThat(adminUserService.setBlocked(SUB, 1, request(), true)).isEqualTo(1);
        assertThat(adminUserService.setBlocked(SUB, 1, request(), true)).isZero();

        verify(audit, times(1)).record(SUB, AdminAction.DEVICE_BLOCKED, 1, DEVICE.toString());
    }

    @Test
    void unblock_removesTheBlock() {
        when(eventRepository.existsById(1)).thenReturn(true);
        when(userDeviceRepository.countEventDevices(1, Set.of(DEVICE))).thenReturn(1L);
        when(eventDeviceBlockRepository.unblock(1, DEVICE)).thenReturn(1);

        assertThat(adminUserService.setBlocked(SUB, 1, request(), false)).isEqualTo(1);
        verify(audit).record(SUB, AdminAction.DEVICE_UNBLOCKED, 1, DEVICE.toString());
    }

    @Test
    void block_deviceOutsideEvent_returns404InsteadOfSilence() {
        when(eventRepository.existsById(1)).thenReturn(true);
        when(userDeviceRepository.countEventDevices(1, Set.of(DEVICE))).thenReturn(0L);

        assertThatThrownBy(() -> adminUserService.setBlocked(SUB, 1, request(), true))
                .isInstanceOf(CustomErrorException.class).hasMessageContaining("Device not found");
        verify(eventDeviceBlockRepository, never()).block(any(), any(), any());
    }

    @Test
    void missingEvent_returns404() {
        assertThatThrownBy(() -> adminUserService.findEventDevices(9, PAGEABLE))
                .isInstanceOf(CustomErrorException.class).hasMessage("Event not found");
    }
}
