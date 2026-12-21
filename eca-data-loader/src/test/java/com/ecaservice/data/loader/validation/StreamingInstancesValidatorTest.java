package com.ecaservice.data.loader.validation;

import com.ecaservice.data.loader.config.AppProperties;
import com.ecaservice.data.loader.exception.InvalidTrainDataFormatException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Cleanup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.io.IOException;
import java.io.InputStream;

import static com.ecaservice.data.loader.TestHelperUtils.CREDIT_JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link StreamingInstancesValidator} class.
 *
 * @author Roman Batygin
 */
@ComponentScan(basePackageClasses = InstancesValidationService.class)
@Import({AppProperties.class, StreamingInstancesValidator.class, ObjectMapper.class})
@EnableConfigurationProperties
@TestPropertySource("classpath:application.properties")
@ExtendWith(SpringExtension.class)
class StreamingInstancesValidatorTest {

    private static final int EXPECTED_NUM_INSTANCES = 1000;
    private static final String EXPECTED_RELATION_NAME = "credit";
    private static final String EXPECTED_CLASS_NAME = "class";
    private static final int EXPECTED_NUM_ATTRIBUTES = 21;

    @Autowired
    private StreamingInstancesValidator streamingInstancesValidator;

    @Test
    void testValidInstances() throws IOException {
        @Cleanup var inputStream = loadInstances(CREDIT_JSON);
        var context = streamingInstancesValidator.parseAndValidate(inputStream);
        assertThat(context).isNotNull();
        assertThat(context.getNumInstances()).isEqualTo(EXPECTED_NUM_INSTANCES);
        assertThat(context.getRelationName()).isEqualTo(EXPECTED_RELATION_NAME);
        assertThat(context.getClassName()).isEqualTo(EXPECTED_CLASS_NAME);
        assertThat(context.getAttributes()).hasSize(EXPECTED_NUM_ATTRIBUTES);
    }

    @ParameterizedTest
    @ArgumentsSource(InstancesTestDataProvider.class)
    void testValidationError(String instancesLocation) throws IOException {
        @Cleanup var inputStream = loadInstances(instancesLocation);
        assertThrows(InvalidTrainDataFormatException.class,
                () -> streamingInstancesValidator.parseAndValidate(inputStream));
    }

    private InputStream loadInstances(String location) throws IOException {
        ClassLoader classLoader = ClassLoader.getSystemClassLoader();
        return classLoader.getResourceAsStream(location);
    }
}
