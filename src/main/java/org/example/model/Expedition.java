package org.example.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
/**
 * Данные похода
 */
public class Expedition {
    private final UUID id;
    private String title;
    private ExpeditionStatus status;
    private LocalDate startDate;
    private LocalDate endDate;
    private ApprovalStatus approvalStatus;
    private Instant approvedAt;
    private String approvalComment;
    private String approvedByEmail;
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
        // новый поход получает собственный идентификатор
        this(UUID.randomUUID(), title, startDate, endDate,
                maxDailyDistanceM, maxDailyAscentM, maxLoadPerMemberGrams);
    }

    //общий конструктор для создания и восстановления похода
    private Expedition(
            UUID id,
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

        this.id = Objects.requireNonNull(id, "id");
        this.title = title;
        this.status = ExpeditionStatus.DRAFT;
        this.startDate = startDate;
        this.endDate = endDate;
        this.approvalStatus = ApprovalStatus.NOT_APPROVED;
        this.maxDailyDistanceM = maxDailyDistanceM;
        this.maxDailyAscentM = maxDailyAscentM;
        this.maxLoadPerMemberGrams = maxLoadPerMemberGrams;
    }
    //восстанавливаем поход и привязываем участников к этому экземпляру
    public Expedition(ExpeditionState state) {
        this(Validation.required(state, "expedition").id() == null ? UUID.randomUUID() : state.id(),
                state.title(), state.startDate(), state.endDate(),
                state.maxDailyDistanceM(), state.maxDailyAscentM(),
                state.maxLoadPerMemberGrams());

        this.status = Validation.required(state.status(), "status");
        this.approvalStatus = Validation.required(state.approvalStatus(), "approvalStatus");
        this.approvedAt = state.approvedAt();
        this.approvalComment = state.approvalComment();
        this.approvedByEmail = state.approvedByEmail();
        this.inviteTokenHash = state.inviteTokenHash();
        this.inviteExpiresAt = state.inviteExpiresAt();

        for (ExpeditionState.Member member : Validation.required(state.members(), "members")) {
            members.add(new ExpeditionMember(member, this));
        }
    }
    // Удаляем участника похода по email
    public boolean removeMemberByEmail(String email) {
        Objects.requireNonNull(email, "email");
        return members.removeIf(member -> email.equals(member.getUser().getEmail()));
    }
    private final List<ExpeditionMember> members = new ArrayList<>();
    public void addMember(User user, ExpeditionRole role) {
        members.add(new ExpeditionMember(user, this, role));
    }

    public List<ExpeditionMember> getMembers() {
        return List.copyOf(members);
    }

    public UUID getId() {
        return id;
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

    public String getApprovedByEmail() {
        return approvedByEmail;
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
