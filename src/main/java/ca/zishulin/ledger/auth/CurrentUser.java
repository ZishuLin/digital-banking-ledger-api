package ca.zishulin.ledger.auth;

import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

public record CurrentUser(UUID id, boolean admin) {

    public static CurrentUser from(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        return new CurrentUser(UUID.fromString(jwt.getSubject()),
                roles != null && roles.contains(Role.ADMIN.name()));
    }
}
