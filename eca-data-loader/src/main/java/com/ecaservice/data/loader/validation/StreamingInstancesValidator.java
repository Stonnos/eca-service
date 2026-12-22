package com.ecaservice.data.loader.validation;

import com.ecaservice.data.loader.exception.InvalidTrainDataFormatException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import eca.data.file.model.AttributeModel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Streaming parser and validator for model training input data.
 * <p>
 * Reads the JSON stream without loading the entire payload into memory, extracts metadata,
 * and delegates streaming instance validation to {@link InstancesValidationService}.
 */
@Component
@RequiredArgsConstructor
public class StreamingInstancesValidator {

    private static final String FIELD_RELATION_NAME = "relationName";
    private static final String FIELD_CLASS_NAME = "className";
    private static final String FIELD_ATTRIBUTES = "attributes";
    private static final String FIELD_INSTANCES = "instances";
    private static final String ERROR_EXPECTED_ROOT_OBJECT = "Expected JSON object at root";

    private final ObjectMapper objectMapper;
    private final InstancesValidationService instancesValidationService;

    /**
     * Parses the JSON payload from the given input stream and validates its contents.
     * <p>
     * Expects metadata fields ({@code relationName}, {@code className}, {@code attributes})
     * to appear in the JSON object before the {@code instances} field. If {@code instances}
     * is absent, validation is still triggered with a {@code null} parser.
     *
     * @param inputStream the input stream containing JSON training data
     * @return the {@link InstancesValidationContext} holding extracted metadata and validation results
     * @throws IOException if an I/O error occurs or the JSON syntax is malformed
     * @throws InvalidTrainDataFormatException if the root JSON token is not an object
     */
    public InstancesValidationContext parseAndValidate(InputStream inputStream) throws IOException {
        String relationName = null;
        String className = null;
        List<AttributeModel> attributes = null;
        InstancesValidationContext context = null;
        try (JsonParser parser = objectMapper.getFactory().createParser(inputStream)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new InvalidTrainDataFormatException(ERROR_EXPECTED_ROOT_OBJECT);
            }
            while (parser.nextToken() != JsonToken.END_OBJECT) {
                String fieldName = parser.currentName();
                parser.nextToken();

                switch (fieldName) {
                    case FIELD_RELATION_NAME -> relationName = parser.getValueAsString();
                    case FIELD_CLASS_NAME -> className = parser.getValueAsString();
                    case FIELD_ATTRIBUTES -> attributes = objectMapper.readValue(parser, new TypeReference<>() {});
                    case FIELD_INSTANCES -> {
                        context = new InstancesValidationContext(
                                relationName, className, attributes, parser, objectMapper);
                        instancesValidationService.validate(context);
                    }
                    default -> parser.skipChildren();
                }
            }
            if (context == null) {
                context = new InstancesValidationContext(
                        relationName, className, attributes, null, objectMapper);
                instancesValidationService.validate(context);
            }
        }
        return context;
    }
}