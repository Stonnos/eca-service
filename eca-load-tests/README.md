Модуль нагрузочного тестирования
========================================

Описание
----------------------------------------
Данный модуль предоставляет следующий функционал:

1. Запуск нагрузочных тестов (с заданными параметрами) на построение моделей классификаторов с помощью сервера eca - server. 
2. Построение сводных отчетов по нагрузочному тестированию в формате xlsx.
3. Запуск нагрузочных тестов для web api через gatling.

Необходимый софт
----------------------------------------
* Openjdk 21
* maven => 3.9.2
* Rabbit MQ => 3.8.14
* Postgres Database для хранения информации 17.6

Описание ключевой конфигурации модуля
----------------------------------------
Настройки для проекта eca-load-tests находятся в application.yml. Основные параметры:
1) spring.datasource - настройки БД для хранения информации
2) eca-load-tests — настройки параметров для тестов:
   * eca-load-tests.numRequests - число запросов в eca-server
   * eca-load-tests.durationSeconds - интервал в течении которого происходит отправка запросов в eca-server
   * eca-load-tests.numThreads - число потоков для параллельной отправки запросов
   * eca-load-tests.workerThreadTimeOutInSeconds - таймаут для отправки всех запросов
   * eca-load-tests.requestTimeoutInSeconds - таймаут для обработки одного запроса сервером eca - server
   * eca-load-tests.numFolds -  число блоков для метода k * V блочной кросс - проверки
   * eca-load-tests.numTests - число тестов для метода k * V блочной кросс - проверки
   * eca-load-tests.seed - начальное значение для генератора псевдослучайных чисел
   * eca-load-tests.trainingDataStoragePath - относительный путь к директории (в resources) с датасетами
   * eca-load-tests.classifiersStoragePath - относительный путь к директории (в resources) с настройками классификаторов
   * eca-load-tests.pageSize - размер страницы для постраничной обработки
   * eca-load-tests.delaySeconds - интервал между запусками scheduler для обработки тестов
   * eca-load-tests.waitTimeMillisBetweenRequests - задержка в мс. между отправкой следующего запроса
3) open-api - настройки Swagger
   * open-api.tokenBaseUrl - базовый url - сервера авторизации
   * open-api.projectVersion - версия API
   * open-api.title - краткое название API
   * open-api.description - описание API
   * open-api.author - автор
   * open-api.email - email для связи
   * open-api.basePath - базовый префикс для API
   * open-api.apiAuth - настройки авторизации
   * open-api.apiAuth.scopes - список scopes
4) queue - настройки очередей rabbit mq
   * queue.evaluationRequestQueue - очередь запросов на построение классификаторов
   * queue.replyToQueue - очередь ответов от eca - server
   * queue.authToken - personal access token для авторизации сообщений

Инструкция по развертыванию
----------------------------------------

1. Собрать проект с помощью команды:
    
   mvn clean install

2. Запустить проект с помощью команды:

    java -jar /target/eca-load-tests.jar
         
3. Страница с документацией swagger находится по адресу http://[host]:[port]/ eca-load-tests/swagger-ui.html, где host и port
соответственно адрес машины и порт на котором развернуто приложение.

Асинхронное нагрузочное тестирование ML-воркеров (RabbitMQ)

Реализовано в `src/main/java/com/ecaservice/load/test/` (`TestExecutor`, `RabbitMessageListener`) как Spring Boot сервис для тестирования ресурсоемких операций обучения и кросс-валидации моделей Weka.

### Принцип работы и архитектура
* **Генерация тестовых данных:** При старте приложения `InstancesTestDataProvider` и `ClassifiersTestDataProvider` загружают из ресурсов наборы датасетов (ARFF) и конфигурации классификаторов (`ClassifierOptions`).
* **Режимы подачи нагрузки (`TestExecutionMode`):**
   * **`DURATION`:** пул потоков (`ThreadPoolTaskExecutor` на `numThreads` потоков) непрерывно отправляет задачи в течение заданного времени (`durationSeconds`) с регулируемой паузой (`waitTimeMillisBetweenRequests`).
   * **`REQUESTS_LIMIT`:** через `LoadTestDataIterator` формируется и отправляется строго заданное количество задач (`numRequests`).
* **Поток выполнения задачи:**
   1. Загрузка обучающего датасета в хранилище через `DataLoaderService` и получение `dataUuid`.
   2. Формирование `EvaluationRequest` и сохранение записи `EvaluationRequestEntity` в PostgreSQL со статусом `READY` и уникальным `correlationId`.
   3. Публикация сообщения в очередь RabbitMQ (`TestWorkerService`).
   4. Асинхронный прием ответа в `RabbitMessageListener` из очереди `${queue.replyToQueue}`, сопоставление по `correlationId`, проверка таймаутов (`EXCEEDED`) и фиксация итогового статуса (`COMPLETED` / `ERROR`) и времени завершения в БД для последующей выгрузки отчетов в Excel (`jxls`).

### Веб-интерфейс управления (Thymeleaf + HTMX)

