package com.ecaservice.load.test.mq;

import com.ecaservice.load.test.dto.LoadTestDto;
import com.ecaservice.load.test.dto.LoadTestRequest;
import com.ecaservice.load.test.entity.LoadTestEntity;
import com.ecaservice.load.test.entity.TestExecutionMode;
import com.ecaservice.load.test.report.bean.LoadTestBean;
import com.ecaservice.load.test.report.service.TestResultsReportDataFetcher;
import com.ecaservice.load.test.report.service.TestResultsReportGenerator;
import com.ecaservice.load.test.service.LoadTestService;
import com.ecaservice.test.common.model.ExecutionStatus;
import eca.core.evaluation.EvaluationMethod;
import lombok.extern.slf4j.Slf4j;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Evaluation mq load tests.
 *
 * @author Roman Batygin
 */
@Slf4j
@SpringBootTest
@EnabledIfSystemProperty(named = "runLoadTest", matches = "true")
class EvaluationWorkersMqLoadTest {

    private static final TestExecutionMode EXECUTION_MODE = TestExecutionMode.valueOf(
            System.getProperty("executionMode", TestExecutionMode.REQUESTS_LIMIT.name()).toUpperCase(Locale.ROOT)
    );
    private static final int NUM_THREADS = Integer.parseInt(System.getProperty("numThreads", "4"));
    private static final int NUM_REQUESTS = Integer.parseInt(System.getProperty("numRequests", "50"));
    private static final long DURATION_SECONDS = Long.parseLong(System.getProperty("durationSeconds", "60"));
    private static final int MAX_WAIT_MINUTES = Integer.parseInt(System.getProperty("maxWaitMinutes", "15"));

    private static final int POLL_INTERVAL_SECONDS = 15;

    @Autowired
    private LoadTestService loadTestService;

    @Autowired
    private TestResultsReportDataFetcher reportDataFetcher;

    @Autowired
    private TestResultsReportGenerator reportGenerator;

    @Test
    void runMqLoadTestAndGenerateReport() throws Exception {
        LoadTestRequest request = new LoadTestRequest();
        request.setExecutionMode(EXECUTION_MODE);
        request.setNumThreads(NUM_THREADS);
        request.setEvaluationMethod(EvaluationMethod.TRAINING_DATA);
        request.setNumRequests(NUM_REQUESTS);
        request.setDurationSeconds(DURATION_SECONDS);

        log.info("Starting MQ load test: mode={}, threads={}, requests={}, duration={}s",
                EXECUTION_MODE, NUM_THREADS, NUM_REQUESTS, DURATION_SECONDS);

        LoadTestEntity created = loadTestService.createTest(request);
        String testUuid = created.getTestUuid();

        Awaitility.await()
                .atMost(Duration.ofMinutes(MAX_WAIT_MINUTES))
                .pollInterval(Duration.ofSeconds(POLL_INTERVAL_SECONDS))
                .until(() -> {
                    LoadTestDto details = loadTestService.getLoadTestDetails(testUuid);
                    ExecutionStatus status = details.getExecutionStatus();
                    return ExecutionStatus.FINISHED.equals(status) || ExecutionStatus.ERROR.equals(status);
                });

        LoadTestEntity finishedEntity = loadTestService.getLoadTest(testUuid);
        LoadTestBean reportData = reportDataFetcher.fetchReportData(finishedEntity);

        Path reportPath = Path.of("target", "load-test-report-%s.xlsx".formatted(testUuid));
        Files.createDirectories(reportPath.getParent());
        try (OutputStream os = new FileOutputStream(reportPath.toFile())) {
            reportGenerator.generateReport(reportData, os);
        }
        log.info("Evaluation MQ load test [{}] finished with status [{}]. Report saved to: {}",
                testUuid, finishedEntity.getExecutionStatus(), reportPath.toAbsolutePath());
        assertThat(finishedEntity.getExecutionStatus())
                .as("Unexpected job execution status. Response: %s", finishedEntity.getExecutionStatus())
                .isEqualTo(ExecutionStatus.FINISHED);
    }
}

