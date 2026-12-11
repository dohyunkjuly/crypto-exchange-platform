package com.exchange.admin.bff.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

import com.exchange.admin.audit.AdminAction;
import com.exchange.admin.bff.audit.AdminAuditService;
import com.exchange.admin.bff.common.errors.AdminErrorCode;
import com.exchange.core.api.exception.ApiException;
import com.exchange.user.apikey.ApiKeyRevocationService;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.identity.UserStatus;
import com.exchange.user.identity.UserType;
import com.exchange.user.session.SessionRevokedReason;
import com.exchange.user.session.UserSessionRepository;
import com.exchange.wallet.asset.AssetService;
import com.exchange.wallet.balance.BalanceService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class UsersServiceTest {

    private final UserRepository users = Mockito.mock(UserRepository.class);
    private final UserSessionRepository sessions = Mockito.mock(UserSessionRepository.class);
    private final AdminAuditService audit = Mockito.mock(AdminAuditService.class);
    private final UsersService service = new UsersService(users, sessions,
            Mockito.mock(ApiKeyRevocationService.class), Mockito.mock(BalanceService.class),
            Mockito.mock(AssetService.class), audit);

    private final User master = user(1L, UserType.PRIMARY, UserStatus.ACTIVE);
    private final User quiet = user(2L, UserType.SUB, UserStatus.ACTIVE);
    private final User alreadyFrozen = user(3L, UserType.SUB, UserStatus.SUSPENDED);

    @Test
    @DisplayName("the exchange's own accounts are not customers, and a second freeze is refused with nothing audited")
    void refusals() {
        User house = user(8L, UserType.SYSTEM, UserStatus.ACTIVE);
        Mockito.when(users.findById(8L)).thenReturn(Optional.of(house));
        assertThatThrownBy(() -> service.freeze(9L, 8L, "x", "ip"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(AdminErrorCode.USER_NOT_FOUND));

        master.setStatus(UserStatus.SUSPENDED);
        stub();
        assertThatThrownBy(() -> service.freeze(9L, 1L, "x", "ip"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(AdminErrorCode.ALREADY_IN_THAT_STATE));
        Mockito.verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("logging out everywhere revokes every session and is audited")
    void revokeSessions() {
        stub();
        Mockito.when(sessions.revokeAllForUser(eq(1L), eq(SessionRevokedReason.REVOKED_BY_ADMIN), any())).thenReturn(3);

        assertThat(service.revokeSessions(9L, 1L, "ip")).isEqualTo(3);
        Mockito.verify(audit).record(eq(9L), eq(AdminAction.USER_SESSIONS_REVOKED), eq("user"), eq("1"), isNull(),
                Mockito.contains("3"), eq("ip"));
    }

    private void stub() {
        Mockito.when(users.findById(1L)).thenReturn(Optional.of(master));
        Mockito.when(users.findByParentUserId(1L)).thenReturn(List.of(quiet, alreadyFrozen));
        Mockito.when(users.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static User user(long id, UserType type, UserStatus status) {
        User user = Mockito.spy(new User("u" + id + "@x.dev", null));
        Mockito.doReturn(id).when(user).getId();
        user.setType(type);
        user.setStatus(status);
        if (type == UserType.SUB) {
            user.setParentUserId(1L);
        }
        return user;
    }
}
