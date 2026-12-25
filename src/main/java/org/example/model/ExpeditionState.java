package org.example.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// данные похода из JSON из которых можно восстановить объект
public record ExpeditionState(
        UUID id,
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
        List<Member> members,
        String approvedByEmail
) {
    public ExpeditionState(UUID id, String title, ExpeditionStatus status, LocalDate startDate,
                           LocalDate endDate, ApprovalStatus approvalStatus, Instant approvedAt,
                           String approvalComment, Long maxDailyDistanceM, Long maxDailyAscentM,
                           Long maxLoadPerMemberGrams, String inviteTokenHash, Instant inviteExpiresAt,
                           List<Member> members) {
        this(id, title, status, startDate, endDate, approvalStatus, approvedAt,
                approvalComment, maxDailyDistanceM, maxDailyAscentM, maxLoadPerMemberGrams,
                inviteTokenHash, inviteExpiresAt, members, null);
    }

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
