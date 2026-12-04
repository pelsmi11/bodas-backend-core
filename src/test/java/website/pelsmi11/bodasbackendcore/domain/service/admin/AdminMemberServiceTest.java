package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.*;
import software.amazon.awssdk.services.cognitoidentityprovider.paginators.ListUsersInGroupIterable;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.web.config.CognitoProperties;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminMemberServiceTest {

    private final CognitoIdentityProviderClient cognito = mock(CognitoIdentityProviderClient.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private AdminMemberService service;

    @BeforeEach
    void setUp() {
        CognitoProperties properties = new CognitoProperties();
        properties.setIssuerUri("https://cognito-idp.us-east-1.amazonaws.com/us-east-1_POOL");
        service = new AdminMemberService(cognito, properties, audit);
    }

    private static AttributeType attribute(String name, String value) {
        return AttributeType.builder().name(name).value(value).build();
    }

    private static UserType user(String verified, UserStatusType status) {
        return UserType.builder().username("user-1").userStatus(status).attributes(
                attribute("sub", "sub-1"), attribute("email", "a@example.com"), attribute("email_verified", verified)).build();
    }

    private void found(UserType... users) {
        when(cognito.listUsers(any(Consumer.class))).thenReturn(ListUsersResponse.builder().users(users).build());
    }

    private void members(UserType... users) {
        when(cognito.listUsersInGroupPaginator(any(Consumer.class))).thenAnswer(inv ->
                new ListUsersInGroupIterable(cognito, ListUsersInGroupRequest.builder().build()));
        when(cognito.listUsersInGroup(any(ListUsersInGroupRequest.class)))
                .thenReturn(ListUsersInGroupResponse.builder().users(users).build());
    }

    @Test
    void grant_confirmedVerifiedAccount_addsToThePoolGroup() {
        found(user("true", UserStatusType.CONFIRMED));
        when(cognito.adminAddUserToGroup(any(Consumer.class))).thenAnswer(inv -> {
            var builder = AdminAddUserToGroupRequest.builder();
            inv.<Consumer<AdminAddUserToGroupRequest.Builder>>getArgument(0).accept(builder);
            assertThat(builder.build().userPoolId()).isEqualTo("us-east-1_POOL");
            assertThat(builder.build().groupName()).isEqualTo("ADMIN");
            return AdminAddUserToGroupResponse.builder().build();
        });

        assertThat(service.grant("me", "a@example.com").sub()).isEqualTo("sub-1");
        verify(audit).record("me", AdminAction.ADMIN_GRANTED, null, "a@example.com");
    }

    @Test
    void grant_unverifiedUnconfirmedOrUnknown_isRefused() {
        for (UserType[] users : new UserType[][]{
                {user("false", UserStatusType.CONFIRMED)}, {user("true", UserStatusType.UNCONFIRMED)}, {}}) {
            found(users);
            assertThatThrownBy(() -> service.grant("me", "a@example.com")).isInstanceOf(CustomErrorException.class);
        }
        verify(cognito, never()).adminAddUserToGroup(any(Consumer.class));
        verifyNoInteractions(audit);
    }

    @Test
    void grant_filterInjection_isRefused() {
        assertThatThrownBy(() -> service.grant("me", "\"x\"@example.com")).isInstanceOf(CustomErrorException.class);
        verifyNoInteractions(cognito);
    }

    @Test
    void findAll_listsMembers() {
        members(user("true", UserStatusType.CONFIRMED));
        assertThat(service.findAll()).singleElement().extracting("email").isEqualTo("a@example.com");
    }

    @Test
    void revoke_member_andRefuseSelfOrUnknown() {
        members(user("true", UserStatusType.CONFIRMED));

        service.revoke("me", "sub-1");

        verify(cognito).adminRemoveUserFromGroup(any(Consumer.class));
        verify(audit).record("me", AdminAction.ADMIN_REVOKED, null, "a@example.com");
        assertThatThrownBy(() -> service.revoke("me", "me")).hasMessageContaining("yourself");
        assertThatThrownBy(() -> service.revoke("me", "ghost")).hasMessage("Admin not found");
    }

    @Test
    void cognitoDown_isReportedAsUnavailable() {
        when(cognito.listUsersInGroupPaginator(any(Consumer.class))).thenThrow(SdkClientException.create("down"));
        assertThatThrownBy(() -> service.findAll()).hasMessage("Identity provider unavailable");
    }
}
