package com.bookworm.member.service;

import com.bookworm.common.ApiException;
import com.bookworm.member.dto.MemberDtos.AuthResponse;
import com.bookworm.member.dto.MemberDtos.LoginRequest;
import com.bookworm.member.dto.MemberDtos.MemberProfile;
import com.bookworm.member.dto.MemberDtos.RegisterRequest;
import com.bookworm.member.repository.MemberRepository;
import com.bookworm.member.repository.MemberRepository.MemberRow;
import com.bookworm.security.AuthUser;
import com.bookworm.security.CurrentUser;
import com.bookworm.security.JwtAuthFilter;
import com.bookworm.security.JwtService;
import com.bookworm.security.TokenDenyList;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashSet;
import java.util.List;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration, login, guest session and logout. */
@Service
public class AuthService {

    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final TokenDenyList denyList;
    private final MemberService memberService;

    public AuthService(MemberRepository members, PasswordEncoder encoder, JwtService jwt, TokenDenyList denyList,
                       MemberService memberService) {
        this.members = members;
        this.encoder = encoder;
        this.jwt = jwt;
        this.denyList = denyList;
        this.memberService = memberService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest r) {
        String email = r.email().trim();
        if (members.findByEmail(email).isPresent()) {
            throw ApiException.conflict("EMAIL_ALREADY_REGISTERED", "Email is already registered");
        }
        long id = createMember(email, encoder.encode(r.password()), r.firstName().trim(), r.lastName().trim(),
                r.phone(), "MEMBER");
        return tokenFor(members.findById(id).orElseThrow());
    }

    /** Creates a registered member with cart, wallet and wishlist (also used for the optional admin bootstrap). */
    @Transactional
    public long createMember(String email, String passwordHash, String firstName, String lastName, String phone,
                             String... roles) {
        long id = members.insert(email, passwordHash, firstName, lastName, phone, false);
        for (String role : roles) {
            members.assignRole(id, role);
        }
        members.ensureCart(id);
        members.ensureWallet(id);
        members.ensureWishlist(id);
        return id;
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest r) {
        MemberRow m = members.findByEmail(r.email().trim()).orElse(null);
        boolean ok = m != null && !m.guest() && "ACTIVE".equals(m.status()) && m.passwordHash() != null
                && encoder.matches(r.password(), m.passwordHash());
        if (!ok) {
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "Invalid email or password");
        }
        return tokenFor(m);
    }

    @Transactional
    public AuthResponse guest() {
        long id = members.insert(null, null, null, null, null, true);
        members.assignRole(id, "GUEST");
        members.ensureCart(id);
        return tokenFor(members.findById(id).orElseThrow());
    }

    /**
     * Logout is token invalidation: the token's jti goes onto the in-memory deny-list until its natural expiry
     * (see {@link TokenDenyList} for the limitation).
     */
    public void logout(HttpServletRequest request) {
        CurrentUser.session();
        Object parsed = request.getAttribute(JwtAuthFilter.REQUEST_TOKEN_ATTR);
        if (parsed instanceof JwtService.ParsedToken token) {
            denyList.revoke(token.jti(), token.expiresAt());
        }
    }

    private AuthResponse tokenFor(MemberRow m) {
        List<String> roles = members.roleCodes(m.id());
        AuthUser user = new AuthUser(m.id(), m.guest(), new HashSet<>(roles));
        String token = jwt.issue(user.memberId(), user.guest(), user.roles());
        MemberProfile profile = memberService.profile(m);
        return new AuthResponse(token, "Bearer", jwt.ttlSeconds(), profile);
    }
}
