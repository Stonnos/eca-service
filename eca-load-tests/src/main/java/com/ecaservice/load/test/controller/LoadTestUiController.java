package com.ecaservice.load.test.controller;

import com.ecaservice.load.test.dto.LoadTestDto;
import com.ecaservice.load.test.dto.LoadTestRequest;
import com.ecaservice.load.test.entity.LoadTestEntity;
import com.ecaservice.load.test.entity.TestExecutionMode;
import com.ecaservice.load.test.mapping.LoadTestMapper;
import com.ecaservice.load.test.projection.TestResultStatistics;
import com.ecaservice.load.test.repository.EvaluationRequestRepository;
import com.ecaservice.load.test.repository.LoadTestRepository;
import com.ecaservice.load.test.service.LoadTestService;
import com.ecaservice.test.common.model.ExecutionStatus;
import com.ecaservice.test.common.model.TestResult;
import eca.core.evaluation.EvaluationMethod;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.ecaservice.load.test.util.Utils.tps;
import static com.ecaservice.test.common.util.Utils.totalTime;

/**
 * MVC controller providing a Thymeleaf + HTMX web UI for launching and monitoring
 * asynchronous ML worker load tests over RabbitMQ.
 *
 * @author Roman Batygin
 */
@Controller
@RequestMapping("/ui/load-tests")
@RequiredArgsConstructor
public class LoadTestUiController {

    private static final int HISTORY_PAGE_NUMBER = 0;
    private static final int HISTORY_PAGE_SIZE = 25;
    private static final String SORT_FIELD_CREATED = "created";

    private static final int DEFAULT_NUM_THREADS = 10;
    private static final int DEFAULT_NUM_REQUESTS = 100;
    private static final long DEFAULT_DURATION_SECONDS = 60L;
    private static final int DEFAULT_NUM_FOLDS = 10;
    private static final int DEFAULT_NUM_TESTS = 1;
    private static final int DEFAULT_SEED = 1;
    private static final int ZERO_COUNT = 0;

    private static final String VIEW_LOAD_TESTS = "load-tests";
    private static final String FRAGMENT_STATUS_CARD = "load-tests :: statusCard";
    private static final String FRAGMENT_HISTORY_TABLE = "load-tests :: historyTable";

    private static final String HX_TRIGGER_HEADER = "HX-Trigger";
    private static final String EVENT_REFRESH_HISTORY = "refreshHistory";

    private static final String ATTR_REQUEST = "request";
    private static final String ATTR_MODES = "modes";
    private static final String ATTR_EVALUATION_METHODS = "evaluationMethods";
    private static final String ATTR_VALIDATION_ERROR = "validationError";
    private static final String ATTR_TEST = "test";
    private static final String ATTR_IS_FINISHED = "isFinished";
    private static final String ATTR_COMPLETED_COUNT = "completedCount";
    private static final String ATTR_TARGET_TOTAL = "targetTotal";
    private static final String ATTR_HISTORY = "history";

    private static final Pageable HISTORY_PAGEABLE = PageRequest.of(
            HISTORY_PAGE_NUMBER,
            HISTORY_PAGE_SIZE,
            Sort.by(Sort.Direction.DESC, SORT_FIELD_CREATED)
    );

    private final LoadTestService loadTestService;
    private final LoadTestRepository loadTestRepository;
    private final LoadTestMapper loadTestMapper;
    private final EvaluationRequestRepository evaluationRequestRepository;

    /**
     * Renders the main load testing dashboard page with default form parameters
     * and the latest test execution history.
     *
     * @param model Thymeleaf view model
     * @return main template name
     */
    @GetMapping
    public String index(Model model) {
        LoadTestRequest defaultRequest = new LoadTestRequest();
        defaultRequest.setExecutionMode(TestExecutionMode.REQUESTS_LIMIT);
        defaultRequest.setEvaluationMethod(EvaluationMethod.TRAINING_DATA);
        defaultRequest.setNumThreads(DEFAULT_NUM_THREADS);
        defaultRequest.setNumRequests(DEFAULT_NUM_REQUESTS);
        defaultRequest.setDurationSeconds(DEFAULT_DURATION_SECONDS);
        defaultRequest.setNumFolds(DEFAULT_NUM_FOLDS);
        defaultRequest.setNumTests(DEFAULT_NUM_TESTS);
        defaultRequest.setSeed(DEFAULT_SEED);

        model.addAttribute(ATTR_REQUEST, defaultRequest);
        model.addAttribute(ATTR_MODES, TestExecutionMode.values());
        model.addAttribute(ATTR_EVALUATION_METHODS, EvaluationMethod.values());
        populateHistory(model);
        return VIEW_LOAD_TESTS;
    }

    /**
     * Validates the submitted form parameters, creates a new load test run,
     * triggers a history table refresh, and returns the initial status card fragment.
     *
     * @param request       validated load test request parameters
     * @param bindingResult validation binding result
     * @param response      HTTP servlet response for setting HTMX trigger headers
     * @param model         Thymeleaf view model
     * @return status card HTML fragment
     */
    @PostMapping("/start")
    public String startTest(@Valid @ModelAttribute(ATTR_REQUEST) LoadTestRequest request,
                            BindingResult bindingResult,
                            HttpServletResponse response,
                            Model model) {
        if (bindingResult.hasErrors()) {
            String errorMsg = bindingResult.getFieldErrors().stream()
                    .map(err -> err.getField() + ": " + err.getDefaultMessage())
                    .collect(Collectors.joining("; "));
            model.addAttribute(ATTR_VALIDATION_ERROR, errorMsg);
            return FRAGMENT_STATUS_CARD;
        }

        LoadTestEntity created = loadTestService.createTest(request);
        LoadTestDto dto = loadTestMapper.mapToDto(created);
        response.setHeader(HX_TRIGGER_HEADER, EVENT_REFRESH_HISTORY);
        return renderStatusFragment(dto, response, model);
    }

