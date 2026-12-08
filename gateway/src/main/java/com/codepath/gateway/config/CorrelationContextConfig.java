package com.codepath.gateway.config;

import io.micrometer.context.ContextRegistry;
import io.micrometer.context.ThreadLocalAccessor;
import jakarta.annotation.PostConstruct;
import org.slf4j.MDC;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Hooks;

/**
 * Registra el {@link ThreadLocalAccessor} de {@code correlationId} para que
 * Reactor/Netty propague el MDC entre hilos sin pérdida ni cruce entre peticiones.
 */
@Configuration
public class CorrelationContextConfig {

    public static final String CORRELATION_ID_KEY = "correlationId";

    @PostConstruct
    void registerCorrelationAccessor() {
        ContextRegistry.getInstance().registerThreadLocalAccessor(new ThreadLocalAccessor<String>() {
            @Override
            public Object key() {
                return CORRELATION_ID_KEY;
            }

            @Override
            public String getValue() {
                return MDC.get(CORRELATION_ID_KEY);
            }

            @Override
            public void setValue(String value) {
                MDC.put(CORRELATION_ID_KEY, value);
            }

            @Override
            public void setValue() {
                MDC.remove(CORRELATION_ID_KEY);
            }
        });
        Hooks.enableAutomaticContextPropagation();
    }
}
