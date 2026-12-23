package com.ecaservice.gatling;

import com.ecaservice.web.dto.model.EvaluationLogDto;
import com.ecaservice.web.dto.model.PageDto;
import com.ecaservice.web.dto.model.PageRequestDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;
import io.gatling.javaapi.http.HttpProtocolBuilder;
import org.springframework.util.CollectionUtils;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

import com.ecaservice.web.dto.model.EvaluationLogDto;
import com.ecaservice.web.dto.model.PageDto;
import com.ecaservice.web.dto.model.PageRequestDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;
import io.gatling.javaapi.http.HttpProtocolBuilder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.CollectionUtils;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

public class EvaluationApiSimulation extends Simulation {

    // --- Параметры окружения и авторизации ---
    private static final String BASE_URL = System.getProperty("baseUrl", "http://localhost:8080");
    private static final String OAUTH_URL =
            System.getProperty("oauthUrl", "http://localhost:8080/eca-oauth/oauth2/token");
    private static final String CLIENT_ID = System.getProperty("clientId", "swagger");
    private static final String CLIENT_SECRET = System.getProperty("clientSecret", "swagger_secret");
    private static final String USERNAME = System.getProperty("username", "admin");
    private static final String PASSWORD = System.getProperty("password", "secret");

    // --- Параметры длительности и предзагрузки ---
    private static final int RAMP_SECONDS = Integer.parseInt(System.getProperty("rampSeconds", "30"));
    private static final int HOLD_SECONDS = Integer.parseInt(System.getProperty("holdSeconds", "180"));
    private static final int PRELOAD_SIZE = Integer.parseInt(System.getProperty("preloadSize", "100"));
    private static final int DEFAULT_PAGE_SIZE = 25;
    private static final int MAX_CONNECTIONS_PER_HOST = 200;

    // --- Параметры интенсивности сценариев (users/sec) ---
    private static final double READ_LOGS_RAMP_START_UPS =
            Double.parseDouble(System.getProperty("readLogsStartUps", "5.0"));
    private static final double READ_LOGS_TARGET_UPS =
            Double.parseDouble(System.getProperty("readLogsTargetUps", "75.0"));

    private static final double STATISTICS_RAMP_START_UPS =
            Double.parseDouble(System.getProperty("statisticsStartUps", "1.0"));
    private static final double STATISTICS_TARGET_UPS =
            Double.parseDouble(System.getProperty("statisticsTargetUps", "15.0"));

    private static final double ROC_CURVE_RAMP_START_UPS =
            Double.parseDouble(System.getProperty("rocCurveStartUps", "1.0"));
    private static final double ROC_CURVE_TARGET_UPS =
            Double.parseDouble(System.getProperty("rocCurveTargetUps", "5.0"));

    private static final double EXCEL_REPORT_TARGET_UPS =
            Double.parseDouble(System.getProperty("excelReportTargetUps", "0.1"));

    // --- SLO пороги ---
    private static final int SLO_P95_RESPONSE_TIME_MS = 500;
    private static final double SLO_MAX_ERROR_RATIO_PERCENT = 1.0;
    private static final int HTTP_STATUS_OK = HttpStatus.OK.value();

    // --- Эндпоинты API ---
    private static final String EVALUATION_LIST_URL = "/eca-server/evaluation/list";
    private static final String EVALUATION_DETAILS_URL = "/eca-server/evaluation/details/#{logId}";
    private static final String REQUEST_STATUSES_STATS_URL = "/eca-server/evaluation/request-statuses-statistics";
    private static final String CLASSIFIERS_STATS_URL = "/eca-server/evaluation/classifiers-statistics";
    private static final String TIME_SERIES_STATS_URL = "/eca-server/evaluation/classifiers-statistics/time-series";
    private static final String ROC_CURVE_URL = "/eca-server/evaluation/roc-curve";
    private static final String EXCEL_REPORT_URL = "/eca-server/evaluation/results/report/#{logId}";

    // --- Имена query-параметров и ключей сессии ---
    private static final String PARAM_CREATED_DATE_FROM = "createdDateFrom";
    private static final String PARAM_CREATED_DATE_TO = "createdDateTo";
    private static final String PARAM_EVALUATION_LOG_ID = "evaluationLogId";
    private static final String PARAM_CLASS_VALUE_INDEX = "classValueIndex";
    private static final String DEFAULT_CLASS_VALUE_INDEX = "0";

