Модуль автотестов
========================================

Описание
----------------------------------------
Данный модуль предоставляет следующий функционал:

1. Запуск авто тестов на построение экспериментов с контролем основных точек процесса.
2. Запуск авто тестов на построение моделей классификаторов. 
3. Построение сводных отчетов по автоматическому тестированию.

Необходимый софт
----------------------------------------
* Openjdk 21
* maven => 3.9.2
* Rabbit MQ => 3.8.14
* Postgres Database для хранения информации 17.6

Описание ключевой конфигурации модуля
----------------------------------------
Настройки для проекта eca-auto-tests находятся в application.yml. Основные параметры:
1) spring.datasource - настройки БД для хранения информации
2) auto-tests — настройки параметров для тестов:
   * auto-tests.requestTimeoutInSeconds - таймаут для обработки одного запроса сервером eca - server
   * auto-tests.classifiersDataPath - относительный путь к директории (в resources) с тестовыми данными для моделей классификаторов
   * auto-tests.experimentsDataPath - относительный путь к директории (в resources) с тестовыми данными для экспериментов
   * auto-tests.pageSize - размер страницы для постраничной обработки
   * auto-tests.delaySeconds - интервал между запусками scheduler для обработки тестов
   * auto-tests.schedulerPoolSize - размер пула потоков для шедулера
   * auto-tests.ecaErsBaseUrl - базовый url eca-ers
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
   * queue.experimentRequestQueue - очередь запросов на создание заявок на эксперимент
   * queue.experimentReplyToQueue - очередь ответов от eca - server для экспериментов
   * queue.evaluationRequestQueue - очередь запросов на построение моделей классификаторов
   * queue.evaluationReplyToQueue - очередь ответов от eca - server для моделей классификаторов
   * queue.authToken - personal access token для авторизации сообщений
5) mail - настройки интеграции с почтой
  * mail.userName - логин пользователя
  * mail.password - пароль пользователя
  * mail.enabled - вкл./выкл. получение email сообщений

Инструкция по развертыванию
----------------------------------------

1. Собрать проект с помощью команды:
    
   mvn clean install

2. Запустить проект с помощью команды:

java --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.base/java.math=ALL-UNNAMED --add-opens=java.base/java.util=ALL-UNNAMED --add-opens=java.base/java.util.concurrent=ALL-UNNAMED --add-opens=java.base/java.net=ALL-UNNAMED --add-opens=java.base/java.text=ALL-UNNAMED --add-opens=java.sql/java.sql=ALL-UNNAMED -jar target/eca-auto-tests.jar
         
3. Страница с документацией swagger находится по адресу http://[host]:[port]/eca-auto-tests/swagger-ui.html, где host и port
соответственно адрес машины и порт на котором развернуто приложение.

### Запуск авто тестов через JUnit (`EvaluationAutoTest`)

Для ручного запуска прогона и автоматической генерации итогового отчета используется тест `src/test/java/com/ecaservice/auto/test/EvaluationAutoTest.java`.

* **Быстрый запуск**
  ```bash
  mvn -pl eca-auto-tests test -D runAutoTest=true -D test=EvaluationAutoTest
  ```

После завершения прогона отчет сохраняется в `eca-auto-tests/target/auto-test-report-<testUuid>.zip`.