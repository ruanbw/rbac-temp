package com.rbac.common.audit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The target id comes from either shape a service returns: an entity with {@code getId()} or a
 * record VO with {@code id()}. A create returns the VO, so without the record branch the audit
 * row would have no subject.
 */
class AuditAspectTest {

    @Test
    void readsTheIdOfAnEntity() {
        assertThat(AuditAspect.idOf(new Entity(42L))).isEqualTo("42");
    }

    @Test
    void readsTheIdOfARecord() {
        assertThat(AuditAspect.idOf(new Widget(7L))).isEqualTo("7");
    }

    @Test
    void aValueWithoutAnIdIsNotAnError() {
        assertThat(AuditAspect.idOf("no id here")).isNull();
        assertThat(AuditAspect.idOf(null)).isNull();
    }

    private record Widget(Long id) {
    }

    private static final class Entity {
        private final Long id;

        private Entity(Long id) {
            this.id = id;
        }

        public Long getId() {
            return id;
        }
    }
}
