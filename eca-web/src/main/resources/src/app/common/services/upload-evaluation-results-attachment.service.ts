import { EvaluationResultsAttachmentType } from '../model/evaluation-results-attachment-type.enum';
import {
  EvaluationResultsAttachmentStatusDto
} from "../../../../../../../target/generated-sources/typescript/eca-web-dto";
import { Observable } from "rxjs/internal/Observable";

export interface UploadEvaluationResultsAttachmentService {

  uploadEvaluationResultsAttachment(modelId: number, file: File, attachmentType: EvaluationResultsAttachmentType): Observable<any>

  getEvaluationResultsAttachmentStatus(modelId: number, attachmentType: EvaluationResultsAttachmentType): Observable<EvaluationResultsAttachmentStatusDto>
}
