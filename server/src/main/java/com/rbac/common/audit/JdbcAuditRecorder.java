package com.rbac.common.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * Writes audit records to {@code sys_audit_log}.
 * <p>
 * The log line from {@link LoggingAuditRecorder} is what an operator greps while an incident is
 * open; a row is what is still there a year later, when the log has rotated away and the
 * application process could have rewritten it. Enabled with {@code rbac.audit.jdbc.enabled}
 * because it needs the table; {@code application-prod.yml} turns it on.
 * <p>
 * A failing sink never fails the request it describes: the business transaction has already
 * committed, and losing the request as well as the record would be the worse outcome. The
 * warning it logs is the signal to fix the sink.
 * <p>
 * This class only ever inserts. The application role is granted {@code SELECT, INSERT} on
 * {@code sys_audit_log} and nothing else ({@code sql/init.sql}), so a compromised
 * application cannot rewrite or delete the evidence it produced. Retention is therefore an
 * operator job, not an application one: the sweep documented at the bottom of
 * {@code sql/init.sql} runs nightly as the database owner.
 */
@Component
@ConditionalOnProperty(prefix = "rbac.audit.jdbc", name = "enabled", havingValue = "true")
public class JdbcAuditRecorder implements AuditRecorder {

    private static final Logger log = LoggerFactory.getLogger(JdbcAuditRecorder.class);

    private static final String INSERT = """
            INSERT INTO sys_audit_log
                (action, outcome, actor_id, target_type, target_id, detail, request_id, occurred_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    /** The declared lengths of the bounded columns in {@code sql/init.sql}. */
    private static final int ACTOR_ID_MAX = 64;
    private static final int TARGET_TYPE_MAX = 32;
    private static final int TARGET_ID_MAX = 128;
    private static final int REQUEST_ID_MAX = 128;

    private final JdbcTemplate jdbc;

    public JdbcAuditRecorder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(AuditEvent event) {
        try {
            jdbc.update(INSERT,
                    event.action(),
                    event.outcome().name(),
                    // Read from the session, so it is an id or absent — never a blank string that
                    // would later look like a real (empty) actor.
                    truncate(blankToNull(event.actorId()), ACTOR_ID_MAX),
                    truncate(blankToNull(event.targetType()), TARGET_TYPE_MAX),
                    truncate(blankToNull(event.targetId()), TARGET_ID_MAX),
                    format(event.detail()),
                    truncate(blankToNull(event.requestId()), REQUEST_ID_MAX),
                    event.occurredAt());
        } catch (RuntimeException ex) {
            log.warn("audit record {}.{} could not be stored: {}", event.action(),
                    event.outcome().name().toLowerCase(), ex.getMessage());
        }
    }

    /** One short line, the same shape the log sink writes; a newline in a value would forge one. */
    private static String format(Map<String, String> detail) {
        if (detail == null || detail.isEmpty()) {
            return null;
        }
        String single = detail.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining(","))
                .replace('\r', '_')
                .replace('\n', '_');
        return single.length() <= 1000 ? single : single.substring(0, 1000) + "...";
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /**
     * Fits a value into its column. A batch of ids (or a caller-supplied header) can be longer
     * than the column, and MySQL in strict mode rejects the whole insert rather than clipping it —
     * the row would be lost silently, which is the one failure an audit sink must not have.
     */
    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength - 3) + "...";
    }
}
