package com.ecaservice.server.service.data;

import com.ecaservice.s3.client.minio.databind.ObjectDeserializer;
import com.ecaservice.server.model.entity.InstancesInfo;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import eca.data.file.model.AttributeModel;
import eca.data.file.model.AttributeTypeVisitor;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import weka.core.Attribute;
import weka.core.DenseInstance;
import weka.core.Instances;
import weka.core.Utils;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Streaming instances deserializer.
 *
 * @author Roman Batygin
 */
@RequiredArgsConstructor
public class StreamingInstancesDeserializer implements ObjectDeserializer<Instances> {

    private static final String VALUES = "values";
    private static final String RELATION_NAME = "relationName";
    private static final String CLASS_NAME = "className";
    private static final String ATTRIBUTES = "attributes";
    private static final String INSTANCES = "instances";

    private final ObjectMapper objectMapper;
    private final InstancesInfo instancesInfo;

    @Override
    public Instances deserialize(InputStream inputStream, Class<Instances> targetClazz) throws IOException {
        String relationName = null;
        String className = null;
        List<AttributeModel> attributeModels = null;
        Instances instances = null;
        try (JsonParser parser = objectMapper.getFactory().createParser(inputStream)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalStateException("Expected json object at root");
            }
            while (parser.nextToken() != JsonToken.END_OBJECT) {
                String fieldName = parser.currentName();
                parser.nextToken();
                switch (fieldName) {
                    case RELATION_NAME -> relationName = parser.getValueAsString();
                    case CLASS_NAME -> className = parser.getValueAsString();
                    case ATTRIBUTES -> attributeModels = objectMapper.readValue(
                            parser, new TypeReference<>() {
                            });
                    case INSTANCES -> {
                        instances = createInstances(relationName, className, attributeModels);
                        if (parser.currentToken() != JsonToken.START_ARRAY) {
                            throw new IllegalStateException("'instances' must be an array");
                        }
                        int numAttributes = attributeModels.size();
                        while (parser.nextToken() != JsonToken.END_ARRAY) {
                            double[] rowValues = readValuesRow(parser, numAttributes);
                            instances.add(new DenseInstance(1.0, rowValues));
                        }
                    }
                    default -> parser.skipChildren();
                }
            }
        }
        if (instances == null) {
            throw new IllegalStateException("Instances data not found in json");
        }
        return instances;
    }

    private Instances createInstances(String relationName,
                                      String className,
                                      List<AttributeModel> attributeModels) {
        ArrayList<Attribute> attributes = attributeModels
                .stream()
                .map(this::convertAttribute)
                .collect(Collectors.toCollection(ArrayList::new));

        Instances instances = new Instances(relationName, attributes, instancesInfo.getNumInstances());
        if (!StringUtils.isEmpty(className)) {
            if (attributes.stream().noneMatch(attribute -> attribute.name().equals(className))) {
                throw new IllegalStateException(
                        String.format("Class attribute [%s] not found in instances [%s] attributes set",
                                className, instances.relationName()));
            }
            Attribute classAttribute = instances.attribute(className);
            instances.setClass(classAttribute);
        } else {
            instances.setClassIndex(instances.numAttributes() - 1);
        }
        return instances;
    }

    private Attribute convertAttribute(AttributeModel attributeModel) {
        if (StringUtils.isBlank(attributeModel.getName())) {
            throw new IllegalStateException("Attribute name must be not blank!");
        }
        if (attributeModel.getType() == null) {
            throw new IllegalStateException("Attribute type must be not null!");
        }
        return attributeModel.getType().handle(new AttributeTypeVisitor<>() {
            @Override
            public Attribute caseNumeric() {
                return new Attribute(attributeModel.getName());
            }

            @Override
            public Attribute caseNominal() {
                return new Attribute(attributeModel.getName(), attributeModel.getValues());
            }

            @Override
            public Attribute caseDate() {
                return new Attribute(attributeModel.getName(), attributeModel.getDateFormat());
            }
        });
    }

    private double[] readValuesRow(JsonParser parser, int numAttributes) throws IOException {
        double[] values = new double[numAttributes];
        Arrays.fill(values, Utils.missingValue());
        if (parser.currentToken() != JsonToken.START_OBJECT) {
            throw new IllegalStateException("Expected instance JSON object");
        }
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            String field = parser.currentName();
            parser.nextToken();
            if (VALUES.equals(field) && parser.currentToken() == JsonToken.START_ARRAY) {
                int idx = 0;
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    if (parser.currentToken() == JsonToken.VALUE_NULL) {
                        values[idx] = Utils.missingValue();
                    } else {
                        values[idx] = parser.getDoubleValue();
                    }
                    idx++;
                }
            } else {
                parser.skipChildren();
            }
        }
        return values;
    }
}
