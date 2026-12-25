package org.example.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.example.Constants;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Объект истории
  */

public final class HistoryContent {
    private final UUID id;
    private final String className;
    private final Instant createdDate;
    private final String actor;
    private final String methodName;
    private final Map<String, Object> object;
    private final HistoryStatus status;

    /*
      создает новую запись истории с собственным UUID и текущим временем
      className имя класса объекта, например Expedition
      actor имя пользователя, выполнившего операцию
      methodName имя операции, например createDraft
      object снимок состояния объекта
      status результат операции
     */
    public HistoryContent(
            String className,
            String actor,
            String methodName,
            Map<String, Object> object,
            HistoryStatus status
    ) {
        this(UUID.randomUUID(), className, Instant.now(), actor, methodName, object, status);
    }

    /*
    восстанавливает запись с идентификатором и временем которые были сохранены в хранилище
     */
    @JsonCreator
    public HistoryContent(
            @JsonProperty("id") UUID id,
            @JsonProperty("className") String className,
            @JsonProperty("createdDate") Instant createdDate,
            @JsonProperty("actor") String actor,
            @JsonProperty("methodName") String methodName,
            @JsonProperty("object") Map<String, Object> object,
            @JsonProperty("status") HistoryStatus status
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.className = Objects.requireNonNull(className, "className");
        this.createdDate = Objects.requireNonNull(createdDate, "createdDate");
        this.actor = actor == null || actor.isBlank() ? Constants.DEFAULT_HISTORY_ACTOR : actor;
        this.methodName = Objects.requireNonNull(methodName, "methodName");
        this.status = Objects.requireNonNull(status, "status");

        // копируем верхний уровень снимка и сохраняем null у незаполненных полей
        this.object = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNull(object, "object"))
        );
    }

    public UUID getId() {
        return id;
    }

    public String getClassName() {
        return className;
    }

    public Instant getCreatedDate() {
        return createdDate;
    }

    public String getActor() {
        return actor;
    }

    public String getMethodName() {
        return methodName;
    }

    public Map<String, Object> getObject() {
        return object;
    }

    public HistoryStatus getStatus() {
        return status;
    }
}
