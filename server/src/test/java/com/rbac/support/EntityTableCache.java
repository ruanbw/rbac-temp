package com.rbac.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 让 MyBatis-Plus 的 lambda 条件构造器在单元测试里可用。
 * <p>
 * {@code Wrappers.<Client>lambdaQuery().eq(Client::getId, 1L)} 需要把方法引用解析成列名，而这张
 * 映射表只会在真实 mapper 初始化时建立。纯单元测试没有 MyBatis 上下文，于是要在这里显式建立它：
 * 否则测试会因为 "can not find lambda cache" 失败，而不是因为它真的在测什么。
 * <p>
 * 只影响测试进程：同一个实体只初始化一次，重复调用是幂等的。
 */
public final class EntityTableCache {

    private static final Set<Class<?>> INITIALIZED = ConcurrentHashMap.newKeySet();

    private EntityTableCache() {
    }

    public static synchronized void init(Class<?>... entities) {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        for (Class<?> entity : entities) {
            if (INITIALIZED.add(entity)) {
                TableInfoHelper.initTableInfo(assistant, entity);
            }
        }
    }
}
