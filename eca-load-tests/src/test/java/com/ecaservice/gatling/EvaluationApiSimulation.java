package com.ecaservice.gatling;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;
import io.gatling.javaapi.http.HttpProtocolBuilder;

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

// mvn gatling:test -Dgatling.http.ssl.useOpenSsl=false -Dgatling.simulationClass=com.ecaservice.gatling.EvaluationApiSimulation
public class EvaluationApiSimulation extends Simulation {

    private static final String BASE_URL = System.getProperty("baseUrl", "http://localhost:8080");
    private static final String OAUTH_URL =
            System.getProperty("oauthUrl", "http://localhost:8080/eca-oauth/oauth2/token");
    private static final String CLIENT_ID = System.getProperty("clientId", "swagger");
    private static final String CLIENT_SECRET = System.getProperty("clientSecret", "swagger_secret");
    private static final String USERNAME = System.getProperty("username", "admin");
    private static final String PASSWORD = System.getProperty("password", "secret");

    private static final int RAMP_SECONDS = Integer.parseInt(System.getProperty("rampSeconds", "30"));
    private static final int HOLD_SECONDS = Integer.parseInt(System.getProperty("holdSeconds", "180"));
    private static final int PRELOAD_SIZE = Integer.parseInt(System.getProperty("preloadSize", "100"));

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static String accessToken;
    private static List<Long> existingLogIds = List.of();
    private static int totalPages = 1;

    @Override
    public void before() {
        accessToken = fetchPasswordGrantToken();
        existingLogIds = fetchExistingEvaluationLogIds(accessToken);
        if (existingLogIds.isEmpty()) {
            throw new IllegalStateException(
                    "В БД не найдено ни одной завершенной записи EvaluationLog для проведения теста!");
        }
        System.out.println("Preloaded " + existingLogIds.size() + " valid EvaluationLog IDs, totalPages=" + totalPages);
    }

