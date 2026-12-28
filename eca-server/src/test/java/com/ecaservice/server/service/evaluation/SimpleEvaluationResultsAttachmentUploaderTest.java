package com.ecaservice.server.service.evaluation;

import com.ecaservice.common.web.exception.EntityNotFoundException;
import com.ecaservice.s3.client.minio.service.MinioStorageService;
import com.ecaservice.server.TestHelperUtils;
import com.ecaservice.server.model.entity.EvaluationLog;
import com.ecaservice.server.model.entity.EvaluationResultsAttachmentEntity;
import com.ecaservice.server.model.entity.EvaluationResultsAttachmentType;
import com.ecaservice.server.repository.EvaluationLogRepository;
import com.ecaservice.server.repository.EvaluationResultsAttachmentRepository;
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

import static com.ecaservice.server.util.EvaluationResultsAttachmentKeys.EVALUATION_KEY_FORMAT;
import static com.ecaservice.server.util.S3ObjectPaths.EVALUATION_RESULTS_ATTACHMENT_PATH_FORMAT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link SimpleEvaluationResultsAttachmentUploader} class.
 *
 * @author Roman Batygin
 */
@Import({SimpleEvaluationResultsAttachmentUploader.class, EvaluationResultsAttachmentService.class})
class SimpleEvaluationResultsAttachmentUploaderTest extends AbstractJpaTest {

    private static final String FILE_PARAM_NAME = "file";
    private static final String ORIGINAL_FILE_NAME = "chart.png";
    private static final String EXPECTED_ATTACHMENT_FILE_NAME = "roc-curve-image.png";
    private static final byte[] FILE_CONTENT = "sample-image-bytes".getBytes();
    private static final Long NON_EXISTENT_MODEL_ID = -1L;

    @MockitoBean
    private MinioStorageService minioStorageService;

    @Autowired
    private EvaluationLogRepository evaluationLogRepository;
    @Autowired
    private EvaluationResultsAttachmentRepository evaluationResultsAttachmentRepository;

    @Autowired
    private InstancesInfoRepository instancesInfoRepository;

    @Autowired
    private EvaluationResultsAttachmentService evaluationResultsAttachmentService;

    @Autowired
    private SimpleEvaluationResultsAttachmentUploader attachmentUploader;

    @Override
    public void deleteAll() {
        evaluationLogRepository.deleteAll();
        instancesInfoRepository.deleteAll();
        evaluationResultsAttachmentRepository.deleteAll();
    }

    @Test
    void testUploadAttachmentSuccess() {
        EvaluationLog evaluationLog = saveEvaluationLog();
        MockMultipartFile file = new MockMultipartFile(
                FILE_PARAM_NAME,
                ORIGINAL_FILE_NAME,
                MediaType.IMAGE_PNG_VALUE,
                FILE_CONTENT
        );
        attachmentUploader.uploadAttachment(
                evaluationLog.getId(),
                file,
                EvaluationResultsAttachmentType.ROC_CURVE_IMAGE
        );

        String key = String.format(EVALUATION_KEY_FORMAT, evaluationLog.getRequestId());
        var attachment =
                evaluationResultsAttachmentService.findAttachment(key, EvaluationResultsAttachmentType.ROC_CURVE_IMAGE);

        assertThat(attachment).isNotNull();
        assertThat(attachment.getKey()).isEqualTo(key);
        assertThat(attachment.getAttachmentType())
                .isEqualTo(EvaluationResultsAttachmentType.ROC_CURVE_IMAGE);
        assertThat(attachment.getFilePath())
                .isEqualTo(String.format(
                        EVALUATION_RESULTS_ATTACHMENT_PATH_FORMAT,
                        evaluationLog.getRequestId(),
                        EXPECTED_ATTACHMENT_FILE_NAME
                ));
    }

    @Test
    void testUploadAttachmentWhenEvaluationLogNotFound() {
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
        EvaluationLog evaluationLog = saveEvaluationLog();
        String expectedKey = String.format(EVALUATION_KEY_FORMAT, evaluationLog.getRequestId());
        LocalDateTime now = LocalDateTime.now();

        EvaluationResultsAttachmentEntity attachmentEntity =
                createEvaluationResultsAttachmentEntity(expectedKey, evaluationLog, now);
        EvaluationResultsAttachmentEntity savedEntity = evaluationResultsAttachmentRepository.save(attachmentEntity);

        EvaluationResultsAttachmentStatusDto statusDto = attachmentUploader.getAttachmentStatus(
                evaluationLog.getId(),
                EvaluationResultsAttachmentType.ROC_CURVE_IMAGE
        );

        assertThat(statusDto).isNotNull();
        assertThat(statusDto.isExists()).isTrue();
        assertThat(statusDto.getUpdated()).isNotNull();
    }

    @Test
    void testGetAttachmentStatusWhenAttachmentNotFound() {
        EvaluationLog evaluationLog = saveEvaluationLog();

        EvaluationResultsAttachmentStatusDto statusDto = attachmentUploader.getAttachmentStatus(
                evaluationLog.getId(),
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

    private EvaluationResultsAttachmentEntity createEvaluationResultsAttachmentEntity(String expectedKey,
                                                                                      EvaluationLog evaluationLog,
                                                                                      LocalDateTime now) {
        EvaluationResultsAttachmentEntity attachmentEntity = new EvaluationResultsAttachmentEntity();
        attachmentEntity.setKey(expectedKey);
        attachmentEntity.setAttachmentType(EvaluationResultsAttachmentType.ROC_CURVE_IMAGE);
        attachmentEntity.setFilePath(String.format(
                EVALUATION_RESULTS_ATTACHMENT_PATH_FORMAT,
                evaluationLog.getRequestId(),
                EXPECTED_ATTACHMENT_FILE_NAME
        ));
        attachmentEntity.setCreatedDate(now);
        attachmentEntity.setUpdatedDate(now);
        return attachmentEntity;
    }

    private EvaluationLog saveEvaluationLog() {
        EvaluationLog evaluationLog = TestHelperUtils.createEvaluationLog();
        instancesInfoRepository.save(evaluationLog.getInstancesInfo());
        return evaluationLogRepository.save(evaluationLog);
    }
}
