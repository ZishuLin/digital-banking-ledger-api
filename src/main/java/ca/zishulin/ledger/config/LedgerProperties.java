package ca.zishulin.ledger.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledger")
public record LedgerProperties(@Valid @NotNull Jwt jwt, @Valid @NotNull Transfer transfer, Admin admin) {

    public record Jwt(@NotNull @Size(min = 32) String secret, @NotNull Duration ttl) {
    }

    public record Transfer(@Min(1) int maxAttempts) {
    }

    public record Admin(String username, String password) {
    }
}
