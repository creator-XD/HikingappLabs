package org.example.repository;

import org.example.config.DatabaseConfig;
import org.example.config.DatabasePlatform;
import org.example.config.DatabaseSettings;
import org.example.model.ApprovalStatus;
import org.example.model.AvailabilityStatus;
import org.example.model.DailyStage;
import org.example.model.EquipmentCategory;
import org.example.model.EquipmentItem;
import org.example.model.EquipmentScope;
import org.example.model.Expedition;
import org.example.model.ExpeditionEquipment;
import org.example.model.ExpeditionRole;
import org.example.model.ExpeditionState;
import org.example.model.HistoryContent;
import org.example.model.HistoryStatus;
import org.example.model.Point;
import org.example.model.PreparationTask;
import org.example.model.ReadinessStatus;
import org.example.model.Route;
import org.example.model.StageStatus;
import org.example.model.User;
import org.example.service.PlanningService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.example.repository.EntityType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PlanningStorageTest {
    private static final String LEADER = "leader@example.test";
    private static final String MEMBER = "member@example.test";
    private static final LocalDate START = LocalDate.of(2027, 2, 1);
    private static final Instant READY = Instant.parse("2027-01-31T09:00:00Z");

    @TempDir
    Path temp;

    @FunctionalInterface
    private interface StoreFactory {
        PlanningStore open() throws IOException;
    }

    @FunctionalInterface
    private interface StorageCheck {
        void run(StoreFactory factory) throws IOException;
    }

    @ParameterizedTest
    @EnumSource(PlanningFileStore.Format.class)
    void commitsAndReopensProjectInBothFileFormats(PlanningFileStore.Format format) throws IOException {
        Path file = temp.resolve("plan." + format.name().toLowerCase(java.util.Locale.ROOT));
        verifyLifecycle(() -> new PlanningFileStore(file, format));
    }

    @Test
    void sqlitePersistsAndReopensAllEntities() throws IOException {
        var factory = sqlite("plan.db");
        verifyLifecycle(() -> new JdbcPlanningStore(factory));
    }

    @Test
    void postgresPersistsAndReopensAllEntities() throws IOException, SQLException {
        withPostgres(PlanningStorageTest::verifyLifecycle);
    }

    private static void withPostgres(StorageCheck check) throws IOException, SQLException {
        var settings = DatabaseConfig.load();
        assumeTrue(settings.platform() == DatabasePlatform.POSTGRESQL, "PostgreSQL не настроен");
        var factory = new JdbcConnectionFactory(settings);
        String schema = "hiking_plan_test_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = factory.openConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        } catch (SQLException ex) {
            if (ex.getSQLState() != null && ex.getSQLState().startsWith("08")) {
                assumeTrue(false, "PostgreSQL недоступен: " + ex.getMessage());
            }
            throw ex;
        }
        try {
            String separator = settings.url().contains("?") ? "&" : "?";
            var isolated = new DatabaseSettings(settings.platform(), settings.url() + separator + "currentSchema=" + schema,
                    settings.username(), settings.password());
            check.run(() -> new JdbcPlanningStore(new JdbcConnectionFactory(isolated)));
        } finally {
            try (var connection = factory.openConnection(); var statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static void verifyLifecycle(StoreFactory factory) throws IOException {
        var service = open(factory);
        service.create(USER, new User("Анна", LEADER));
        service.create(USER, new User("Иван", MEMBER));
        UUID trip = service.createDraft(LEADER, "Маршрут & горы <1>", START, START.plusDays(2)).getId();
        service.update(EXPEDITION, trip.toString(), previous -> approved(previous, "Утверждён", LEADER));
        service.createMember(trip, MEMBER,
                new PlanningService.MemberInput(ExpeditionRole.MEMBER, null, 9000L, 14000L, 1000L, null, null));
        Route route = service.create(ROUTE, new Route(UUID.randomUUID(), trip, "Тропа", null));
        var path = List.of(new Point(60.6, 56.8, 200d), new Point(60.63, 56.82, 225d));
        var firstVersion = service.createVersion(route.id(), path, List.of(path.getLast()));
        var stage = service.create(STAGE, new DailyStage(UUID.randomUUID(), firstVersion.id(), 1,
                BigDecimal.ZERO, new BigDecimal("800.125"), null, path.getFirst(), "Ночёвка"));
        var item = service.create(ITEM, new EquipmentItem(UUID.randomUUID(), "Палатка", new EquipmentCategory("Палатки"),
                2500L, 3, 5_000_000_000L, LEADER));
        var equipment = service.create(EQUIPMENT, new ExpeditionEquipment(UUID.randomUUID(), trip, item.id(),
                EquipmentScope.PERSONAL, AvailabilityStatus.AVAILABLE, LEADER, MEMBER, READY,
                ReadinessStatus.READY, "Готово & проверено", READY));
        var task = service.create(TASK, new PreparationTask(UUID.randomUUID(), trip, "Аптечка",
                null, "проверить\nперед выходом", MEMBER));

        var reopened = open(factory);
        assertEquals("Анна", reopened.get(USER, LEADER).getDisplayName());
        assertEquals(LEADER, reopened.get(EXPEDITION, trip.toString()).getApprovedByEmail());
        assertEquals("Утверждён", reopened.get(EXPEDITION, trip.toString()).getApprovalComment());
        assertEquals(9000L, reopened.member(trip, MEMBER).maxLoadGrams());
        assertEquals(firstVersion.id(), reopened.get(ROUTE, route.id().toString()).currentVersionId());
        assertEquals(firstVersion, reopened.get(VERSION, firstVersion.id().toString()));
        assertEquals(stage, reopened.get(STAGE, stage.id().toString()));
        assertEquals(item, reopened.get(ITEM, item.id().toString()));
        assertEquals(equipment, reopened.get(EQUIPMENT, equipment.id().toString()));
        assertEquals(task, reopened.get(TASK, task.id().toString()));

        reopened.update(USER, MEMBER, previous -> new User("Иван Петров", MEMBER));
        assertEquals("Иван Петров", reopened.member(trip, MEMBER).user().displayName());
        reopened.update(EXPEDITION, trip.toString(), previous -> approved(previous, "Готов", LEADER));
        reopened.update(ROUTE, route.id().toString(),
                previous -> new Route(previous.id(), previous.expeditionId(), "Новая тропа", previous.currentVersionId()));
        var secondVersion = reopened.reviseVersion(firstVersion.id(), path, null);
        reopened.update(STAGE, stage.id().toString(), previous -> new DailyStage(previous.id(), secondVersion.id(),
                previous.dayNumber(), previous.startOffsetM(), previous.endOffsetM(), StageStatus.CONFIRMED,
                previous.campsiteLocation(), previous.campsiteName()));
        reopened.update(ITEM, item.id().toString(), previous -> new EquipmentItem(previous.id(), previous.name(),
                previous.category(), 2400L, previous.capacityPeople(), null, previous.ownerEmail()));
        reopened.update(EQUIPMENT, equipment.id().toString(), previous -> new ExpeditionEquipment(previous.id(),
                previous.expeditionId(), previous.equipmentItemId(), previous.scope(), previous.availability(),
                previous.personalMemberEmail(), LEADER, READY, previous.readiness(), previous.readinessComment(), READY));
        reopened.update(TASK, task.id().toString(), previous -> new PreparationTask(previous.id(),
                previous.expeditionId(), previous.title(), ReadinessStatus.READY, null, LEADER));
        assertThrows(IllegalStateException.class, () -> reopened.deleteMember(trip, LEADER));
        assertThrows(IllegalStateException.class, () -> reopened.delete(USER, LEADER));
        assertThrows(IllegalStateException.class, () -> reopened.delete(ITEM, item.id().toString()));

        var persisted = open(factory);
        assertEquals("Готов", persisted.get(EXPEDITION, trip.toString()).getApprovalComment());
        assertEquals("Новая тропа", persisted.get(ROUTE, route.id().toString()).name());
        assertEquals(secondVersion.id(), persisted.get(ROUTE, route.id().toString()).currentVersionId());
        assertEquals(2400L, persisted.get(ITEM, item.id().toString()).weightGrams());
        assertEquals(StageStatus.CONFIRMED, persisted.get(STAGE, stage.id().toString()).status());
        assertEquals(LEADER, persisted.get(EQUIPMENT, equipment.id().toString()).carrierEmail());
        assertEquals(ReadinessStatus.READY, persisted.get(TASK, task.id().toString()).status());
        persisted.deleteMember(trip, MEMBER);
        persisted.delete(USER, MEMBER);
        assertThrows(NoSuchElementException.class, () -> persisted.member(trip, MEMBER));

        persisted.delete(VERSION, firstVersion.id().toString());
        persisted.delete(EXPEDITION, trip.toString());
        assertTrue(persisted.list(EXPEDITION).isEmpty());
        assertTrue(persisted.list(ROUTE).isEmpty());
        assertTrue(persisted.list(VERSION).isEmpty());
        assertTrue(persisted.list(STAGE).isEmpty());
        assertTrue(persisted.list(EQUIPMENT).isEmpty());
        assertTrue(persisted.list(TASK).isEmpty());
        assertEquals(1, persisted.list(ITEM).size());
        persisted.delete(ITEM, item.id().toString());
        persisted.delete(USER, LEADER);
        assertTrue(persisted.list(USER).isEmpty());
        assertTrue(open(factory).list(HISTORY).stream().anyMatch(change -> "DailyStage".equals(change.getClassName())
                && "delete".equals(change.getMethodName())));
    }

    @Test
    void migratesExistingSqliteWithoutChangingTheLegacyMemberOrder() throws IOException, SQLException {
        var factory = sqlite("legacy.db");
        String trip = UUID.randomUUID().toString();
        try (var connection = factory.openConnection(); var sql = connection.createStatement()) {
            sql.execute("""
                    CREATE TABLE expeditions (id TEXT PRIMARY KEY, title TEXT NOT NULL, status TEXT NOT NULL,
                    start_date TEXT NOT NULL, end_date TEXT NOT NULL, approval_status TEXT NOT NULL,
                    approved_at TEXT, approval_comment TEXT, max_daily_distance_m BIGINT, max_daily_ascent_m BIGINT,
                    max_load_per_member_grams BIGINT, invite_token_hash TEXT, invite_expires_at TEXT)
                    """);
            sql.execute("""
                    CREATE TABLE expedition_members (expedition_id TEXT NOT NULL, member_order INTEGER NOT NULL,
                    display_name TEXT, email TEXT, role TEXT NOT NULL, status TEXT NOT NULL,
                    status_changed_at TEXT NOT NULL, max_load_grams BIGINT, max_daily_distance_m BIGINT,
                    max_daily_ascent_m BIGINT, personal_load_mode TEXT, personal_weight_grams BIGINT,
                    PRIMARY KEY (expedition_id, member_order), FOREIGN KEY (expedition_id) REFERENCES expeditions(id))
                    """);
            sql.execute("INSERT INTO expeditions(id, title, status, start_date, end_date, approval_status) VALUES ('"
                    + trip + "', 'Старый поход', 'DRAFT', '2027-02-01', '2027-02-03', 'NOT_APPROVED')");
            sql.execute("INSERT INTO expedition_members (expedition_id,member_order,display_name,email,role,status,status_changed_at) "
                    + "VALUES ('" + trip + "',0,'Первый','" + LEADER + "','LEADER','ACTIVE','2027-01-31T09:00:00Z'),"
                    + "('" + trip + "',1,'Второй','" + MEMBER + "','MEMBER','ACTIVE','2027-01-31T09:00:00Z'),"
                    + "('" + trip + "',2,'Гость','','MEMBER','ACTIVE','2027-01-31T09:00:00Z')");
        }
        var service = open(() -> new JdbcPlanningStore(factory));
        assertEquals("Старый поход", service.get(EXPEDITION, trip).getTitle());
        assertEquals(List.of(LEADER, MEMBER, ""), service.members(UUID.fromString(trip)).stream()
                .map(member -> member.user().email()).toList());
        assertEquals(2, service.list(USER).size());

        UUID task = UUID.randomUUID();
        service.create(TASK, new PreparationTask(task, UUID.fromString(trip), "Сбор группы", null, null, MEMBER));
        service.update(EXPEDITION, trip, previous -> approved(previous, "Миграция завершена", LEADER));
        assertEquals(MEMBER, open(() -> new JdbcPlanningStore(factory)).get(TASK, task.toString()).responsibleEmail());
    }

    @Test
    void rollsBackAnActualSqlFailureAfterWritingEntityAndJournal() throws IOException {
        var store = new JdbcPlanningStore(sqlite("rollback.db"));
        var service = new PlanningService(store, "tester");
        service.create(USER, new User("Анна", LEADER));
        assertThrows(IOException.class, () -> store.write(session -> {
            session.update(USER, new User("Другое имя", LEADER));
            session.create(HISTORY, new HistoryContent(
                    "User", "tester", "update", Map.of("email", LEADER), HistoryStatus.SUCCESS));
            session.create(TASK, new PreparationTask(UUID.randomUUID(), UUID.randomUUID(),
                    "Неизвестный поход", null, null, null));
            return null;
        }));
        assertEquals("Анна", service.get(USER, LEADER).getDisplayName());
        assertEquals(1, service.list(HISTORY).size());
        assertTrue(service.list(TASK).isEmpty());
    }

    @ParameterizedTest
    @EnumSource(DatabasePlatform.class)
    void rollsBackDeferredForeignKeyFailureAtCommit(DatabasePlatform platform) throws IOException, SQLException {
        switch (platform) {
            case SQLITE -> verifyDeferredMemberConstraint(() -> new JdbcPlanningStore(sqlite("deferred.db")));
            case POSTGRESQL -> withPostgres(PlanningStorageTest::verifyDeferredMemberConstraint);
        }
    }

    private static void verifyDeferredMemberConstraint(StoreFactory factory) throws IOException {
        var store = factory.open();
        var service = new PlanningService(store, "tester");
        service.create(USER, new User("Анна", LEADER));
        service.create(USER, new User("Иван", MEMBER));
        var trip = service.createDraft(LEADER, "Первый поход", START, START);
        service.createDraft(MEMBER, "Второй поход", START, START);
        int historyBefore = service.list(HISTORY).size();
        var reachedCommit = new AtomicBoolean();

        IOException error = assertThrows(IOException.class, () -> store.write(session -> {
            session.update(USER, new User("Другое имя", LEADER));
            session.create(TASK, new PreparationTask(UUID.randomUUID(), trip.getId(),
                    "Ответственный из другого похода", null, null, MEMBER));
            session.create(HISTORY, new HistoryContent(
                    "PreparationTask", "tester", "create", Map.of("expedition_id", trip.getId().toString()),
                    HistoryStatus.SUCCESS));
            reachedCommit.set(true);
            return null;
        }));

        assertTrue(reachedCommit.get(), "Внешний ключ должен проверяться после выполнения тела транзакции");
        assertInstanceOf(SQLException.class, error.getCause());
        var reopened = open(factory);
        assertEquals("Анна", reopened.get(USER, LEADER).getDisplayName());
        assertTrue(reopened.list(TASK).isEmpty());
        assertEquals(historyBefore, reopened.list(HISTORY).size());
    }

    @Test
    void reportsCorruptRouteGeometryInDatabaseAsAnIoError() throws IOException, SQLException {
        var factory = sqlite("corrupt-route.db");
        var service = open(() -> new JdbcPlanningStore(factory));
        service.create(USER, new User("Анна", LEADER));
        var trip = service.createDraft(LEADER, "Поход", START, START);
        var route = service.create(ROUTE, new Route(UUID.randomUUID(), trip.getId(), "Тропа", null));
        var version = service.createVersion(route.id(),
                List.of(new Point(60.6, 56.8, null), new Point(60.62, 56.82, null)), null);
        try (var connection = factory.openConnection();
             var statement = connection.prepareStatement("UPDATE route_versions SET path = ? WHERE id = ?")) {
            statement.setString(1, "invalid geometry");
            statement.setString(2, version.id().toString());
            assertEquals(1, statement.executeUpdate());
        }

        var error = assertThrows(IOException.class, () -> service.get(VERSION, version.id().toString()));
        assertTrue(error.getMessage().contains("Некорректные данные route-version"));
        assertEquals(version.id(), service.get(ROUTE, route.id().toString()).currentVersionId());
    }

    @ParameterizedTest
    @EnumSource(PlanningFileStore.Format.class)
    void discardsPendingChangesInFileStoreAfterFailedTransaction(PlanningFileStore.Format format) throws IOException {
        Path file = temp.resolve("plan");
        var store = new PlanningFileStore(file, format);
        var service = new PlanningService(store, "tester");
        service.create(USER, new User("Анна", LEADER));
        byte[] before = Files.readAllBytes(file);

        assertThrows(IOException.class, () -> store.write(session -> {
            session.update(USER, new User("Другое имя", LEADER));
            session.create(HISTORY, new HistoryContent("User", "tester", "update", Map.of(), HistoryStatus.SUCCESS));
            throw new IOException("Сбой внутри транзакции");
        }));

        assertArrayEquals(before, Files.readAllBytes(file));
        var reopened = open(() -> new PlanningFileStore(file, format));
        assertEquals("Анна", reopened.get(USER, LEADER).getDisplayName());
        assertEquals(1, reopened.list(HISTORY).size());
    }

    @Test
    void keepsInvalidFileIntactAfterFailedWrite() throws IOException {
        Path file = temp.resolve("broken.csv");
        Files.writeString(file, "broken,header\n");
        var service = new PlanningService(new PlanningFileStore(file, PlanningFileStore.Format.CSV), null);
        assertThrows(IOException.class, () -> service.create(USER, new User("Анна", LEADER)));
        assertEquals("broken,header\n", Files.readString(file));
    }

    private JdbcConnectionFactory sqlite(String filename) {
        return new JdbcConnectionFactory(new DatabaseSettings(DatabasePlatform.SQLITE,
                "jdbc:sqlite:" + temp.resolve(filename), "", ""));
    }

    private static PlanningService open(StoreFactory factory) throws IOException {
        return new PlanningService(factory.open(), "tester");
    }

    private static Expedition approved(Expedition previous, String comment, String email) {
        var members = previous.getMembers().stream().map(member -> new ExpeditionState.Member(
                new ExpeditionState.Account(member.getUser().getDisplayName(), member.getUser().getEmail()),
                member.getRole(), member.getStatus(), member.getStatusChangedAt(), member.getMaxLoadGrams(),
                member.getMaxDailyDistanceM(), member.getMaxDailyAscentM(), member.getPersonalLoadMode(),
                member.getPersonalWeightGrams())).toList();
        return new Expedition(new ExpeditionState(previous.getId(), previous.getTitle(), previous.getStatus(),
                previous.getStartDate(), previous.getEndDate(), ApprovalStatus.APPROVED, READY, comment,
                null, null, null, null, null, members, email));
    }
}

