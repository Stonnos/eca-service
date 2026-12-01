package com.ecaservice.server.service.data;

import com.ecaservice.s3.client.minio.service.ObjectStorageService;
import com.ecaservice.server.model.entity.InstancesInfo;
import com.ecaservice.server.service.InstancesInfoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.tracing.annotation.NewSpan;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import weka.core.Instances;

import java.io.IOException;

/**
 * Service for loading instances from storage.
 *
 * @author Roman Batygin
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstancesLoaderService {

    private final ObjectStorageService objectStorageService;
    private final InstancesInfoService instancesInfoService;
    private final ObjectMapper objectMapper;

    /**
     * Loads instances with specified uuid.
     *
     * @param uuid - instances uuid
     * @return instances
     */
    @NewSpan
    public Instances loadInstances(String uuid) {
        log.info("Starting to load instances [{}] from data storage", uuid);
        var instancesInfo = instancesInfoService.getOrSaveInstancesInfo(uuid);
        var instances = getInstances(instancesInfo.getObjectPath(), instancesInfo);
        log.info("Instances [{}] has been loaded from data storage", uuid);
        return instances;
    }

    private Instances getInstances(String objectPath, InstancesInfo instancesInfo) {
        try {
            var instancesDeserializer = new StreamingInstancesDeserializer(objectMapper, instancesInfo);
            return objectStorageService.getObject(objectPath, Instances.class, instancesDeserializer);
        } catch (IOException | ClassNotFoundException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
