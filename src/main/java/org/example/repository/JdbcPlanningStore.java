package org.example.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.example.model.Expedition;
import org.example.model.Route;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.example.repository.EntityType.*;

public final class JdbcPlanningStore implements PlanningStore {
    private enum Kind { TEXT, INTEGER, LONG, DECIMAL, JSON }

    private record Column(String sql, String json, Kind kind) {
    }

    private record Table(String name, Column key, List<Column> columns) {
        private Table(String name, Column key, Column... fields) {
            this(name, key, List.of(fields));
        }

        String insert() {
            String names = columns.stream().map(Column::sql).collect(Collectors.joining(", "));
            String values = columns.stream().map(column -> "?").collect(Collectors.joining(", "));
            return "INSERT INTO " + name + " (" + names + ", " + key.sql + ") VALUES (" + values + ", ?)";
        }

        String update() {
            String assignments = columns.stream().map(column -> column.sql + " = ?")
                    .collect(Collectors.joining(", "));
            return "UPDATE " + name + " SET " + assignments + " WHERE " + key.sql + " = ?";
        }

        String select(boolean single) {
            boolean route = name.equals("routes");
            String sql = route ? """
                    SELECT t.*, c.version_id AS current_version_id FROM routes t
                    LEFT JOIN route_current_versions c ON t.id = c.route_id
                    """ : "SELECT t.* FROM " + name + " t";
            return sql + (single ? " WHERE t." + key.sql + " = ?" : " ORDER BY t." + key.sql);
        }
    }

    private static final Column ID = text("id", "id");
    private static final Map<EntityType<?>, Table> TABLES = Map.of(
            USER, new Table("users", text("email", "email"), text("display_name", "displayName")),
            ROUTE, new Table("routes", ID, text("expedition_id", "expeditionId"), text("name", "name")),
            VERSION, new Table("route_versions", ID, text("route_id", "routeId"),
                    column("version_number", "versionNumber", Kind.INTEGER), text("created_at", "createdAt"),
                    column("path", "path", Kind.JSON), column("control_points", "controlPoints", Kind.JSON),
                    column("distance_m", "distanceM", Kind.DECIMAL), column("ascent_m", "ascentM", Kind.DECIMAL)),
            STAGE, new Table("daily_stages", ID, text("route_version_id", "routeVersionId"),
                    column("day_number", "dayNumber", Kind.INTEGER), column("start_offset_m", "startOffsetM", Kind.DECIMAL),
                    column("end_offset_m", "endOffsetM", Kind.DECIMAL), text("status", "status"),
                    column("campsite_location", "campsiteLocation", Kind.JSON), text("campsite_name", "campsiteName")),
            ITEM, new Table("equipment_items", ID, text("name", "name"), text("category", "category"),
                    column("weight_grams", "weightGrams", Kind.LONG), column("capacity_people", "capacityPeople", Kind.INTEGER),
                    column("volume_ml", "volumeMl", Kind.LONG), text("owner_email", "ownerEmail")),
            EQUIPMENT, new Table("expedition_equipment", ID, text("expedition_id", "expeditionId"),
                    text("equipment_item_id", "equipmentItemId"), text("scope", "scope"),
                    text("availability", "availability"), text("personal_member_email", "personalMemberEmail"),
                    text("carrier_email", "carrierEmail"), text("assigned_at", "assignedAt"),
                    text("readiness", "readiness"), text("readiness_comment", "readinessComment"), text("ready_at", "readyAt")),
            TASK, new Table("preparation_tasks", ID, text("expedition_id", "expeditionId"),
                    text("title", "title"), text("status", "status"), text("comment", "comment"),
                    text("responsible_email", "responsibleEmail")),
            HISTORY, new Table("change_history", ID, text("class_name", "className"), text("created_date", "createdDate"),
                    text("actor", "actor"), text("method_name", "methodName"), column("snapshot", "object", Kind.JSON),
                    text("status", "status"))
    );

    private static Column column(String sql, String json, Kind kind) {
        return new Column(sql, json, kind);
    }

    private static Column text(String sql, String json) {
        return column(sql, json, Kind.TEXT);
    }

    private final JdbcConnectionFactory factory;
    private final JdbcExpeditionRepository expeditions;

    public JdbcPlanningStore(JdbcConnectionFactory factory) throws IOException {
        this.factory = java.util.Objects.requireNonNull(factory, "factory");
        this.expeditions = new JdbcExpeditionRepository(factory);
        try {
            expeditions.initDataSource();
        } catch (SQLException ex) {
            throw databaseError("инициализации схемы", ex);
        }
    }

    @Override
    public <T> T read(Work<T> work) throws IOException {
        return transact(work);
    }

    @Override
    public <T> T write(Work<T> work) throws IOException {
        return transact(work);
    }

    private <T> T transact(Work<T> work) throws IOException {
        try {
            return JdbcTransactions.run(factory, connection -> {
                connection.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
                return work.run(new JdbcSession(connection));
            });
        } catch (SQLException ex) {
            throw databaseError("выполнения транзакции", ex);
        }
    }

    private static IOException databaseError(String operation, SQLException cause) {
        return new IOException("Ошибка БД при " + operation + ": " + cause.getMessage(), cause);
    }

    private final class JdbcSession implements Session {
        private final Connection connection;

        private JdbcSession(Connection connection) {
            this.connection = connection;
        }

