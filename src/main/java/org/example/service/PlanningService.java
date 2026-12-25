package org.example.service;

import org.example.model.DailyStage;
import org.example.model.Expedition;
import org.example.model.ExpeditionEquipment;
import org.example.model.ExpeditionRole;
import org.example.model.ExpeditionState;
import org.example.model.HistoryContent;
import org.example.model.HistoryStatus;
import org.example.model.MemberStatus;
import org.example.model.PersonalLoadMode;
import org.example.model.Point;
import org.example.model.PreparationTask;
import org.example.model.Route;
import org.example.model.RouteVersion;
import org.example.model.User;
import org.example.model.Validation;
import org.example.repository.EntityType;
import org.example.repository.PlanningJson;
import org.example.repository.PlanningStore;
import org.example.repository.PlanningStore.Session;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.example.repository.EntityType.*;
import static org.example.service.PlanningRules.require;
import static org.example.service.PlanningRules.snapshot;
import static org.example.service.PlanningRules.withMembers;

public final class PlanningService {
    public record MemberInput(ExpeditionRole role, MemberStatus status, Long maxLoadGrams,
                              Long maxDailyDistanceM, Long maxDailyAscentM, PersonalLoadMode personalLoadMode,
                              Long personalWeightGrams) {
        public MemberInput {
            Validation.required(role, "role");
            status = status == null ? MemberStatus.ACTIVE : status;
        }
    }

    private final PlanningStore store;
    private final String actor;
    private final Clock clock;

    public PlanningService(PlanningStore store, String actor) {
        this(store, actor, Clock.systemUTC());
    }

