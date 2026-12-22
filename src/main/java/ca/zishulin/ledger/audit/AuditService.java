package ca.zishulin.ledger.audit;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {
    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    /** Joins the caller's transaction: the audit row exists only if the change committed. */
    @Transactional
    public void success(String actor, String action, UUID resourceId, String details) {
        save(actor, action, resourceId, "SUCCESS", details);
    }

    /** Own transaction: a rejected request must still leave a trace after the rollback. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failure(String actor, String action, UUID resourceId, String details) {
        save(actor, action, resourceId, "FAILURE", details);
    }

    private void save(String actor, String action, UUID resourceId, String outcome, String details) {
        String safeDetails = details != null && details.length() > 500 ? details.substring(0, 500) : details;
        repository.save(new AuditLog(actor, action,
                resourceId == null ? null : resourceId.toString(), outcome, safeDetails));
    }
}
