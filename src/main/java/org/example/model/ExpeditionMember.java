package org.example.model;

import java.time.Instant;
import java.util.Objects;
/**
    *Пользователь внутри одного похода
 */
public class ExpeditionMember {
    private final User user;
    private final Expedition expedition;
    private ExpeditionRole role;
    private MemberStatus status;
    private Instant statusChangedAt;
    private Long maxLoadGrams;
    private Long maxDailyDistanceM;
    private Long maxDailyAscentM;
    private PersonalLoadMode personalLoadMode;
    private Long personalWeightGrams;

    // создаём нового участника с начальным статусом и текущим временем
    public ExpeditionMember(User user, Expedition expedition, ExpeditionRole role) {
        this(user, expedition, role, MemberStatus.ACTIVE, Instant.now());
    }

    // Восстанавливаем участника и связываем его с восстановленным походом.
    ExpeditionMember(ExpeditionState.Member state, Expedition expedition) {
        this(new User(state.user().displayName(), state.user().email()), expedition,
                state.role(), state.status(), state.statusChangedAt());
        this.maxLoadGrams = state.maxLoadGrams();
        this.maxDailyDistanceM = state.maxDailyDistanceM();
        this.maxDailyAscentM = state.maxDailyAscentM();
        this.personalLoadMode = state.personalLoadMode();
        this.personalWeightGrams = state.personalWeightGrams();
    }

    // Проверяем обязательные поля в обоих сценариях.
    private ExpeditionMember(
            User user, Expedition expedition, ExpeditionRole role,
            MemberStatus status, Instant statusChangedAt
    ) {
        this.user = Objects.requireNonNull(user, "user");
        this.expedition = Objects.requireNonNull(expedition, "expedition");
        this.role = Objects.requireNonNull(role, "role");
        this.status = Objects.requireNonNull(status, "status");
        this.statusChangedAt = Objects.requireNonNull(statusChangedAt, "statusChangedAt");
    }


    public User getUser() {
        return user;
    }

    public Expedition getExpedition() {
        return expedition;
    }

    public ExpeditionRole getRole() {
        return role;
    }

    public MemberStatus getStatus() {
        return status;
    }

    public Instant getStatusChangedAt() {
        return statusChangedAt;
    }

    public Long getMaxLoadGrams() {
        return maxLoadGrams;
    }

    public Long getMaxDailyDistanceM() {
        return maxDailyDistanceM;
    }

    public Long getMaxDailyAscentM() {
        return maxDailyAscentM;
    }

    public PersonalLoadMode getPersonalLoadMode() {
        return personalLoadMode;
    }

    public Long getPersonalWeightGrams() {
        return personalWeightGrams;
    }
}