В модуль встроена автономная панель управления (`LoadTestUiController`, шаблон `src/main/resources/templates/load-tests.html` на базе локальных WebJars `Pico.css` и `HTMX`), доступная при запущенном сервисе `eca-load-tests`:

* **URL панели:** `http://localhost:8088/ui/load-tests`
* **Возможности:**
    * Выбор режима выполнения (`REQUESTS_LIMIT` / `DURATION`), метода оценки (`EvaluationMethod`), числа потоков, количества запросов/длительности и параметров кросс-валидации (`numFolds`, `numTests`, `seed`).
    * Фоновый мониторинг прогресса прогона (обновление карточки статуса и прогресс-бара каждые 3 секунды без перезагрузки страницы).
    * Таблица истории последних запусков с метриками (`Passed / Failed / Errors`, `TPS`, общее время) и скачиванием итоговых отчетов `.xlsx`.

### Запуск MQ-теста через JUnit (`EvaluationWorkersMqLoadTest`)

Для ручного запуска прогона и автоматической генерации итогового `.xlsx` отчета используется тест `src/test/java/com/ecaservice/load/mq/EvaluationWorkersMqLoadTest.java` (помечен `@Disabled`, чтобы не запускаться при обычной сборке `mvn test`).

* **Быстрый запуск (по умолчанию: `REQUESTS_LIMIT`, 10 потоков, 5000 запросов):**
  ```bash
  mvn -pl eca-load-tests test -D runLoadTest=true -D test=EvaluationWorkersMqLoadTest -D numThreads=10 -D numRequests=5000
  ```

* **Запуск в режиме лимита запросов (`REQUESTS_LIMIT`):**
  ```bash
  mvn -pl eca-load-tests test \
    -DrunLoadTest=true \
    -Dtest=EvaluationWorkersMqLoadTest \
    -DexecutionMode=REQUESTS_LIMIT \
    -DnumThreads=10 \
    -DnumRequests=5000 \
    -DmaxWaitMinutes=15
  ```

* **Запуск в режиме по длительности (`DURATION`):**
  ```bash
  mvn -pl eca-load-tests test \
    -DrunLoadTest=true \
    -Dtest=EvaluationWorkersMqLoadTest \
    -DexecutionMode=DURATION \
    -DnumThreads=10 \
    -DdurationSeconds=120 \
    -DmaxWaitMinutes=15
  ```

После завершения прогона Excel-отчет сохраняется в `eca-load-tests/target/load-test-report-<testUuid>.xlsx`.

### Параметры запуска MQ-теста (`-D`)

| Параметр | Значение по умолчанию | Описание |
| :--- | :--- | :--- |
| `executionMode` | `REQUESTS_LIMIT` | Режим подачи нагрузки: `REQUESTS_LIMIT` (по числу запросов) или `DURATION` (по времени) |
| `numThreads` | `4` | Количество параллельных потоков отправки задач в очередь RabbitMQ |
| `numRequests` | `50` | Общее количество задач (используется при `executionMode=REQUESTS_LIMIT`) |
| `durationSeconds` | `60` | Длительность генерации нагрузки в секундах (используется при `executionMode=DURATION`) |
| `maxWaitMinutes` | `15` | Максимальное время ожидания обработки всех задач воркерами (в минутах) |

## Нагрузочное тестирование REST API (Gatling)

Нагрузочное тестирование REST API выполнено в отдельном Maven-модуле **`eca-load-tests`** с использованием **Gatling 3.17 (Java DSL)** и открытой модели нагрузки (`Open Workload Model`).

> **Примечание по охвату API:** В качестве целевого объекта тестирования выбран контур оценки классификаторов (`EvaluationController`), так как он полностью репрезентативен для всего веб-API платформы (включая аналогичный по архитектуре, запросам к БД и структуре данных функционал экспериментов) и покрывает все типовые паттерны нагрузки: пагинацию, агрегацию статистики, построение графиков и генерацию отчетов.

### Цели и методика
* **Инструмент:** Gatling 3.17.0 (`gatling-charts-highcharts`, `gatling-maven-plugin` 4.23.0), Java 21.
* **Сквозной контур (End-to-End):** Нагрузка подается через **API Gateway** с валидацией **OAuth2-токена** (`Password Grant`, `SCOPE_web`) на каждый запрос, что полностью воспроизводит реальный пользовательский трафик.
* **Подготовка данных:** Динамическая предзагрузка валидных идентификаторов завершенных оценок (`EvaluationLog`) через API перед стартом симуляции (`before()`) для исключения синтетических ошибок `404/400` и равномерного распределения запросов по страницам и записям.
* **Длительность прогона:** 30 секунд плавного разгона (`ramp-up`) + 180 секунд удержания целевой нагрузки (`steady state`).

### Профиль нагрузки (~200 RPS)

Трафик распределен по четырем сценариям в соответствии с бизнес-весом операций в веб-приложении:

