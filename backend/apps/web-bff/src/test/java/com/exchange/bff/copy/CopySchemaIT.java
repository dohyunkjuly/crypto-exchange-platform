package com.exchange.bff.copy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.exchange.common.id.Ulid;
import com.exchange.copy.follow.CopyFollow;
import com.exchange.copy.follow.CopyFollowRepository;
import com.exchange.copy.follow.CopyMode;
import com.exchange.copy.order.CopyOrder;
import com.exchange.copy.order.CopyOrderRepository;
import com.exchange.copy.order.CopyOrderStatus;
import com.exchange.spot.order.Side;
import com.exchange.user.identity.SubPurpose;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.identity.UserType;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(properties = {"API_KEY_ENCRYPTION_KEY=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "MFA_ENCRYPTION_KEY=Hx4dHBsaGRgXFhUUExIREA8ODQwLCgkIBwYFBAMCAQA="})
class CopySchemaIT {

    private static final long ONE = 100_000_000L;

    @Autowired private CopyFollowRepository follows;
    @Autowired private CopyOrderRepository copyOrders;
    @Autowired private UserRepository users;
    @Autowired private JdbcTemplate jdbc;

    private final long master = System.nanoTime();
    private final long copyAccount = master + 1;
    private final long market = master + 2;
    private final UUID leaderId = Ulid.randomUuid();
    private final UUID followId = Ulid.randomUuid();
    private final UUID leadOrderId = Ulid.randomUuid();
    private final String suffix = Long.toString(master % 1_000_000_000L);

    @BeforeAll
    static void requireInfrastructure() {
        for (int port : new int[] {3308, 6379, 9092, 27018}) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("localhost", port), 500);
            } catch (Exception e) {
                Assumptions.abort("infrastructure not reachable on " + port + " -- run `docker compose up -d`");
            }
        }
    }

    @AfterEach
    void removeWhatWasMade() {
        jdbc.update("DELETE FROM copy_positions WHERE follow_id = ?", (Object) Ulid.toBytes(followId));
        jdbc.update("DELETE FROM copy_orders WHERE follow_id = ?", (Object) Ulid.toBytes(followId));
        jdbc.update("DELETE FROM copy_lead_orders WHERE leader_id = ?", (Object) Ulid.toBytes(leaderId));
        jdbc.update("DELETE FROM copy_follows WHERE leader_id = ?", (Object) Ulid.toBytes(leaderId));
        jdbc.update("DELETE FROM copy_leaders WHERE id = ?", (Object) Ulid.toBytes(leaderId));
        jdbc.update("DELETE FROM user_users WHERE email LIKE ?", "copy-schema-%-" + suffix + "@x.dev");
    }

    @Test
    @DisplayName("one lead order is copied once per follow; closing sales, which copy no lead order, may be many")
    void aCopyHappensOnce() {
        copyOrders.save(new CopyOrder(Ulid.randomUuid(), followId, leadOrderId, Ulid.randomUuid(), market, Side.BUY,
                CopyOrderStatus.PLACED, null));
        assertThatThrownBy(() -> copyOrders.save(new CopyOrder(Ulid.randomUuid(), followId, leadOrderId,
                Ulid.randomUuid(), market, Side.BUY, CopyOrderStatus.PLACED, null)))
                .isInstanceOf(DataIntegrityViolationException.class);

        for (int i = 0; i < 2; i++) {
            copyOrders.save(new CopyOrder(Ulid.randomUuid(), followId, null, Ulid.randomUuid(), market, Side.SELL,
                    CopyOrderStatus.PLACED, null));
        }
    }

    @Test
    @DisplayName("a fixed amount needs its amount, and a fixed ratio must not carry one")
    void modeAndAmountAgree() {
        assertThatThrownBy(() -> follows.save(new CopyFollow(followId, leaderId, master, copyAccount,
                CopyMode.FIXED_AMOUNT, null, 1000))).hasMessageContaining("ck_copy_follows_amount_per_order");
        assertThatThrownBy(() -> follows.save(new CopyFollow(followId, leaderId, master, copyAccount,
                CopyMode.FIXED_RATIO, 20 * ONE, 1000))).hasMessageContaining("ck_copy_follows_amount_per_order");
    }

    @Test
    @DisplayName("only a sub-account can be a lead or a copy account")
    void purposeIsASubs() {
        User primary = new User("copy-schema-master-" + suffix + "@x.dev", null);
        primary.setSubPurpose(SubPurpose.COPY);
        assertThatThrownBy(() -> users.save(primary)).hasMessageContaining("ck_user_users_sub_purpose_is_a_subs");

        User parent = users.save(new User("copy-schema-parent-" + suffix + "@x.dev", null));
        assertThat(parent.getSubPurpose()).isEqualTo(SubPurpose.STANDARD);
        User sub = new User("copy-schema-sub-" + suffix + "@x.dev", null);
        sub.setType(UserType.SUB);
        sub.setParentUserId(parent.getId());
        sub.setSubPurpose(SubPurpose.LEAD);
        Long subId = users.save(sub).getId();
        assertThat(users.findById(subId).orElseThrow().getSubPurpose()).isEqualTo(SubPurpose.LEAD);
        jdbc.update("DELETE FROM user_users WHERE id = ?", subId);
    }
}
