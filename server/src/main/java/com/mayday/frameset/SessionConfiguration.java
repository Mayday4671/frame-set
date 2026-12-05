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

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SessionConfiguration {
    @Bean
    MySqlJdbcIndexedSessionRepositoryCustomizer mariadbSessionRepositoryCustomizer() {
        return new MySqlJdbcIndexedSessionRepositoryCustomizer();
    }

    @Bean
    GenericConversionService springSessionConversionService() {
        var conversions = new GenericConversionService();
        conversions.addConverter(new SerializingConverter());
        var loader = SessionConfiguration.class.getClassLoader();
        conversions.addConverter(new DeserializingConverter(input -> {
            try (var stream = new ConfigurableObjectInputStream(input, loader) {
                @Override
                protected Class<?> resolveClass(ObjectStreamClass descriptor) throws IOException, ClassNotFoundException {
                    // Sessions written before the package move contain the original principal class name.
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
