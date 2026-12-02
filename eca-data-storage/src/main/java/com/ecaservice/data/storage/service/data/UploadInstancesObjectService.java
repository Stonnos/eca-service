package com.ecaservice.data.storage.service.data;

import com.ecaservice.common.web.error.WebClientErrorHandler;
import com.ecaservice.common.web.exception.InternalServiceUnavailableException;
import com.ecaservice.data.loader.dto.DataLoaderApiErrorCode;
import com.ecaservice.data.loader.dto.UploadInstancesResponseDto;
import com.ecaservice.data.storage.exception.DataLoaderBadRequestException;
import com.ecaservice.data.storage.exception.DataLoaderException;
import com.ecaservice.data.storage.service.api.DataLoaderApiClient;
import feign.FeignException;
import feign.RetryableException;
import io.micrometer.tracing.annotation.NewSpan;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Path;

/**
 * Upload instances object service.
 *
 * @author Roman Batygin
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadInstancesObjectService {

    private final DataLoaderApiClient dataLoaderApiClient;
    private final WebClientErrorHandler webClientErrorHandler = new WebClientErrorHandler();

    /**
     * Upload instances to central data storage.
     *
     * @param instancesUuid  - instances uuid
     * @param instancesFile - instances file
     * @return upload instances response
     */
    @NewSpan
    public UploadInstancesResponseDto uploadInstances(String instancesUuid, Path instancesFile) {
        try {
            log.info("Starting to upload instances [{}] to central data storage", instancesUuid);
            var uploadInstancesResponseDto = dataLoaderApiClient.uploadInstances(instancesFile.toFile());
            log.info("Instances [{}] has been uploaded to central data storage", uploadInstancesResponseDto.getUuid());
            return uploadInstancesResponseDto;
        } catch (FeignException.ServiceUnavailable | RetryableException ex) {
            log.error("Service unavailable error [{}] while upload instances [{}] to central data storage: {}",
                    ex.getClass().getSimpleName(), instancesUuid, ex.getMessage());
            throw new InternalServiceUnavailableException(
                    String.format("Data loader unavailable while upload instances [%s] to central data storage",
                            instancesUuid));
        } catch (FeignException.BadRequest ex) {
            log.error("Bad request error while upload instances [{}] to central data storage: {}", instancesUuid,
                    ex.getMessage());
            var errorCode = webClientErrorHandler.handleBadRequest(instancesUuid, ex.contentUTF8(),
                    DataLoaderApiErrorCode.class);
            log.error("Bad request error code [{}] while upload instances [{}] to central data storage", errorCode,
                    instancesUuid);
            String errorMessage = String.format("Bad request error while upload instances [%s] to central data storage",
                    instancesUuid);
            throw new DataLoaderBadRequestException(errorCode, errorMessage);
        } catch (Exception ex) {
            log.error("Unknown error while upload instances [{}] to central data storage: {}", instancesUuid,
                    ex.getMessage());
            throw new DataLoaderException(
                    String.format("Unknown error while upload instances [%s] to central data storage", instancesUuid));
        }
    }
}
