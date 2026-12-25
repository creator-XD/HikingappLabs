package org.example.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.example.history.ExpeditionSnapshot;
import org.example.model.DailyStage;
import org.example.model.EquipmentItem;
import org.example.model.Expedition;
import org.example.model.ExpeditionEquipment;
import org.example.model.HistoryContent;
import org.example.model.PreparationTask;
import org.example.model.Route;
import org.example.model.RouteVersion;
import org.example.model.User;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

public record EntityType<T>(String name, Class<T> javaType, Function<T, String> key) {
    public static final EntityType<User> USER = new EntityType<>("user", User.class, User::getEmail);
    public static final EntityType<Expedition> EXPEDITION =
            uuid("expedition", Expedition.class, Expedition::getId);
    public static final EntityType<Route> ROUTE = uuid("route", Route.class, Route::id);
    public static final EntityType<RouteVersion> VERSION =
            uuid("route-version", RouteVersion.class, RouteVersion::id);
    public static final EntityType<DailyStage> STAGE = uuid("daily-stage", DailyStage.class, DailyStage::id);
    public static final EntityType<EquipmentItem> ITEM =
            uuid("equipment-item", EquipmentItem.class, EquipmentItem::id);
    public static final EntityType<ExpeditionEquipment> EQUIPMENT =
            uuid("expedition-equipment", ExpeditionEquipment.class, ExpeditionEquipment::id);
    public static final EntityType<PreparationTask> TASK =
            uuid("preparation-task", PreparationTask.class, PreparationTask::id);
    public static final EntityType<HistoryContent> HISTORY =
            uuid("history", HistoryContent.class, HistoryContent::getId);
    private static final List<EntityType<?>> TYPES =
            List.of(USER, EXPEDITION, ROUTE, VERSION, STAGE, ITEM, EQUIPMENT, TASK, HISTORY);

    private static <T> EntityType<T> uuid(String name, Class<T> type, Function<T, UUID> key) {
        return new EntityType<>(name, type, value -> key.apply(value).toString());
    }

    public static EntityType<?> named(String name) {
        return TYPES.stream().filter(type -> type.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Неизвестная сущность: " + name));
    }

    public String checkedKey(String id) {
        if (this.equals(USER)) {
            return org.example.model.Validation.email(id);
        }
        UUID uuid = UUID.fromString(id);
        if (!uuid.toString().equalsIgnoreCase(id)) {
            throw new IllegalArgumentException("Некорректный UUID: " + id);
        }
        return uuid.toString();
    }

    public T decode(String json) throws JsonProcessingException {
        if (this.equals(EXPEDITION)) {
            return javaType.cast(ExpeditionSnapshot.fromJson(json));
        }
        return PlanningJson.read(json, javaType);
    }
}

