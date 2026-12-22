package ca.zishulin.ledger.transfer;

import ca.zishulin.ledger.auth.CurrentUser;
import ca.zishulin.ledger.idempotency.IdempotentExecutor;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class TransferController {
    private final TransferService service;

    public TransferController(TransferService service) {
        this.service = service;
    }

    @PostMapping("/transfers")
    public ResponseEntity<TransactionResponse> transfer(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody TransferRequest request) {
        return created(service.transfer(CurrentUser.from(jwt), key, request));
    }

    @PostMapping("/admin/deposits")
    public ResponseEntity<TransactionResponse> deposit(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody DepositRequest request) {
        return created(service.deposit(CurrentUser.from(jwt), key, request));
    }

    private static ResponseEntity<TransactionResponse> created(IdempotentExecutor.Result result) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Idempotent-Replayed", Boolean.toString(result.replayed()))
                .body(result.response());
    }
}
