package com.bookworm.catalog.service;

import com.bookworm.member.repository.MemberRepository;
import com.bookworm.security.CurrentUser;
import java.util.Collection;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Resolves the catalog entitlements of the current caller (anonymous callers are treated as GUEST). */
@Component
public class Entitlements {

    private final MemberRepository members;

    public Entitlements(MemberRepository members) {
        this.members = members;
    }

    public Set<String> current() {
        return of(CurrentUser.rolesOrGuest());
    }

    public Set<String> of(Collection<String> roleCodes) {
        return members.entitlementSet(roleCodes);
    }
}
