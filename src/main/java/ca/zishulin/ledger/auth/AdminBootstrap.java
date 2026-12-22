package ca.zishulin.ledger.auth;

import ca.zishulin.ledger.config.LedgerProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Creates the first admin from environment variables. There is no API that grants ADMIN. */
@Component
public class AdminBootstrap implements ApplicationRunner {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final LedgerProperties properties;

    public AdminBootstrap(UserRepository users, PasswordEncoder encoder, LedgerProperties properties) {
        this.users = users;
        this.encoder = encoder;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        var admin = properties.admin();
        if (admin == null || !StringUtils.hasText(admin.username()) || !StringUtils.hasText(admin.password())) {
            return;
        }
        if (!users.existsByUsername(admin.username())) {
            users.save(new User(admin.username(), encoder.encode(admin.password()), Role.ADMIN));
        }
    }
}
