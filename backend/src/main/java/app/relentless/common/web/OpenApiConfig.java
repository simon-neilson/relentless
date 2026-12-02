package app.relentless.common.web;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI description of the API, served at {@code /v3/api-docs} outside production. The Flutter
 * client is generated from it.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(title = "Relentless API", version = "v1", description = "Backend for the Relentless app"),
        security = @SecurityRequirement(name = OpenApiConfig.BEARER))
@SecurityScheme(name = OpenApiConfig.BEARER, type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
class OpenApiConfig {

    static final String BEARER = "bearer";

    static {
        // CurrentUser comes from the access token, not from the request.
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
    }

    /**
     * Adds {@code null} to the values of every enum property that may be null.
     *
     * <p>{@code @Schema(nullable = true)} gives a property the type {@code ["string", "null"]}, but in
     * JSON Schema an enum allows only the values it lists. Without {@code null} in that list the
     * generated Flutter client rejects a null enum, such as a profile with no sex set.
     */
    @Bean
    OpenApiCustomizer nullableEnumsListNull() {
        return openApi -> {
            for (Schema<?> schema : openApi.getComponents().getSchemas().values()) {
                if (schema.getProperties() == null) {
                    continue;
                }
                for (Schema<?> property : schema.getProperties().values()) {
                    boolean nullableEnum = property.getEnum() != null
                            && property.getTypes() != null
                            && property.getTypes().contains("null");
                    if (nullableEnum && !property.getEnum().contains(null)) {
                        property.addEnumItemObject(null);
                    }
                }
            }
        };
    }

    /**
     * Writes a nullable object property as {@code anyOf: [{$ref}, {type: null}]}.
     *
     * <p>{@code @Schema(nullable = true)} on a property whose type is another schema, such as {@code
     * Explanation.bmr}, would otherwise leave a bare {@code $ref}, and the generated Flutter client
     * would fail on the {@code null} the API writes.
     */
    @Bean
    OpenApiCustomizer nullableRefsAllowNull() {
        return openApi -> {
            for (Schema<?> schema : openApi.getComponents().getSchemas().values()) {
                if (schema.getProperties() == null) {
                    continue;
                }
                schema.getProperties().replaceAll((name, property) -> {
                    boolean nullable = Boolean.TRUE.equals(property.getNullable())
                            || (property.getTypes() != null
                                    && property.getTypes().contains("null"));
                    if (property.get$ref() == null || !nullable) {
                        return property;
                    }
                    Schema<Object> ref = new Schema<>();
                    ref.set$ref(property.get$ref());
                    Schema<Object> none = new Schema<>();
                    none.addType("null");
                    Schema<Object> either = new Schema<>();
                    either.addAnyOfItem(ref);
                    either.addAnyOfItem(none);
                    return either;
                });
            }
        };
    }
}
