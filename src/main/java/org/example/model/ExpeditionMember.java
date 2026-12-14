package org.example.model;

import java.time.Instant;
import java.util.Objects;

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

    public ExpeditionMember(User user, Expedition expedition, ExpeditionRole role) {
        this.user = Objects.requireNonNull(user, "user");
        this.expedition = Objects.requireNonNull(expedition, "expedition");
        this.role = Objects.requireNonNull(role, "role");
        this.status = MemberStatus.ACTIVE;
        this.statusChangedAt = Instant.now();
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