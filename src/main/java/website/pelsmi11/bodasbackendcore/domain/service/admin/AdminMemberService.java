package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserNotFoundException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserStatusType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserType;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.AdminMemberDto;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.web.auth.CognitoGroupsAuthoritiesConverter;
import website.pelsmi11.bodasbackendcore.web.config.CognitoProperties;

import java.util.List;
import java.util.function.Supplier;

/**
 * Membership of the Cognito ADMIN group. Changes reach a user on their next token refresh:
 * a revoked admin keeps access until the current access token expires.
 */
@Service
public class AdminMemberService {

    private static final String GROUP = CognitoGroupsAuthoritiesConverter.ADMIN_GROUP;

    private final CognitoIdentityProviderClient cognitoClient;
    private final AdminAuditService audit;
    private final String userPoolId;

    public AdminMemberService(CognitoIdentityProviderClient cognitoClient, CognitoProperties properties, AdminAuditService audit) {
        this.cognitoClient = cognitoClient;
        this.audit = audit;
        // https://cognito-idp.<region>.amazonaws.com/<userPoolId>
        this.userPoolId = properties.getIssuerUri().substring(properties.getIssuerUri().lastIndexOf('/') + 1);
    }

    public List<AdminMemberDto> findAll() {
        return callCognito(() -> cognitoClient
                .listUsersInGroupPaginator(request -> request.userPoolId(userPoolId).groupName(GROUP))
                .users().stream()
                .map(AdminMemberService::toDto)
                .toList());
    }

    public AdminMemberDto grant(String adminSub, String email) {
        if (email.contains("\"") || email.contains("\\")) {
            throw CustomErrorException.handlerCustomError("Invalid email", HttpStatus.BAD_REQUEST);
        }
        // Only a confirmed account that proved it owns the address may become admin.
        List<UserType> matches = callCognito(() -> cognitoClient
                .listUsers(request -> request.userPoolId(userPoolId).filter("email = \"" + email + "\""))
                .users().stream()
                .filter(user -> user.userStatus() == UserStatusType.CONFIRMED
                        && "true".equals(attribute(user, "email_verified")))
                .toList());
        if (matches.size() != 1) {
            throw CustomErrorException.handlerCustomError(
                    "No confirmed account uses that email", HttpStatus.NOT_FOUND);
        }
        UserType user = matches.get(0);
        callCognito(() -> cognitoClient.adminAddUserToGroup(request -> request
                .userPoolId(userPoolId).username(user.username()).groupName(GROUP)));
        audit.record(adminSub, AdminAction.ADMIN_GRANTED, null, email);
        return toDto(user);
    }

    public void revoke(String adminSub, String memberSub) {
        if (memberSub.equals(adminSub)) {
            // Also guarantees the team never loses its last admin.
            throw CustomErrorException.handlerCustomError("You cannot remove yourself", HttpStatus.CONFLICT);
        }
        callCognito(() -> {
            UserType member = cognitoClient
                    .listUsersInGroupPaginator(request -> request.userPoolId(userPoolId).groupName(GROUP))
                    .users().stream()
                    .filter(user -> memberSub.equals(attribute(user, "sub")))
                    .findFirst()
                    .orElseThrow(() -> CustomErrorException.handlerCustomError("Admin not found", HttpStatus.NOT_FOUND));
            cognitoClient.adminRemoveUserFromGroup(request -> request
                    .userPoolId(userPoolId).username(member.username()).groupName(GROUP));
            audit.record(adminSub, AdminAction.ADMIN_REVOKED, null, attribute(member, "email"));
            return null;
        });
    }

    private static <T> T callCognito(Supplier<T> call) {
        try {
            return call.get();
        } catch (UserNotFoundException exception) {
            throw CustomErrorException.handlerCustomError("Admin not found", HttpStatus.NOT_FOUND);
        } catch (SdkException exception) {
            throw CustomErrorException.handlerCustomError(
                    "Identity provider unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private static AdminMemberDto toDto(UserType user) {
        return new AdminMemberDto(attribute(user, "sub"), attribute(user, "email"));
    }

    private static String attribute(UserType user, String name) {
        return user.attributes().stream()
                .filter(attribute -> name.equals(attribute.name()))
                .map(AttributeType::value)
                .findFirst()
                .orElse(null);
    }
}
