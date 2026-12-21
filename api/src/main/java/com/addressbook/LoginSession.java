package com.addressbook;

import java.util.UUID;
import java.time.Instant;
import jakarta.persistence.*;

@Entity
@Table(name="sessions")
class LoginSession {
    @Id UUID sid;
    @ManyToOne(optional=false,fetch=FetchType.LAZY)
    @JoinColumn(name="username")
    Account account;
    String digest;
    Instant expires;

    protected LoginSession() {}

    LoginSession(UUID sid, Account account, String digest, Instant expires) {
        this.sid=sid;
        this.account=account;
        this.digest=digest;
        this.expires=expires;
    }
}
