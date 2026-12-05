package com.bookworm.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads {@code Authorization: Bearer <jwt>}. A valid, non-revoked token authenticates the request; anything else
 * leaves it anonymous, so PUBLIC / OPTIONAL_AUTH endpoints still work and protected ones answer 401.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    public static final String REQUEST_TOKEN_ATTR = "bookworm.token";

    private final JwtService jwtService;
    private final TokenDenyList denyList;

    public JwtAuthFilter(JwtService jwtService, TokenDenyList denyList) {
        this.jwtService = jwtService;
        this.denyList = denyList;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            Optional<JwtService.ParsedToken> parsed = jwtService.parse(header.substring(7).trim());
            if (parsed.isPresent() && !denyList.isRevoked(parsed.get().jti())) {
                AuthUser user = parsed.get().user();
                var authorities = user.roles().stream()
                        .map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(user, null, authorities));
                request.setAttribute(REQUEST_TOKEN_ATTR, parsed.get());
            }
        }
        chain.doFilter(request, response);
    }
}
