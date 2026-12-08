package com.mayday.frameset;

import java.io.IOException;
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
 * <p>为 MariaDB 适配会话持久化仓储，并兼容历史上由旧包名 {@code studio.frameset} 序列化的用户会话主体。</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SessionConfiguration {
    /**
     * 使用 MySQL/MariaDB 专用会话仓储自定义器，适配 MariaDB SQL 语法。
     */
    @Bean
    MySqlJdbcIndexedSessionRepositoryCustomizer mariadbSessionRepositoryCustomizer() {
        return new MySqlJdbcIndexedSessionRepositoryCustomizer();
    }

    /**
     * 自定义会话属性反序列化器，将历史包名映射到当前 {@code com.mayday.frameset} 包下的会话用户类。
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
                return stream.readObject();
            } catch (ClassNotFoundException error) {
                throw new IOException("Unable to resolve a persisted session attribute", error);
            }
        }));
        return conversions;
    }
}
