package com.bookworm.member.service;

import com.bookworm.config.AppProperties;
import com.bookworm.member.repository.MemberRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the first ADMIN when BOOKWORM_ADMIN_EMAIL and BOOKWORM_ADMIN_PASSWORD are set (no admin is seeded). */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AppProperties props;
    private final MemberRepository members;
    private final AuthService auth;
    private final PasswordEncoder encoder;

    public AdminBootstrap(AppProperties props, MemberRepository members, AuthService auth, PasswordEncoder encoder) {
        this.props = props;
        this.members = members;
        this.auth = auth;
        this.encoder = encoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        String email = props.admin().email();
        String password = props.admin().password();
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            return;
        }
        if (members.findByEmail(email.trim()).isPresent()) {
            return;
        }
        auth.createMember(email.trim(), encoder.encode(password), "Admin", "User", null, "ADMIN");
        log.info("Created bootstrap admin {}", email.trim());
    }
}
