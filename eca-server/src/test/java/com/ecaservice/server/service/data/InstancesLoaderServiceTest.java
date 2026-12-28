package com.ecaservice.server.service.data;

import com.ecaservice.s3.client.minio.databind.ObjectDeserializer;
import com.ecaservice.s3.client.minio.service.ObjectStorageService;
import com.ecaservice.server.mapping.InstancesInfoMapperImpl;
import com.ecaservice.server.service.InstancesInfoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.io.IOException;
import java.util.UUID;

import static com.ecaservice.server.TestHelperUtils.createInstancesInfo;
import static com.ecaservice.server.TestHelperUtils.loadInstances;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link InstancesLoaderService} class.
 *
 * @author Roman Batygin
 */
@ExtendWith(SpringExtension.class)
@Import({InstancesLoaderService.class, InstancesInfoMapperImpl.class, ObjectMapper.class})
class InstancesLoaderServiceTest {

    @MockitoBean
    private InstancesInfoService instancesInfoService;
    @MockitoBean
    private ObjectStorageService objectStorageService;

    @Autowired
    private InstancesLoaderService instancesLoaderService;

    @Test
    void testLoadInstances() throws IOException, ClassNotFoundException {
        var instancesModel = loadInstances();
        when(instancesInfoService.getOrSaveInstancesInfo(anyString())).thenReturn(createInstancesInfo());
        when(objectStorageService.getObject(anyString(), any(), any(ObjectDeserializer.class)))
                .thenReturn(instancesModel);
        var instances = instancesLoaderService.loadInstances(UUID.randomUUID().toString());
        assertThat(instances).isNotNull();
        assertThat(instances.numInstances()).isEqualTo(instancesModel.numInstances());
        assertThat(instances.numAttributes()).isEqualTo(instancesModel.numAttributes());
    }
}
