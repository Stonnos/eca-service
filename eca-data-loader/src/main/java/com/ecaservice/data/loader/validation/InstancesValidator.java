package com.ecaservice.data.loader.validation;

import com.ecaservice.data.loader.exception.InvalidTrainDataFormatException;

/**
 * Instances validator.
 *
 * @author Roman Batygin
 */
public interface InstancesValidator {

    /**
     * Validates instances model.
     *
     * @param validationContext - validation context
     * @throws InvalidTrainDataFormatException in case if train data has invalid format
     */
    void validate(InstancesValidationContext validationContext);
}
