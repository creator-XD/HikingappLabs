package org.example.service;

import org.example.history.ExpeditionSnapshot;
import org.example.model.DailyStage;
import org.example.model.EquipmentCategory;
import org.example.model.EquipmentItem;
import org.example.model.EquipmentScope;
import org.example.model.ExpeditionEquipment;
import org.example.model.ExpeditionRole;
import org.example.model.MemberStatus;
import org.example.model.Point;
import org.example.model.PreparationTask;
import org.example.model.ReadinessStatus;
import org.example.model.Route;
import org.example.model.User;
import org.example.repository.InMemoryPlanningStore;
import org.example.repository.PlanningStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

import static org.example.repository.EntityType.*;
import static org.junit.jupiter.api.Assertions.*;

class PlanningServiceTest {
    private static final String LEADER = "leader@example.test";
    private static final String PARTICIPANT = "participant@example.test";
    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");
    private static final LocalDate START = LocalDate.of(2027, 6, 12);
    private static final List<Point> PATH = List.of(
            new Point(60.6, 56.8, 200d), new Point(60.63, 56.82, 223d), new Point(60.65, 56.83, 218d));

    private InMemoryPlanningStore store;
    private PlanningService service;
    private UUID trip;

    @BeforeEach
    void prepare() throws IOException {
        store = new InMemoryPlanningStore();
        service = new PlanningService(store, "tester", Clock.fixed(NOW, ZoneOffset.UTC));
        service.create(USER, new User("Анна", LEADER));
        service.create(USER, new User("Иван", PARTICIPANT));
        trip = service.createDraft(LEADER, "Поход", START, START.plusDays(2)).getId();
    }

    @Test
    void draftRequiresExistingAuthorAndValidDates() throws IOException {
        assertEquals(ExpeditionRole.LEADER, service.members(trip).getFirst().role());
        assertThrows(IllegalArgumentException.class, () -> service.createDraft("", "Поход", START, START));
        assertThrows(NoSuchElementException.class,
                () -> service.createDraft("unknown@example.test", "Поход", START, START));
        assertThrows(IllegalArgumentException.class,
                () -> service.createDraft(LEADER, "Поход", START, START.minusDays(1)));
        assertEquals(1, service.list(EXPEDITION).size());
        assertEquals(4, service.list(HISTORY).size());
    }

    @Test
    void versionIsImmutableAndStagesStayOnTheOriginalPath() throws IOException {
        Route route = service.create(ROUTE, new Route(UUID.randomUUID(), trip, "Тропа", null));
        assertThrows(IllegalStateException.class,
                () -> service.create(ROUTE, new Route(UUID.randomUUID(), trip, "Дубликат", null)));

        var controls = new ArrayList<>(List.of(PATH.get(2), PATH.get(0)));
        var first = service.createVersion(route.id(), PATH, controls);
        controls.clear();
        assertEquals(List.of(PATH.get(2), PATH.get(0)), first.controlPoints());
        assertThrows(UnsupportedOperationException.class, () -> first.path().clear());
        assertTrue(first.distanceM().compareTo(BigDecimal.valueOf(3000)) > 0);
        assertEquals(0, first.ascentM().compareTo(BigDecimal.valueOf(23)));

        var stage = service.create(STAGE, stage(first.id(), 1, 1000));
        var second = service.reviseVersion(first.id(), List.of(PATH.get(0), PATH.get(1)), null);
        assertEquals(2, second.versionNumber());
        assertEquals(NOW, second.createdAt());
        assertEquals(second.id(), service.get(ROUTE, route.id().toString()).currentVersionId());
        assertEquals(first.id(), service.get(STAGE, stage.id().toString()).routeVersionId());
        assertEquals(PATH, service.get(VERSION, first.id().toString()).path());
        assertThrows(IllegalStateException.class, () -> service.delete(VERSION, first.id().toString()));

        service.delete(VERSION, second.id().toString());
        assertEquals(first.id(), service.get(ROUTE, route.id().toString()).currentVersionId());
        assertEquals(3, service.createVersion(route.id(), PATH, null).versionNumber());
    }

