package com.addressbook;

import java.util.*;
import java.time.Instant;
import org.springframework.data.jpa.repository.*;

interface SessionRepository extends JpaRepository<LoginSession,UUID> {
    boolean existsBySidAndAccountUsernameAndAccountRoleAndAccountEnabledTrueAndExpiresAfter(
        UUID sid,String username,String role,Instant now);

    Optional<LoginSession> findByDigest(String digest);

    @Modifying
    @Query("delete from LoginSession s where s.digest=:digest")
    int consume(String digest);

    @Modifying
    @Query("delete from LoginSession s where s.expires<=:now")
    void purge(Instant now);

    @Modifying
    @Query("delete from LoginSession s where s.account=:account")
    void revoke(Account account);
}
