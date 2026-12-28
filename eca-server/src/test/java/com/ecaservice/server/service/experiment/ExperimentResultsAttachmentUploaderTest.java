package com.ecaservice.server.service.experiment;

import com.ecaservice.common.web.exception.EntityNotFoundException;
import com.ecaservice.s3.client.minio.service.MinioStorageService;
import com.ecaservice.server.TestHelperUtils;
import com.ecaservice.server.model.entity.EvaluationResultsAttachmentEntity;
import com.ecaservice.server.model.entity.EvaluationResultsAttachmentType;
import com.ecaservice.server.model.entity.Experiment;
import com.ecaservice.server.model.entity.ExperimentResultsEntity;
import com.ecaservice.server.repository.EvaluationResultsAttachmentRepository;
import com.ecaservice.server.repository.ExperimentRepository;
import com.ecaservice.server.repository.ExperimentResultsEntityRepository;
import com.ecaservice.server.repository.InstancesInfoRepository;
import com.ecaservice.server.service.AbstractJpaTest;
import com.ecaservice.server.service.EvaluationResultsAttachmentService;
import com.ecaservice.web.dto.model.EvaluationResultsAttachmentStatusDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.UUID;

import static com.ecaservice.server.util.EvaluationResultsAttachmentKeys.EXPERIMENT_RESULTS_KEY_FORMAT;
import static com.ecaservice.server.util.S3ObjectPaths.EXPERIMENT_RESULTS_ATTACHMENT_PATH_FORMAT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ExperimentResultsAttachmentUploader} class.
 *
 * @author Roman Batygin
 */
@Import({ExperimentResultsAttachmentUploader.class, EvaluationResultsAttachmentService.class})
class ExperimentResultsAttachmentUploaderTest extends AbstractJpaTest {

    private static final String FILE_PARAM_NAME = "file";
    private static final String ORIGINAL_FILE_NAME = "chart.png";
    private static final String EXPECTED_ATTACHMENT_FILE_NAME_FORMAT = "roc-curve-image-%d.png";
    private static final byte[] FILE_CONTENT = "sample-image-bytes".getBytes();
    private static final Long NON_EXISTENT_MODEL_ID = -1L;

    @MockitoBean
    private MinioStorageService minioStorageService;

    @Autowired
    private ExperimentResultsEntityRepository experimentResultsEntityRepository;

    @Autowired
    private ExperimentRepository experimentRepository;

    @Autowired
    private InstancesInfoRepository instancesInfoRepository;

    @Autowired
    private EvaluationResultsAttachmentRepository evaluationResultsAttachmentRepository;

    @Autowired
    private EvaluationResultsAttachmentService evaluationResultsAttachmentService;

    @Autowired
    private ExperimentResultsAttachmentUploader attachmentUploader;

    @Override
    public void deleteAll() {
        experimentResultsEntityRepository.deleteAll();
        experimentRepository.deleteAll();
        instancesInfoRepository.deleteAll();
        experimentResultsEntityRepository.deleteAll();
    }

    @Test
    void testUploadAttachmentSuccess() {
        ExperimentResultsEntity resultsEntity = saveExperimentResultsEntity();
        Experiment experiment = resultsEntity.getExperiment();
        MockMultipartFile file = new MockMultipartFile(
                FILE_PARAM_NAME,
                ORIGINAL_FILE_NAME,
                MediaType.IMAGE_PNG_VALUE,
                FILE_CONTENT
        );

        attachmentUploader.uploadAttachment(
                resultsEntity.getId(),
                file,
                EvaluationResultsAttachmentType.ROC_CURVE_IMAGE
        );

        String key = String.format(EXPERIMENT_RESULTS_KEY_FORMAT, experiment.getRequestId(), resultsEntity.getId());
        String expectedFileName = String.format(EXPECTED_ATTACHMENT_FILE_NAME_FORMAT, resultsEntity.getId());
        var attachment =
                evaluationResultsAttachmentService.findAttachment(key, EvaluationResultsAttachmentType.ROC_CURVE_IMAGE);

        assertThat(attachment).isNotNull();
        assertThat(attachment.getKey()).isEqualTo(key);
        assertThat(attachment.getAttachmentType())
                .isEqualTo(EvaluationResultsAttachmentType.ROC_CURVE_IMAGE);
        assertThat(attachment.getFilePath())
                .isEqualTo(String.format(
                        EXPERIMENT_RESULTS_ATTACHMENT_PATH_FORMAT,
                        experiment.getRequestId(),
                        expectedFileName
                ));
    }

