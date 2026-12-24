# FlowManager

FlowManager — сервис асинхронного управления конвертацией файлов в PDF.

Сервис принимает файлы через REST API, сохраняет их в S3-совместимом хранилище, отправляет запросы на конвертацию в PDF Toolkit через Apache Kafka, отслеживает состояние задач и предоставляет готовые файлы для скачивания.

## Архитектура

Проект построен на основе **Hexagonal Architecture (Ports and Adapters)**.

### Основные компоненты

- **REST API** — принимает файлы, предоставляет информацию о статусе конвертации и позволяет скачивать результаты.
- **Application Layer** — реализует сценарии использования приложения.
- **Domain Layer** — содержит доменную модель задач конвертации и бизнес-правила.
- **PostgreSQL** — хранит задачи конвертации, события Outbox и Inbox, а также операции очистки.
- **Outbox** — обеспечивает надёжную публикацию запросов в Kafka.
- **Inbox** — обеспечивает идемпотентную обработку результатов конвертации.
- **RustFS** — S3-совместимое объектное хранилище для исходных и готовых файлов.
- **PDF Toolkit** — отдельный worker-сервис, непосредственно выполняющий конвертацию файлов.

### Процесс конвертации

1. Клиент загружает файл через REST API.
2. FlowManager сохраняет исходный файл в RustFS.
3. FlowManager создаёт задачу конвертации и событие Outbox в одной транзакции PostgreSQL.
4. Outbox Publisher публикует запрос на конвертацию в Kafka.
5. PDF Toolkit получает запрос и выполняет конвертацию.
6. PDF Toolkit публикует результат в Kafka.
7. FlowManager обрабатывает результат через Inbox и обновляет задачу конвертации.
8. Клиент проверяет статус задачи и скачивает готовый файл.

### Kafka-топики

| Топик | Направление | Назначение |
|---|---|---|
| `to-convert` | FlowManager → PDF Toolkit | Запросы на конвертацию |
| `converted` | PDF Toolkit → FlowManager | Результаты конвертации |
| `converted-dlt` | Обработка ошибок | Dead Letter Topic |

Корреляция запросов и результатов выполняется через `eventId` и `correlationId`. Внутренний `fileId` FlowManager не входит во внешний Kafka-контракт.

## REST API

Базовый адрес: `http://localhost:8080`

### Загрузка файла

`POST /api/v1/files`

Тип содержимого: `multipart/form-data`

Поле формы: `file`

Пример:

```bash
curl -X POST http://localhost:8080/api/v1/files \
  -F "file=@document.txt"
```

Успешный ответ: `202 Accepted`

```json
{
  "fileId": "a0041ec6-1b1a-4d1c-a365-3c180d575ca3",
  "status": "PROCESSING"
}
```

Ответ также содержит заголовок `Location` со ссылкой на endpoint проверки статуса задачи.

### Получение статуса конвертации

`GET /api/v1/files/{fileId}/status`

Пример:

```bash
curl http://localhost:8080/api/v1/files/a0041ec6-1b1a-4d1c-a365-3c180d575ca3/status
```

Возможные статусы:

- `PROCESSING` — конвертация выполняется.
- `COMPLETED` — конвертация успешно завершена.
- `FAILED` — при конвертации произошла ошибка.

### Скачивание готового файла

`GET /api/v1/files/{fileId}/download`

Пример:

```bash
curl -o result.pdf \
  http://localhost:8080/api/v1/files/a0041ec6-1b1a-4d1c-a365-3c180d575ca3/download
```

Endpoint возвращает готовый файл.

## Надёжность и отказоустойчивость

В FlowManager реализованы механизмы обеспечения надёжной асинхронной обработки:

