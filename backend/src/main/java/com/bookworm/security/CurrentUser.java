package com.bookworm.security;

import com.bookworm.common.ApiException;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Access to the caller of the current request plus the x-access rule helpers. */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** The authenticated caller, or empty for anonymous requests (OPTIONAL_AUTH / PUBLIC endpoints). */
    public static Optional<AuthUser> optional() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthUser user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }

    /** SESSION access: a guest or a registered member. */
    public static AuthUser session() {
        return optional().orElseThrow(() -> ApiException.unauthorized("UNAUTHORIZED", "Authentication is required"));
    }

    /** MEMBER access: registered members only; guests get 403 GUEST_NOT_ALLOWED. */
    public static AuthUser member() {
        AuthUser user = session();
        if (user.guest()) {
            throw ApiException.forbidden("GUEST_NOT_ALLOWED",
                    "Guests cannot use this feature; please register or log in");
        }
        return user;
    }

    /** Role codes used for entitlement lookups; anonymous callers are treated as GUEST. */
    public static Set<String> rolesOrGuest() {
        return optional().map(AuthUser::roles).orElse(Set.of("GUEST"));
    }
}
