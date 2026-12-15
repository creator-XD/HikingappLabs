package org.example.model;

import org.example.Constants;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

// запись о состоянии объекта после операции и результате этой операции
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
    public HistoryContent(
            UUID id,
            String className,
            Instant createdDate,
            String actor,
            String methodName,
            Map<String, Object> object,
            HistoryStatus status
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