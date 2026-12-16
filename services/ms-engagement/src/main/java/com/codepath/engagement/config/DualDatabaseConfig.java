package com.codepath.engagement.config;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Configuracion dual aislada (ADR-001, RF-ENC-12):
 * - Pool @Primary JPA + Flyway sobre db_engagement.
 * - Pool JDBC + Flyway independiente sobre db_surveys_anon (sin JPA ni FK).
 */
@Configuration
@EnableTransactionManagement
@EnableJpaRepositories(
        basePackages = "com.codepath.engagement.domain.repository",
        entityManagerFactoryRef = "engagementEntityManagerFactory",
        transactionManagerRef = "engagementTransactionManager"
)
public class DualDatabaseConfig {

    @Primary
    @Bean
    @ConfigurationProperties("app.datasource.engagement")
    public DataSourceProperties engagementDataSourceProperties() {
        return new DataSourceProperties();
    }

    @Primary
    @Bean(name = "engagementDataSource")
    public DataSource engagementDataSource(
            @Qualifier("engagementDataSourceProperties") DataSourceProperties properties
    ) {
        HikariDataSource ds = properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        ds.setPoolName("hikari-db-engagement");
        return ds;
    }

    @Bean(name = "engagementFlyway", initMethod = "migrate")
    public Flyway engagementFlyway(@Qualifier("engagementDataSource") DataSource engagementDataSource) {
        return Flyway.configure()
                .dataSource(engagementDataSource)
                .locations("classpath:db/migration/engagement")
                .load();
    }

    @Primary
    @Bean(name = "engagementEntityManagerFactory")
    @DependsOn("engagementFlyway")
    public LocalContainerEntityManagerFactoryBean engagementEntityManagerFactory(
            @Qualifier("engagementDataSource") DataSource engagementDataSource
    ) {
        LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
        emf.setDataSource(engagementDataSource);
        emf.setPackagesToScan("com.codepath.engagement.domain.model");
        emf.setPersistenceUnitName("engagement");

        HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
        vendorAdapter.setGenerateDdl(false);
        emf.setJpaVendorAdapter(vendorAdapter);

        Map<String, Object> jpaProps = new LinkedHashMap<>();
        jpaProps.put("hibernate.hbm2ddl.auto", "validate");
        jpaProps.put("hibernate.jdbc.time_zone", "UTC");
        jpaProps.put("hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy");
        jpaProps.put("hibernate.implicit_naming_strategy",
                "org.springframework.boot.orm.jpa.hibernate.SpringImplicitNamingStrategy");
        emf.setJpaPropertyMap(jpaProps);
        return emf;
    }

    @Primary
    @Bean(name = "engagementTransactionManager")
    public PlatformTransactionManager engagementTransactionManager(
            @Qualifier("engagementEntityManagerFactory") EntityManagerFactory entityManagerFactory
    ) {
        return new JpaTransactionManager(entityManagerFactory);
    }

    @Bean
    @ConfigurationProperties("app.datasource.surveys-anon")
    public DataSourceProperties surveysAnonDataSourceProperties() {
        return new DataSourceProperties();
    }

    @Bean(name = "surveysAnonDataSource")
    public DataSource surveysAnonDataSource(
            @Qualifier("surveysAnonDataSourceProperties") DataSourceProperties properties
    ) {
        HikariDataSource ds = properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        ds.setPoolName("hikari-db-surveys-anon");
        return ds;
    }

    @Bean(name = "surveysAnonFlyway", initMethod = "migrate")
    public Flyway surveysAnonFlyway(@Qualifier("surveysAnonDataSource") DataSource surveysAnonDataSource) {
        return Flyway.configure()
                .dataSource(surveysAnonDataSource)
                .locations("classpath:db/migration/surveys_anon")
                .load();
    }

    @Bean(name = "surveysAnonJdbcTemplate")
    @DependsOn("surveysAnonFlyway")
    public NamedParameterJdbcTemplate surveysAnonJdbcTemplate(
            @Qualifier("surveysAnonDataSource") DataSource surveysAnonDataSource
    ) {
        return new NamedParameterJdbcTemplate(surveysAnonDataSource);
    }
}
