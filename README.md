8 лабораторных 
## ЛР1 Проектирование модели предметной области
 - User
 - Expedition
 - ExpeditionMember
 - ExpeditionRole
 - ExpeditionStatus
 - ApprovalStatus
 - MemberStatus
 - PersonalLoadMode
 - InMemoryRepository
 - ExpeditionService

---
## ЛР2 Настройка журнализации событий
- pom.xml log4j-api и log4j-core
- log4j2.properties 
- HikingAppClient 

- HikingAppClientTest
Run в HikingAppClient без параметров , результат в консоли и в logs/hikingapp.log
---
## ЛР3 Настройка переменных окружения библиотеки
- Constants
- environment.properties 
- environment.yml
- environment.xml
- ConfigFiles
- EnvironmentSettings
- PropertiesConfig
- YamlConfig
- XmlConfig
- HikingAppClient

- PropertiesConfigTest
- YamlConfigTest
- XmlConfigTest
Run в HikingAppClient 
в VM options -Dhikingapp.config=demo-environment.yml

---
## ЛР4 Реализация возможности ведения истории изменения объектов
- Constants
- HistoryContent
- ExpeditionState
- ExpeditionSnapshot
- HistoryRepository
- MongoHistoryRepository

- ExpeditionSnapshotTest
- MongoHistoryRepositoryTest
 Run в HikingAppClient с аргументом ‐‐demo‐history
 docker exec -it hikingapp-mongo mongosh
 use hikingapp
const doc = db.history.findOne({  _id: " " })
printjson(doc)

---
## ЛР5 Реализация API для работы с файловыми источниками данных
- Expedition (final UUID id)
- ExpeditionState(final UUID id)
- ExpeditionSnapshot(fromMap())
- ExpeditionFileRepository
- AbstractExpeditionFileRepository
- CsvExpeditionMapper
- CsvExpeditionRepository
- XmlExpeditionMapper
- XmlExpeditionRepository
- HikkingAppClient(runFileDemo() )


- ExpeditionSnapshotTest
- CsvExpeditionRepositoryTest
- XmlExpeditionRepositoryTest

Run HikingAppClient --demo-files

---
## ЛР6 Обработка ошибок
- ExpeditionFileException
- AbstractExpeditionFileRepository(проверки пути и содержимого)

- ExpeditionFileRepositoryErrorTest
## ЛР7 Реализация API для работы с базами данных 
- database.properties
- Constants
- ConfigFiles
- DatabasePlatform
- DatabaseSettings
- DatabaseConfig
- database‐schema.sql
- ExpeditionDatabaseRepository
- JdbcConnectionFactory
- JdbcExpeditionRepository

- JdbcExpeditionRepositoryTest
docker start hikingapp-lab7-postgres
docker ps

`JdbcExpeditionRepositoryTest`

## ЛР8 Создание Unit тестов
- UserRepository
- InMemoryUserRepository
- ExpeditionService(UserRepository,InMemoryUserRepository)
- HikingAppClient

- TestBase
- ExpeditionServiceTest
- InMemoryUserRepositoryTest
- InMemoryRepositoryTest
- MongoHistoryRepositoryTest
- CsvExpeditionRepositoryTest
- XmlExpeditionRepositoryTest
- ExpeditionFileRepositoryErrorTest
- JdbcExpeditionRepositoryTest

## CLI и полная модель HikingApp

Из каталога `HikingappLabs` соберите приложение на Java 22.

```powershell
mvn package
$jar = 'target/HikingappLabs-1.0-SNAPSHOT-cli.jar'
java -jar $jar
```

По умолчанию CLI использует SQLite в `data/hikingapp.db`. Команды создают схему при первом подключении. Для старой базы миграция добавляет недостающие таблицы и связи с аккаунтами. Журнал изменений записывается вместе с данными, а диагностический журнал CLI находится в `logs/hikingapp.log`.

### Интерактивное меню

При запуске без команды откроется главное меню. Для работы с PostgreSQL запустите `java -jar $jar --configured-db`. В IntelliJ IDEA используйте класс `org.example.cli.HikingAppCli` и Java 22. Для PostgreSQL укажите `--configured-db` в **Program arguments** и вводите ответы во вкладке **Run**.

Введите номер раздела, затем номер действия. Например, `1 → 3` создаёт пользователя, `2 → 3` создаёт поход с выбранным руководителем, а `9` открывает задачи подготовки. Для просмотра и изменения существующей записи выберите её по номеру. При редактировании выберите нужные поля и нажмите **Сохранить изменения**. `0` возвращает назад или завершает работу из главного меню. В форме `:назад` отменяет текущую операцию.

Команда `java -jar $jar --help` показывает параметры и синтаксис отдельных команд.

| Параметр перед командой | Хранилище |
| --- | --- |
| `--db FILE` | Другой файл SQLite |
| `--configured-db` | PostgreSQL или SQLite из `database.properties`. Внешний файл задаётся через `-Dhikingapp.database.config=FILE` перед `-jar` |
| `--csv FILE` | Полный план и журнал изменений в одном CSV |
| `--xml FILE` | Полный план и журнал изменений в одном XML |

### Команды

Для сущностей доступны `list`, `get ID`, `create JSON`, `update ID JSON` и `delete ID`. Вместо JSON можно передать `@файл.json` в UTF-8. Для `update` достаточно указать изменяемые поля. UUID создаётся автоматически, когда его нет в JSON.

