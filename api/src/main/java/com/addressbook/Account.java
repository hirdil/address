package com.addressbook;

import jakarta.persistence.*;

@Entity
@Table(name="accounts")
class Account {
    @Id String username;
    String hash;
    String role;
    boolean enabled;

    public String getRole() { return role; }
    public String getUsername() { return username; }
    protected Account() {}
}
