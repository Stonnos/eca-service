import { Component, Input, OnInit, ViewChild } from '@angular/core';
import { InstancesInfoDto, ClassifyInstanceResultDto } from "../../../../../../../target/generated-sources/typescript/eca-web-dto";
import { AttributeMetaInfoModel } from '../model/attribute-meta-info.model';
import { ClassifyInstanceService } from '../../common/services/classify-instance.service';
import { NgForm } from '@angular/forms';
import { Logger } from '../../common/util/logging';
import { ClassifyInstanceRequestDto, ClassifyInstanceValueDto } from '../model/classify-instance-request.model';
import { finalize } from 'rxjs/internal/operators';
import { MessageService } from 'primeng/api';

@Component({
  selector: 'app-classify-instance',
  templateUrl: './classify-instance.component.html',
  styleUrls: ['./classify-instance.component.scss']
})
export class ClassifyInstanceComponent implements OnInit {

  private static readonly DAYS_IN_YEAR = 365;
  private static readonly MS_IN_DAY = 24 * 60 * 60 * 1000;
  private static readonly MAX_RANDOM_NUMBER = 100;

  @Input()
  public modelId: number;

  @Input()
  public classifyInstanceService: ClassifyInstanceService;

  @Input()
  public instancesInfoDto: InstancesInfoDto;

  @Input()
  public attributeMetaInfoModels: AttributeMetaInfoModel[] = [];

  @ViewChild(NgForm, { static: true })
  private form: NgForm;

  public submitted: boolean = false;

  public loading: boolean = false;

  public classifyInstanceResultDto: ClassifyInstanceResultDto;

  public constructor(private messageService: MessageService) {
  }

  public ngOnInit(): void {
  }

  public classify(): void {
    this.submitted = true;
    if (this.form.valid) {
      this.submitted = false;
      const values = this.attributeMetaInfoModels.map((attributeMetaInfoModel: AttributeMetaInfoModel) => {
        const value = this.transformValue(attributeMetaInfoModel);
        return new ClassifyInstanceValueDto(attributeMetaInfoModel.index, value);
      });
      const classifyInstanceRequestDto = new ClassifyInstanceRequestDto(this.modelId, values);
      Logger.debug(`Classify instance ${JSON.stringify(classifyInstanceRequestDto)}`);
      this.classifyRequest(classifyInstanceRequestDto);
    }
  }

  public reset(): void {
    this.form.reset();
    this.classifyInstanceResultDto = null;
    this.submitted = false;
  }

  public getValidationErrors(state: any): string[] {
    let messages: string[] = [];
    if (state && state.errors) {
      for (let errorName in state.errors) {
        if (errorName === 'required') {
          messages.push(`Заполните поле`);
        }
      }
    }
    return messages;
  }

  public generateRandomExample(): void {
    this.classifyInstanceResultDto = null;
    this.submitted = false;
    this.attributeMetaInfoModels.forEach((attr: AttributeMetaInfoModel) => {
      attr.currentValue = this.generateRandomAttributeValue(attr);
    });
  }

  private generateRandomAttributeValue(attr: AttributeMetaInfoModel): any {
    switch (attr.type.value) {
      case 'NOMINAL':
        if (attr.values && attr.values.length > 0) {
          const randomIndex = Math.floor(Math.random() * attr.values.length);
          return attr.values[randomIndex].value;
        }
        return null;
      case 'DATE':
        // Generate random date within the last 365 days
        const yearInMs = ClassifyInstanceComponent.DAYS_IN_YEAR * ClassifyInstanceComponent.MS_IN_DAY;
        return new Date(Date.now() - Math.floor(Math.random() * yearInMs));
      case 'NUMERIC':
      default:
        // Generate random numeric value in range [0, 100] rounded to 2 decimal places
        return Math.round(Math.random() * ClassifyInstanceComponent.MAX_RANDOM_NUMBER * 100) / 100;
    }
  }

  private transformValue(attributeMetaInfoModel: AttributeMetaInfoModel): number {
    if (attributeMetaInfoModel.type.value == 'DATE') {
      return attributeMetaInfoModel.currentValue.getTime();
    }
    return attributeMetaInfoModel.currentValue;
  }

  private classifyRequest(classifyInstanceRequestDto: ClassifyInstanceRequestDto): void {
    this.loading = true;
    this.classifyInstanceService.classifyInstance(classifyInstanceRequestDto)
      .pipe(
        finalize(() => {
          this.loading = false;
        })
      )
      .subscribe({
        next: (classifyInstanceResultDto: ClassifyInstanceResultDto) => {
          this.classifyInstanceResultDto = classifyInstanceResultDto;
        },
        error: (error) => {
          this.messageService.add({ severity: 'error', summary: 'Ошибка', detail: error.message });
        }
      });
  }
}
