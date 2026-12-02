package com.rbac.entity.user.dto;

import com.rbac.entity.user.UserStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spring MVC echoes the bound request body at DEBUG level
 * ({@code RequestResponseBodyMethodProcessor}), so a generated record {@code toString} that still
 * contains the password would write it to the log file in plaintext. Each credential-bearing DTO
 * overrides it; these tests pin that override and the fields it keeps.
 */
class CredentialToStringTest {

    private static final String PLAINTEXT = "s3cret-value";

    @Test
    void loginRequestNeverRendersThePassword() {
        String rendered = new LoginRequest("bob", PLAINTEXT).toString();

        assertThat(rendered).contains("username=bob", "<redacted>").doesNotContain(PLAINTEXT);
    }

    @Test
    void createUserRequestNeverRendersThePassword() {
        String rendered = new CreateUserRequest("bob", PLAINTEXT, "鲍勃", List.of("USER"),
                UserStatus.ENABLED).toString();

        assertThat(rendered)
                .contains("username=bob", "nickname=鲍勃", "USER", "ENABLED", "<redacted>")
                .doesNotContain(PLAINTEXT);
    }

    @Test
    void resetPasswordRequestNeverRendersThePassword() {
        String rendered = new ResetPasswordRequest(PLAINTEXT).toString();

        assertThat(rendered).contains("<redacted>").doesNotContain(PLAINTEXT);
    }
}
