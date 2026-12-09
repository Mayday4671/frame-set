package com.mayday.frameset;

import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectStreamClass;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.ConfigurableObjectInputStream;
import org.springframework.core.convert.support.GenericConversionService;
import org.springframework.core.serializer.support.DeserializingConverter;
import org.springframework.core.serializer.support.SerializingConverter;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.session.jdbc.MySqlJdbcIndexedSessionRepositoryCustomizer;
import org.springframework.util.ClassUtils;

/**
 * Spring Session JDBC 与定时任务配置。
 * <p>为 MariaDB 适配会话持久化仓储，通过白名单 {@link ObjectInputFilter} 加固会话反序列化，
 * 并兼容历史上由旧包名 {@code studio.frameset} 序列化的用户会话主体。</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SessionConfiguration {
    /** Spring Session 属性反序列化允许的类白名单，阻断潜在反序列化 gadget 链 */
    private static final ObjectInputFilter SESSION_FILTER = ObjectInputFilter.Config.createFilter(
            "maxdepth=16;maxarray=1024;maxrefs=1024;"
                    + "com.mayday.frameset.account.Accounts$SessionUser;"
                    + "studio.frameset.account.Accounts$SessionUser;"
                    + "org.springframework.security.**;"
                    + "org.springframework.session.**;"
                    + "java.lang.**;java.util.**;java.time.**;java.net.URI;java.net.URL;!*"
    );

    /**
     * 使用 MySQL/MariaDB 专用会话仓储自定义器，适配 MariaDB SQL 语法。
     */
    @Bean
    MySqlJdbcIndexedSessionRepositoryCustomizer mariadbSessionRepositoryCustomizer() {
        return new MySqlJdbcIndexedSessionRepositoryCustomizer();
    }

    /**
     * 自定义会话属性反序列化器：启用严格类白名单过滤，并将历史包名映射到当前包下的会话用户类。
     */
    @Bean
    GenericConversionService springSessionConversionService() {
        var conversions = new GenericConversionService();
        conversions.addConverter(new SerializingConverter());
        var loader = SessionConfiguration.class.getClassLoader();
        conversions.addConverter(new DeserializingConverter(input -> {
            try (var stream = new ConfigurableObjectInputStream(input, loader) {
                @Override
                protected Class<?> resolveClass(ObjectStreamClass descriptor) throws IOException, ClassNotFoundException {
                    // 兼容包名重构前写入数据库的用户会话，避免老用户升级后反序列化失败。
                    if ("studio.frameset.account.Accounts$SessionUser".equals(descriptor.getName())) {
                        return ClassUtils.forName("com.mayday.frameset.account.Accounts$SessionUser", loader);
                    }
                    return super.resolveClass(descriptor);
                }
            }) {
                stream.setObjectInputFilter(SESSION_FILTER);
                return stream.readObject();
            } catch (ClassNotFoundException error) {
                throw new IOException("Unable to resolve a persisted session attribute", error);
            }
        }));
        return conversions;
    }
}
