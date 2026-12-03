package com.ecaservice.server.service.experiment;

import com.ecaservice.server.config.ExperimentConfig;
import eca.core.ModelSerializationHelper;
import io.micrometer.tracing.annotation.NewSpan;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.nustaq.serialization.FSTConfiguration;
import org.nustaq.serialization.FSTObjectOutput;
import org.springframework.stereotype.Service;
import org.springframework.util.StopWatch;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Experiment model local storage.
 *
 * @author Roman Batyfin
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExperimentModelLocalStorage {

    private static final String ZIP = ".zip";
    private static final String MODEL = ".model";
    private static final FSTConfiguration FST_CONFIGURATION = FSTConfiguration.getDefaultConfiguration();

    private final ExperimentConfig experimentConfig;

    /**
     * Saves model file to local file storage.
     *
     * @param fileName - file name
     * @param model    - some data
     */
    @NewSpan
    public void saveModelAsZip(String fileName, Serializable model) throws IOException {
        log.info("Starting to save model to local storage zip file [{}]", fileName);
        StopWatch stopWatch = new StopWatch();
        String entryName = StringUtils.replace(fileName, ZIP, MODEL);
        Path zipPath = Path.of(experimentConfig.getExperimentLocalStoragePath(), fileName);
        Files.createDirectories(zipPath.getParent());
        try (OutputStream outputStream = Files.newOutputStream(zipPath);
             OutputStream bufferedOutputStream = new BufferedOutputStream(outputStream);
             ZipOutputStream zipOutputStream = new ZipOutputStream(bufferedOutputStream)) {
            zipOutputStream.putNextEntry(new ZipEntry(entryName));
            FSTObjectOutput out = new FSTObjectOutput(zipOutputStream, FST_CONFIGURATION);
            out.writeObject(model);
            out.flush();
            zipOutputStream.closeEntry();
        }
        log.info("Model has been saved to zip file [{}]. Total time {} ms.", zipPath.getFileName(),
                stopWatch.getTotalTimeMillis());
    }

    /**
     * Saves experiment data file to local file storage.
     *
     * @param fileName - file name
     * @param data     - some data
     */
    @NewSpan
    public void saveDataFile(String fileName, Serializable data) {
        try {
            String filePath = String.format("%s/%s", experimentConfig.getExperimentLocalStoragePath(), fileName);
            log.info("Starting to save experiment data file [{}] to local storage", filePath);
            StopWatch stopWatch = new StopWatch();
            File dataFile = new File(filePath);
            stopWatch.start();
            ModelSerializationHelper.serialize(dataFile, data);
            stopWatch.stop();
            log.info("Experiment data has been saved to file [{}]. Total time {} ms.", filePath,
                    stopWatch.getTotalTime(TimeUnit.MILLISECONDS));
            log.info("Experiment data file [{}] has been saved to local storage", filePath);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Gets experiment details data from local file storage.
     *
     * @param fileName - file name
     * @return experiment data file input stream
     */
    public InputStream getDataFileInputStream(String fileName) {
        try {
            log.info("Starting to get experiment data [{}] from local file storage", fileName);
            File file = getDataFile(fileName);
            return new FileInputStream(file);
        } catch (FileNotFoundException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Deletes experiment model from local storage.
     *
     * @param fileName - experiment request id
     */
    @NewSpan
    public void deleteDataFile(String fileName) {
        File file = getDataFile(fileName);
        deleteFile(file);
    }

    private File getDataFile(String fileName) {
        return new File(String.format("%s/%s", experimentConfig.getExperimentLocalStoragePath(), fileName));
    }

    private void deleteFile(File file) {
        log.info("Starting to delete experiment file [{}] from local file storage", file.getAbsolutePath());
        FileUtils.deleteQuietly(file);
        log.info("Experiment model file [{}] has been deleted from local file storage", file.getAbsolutePath());
    }
}