| Сущность | Ключ | Поля и связи |
| --- | --- | --- |
| `user` | Email | `email`, `displayName` |
| `expedition` | UUID | `title`, `startDate`, `endDate`. Дополнительно статус, ограничения группы, комментарий, время и email согласования |
| `member` | UUID похода и email | `role`, `status`, индивидуальные ограничения и режим учёта личного веса |
| `route` | UUID | `expeditionId`, `name`, `currentVersionId` |
| `route-version` | UUID | `path`, упорядоченные `controlPoints`. Номер, время создания, длина и набор высоты вычисляются при сохранении |
| `daily-stage` | UUID | `routeVersionId`, `dayNumber`, `startOffsetM`, `endOffsetM`, `status`, `campsiteLocation`, `campsiteName` |
| `equipment-item` | UUID | `name`, `category`, `weightGrams`, `capacityPeople`, `volumeMl`, `ownerEmail` |
| `expedition-equipment` | UUID | `expeditionId`, `equipmentItemId`, `scope`, `availability`, `personalMemberEmail`, `carrierEmail`, `assignedAt`, `readiness`, `readinessComment`, `readyAt` |
| `preparation-task` | UUID | `expeditionId`, `title`, `status`, `comment`, `responsibleEmail` |

Команда `expedition draft EMAIL TITLE START_ISO END_ISO` создаёт черновик с руководителем. Участники управляются командами `member list EXPEDITION_ID`, `member get EXPEDITION_ID EMAIL`, `member create EXPEDITION_ID EMAIL JSON`, `member update EXPEDITION_ID EMAIL JSON` и `member delete EXPEDITION_ID EMAIL`.

Команды `route-version create ROUTE_ID JSON` и `route-version update VERSION_ID JSON` создают новую текущую версию. Дневные переходы сохраняют ссылку на свою версию. Напрямую удалить версию с переходами можно после переноса или удаления этих переходов. Для каждой точки укажите `longitude` и `latitude` в градусах и при наличии `elevationM` в метрах.

```powershell
'{"email":"anna@example.com","displayName":"Анна"}' | Set-Content -Encoding utf8 user.json
java -jar $jar --actor Анна user create '@user.json'
$trip = java -jar $jar --actor Анна expedition draft anna@example.com "Поход на Таганай" 2027-06-12 2027-06-14 | ConvertFrom-Json
@{expeditionId=$trip.id; name='Таганай'} | ConvertTo-Json | Set-Content -Encoding utf8 route.json
$route = java -jar $jar route create '@route.json' | ConvertFrom-Json
'{"path":[{"longitude":59.78,"latitude":55.27,"elevationM":450},{"longitude":59.79,"latitude":55.28,"elevationM":530}]}' |
    Set-Content -Encoding utf8 path.json
$version = java -jar $jar route-version create $route.id '@path.json' | ConvertFrom-Json
java -jar $jar expedition get $trip.id
java -jar $jar member list $trip.id
java -jar $jar history list
```

Журнал хранит снимки CRUD-операций для всех сущностей. `history get ID` читает одну запись. Команда `history mongo DATABASE` публикует снимки в MongoDB с сохранением UUID и поддерживает повторный запуск. По умолчанию она обращается к `127.0.0.1:27017`. Для другого сервера задайте `HIKINGAPP_MONGO_URI`.

### Таблицы и проверки

Новые связи и таблицы описаны в `database-schema.sql` и `planning-schema.sql`. Участник хранится в `expedition_members`. Ссылка на пользователя опирается на email, а порядок участников хранится отдельно. Версия принадлежит маршруту, переход принадлежит версии. Переносчик вещи и ответственный за задачу должны состоять в соответствующем походе.

```mermaid
erDiagram
    USERS o|--o{ EXPEDITIONS : approves
    USERS o|--o{ EXPEDITION_MEMBERS : account
    EXPEDITIONS ||--o{ EXPEDITION_MEMBERS : includes
    EXPEDITIONS ||--o| ROUTES : plans
    ROUTES ||--o{ ROUTE_VERSIONS : has
    ROUTES ||--o| ROUTE_CURRENT_VERSIONS : selects
    ROUTE_VERSIONS ||--o| ROUTE_CURRENT_VERSIONS : current
    ROUTE_VERSIONS ||--o{ DAILY_STAGES : measures
    USERS o|--o{ EQUIPMENT_ITEMS : owns
    EQUIPMENT_ITEMS ||--o{ EXPEDITION_EQUIPMENT : used
    EXPEDITIONS ||--o{ EXPEDITION_EQUIPMENT : packs
    EXPEDITION_MEMBERS o|--o{ EXPEDITION_EQUIPMENT : carries
    EXPEDITION_MEMBERS o|--o{ EXPEDITION_EQUIPMENT : uses
    EXPEDITIONS ||--o{ PREPARATION_TASKS : tracks
    EXPEDITION_MEMBERS o|--o{ PREPARATION_TASKS : responsible
```

Ошибки ввода и нарушенные связи дают код завершения `2`, ошибки хранилища дают `1`. При исключении транзакция JDBC откатывается. CSV и XML сначала записываются во временный файл, который заменяет исходный только после успешной записи.

`mvn test` запускает модульные тесты, проверки CLI и интеграционные тесты для SQLite, PostgreSQL, MongoDB, CSV и XML. Для существующих интеграционных тестов нужны локальные PostgreSQL и MongoDB из ЛР4 и ЛР7.
