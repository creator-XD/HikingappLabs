package org.example.repository;

import org.example.model.Expedition;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.example.model.ExpeditionMember;
import java.sql.PreparedStatement;
import java.sql.Types;
import org.example.model.ApprovalStatus;
import org.example.model.ExpeditionRole;
import org.example.model.ExpeditionState;
import org.example.model.ExpeditionStatus;
import org.example.model.MemberStatus;
import org.example.model.PersonalLoadMode;

import java.sql.ResultSet;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

public final class JdbcExpeditionRepository implements ExpeditionDatabaseRepository {
    //общий запрос для чтения походов вместе с участниками
    private static final String SELECT_EXPEDITIONS = """
        SELECT e.*, m.member_order, m.display_name, m.email, m.role,
               m.status AS member_status, m.status_changed_at,
               m.max_load_grams,
               m.max_daily_distance_m AS member_max_daily_distance_m,
               m.max_daily_ascent_m AS member_max_daily_ascent_m,
               m.personal_load_mode, m.personal_weight_grams
        FROM expeditions e
        LEFT JOIN expedition_members m ON e.id = m.expedition_id
        """;

    private static final String SCHEMA_RESOURCE = "/database-schema.sql";

    private final JdbcConnectionFactory connectionFactory;

    public JdbcExpeditionRepository(JdbcConnectionFactory connectionFactory) {
        this.connectionFactory = Objects.requireNonNull(connectionFactory, "connectionFactory");
    }