    /**
     * Polls the current execution status and metrics for a specific load test.
     *
     * @param testUuid unique load test identifier
     * @param response HTTP servlet response for setting HTMX trigger headers
     * @param model    Thymeleaf view model
     * @return updated status card HTML fragment
     */
    @GetMapping("/status/{testUuid}")
    public String getStatus(@PathVariable String testUuid,
                            HttpServletResponse response,
                            Model model) {
        LoadTestDto dto = loadTestService.getLoadTestDetails(testUuid);
        return renderStatusFragment(dto, response, model);
    }

    /**
     * Returns the refreshed HTML fragment containing the recent load test execution history.
     *
     * @param model Thymeleaf view model
     * @return history table HTML fragment
     */
    @GetMapping("/history")
    public String getHistory(Model model) {
        populateHistory(model);
        return FRAGMENT_HISTORY_TABLE;
    }

    /**
     * Populates progress metrics and completion flags into the model and renders
     * the status card fragment. Triggers history refresh when the test reaches a terminal state.
     *
     * @param dto      load test DTO
     * @param response HTTP servlet response
     * @param model    Thymeleaf view model
     * @return status card HTML fragment
     */
    private String renderStatusFragment(LoadTestDto dto, HttpServletResponse response, Model model) {
        boolean isFinished = ExecutionStatus.FINISHED.equals(dto.getExecutionStatus())
                || ExecutionStatus.ERROR.equals(dto.getExecutionStatus());
        if (isFinished) {
            response.setHeader(HX_TRIGGER_HEADER, EVENT_REFRESH_HISTORY);
        } else {
            populateInProgressStatistics(dto);
        }

        int passed = dto.getPassedCount() != null ? dto.getPassedCount() : ZERO_COUNT;
        int failed = dto.getFailedCount() != null ? dto.getFailedCount() : ZERO_COUNT;
        int errors = dto.getErrorCount() != null ? dto.getErrorCount() : ZERO_COUNT;
        int completed = passed + failed + errors;

        int total = dto.getTotalCount() != null && dto.getTotalCount() > ZERO_COUNT
                ? dto.getTotalCount()
                : (dto.getNumRequests() != null ? dto.getNumRequests() : ZERO_COUNT);

        model.addAttribute(ATTR_TEST, dto);
        model.addAttribute(ATTR_IS_FINISHED, isFinished);
        model.addAttribute(ATTR_COMPLETED_COUNT, completed);
        model.addAttribute(ATTR_TARGET_TOTAL, total);
        return FRAGMENT_STATUS_CARD;
    }

    /**
     * Fetches the latest load test runs ordered by creation timestamp descending,
     * calculates total execution time and TPS, and adds them to the view model.
     *
     * @param model Thymeleaf view model
     */
    private void populateHistory(Model model) {
        List<LoadTestDto> history = loadTestRepository.findAll(HISTORY_PAGEABLE)
                .stream()
                .map(loadTestEntity -> {
                    var loadTestDto = loadTestMapper.mapToDto(loadTestEntity);
                    String totalTime = totalTime(loadTestEntity.getStarted(), loadTestEntity.getFinished());
                    BigDecimal tps = tps(
                            loadTestEntity.getStarted(),
                            loadTestEntity.getFinished(),
                            loadTestEntity.getTotalCount()
                    );
                    loadTestDto.setTotalTime(totalTime);
                    loadTestDto.setTps(tps);
                    return loadTestDto;
                })
                .toList();
        model.addAttribute(ATTR_HISTORY, history);
    }

    private void populateInProgressStatistics(LoadTestDto loadTestDto) {
        LoadTestEntity loadTestEntity = loadTestService.getLoadTest(loadTestDto.getTestUuid());
        List<TestResultStatistics> testResultStatistics =
                evaluationRequestRepository.getTestResultStatistics(loadTestEntity);

        Map<TestResult, Integer> statisticsMap = testResultStatistics.stream()
                .filter(stat -> stat.getTestResult() != null)
                .collect(Collectors.toMap(
                        TestResultStatistics::getTestResult,
                        TestResultStatistics::getTestResultCount
                ));

        int passed = statisticsMap.getOrDefault(TestResult.PASSED, ZERO_COUNT);
        int failed = statisticsMap.getOrDefault(TestResult.FAILED, ZERO_COUNT);
        int errors = statisticsMap.getOrDefault(TestResult.ERROR, ZERO_COUNT);
        long completedTotal = passed + failed + errors;

        loadTestDto.setPassedCount(passed);
        loadTestDto.setFailedCount(failed);
        loadTestDto.setErrorCount(errors);
        if (loadTestDto.getNumRequests() == null && completedTotal > 0) {
            loadTestDto.setTotalCount((int) completedTotal);
        }
    }
}
