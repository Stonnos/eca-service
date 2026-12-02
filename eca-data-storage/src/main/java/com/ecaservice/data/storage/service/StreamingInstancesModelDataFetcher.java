package com.ecaservice.data.storage.service;

import com.ecaservice.data.storage.entity.AttributeEntity;
import com.ecaservice.data.storage.entity.AttributeTypeVisitor;
import com.ecaservice.data.storage.entity.InstancesEntity;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import eca.data.file.model.InstancesModel;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.jdbc.core.ResultSetExtractor;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import static com.ecaservice.data.storage.util.Utils.buildPaginatedSqlSelectQuery;
import static com.ecaservice.data.storage.util.Utils.createNominalAttributesIndexMap;

/**
 * Implements instances model stream fetching to file.
 *
 * @author Roman Batygin
 */
@RequiredArgsConstructor
public class StreamingInstancesModelDataFetcher {

    private static final int BATCH_SIZE = 1000;
    private static final String INSTANCES = "instances";
    private static final String ATTRIBUTES = "attributes";
    private static final String CLASS_NAME = "className";
    private static final String RELATION_NAME = "relationName";
    private static final String VALUES = "values";
    private static final int BATCH_SIZE_PARAM_INDEX = 1;
    private static final int OFFSET_PARAM_INDEX = 2;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final InstancesEntity instancesEntity;
    private final List<AttributeEntity> attributeEntities;
    private final String dateFormat;
    private final Path targetFile;

    private final InstancesModelMetaDataConverter instancesModelMetaDataConverter =
            new InstancesModelMetaDataConverter();

    /**
     * Fetch instances model stream fetching to file.
     */
    @SneakyThrows
    public void fetchData() {
        var dateTimeFormatter = DateTimeFormatter.ofPattern(dateFormat);
        Map<String, Map<String, Integer>> nominalAttributeIndexMap = createNominalAttributesIndexMap(attributeEntities);
        InstancesModel instancesModel =
                instancesModelMetaDataConverter.convert(instancesEntity, attributeEntities, dateFormat);
        try (OutputStream os = new BufferedOutputStream(Files.newOutputStream(targetFile));
             JsonGenerator generator = objectMapper.getFactory().createGenerator(os)) {

            generator.writeStartObject();
            generator.writeStringField(RELATION_NAME, instancesModel.getRelationName());
            if (instancesModel.getClassName() != null) {
                generator.writeStringField(CLASS_NAME, instancesModel.getClassName());
            }
            generator.writeFieldName(ATTRIBUTES);
            objectMapper.writeValue(generator, instancesModel.getAttributes());

            generator.writeArrayFieldStart(INSTANCES);
            var columns = attributeEntities.stream()
                    .map(AttributeEntity::getColumnName)
                    .toList();
            String batchSql = buildPaginatedSqlSelectQuery(instancesEntity, columns);
            int offset = 0;
            int fetchedRows;
            do {
                fetchedRows = jdbcTemplate.query(
                        batchSql,
                        preparedStatementSetter(offset),
                        extractor(generator, nominalAttributeIndexMap, dateTimeFormatter));

                offset += BATCH_SIZE;
            } while (fetchedRows == BATCH_SIZE);
            generator.writeEndArray();
            generator.writeEndObject();
        }
    }

    private ResultSetExtractor<Integer> extractor(JsonGenerator generator,
                                                  Map<String, Map<String, Integer>> nominalAttributeIndexMap,
                                                  DateTimeFormatter dateTimeFormatter) {
        return (ResultSet rs) -> {
            int count = 0;
            var valueExtractor = new AttributeValueExtractor(rs, dateTimeFormatter);
            try {
                while (rs.next()) {
                    generator.writeStartObject();
                    generator.writeArrayFieldStart(VALUES);

                    for (int i = 1; i <= attributeEntities.size(); i++) {
                        AttributeEntity attr = attributeEntities.get(i - 1);
                        if (rs.getObject(i) == null) {
                            generator.writeNull();
                        } else {
                            valueExtractor.setColumnIndex(i);
                            double val = getValue(attr, valueExtractor, dateTimeFormatter, nominalAttributeIndexMap);
                            generator.writeNumber(val);
                        }
                    }
                    generator.writeEndArray();
                    generator.writeEndObject();
                    count++;
                }
            } catch (IOException ex) {
                throw new IllegalStateException(ex);
            }
            return count;
        };
    }

    private PreparedStatementSetter preparedStatementSetter(int currentOffset) {
        return ps -> {
            ps.setInt(BATCH_SIZE_PARAM_INDEX, BATCH_SIZE);
            ps.setInt(OFFSET_PARAM_INDEX, currentOffset);
        };
    }

    private double getValue(AttributeEntity attributeEntity,
                            AttributeValueExtractor valueExtractor,
                            DateTimeFormatter dateTimeFormatter,
                            Map<String, Map<String, Integer>> nominalAttributeIndexMap) {
        String value = attributeEntity.getType().handle(valueExtractor);
        return switch (attributeEntity.getType()) {
            case NUMERIC -> Double.parseDouble(value);
            case NOMINAL -> getNominalValue(attributeEntity.getAttributeName(), value, nominalAttributeIndexMap);
            case DATE -> getDateValue(value, dateTimeFormatter);
        };
    }

    private double getNominalValue(String attributeName,
                                   String value,
                                   Map<String, Map<String, Integer>> nominalAttributeIndexMap) {
        var valuesMap = nominalAttributeIndexMap.get(attributeName);
        if (valuesMap == null) {
            throw new IllegalStateException(
                    String.format("Can't find attribute [%s] values index map", attributeName)
            );
        }
        Integer index = valuesMap.get(value);
        if (index == null) {
            throw new IllegalStateException(
                    String.format("Can't find attribute [%s] index for value [%s]", attributeName, value)
            );
        }
        return index.doubleValue();
    }

    private double getDateValue(String value, DateTimeFormatter dateTimeFormatter) {
        LocalDateTime dateTime = LocalDateTime.parse(value, dateTimeFormatter);
        return (double) Timestamp.valueOf(dateTime).getTime();
    }
}
