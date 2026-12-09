package in.resolve;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.jackson.autoconfigure.JsonFactoryBuilderCustomizer;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.type.LogicalType;

@SpringBootApplication
public class ResolveApplication {
    @Bean
    JsonFactoryBuilderCustomizer jsonLimits() {
        return builder -> builder.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(StreamReadConstraints.builder().maxDocumentLength(32 * 1024)
                        .maxNestingDepth(16).maxStringLength(32 * 1024).build());
    }

    @Bean
    JsonMapperBuilderCustomizer strictTextFields() {
        return builder -> builder.withCoercionConfig(LogicalType.Textual, coercion -> coercion
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail));
    }

    @Bean
    @Profile("!local")
    FlywayConfigurationCustomizer separateMigrationRole(Environment environment) {
        return configuration -> {
            var user = environment.getProperty("spring.flyway.user", "");
            var password = environment.getProperty("spring.flyway.password", "");
            if (user.isBlank() || password.isBlank()) {
                throw new IllegalStateException("Flyway requires RESOLVE_MIGRATION_USER and RESOLVE_MIGRATION_PASSWORD");
            }
            if (user.equals(environment.getProperty("spring.datasource.username"))) {
                throw new IllegalStateException("Flyway requires a role distinct from the application database role");
            }
        };
    }

    public static void main(String[] args) {
        SpringApplication.run(ResolveApplication.class, args);
    }
}
