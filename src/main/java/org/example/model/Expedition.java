package org.example.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class Expedition {
    private String title;
    private ExpeditionStatus status;
    private LocalDate startDate;
    private LocalDate endDate;
    private ApprovalStatus approvalStatus;
    private Instant approvedAt;
    private String approvalComment;
    private Long maxDailyDistanceM;
    private Long maxDailyAscentM;
    private Long maxLoadPerMemberGrams;
    private String inviteTokenHash;
    private Instant inviteExpiresAt;

    public Expedition(String title, LocalDate startDate, LocalDate endDate) {
        this(title, startDate, endDate, null, null, null);
    }

    public Expedition(
            String title,
            LocalDate startDate,
            LocalDate endDate,
            Long maxDailyDistanceM,
            Long maxDailyAscentM,
            Long maxLoadPerMemberGrams
    ) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Название похода обязательно");
        }
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("Укажи даты начала и окончания похода");
        }
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("Дата окончания раньше даты начала");
        }

        this.title = title;
        this.status = ExpeditionStatus.DRAFT;
        this.startDate = startDate;
        this.endDate = endDate;
        this.approvalStatus = ApprovalStatus.NOT_APPROVED;
        this.maxDailyDistanceM = maxDailyDistanceM;
        this.maxDailyAscentM = maxDailyAscentM;
        this.maxLoadPerMemberGrams = maxLoadPerMemberGrams;
    }
    private final List<ExpeditionMember> members = new ArrayList<>();
    public void addMember(User user, ExpeditionRole role) {
        members.add(new ExpeditionMember(user, this, role));
    }

    public List<ExpeditionMember> getMembers() {
        return List.copyOf(members);
    }

    public String getTitle() {
        return title;
    }

    public ExpeditionStatus getStatus() {
        return status;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public ApprovalStatus getApprovalStatus() {
        return approvalStatus;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public String getApprovalComment() {
        return approvalComment;
    }

    public Long getMaxDailyDistanceM() {
        return maxDailyDistanceM;
    }

    public Long getMaxDailyAscentM() {
        return maxDailyAscentM;
    }

    public Long getMaxLoadPerMemberGrams() {
        return maxLoadPerMemberGrams;
    }

    public String getInviteTokenHash() {
        return inviteTokenHash;
    }

    public Instant getInviteExpiresAt() {
        return inviteExpiresAt;
    }
}