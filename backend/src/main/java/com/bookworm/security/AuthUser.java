package com.bookworm.security;

import java.util.Set;

/** Authenticated caller (from the JWT). {@code roles} are role codes such as GUEST, MEMBER, ADMIN. */
public record AuthUser(long memberId, boolean guest, Set<String> roles) {

    public boolean isAdmin() {
        return roles.contains("ADMIN");
    }
}