| Сценарий | Эндпоинты | Целевой RPS | Доля трафика |
| :--- | :--- | :---: | :---: |
| **Чтение списков и деталей** | `POST /eca-server/evaluation/list`<br>`GET /eca-server/evaluation/details/{id}` | **150 RPS** | 75.0% |
| **Аналитика и временные ряды** | `GET /eca-server/evaluation/request-statuses-statistics`<br>`GET /eca-server/evaluation/classifiers-statistics`<br>`POST /eca-server/evaluation/classifiers-statistics/time-series` | **45 RPS** | 22.5% |
| **Построение ROC-кривых** | `GET /eca-server/evaluation/roc-curve` | **5 RPS** | 2.5% |
| **Генерация Excel-отчетов** | `GET /eca-server/evaluation/results/report/{id}` | **0.1 RPS** *(1 req / 10s)* | < 0.1% |
| **Итого** | | **~200 RPS** | **100%** |

### Результаты тестирования и выводы

Тестирование проводилось в локальном Docker-окружении (все микросервисы, API Gateway, OAuth2-сервер, PostgreSQL, MinIO S3, стек мониторинга и генератор нагрузки запущены на одном хосте: 20 vCPU, 32 ГБ RAM):

* **Стабильная работа на 200 RPS:** Все SLO успешно выполнены (`p95 < 500 ms`, `errorRatio = 0%`). Запросы обрабатываются ровно, без накопления очередей и деградации времени ответа.
* **Точка насыщения (Saturation Point):** При ступенчатом увеличении нагрузки до **500 RPS** на одном локальном хосте система достигает физического потолка утилизации CPU хоста (100% на уровне WSL2/Docker) на отметке **~250–260 RPS**, после чего начинаются задержки в очереди и обрывы соединений (`PrematureCloseException`).
* **Запас прочности:** Пропускная способность в **200–250 RPS** эквивалентна одновременной работе **1 000 – 3 000 активных пользователей** в веб-интерфейсе (с учетом пользовательских пауз *Think Time*), что обеспечивает более чем 10-кратный запас прочности для целевой аудитории до 100 одновременных пользователей.

### Запуск тестов

* **Быстрый запуск (с параметрами по умолчанию — ~200 RPS, 30s ramp + 180s hold):**
  ```bash
  mvn -pl eca-load-tests gatling:test -D gatling.http.ssl.useOpenSsl=false -D gatling.simulationClass=com.ecaservice.gatling.EvaluationApiSimulation
  ```

* **Запуск с переопределением окружения и профиля нагрузки:**
  ```bash
  mvn -pl eca-load-tests gatling:test \
    -Dgatling.http.ssl.useOpenSsl=false \
    -Dgatling.simulationClass=com.ecaservice.gatling.EvaluationApiSimulation \
    -DbaseUrl=http://localhost:8080 \
    -DoauthUrl=http://localhost:8080/eca-oauth/oauth2/token \
    -Dusername=admin \
    -Dpassword=secret \
    -DrampSeconds=30 \
    -DholdSeconds=180
  ```

После завершения теста интерактивный HTML-отчет сохраняется в `eca-load-tests/target/gatling/evaluationapisimulation-<timestamp>/index.html`.

### Параметры запуска (`-D`)

| Параметр | Значение по умолчанию | Описание |
| :--- | :--- | :--- |
| `baseUrl` | `http://localhost:8080` | Базовый URL API Gateway / тестируемого сервиса |
| `oauthUrl` | `http://localhost:8080/eca-oauth/oauth2/token` | URL эндпоинта получения OAuth2-токена |
| `clientId` | `swagger` | Идентификатор OAuth2-клиента |
| `clientSecret` | `swagger_secret` | Секрет OAuth2-клиента |
| `username` | `admin` | Логин пользователя для OAuth2 Password Grant |
| `password` | `secret` | Пароль пользователя для OAuth2 Password Grant |
| `rampSeconds` | `30` | Длительность плавного разгона нагрузки (в секундах) |
| `holdSeconds` | `180` | Длительность удержания целевой нагрузки (в секундах) |
| `preloadSize` | `100` | Количество записей `EvaluationLog`, предзагружаемых перед стартом |
| `readLogsStartUps` | `5.0` | Начальная интенсивность сценария чтения списков и деталей (юзеров/сек) |
| `readLogsTargetUps` | `75.0` | Целевая интенсивность сценария чтения списков и деталей (юзеров/сек, ×2 запроса) |
| `statisticsStartUps` | `1.0` | Начальная интенсивность сценария статистики и временных рядов (юзеров/сек) |
| `statisticsTargetUps` | `15.0` | Целевая интенсивность сценария статистики и временных рядов (юзеров/сек, ×3 запроса) |
| `rocCurveStartUps` | `1.0` | Начальная интенсивность сценария построения ROC-кривых (юзеров/сек) |
| `rocCurveTargetUps` | `5.0` | Целевая интенсивность сценария построения ROC-кривых (юзеров/сек) |
| `excelReportTargetUps` | `0.1` | Целевая интенсивность скачивания Excel-отчетов (юзеров/сек) |