- **Transactional Outbox** — задача конвертации и исходящее событие сохраняются атомарно в одной транзакции.
- **Inbox и дедупликация** — предотвращают повторную обработку результатов.
- **Блокировки PostgreSQL** — координируют конкурентную обработку задач несколькими экземплярами сервиса.
- **Retry с exponential backoff и jitter** — обеспечивает повторные попытки при временных ошибках.
- **Dead Letter Topic** — изолирует сообщения, которые не удалось обработать.
- **Conversion Timeout** — завершает задачи, превысившие допустимое время обработки.
- **Retention Cleanup** — удаляет устаревшие задачи и связанные с ними объекты.

Значения по умолчанию:

- Срок хранения завершённых задач и результатов — 7 дней.
- Таймаут конвертации — 60 минут.

## Технологический стек

- Java 21
- Spring Boot 3.5.7
- Spring Data JPA
- Spring Kafka
- PostgreSQL
- Liquibase
- Apache Kafka
- RustFS (S3-compatible storage)
- AWS SDK for Java 2
- Maven
- Docker
- Docker Compose

## Конфигурация

Настройки приложения передаются через переменные окружения.

| Переменная | Назначение | Значение по умолчанию |
|---|---|---|
| `DB_URL` | JDBC URL PostgreSQL | `jdbc:postgresql://localhost:5435/flow_manager` |
| `DB_USERNAME` | Пользователь PostgreSQL | `flow_manager` |
| `DB_PASSWORD` | Пароль PostgreSQL | `change_me_local` |
| `KAFKA_BOOTSTRAP_SERVERS` | Адрес Kafka | `localhost:9094` |
| `KAFKA_CONSUMER_GROUP_ID` | Consumer Group Kafka | `flow-manager-conversion-results` |
| `S3_ENDPOINT` | Endpoint S3-хранилища | `http://localhost:9000` |
| `S3_ACCESS_KEY` | Ключ доступа S3 | Обязательный параметр |
| `S3_SECRET_KEY` | Секретный ключ S3 | Обязательный параметр |
| `S3_UPLOAD_BUCKET` | Bucket для загружаемых файлов | `uploads` |

Дополнительные параметры конвертации, Outbox и Cleanup определены в `application.yml`.

## Локальный запуск

### Требования

- Java 21
- Docker
- Docker Compose
- Maven или Maven Wrapper
- Запущенные экземпляры PostgreSQL, Kafka и RustFS

Создай локальный файл `.env` на основе `.env.example` и укажи необходимые учётные данные.

**Не добавляй `.env` с реальными секретами в Git.**

Запуск приложения:

Linux/macOS:

```bash
./mvnw spring-boot:run
```

Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

Если переменные окружения не переопределены, приложение использует адреса сервисов по умолчанию из `application.yml`.

## Запуск через Docker Compose

FlowManager запускается в Docker вместе с собственной базой PostgreSQL.

Kafka и RustFS являются внешними общими сервисами и должны быть доступны в Docker-сети `shared-services`.

Создание сети, если она ещё не существует:

```bash
docker network create shared-services
```

Убедись, что Kafka и RustFS запущены и подключены к этой сети.

Создай `.env` на основе `.env.example`, настрой учётные данные и выполни:

```bash
docker compose up -d --build
```

Проверка состояния контейнеров:

```bash
docker compose ps
```

Просмотр логов приложения:

```bash
docker compose logs -f flow-manager
```

Остановка приложения:

```bash
docker compose down
```

Данные PostgreSQL сохраняются в Docker volume `postgres_data`.

## Проверка состояния приложения

Для проверки доступности приложения используется Spring Boot Actuator:

```text
GET /actuator/health
```

Пример:

```bash
curl http://localhost:8080/actuator/health
```

## Тестирование

Запуск всех тестов:

Linux/macOS:

```bash
./mvnw clean test
```

Windows:

```powershell
.\mvnw.cmd clean test
```

## Связанные сервисы

**PDF Toolkit** — отдельный worker-сервис, который получает запросы на конвертацию из Kafka, выполняет обработку файлов и публикует результаты обратно в Kafka.