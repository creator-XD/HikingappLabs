package org.example.history;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.example.model.Expedition;
import org.example.model.ExpeditionMember;
import org.example.model.ExpeditionState;

import java.util.Map;

// собирает снимок состояния похода для записи истории
public final class ExpeditionSnapshot {
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            //даты и время попадут в карту в виде строк ISO
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .addMixIn(ExpeditionMember.class, ExpeditionMemberMixin.class)
            .build();

    private ExpeditionSnapshot() {
    }

    // преобразует текущие данные похода и его участников в карту
    public static Map<String, Object> toMap(Expedition expedition) {
        return MAPPER.convertValue(expedition, new TypeReference<>() {});
    }
    //восстанавливаем поход из карты
    public static Expedition fromMap(Map<String, Object> snapshot) {
        ExpeditionState state = MAPPER.convertValue(snapshot, ExpeditionState.class);
        return new Expedition(state);
    }
    //записываем состояние похода в JSON
    public static String toJson(Expedition expedition) throws JsonProcessingException {
        return MAPPER.writeValueAsString(expedition);
    }

    //читаем данные из JSON и восстанавливаем поход вместе с участниками
    public static Expedition fromJson(String json) throws JsonProcessingException {
        ExpeditionState state = MAPPER.readValue(json, ExpeditionState.class);
        return new Expedition(state);
    }

    //настройка для этого ObjectMapper, которая разрывает цикл поход -> участник -> поход
    private interface ExpeditionMemberMixin {
        @JsonIgnore
        Expedition getExpedition();
    }
}