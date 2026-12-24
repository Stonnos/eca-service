package com.ecaservice.data.loader.validation;

import com.ecaservice.data.loader.exception.InvalidTrainDataFormatException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import eca.data.file.model.AttributeModel;
import eca.data.file.model.InstanceModel;
import lombok.Getter;

import java.io.IOException;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Holds metadata and streaming parsing state for validating training dataset instances.
 * <p>
 * Encapsulates dataset metadata ({@code relationName}, {@code className}, {@code attributes})
 * along with the underlying {@link JsonParser} to read and validate instances on the fly
 * without loading the entire dataset into memory.
 */
@Getter
public class InstancesValidationContext {

    private static final String ERROR_EMPTY_DATA_LIST = "Got empty data list";
    private static final String ERROR_INSTANCES_NOT_ARRAY = "'instances' must be an array";

    private final String relationName;
    private final String className;
    private final List<AttributeModel> attributes;
    private final JsonParser parser;
    private final ObjectMapper objectMapper;

    private int numInstances = 0;

    /**
     * Constructs a new validation context with dataset metadata and JSON parsing resources.
     *
     * @param relationName the name of the dataset relation
     * @param className    the target class attribute name
     * @param attributes   the list of dataset attribute definitions
     * @param parser       the {@link JsonParser} positioned at the {@code instances} token, or {@code null} if absent
     * @param objectMapper the {@link ObjectMapper} used to deserialize individual {@link InstanceModel} items
     */
    public InstancesValidationContext(String relationName,
                                      String className,
                                      List<AttributeModel> attributes,
                                      JsonParser parser,
                                      ObjectMapper objectMapper) {
        this.relationName = relationName;
        this.className = className;
        this.attributes = attributes;
        this.parser = parser;
        this.objectMapper = objectMapper;
    }

    /**
     * Iterates over the {@code instances} JSON array in a streaming manner and passes each deserialized
     * row along with its zero-based index to the provided consumer.
     *
     * @param rowConsumer callback accepting each parsed {@link InstanceModel} and its row index
     * @throws IOException                     if an I/O error occurs or JSON deserialization fails
     * @throws InvalidTrainDataFormatException if {@code instances} is missing, {@code null}, not a JSON array,
     *                                         or contains zero elements
     */
    public void processInstancesStream(BiConsumer<InstanceModel, Integer> rowConsumer) throws IOException {
        if (parser == null || parser.currentToken() == JsonToken.VALUE_NULL) {
            throw new InvalidTrainDataFormatException(ERROR_EMPTY_DATA_LIST);
        }
        if (parser.currentToken() != JsonToken.START_ARRAY) {
            throw new InvalidTrainDataFormatException(ERROR_INSTANCES_NOT_ARRAY);
        }
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            InstanceModel row = objectMapper.readValue(parser, InstanceModel.class);
            rowConsumer.accept(row, numInstances);
            numInstances++;
        }
        if (numInstances == 0) {
            throw new InvalidTrainDataFormatException(ERROR_EMPTY_DATA_LIST);
        }
    }
}
