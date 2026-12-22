package ca.zishulin.ledger.auth;

import ca.zishulin.ledger.config.LedgerProperties;
import ca.zishulin.ledger.config.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
    private final JwtEncoder encoder;
    private final LedgerProperties properties;

    public TokenService(JwtEncoder encoder, LedgerProperties properties) {
        this.encoder = encoder;
        this.properties = properties;
    }

    public AuthDtos.TokenResponse issue(User user) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer(SecurityConfig.ISSUER)
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.jwt().ttl()))
                .claim("roles", List.of(user.getRole().name()))
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AuthDtos.TokenResponse(token, "Bearer", properties.jwt().ttl().toSeconds());
    }
}