    @Test
    void rejectsCoordinatesOffsetsDuplicateDaysAndForeignCurrentVersion() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> new Point(200, 56.8, null));
        assertThrows(IllegalArgumentException.class, () -> new Point(60, Double.NaN, null));
        assertThrows(IllegalArgumentException.class, () -> new Point(60, 56.8, Double.POSITIVE_INFINITY));
        var route = service.create(ROUTE, new Route(UUID.randomUUID(), trip, "Маршрут", null));
        assertThrows(IllegalArgumentException.class, () -> service.createVersion(route.id(), List.of(PATH.getFirst()), null));
        var first = service.createVersion(route.id(), PATH, null);
        assertThrows(IllegalArgumentException.class, () -> stage(first.id(), 1, 0));
        assertThrows(IllegalArgumentException.class, () -> service.create(STAGE, stage(first.id(), 1, 100_000)));
        assertThrows(IllegalArgumentException.class, () -> service.create(STAGE, stage(first.id(), 4, 1000)));
        service.create(STAGE, stage(first.id(), 1, 1000));
        assertThrows(IllegalStateException.class, () -> service.create(STAGE, stage(first.id(), 1, 1100)));

        var otherTrip = service.createDraft(PARTICIPANT, "Другой поход", START, START).getId();
        var otherRoute = service.create(ROUTE, new Route(UUID.randomUUID(), otherTrip, "Вторая тропа", null));
        assertThrows(IllegalArgumentException.class, () -> service.update(ROUTE, otherRoute.id().toString(),
                old -> new Route(old.id(), old.expeditionId(), old.name(), first.id())));
    }

    @Test
    void preservesExistingRecordsWhenKeysAreDuplicatedOrAnIdentityChanges() throws IOException {
        int historyBefore = service.list(HISTORY).size();

        assertThrows(IllegalStateException.class, () -> service.create(USER, new User("Дубликат", LEADER)));
        assertThrows(IllegalArgumentException.class,
                () -> service.update(USER, LEADER, previous -> new User(previous.getDisplayName(), PARTICIPANT)));
        assertThrows(IllegalStateException.class,
                () -> service.createMember(trip, LEADER, member(ExpeditionRole.MEMBER, null, null)));
        assertThrows(NoSuchElementException.class,
                () -> service.updateMember(trip, PARTICIPANT, previous -> member(ExpeditionRole.MEMBER, null, null)));

        assertEquals("Анна", service.get(USER, LEADER).getDisplayName());
        assertEquals("Иван", service.get(USER, PARTICIPANT).getDisplayName());
        assertEquals(ExpeditionRole.LEADER, service.members(trip).getFirst().role());
        assertEquals(1, service.members(trip).size());
        assertEquals(historyBefore, service.list(HISTORY).size());
    }

    @Test
    void enforcesOneAssignmentPerItemAndTrip() throws IOException {
        var item = service.create(ITEM, new EquipmentItem(UUID.randomUUID(), "Палатка",
                new EquipmentCategory("Палатки"), 2200L, 3, null, null));
        var first = service.create(EQUIPMENT, new ExpeditionEquipment(UUID.randomUUID(), trip, item.id(),
                EquipmentScope.GROUP, null, null, LEADER, null, null, null, null));
        var secondTrip = service.createDraft(PARTICIPANT, "Другой поход", START, START);
        var second = service.create(EQUIPMENT, new ExpeditionEquipment(UUID.randomUUID(), secondTrip.getId(), item.id(),
                EquipmentScope.GROUP, null, null, PARTICIPANT, null, null, null, null));
        int historyBefore = service.list(HISTORY).size();

        assertThrows(IllegalStateException.class, () -> service.create(EQUIPMENT,
                new ExpeditionEquipment(UUID.randomUUID(), trip, item.id(), EquipmentScope.GROUP,
                        null, null, LEADER, null, null, null, null)));

        assertEquals(2, service.list(EQUIPMENT).size());
        assertEquals(first, service.get(EQUIPMENT, first.id().toString()));
        assertEquals(second, service.get(EQUIPMENT, second.id().toString()));
        assertEquals(historyBefore, service.list(HISTORY).size());
    }

    @Test
    void routeCannotMoveToAnotherTripOrClearItsCurrentVersion() throws IOException {
        var route = service.create(ROUTE, new Route(UUID.randomUUID(), trip, "Тропа", null));
        var version = service.createVersion(route.id(), PATH, null);
        var otherTrip = service.createDraft(PARTICIPANT, "Другой поход", START, START);
        int historyBefore = service.list(HISTORY).size();
        String id = route.id().toString();

        assertThrows(IllegalArgumentException.class, () -> service.update(ROUTE, id,
                previous -> new Route(previous.id(), otherTrip.getId(), previous.name(), previous.currentVersionId())));
        assertThrows(IllegalArgumentException.class, () -> service.update(ROUTE, id,
                previous -> new Route(previous.id(), previous.expeditionId(), previous.name(), null)));

        var stored = service.get(ROUTE, id);
        assertEquals(trip, stored.expeditionId());
        assertEquals(version.id(), stored.currentVersionId());
        assertEquals(historyBefore, service.list(HISTORY).size());
    }

    @Test
    void deletingARouteRemovesOnlyItsOwnVersionsAndStages() throws IOException {
        var route = service.create(ROUTE, new Route(UUID.randomUUID(), trip, "Удаляемый маршрут", null));
        var version = service.createVersion(route.id(), PATH, null);
        var removedStage = service.create(STAGE, stage(version.id(), 1, 1000));
        UUID otherTrip = service.createDraft(PARTICIPANT, "Другой поход", START, START).getId();
        var otherRoute = service.create(ROUTE, new Route(UUID.randomUUID(), otherTrip, "Вторая тропа", null));
        var otherVersion = service.createVersion(otherRoute.id(), PATH, null);
        var otherStage = service.create(STAGE, stage(otherVersion.id(), 1, 1000));

        service.delete(ROUTE, route.id().toString());

        assertEquals(2, service.list(EXPEDITION).size());
        assertEquals(List.of(otherVersion), service.list(VERSION));
        assertEquals(List.of(otherStage), service.list(STAGE));
        assertEquals(List.of(otherRoute.id()), service.list(ROUTE).stream().map(Route::id).toList());
        assertTrue(service.list(HISTORY).stream().anyMatch(change -> "delete".equals(change.getMethodName())
                && removedStage.id().toString().equals(change.getObject().get("id"))));
    }

    @Test
    void shorteningTripCannotExcludeAnExistingStage() throws IOException {
        var route = service.create(ROUTE, new Route(UUID.randomUUID(), trip, "Тропа", null));
        var version = service.createVersion(route.id(), PATH, null);
        var lastStage = service.create(STAGE, stage(version.id(), 3, 1000));
        int historyBefore = service.list(HISTORY).size();

        assertThrows(IllegalStateException.class, () -> service.update(EXPEDITION, trip.toString(), current -> {
            var state = ExpeditionSnapshot.toMap(current);
            state.put("endDate", START.plusDays(1).toString());
            return ExpeditionSnapshot.fromMap(state);
        }));

        assertEquals(START.plusDays(2), service.get(EXPEDITION, trip.toString()).getEndDate());
        assertEquals(lastStage, service.get(STAGE, lastStage.id().toString()));
        assertEquals(historyBefore, service.list(HISTORY).size());
    }

    @Test
    void rejectsEquipmentWithIncompatibleScopeOrDates() {
        UUID id = UUID.randomUUID();
        UUID item = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () -> new ExpeditionEquipment(id, trip, item,
                EquipmentScope.GROUP, null, PARTICIPANT, null, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new ExpeditionEquipment(id, trip, item,
                EquipmentScope.GROUP, null, null, null, NOW, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new ExpeditionEquipment(id, trip, item,
                EquipmentScope.GROUP, null, null, LEADER, NOW, ReadinessStatus.PENDING, null, NOW));
    }

    @Test
    void validatesCatalogMembershipAndLeavesHistoryConsistentAfterFailure() throws IOException {
        var item = service.create(ITEM, new EquipmentItem(UUID.randomUUID(), "Палатка",
                new EquipmentCategory("Палатки"), 2200L, 3, null, PARTICIPANT));
        var equipment = new ExpeditionEquipment(UUID.randomUUID(), trip, item.id(), EquipmentScope.GROUP,
                null, null, PARTICIPANT, NOW, null, null, null);
        int historyBefore = service.list(HISTORY).size();
        assertThrows(NoSuchElementException.class, () -> service.create(EQUIPMENT, equipment));
        assertThrows(NoSuchElementException.class, () -> service.create(TASK,
                new PreparationTask(UUID.randomUUID(), trip, "Проверить аптечку", null, null, PARTICIPANT)));
        assertEquals(historyBefore, service.list(HISTORY).size());
        assertTrue(service.list(EQUIPMENT).isEmpty());

        service.createMember(trip, PARTICIPANT, member(ExpeditionRole.MEMBER, null, 8000L));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateMember(trip, PARTICIPANT, previous -> member(previous.role(), null, -1L)));
        var updated = service.updateMember(trip, PARTICIPANT,
                previous -> member(previous.role(), MemberStatus.INVITED, 8500L));
        assertEquals(MemberStatus.INVITED, updated.status());
        assertEquals(NOW, updated.statusChangedAt());
        service.create(EQUIPMENT, equipment);
        assertThrows(IllegalStateException.class, () -> service.deleteMember(trip, PARTICIPANT));
        assertThrows(IllegalStateException.class, () -> service.delete(ITEM, item.id().toString()));
        assertThrows(IllegalStateException.class, () -> service.delete(USER, PARTICIPANT));

        service.delete(EQUIPMENT, equipment.id().toString());
        service.deleteMember(trip, PARTICIPANT);
        assertThrows(NoSuchElementException.class, () -> service.member(trip, PARTICIPANT));
        assertEquals(1, service.members(trip).size());
        assertTrue(service.list(HISTORY).stream().anyMatch(change -> change.getClassName().equals("ExpeditionMember")
                && change.getMethodName().equals("delete") && "tester".equals(change.getActor())));
    }

    @Test
    void storageFailureAfterBusinessChangesRollsBackBothDataAndHistory() throws IOException {
        PlanningStore failure = new PlanningStore() {
            @Override
            public <T> T read(Work<T> work) throws IOException {
                return store.read(work);
            }

            @Override
            public <T> T write(Work<T> work) throws IOException {
                return store.write(session -> {
                    work.run(session);
                    throw new IOException("Сбой фиксации");
                });
            }
        };
        var failingService = new PlanningService(failure, "tester");
        assertThrows(IOException.class, () -> failingService.create(TASK,
                new PreparationTask(UUID.randomUUID(), trip, "Тест", null, null, LEADER)));
        assertTrue(service.list(TASK).isEmpty());
        assertEquals(4, service.list(HISTORY).size());
    }

    private static DailyStage stage(UUID version, int day, int end) {
        return new DailyStage(UUID.randomUUID(), version, day, BigDecimal.ZERO, BigDecimal.valueOf(end),
                null, null, null);
    }

    private static PlanningService.MemberInput member(ExpeditionRole role, MemberStatus status, Long maxLoad) {
        return new PlanningService.MemberInput(role, status, maxLoad, null, null, null, null);
    }
}