        @Override
        public <T> Optional<T> find(EntityType<T> type, String key) throws IOException {
            try {
                if (type.equals(EXPEDITION)) {
                    return expeditions.findById(connection, UUID.fromString(key)).map(type.javaType()::cast);
                }
                return select(type, key).stream().findFirst();
            } catch (SQLException ex) {
                throw databaseError("чтении " + type.name(), ex);
            }
        }

        @Override
        public <T> List<T> list(EntityType<T> type) throws IOException {
            try {
                if (type.equals(EXPEDITION)) {
                    return expeditions.findAll(connection).stream().map(type.javaType()::cast).toList();
                }
                return select(type, null);
            } catch (SQLException ex) {
                throw databaseError("чтении " + type.name(), ex);
            }
        }

        private <T> List<T> select(EntityType<T> type, String key) throws IOException, SQLException {
            Table table = TABLES.get(type);
            List<T> values = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(table.select(key != null))) {
                if (key != null) {
                    query.setString(1, key);
                }
                try (ResultSet result = query.executeQuery()) {
                    while (result.next()) {
                        ObjectNode json = PlanningJson.MAPPER.createObjectNode();
                        readColumn(json, table.key, result);
                        for (Column column : table.columns) {
                            readColumn(json, column, result);
                        }
                        if (type.equals(ROUTE)) {
                            json.put("currentVersionId", result.getString("current_version_id"));
                        }
                        values.add(PlanningJson.MAPPER.treeToValue(json, type.javaType()));
                    }
                }
            } catch (IOException | IllegalArgumentException ex) {
                throw new IOException("Некорректные данные " + type.name() + " в БД", ex);
            }
            return List.copyOf(values);
        }

        @Override
        public <T> void create(EntityType<T> type, T value) throws IOException {
            save(type, value, true);
        }

        @Override
        public <T> void update(EntityType<T> type, T value) throws IOException {
            save(type, value, false);
        }

        private <T> void save(EntityType<T> type, T value, boolean create) throws IOException {
            try {
                if (value instanceof Expedition expedition) {
                    if (create) {
                        expeditions.create(connection, expedition);
                    } else {
                        requireChanged(expeditions.update(connection, expedition), expedition.getId().toString());
                    }
                    return;
                }
                Table table = TABLES.get(type);
                String key = type.key().apply(value);
                ObjectNode json = PlanningJson.MAPPER.valueToTree(value);
                try (PreparedStatement statement = connection.prepareStatement(create ? table.insert() : table.update())) {
                    int parameter = 1;
                    for (Column column : table.columns) {
                        bind(statement, parameter++, column, json.get(column.json));
                    }
                    statement.setString(parameter, key);
                    requireChanged(statement.executeUpdate() == 1, key);
                }
                if (value instanceof Route route) {
                    saveCurrentVersion(route);
                }
            } catch (SQLException ex) {
                throw databaseError("сохранении " + type.name(), ex);
            }
        }

        private void saveCurrentVersion(Route route) throws SQLException {
            if (route.currentVersionId() == null) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM route_current_versions WHERE route_id = ?")) {
                    statement.setString(1, route.id().toString());
                    statement.executeUpdate();
                }
                return;
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO route_current_versions(route_id, version_id) VALUES (?, ?)
                    ON CONFLICT (route_id) DO UPDATE SET version_id = excluded.version_id
                    """)) {
                statement.setString(1, route.id().toString());
                statement.setString(2, route.currentVersionId().toString());
                statement.executeUpdate();
            }
        }

        @Override
        public <T> void delete(EntityType<T> type, String key) throws IOException {
            try {
                if (type.equals(EXPEDITION)) {
                    requireChanged(expeditions.deleteById(connection, UUID.fromString(key)), key);
                    return;
                }
                Table table = TABLES.get(type);
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM " + table.name + " WHERE " + table.key.sql + " = ?")) {
                    statement.setString(1, key);
                    requireChanged(statement.executeUpdate() == 1, key);
                }
            } catch (SQLException ex) {
                throw databaseError("удалении " + type.name(), ex);
            }
        }
    }

    private static void requireChanged(boolean changed, String key) {
        if (!changed) {
            throw new IllegalStateException("Запись не найдена: " + key);
        }
    }

    private static void readColumn(ObjectNode json, Column column, ResultSet result)
            throws SQLException, IOException {
        String value = result.getString(column.sql);
        if (value == null) {
            json.putNull(column.json);
            return;
        }
        switch (column.kind) {
            case TEXT -> json.put(column.json, value);
            case INTEGER -> json.put(column.json, Integer.parseInt(value));
            case LONG -> json.put(column.json, Long.parseLong(value));
            case DECIMAL -> json.put(column.json, new java.math.BigDecimal(value));
            case JSON -> json.set(column.json, PlanningJson.MAPPER.readTree(value));
        }
    }

    private static void bind(PreparedStatement statement, int parameter, Column column, JsonNode value)
            throws SQLException {
        if (value == null || value.isNull()) {
            switch (column.kind) {
                case INTEGER -> statement.setNull(parameter, Types.INTEGER);
                case LONG -> statement.setNull(parameter, Types.BIGINT);
                default -> statement.setNull(parameter, Types.VARCHAR);
            }
            return;
        }
        switch (column.kind) {
            case TEXT -> statement.setString(parameter, value.asText());
            case INTEGER -> statement.setInt(parameter, value.intValue());
            case LONG -> statement.setLong(parameter, value.longValue());
            case DECIMAL -> statement.setString(parameter, value.decimalValue().toPlainString());
            case JSON -> statement.setString(parameter, value.toString());
        }
    }
}

