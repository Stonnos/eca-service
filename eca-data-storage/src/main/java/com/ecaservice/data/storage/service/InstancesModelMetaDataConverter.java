package com.ecaservice.data.storage.service;

import com.ecaservice.data.storage.entity.AttributeEntity;
import com.ecaservice.data.storage.entity.AttributeTypeVisitor;
import com.ecaservice.data.storage.entity.AttributeValueEntity;
import com.ecaservice.data.storage.entity.InstancesEntity;
import eca.data.file.model.AttributeModel;
import eca.data.file.model.AttributeType;
import eca.data.file.model.InstancesModel;
import lombok.RequiredArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.google.common.collect.Lists.newArrayList;

/**
 * Implements instances model meta data converter.
 *
 * @author Roman Batygin
 */
@RequiredArgsConstructor
public class InstancesModelMetaDataConverter  {

    public InstancesModel convert(InstancesEntity instancesEntity,
                                  List<AttributeEntity> attributeEntities,
                                  String dateFormat) {
        ArrayList<AttributeModel> attributes = createAttributes(instancesEntity, attributeEntities, dateFormat);
        InstancesModel instancesModel = new InstancesModel();
        instancesModel.setInstances(newArrayList());
        instancesModel.setRelationName(instancesEntity.getRelationName());
        instancesModel.setAttributes(attributes);
        if (instancesEntity.getClassAttribute() != null) {
            instancesModel.setClassName(instancesEntity.getClassAttribute().getAttributeName());
        }
        return instancesModel;
    }

    private ArrayList<AttributeModel> createAttributes(InstancesEntity instancesEntity,
                                                       List<AttributeEntity> attributeEntities,
                                                       String dateFormat) {
        return IntStream.range(0, instancesEntity.getNumAttributes())
                .mapToObj(i -> {
                    var attributeEntity = attributeEntities.get(i);
                    return createAttribute(attributeEntity, dateFormat);
                })
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private AttributeModel createAttribute(AttributeEntity attributeEntity, String dateFormat) {
        return attributeEntity.getType().handle(new AttributeTypeVisitor<AttributeModel>() {
            @Override
            public AttributeModel caseNumeric() {
                AttributeModel attributeModel = createAttributeModel();
                attributeModel.setType(AttributeType.NUMERIC);
                return attributeModel;
            }

            @Override
            public AttributeModel caseNominal() {
                AttributeModel attributeModel = createAttributeModel();
                attributeModel.setType(AttributeType.NOMINAL);
                var values = attributeEntity.getValues()
                        .stream()
                        .map(AttributeValueEntity::getValue)
                        .collect(Collectors.toList());
                attributeModel.setValues(values);
                return attributeModel;
            }

            @Override
            public AttributeModel caseDate() {
                AttributeModel attributeModel = createAttributeModel();
                attributeModel.setType(AttributeType.DATE);
                attributeModel.setDateFormat(dateFormat);
                return attributeModel;
            }

            AttributeModel createAttributeModel() {
                AttributeModel attributeModel = new AttributeModel();
                attributeModel.setName(attributeEntity.getAttributeName());
                return attributeModel;
            }
        });
    }
}
