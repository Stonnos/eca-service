package com.ecaservice.data.loader.validation;

import com.ecaservice.data.loader.exception.InvalidTrainDataFormatException;
import com.google.common.math.DoubleMath;
import eca.data.file.model.AttributeModel;
import eca.data.file.model.AttributeType;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

import static com.ecaservice.data.loader.validation.InstancesValidatorOrders.DATA_VALIDATOR_ORDER;

/**
 * Instances data validator.
 *
 * @author Roman Batygin
 */
@Component
@Order(DATA_VALIDATOR_ORDER)
@RequiredArgsConstructor
public class InstancesDataValidator implements InstancesValidator {

    @Override
    public void validate(InstancesValidationContext validationContext) {
        int numAttributes = validationContext.getAttributes().size();
        try {
            validationContext.processInstancesStream((instanceModel, rowIdx) -> {
                int actualValuesSize = instanceModel.getValues() != null ? instanceModel.getValues().size() : 0;
                if (actualValuesSize != numAttributes) {
                    throw new InvalidTrainDataFormatException(
                            String.format(
                                    "Instance values list must contains [%d] values! Actual is [%d]. Row index [%d]",
                                    numAttributes, actualValuesSize, rowIdx));
                }
                for (int attrIdx = 0; attrIdx < actualValuesSize; attrIdx++) {
                    AttributeModel attributeModel = validationContext.getAttributes().get(attrIdx);
                    Double value = instanceModel.getValues().get(attrIdx);
                    validateValue(attributeModel, value, rowIdx, attrIdx);
                }
            });
        } catch (IOException ex) {
            throw new InvalidTrainDataFormatException(
                    "Error while parsing instances stream: %s".formatted(ex.getMessage()));
        }
    }

    private void validateValue(AttributeModel attributeModel, Double value, int rowIdx, int attrIdx) {

        if (AttributeType.NOMINAL.equals(attributeModel.getType()) && value != null
                && !isValidNominalCode(value, attributeModel)) {
            String errorMessage = String.format(
                    "Invalid nominal value [%s] at row [%d], attribute [%s] index [%d]. Value must be integer value in interval [%d, %d]",
                    value, rowIdx, attributeModel.getName(), attrIdx, 0, attributeModel.getValues().size() - 1);
            throw new InvalidTrainDataFormatException(errorMessage);
        }
    }

    private boolean isValidNominalCode(Double value, AttributeModel attributeModel) {
        return DoubleMath.isMathematicalInteger(value) && value >= 0 && value < attributeModel.getValues().size();
    }
}
