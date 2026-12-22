package com.ecaservice.server.service.evaluation;

import com.ecaservice.common.web.exception.EntityNotFoundException;
import com.ecaservice.server.model.EvaluationAttachmentData;
import com.ecaservice.server.model.entity.EvaluationLog;
import com.ecaservice.server.model.entity.EvaluationResultsAttachmentType;
import com.ecaservice.server.repository.EvaluationLogRepository;
import com.ecaservice.server.service.EvaluationResultsAttachmentService;
import com.ecaservice.server.service.EvaluationResultsAttachmentUploader;
import com.ecaservice.web.dto.model.EvaluationResultsAttachmentStatusDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

import static com.ecaservice.server.util.EvaluationResultsAttachmentKeys.EVALUATION_KEY_FORMAT;
import static com.ecaservice.server.util.S3ObjectPaths.EVALUATION_RESULTS_ATTACHMENT_PATH_FORMAT;

/**
 * Evaluation results attachment uploader.
 *
 * @author Roman Batygin
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SimpleEvaluationResultsAttachmentUploader implements EvaluationResultsAttachmentUploader {

    private static final Map<EvaluationResultsAttachmentType, String> FILE_NAMES = Map.of(
            EvaluationResultsAttachmentType.ROC_CURVE_IMAGE, "roc-curve-image.png"
    );

    private final EvaluationResultsAttachmentService evaluationResultsAttachmentService;
    private final EvaluationLogRepository evaluationLogRepository;

    @Override
    public void uploadAttachment(Long modelId, MultipartFile file, EvaluationResultsAttachmentType attachmentType) {
        log.info("Starting to upload evaluation results attachment [{}], type [{}] for evaluation log [{}]",
                file.getOriginalFilename(), attachmentType, modelId);
        EvaluationLog evaluationLog = evaluationLogRepository.findById(modelId)
                .orElseThrow(() -> new EntityNotFoundException(EvaluationLog.class, modelId));
        String filePath = String.format(EVALUATION_RESULTS_ATTACHMENT_PATH_FORMAT, evaluationLog.getRequestId(),
                FILE_NAMES.get(attachmentType));
        var evaluationAttachmentData = EvaluationAttachmentData.builder()
                .key(String.format(EVALUATION_KEY_FORMAT, evaluationLog.getRequestId()))
                .attachmentType(attachmentType)
                .filePath(filePath)
                .build();
        evaluationResultsAttachmentService.saveAttachment(file, evaluationAttachmentData);
        log.info("Evaluation results attachment [{}], type [{}]  has been uploaded for evaluation log [{}]",
                file.getOriginalFilename(), attachmentType, modelId);
    }

    @Override
    public EvaluationResultsAttachmentStatusDto getAttachmentStatus(Long modelId,
                                                                    EvaluationResultsAttachmentType attachmentType) {
        log.info("Gets evaluation results attachment status, type [{}] for evaluation log [{}]", attachmentType,
                modelId);
        EvaluationLog evaluationLog = evaluationLogRepository.findById(modelId)
                .orElseThrow(() -> new EntityNotFoundException(EvaluationLog.class, modelId));
        String key = String.format(EVALUATION_KEY_FORMAT, evaluationLog.getRequestId());
        var attachment = evaluationResultsAttachmentService.findAttachment(key, attachmentType);
        var evaluationResultsAttachmentStatusDto = new EvaluationResultsAttachmentStatusDto();
        if (attachment != null) {
            evaluationResultsAttachmentStatusDto.setExists(true);
            evaluationResultsAttachmentStatusDto.setUpdated(attachment.getUpdatedDate());
        }
        log.info("Evaluation results attachment status, type [{}] has been fetched for evaluation log [{}]: {}",
                attachmentType, modelId, evaluationResultsAttachmentStatusDto);
        return evaluationResultsAttachmentStatusDto;
    }
}
