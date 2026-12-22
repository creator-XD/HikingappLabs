package org.example.repository;

import org.example.Constants;
import org.example.TestBase;
import org.example.config.DatabaseConfig;
import org.example.config.DatabasePlatform;
import org.example.config.DatabaseSettings;
import org.example.history.ExpeditionSnapshot;
import org.example.model.ApprovalStatus;
import org.example.model.Expedition;
import org.example.model.ExpeditionRole;
import org.example.model.ExpeditionState;
import org.example.model.ExpeditionStatus;
import org.example.model.MemberStatus;
import org.example.model.PersonalLoadMode;
import org.example.model.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class JdbcExpeditionRepositoryTest extends TestBase {

    private static final Instant TIMESTAMP =
            Instant.parse("2027-01-10T09:00:00.123456789Z");

    @TempDir
    Path tempDir;

    private JdbcConnectionFactory connectionFactory;
    private JdbcConnectionFactory postgresFactory;
    private String postgresSchema;

    //удаляем только тестовую схему PostgreSQL
    @AfterEach
    void cleanUp() throws SQLException {
        if (postgresSchema != null) {
            try (Connection connection = postgresFactory.openConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA " + postgresSchema + " CASCADE");
            }
        }
    }

    //проверяем создание таблиц и повторную инициализацию
    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void initializesDataSource(DatabasePlatform platform)
            throws IOException, SQLException {
        ExpeditionDatabaseRepository repository = newRepository(platform);

        assertTrue(repository.findAll().isEmpty());

        Expedition expedition = newExpedition("Таганай");
        repository.create(expedition);
        repository.initDataSource();

        assertTrue(repository.findById(expedition.getId()).isPresent());
        assertEquals(1, repository.findAll().size());
    }

    //проверяем ошибку чтения и инициализации ещё не созданных таблиц в режиме только чтения
    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void rejectsInitializingReadOnlyDataSource(DatabasePlatform platform)
            throws IOException, SQLException {
        DatabaseSettings settings = isolatedSettings(platform);
        String readOnlyUrl;

        if (platform == DatabasePlatform.POSTGRESQL) {
            //режим только чтения действует только для отдельного тестового соединения
            String url = settings.url();
            readOnlyUrl = url + (url.contains("?") ? "&" : "?")
                    + "options=-c%20default_transaction_read_only%3Don";
        } else {
            Path database = Files.createFile(tempDir.resolve("hikingapp.db"));
            readOnlyUrl = "jdbc:sqlite:" + database.toUri().toASCIIString() + "?mode=ro";
        }

        JdbcConnectionFactory readOnlyFactory = new JdbcConnectionFactory(new DatabaseSettings(
                platform, readOnlyUrl, settings.username(), settings.password()));

        //проверяем что соединение с базой доступно перед вызовом метода инициализации
        try (Connection connection = readOnlyFactory.openConnection()) {
            assertTrue(connection.isValid(2));
        }

        ExpeditionDatabaseRepository readOnlyRepository = new JdbcExpeditionRepository(readOnlyFactory);
        assertThrows(SQLException.class, readOnlyRepository::initDataSource);

        ExpeditionDatabaseRepository writableRepository = new JdbcExpeditionRepository(
                new JdbcConnectionFactory(settings));
        assertThrows(SQLException.class, writableRepository::findAll);

        //проверяем что после ошибки обычная инициализация работает
        writableRepository.initDataSource();
        assertTrue(writableRepository.findAll().isEmpty());
    }

    //сохраняем поход с участниками и проверяем восстановление всех полей
    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void createsAndReadsExpedition(DatabasePlatform platform)
            throws IOException, SQLException {
        ExpeditionDatabaseRepository repository = newRepository(platform);

        Expedition original = expeditionWithState(UUID.randomUUID(), "Таганай 'Урал'",
                List.of(member("Маша", ExpeditionRole.LEADER),
                        member("Иван", ExpeditionRole.MEMBER)));

        repository.create(original);
        Expedition restored = repository.findById(original.getId()).orElseThrow();

        assertNotSame(original, restored);
        assertEquals(ExpeditionSnapshot.toMap(original),
                ExpeditionSnapshot.toMap(restored));

        for (var member : restored.getMembers()) {
            assertSame(restored, member.getExpedition());
        }
    }

    //читаем несколько походов с одинаковым названием
    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void findsAllExpeditions(DatabasePlatform platform)
            throws IOException, SQLException {
        ExpeditionDatabaseRepository repository = newRepository(platform);

        Expedition first = newExpedition("Таганай");
        Expedition second = newExpedition("Таганай");

        repository.create(first);
        repository.create(second);

        List<Expedition> expeditions = repository.findAll();

        assertEquals(2, expeditions.size());
        assertEquals(Set.of(first.getId(), second.getId()),
                Set.copyOf(expeditions.stream().map(Expedition::getId).toList()));

        assertTrue(repository.findById(first.getId())
                .orElseThrow().getMembers().isEmpty());
    }

    //обновляем поля и коллекцию участников выбранного похода
    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void updatesExpedition(DatabasePlatform platform)
            throws IOException, SQLException {
        ExpeditionDatabaseRepository repository = newRepository(platform);

        Expedition original = newExpeditionWithLeader("Таганай",
                new User("Маша", "masha@example.com"));

        Expedition other = newExpedition("Алтай");
        repository.create(original);
        repository.create(other);

        Expedition updated = expeditionWithState(original.getId(), "Таганай обновлённый",
                List.of(member("Иван", ExpeditionRole.LEADER),
                        member("Маша", ExpeditionRole.MEMBER)));

        assertTrue(repository.update(updated));

        Expedition restored = repository.findById(original.getId()).orElseThrow();
        assertEquals(ExpeditionSnapshot.toMap(updated),
                ExpeditionSnapshot.toMap(restored));

        assertEquals(ExpeditionSnapshot.toMap(other),
                ExpeditionSnapshot.toMap(repository.findById(other.getId()).orElseThrow()));

        Expedition withoutMembers = expeditionWithState(original.getId(),
                "Таганай", List.of());

        assertTrue(repository.update(withoutMembers));
        assertTrue(repository.findById(original.getId())
                .orElseThrow().getMembers().isEmpty());
    }

    //проверяем удаление похода и каскадное удаление его участников
    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void deletesExpeditionAndMembers(DatabasePlatform platform)
            throws IOException, SQLException {
        ExpeditionDatabaseRepository repository = newRepository(platform);

        Expedition first = newExpeditionWithLeader("Таганай",
                new User("Маша", "masha@example.com"));

        Expedition second = newExpeditionWithLeader("Таганай",
                new User("Иван", "ivan@example.com"));

        repository.create(first);
        repository.create(second);

        assertTrue(repository.deleteById(first.getId()));

        assertTrue(repository.findById(first.getId()).isEmpty());
        assertEquals(0, countMembers(first.getId()));
        assertEquals(1, countMembers(second.getId()));

        assertEquals(ExpeditionSnapshot.toMap(second),
                ExpeditionSnapshot.toMap(repository.findById(second.getId()).orElseThrow()));
    }

    //проверяем повторяющиеся и отсутствующие UUID
    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void handlesMissingAndDuplicateIds(DatabasePlatform platform)
            throws IOException, SQLException {
        ExpeditionDatabaseRepository repository = newRepository(platform);

        Expedition original = newExpedition("Таганай");
        repository.create(original);

        assertThrows(SQLException.class, () -> repository.create(original));

        Expedition missing = newExpedition("Алтай");

        assertTrue(repository.findById(missing.getId()).isEmpty());
        assertFalse(repository.update(missing));
        assertFalse(repository.deleteById(missing.getId()));
        assertEquals(1, repository.findAll().size());
    }

    //имитируем ошибку записи участников и проверяем откат транзакции
    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void rollsBackFailedWrite(DatabasePlatform platform)
            throws IOException, SQLException {
        ExpeditionDatabaseRepository repository = newRepository(platform);

        Expedition original = newExpeditionWithLeader("Таганай",
                new User("Маша", "masha@example.com"));
        repository.create(original);

        //добавляем тестовое ограничение для вызова ошибки при пакетной записи
        try (Connection connection = connectionFactory.openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE UNIQUE INDEX test_unique_member_name
                    ON expedition_members(display_name)
                    """);
        }

        List<ExpeditionState.Member> duplicates = List.of(
                member("Повтор", ExpeditionRole.LEADER),
                member("Повтор", ExpeditionRole.MEMBER));

        Expedition invalidUpdate = expeditionWithState(original.getId(),
                "Изменённый поход", duplicates);

        assertThrows(SQLException.class, () -> repository.update(invalidUpdate));

        assertEquals(ExpeditionSnapshot.toMap(original),
                ExpeditionSnapshot.toMap(repository.findById(original.getId()).orElseThrow()));

        Expedition invalidCreate = expeditionWithState(UUID.randomUUID(),
                "Новый поход", duplicates);

        assertThrows(SQLException.class, () -> repository.create(invalidCreate));
        assertTrue(repository.findById(invalidCreate.getId()).isEmpty());
        assertEquals(1, repository.findAll().size());
    }

    //переключаем платформу в конфигурационном файле
    @Test
    void switchesDatabasesThroughConfig() throws IOException, SQLException {
        ExpeditionDatabaseRepository postgres =
                newRepository(DatabasePlatform.POSTGRESQL);

        Expedition first = newExpedition("Таганай");
        postgres.create(first);

        ExpeditionDatabaseRepository sqlite =
                newRepository(DatabasePlatform.SQLITE);

        assertTrue(sqlite.findAll().isEmpty());

        Expedition second = newExpedition("Алтай");
        sqlite.create(second);

        assertTrue(postgres.findById(first.getId()).isPresent());
        assertTrue(postgres.findById(second.getId()).isEmpty());

        assertTrue(sqlite.findById(second.getId()).isPresent());
        assertTrue(sqlite.findById(first.getId()).isEmpty());
    }

    //создаём изолированный репозиторий выбранной СУБД
    private ExpeditionDatabaseRepository newRepository(DatabasePlatform platform)
            throws IOException, SQLException {
        DatabaseSettings settings = isolatedSettings(platform);
        connectionFactory = new JdbcConnectionFactory(settings);

        //проверяем выбранную СУБД и схему перед созданием таблиц
        try (Connection connection = connectionFactory.openConnection()) {
            if (platform == DatabasePlatform.POSTGRESQL) {
                assertEquals("PostgreSQL",
                        connection.getMetaData().getDatabaseProductName());
                assertEquals(postgresSchema, connection.getSchema());
            } else {
                assertEquals("SQLite",
                        connection.getMetaData().getDatabaseProductName());
            }
        }

        ExpeditionDatabaseRepository repository =
                new JdbcExpeditionRepository(connectionFactory);

        repository.initDataSource();
        return repository;
    }

    //выбираем отдельную тестовую схему PostgreSQL или временный файл SQLite
    private DatabaseSettings isolatedSettings(DatabasePlatform platform)
            throws IOException, SQLException {
        Properties properties = readProfiles();
        properties.setProperty("db.platform", platform.name().toLowerCase(Locale.ROOT));

        if (platform == DatabasePlatform.POSTGRESQL) {
            DatabaseSettings baseSettings = loadSettings(properties);
            postgresFactory = new JdbcConnectionFactory(baseSettings);

            String schema = "hikingapp_test_"
                    + UUID.randomUUID().toString().replace("-", "");

            try (Connection connection = postgresFactory.openConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("CREATE SCHEMA " + schema);
                postgresSchema = schema;
            }

            String url = baseSettings.url();
            properties.setProperty("db.postgresql.url",
                    url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema);
        } else {
            Path database = tempDir.resolve("hikingapp.db");
            properties.setProperty("db.sqlite.url",
                    "jdbc:sqlite:" + database.toString().replace('\\', '/'));
        }

        DatabaseSettings settings = loadSettings(properties);
        assertEquals(platform, settings.platform());
        return settings;
    }

    //читаем параметры подключения из встроенной конфигурации
    private Properties readProfiles() throws IOException {
        Properties properties = new Properties();

        try (InputStream input = getClass().getResourceAsStream("/database.properties")) {
            if (input == null) {
                throw new IOException("Файл database.properties не найден");
            }
            try (Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
        }

        return properties;
    }

    //загружаем настройки из временного файла конфигурации
    private DatabaseSettings loadSettings(Properties properties) throws IOException {
        Path config = tempDir.resolve("database.properties");

        try (Writer writer = Files.newBufferedWriter(config, StandardCharsets.UTF_8)) {
            properties.store(writer, null);
        }

        String previous = System.getProperty(Constants.DATABASE_CONFIG_PATH_PROPERTY);
        System.setProperty(Constants.DATABASE_CONFIG_PATH_PROPERTY, config.toString());

        try {
            return DatabaseConfig.load();
        } finally {
            if (previous == null) {
                System.clearProperty(Constants.DATABASE_CONFIG_PATH_PROPERTY);
            } else {
                System.setProperty(Constants.DATABASE_CONFIG_PATH_PROPERTY, previous);
            }
        }
    }

    //считаем записи участников указанного похода
    private int countMembers(UUID id) throws SQLException {
        String sql = "SELECT COUNT(*) FROM expedition_members WHERE expedition_id = ?";

        try (Connection connection = connectionFactory.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id.toString());

            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    //создаём поход с заполненными и необязательными полями
    private Expedition expeditionWithState(UUID id, String title,
                                           List<ExpeditionState.Member> members) {
        return new Expedition(new ExpeditionState(
                id, title, ExpeditionStatus.DRAFT,
                START_DATE, START_DATE.plusDays(3), ApprovalStatus.NOT_APPROVED,
                TIMESTAMP, "", 3000000000L, 0L, null, null, TIMESTAMP, members
        ));
    }

    //создаём данные участника для тестов
    private ExpeditionState.Member member(String name, ExpeditionRole role) {
        return new ExpeditionState.Member(
                new ExpeditionState.Account(name, ""),
                role, MemberStatus.ACTIVE, TIMESTAMP,
                5000L, 12000L, null, PersonalLoadMode.ITEMS, 0L
        );
    }
}
