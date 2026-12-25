package org.example.service;

import org.example.model.DailyStage;
import org.example.model.EquipmentItem;
import org.example.model.Expedition;
import org.example.model.ExpeditionEquipment;
import org.example.model.ExpeditionState;
import org.example.model.PreparationTask;
import org.example.model.Route;
import org.example.model.RouteVersion;
import org.example.model.User;
import org.example.model.Validation;
import org.example.repository.EntityType;
import org.example.repository.PlanningStore.Session;

import java.io.IOException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.example.repository.EntityType.*;

final class PlanningRules {
    private PlanningRules() {
    }

    static <T> T require(Session session, EntityType<T> type, String key) throws IOException {
        return session.find(type, key)
                .orElseThrow(() -> new java.util.NoSuchElementException("Запись не найдена: " + type.name() + " " + key));
    }

    static ExpeditionState snapshot(Expedition expedition) {
        return new ExpeditionState(expedition.getId(), expedition.getTitle(), expedition.getStatus(),
                expedition.getStartDate(), expedition.getEndDate(), expedition.getApprovalStatus(),
                expedition.getApprovedAt(), expedition.getApprovalComment(), expedition.getMaxDailyDistanceM(),
                expedition.getMaxDailyAscentM(), expedition.getMaxLoadPerMemberGrams(), expedition.getInviteTokenHash(),
                expedition.getInviteExpiresAt(),
                expedition.getMembers().stream().map(member -> new ExpeditionState.Member(
                        new ExpeditionState.Account(member.getUser().getDisplayName(), member.getUser().getEmail()),
                        member.getRole(), member.getStatus(), member.getStatusChangedAt(), member.getMaxLoadGrams(),
                        member.getMaxDailyDistanceM(), member.getMaxDailyAscentM(), member.getPersonalLoadMode(),
                        member.getPersonalWeightGrams())).toList(), expedition.getApprovedByEmail());
    }

    static Expedition withMembers(Expedition expedition, List<ExpeditionState.Member> members) {
        var state = snapshot(expedition);
        return new Expedition(new ExpeditionState(state.id(), state.title(), state.status(), state.startDate(),
                state.endDate(), state.approvalStatus(), state.approvedAt(), state.approvalComment(),
                state.maxDailyDistanceM(), state.maxDailyAscentM(), state.maxLoadPerMemberGrams(),
                state.inviteTokenHash(), state.inviteExpiresAt(), List.copyOf(members), state.approvedByEmail()));
    }

    static void validate(Session session, Object value, Object previous) throws IOException {
        switch (value) {
            case User user -> {
                Validation.email(user.getEmail());
                Validation.text(user.getDisplayName(), "displayName");
            }
            case Expedition expedition -> validateExpedition(session, expedition, (Expedition) previous);
            case Route route -> validateRoute(session, route, (Route) previous);
            case DailyStage stage -> validateStage(session, stage);
            case EquipmentItem item -> validateUser(session, item.ownerEmail());
            case ExpeditionEquipment equipment -> validateEquipment(session, equipment);
            case PreparationTask task -> {
                var expedition = require(session, EXPEDITION, task.expeditionId().toString());
                validateMember(expedition, task.responsibleEmail());
            }
            default -> throw new IllegalArgumentException("Для этой сущности предусмотрена отдельная операция");
        }
    }

    private static void validateExpedition(Session session, Expedition expedition, Expedition previous)
            throws IOException {
        Validation.nonNegative(expedition.getMaxDailyDistanceM(), "maxDailyDistanceM");
        Validation.nonNegative(expedition.getMaxDailyAscentM(), "maxDailyAscentM");
        Validation.nonNegative(expedition.getMaxLoadPerMemberGrams(), "maxLoadPerMemberGrams");
        validateUser(session, expedition.getApprovedByEmail());

        var members = snapshot(expedition).members();
        var oldMembers = previous == null ? List.<ExpeditionState.Member>of() : snapshot(previous).members();
        var unchanged = new HashSet<>(oldMembers);
        var emails = new HashMap<String, Integer>();
        for (var member : members) {
            emails.merge(member.user().email(), 1, Integer::sum);
        }
        for (var member : members) {
            if (unchanged.contains(member)) {
                continue;
            }
            validateMemberFields(member);
            String email = member.user().email();
            require(session, USER, email);
            if (emails.get(email) > 1) {
                throw new IllegalArgumentException("Повторяющийся участник: " + email);
            }
        }
        if (previous != null) {
            for (var member : oldMembers) {
                if (!emails.containsKey(member.user().email())) {
                    requireMemberUnassigned(session, expedition.getId(), member.user().email());
                }
            }
            long days = ChronoUnit.DAYS.between(expedition.getStartDate(), expedition.getEndDate()) + 1;
            for (Route route : session.list(ROUTE)) {
                if (route.expeditionId().equals(expedition.getId())) {
                    for (RouteVersion version : session.list(VERSION)) {
                        if (version.routeId().equals(route.id()) && session.list(STAGE).stream()
                                .anyMatch(stage -> stage.routeVersionId().equals(version.id()) && stage.dayNumber() > days)) {
                            throw new IllegalStateException("Даты похода исключают сохранённый дневной переход");
                        }
                    }
                }
            }
        }
    }

