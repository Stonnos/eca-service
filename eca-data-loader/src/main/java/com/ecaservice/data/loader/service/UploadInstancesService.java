package com.ecaservice.data.loader.service;

import com.ecaservice.common.web.exception.FileProcessingException;
import com.ecaservice.common.web.exception.InternalServiceUnavailableException;
import com.ecaservice.common.web.exception.InvalidFileException;
import com.ecaservice.data.loader.dto.UploadInstancesResponseDto;
import com.ecaservice.data.loader.entity.InstancesEntity;
import com.ecaservice.data.loader.mapping.InstancesMapper;
import com.ecaservice.data.loader.repository.InstancesRepository;
import com.ecaservice.data.loader.validation.InstancesValidationContext;
import com.ecaservice.data.loader.validation.StreamingInstancesValidator;
import com.ecaservice.s3.client.minio.exception.ObjectStorageException;
import com.ecaservice.s3.client.minio.model.UploadObject;
import com.ecaservice.s3.client.minio.service.MinioStorageService;
import io.micrometer.tracing.annotation.NewSpan;
import lombok.Cleanup;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.UUID;

import static com.ecaservice.common.web.util.FileUtils.openInputStream;

/**
 * Instances upload service.
 *
 * @author Roman Batygin
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadInstancesService {

    private static final String INSTANCES_OBJECT_PATH_FORMAT = "instances/instances-%s.json";
    private static final String JSON_EXTENSION = "json";

    private final MinioStorageService minioStorageService;
    private final StreamingInstancesValidator streamingInstancesValidator;
    private final InstancesMapper instancesMapper;
    private final InstancesRepository instancesRepository;

    /**
     * Uploads instances to storage.
     *
     * @param instancesFile - instances file
     * @return upload response dto
     */
    @NewSpan
    public UploadInstancesResponseDto uploadInstances(MultipartFile instancesFile) {
        String fileExtension = FilenameUtils.getExtension(instancesFile.getOriginalFilename());
        if (!JSON_EXTENSION.equals(fileExtension)) {
            throw new InvalidFileException(String.format("Invalid file [%s] extension. File must be in json format",
                    instancesFile.getOriginalFilename()));
        }
        try {
            String md5Hash = md5Hash(instancesFile);
            var instancesEntity = instancesRepository.findByMd5Hash(md5Hash);
            if (instancesEntity != null) {
                log.info(
                        "Instances file [{}] with md5 hash [{}] is already uploaded. Instances uuid [{}]",
                        instancesFile.getOriginalFilename(), md5Hash, instancesEntity.getUuid());
            } else {
                InstancesValidationContext instancesValidationContext = validate(instancesFile);
                String uuid = UUID.randomUUID().toString();
                String objectPath = String.format(INSTANCES_OBJECT_PATH_FORMAT, uuid);
                log.info("Starting to upload instances file [{}] with uuid [{}], md5 hash [{}] object path [{}]",
                        instancesFile.getOriginalFilename(), uuid, md5Hash, objectPath);
                uploadInstancesToS3(objectPath, instancesFile);
                instancesEntity = createAndSaveInstancesEntity(uuid, objectPath, md5Hash, instancesValidationContext);
                log.info("Instances file [{}] has been uploaded with uuid [{}], md5 hash [{}] object path [{}]",
                        instancesFile.getOriginalFilename(), uuid, md5Hash, objectPath);
            }
            return new UploadInstancesResponseDto(instancesEntity.getUuid(), md5Hash);
        } catch (IOException ex) {
            log.error("There was an error while load data from file {}: {}", instancesFile.getOriginalFilename(),
                    ex.getMessage(), ex);
            throw new FileProcessingException(ex.getMessage());
        } catch (ObjectStorageException ex) {
            log.error("Object storage error while load data from file {}: {}", instancesFile.getOriginalFilename(),
                    ex.getMessage(), ex);
            throw new InternalServiceUnavailableException(ex.getMessage());
        }
    }

    private InstancesValidationContext validate(MultipartFile instancesFile) throws IOException {
        @Cleanup InputStream inputStream = new BufferedInputStream(instancesFile.getInputStream());
        return streamingInstancesValidator.parseAndValidate(inputStream);
    }

    private String md5Hash(MultipartFile instancesFile) throws IOException {
        @Cleanup InputStream inputStream = instancesFile.getInputStream();
        return DigestUtils.md5DigestAsHex(inputStream);
    }

    private InstancesEntity createAndSaveInstancesEntity(String uuid,
                                                         String objectPath,
                                                         String md5Hash,
                                                         InstancesValidationContext instancesValidationContext) {
        var instancesEntity = new InstancesEntity();
        instancesEntity.setRelationName(instancesValidationContext.getRelationName());
        instancesEntity.setNumInstances(instancesValidationContext.getNumInstances());
        instancesEntity.setNumAttributes(instancesValidationContext.getAttributes().size());
        var classAttribute = instancesValidationContext.getAttributes()
                .stream()
                .filter(attributeModel -> attributeModel.getName()
                        .equals(instancesValidationContext.getClassName()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        String.format("Class attribute [%s] not found in instances [%s] attributes set",
                                instancesValidationContext.getClassName(),
                                instancesValidationContext.getRelationName())));
        instancesEntity.setNumClasses(classAttribute.getValues().size());
        instancesEntity.setClassName(instancesValidationContext.getClassName());
        instancesEntity.setUuid(uuid);
        instancesEntity.setObjectPath(objectPath);
        instancesEntity.setMd5Hash(md5Hash);
        instancesEntity.setAttributes(instancesMapper.map(instancesValidationContext.getAttributes()));
        instancesEntity.setCreated(LocalDateTime.now());
        return instancesRepository.save(instancesEntity);
    }

    private void uploadInstancesToS3(String objectPath, MultipartFile instancesFile) {
        minioStorageService.uploadObject(
                UploadObject.builder()
                        .objectPath(objectPath)
                        .inputStream(() -> openInputStream(instancesFile))
                        .contentType(MediaType.APPLICATION_OCTET_STREAM_VALUE)
                        .size(instancesFile.getSize())
                        .build()
        );
    }
}