    private static final String SESSION_LOG_ID = "logId";
    private static final String SESSION_PAGE = "page";
    private static final String SESSION_DATE_FROM = "dateFrom";
    private static final String SESSION_DATE_TO = "dateTo";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private String accessToken;
    private List<Long> existingLogIds = List.of();
    private int totalPages = 1;

    @Override
    public void before() {
        accessToken = fetchPasswordGrantToken();
        existingLogIds = fetchExistingEvaluationLogIds(accessToken);
        if (existingLogIds.isEmpty()) {
            throw new IllegalStateException(
                    "В БД не найдено ни одной записи EvaluationLog для проведения нагрузочного теста!");
        }
        System.out.println("Preloaded " + existingLogIds.size() + " valid EvaluationLog IDs, totalPages=" + totalPages);
    }

    private String fetchPasswordGrantToken() {
        try {
            String basicAuth = Base64.getEncoder()
                    .encodeToString((CLIENT_ID + ":" + CLIENT_SECRET).getBytes(StandardCharsets.UTF_8));

            String formBody = "grant_type=password&scope=web&username=%s&password=%s".formatted(
                    URLEncoder.encode(USERNAME, StandardCharsets.UTF_8),
                    URLEncoder.encode(PASSWORD, StandardCharsets.UTF_8)
            );

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OAUTH_URL))
                    .header(HttpHeaders.AUTHORIZATION, "Basic " + basicAuth)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                    .POST(HttpRequest.BodyPublishers.ofString(formBody))
                    .build();

            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != HTTP_STATUS_OK) {
                throw new IllegalStateException("OAuth2 token request failed with status %s:%s".formatted(
                        response.statusCode(), response.body()));
            }

            return OBJECT_MAPPER.readTree(response.body()).path("access_token").asText();
        } catch (Exception ex) {
            throw new RuntimeException("Failed to authenticate via OAuth2 password flow", ex);
        }
    }

    private List<Long> fetchExistingEvaluationLogIds(String token) {
        try {
            PageRequestDto pageRequest = new PageRequestDto();
            pageRequest.setPage(0);
            pageRequest.setSize(PRELOAD_SIZE);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + EVALUATION_LIST_URL))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(token))
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                    .POST(HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(pageRequest)))
                    .build();

            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != HTTP_STATUS_OK) {
                throw new IllegalStateException("Failed to preload evaluation logs: "
                        + response.statusCode() + " -> " + response.body());
            }

            PageDto<EvaluationLogDto> pageDto = OBJECT_MAPPER.readValue(response.body(), new TypeReference<>() {
            });
            totalPages = Math.max(1, (int) Math.ceil((double) pageDto.getTotalCount() / DEFAULT_PAGE_SIZE));

            if (CollectionUtils.isEmpty(pageDto.getContent())) {
                return List.of();
            }

            return pageDto.getContent().stream()
                    .map(EvaluationLogDto::getId)
                    .filter(Objects::nonNull)
                    .toList();
        } catch (Exception ex) {
            throw new RuntimeException("Failed to preload valid EvaluationLog IDs", ex);
        }
    }

    private final Iterator<Map<String, Object>> logIdFeeder = Stream.generate((Supplier<Map<String, Object>>) () -> {
        Long randomExistingId = existingLogIds.get(ThreadLocalRandom.current().nextInt(existingLogIds.size()));
        int page = ThreadLocalRandom.current().nextInt(0, totalPages);
        LocalDate dateTo = LocalDate.now();
        LocalDate dateFrom = dateTo.minusDays(ThreadLocalRandom.current().nextInt(7, 90));
        return Map.of(
                SESSION_LOG_ID, randomExistingId,
                SESSION_PAGE, page,
                SESSION_DATE_FROM, dateFrom.toString(),
                SESSION_DATE_TO, dateTo.toString()
        );
    }).iterator();

    private final HttpProtocolBuilder httpProtocol = http
            .baseUrl(BASE_URL)
            .acceptHeader(MediaType.APPLICATION_JSON_VALUE)
            .contentTypeHeader(MediaType.APPLICATION_JSON_VALUE)
            .authorizationHeader(session -> "Bearer %s".formatted(accessToken))
            .shareConnections()
            .maxConnectionsPerHost(MAX_CONNECTIONS_PER_HOST);
    // 1. Чтение списков и деталей: 75 сценариев/сек * 2 запроса = 150 RPS
    private final ScenarioBuilder readLogsScenario = scenario("Read Evaluation Logs (150 RPS)")
            .feed(logIdFeeder)
            .exec(
                    http("POST " + EVALUATION_LIST_URL)
                            .post(EVALUATION_LIST_URL)
                            .body(StringBody("""
                                    {
                                    "page": #{page},
                                    "size": %d
                                    }
                                    """.formatted(DEFAULT_PAGE_SIZE)))
                            .check(status().is(HTTP_STATUS_OK))
            )
            .exec(
                    http("GET /eca-server/evaluation/details/{id}")
                            .get(EVALUATION_DETAILS_URL)
                            .check(status().is(HTTP_STATUS_OK))
            );
    // 2. Аналитика и временные ряды: 15 сценариев/сек * 3 запроса = 45 RPS
    private final ScenarioBuilder statisticsScenario = scenario("Classifiers Statistics (45 RPS)")
            .feed(logIdFeeder)
            .exec(
                    http("GET " + REQUEST_STATUSES_STATS_URL)
                            .get(REQUEST_STATUSES_STATS_URL)
                            .check(status().is(HTTP_STATUS_OK))
            )
            .exec(
                    http("GET " + CLASSIFIERS_STATS_URL)
                            .get(CLASSIFIERS_STATS_URL)
                            .queryParam(PARAM_CREATED_DATE_FROM, "#{dateFrom}")
                            .queryParam(PARAM_CREATED_DATE_TO, "#{dateTo}")
                            .check(status().is(HTTP_STATUS_OK))
            )
            .exec(
                    http("POST " + TIME_SERIES_STATS_URL)
                            .post(TIME_SERIES_STATS_URL)
                            .body(StringBody("""
                                    {
                                    "period": "CUSTOM",
                                    "from": "#{dateFrom}",
                                    "to": "#{dateTo}",
                                    "groupBy": "DAY"
                                    }
                                    """))
                            .check(status().is(HTTP_STATUS_OK))
            );
    // 3. ROC-кривая: 5 RPS
    private final ScenarioBuilder rocCurveScenario = scenario("ROC Curve (5 RPS)")
            .feed(logIdFeeder)
            .exec(
                    http("GET " + ROC_CURVE_URL)
                            .get(ROC_CURVE_URL)
                            .queryParam(PARAM_EVALUATION_LOG_ID, "#{logId}")
                            .queryParam(PARAM_CLASS_VALUE_INDEX, DEFAULT_CLASS_VALUE_INDEX)
                            .check(status().is(HTTP_STATUS_OK))
            );
    // 4. Редкий Excel-отчет: 1 запрос в 10 секунд (0.1 RPS)
    private final ScenarioBuilder excelReportScenario = scenario("XLSX Report (1 req / 10s)")
            .feed(logIdFeeder)
            .exec(
                    http("GET /eca-server/evaluation/results/report/{id}")
                            .get(EXCEL_REPORT_URL)
                            .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_OCTET_STREAM_VALUE)
                            .check(status().is(HTTP_STATUS_OK))
            );

    {
        setUp(
                readLogsScenario.injectOpen(
                        rampUsersPerSec(READ_LOGS_RAMP_START_UPS).to(READ_LOGS_TARGET_UPS)
                                .during(Duration.ofSeconds(RAMP_SECONDS)),
                        constantUsersPerSec(READ_LOGS_TARGET_UPS)
                                .during(Duration.ofSeconds(HOLD_SECONDS))
                ),
                statisticsScenario.injectOpen(
                        rampUsersPerSec(STATISTICS_RAMP_START_UPS).to(STATISTICS_TARGET_UPS)
                                .during(Duration.ofSeconds(RAMP_SECONDS)),
                        constantUsersPerSec(STATISTICS_TARGET_UPS)
                                .during(Duration.ofSeconds(HOLD_SECONDS))
                ),
                rocCurveScenario.injectOpen(
                        rampUsersPerSec(ROC_CURVE_RAMP_START_UPS).to(ROC_CURVE_TARGET_UPS)
                                .during(Duration.ofSeconds(RAMP_SECONDS)),
                        constantUsersPerSec(ROC_CURVE_TARGET_UPS)
                                .during(Duration.ofSeconds(HOLD_SECONDS))
                ),
                excelReportScenario.injectOpen(
                        constantUsersPerSec(EXCEL_REPORT_TARGET_UPS)
                                .during(Duration.ofSeconds(RAMP_SECONDS + HOLD_SECONDS))
                )
        )
                .protocols(httpProtocol)
                .slos(
                        slo.requests().responseTime().percentile(95).lt(SLO_P95_RESPONSE_TIME_MS),
                        slo.requests().errorRatio().lt(SLO_MAX_ERROR_RATIO_PERCENT)
                );
    }
}