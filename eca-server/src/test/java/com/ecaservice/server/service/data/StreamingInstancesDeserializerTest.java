package com.ecaservice.server.service.data;

import com.ecaservice.server.model.entity.InstancesInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import eca.data.file.model.InstancesModel;
import lombok.Cleanup;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import weka.core.Instances;

import java.io.IOException;
import java.io.InputStream;

import static com.ecaservice.server.InstancesAssertionUtils.assertInstancesModel;
import static com.ecaservice.server.TestHelperUtils.CREDIT_JSON;
import static com.ecaservice.server.TestHelperUtils.createInstancesInfo;

/**
 * Unit tests for {@link StreamingInstancesDeserializer} class.
 *
 * @author Roman Batygin
 */
class StreamingInstancesDeserializerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void testDeserializeInstances() throws IOException {
        InstancesModel instancesModel = loadInstancesModel();
        InstancesInfo instancesInfo = createInstancesInfo();
        ClassLoader classLoader = ClassLoader.getSystemClassLoader();
        @Cleanup InputStream inputStream = classLoader.getResourceAsStream(CREDIT_JSON);
        StreamingInstancesDeserializer deserializer = new StreamingInstancesDeserializer(objectMapper, instancesInfo);
        Instances instances = deserializer.deserialize(inputStream, Instances.class);
        assertInstancesModel(instances, instancesModel);
    }

    @SneakyThrows
    private InstancesModel loadInstancesModel() {
        ClassLoader classLoader = ClassLoader.getSystemClassLoader();
        @Cleanup InputStream inputStream = classLoader.getResourceAsStream("data/credit.json");
        return objectMapper.readValue(inputStream, InstancesModel.class);
    }
}