    private static void validateRoute(Session session, Route route, Route previous) throws IOException {
        require(session, EXPEDITION, route.expeditionId().toString());
        if (previous != null && !previous.expeditionId().equals(route.expeditionId())) {
            throw new IllegalArgumentException("Маршрут привязан к исходному походу");
        }
        if (session.list(ROUTE).stream().anyMatch(other -> !other.id().equals(route.id())
                && other.expeditionId().equals(route.expeditionId()))) {
            throw new IllegalStateException("У похода уже есть маршрут");
        }
        if (route.currentVersionId() != null) {
            var version = require(session, VERSION, route.currentVersionId().toString());
            if (!version.routeId().equals(route.id())) {
                throw new IllegalArgumentException("Текущая версия должна принадлежать этому маршруту");
            }
        } else if (session.list(VERSION).stream().anyMatch(version -> version.routeId().equals(route.id()))) {
            throw new IllegalArgumentException("Укажите текущую версию маршрута");
        }
    }

    private static void validateStage(Session session, DailyStage stage) throws IOException {
        var version = require(session, VERSION, stage.routeVersionId().toString());
        if (stage.endOffsetM().compareTo(version.distanceM()) > 0) {
            throw new IllegalArgumentException("Дневной переход выходит за пределы версии маршрута");
        }
        var route = require(session, ROUTE, version.routeId().toString());
        var expedition = require(session, EXPEDITION, route.expeditionId().toString());
        long days = ChronoUnit.DAYS.between(expedition.getStartDate(), expedition.getEndDate()) + 1;
        if (stage.dayNumber() > days) {
            throw new IllegalArgumentException("Номер дня выходит за даты похода");
        }
        if (session.list(STAGE).stream().anyMatch(other -> !other.id().equals(stage.id())
                && other.routeVersionId().equals(stage.routeVersionId()) && other.dayNumber().equals(stage.dayNumber()))) {
            throw new IllegalStateException("Для этого дня и версии уже есть переход");
        }
    }

    private static void validateEquipment(Session session, ExpeditionEquipment equipment) throws IOException {
        var expedition = require(session, EXPEDITION, equipment.expeditionId().toString());
        require(session, ITEM, equipment.equipmentItemId().toString());
        validateMember(expedition, equipment.personalMemberEmail());
        validateMember(expedition, equipment.carrierEmail());
        if (session.list(EQUIPMENT).stream().anyMatch(other -> !other.id().equals(equipment.id())
                && other.expeditionId().equals(equipment.expeditionId())
                && other.equipmentItemId().equals(equipment.equipmentItemId()))) {
            throw new IllegalStateException("Предмет уже добавлен в этот поход");
        }
    }

    static void validateMemberFields(ExpeditionState.Member member) {
        Validation.email(member.user().email());
        Validation.required(member.role(), "role");
        Validation.required(member.status(), "status");
        Validation.required(member.statusChangedAt(), "statusChangedAt");
        Validation.nonNegative(member.maxLoadGrams(), "maxLoadGrams");
        Validation.nonNegative(member.maxDailyDistanceM(), "maxDailyDistanceM");
        Validation.nonNegative(member.maxDailyAscentM(), "maxDailyAscentM");
        Validation.nonNegative(member.personalWeightGrams(), "personalWeightGrams");
    }

    static ExpeditionState.Member requireMember(Expedition expedition, String email) {
        return snapshot(expedition).members().stream()
                .filter(member -> email.equals(member.user().email()))
                .findFirst().orElseThrow(() -> new java.util.NoSuchElementException("Участник не найден: " + email));
    }

    private static void validateMember(Expedition expedition, String email) {
        if (email != null) {
            requireMember(expedition, email);
        }
    }

    private static void validateUser(Session session, String email) throws IOException {
        if (email != null) {
            require(session, USER, Validation.email(email));
        }
    }

    static void requireMemberUnassigned(Session session, UUID expedition, String email) throws IOException {
        if (email == null || email.isBlank()) {
            return;
        }
        boolean equipment = session.list(EQUIPMENT).stream()
                .anyMatch(item -> item.expeditionId().equals(expedition)
                        && (email.equals(item.carrierEmail()) || email.equals(item.personalMemberEmail())));
        boolean task = session.list(TASK).stream().anyMatch(item -> item.expeditionId().equals(expedition)
                && email.equals(item.responsibleEmail()));
        if (equipment || task) {
            throw new IllegalStateException("Сначала переназначьте снаряжение и задачи участника " + email);
        }
    }

    static void requireUserUnassigned(Session session, String email) throws IOException {
        boolean equipment = session.list(ITEM).stream().anyMatch(item -> email.equals(item.ownerEmail()));
        boolean expedition = session.list(EXPEDITION).stream().anyMatch(item -> email.equals(item.getApprovedByEmail())
                || item.getMembers().stream().anyMatch(member -> email.equals(member.getUser().getEmail())));
        if (equipment || expedition) {
            throw new IllegalStateException("Пользователь связан с походом или снаряжением: " + email);
        }
    }

    static void syncUserName(Session session, User user) throws IOException {
        for (Expedition expedition : session.list(EXPEDITION)) {
            var members = snapshot(expedition).members();
            var updated = new ArrayList<ExpeditionState.Member>(members.size());
            boolean changed = false;
            for (var member : members) {
                if (user.getEmail().equals(member.user().email())
                        && !Objects.equals(user.getDisplayName(), member.user().displayName())) {
                    changed = true;
                    member = new ExpeditionState.Member(new ExpeditionState.Account(user.getDisplayName(), user.getEmail()),
                            member.role(), member.status(), member.statusChangedAt(), member.maxLoadGrams(),
                            member.maxDailyDistanceM(), member.maxDailyAscentM(), member.personalLoadMode(),
                            member.personalWeightGrams());
                }
                updated.add(member);
            }
            if (changed) {
                session.update(EXPEDITION, withMembers(expedition, updated));
            }
        }
    }
}

