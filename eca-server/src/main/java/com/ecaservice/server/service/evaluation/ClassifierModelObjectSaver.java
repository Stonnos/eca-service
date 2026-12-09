package com.ecaservice.server.service.evaluation;

import com.ecaservice.s3.client.minio.model.UploadObject;
import com.ecaservice.s3.client.minio.service.MinioStorageService;
import com.ecaservice.server.config.AppProperties;
import com.ecaservice.server.config.ExperimentConfig;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.output.DeferredFileOutputStream;
import org.apache.commons.lang3.StringUtils;
import org.nustaq.serialization.FSTConfiguration;
import org.nustaq.serialization.FSTObjectOutput;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Service responsible for serializing, compressing, and uploading classifier models to MinIO object storage.
 * <p>
 * Uses deferred file buffering via {@link DeferredFileOutputStream}: as long as the compressed model
 * size does not exceed the configured threshold ({@link AppProperties#getModelInMemoryThresholdBytes()}),
 * data is kept in memory. Once the threshold is exceeded, the stream transparently spills over to a
 * temporary file in {@link ExperimentConfig#getExperimentLocalStoragePath()}, preventing
 * {@link OutOfMemoryError} when persisting large models.
 * </p>
 * <p>
 * Any temporary file created on disk is guaranteed to be deleted in a {@code finally} block
 * after the upload completes or fails.
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClassifierModelObjectSaver {

    private static final FSTConfiguration FST_CONFIGURATION = FSTConfiguration.getDefaultConfiguration();
    private static final String MODEL = ".model";
    private static final String ZIP = ".zip";

    private final AppProperties appProperties;
    private final ExperimentConfig experimentConfig;
    private final MinioStorageService minioStorageService;

    /**
     * Serializes the model object using FST, compresses it into a ZIP archive, and uploads it to MinIO.
     * <p>
     * The resulting archive contains a single entry named after {@code objectPath}. Once the output
     * stream is closed, the buffered payload is streamed to {@link MinioStorageService} without
     * copying the entire byte array into memory again.
     * </p>
     *
     * @param model      the serializable classifier model to persist (must not be {@code null})
     * @param objectPath the target object key in the MinIO bucket; also used as the ZIP entry name
     *                   and to derive the temporary file prefix
     * @throws IOException if an I/O error occurs during serialization, temporary file spill-over,
     *                     stream reading, or temporary file cleanup
     */
    public void saveModel(Serializable model, String objectPath) throws IOException {
        log.info("Starting to save model [{}] to s3", objectPath);
        String entryName = StringUtils.replace(FilenameUtils.getName(objectPath), ZIP, MODEL);
        DeferredFileOutputStream deferredFileOutputStream = createDeferredFileOutputStream(objectPath);
        try {
            try (deferredFileOutputStream; ZipOutputStream zos = new ZipOutputStream(deferredFileOutputStream)) {
                zos.putNextEntry(new ZipEntry(entryName));
                FSTObjectOutput fstObjectOutput = new FSTObjectOutput(zos, FST_CONFIGURATION);
                fstObjectOutput.writeObject(model);
                fstObjectOutput.flush();
                zos.closeEntry();
            }
            minioStorageService.uploadObject(
                    UploadObject.builder()
                            .objectPath(objectPath)
                            .inputStream(() -> getInputStream(deferredFileOutputStream))
                            .size(deferredFileOutputStream.getByteCount())
                            .contentType(MediaType.APPLICATION_OCTET_STREAM_VALUE)
                            .build()
            );
        } finally {
            deleteTempFileQuietly(deferredFileOutputStream);
        }
        log.info("Model [{}] has been saved to s3", objectPath);
    }

    private void deleteTempFileQuietly(DeferredFileOutputStream deferredStream) {
        if (!deferredStream.isInMemory() && deferredStream.getFile() != null) {
            try {
                Files.deleteIfExists(deferredStream.getFile().toPath());
                log.info("Temp file [{}] has been deleted", deferredStream.getFile().toPath());
            } catch (IOException ex) {
                log.warn("Failed to delete temporary model file: {}", deferredStream.getFile().toPath(), ex);
            }
        }
    }

    @SneakyThrows
    private InputStream getInputStream(DeferredFileOutputStream deferredFileOutputStream) {
        return deferredFileOutputStream.toInputStream();
    }

    private DeferredFileOutputStream createDeferredFileOutputStream(String objectPath) {
        int memoryThresholdBytes = appProperties.getModelInMemoryThresholdBytes();
        Path tempDir = Path.of(experimentConfig.getExperimentLocalStoragePath());
        return DeferredFileOutputStream.builder()
                .setThreshold(memoryThresholdBytes)
                .setPrefix(FilenameUtils.getBaseName(objectPath))
                .setSuffix(ZIP)
                .setDirectory(tempDir.toFile())
                .get();
    }
}