Модуль eca-notification-service
========================================

Описание
----------------------------------------
   Данный модуль предоставляет следующий функционал:

1. REST API для работы с центром уведомлений пользователя.
2. API для отправки web - пушей с помощью web - сокетов.
3. API для отправки email.
4. API для настройки уведомлений в профиле пользователя.

Пуши могут быть следующих видов:

1) Простые системные, например изменение статуса заявки.
2) Пользовательские пуши

Необходимый софт
----------------------------------------
* Openjdk 21
* maven => 3.9.2
* База данных PostgreSQL 17.6 для хранения информации.

Описание ключевой конфигурации модуля
----------------------------------------
Настройки для проекта находятся в файле application.yml. Ниже приведены основные параметры:
1) spring.datasource - настройки БД для хранения информации
2) app — основные настройки модуля:
   * app.encrypt.password - пароль для алгоритма генерации ключа PBKDF2WithHmacSHA1
   * app.encrypt.salt - соль для алгоритма генерации ключа PBKDF2WithHmacSHA1
   * app.emailCodesMapping - маппинг кодов шаблонов email сообщений в тип события
   * app.webPushCodesMapping - маппинг кодов уведомлений приложения в тип события
3) queues - настройки ws очередей для веб - сокетов
    * pushQueue - название ws очереди для отправки пушей
4) open-api - настройки Swagger
   * open-api.tokenBaseUrl - базовый url - сервера авторизации
   * open-api.projectVersion - версия API
   * open-api.title - краткое название API
   * open-api.description - описание API
   * open-api.author - автор
   * open-api.email - email для связи
   * open-api.basePath - базовый префикс для API
   * open-api.apiAuth - настройки авторизации
   * open-api.apiAuth.scopes - список scopes
5) auth-server - настройки интеграции с eca-oauth
   * baseUrl - базовый url eca-oauth
   * clientId - идентификатор клиента
   * clientSecret - пароль клиента
6) spring.profiles.active=logging-json — включение логирования в формате JSON (по умолчанию, без этого профиля, используется текстовый формат).
9) user-notification - дефолтные настройки для уведомлений пользователя
   * user-notification.emailEnabled - глобальный флаг вкл./выкл. отправки email сообщений
   * user-notification.webPushEnabled - глобальный флаг вкл./выкл. отправки пуш уведомлений в приложении
   * user-notification.notificationEventOptions - настройки событий уведомлений
   * user-notification.dataEventRetryIntervalSeconds - интервал в сек. между запуском scheduler для повторной отправки событий изменений настроек профиля пользователя
   * user-notification.rabbit.exchangeName - название exchange для отправки событий изменений настроек профиля пользователя
10) mail - настройки для отправки email
   * maxFailedAttemptsToSent - максимальное число попыток для отправки email
   * pageSize - число писем для отправки за один раз
   * delaySeconds - интервал в сек. между отправками писем
   * sender - Email отправителя
11) web-push — настройки для уведомлений приложения:
   * notificationLifeTimeDays - время жизни уведомления для пользователя (в днях)
   * pushTokenValidityMinutes - время жизни токена для пуш уведомлений
   * rabbit.enabled - вкл./выкл. обработки пушей из rabbit mq
   * rabbit.queueName - очередь для получения и сохранения пушей
    
Инструкция по развертыванию
----------------------------------------
       
1. Собрать проект с помощью системы сборки проекта maven. Ниже приведен пример команды:

   mvn clean install
   
2. Запустить проект с помощью команды:

    java -jar /target/eca-notification-service.jar

   
