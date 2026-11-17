package com.dayseye.server.common.json;

import java.util.ArrayList;
import java.util.Collection;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.deser.DeserializationProblemHandler;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * JSON 설정. @RejectUnknownFields가 붙은 요청에 모르는 필드가 오면 UnrecognizedPropertyException을 던진다
 * → GlobalExceptionHandler가 400 INVALID_INPUT + 필드 이름으로 응답.
 */
@Configuration(proxyBeanMethods = false)
public class JacksonConfig {

    @Bean
    JsonMapperBuilderCustomizer rejectUnknownFieldsCustomizer() {
        return builder -> builder.addHandler(new RejectUnknownFieldsHandler());
    }

    static class RejectUnknownFieldsHandler extends DeserializationProblemHandler {

        @Override
        public boolean handleUnknownProperty(DeserializationContext ctxt, JsonParser p, ValueDeserializer<?> deserializer,
                                             Object beanOrClass, String propertyName) throws JacksonException {
            Class<?> type = beanOrClass instanceof Class<?> c ? c : beanOrClass.getClass();
            if (type.isAnnotationPresent(RejectUnknownFields.class)) {
                Collection<Object> known = deserializer == null ? null : new ArrayList<>(deserializer.getKnownPropertyNames());
                throw UnrecognizedPropertyException.from(p, beanOrClass, propertyName, known);
            }
            return false;
        }
    }
}
