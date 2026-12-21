package com.addressbook;

import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.transaction.annotation.Transactional;

interface AccountRepository extends JpaRepository<Account,String> {
    List<Account> findAllByOrderByUsernameAsc();

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Account> findByUsernameAndEnabledTrue(String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Account> findByUsername(String username);

    // PostgreSQL guarantees that concurrent signups cannot overwrite an existing account.
    @Transactional
    @Modifying
    @Query(value="""
        INSERT INTO accounts(username,hash,role,enabled) VALUES(:username,:hash,:role,:enabled)
        ON CONFLICT DO NOTHING
        """,nativeQuery=true)
    int insertUnique(String username,String hash,String role,boolean enabled);
}