    PlanningService(PlanningStore store, String actor, Clock clock) {
        this.store = Objects.requireNonNull(store, "store");
        this.actor = actor;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public <T> T get(EntityType<T> type, String key) throws IOException {
        String checked = type.checkedKey(key);
        return store.read(session -> require(session, type, checked));
    }

    public <T> List<T> list(EntityType<T> type) throws IOException {
        return store.read(session -> session.list(type));
    }

    public <T> T create(EntityType<T> type, T value) throws IOException {
        requireCrud(type);
        T checked = Validation.required(value, type.name());
        return store.write(session -> {
            String key = type.key().apply(checked);
            if (session.find(type, type.checkedKey(key)).isPresent()) {
                throw new IllegalStateException("Запись уже существует: " + type.name() + " " + key);
            }
            PlanningRules.validate(session, checked, null);
            session.create(type, checked);
            audit(session, type.javaType().getSimpleName(), "create", checked);
            return checked;
        });
    }

    @FunctionalInterface
    public interface Edit<T> {
        T apply(T previous) throws IOException;
    }

    public <T> T update(EntityType<T> type, String key, Edit<T> edit) throws IOException {
        requireCrud(type);
        String checked = type.checkedKey(key);
        return store.write(session -> {
            T previous = require(session, type, checked);
            T value = Validation.required(edit.apply(previous), type.name());
            if (!checked.equals(type.key().apply(value))) {
                throw new IllegalArgumentException("Нельзя менять идентификатор записи");
            }
            PlanningRules.validate(session, value, previous);
            session.update(type, value);
            if (value instanceof User user) {
                PlanningRules.syncUserName(session, user);
            }
            audit(session, type.javaType().getSimpleName(), "update", value);
            return value;
        });
    }

    public <T> T delete(EntityType<T> type, String key) throws IOException {
        if (type.equals(HISTORY)) {
            throw new IllegalArgumentException("История доступна для чтения");
        }
        String checked = type.checkedKey(key);
        return store.write(session -> {
            T value = require(session, type, checked);
            if (value instanceof User user) {
                PlanningRules.requireUserUnassigned(session, user.getEmail());
            } else if (type.equals(ITEM) && session.list(EQUIPMENT).stream()
                    .anyMatch(item -> item.equipmentItemId().toString().equals(checked))) {
                throw new IllegalStateException("Сначала удалите предмет из походов");
            } else if (value instanceof Expedition expedition) {
                deleteExpeditionChildren(session, expedition);
            } else if (value instanceof Route route) {
                deleteRouteChildren(session, route);
            } else if (value instanceof RouteVersion version) {
                removeVersionReference(session, version);
            }
            remove(session, type, checked, value);
            return value;
        });
    }

    public Expedition createDraft(String authorEmail, String title, LocalDate start, LocalDate end)
            throws IOException {
        String email = Validation.email(authorEmail);
        return store.write(session -> {
            User author = require(session, USER, email);
            var expedition = new Expedition(title, start, end);
            expedition.addMember(author, ExpeditionRole.LEADER);
            var member = snapshot(expedition).members().getFirst();
            session.create(EXPEDITION, expedition);
            audit(session, "Expedition", "createDraft", expedition);
            auditMember(session, expedition.getId(), "create", member);
            return expedition;
        });
    }

    public List<ExpeditionState.Member> members(UUID expedition) throws IOException {
        return snapshot(get(EXPEDITION, expedition.toString())).members();
    }

    public ExpeditionState.Member member(UUID expedition, String email) throws IOException {
        return PlanningRules.requireMember(get(EXPEDITION, expedition.toString()), Validation.email(email));
    }

    public ExpeditionState.Member createMember(UUID expeditionId, String email, MemberInput input)
            throws IOException {
        Validation.required(input, "member");
        return saveMember(expeditionId, email, true, previous -> input);
    }

    public ExpeditionState.Member updateMember(UUID expeditionId, String email, Edit<MemberInput> edit)
            throws IOException {
        return saveMember(expeditionId, email, false, edit);
    }

    private ExpeditionState.Member saveMember(UUID expeditionId, String email, boolean create, Edit<MemberInput> edit)
            throws IOException {
        Validation.email(email);
        return store.write(session -> {
            var expedition = require(session, EXPEDITION, expeditionId.toString());
            var user = require(session, USER, email);
            var members = new ArrayList<>(snapshot(expedition).members());
            int index = memberIndex(members, email);
            if (create && index >= 0) {
                throw new IllegalStateException("Участник уже существует: " + email);
            }
            if (!create && index < 0) {
                throw new java.util.NoSuchElementException("Участник не найден: " + email);
            }

            var previous = index < 0 ? null : members.get(index);
            var input = Validation.required(edit.apply(previous == null ? null : memberInput(previous)), "member");
            var changedAt = previous == null || previous.status() != input.status
                    ? clock.instant() : previous.statusChangedAt();
            var member = new ExpeditionState.Member(new ExpeditionState.Account(user.getDisplayName(), email),
                    input.role, input.status, changedAt, input.maxLoadGrams, input.maxDailyDistanceM,
                    input.maxDailyAscentM, input.personalLoadMode, input.personalWeightGrams);
            PlanningRules.validateMemberFields(member);
            if (create) {
                members.add(member);
            } else {
                members.set(index, member);
            }
            session.update(EXPEDITION, withMembers(expedition, members));
            auditMember(session, expeditionId, create ? "create" : "update", member);
            return member;
        });
    }

    public ExpeditionState.Member deleteMember(UUID expeditionId, String email) throws IOException {
        Validation.email(email);
        return store.write(session -> {
            var expedition = require(session, EXPEDITION, expeditionId.toString());
            var member = PlanningRules.requireMember(expedition, email);
            PlanningRules.requireMemberUnassigned(session, expeditionId, email);
            var members = snapshot(expedition).members().stream()
                    .filter(item -> !email.equals(item.user().email())).toList();
            session.update(EXPEDITION, withMembers(expedition, members));
            auditMember(session, expeditionId, "delete", member);
            return member;
        });
    }

    private static int memberIndex(List<ExpeditionState.Member> members, String email) {
        for (int i = 0; i < members.size(); i++) {
            if (email.equals(members.get(i).user().email())) {
                return i;
            }
        }
        return -1;
    }

    private static MemberInput memberInput(ExpeditionState.Member member) {
        return new MemberInput(member.role(), member.status(), member.maxLoadGrams(), member.maxDailyDistanceM(),
                member.maxDailyAscentM(), member.personalLoadMode(), member.personalWeightGrams());
    }

    public RouteVersion createVersion(UUID routeId, List<Point> path, List<Point> controlPoints)
            throws IOException {
        return store.write(session -> appendVersion(session, require(session, ROUTE, routeId.toString()),
                path, controlPoints));
    }

    public RouteVersion reviseVersion(UUID versionId, List<Point> path, List<Point> controlPoints)
            throws IOException {
        return store.write(session -> {
            var old = require(session, VERSION, versionId.toString());
            var route = require(session, ROUTE, old.routeId().toString());
            return appendVersion(session, route, path == null ? old.path() : path,
                    controlPoints == null ? old.controlPoints() : controlPoints);
        });
    }

    private RouteVersion appendVersion(Session session, Route route, List<Point> path, List<Point> controls)
            throws IOException {
        int latest = session.list(VERSION).stream().filter(version -> version.routeId().equals(route.id()))
                .mapToInt(RouteVersion::versionNumber).max().orElse(0);
        for (HistoryContent change : session.list(HISTORY)) {
            if ("RouteVersion".equals(change.getClassName())
                    && route.id().toString().equals(change.getObject().get("routeId"))
                    && change.getObject().get("versionNumber") instanceof Number number) {
                latest = Math.max(latest, number.intValue());
            }
        }
        var version = new RouteVersion(UUID.randomUUID(), route.id(), Math.incrementExact(latest), clock.instant(),
                path, controls, null, null);
        session.create(VERSION, version);
        audit(session, "RouteVersion", "create", version);
        setCurrent(session, route, version.id());
        return version;
    }

    private void setCurrent(Session session, Route route, UUID versionId) throws IOException {
        var updated = new Route(route.id(), route.expeditionId(), route.name(), versionId);
        session.update(ROUTE, updated);
        audit(session, "Route", "update", updated);
    }

    private void removeVersionReference(Session session, RouteVersion version) throws IOException {
        if (session.list(STAGE).stream().anyMatch(stage -> stage.routeVersionId().equals(version.id()))) {
            throw new IllegalStateException("Сначала перенесите или удалите переходы этой версии");
        }
        var route = require(session, ROUTE, version.routeId().toString());
        if (version.id().equals(route.currentVersionId())) {
            UUID fallback = session.list(VERSION).stream()
                    .filter(other -> other.routeId().equals(route.id()) && !other.id().equals(version.id()))
                    .max(Comparator.comparing(RouteVersion::versionNumber)).map(RouteVersion::id).orElse(null);
            setCurrent(session, route, fallback);
        }
    }

    private void deleteRouteChildren(Session session, Route route) throws IOException {
        session.update(ROUTE, new Route(route.id(), route.expeditionId(), route.name(), null));
        var stages = session.list(STAGE);
        for (RouteVersion version : session.list(VERSION)) {
            if (version.routeId().equals(route.id())) {
                for (DailyStage stage : stages) {
                    if (stage.routeVersionId().equals(version.id())) {
                        remove(session, STAGE, stage.id().toString(), stage);
                    }
                }
                remove(session, VERSION, version.id().toString(), version);
            }
        }
    }

    private void deleteExpeditionChildren(Session session, Expedition expedition) throws IOException {
        UUID id = expedition.getId();
        for (Route route : session.list(ROUTE)) {
            if (route.expeditionId().equals(id)) {
                deleteRouteChildren(session, route);
                remove(session, ROUTE, route.id().toString(), route);
            }
        }
        for (ExpeditionEquipment item : session.list(EQUIPMENT)) {
            if (item.expeditionId().equals(id)) {
                remove(session, EQUIPMENT, item.id().toString(), item);
            }
        }
        for (PreparationTask task : session.list(TASK)) {
            if (task.expeditionId().equals(id)) {
                remove(session, TASK, task.id().toString(), task);
            }
        }
        for (var member : snapshot(expedition).members()) {
            auditMember(session, id, "delete", member);
        }
    }

    private <T> void remove(Session session, EntityType<T> type, String key, T value) throws IOException {
        session.delete(type, key);
        audit(session, type.javaType().getSimpleName(), "delete", value);
    }

    private void auditMember(Session session, UUID expeditionId, String operation, ExpeditionState.Member member)
            throws IOException {
        Map<String, Object> data = PlanningJson.snapshot(member);
        data.put("expeditionId", expeditionId.toString());
        saveHistory(session, "ExpeditionMember", operation, data);
    }

    private void audit(Session session, String type, String operation, Object value) throws IOException {
        saveHistory(session, type, operation, PlanningJson.snapshot(value));
    }

    private void saveHistory(Session session, String type, String operation, Map<String, Object> data)
            throws IOException {
        session.create(HISTORY,
                new HistoryContent(UUID.randomUUID(), type, clock.instant(), actor, operation, data, HistoryStatus.SUCCESS));
    }

    private static void requireCrud(EntityType<?> type) {
        if (type.equals(VERSION) || type.equals(HISTORY)) {
            throw new IllegalArgumentException("Для этой сущности предусмотрена отдельная операция");
        }
    }
}

