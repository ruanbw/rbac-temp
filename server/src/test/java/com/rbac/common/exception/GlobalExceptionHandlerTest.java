package com.rbac.common.exception;

import cn.dev33.satoken.exception.NotPermissionException;
import com.rbac.common.api.Result;
import com.rbac.support.TestDoubles;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The 403 contract the API document promises: a missing permission code is an envelope with
 * code 403 and the missing code in the message, not a bare 500.
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = TestDoubles.handler();

    @Test
    void integrityViolationBecomesA409Envelope() {
        // The unique index is the last line of defence when two writers race past the service
        // checks; the caller can retry, so it must not look like a server fault.
        ResponseEntity<Result<Void>> response = handler.handleIntegrityViolation(
                new DataIntegrityViolationException("Duplicate entry 'x' for key 'uk_permission_code'"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(409);
        assertThat(response.getBody().errorCode()).isEqualTo("CONSTRAINT_VIOLATION");
    }

    @Test
    void notPermissionBecomesA403Envelope() {
        ResponseEntity<Result<Void>> response = handler.handleNotPermission(
                new NotPermissionException("user:read", "login"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(403);
        assertThat(response.getBody().message()).contains("user:read");
    }
}
