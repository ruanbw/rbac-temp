package com.rbac;

import com.rbac.common.audit.AuditEvent;
import com.rbac.entity.rbac.PermissionStatus;
import com.rbac.entity.rbac.PermissionType;
import com.rbac.entity.rbac.RoleStatus;
import com.rbac.entity.user.UserStatus;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The CHECK constraints in {@code sql/init.sql} are the database half of every status vocabulary;
 * the Java enums are the other half. Nothing at runtime compares them, so a value added on one
 * side would otherwise surface only in production: an INSERT rejected by a CHECK the enum does not
 * know about, or an enum constant the column refuses.
 * <p>
 * The schema file is read directly, and not through a live database, because init.sql is the
 * single source of the schema (there is no migration chain). That also keeps this test runnable
 * without MySQL.
 */
class SchemaVocabularyTest {

    private static final Path INIT_SQL =
            Path.of(System.getProperty("user.dir"), "sql", "init.sql");

    @Test
    void statusVocabulariesMatchTheEnums() throws IOException {
        String sql = readSchema();

        assertVocabulary(sql, "ck_sys_user_status", "status", UserStatus.values());
        assertVocabulary(sql, "ck_sys_role_status", "status", RoleStatus.values());
        assertVocabulary(sql, "ck_sys_permission_status", "status", PermissionStatus.values());
        assertVocabulary(sql, "ck_sys_permission_type", "type", PermissionType.values());
        assertVocabulary(sql, "ck_sys_audit_log_outcome", "outcome", AuditEvent.Outcome.values());
    }

    @Test
    void booleanFlagsAcceptOnlyZeroOrOne() throws IOException {
        String sql = readSchema();

        assertThat(inList(checkBody(sql, "ck_sys_role_built_in"), "built_in"))
                .containsExactly("0", "1");

        String flags = checkBody(sql, "ck_sys_permission_flags");
        assertThat(inList(flags, "visible")).containsExactly("0", "1");
        assertThat(inList(flags, "keep_alive")).containsExactly("0", "1");
        assertThat(inList(flags, "built_in")).containsExactly("0", "1");
    }

    private static String readSchema() throws IOException {
        assertThat(INIT_SQL).as("sql/init.sql is the single source of the schema").exists();
        return Files.readString(INIT_SQL, StandardCharsets.UTF_8);
    }

    private static void assertVocabulary(String sql, String constraint, String column,
                                         Enum<?>[] constants) {
        List<String> declared = inList(checkBody(sql, constraint), column);
        List<String> expected = Arrays.stream(constants).map(Enum::name).toList();

        assertThat(declared)
                .as("%s must list exactly the constants of %s", constraint,
                        constants[0].getDeclaringClass().getSimpleName())
                .containsExactlyInAnyOrderElementsOf(expected)
                .doesNotHaveDuplicates();
    }

    /**
     * Returns the text between the parentheses of {@code CONSTRAINT <name> CHECK (...)}, with
     * nesting honoured so a constraint that combines several predicates is read as one body.
     */
    private static String checkBody(String sql, String constraint) {
        String marker = "CONSTRAINT " + constraint + " CHECK";
        int start = sql.indexOf(marker);
        assertThat(start).as("sql/init.sql must declare %s", constraint).isNotNegative();

        int open = sql.indexOf('(', start + marker.length());
        assertThat(open).as("%s must have a parenthesised body", constraint).isNotNegative();

        int depth = 0;
        for (int i = open; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return sql.substring(open + 1, i);
                }
            }
        }
        throw new AssertionError("unbalanced parentheses in " + constraint);
    }

    private static List<String> inList(String body, String column) {
        Matcher clause = Pattern
                .compile("\\b" + Pattern.quote(column) + "\\s+IN\\s*\\(([^)]*)\\)",
                        Pattern.CASE_INSENSITIVE | Pattern.DOTALL)
                .matcher(body);
        assertThat(clause.find())
                .as("the CHECK body must constrain %s with IN (...)", column)
                .isTrue();

        Matcher literal = Pattern.compile("'([^']*)'").matcher(clause.group(1));
        List<String> values = new ArrayList<>();
        while (literal.find()) {
            values.add(literal.group(1));
        }
        if (values.isEmpty()) {
            // A flag list is written as bare numbers: IN (0, 1), not IN ('0', '1').
            for (String token : clause.group(1).split(",")) {
                values.add(token.trim());
            }
        }
        return values;
    }
}
