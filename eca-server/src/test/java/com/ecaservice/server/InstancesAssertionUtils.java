package com.ecaservice.server;

import eca.data.file.model.AttributeType;
import eca.data.file.model.InstancesModel;
import lombok.experimental.UtilityClass;
import weka.core.Attribute;
import weka.core.Instances;

import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Assertion utility class.
 *
 * @author Roman Batygin
 */
@UtilityClass
public class InstancesAssertionUtils {

    /**
     * Asserts instances model. Compare all values.
     *
     * @param instances      - instances
     * @param instancesModel - data list
     */
    public static void assertInstancesModel(Instances instances, InstancesModel instancesModel) {
        assertThat(instancesModel.getClassName()).isEqualTo(instances.classAttribute().name());
        assertThat(instancesModel.getAttributes()).isNotEmpty();
        assertThat(instancesModel.getAttributes()).hasSize(instances.numAttributes());
        assertInstancesModelAttributes(instances, instancesModel);
        assertInstancesModelValues(instances, instancesModel);
    }

    private static void assertInstancesModelAttributes(Instances instances, InstancesModel instancesModel) {
        IntStream.range(0, instances.numAttributes()).forEach(i -> {
            var expected = instances.attribute(i);
            var actual = instancesModel.getAttributes().get(i);
            assertThat(actual.getName()).isEqualTo(expected.name());
            assertThat(actual.getType()).isNotNull();
            switch (expected.type()) {
                case Attribute.DATE:
                    assertThat(actual.getType()).isEqualTo(AttributeType.DATE);
                    break;
                case Attribute.NOMINAL:
                    assertThat(actual.getType()).isEqualTo(AttributeType.NOMINAL);
                    assertThat(actual.getValues()).isNotEmpty();
                    assertThat(actual.getValues()).hasSize(expected.numValues());
                    IntStream.range(0, expected.numValues()).forEach(
                            j -> assertThat(actual.getValues().get(j)).isEqualTo(expected.value(j)));
                    break;
                case Attribute.NUMERIC:
                    assertThat(actual.getType()).isEqualTo(AttributeType.NUMERIC);
                    break;
                default:
                    fail(String.format("Unexpected attribute [%s] type: %d!", expected.name(), expected.type()));
            }
        });
    }

    private static void assertInstancesModelValues(Instances instances, InstancesModel instancesModel) {
        IntStream.range(0, instances.numInstances()).forEach(i -> {
            var expected = instances.instance(i);
            var actual = instancesModel.getInstances().get(i);
            IntStream.range(0, instances.numAttributes()).forEach(j -> {
                if (!expected.isMissing(j)) {
                    assertThat(actual.getValues().get(j)).isEqualTo(expected.value(j));
                } else {
                    assertThat(actual.getValues().get(j)).isNull();
                }
            });
        });
    }
}
