package ca.zishulin.ledger.auth;

import ca.zishulin.ledger.audit.AuditService;
import ca.zishulin.ledger.common.LedgerException;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final AuditService audit;
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, TokenService tokens, AuditService audit) {
        this.users = users;
        this.encoder = encoder;
        this.tokens = tokens;
        this.audit = audit;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    @Transactional
    public void register(AuthDtos.RegisterRequest request) {
        if (users.existsByUsername(request.username())) {
            throw LedgerException.conflict("Username is already taken");
        }
        try {
            User user = users.saveAndFlush(
                    new User(request.username(), encoder.encode(request.password()), Role.CUSTOMER));
            audit.success(user.getId().toString(), "REGISTER", user.getId(), null);
        } catch (DataIntegrityViolationException e) {
            // Two registrations raced past the check above; the unique index decided.
            throw LedgerException.conflict("Username is already taken");
        }
    }

    public AuthDtos.TokenResponse login(AuthDtos.LoginRequest request) {
        User user = users.findByUsername(request.username()).orElse(null);
        // Always run BCrypt so response time does not reveal whether the username exists.
        boolean matches = encoder.matches(request.password(), user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !matches) {
            UUID id = user == null ? null : user.getId();
            audit.failure(id == null ? "anonymous" : id.toString(), "LOGIN", id, "bad credentials");
            throw LedgerException.unauthorized("Invalid username or password");
        }
        audit.success(user.getId().toString(), "LOGIN", user.getId(), null);
        return tokens.issue(user);
    }
}
