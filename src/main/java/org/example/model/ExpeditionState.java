package org.example.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

// данные похода из JSON из которых можно восстановить объект
public record ExpeditionState(
        String title,
        ExpeditionStatus status,
        LocalDate startDate,
        LocalDate endDate,
        ApprovalStatus approvalStatus,
        Instant approvedAt,
        String approvalComment,
        Long maxDailyDistanceM,
        Long maxDailyAscentM,
        Long maxLoadPerMemberGrams,
        String inviteTokenHash,
        Instant inviteExpiresAt,
        List<Member> members
) {
    // данные участника
    public record Member(
            Account user,
            ExpeditionRole role,
            MemberStatus status,
            Instant statusChangedAt,
            Long maxLoadGrams,
            Long maxDailyDistanceM,
            Long maxDailyAscentM,
            PersonalLoadMode personalLoadMode,
            Long personalWeightGrams
    ) {
    }

    // данные аккаунта из снимка участника
    public record Account(String displayName, String email) {
    }
}