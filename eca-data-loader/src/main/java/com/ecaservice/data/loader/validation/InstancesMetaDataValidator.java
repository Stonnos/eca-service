package com.ecaservice.data.loader.validation;

import com.ecaservice.data.loader.exception.InvalidTrainDataFormatException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import static com.ecaservice.data.loader.validation.InstancesValidatorOrders.META_DATA_VALIDATOR_ORDER;

/**
 * Instances meta data validator.
 *
 * @author Roman Batygin
 */
@Component
@Order(META_DATA_VALIDATOR_ORDER)
public class InstancesMetaDataValidator implements InstancesValidator {

    @Override
    public void validate(InstancesValidationContext validationContext) {
        if (StringUtils.isEmpty(validationContext.getRelationName())) {
            throw new InvalidTrainDataFormatException("Got empty relation name");
        }
        if (CollectionUtils.isEmpty(validationContext.getAttributes())) {
            throw new InvalidTrainDataFormatException("Got empty attributes list");
        }
        if (StringUtils.isEmpty(validationContext.getClassName())) {
            throw new InvalidTrainDataFormatException("Got empty class name");
        }
    }
}
