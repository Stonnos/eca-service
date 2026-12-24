package com.ecaservice.data.storage.service;

import com.ecaservice.data.loader.dto.UploadInstancesResponseDto;
import com.ecaservice.data.storage.AbstractJpaTest;
import com.ecaservice.data.storage.entity.InstancesEntity;
import com.ecaservice.data.storage.repository.ExportInstancesObjectRepository;
import com.ecaservice.data.storage.repository.InstancesRepository;
import com.ecaservice.data.storage.service.data.UploadInstancesObjectService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

import static com.ecaservice.data.storage.TestHelperUtils.createInstancesEntity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Unit tests for checking {@link ExportInstancesObjectService} functionality.
 *
 * @author Roman Batygin
 */
@Import(ExportInstancesObjectService.class)
class ExportInstancesObjectServiceTest extends AbstractJpaTest {

    private static final String MD_5_HASH = "3032e188204cb537f69fc7364f638641";

    @MockitoBean
    private UploadInstancesObjectService uploadInstancesObjectService;
    @MockitoBean
    private StorageService storageService;

    @Autowired
    private InstancesRepository instancesRepository;
    @Autowired
    private ExportInstancesObjectRepository exportInstancesObjectRepository;

    @Autowired
    private ExportInstancesObjectService exportInstancesObjectService;

    private InstancesEntity instancesEntity;

    @Override
    public void init() {
        instancesEntity = createInstancesEntity();
        instancesRepository.save(instancesEntity);
    }

    @Override
    public void deleteAll() {
        exportInstancesObjectRepository.deleteAll();
        instancesRepository.deleteAll();
    }

    @Test
    void testExportNewInstances() throws IOException {
        mockUploadInstances();
        var exportInstancesResponseDto
                = exportInstancesObjectService.exportValidInstances(instancesEntity.getUuid());
        assertThat(exportInstancesResponseDto).isNotNull();
        var exportInstancesObjects = exportInstancesObjectRepository.findAll();
        assertThat(exportInstancesObjects.size()).isOne();
        var exportInstancesObjectEntity = exportInstancesObjects.getFirst();
        assertThat(exportInstancesObjectEntity.getInstancesEntity()).isNotNull();
        assertThat(exportInstancesObjectEntity.getInstancesEntity().getId()).isEqualTo(instancesEntity.getId());
        assertThat(exportInstancesObjectEntity.getInstancesEntity().getLastExportedDate()).isNotNull();
        assertThat(exportInstancesObjectEntity.getExternalDataUuid()).isNotNull();
        assertThat(exportInstancesObjectEntity.getUpdatesCounter()).isEqualTo(instancesEntity.getUpdatesCounter());
    }

    @Test
    void testExportNotModifiedInstances() throws IOException {
        mockUploadInstances();
        exportInstancesObjectService.exportValidInstances(instancesEntity.getUuid());
        exportInstancesObjectService.exportValidInstances(instancesEntity.getUuid());
        var exportInstancesObjects = exportInstancesObjectRepository.findAll();
        assertThat(exportInstancesObjects.size()).isOne();
    }

    @Test
    void testExportModifiedInstances() throws IOException {
        mockUploadInstances();
        exportInstancesObjectService.exportValidInstances(instancesEntity.getUuid());
        instancesEntity.increaseUpdatesCounter();
        instancesRepository.save(instancesEntity);
        exportInstancesObjectService.exportValidInstances(instancesEntity.getUuid());
        var exportInstancesObjects = exportInstancesObjectRepository.findAll();
        assertThat(exportInstancesObjects).hasSize(2);
    }

    private void mockUploadInstances() throws IOException {
        UploadInstancesResponseDto uploadInstancesResponseDto =
                new UploadInstancesResponseDto(UUID.randomUUID().toString(), MD_5_HASH);
        when(uploadInstancesObjectService.uploadInstances(anyString(), any(Path.class)))
                .thenReturn(uploadInstancesResponseDto);
    }
}
