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

## Нагрузочное тестирование (Load Testing) WEB API

Нагрузочное тестирование REST API сервиса оценки классификаторов (`eca-server`) реализовано в отдельном Maven-модуле **`eca-load-tests`** с использованием **Gatling 3.17 (Java DSL)** и открытой модели нагрузки (`Open Workload Model`).

### Цели и методика
* **Инструмент:** Gatling 3.17.0 (`gatling-charts-highcharts`, `gatling-maven-plugin` 4.23.0), Java 21.
* **Авторизация:** OAuth2 Password Grant (`SCOPE_web`) через `eca-oauth` с автоматическим получением токена перед стартом симуляции (`before()`).
* **Подготовка данных:** Динамическая предзагрузка валидных идентификаторов завершенных оценок (`EvaluationLog`) через API перед подачей нагрузки для исключения синтетических ошибок `404/400` и равномерного распределения запросов по страницам и записям.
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

```bash
mvn -pl eca-load-tests gatling:test \
  -Dgatling.http.ssl.useOpenSsl=false \
  -Dgatling.simulationClass=com.ecaservice.gatling.EvaluationApiSimulation \
  -DbaseUrl=http://localhost:8080 \
  -DoauthUrl=http://localhost:8080/eca-oauth/oauth2/token \
  -DclientId=swagger \
  -DclientSecret=swagger_secret \
  -Dusername=admin \
  -Dpassword=secret \
  -DrampSeconds=30 \
  -DholdSeconds=180
```

После завершения теста интерактивный HTML-отчет сохраняется в `eca-load-tests/target/gatling/evaluationapisimulation-<timestamp>/index.html`.
