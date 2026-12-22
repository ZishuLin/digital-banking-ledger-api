package ca.zishulin.ledger.audit;

import ca.zishulin.ledger.common.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/audit-logs")
public class AuditController {
    private final AuditLogRepository repository;

    public AuditController(AuditLogRepository repository) {
        this.repository = repository;
    }

    public record AuditResponse(Long id, String actor, String action, String resourceId,
                                String outcome, String details, Instant createdAt) {
    }

    @GetMapping
    public PageResponse<AuditResponse> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var result = repository.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
        return PageResponse.of(result, a -> new AuditResponse(a.getId(), a.getActor(), a.getAction(),
                a.getResourceId(), a.getOutcome(), a.getDetails(), a.getCreatedAt()));
    }
}