    //создаём таблицы походов и участников в одной транзакции
    @Override
    public void initDataSource() throws SQLException {
        String schema = readSchema();

        try (Connection connection = connectionFactory.openConnection()) {
            connection.setAutoCommit(false);

            try {
                try (Statement statement = connection.createStatement()) {
                    for (String sql : schema.split(";")) {
                        if (!sql.isBlank()) {
                            statement.execute(sql);
                        }
                    }
                }

                connection.commit();
            } catch (SQLException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }

    //читаем SQL схему из ресурсов приложения
    private String readSchema() throws SQLException {
        try (InputStream input = JdbcExpeditionRepository.class
                .getResourceAsStream(SCHEMA_RESOURCE)) {
            if (input == null) {
                throw new SQLException("SQL схема не найдена: " + SCHEMA_RESOURCE);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new SQLException("Ошибка чтения SQL схемы", ex);
        }
    }

    //сохраняем поход и его участников в одной транзакции
    @Override
    public void create(Expedition expedition) throws SQLException {
        Objects.requireNonNull(expedition, "expedition");

        try (Connection connection = connectionFactory.openConnection()) {
            connection.setAutoCommit(false);

            try {
                insertExpedition(connection, expedition);
                insertMembers(connection, expedition);

                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }
    //сохраняем основные поля похода
    private void insertExpedition(Connection connection, Expedition expedition)
            throws SQLException {
        String sql = """
            INSERT INTO expeditions (
                title, status, start_date, end_date, approval_status,
                approved_at, approval_comment,
                max_daily_distance_m, max_daily_ascent_m, max_load_per_member_grams,
                invite_token_hash, invite_expires_at, id
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindExpedition(statement, expedition);
            statement.executeUpdate();
        }
    }

    //заполняем параметры похода для SQL запроса
    private void bindExpedition(PreparedStatement statement, Expedition expedition)
            throws SQLException {
        statement.setString(1, expedition.getTitle());
        statement.setString(2, expedition.getStatus().name());
        statement.setString(3, expedition.getStartDate().toString());
        statement.setString(4, expedition.getEndDate().toString());
        statement.setString(5, expedition.getApprovalStatus().name());
        statement.setString(6, Objects.toString(expedition.getApprovedAt(), null));
        statement.setString(7, expedition.getApprovalComment());
        statement.setObject(8, expedition.getMaxDailyDistanceM(), Types.BIGINT);
        statement.setObject(9, expedition.getMaxDailyAscentM(), Types.BIGINT);
        statement.setObject(10, expedition.getMaxLoadPerMemberGrams(), Types.BIGINT);
        statement.setString(11, expedition.getInviteTokenHash());
        statement.setString(12, Objects.toString(expedition.getInviteExpiresAt(), null));
        statement.setString(13, expedition.getId().toString());
    }
    //сохраняем участников похода с учётом их порядка
    private void insertMembers(Connection connection, Expedition expedition)
            throws SQLException {
        String sql = """
            INSERT INTO expedition_members (
                expedition_id, member_order, display_name, email,
                role, status, status_changed_at,
                max_load_grams, max_daily_distance_m, max_daily_ascent_m,
                personal_load_mode, personal_weight_grams
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        List<ExpeditionMember> members = expedition.getMembers();

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < members.size(); i++) {
                ExpeditionMember member = members.get(i);

                statement.setString(1, expedition.getId().toString());
                statement.setInt(2, i);
                statement.setString(3, member.getUser().getDisplayName());
                statement.setString(4, member.getUser().getEmail());
                statement.setString(5, member.getRole().name());
                statement.setString(6, member.getStatus().name());
                statement.setString(7, member.getStatusChangedAt().toString());
                statement.setObject(8, member.getMaxLoadGrams(), Types.BIGINT);
                statement.setObject(9, member.getMaxDailyDistanceM(), Types.BIGINT);
                statement.setObject(10, member.getMaxDailyAscentM(), Types.BIGINT);
                statement.setString(11, member.getPersonalLoadMode() == null
                        ? null : member.getPersonalLoadMode().name());
                statement.setObject(12, member.getPersonalWeightGrams(), Types.BIGINT);

                statement.addBatch();
            }

            statement.executeBatch();
        }
    }
    //откатываем транзакцию и сохраняем возможную ошибку отката
    private void rollback(Connection connection, Throwable failure) {
        try {
            connection.rollback();
        } catch (SQLException ex) {
            failure.addSuppressed(ex);
        }
    }

    //находим поход по UUID вместе с его участниками
    @Override
    public Optional<Expedition> findById(UUID id) throws SQLException {
        Objects.requireNonNull(id, "id");

        String sql = SELECT_EXPEDITIONS + "WHERE e.id = ? ORDER BY m.member_order";

        try (Connection connection = connectionFactory.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id.toString());

            try (ResultSet result = statement.executeQuery()) {
                return readExpeditions(result).stream().findFirst();
            }
        }
    }

    //читаем все походы и их участников
    @Override
    public List<Expedition> findAll() throws SQLException {
        String sql = SELECT_EXPEDITIONS + "ORDER BY e.id, m.member_order";

        try (Connection connection = connectionFactory.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            return readExpeditions(result);
        }
    }
    //объединяем строки одного похода и восстанавливаем объекты
    private List<Expedition> readExpeditions(ResultSet result) throws SQLException {
        Map<UUID, ExpeditionState> states = new LinkedHashMap<>();

        try {
            while (result.next()) {
                UUID id = UUID.fromString(result.getString("id"));
                ExpeditionState state = states.get(id);

                if (state == null) {
                    state = readExpeditionState(result, id);
                    states.put(id, state);
                }

                //у похода без участников member_order будет null
                if (result.getObject("member_order") != null) {
                    state.members().add(readMember(result));
                }
            }

            return states.values().stream()
                    .map(Expedition::new)
                    .toList();
        } catch (IllegalArgumentException | DateTimeException | NullPointerException ex) {
            throw new SQLException("Некорректные данные похода в БД", ex);
        }
    }
    //читаем основные поля похода
    private ExpeditionState readExpeditionState(ResultSet result, UUID id)
            throws SQLException {
        return new ExpeditionState(
                id,
                result.getString("title"),
                ExpeditionStatus.valueOf(result.getString("status")),
                LocalDate.parse(result.getString("start_date")),
                LocalDate.parse(result.getString("end_date")),
                ApprovalStatus.valueOf(result.getString("approval_status")),
                readNullableInstant(result, "approved_at"),
                result.getString("approval_comment"),
                readNullableLong(result, "max_daily_distance_m"),
                readNullableLong(result, "max_daily_ascent_m"),
                readNullableLong(result, "max_load_per_member_grams"),
                result.getString("invite_token_hash"),
                readNullableInstant(result, "invite_expires_at"),
                new ArrayList<>()
        );
    }
    //читаем данные участника и пользователя
    private ExpeditionState.Member readMember(ResultSet result) throws SQLException {
        String loadMode = result.getString("personal_load_mode");

        return new ExpeditionState.Member(
                new ExpeditionState.Account(
                        result.getString("display_name"),
                        result.getString("email")
                ),
                ExpeditionRole.valueOf(result.getString("role")),
                MemberStatus.valueOf(result.getString("member_status")),
                Instant.parse(result.getString("status_changed_at")),
                readNullableLong(result, "max_load_grams"),
                readNullableLong(result, "member_max_daily_distance_m"),
                readNullableLong(result, "member_max_daily_ascent_m"),
                loadMode == null ? null : PersonalLoadMode.valueOf(loadMode),
                readNullableLong(result, "personal_weight_grams")
        );
    }
    //читаем число с сохранением null
    private Long readNullableLong(ResultSet result, String column) throws SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }

    //читаем время с сохранением null
    private Instant readNullableInstant(ResultSet result, String column) throws SQLException {
        String value = result.getString(column);
        return value == null ? null : Instant.parse(value);
    }

    //обновляем поход и его участников в одной транзакции
    @Override
    public boolean update(Expedition expedition) throws SQLException {
        Objects.requireNonNull(expedition, "expedition");

        try (Connection connection = connectionFactory.openConnection()) {
            connection.setAutoCommit(false);

            try {
                boolean updated = updateExpedition(connection, expedition);

                if (updated) {
                    deleteMembers(connection, expedition.getId());
                    insertMembers(connection, expedition);
                }

                connection.commit();
                return updated;
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }
    //обновляем основные поля похода по UUID
    private boolean updateExpedition(Connection connection, Expedition expedition)
            throws SQLException {
        String sql = """
            UPDATE expeditions
            SET title = ?, status = ?, start_date = ?, end_date = ?,
                approval_status = ?, approved_at = ?, approval_comment = ?,
                max_daily_distance_m = ?, max_daily_ascent_m = ?,
                max_load_per_member_grams = ?, invite_token_hash = ?,
                invite_expires_at = ?
            WHERE id = ?
            """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindExpedition(statement, expedition);
            return statement.executeUpdate() > 0;
        }
    }
    //удаляем старые записи участников указанного похода
    private void deleteMembers(Connection connection, UUID expeditionId)
            throws SQLException {
        String sql = "DELETE FROM expedition_members WHERE expedition_id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, expeditionId.toString());
            statement.executeUpdate();
        }
    }

    //удаляем поход по UUID вместе с его участниками
    @Override
    public boolean deleteById(UUID id) throws SQLException {
        Objects.requireNonNull(id, "id");

        String sql = "DELETE FROM expeditions WHERE id = ?";

        try (Connection connection = connectionFactory.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id.toString());
            return statement.executeUpdate() > 0;
        }
    }
}