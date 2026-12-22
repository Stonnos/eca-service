package com.ecaservice.server.service;

import com.ecaservice.server.model.entity.EvaluationResultsAttachmentType;
import com.ecaservice.web.dto.model.EvaluationResultsAttachmentStatusDto;
import org.springframework.web.multipart.MultipartFile;

/**
 * Evaluation results attachment provider interface.
 *
 * @author Roman Batygin
 */
public interface EvaluationResultsAttachmentUploader {

    /**
     * Uploads evaluation results attachment.
     *
     * @param modelId        - evaluation model id
     * @param file           - attachment file
     * @param attachmentType - attachment type
     */
    void uploadAttachment(Long modelId, MultipartFile file, EvaluationResultsAttachmentType attachmentType);

    /**
     * Gets evaluation results attachment status.
     *
     * @param modelId        - evaluation model id
     * @param attachmentType - attachment type
     * @return attachment status dto
     */
    EvaluationResultsAttachmentStatusDto getAttachmentStatus(Long modelId,
                                                             EvaluationResultsAttachmentType attachmentType);
}
