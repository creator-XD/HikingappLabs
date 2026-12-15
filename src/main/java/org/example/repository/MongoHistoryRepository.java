package org.example.repository;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import org.bson.Document;
import org.example.model.HistoryContent;
import org.example.model.HistoryStatus;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.example.model.Expedition;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class MongoHistoryRepository implements HistoryRepository {
    private final MongoCollection<Document> collection;

    // получаем коллекцию истории из базы переданной в конструктор
    public MongoHistoryRepository(MongoDatabase database) {
        this.collection = database.getCollection("history");
    }

    @Override
    public void save(HistoryContent history) {
        // UUID становится ключом _id а снимок похода вложенным документом
        Document document = new Document("_id", history.getId().toString())
                .append("className", history.getClassName())
                .append("createdDate", history.getCreatedDate().toString())
                .append("actor", history.getActor())
                .append("methodName", history.getMethodName())
                .append("object", new Document(history.getObject()))
                .append("status", history.getStatus().name());

        collection.insertOne(document);
    }

    @Override
    public Optional<HistoryContent> findById(UUID id) {
        Document document = collection.find(Filters.eq("_id", id.toString())).first();
        return Optional.ofNullable(document).map(this::toHistoryContent);
    }

    // Ищем название внутри снимка и проверяем, что снимок относится к походу.
    @Override
    public List<HistoryContent> findExpeditionHistoryByTitle(String title) {
        Objects.requireNonNull(title, "title");

        return collection.find(Filters.and(
                        Filters.eq("className", Expedition.class.getSimpleName()),
                        Filters.eq("object.title", title)
                ))
                .map(this::toHistoryContent)
                .into(new ArrayList<>());
    }

    // Восстанавливаем запись истории из документа MongoDB.
    private HistoryContent toHistoryContent(Document document) {
        return new HistoryContent(
                UUID.fromString(document.getString("_id")),
                document.getString("className"),
                Instant.parse(document.getString("createdDate")),
                document.getString("actor"),
                document.getString("methodName"),
                document.get("object", Document.class),
                HistoryStatus.valueOf(document.getString("status"))
        );
    }
}