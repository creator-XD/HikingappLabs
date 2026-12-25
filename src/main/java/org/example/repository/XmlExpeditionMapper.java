package org.example.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.history.ExpeditionSnapshot;
import org.example.model.Expedition;
import org.simpleframework.xml.Attribute;
import org.simpleframework.xml.Element;
import org.simpleframework.xml.ElementList;
import org.simpleframework.xml.Root;
import org.simpleframework.xml.Serializer;
import org.simpleframework.xml.convert.AnnotationStrategy;
import org.simpleframework.xml.convert.Convert;
import org.simpleframework.xml.convert.Converter;
import org.simpleframework.xml.core.Persister;
import org.simpleframework.xml.stream.InputNode;
import org.simpleframework.xml.stream.OutputNode;
import org.simpleframework.xml.stream.NodeBuilder;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Поход как XML
 */
final class XmlExpeditionMapper {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Serializer SERIALIZER =
            new Persister(new AnnotationStrategy());

    private XmlExpeditionMapper() {
    }

    //преобразуем походы в XML и записываем их
    static void write(Collection<Expedition> expeditions, Writer writer) throws IOException {
        Document document = new Document();

        try {
            for (Expedition expedition : expeditions) {
                ExpeditionData data = MAPPER.convertValue(
                        ExpeditionSnapshot.toMap(expedition), ExpeditionData.class);
                document.expeditions.add(data);
            }

            SERIALIZER.write(document, writer);
        } catch (Exception ex) {
            throw new IOException("Ошибка записи XML", ex);
        }
    }

    //читаем XML и восстанавливаем походы
    static List<Expedition> read(Reader reader) throws IOException {
        try {
            //проверяем название корневого элемента XML
            InputNode root = NodeBuilder.read(reader);

            if (root == null || !"expeditions".equals(root.getName())) {
                throw new IOException("Некорректный корневой элемент XML");
            }

            Document document = SERIALIZER.read(Document.class, root);
            List<Expedition> expeditions = new ArrayList<>();

            for (ExpeditionData data : document.expeditions) {
                if (data.id == null || data.id.isBlank()) {
                    throw new IOException("Не указан UUID похода");
                }

                Map<String, Object> snapshot = MAPPER.convertValue(
                        data, new TypeReference<>() {});
                expeditions.add(ExpeditionSnapshot.fromMap(snapshot));
            }

            return expeditions;
        } catch (IOException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IOException("Ошибка чтения XML", ex);
        }
    }

    //корневой элемент XML со списком походов
    @Root(name = "expeditions")
    public static final class Document {

        @ElementList(entry = "expedition", inline = true, required = false)
        public ArrayList<ExpeditionData> expeditions = new ArrayList<>();
    }

    //поля похода в XML
    @Root(name = "expedition")
    public static final class ExpeditionData {

        @Attribute
        public String id;

        @Element
        public String title;

        @Element
        public String status;

        @Element
        public String startDate;

        @Element
        public String endDate;

        @Element
        public String approvalStatus;

        @Element(required = false)
        public String approvedAt;

        @Element(required = false)
        @Convert(TextConverter.class)
        public String approvalComment;

        @Element(required = false)
        public String approvedByEmail;

        @Element(required = false)
        public Long maxDailyDistanceM;

        @Element(required = false)
        public Long maxDailyAscentM;

        @Element(required = false)
        public Long maxLoadPerMemberGrams;

        @Element(required = false)
        @Convert(TextConverter.class)
        public String inviteTokenHash;

        @Element(required = false)
        public String inviteExpiresAt;

        @ElementList(entry = "member")
        public ArrayList<MemberData> members = new ArrayList<>();
    }

    //поля участника похода
    @Root(name = "member")
    public static final class MemberData {

        @Element
        public UserData user;

        @Element
        public String role;

        @Element
        public String status;

        @Element
        public String statusChangedAt;

        @Element(required = false)
        public Long maxLoadGrams;

        @Element(required = false)
        public Long maxDailyDistanceM;

        @Element(required = false)
        public Long maxDailyAscentM;

        @Element(required = false)
        public String personalLoadMode;

        @Element(required = false)
        public Long personalWeightGrams;
    }

    //поля пользователя
    @Root(name = "user")
    public static final class UserData {

        @Element(required = false)
        @Convert(TextConverter.class)
        public String displayName;

        @Element(required = false)
        @Convert(TextConverter.class)
        public String email;
    }

    //сохраняем различие между пустой строкой и отсутствующим элементом
    public static final class TextConverter implements Converter<String> {

        @Override
        public String read(InputNode node) throws Exception {
            String value = node.getValue();
            return value == null ? "" : value;
        }

        @Override
        public void write(OutputNode node, String value) throws Exception {
            node.setValue(value);
        }
    }
}
