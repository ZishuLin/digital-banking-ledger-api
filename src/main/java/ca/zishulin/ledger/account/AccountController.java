package ca.zishulin.ledger.account;

import ca.zishulin.ledger.auth.CurrentUser;
import ca.zishulin.ledger.common.PageResponse;
import ca.zishulin.ledger.ledger.Direction;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {
    private final AccountService service;

    public AccountController(AccountService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountDtos.AccountResponse open(@AuthenticationPrincipal Jwt jwt,
                                            @Valid @RequestBody AccountDtos.OpenAccountRequest request) {
        return service.open(CurrentUser.from(jwt), request.currency());
    }

    @GetMapping
    public List<AccountDtos.AccountResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.listOwn(CurrentUser.from(jwt));
    }

    @GetMapping("/{accountNumber}")
    public AccountDtos.AccountResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable String accountNumber) {
        return service.get(CurrentUser.from(jwt), accountNumber);
    }

    @GetMapping("/{accountNumber}/entries")
    public PageResponse<AccountDtos.EntryResponse> history(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String accountNumber,
            @RequestParam(required = false) Direction direction,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.history(CurrentUser.from(jwt), accountNumber, direction, from, to, page, size);
    }
}