    private String fetchPasswordGrantToken() {
        try {
            String basicAuth = Base64.getEncoder()
                    .encodeToString((CLIENT_ID + ":" + CLIENT_SECRET).getBytes(StandardCharsets.UTF_8));

            String formBody = "grant_type=password"
                    + "&scope=web"
                    + "&username=" + URLEncoder.encode(USERNAME, StandardCharsets.UTF_8)
                    + "&password=" + URLEncoder.encode(PASSWORD, StandardCharsets.UTF_8);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OAUTH_URL))
                    .header("Authorization", "Basic " + basicAuth)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(formBody))
                    .build();

            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                throw new IllegalStateException("OAuth2 token request failed with status "
                        + response.statusCode() + ": " + response.body());
            }

            return OBJECT_MAPPER.readTree(response.body()).path("access_token").asText();
        } catch (Exception e) {
            throw new RuntimeException("Failed to authenticate via OAuth2 password flow", e);
        }
    }

    private List<Long> fetchExistingEvaluationLogIds(String token) {
        try {
            String listBody = """
                    {
                      "page": 0,
                      "size": %d
                    }
                    """.formatted(PRELOAD_SIZE);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + "/eca-server/evaluation/list"))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(listBody))
                    .build();

            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                throw new IllegalStateException("Failed to preload evaluation logs: "
                        + response.statusCode() + " -> " + response.body());
            }

            JsonNode root = OBJECT_MAPPER.readTree(response.body());
            long totalCount = root.path("totalCount").asLong(25L);
            totalPages = Math.max(1, (int) Math.ceil((double) totalCount / 25));

            List<Long> completedIds = new ArrayList<>();
            List<Long> allIds = new ArrayList<>();

            JsonNode contentNode = root.path("content");
            if (contentNode.isArray()) {
                for (JsonNode item : contentNode) {
                    long id = item.path("id").asLong(-1);
                    if (id <= 0) {
                        continue;
                    }
                    allIds.add(id);

                    // requestStatus в AbstractEvaluationDto имеет тип EnumDto (проверяем name/value/code)
                    JsonNode statusNode = item.path("requestStatus");
                    String status = statusNode.isObject()
                            ? statusNode.path("name").asText(statusNode.path("value").asText(""))
                            : statusNode.asText("");

                    if ("COMPLETED".equalsIgnoreCase(status) || "DONE".equalsIgnoreCase(status)) {
                        completedIds.add(id);
                    }
                }
            }

            return completedIds.isEmpty() ? allIds : completedIds;
        } catch (Exception e) {
            throw new RuntimeException("Failed to preload valid EvaluationLog IDs", e);
        }
    }

    private final Iterator<Map<String, Object>> logIdFeeder = Stream.generate((Supplier<Map<String, Object>>) () -> {
        Long randomExistingId = existingLogIds.get(ThreadLocalRandom.current().nextInt(existingLogIds.size()));
        int page = ThreadLocalRandom.current().nextInt(0, totalPages);
        LocalDate dateTo = LocalDate.now();
        LocalDate dateFrom = dateTo.minusDays(ThreadLocalRandom.current().nextInt(7, 90));
        return Map.of(
                "logId", randomExistingId,
                "page", page,
                "dateFrom", dateFrom.toString(),
                "dateTo", dateTo.toString()
        );
    }).iterator();

    private final HttpProtocolBuilder httpProtocol = http
            .baseUrl(BASE_URL)
            .acceptHeader("application/json")
            .contentTypeHeader("application/json")
            .authorizationHeader(session -> "Bearer " + accessToken)
            .shareConnections()
            .maxConnectionsPerHost(200);

    // 1. Чтение списков и деталей: 75 сценариев/сек * 2 запроса = 150 RPS
    private final ScenarioBuilder readLogsScenario = scenario("Read Evaluation Logs (150 RPS)")
            .feed(logIdFeeder)
            .exec(
                    http("POST /eca-server/evaluation/list")
                            .post("/eca-server/evaluation/list")
                            .body(StringBody("""
                                    {
                                      "page": #{page},
                                      "size": 25
                                    }
                                    """))
                            .check(status().is(200))
            )
            .exec(
                    http("GET /eca-server/evaluation/details/{id}")
                            .get("/eca-server/evaluation/details/#{logId}")
                            .check(status().is(200))
            );

    // 2. Аналитика и временные ряды: 15 сценариев/сек * 3 запроса = 45 RPS
    private final ScenarioBuilder statisticsScenario = scenario("Classifiers Statistics (45 RPS)")
            .feed(logIdFeeder)
            .exec(
                    http("GET /eca-server/evaluation/request-statuses-statistics")
                            .get("/eca-server/evaluation/request-statuses-statistics")
                            .check(status().is(200))
            )
            .exec(
                    http("GET /eca-server/evaluation/classifiers-statistics")
                            .get("/eca-server/evaluation/classifiers-statistics")
                            .queryParam("createdDateFrom", "#{dateFrom}")
                            .queryParam("createdDateTo", "#{dateTo}")
                            .check(status().is(200))
            )
            .exec(
                    http("POST /eca-server/evaluation/classifiers-statistics/time-series")
                            .post("/eca-server/evaluation/classifiers-statistics/time-series")
                            .body(StringBody("""
                                    {
                                      "period": "CUSTOM",
                                      "from": "#{dateFrom}",
                                      "to": "#{dateTo}",
                                      "groupBy": "DAY"
                                    }
                                    """))
                            .check(status().is(200))
            );
    // 3. ROC-кривая: 5 RPS
    private final ScenarioBuilder rocCurveScenario = scenario("ROC Curve (5 RPS)")
            .feed(logIdFeeder)
            .exec(
                    http("GET /eca-server/evaluation/roc-curve")
                            .get("/eca-server/evaluation/roc-curve")
                            .queryParam("evaluationLogId", "#{logId}")
                            .queryParam("classValueIndex", "0")
                            .check(status().is(200))
            );
    // 4. Редкий Excel-отчет: 1 запрос в 10 секунд (0.1 RPS)
    private final ScenarioBuilder excelReportScenario = scenario("XLSX Report (1 req / 10s)")
            .feed(logIdFeeder)
            .exec(
                    http("GET /eca-server/evaluation/results/report/{id}")
                            .get("/eca-server/evaluation/results/report/#{logId}")
                            .header("Accept", "application/octet-stream")
                            .check(status().is(200))
            );
    {
        setUp(
                readLogsScenario.injectOpen(
                        rampUsersPerSec(5).to(75).during(Duration.ofSeconds(RAMP_SECONDS)),
                        constantUsersPerSec(75).during(Duration.ofSeconds(HOLD_SECONDS))
                ),
                statisticsScenario.injectOpen(
                        rampUsersPerSec(1).to(15).during(Duration.ofSeconds(RAMP_SECONDS)),
                        constantUsersPerSec(15).during(Duration.ofSeconds(HOLD_SECONDS))
                ),
                rocCurveScenario.injectOpen(
                        rampUsersPerSec(1).to(5).during(Duration.ofSeconds(RAMP_SECONDS)),
                        constantUsersPerSec(5).during(Duration.ofSeconds(HOLD_SECONDS))
                ),
                excelReportScenario.injectOpen(
                        constantUsersPerSec(0.1).during(Duration.ofSeconds(RAMP_SECONDS + HOLD_SECONDS))
                )
        )
                .protocols(httpProtocol)
                .slos(
                        slo.requests().responseTime().percentile(95).lt(500),
                        slo.requests().errorRatio().lt(1.0)
                );
    }
}