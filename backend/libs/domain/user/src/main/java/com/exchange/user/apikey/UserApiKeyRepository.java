package com.exchange.user.apikey;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserApiKeyRepository extends JpaRepository<UserApiKey, UUID> {

    Optional<UserApiKey> findByApiKey(String apiKey);

    List<UserApiKey> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<UserApiKey> findByUserIdInOrderByCreatedAtDesc(Collection<Long> userIds);

    @Modifying
    @Query("update UserApiKey k set k.lastUsedAt = :at where k.id = :id")
    void touchLastUsed(@Param("id") UUID id, @Param("at") Instant at);
}
