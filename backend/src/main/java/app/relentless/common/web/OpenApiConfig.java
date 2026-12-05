package app.relentless.common.web;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
     * Marks every property of a response type that is never null as required.
     *
     * <p>springdoc lists a record component as required only when it carries a validation annotation,
     * so the generated clients saw almost every field as optional and the app guarded each one with
     * {@code ??}. A response property is non-null unless it has {@code @Schema(nullable = true)}, so it
     * is required here, and {@code ResponsesMatchTheSpec} checks every response in the integration
     * tests against that promise. Types that are also sent in a request keep their own required list:
     * a client may leave a field out of a request.
     */
    @Bean
    OpenApiCustomizer responseFieldsRequired() {
        return openApi -> {
            Map<String, Schema> schemas = openApi.getComponents().getSchemas();
            Set<String> sent = referencedFrom(requestSchemas(openApi), schemas);
            schemas.forEach((name, schema) -> {
                Map<String, Schema> properties = schema.getProperties();
                if (sent.contains(name) || properties == null) {
                    return;
                }
                properties.forEach((property, value) -> {
                    List<String> required = schema.getRequired();
                    if (neverNull(value, schemas) && (required == null || !required.contains(property))) {
                        schema.addRequiredItem(property);
                    }
                });
            });
        };
    }

    /** True for a property with a type or a reference that doesn't allow null; false for "any value". */
    private static boolean neverNull(Schema property, Map<String, Schema> schemas) {
        String ref = property.get$ref();
        if (ref != null && isAnyValue(schemas.get(ref.substring(ref.lastIndexOf('/') + 1)))) {
            return false;
        }
        boolean typed = ref != null || !isAnyValue(property);
        boolean nullable = Boolean.TRUE.equals(property.getNullable())
                || "null".equals(property.getType())
                || (property.getTypes() != null && property.getTypes().contains("null"));
        return typed && !nullable;
    }

    /** True for a schema that allows any JSON value, null included, such as a {@code JsonNode}. */
    private static boolean isAnyValue(Schema schema) {
        return schema == null
                || (schema.get$ref() == null
                        && schema.getType() == null
                        && (schema.getTypes() == null || schema.getTypes().isEmpty())
                        && schema.getProperties() == null);
    }

    /** The schemas of every request body and parameter. */
    private static Deque<Schema<?>> requestSchemas(OpenAPI openApi) {
        Deque<Schema<?>> found = new ArrayDeque<>();
        if (openApi.getPaths() == null) {
            return found;
        }
        openApi.getPaths().values().forEach(path -> {
            for (Operation operation : path.readOperations()) {
                if (operation.getRequestBody() != null) {
                    addContent(operation.getRequestBody().getContent(), found);
                }
                if (operation.getParameters() != null) {
                    for (Parameter parameter : operation.getParameters()) {
                        if (parameter.getSchema() != null) {
                            found.add(parameter.getSchema());
                        }
                        addContent(parameter.getContent(), found);
                    }
                }
            }
        });
        return found;
    }

    private static void addContent(Content content, Deque<Schema<?>> found) {
        if (content == null) {
            return;
        }
        for (MediaType media : content.values()) {
            if (media.getSchema() != null) {
                found.add(media.getSchema());
            }
        }
    }

    /** The names of the component schemas reachable from {@code start}. */
    private static Set<String> referencedFrom(Deque<Schema<?>> start, Map<String, Schema> schemas) {
        Set<String> names = new HashSet<>();
        Deque<Schema<?>> todo = new ArrayDeque<>(start);
        while (!todo.isEmpty()) {
            Schema<?> schema = todo.pop();
            String ref = schema.get$ref();
            if (ref != null) {
                String name = ref.substring(ref.lastIndexOf('/') + 1);
                if (names.add(name) && schemas.get(name) != null) {
                    todo.push(schemas.get(name));
                }
            }
            if (schema.getProperties() != null) {
                schema.getProperties().values().forEach(todo::push);
            }
            if (schema.getItems() != null) {
                todo.push(schema.getItems());
            }
            if (schema.getAdditionalProperties() instanceof Schema<?> values) {
                todo.push(values);
            }
            for (List<Schema> group : Arrays.asList(schema.getAllOf(), schema.getOneOf(), schema.getAnyOf())) {
                if (group != null) {
                    group.forEach(todo::push);
                }
            }
        }
        return names;
    }
}
