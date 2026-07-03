package com.scheduler.common.config;

import com.fasterxml.jackson.datatype.hibernate6.Hibernate6Module;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Without this, Jackson tries to serialize uninitialized lazy JPA proxies
 * (e.g. Job -> Queue -> Project -> Organization) after the Hibernate
 * session has already closed, throwing LazyInitializationException. This
 * module tells Jackson to serialize un-loaded lazy associations as null
 * instead of forcing (and failing) their initialization.
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Hibernate6Module hibernate6Module() {
        Hibernate6Module module = new Hibernate6Module();
        module.configure(Hibernate6Module.Feature.FORCE_LAZY_LOADING, false);
        return module;
    }
}