    @Test
    void testUploadAttachmentWhenExperimentResultsNotFound() {
        MockMultipartFile file = new MockMultipartFile(
                FILE_PARAM_NAME,
                ORIGINAL_FILE_NAME,
                MediaType.IMAGE_PNG_VALUE,
                FILE_CONTENT
        );

        assertThatThrownBy(() -> attachmentUploader.uploadAttachment(
                NON_EXISTENT_MODEL_ID,
                file,
                EvaluationResultsAttachmentType.ROC_CURVE_IMAGE
        )).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void testGetAttachmentStatusWhenAttachmentExists() {
        var experimentResultsEntity = saveExperimentResultsEntity();
        String key = String.format(
                EXPERIMENT_RESULTS_KEY_FORMAT,
                experimentResultsEntity.getExperiment().getRequestId(),
                experimentResultsEntity.getId()
        );
        LocalDateTime now = LocalDateTime.now();
        EvaluationResultsAttachmentEntity attachmentEntity =
                createAttachmentEntity(key, experimentResultsEntity, now);
        evaluationResultsAttachmentRepository.save(attachmentEntity);

        EvaluationResultsAttachmentStatusDto statusDto = attachmentUploader.getAttachmentStatus(
                experimentResultsEntity.getId(),
                EvaluationResultsAttachmentType.ROC_CURVE_IMAGE
        );

        assertThat(statusDto).isNotNull();
        assertThat(statusDto.isExists()).isTrue();
        assertThat(statusDto.getUpdated()).isNotNull();
    }

    @Test
    void testGetAttachmentStatusWhenAttachmentNotFound() {
        var experimentResultsEntity = saveExperimentResultsEntity();

        EvaluationResultsAttachmentStatusDto statusDto = attachmentUploader.getAttachmentStatus(
                experimentResultsEntity.getId(),
                EvaluationResultsAttachmentType.ROC_CURVE_IMAGE
        );

        assertThat(statusDto).isNotNull();
        assertThat(statusDto.isExists()).isFalse();
        assertThat(statusDto.getUpdated()).isNull();
    }

    @Test
    void testGetAttachmentStatusWhenEvaluationLogNotFound() {
        assertThatThrownBy(() -> attachmentUploader.getAttachmentStatus(
                NON_EXISTENT_MODEL_ID,
                EvaluationResultsAttachmentType.ROC_CURVE_IMAGE
        )).isInstanceOf(EntityNotFoundException.class);
    }

    private EvaluationResultsAttachmentEntity createAttachmentEntity(String expectedKey,
                                                                     ExperimentResultsEntity experimentResultsEntity,
                                                                     LocalDateTime now) {
        EvaluationResultsAttachmentEntity attachmentEntity = new EvaluationResultsAttachmentEntity();
        attachmentEntity.setKey(expectedKey);
        attachmentEntity.setAttachmentType(EvaluationResultsAttachmentType.ROC_CURVE_IMAGE);
        attachmentEntity.setFilePath(
                String.format(EXPECTED_ATTACHMENT_FILE_NAME_FORMAT, experimentResultsEntity.getId()));
        attachmentEntity.setCreatedDate(now);
        attachmentEntity.setUpdatedDate(now);
        return attachmentEntity;
    }

    private ExperimentResultsEntity saveExperimentResultsEntity() {
        Experiment experiment = TestHelperUtils.createExperiment(UUID.randomUUID().toString());
        ExperimentResultsEntity resultsEntity = TestHelperUtils.createExperimentResultsEntity(experiment);
        instancesInfoRepository.save(experiment.getInstancesInfo());
        experimentRepository.save(experiment);
        return experimentResultsEntityRepository.save(resultsEntity);
    }
}
