package com.ecaservice.auto.test;

import com.ecaservice.auto.test.dto.AutoTestsJobDto;
import com.ecaservice.auto.test.entity.autotest.AutoTestType;
import com.ecaservice.auto.test.entity.autotest.AutoTestsJobEntity;
import com.ecaservice.auto.test.entity.autotest.TestFeature;
import com.ecaservice.auto.test.report.EvaluationAutoTestsScvReportGenerator;
import com.ecaservice.auto.test.report.ExperimentAutoTestsScvReportGenerator;
import com.ecaservice.auto.test.service.AutoTestJobService;
import com.ecaservice.test.common.model.ExecutionStatus;
import lombok.extern.slf4j.Slf4j;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Evaluation mq load tests.
 *
 * @author Roman Batygin
 */
@Slf4j
@SpringBootTest
@EnabledIfSystemProperty(named = "runAutoTest", matches = "true")
class EvaluationAutoTest {

    private static final int MAX_WAIT_MINUTES = Integer.parseInt(System.getProperty("maxWaitMinutes", "15"));

    private static final int POLL_INTERVAL_SECONDS = 10;

    @Autowired
    private AutoTestJobService autoTestJobService;
    @Autowired
    private EvaluationAutoTestsScvReportGenerator evaluationAutoTestsScvReportGenerator;
    @Autowired
    private ExperimentAutoTestsScvReportGenerator experimentAutoTestsScvReportGenerator;

    @Test
    void runEvaluationAutoTestAndGenerateReport() throws Exception {
        log.info("Starting evaluation auto test");
        var autoTestsJob = autoTestJobService.createAutoTestsJob(
                AutoTestType.EVALUATION_REQUEST_PROCESS, List.of(TestFeature.EVALUATION_RESULTS)
        );
        String jobUuid = autoTestsJob.getJobUuid();
        Awaitility.await()
                .atMost(Duration.ofMinutes(MAX_WAIT_MINUTES))
                .pollInterval(Duration.ofSeconds(POLL_INTERVAL_SECONDS))
                .until(() -> {
                    var details = autoTestJobService.getJobDetails(jobUuid);
                    ExecutionStatus status = details.getExecutionStatus();
                    return ExecutionStatus.FINISHED.equals(status) || ExecutionStatus.ERROR.equals(status);
                });
        AutoTestsJobEntity finishedJob = autoTestJobService.getJob(jobUuid);

        Path reportPath = Path.of("target", "evaluation-auto-test-report-%s.zip".formatted(jobUuid));
        Files.createDirectories(reportPath.getParent());
        try (OutputStream outputStream = new FileOutputStream(reportPath.toFile())) {
            evaluationAutoTestsScvReportGenerator.generateReport(finishedJob, outputStream);
        }
        log.info("Evaluation auto test [{}] finished with status [{}]. Report saved to: {}",
                jobUuid, finishedJob.getExecutionStatus(), reportPath.toAbsolutePath());
        verifyTestResult(jobUuid);
    }

    @Test
    void runExperimentAutoTestAndGenerateReport() throws Exception {
        log.info("Starting experiment auto test");
        var autoTestsJob = autoTestJobService.createAutoTestsJob(
                AutoTestType.EXPERIMENT_REQUEST_PROCESS, List.of(TestFeature.EVALUATION_RESULTS)
        );
        String jobUuid = autoTestsJob.getJobUuid();
        Awaitility.await()
                .atMost(Duration.ofMinutes(MAX_WAIT_MINUTES))
                .pollInterval(Duration.ofSeconds(POLL_INTERVAL_SECONDS))
                .until(() -> {
                    var details = autoTestJobService.getJobDetails(jobUuid);
                    ExecutionStatus status = details.getExecutionStatus();
                    return ExecutionStatus.FINISHED.equals(status) || ExecutionStatus.ERROR.equals(status);
                });
        AutoTestsJobEntity finishedJob = autoTestJobService.getJob(jobUuid);
        Path reportPath = Path.of("target", "experiment-auto-test-report-%s.zip".formatted(jobUuid));
        Files.createDirectories(reportPath.getParent());
        try (OutputStream outputStream = new FileOutputStream(reportPath.toFile())) {
            experimentAutoTestsScvReportGenerator.generateReport(finishedJob, outputStream);
        }
        log.info("Experiment auto test [{}] finished with status [{}]. Report saved to: {}",
                jobUuid, finishedJob.getExecutionStatus(), reportPath.toAbsolutePath());
        verifyTestResult(jobUuid);
    }

    private void verifyTestResult(String jobUuid) {
        AutoTestsJobDto finishJobDto = autoTestJobService.getJobDetails(jobUuid);
        assertThat(finishJobDto.getExecutionStatus())
                .as("Unexpected job execution status. Response: %s", finishJobDto.getExecutionStatus())
                .isEqualTo(ExecutionStatus.FINISHED);
        log.info("Total tests: {}, Passed {}, Failed {}, Errors {}",
                finishJobDto.getSuccess() + finishJobDto.getFailed() + finishJobDto.getErrors(),
                finishJobDto.getSuccess(), finishJobDto.getFailed(), finishJobDto.getErrors()
        );
        assertThat(finishJobDto.getFailed())
                .as("Expected 0 failed tasks, but got: %s", finishJobDto.getFailed())
                .isZero();
        assertThat(finishJobDto.getErrors())
                .as("Expected 0 errors, but got: %s", finishJobDto.getErrors())
                .isZero();
    }
}

