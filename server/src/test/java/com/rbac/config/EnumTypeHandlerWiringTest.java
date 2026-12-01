package com.rbac.config;

import com.rbac.entity.rbac.RoleStatus;
import com.rbac.entity.user.UserStatus;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.type.TypeHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The status columns are VARCHAR with a CHECK constraint, so the stock EnumTypeHandler is enough:
 * it binds the Java enum name with setString and reads it back by name. Two things have to stay
 * true, and both are wiring rather than code: no custom handler may be configured, and the
 * registry must resolve a Java enum class without entity metadata, because wrapper
 * parameters (the {@code set(...)} path) are bound by their runtime class only.
 * <p>
 * MyBatis-Plus wraps the configured handler in a {@code CompositeEnumTypeHandler}, so the
 * assertion is on the SQL it produces, not on the handler class.
 */
@SpringBootTest
@ActiveProfiles("test")
class EnumTypeHandlerWiringTest {

    @Autowired
    private SqlSessionFactory sqlSessionFactory;

    private <E extends Enum<E>> TypeHandler<E> handlerFor(Class<E> type) {
        TypeHandler<E> handler = sqlSessionFactory.getConfiguration()
                .getTypeHandlerRegistry().getTypeHandler(type);
        assertThat(handler).as("handler for %s", type.getSimpleName()).isNotNull();
        return handler;
    }

    @Test
    void enumParametersAreSentByName() throws Exception {
        PreparedStatement statement = mock(PreparedStatement.class);

        handlerFor(UserStatus.class).setParameter(statement, 3, UserStatus.DISABLED, null);

        verify(statement).setString(3, "DISABLED");
    }

    @Test
    void enumColumnsAreReadBackByName() throws Exception {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getString("status")).thenReturn("DISABLED");

        assertThat(handlerFor(RoleStatus.class).getResult(resultSet, "status"))
                .isEqualTo(RoleStatus.DISABLED);
    }
}
