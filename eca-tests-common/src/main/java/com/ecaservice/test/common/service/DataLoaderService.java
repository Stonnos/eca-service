package com.ecaservice.test.common.service;

import com.ecaservice.common.web.multipart.ByteArrayMultipartFile;
import com.ecaservice.data.loader.dto.UploadInstancesResponseDto;
import com.ecaservice.test.common.exception.DataLoaderException;
import com.ecaservice.test.common.service.api.DataLoaderApiClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.ecaservice.test.common.util.Utils.copyToByteArray;

/**
 * Data loader service.
 *
 * @author Roman Batygin
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataLoaderService {

    private final DataLoaderApiClient dataLoaderApiClient;
    private final Map<String, String> uploadedInstancesCache = new ConcurrentHashMap<>();

    /**
     * Uploads instances to data storage.
     *
     * @param resource - instances resource
     * @return instances uuid
     */
    public String uploadInstances(Resource resource) {
        String fileName = resource.getFilename();
        log.debug("Starting to upload instances file [{}] to data storage", fileName);
        return uploadedInstancesCache.computeIfAbsent(fileName, key -> {
            try {
                return internalUploadInstances(resource);
            } catch (IOException ex) {
                log.error("Error while upload instances file [{}] to data storage: {}", fileName, ex.getMessage());
                throw new DataLoaderException(ex.getMessage());
            }
        });
    }

    private String internalUploadInstances(Resource resource) throws IOException {
        String fileName = resource.getFilename();
        byte[] array = copyToByteArray(resource);
        MultipartFile trainDataFile = new ByteArrayMultipartFile(fileName, fileName, array);
        UploadInstancesResponseDto uploadInstancesResponseDto = dataLoaderApiClient.uploadInstances(trainDataFile);
        log.info("Instances file [{}] has been uploaded to data storage with uuid [{}]", fileName,
                uploadInstancesResponseDto.getUuid());
        return uploadInstancesResponseDto.getUuid();
    }
}
