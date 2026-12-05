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
import java.lang.reflect.RecordComponent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ClassUtils;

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
     * Marks the properties of a response type that Java can't leave null as required: numbers and
     * true/false held as primitives, and lists, sets and maps.
     *
     * <p>springdoc lists a record component as required only when it carries a validation annotation,
     * so the generated clients saw almost every field as optional and the app guarded each one with
     * {@code ??}. A primitive can't be null, and a collection is never sent as null (an empty one
     * instead), so those are required here, and {@code ResponsesMatchTheSpec} checks every response in
     * the integration tests against that promise. A boxed number, a text, a date or a nested object
     * stays optional unless it says otherwise: older rows can hold null where newer ones don't, such
     * as a set's entered amount from before it was recorded. Types that are also sent in a request
     * keep their own required list: a client may leave a field out of a request.
     */
    @Bean
    OpenApiCustomizer responseFieldsRequired() {
        Map<String, List<Class<?>>> records = apiRecords();
        return openApi -> {
            Map<String, Schema> schemas = openApi.getComponents().getSchemas();
            Set<String> sent = referencedFrom(requestSchemas(openApi), schemas);
            schemas.forEach((name, schema) -> {
                Map<String, Schema> properties = schema.getProperties();
                if (sent.contains(name) || properties == null) {
                    return;
                }
                Class<?> type = recordFor(records.getOrDefault(name, List.of()), properties.keySet());
                if (type == null) {
                    return;
                }
                for (RecordComponent component : type.getRecordComponents()) {
                    String property = component.getName();
                    List<String> required = schema.getRequired();
                    if (properties.containsKey(property)
                            && neverNull(component.getType())
                            && !nullable(properties.get(property))
                            && (required == null || !required.contains(property))) {
                        schema.addRequiredItem(property);
                    }
                }
            });
        };
    }

    /** True for a type whose value can't be null: a primitive, or a collection sent empty rather than null. */
    private static boolean neverNull(Class<?> type) {
        return type.isPrimitive() || Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type);
    }

    private static boolean nullable(Schema property) {
        return Boolean.TRUE.equals(property.getNullable())
                || "null".equals(property.getType())
                || (property.getTypes() != null && property.getTypes().contains("null"));
    }

    /** The app's records by simple name, as springdoc names their schemas. */
    private static Map<String, List<Class<?>>> apiRecords() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return definition.getMetadata().isIndependent();
            }
        };
        scanner.addIncludeFilter((reader, factory) ->
                Record.class.getName().equals(reader.getClassMetadata().getSuperClassName()));
        Map<String, List<Class<?>>> found = new HashMap<>();
        for (var candidate : scanner.findCandidateComponents("app.relentless")) {
            Class<?> type =
                    ClassUtils.resolveClassName(candidate.getBeanClassName(), OpenApiConfig.class.getClassLoader());
            found.computeIfAbsent(type.getSimpleName(), key -> new ArrayList<>())
                    .add(type);
        }
        return found;
    }

    /**
     * The one record among [candidates] whose components are all among the schema's [properties] (a
     * record can add properties of its own through accessors), or null when none is, or more than
     * one covers the most of them, so a record is never guessed at.
     */
    private static Class<?> recordFor(List<Class<?>> candidates, Set<String> properties) {
        List<Class<?>> matching = candidates.stream()
                .filter(type -> Arrays.stream(type.getRecordComponents())
                        .map(RecordComponent::getName)
                        .allMatch(properties::contains))
                .toList();
        if (matching.size() <= 1) {
            return matching.isEmpty() ? null : matching.getFirst();
        }
        // Several fit: the one that covers the most properties, if only one does.
        int most = matching.stream()
                .mapToInt(type -> type.getRecordComponents().length)
                .max()
                .orElse(0);
        List<Class<?>> widest = matching.stream()
                .filter(type -> type.getRecordComponents().length == most)
                .toList();
        return widest.size() == 1 ? widest.getFirst() : null;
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
