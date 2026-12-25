package org.example.cli;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.example.model.ApprovalStatus;
import org.example.model.AvailabilityStatus;
import org.example.model.EquipmentScope;
import org.example.model.ExpeditionRole;
import org.example.model.ExpeditionStatus;
import org.example.model.HistoryContent;
import org.example.model.MemberStatus;
import org.example.model.PersonalLoadMode;
import org.example.model.Point;
import org.example.model.ReadinessStatus;
import org.example.model.StageStatus;
import org.example.repository.EntityType;
import org.example.repository.PlanningJson;
import org.example.service.PlanningService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

final class HikingMenu {
    private static final Logger LOGGER = LogManager.getLogger(HikingMenu.class);
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private enum Section {
        USERS("Пользователи", EntityType.USER),
        TRIPS("Походы", EntityType.EXPEDITION),
        MEMBERS("Участники похода", null),
        ROUTES("Маршруты", EntityType.ROUTE),
        VERSIONS("Версии маршрутов", EntityType.VERSION),
        STAGES("Дневные переходы", EntityType.STAGE),
        ITEMS("Предметы снаряжения", EntityType.ITEM),
        EQUIPMENT("Снаряжение в походе", EntityType.EQUIPMENT),
        TASKS("Задачи подготовки", EntityType.TASK),
        HISTORY("Журнал изменений", EntityType.HISTORY);

        private final String label;
        private final EntityType<?> type;

        Section(String label, EntityType<?> type) {
            this.label = label;
            this.type = type;
        }

        String command() {
            return type == null ? "member" : type.name();
        }
    }

    private record Row(String key, String title, ObjectNode data) {
        String option() {
            return title + " [" + key + "]";
        }
    }

    @FunctionalInterface
    private interface ValueInput {
        JsonNode read(ObjectNode form, boolean creating) throws IOException;
    }

    private record Field(String key, String title, ValueInput input) {
    }

    private static final class Back extends RuntimeException {
    }

    private static final class EndOfInput extends RuntimeException {
    }

    private final PlanningService service;
    private final BufferedReader input;
    private final PrintStream out;
    private final PrintStream error;

    HikingMenu(PlanningService service, Reader input, PrintStream out, PrintStream error) {
        this.service = service;
        this.input = new BufferedReader(input);
        this.out = out;
        this.error = error;
    }

    void run() throws IOException {
        try {
            mainMenu();
        } catch (EndOfInput exit) {
            out.println();
        } catch (UncheckedIOException failure) {
            throw failure.getCause();
        }
        out.println("Работа завершена.");
    }

    private void mainMenu() throws IOException {
        var sections = List.of(Section.values());
        var names = sections.stream().map(section -> section.label).toList();
        while (true) {
            try {
                out.println("\n=== HikingApp ===");
                int choice = menu(names, "Выход");
                if (choice == 0) {
                    return;
                }
                Section section = sections.get(choice - 1);
                Row trip = section == Section.MEMBERS ? select(Section.TRIPS, null, "Выберите поход") : null;
                sectionMenu(section, trip);
            } catch (Back cancelled) {
                // Возвращаемся в главное меню.
            } catch (IOException | IllegalArgumentException | IllegalStateException | NoSuchElementException ex) {
                report(ex);
            }
        }
    }

    private void sectionMenu(Section section, Row trip) throws IOException {
        var actions = new ArrayList<>(List.of("Список", "Просмотр"));
        if (section != Section.HISTORY) {
            actions.addAll(List.of("Создать", section == Section.VERSIONS ? "Создать новую редакцию" : "Изменить",
                    "Удалить"));
        }
        String expedition = trip == null ? null : trip.key();
        while (true) {
            out.println("\n=== " + section.label + (trip == null ? "" : " · " + trip.title()) + " ===");
            try {
                switch (menu(actions, "Назад")) {
                    case 0 -> { return; }
                    case 1 -> list(section, expedition);
                    case 2 -> show(section, select(section, expedition, "Выберите запись").data());
                    case 3 -> create(section, expedition);
                    case 4 -> edit(section, expedition);
                    case 5 -> delete(section, expedition);
                    default -> throw new IllegalStateException("Неизвестная операция");
                }
            } catch (Back cancelled) {
                // Операция отменена, раздел остаётся открыт.
            } catch (IOException | IllegalArgumentException | IllegalStateException | NoSuchElementException ex) {
                report(ex);
            }
        }
    }

    private void list(Section section, String expedition) throws IOException {
        var records = rows(section, expedition);
        if (records.isEmpty()) {
            out.println("Записей пока нет.");
            return;
        }
        showOptions(records.stream().map(Row::option).toList());
    }

    private Row select(Section section, String expedition, String title) throws IOException {
        var records = rows(section, expedition);
        if (records.isEmpty()) {
            throw new IllegalStateException("В разделе «" + section.label + "» пока нет записей.");
        }
        out.println(title);
        int choice = menu(records.stream().map(Row::option).toList(), "Отмена");
        if (choice == 0) {
            throw new Back();
        }
        return records.get(choice - 1);
    }

    private List<Row> rows(Section section, String expedition) throws IOException {
        List<?> data = switch (section) {
            case MEMBERS -> service.members(UUID.fromString(expedition));
            case HISTORY -> service.list(EntityType.HISTORY).stream()
                    .sorted(Comparator.comparing(HistoryContent::getCreatedDate).reversed()).toList();
            default -> service.list(section.type);
        };
        Map<String, String> relatedNames = switch (section) {
            case EQUIPMENT -> names(EntityType.ITEM, item -> item.id().toString(), item -> item.name());
            case VERSIONS -> names(EntityType.ROUTE, route -> route.id().toString(), route -> route.name());
            case STAGES -> names(EntityType.VERSION, version -> version.id().toString(),
                    version -> "версия №" + version.versionNumber());
            default -> Map.of();
        };
        var rows = new ArrayList<Row>(data.size());
        for (Object value : data) {
            ObjectNode fields = PlanningJson.object(PlanningJson.write(value));
            String key = switch (section) {
                case USERS -> fields.path("email").asText();
                case MEMBERS -> fields.path("user").path("email").asText("");
                default -> fields.path("id").asText();
            };
            String title = switch (section) {
                case USERS -> display(fields.path("displayName"));
                case MEMBERS -> display(fields.path("user").path("displayName")) + " · " + fields.path("role").asText();
                case TRIPS, TASKS -> fields.path("title").asText() + " · " + fields.path("status").asText();
                case ROUTES, ITEMS -> fields.path("name").asText();
                case VERSIONS -> relatedNames.getOrDefault(fields.path("routeId").asText(), "Маршрут")
                        + " · версия №" + fields.path("versionNumber").asText()
                        + " · " + fields.path("distanceM").asText() + " м";
                case STAGES -> "День " + fields.path("dayNumber").asText() + " · "
                        + relatedNames.getOrDefault(fields.path("routeVersionId").asText(), "версия маршрута")
                        + " · " + fields.path("status").asText();
                case EQUIPMENT -> relatedNames.getOrDefault(fields.path("equipmentItemId").asText(), "Предмет")
                        + " · " + fields.path("scope").asText() + " · " + fields.path("readiness").asText();
                case HISTORY -> fields.path("className").asText() + " · " + fields.path("methodName").asText()
                        + " · " + fields.path("createdDate").asText();
            };
            rows.add(new Row(key, title, fields));
        }
        return List.copyOf(rows);
    }

    private <T> Map<String, String> names(EntityType<T> type, Function<T, String> key,
                                          Function<T, String> label) throws IOException {
        return service.list(type).stream().collect(Collectors.toMap(key, label));
    }

    private void create(Section section, String expedition) throws IOException {
        out.println("Введите данные. :назад — отменить операцию.");
        Object result = switch (section) {
            case TRIPS -> {
                Row author = select(Section.USERS, null, "Выберите руководителя");
                ObjectNode form = collect(fields(section).subList(0, 3));
                yield command(section, "draft", author.key(), form.path("title").asText(),
                        form.path("startDate").asText(), form.path("endDate").asText());
            }
            case MEMBERS -> {
                Row user = select(Section.USERS, null, "Выберите пользователя");
                ObjectNode form = collect(List.of(enumField("role", "Роль", true, false, ExpeditionRole.class)));
                yield command(section, "create", expedition, user.key(), form.toString());
            }
            case VERSIONS -> {
                Row route = select(Section.ROUTES, null, "Выберите маршрут");
                yield command(section, "create", route.key(), collect(versionFields()).toString());
            }
            default -> command(section, "create", collect(createFields(section)).toString());
        };
        out.println("Запись создана.");
        show(section, result);
    }

    private void edit(Section section, String expedition) throws IOException {
        Row row = select(section, expedition, "Выберите запись для изменения");
        if (section == Section.VERSIONS) {
            out.println("Введите данные новой редакции. Enter сохраняет точки исходной версии.");
            var changes = JSON.objectNode();
            for (Field field : versionFields()) {
                JsonNode value = field.input().read(row.data(), false);
                if (value != null) {
                    changes.set(field.key(), value);
                }
            }
            Object result = command(section, "update", row.key(), changes.toString());
            out.println("Создана новая версия маршрута.");
            show(section, result);
            return;
        }

        ObjectNode changes = editFields(fields(section), row);
        if (changes.isEmpty()) {
            out.println("Изменений нет.");
            return;
        }
        Object result = section == Section.MEMBERS
                ? command(section, "update", expedition, row.key(), changes.toString())
                : command(section, "update", row.key(), changes.toString());
        out.println("Изменения сохранены.");
        show(section, result);
    }

    private ObjectNode editFields(List<Field> fields, Row row) throws IOException {
        ObjectNode form = row.data().deepCopy();
        ObjectNode changes = JSON.objectNode();
        while (true) {
            out.println("\n" + row.title() + " · выберите поле");
            var options = new ArrayList<String>();
            options.add("Сохранить изменения");
            for (Field field : fields) {
                options.add(field.title() + " · " + display(form.path(field.key())));
            }
            int choice = menu(options, "Отмена");
            if (choice == 0) {
                throw new Back();
            }
            if (choice == 1) {
                return changes;
            }
            Field field = fields.get(choice - 2);
            JsonNode value = field.input().read(form, false);
            if (value != null) {
                form.set(field.key(), value);
                changes.set(field.key(), value);
            }
        }
    }

    private void delete(Section section, String expedition) throws IOException {
        Row row = select(section, expedition, "Выберите запись для удаления");
        out.println("Удалить «" + row.title() + "»?");
        if (section == Section.TRIPS || section == Section.ROUTES) {
            out.println("Связанные записи плана тоже будут удалены.");
        }
        if (menu(List.of("Подтвердить удаление"), "Отмена") == 0) {
            return;
        }
        if (section == Section.MEMBERS) {
            command(section, "delete", expedition, row.key());
        } else {
            command(section, "delete", row.key());
        }
        out.println("Запись удалена.");
    }

    private Object command(Section section, String action, String... params) throws IOException {
        return HikingAppCli.execute(service, section.command(), action, params);
    }

    private ObjectNode collect(List<Field> fields) throws IOException {
        ObjectNode form = JSON.objectNode();
        for (Field field : fields) {
            JsonNode value = field.input().read(form, true);
            if (value != null) {
                form.set(field.key(), value);
            }
        }
        return form;
    }

    private List<Field> createFields(Section section) {
        return switch (section) {
            case USERS -> List.of(text("email", "Email", true), text("displayName", "Имя", true));
            case ROUTES -> List.of(link("expeditionId", "Поход", Section.TRIPS, true), text("name", "Название", true));
            case STAGES -> fields(section).subList(0, 4);
            case ITEMS -> fields(section).subList(0, 3);
            case EQUIPMENT -> List.of(link("expeditionId", "Поход", Section.TRIPS, true),
                    link("equipmentItemId", "Предмет", Section.ITEMS, true),
                    enumField("scope", "Назначение", true, false, EquipmentScope.class),
                    memberLink("carrierEmail", "Переносчик"));
            case TASKS -> List.of(link("expeditionId", "Поход", Section.TRIPS, true),
                    text("title", "Название", true), memberLink("responsibleEmail", "Ответственный"));
            default -> throw new IllegalStateException("Создание записи недоступно");
        };
    }

    private List<Field> fields(Section section) {
        return switch (section) {
            case USERS -> List.of(text("displayName", "Имя", true));
            case TRIPS -> List.of(text("title", "Название", true), date("startDate", "Дата начала"),
                    date("endDate", "Дата окончания"),
                    enumField("status", "Статус", false, false, ExpeditionStatus.class),
                    enumField("approvalStatus", "Согласование", false, false, ApprovalStatus.class),
                    link("approvedByEmail", "Кто согласовал", Section.USERS, false),
                    instant("approvedAt", "Время согласования"),
                    text("approvalComment", "Комментарий согласования", false),
                    number("maxDailyDistanceM", "Максимальная дистанция в день, м"),
                    number("maxDailyAscentM", "Максимальный набор высоты в день, м"),
                    number("maxLoadPerMemberGrams", "Максимальный вес на участника, г"));
            case MEMBERS -> List.of(enumField("role", "Роль", true, false, ExpeditionRole.class),
                    enumField("status", "Статус", false, false, MemberStatus.class),
                    number("maxLoadGrams", "Максимальный вес, г"),
                    number("maxDailyDistanceM", "Максимальная дистанция в день, м"),
                    number("maxDailyAscentM", "Максимальный набор высоты в день, м"),
                    enumField("personalLoadMode", "Учёт личного веса", false, true, PersonalLoadMode.class),
                    number("personalWeightGrams", "Личный вес, г"));
            case ROUTES -> List.of(text("name", "Название", true),
                    relation("currentVersionId", "Текущая версия", false, false,
                            form -> rows(Section.VERSIONS, null).stream()
                                    .filter(row -> form.path("id").asText().equals(row.data().path("routeId").asText()))
                                    .toList()));
            case STAGES -> List.of(link("routeVersionId", "Версия маршрута", Section.VERSIONS, true),
                    integer("dayNumber", "Номер дня", true),
                    scalar("startOffsetM", "Начало перехода, м", true, BigDecimal::new),
                    scalar("endOffsetM", "Конец перехода, м", true, BigDecimal::new),
                    enumField("status", "Статус", false, false, StageStatus.class),
                    scalar("campsiteLocation", "Ночёвка (долгота широта [высота])", false, HikingMenu::point),
                    text("campsiteName", "Название ночёвки", false));
            case ITEMS -> List.of(text("name", "Название", true), text("category", "Категория", true),
                    scalar("weightGrams", "Вес, г", true, Long::valueOf),
                    integer("capacityPeople", "Вместимость, человек", false),
                    number("volumeMl", "Объём, мл"), link("ownerEmail", "Владелец", Section.USERS, false));
            case EQUIPMENT -> List.of(enumField("scope", "Назначение", true, false, EquipmentScope.class),
                    enumField("availability", "Доступность", false, false, AvailabilityStatus.class),
                    memberLink("personalMemberEmail", "Для кого предназначено"),
                    memberLink("carrierEmail", "Переносчик"), instant("assignedAt", "Время назначения"),
                    enumField("readiness", "Готовность", false, false, ReadinessStatus.class),
                    text("readinessComment", "Комментарий", false), instant("readyAt", "Время готовности"));
            case TASKS -> List.of(text("title", "Название", true),
                    enumField("status", "Готовность", false, false, ReadinessStatus.class),
                    text("comment", "Комментарий", false), memberLink("responsibleEmail", "Ответственный"));
            default -> throw new IllegalStateException("Редактирование записи недоступно");
        };
    }

    private List<Field> versionFields() {
        return List.of(
                new Field("path", "Точки пути", (form, creating) -> points("Точки пути", creating, false)),
                new Field("controlPoints", "Контрольные точки",
                        (form, creating) -> points("Контрольные точки", false, !creating)));
    }

    private JsonNode points(String title, boolean required, boolean clearable) throws IOException {
        var points = JSON.arrayNode();
        out.println(title + " (одна строка на точку: долгота широта [высота]; Enter — закончить"
                + (clearable ? ", - — очистить список" : "") + ").");
        while (true) {
            String value = line("Точка " + (points.size() + 1) + ": ");
            if (value.isBlank()) {
                if (required && points.size() < 2) {
                    error.println("Нужно ввести хотя бы две точки.");
                    continue;
                }
                return points.isEmpty() ? null : points;
            }
            if (clearable && points.isEmpty() && value.equals("-")) {
                return points;
            }
            try {
                points.add(point(point(value)));
            } catch (IllegalArgumentException ex) {
                error.println("Ошибка: " + ex.getMessage());
            }
        }
    }

    private static Point point(String value) {
        String[] parts = value.split("\\s+");
        if (parts.length < 2 || parts.length > 3) {
            throw new IllegalArgumentException("Введите долготу, широту и при наличии высоту через пробел.");
        }
        try {
            return new Point(Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                    parts.length == 3 ? Double.valueOf(parts[2]) : null);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Координаты вводятся числами с точкой.", ex);
        }
    }

    private static ObjectNode point(Point point) {
        var json = JSON.objectNode().put("longitude", point.longitude()).put("latitude", point.latitude());
        if (point.elevationM() != null) {
            json.put("elevationM", point.elevationM());
        }
        return json;
    }

    private Field text(String key, String title, boolean required) {
        return scalar(key, title, required, value -> value);
    }

    private Field date(String key, String title) {
        return scalar(key, title + " (ГГГГ-ММ-ДД)", true, LocalDate::parse);
    }

    private Field instant(String key, String title) {
        return scalar(key, title + " (например 2027-06-12T09:00:00Z)", false, Instant::parse);
    }

    private Field number(String key, String title) {
        return scalar(key, title, false, Long::valueOf);
    }

    private Field integer(String key, String title, boolean required) {
        return scalar(key, title, required, Integer::valueOf);
    }

    private Field scalar(String key, String title, boolean required, Function<String, ?> parse) {
        return new Field(key, title, (form, creating) -> {
            String hint = creating && required ? "" : creating ? " (Enter — пропустить)"
                    : required ? " (Enter — оставить)" : " (Enter — оставить, - — очистить)";
            while (true) {
                String value = line(title + hint + ": ");
                if (value.isBlank()) {
                    if (creating && required) {
                        error.println("Заполните обязательное поле.");
                        continue;
                    }
                    return null;
                }
                if (!creating && !required && value.equals("-")) {
                    return NullNode.instance;
                }
                try {
                    return scalarValue(parse.apply(value));
                } catch (NumberFormatException | DateTimeParseException ex) {
                    error.println("Некорректный формат поля «" + title + "».");
                } catch (IllegalArgumentException ex) {
                    error.println("Ошибка: " + ex.getMessage());
                }
            }
        });
    }

    private static JsonNode scalarValue(Object value) {
        return switch (value) {
            case Integer number -> JSON.numberNode(number);
            case Long number -> JSON.numberNode(number);
            case BigDecimal number -> JSON.numberNode(number);
            case Point coordinate -> point(coordinate);
            default -> JSON.textNode(value.toString());
        };
    }

    private Field enumField(String key, String title, boolean required, boolean clearable,
                            Class<? extends Enum<?>> type) {
        var options = List.of(type.getEnumConstants()).stream().map(Enum::name).toList();
        return new Field(key, title, (form, creating) -> {
            int option = valueChoice(title, options, creating && required, !creating && clearable);
            if (option == 0) {
                return null;
            }
            return option < 0 ? NullNode.instance : JSON.textNode(options.get(option - 1));
        });
    }

    @FunctionalInterface
    private interface Choices {
        List<Row> load(ObjectNode form) throws IOException;
    }

    private Field relation(String key, String title, boolean required, boolean clearable, Choices choices) {
        return new Field(key, title, (form, creating) -> {
            var rows = choices.load(form);
            if (rows.isEmpty() && creating && required) {
                throw new IllegalStateException("Сначала добавьте запись для поля «" + title + "».");
            }
            int option = valueChoice(title, rows.stream().map(Row::option).toList(),
                    creating && required, !creating && clearable);
            if (option == 0) {
                return null;
            }
            return option < 0 ? NullNode.instance : JSON.textNode(rows.get(option - 1).key());
        });
    }

    private Field link(String key, String title, Section section, boolean required) {
        return relation(key, title, required, !required, form -> rows(section, null));
    }

    private Field memberLink(String key, String title) {
        return relation(key, title, false, true,
                form -> rows(Section.MEMBERS, form.path("expeditionId").asText()).stream()
                        .filter(row -> !row.key().isBlank()).toList());
    }

    private int valueChoice(String title, List<String> options, boolean required, boolean clearable) throws IOException {
        out.println(title);
        showOptions(options);
        if (options.isEmpty()) {
            out.println("Нет доступных записей.");
        }
        if (!required) {
            out.println("Enter. Пропустить или оставить текущее значение");
        }
        if (clearable) {
            out.println("-. Очистить поле");
        }
        return choice(options.size(), !required, clearable, false);
    }

    private int menu(List<String> labels, String back) throws IOException {
        showOptions(labels);
        out.println("0. " + back);
        return choice(labels.size(), false, false, true);
    }

    private void showOptions(List<String> options) {
        for (int i = 0; i < options.size(); i++) {
            out.printf("%d. %s%n", i + 1, options.get(i));
        }
    }

    private int choice(int max, boolean allowBlank, boolean allowClear, boolean allowZero) throws IOException {
        int min = allowZero ? 0 : 1;
        while (true) {
            String entered = line("Выбор: ");
            if (allowBlank && entered.isBlank()) {
                return 0;
            }
            if (allowClear && entered.equals("-")) {
                return -1;
            }
            try {
                int value = Integer.parseInt(entered);
                if (value >= min && value <= max) {
                    return value;
                }
            } catch (NumberFormatException ex) {
                // Для неверного номера выводим ту же подсказку.
            }
            error.println("Введите номер из списка.");
        }
    }

    private String line(String prompt) throws IOException {
        out.print(prompt);
        out.flush();
        String entered;
        try {
            entered = input.readLine();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        if (entered == null) {
            throw new EndOfInput();
        }
        if (entered.strip().equalsIgnoreCase(":назад")) {
            throw new Back();
        }
        return entered.strip();
    }

    private void show(Section section, Object value) throws IOException {
        ObjectNode data = value instanceof ObjectNode node ? node : PlanningJson.object(PlanningJson.write(value));
        if (data.hasNonNull("id")) {
            showField("UUID", data.path("id"));
        }
        switch (section) {
            case USERS -> showField("Email", data.path("email"));
            case TRIPS -> {
                var members = new ArrayList<String>();
                data.path("members").forEach(member -> members.add(display(member.path("user").path("displayName"))
                        + " (" + display(member.path("role")) + ")"));
                out.println("Участники: " + (members.isEmpty() ? "—" : String.join(", ", members)));
            }
            case MEMBERS -> {
                showField("Email", data.path("user").path("email"));
                showField("Имя", data.path("user").path("displayName"));
                showField("Статус изменён", data.path("statusChangedAt"));
            }
            case ROUTES, EQUIPMENT, TASKS -> {
                showField("Поход", data.path("expeditionId"));
                if (section == Section.EQUIPMENT) {
                    showField("Предмет", data.path("equipmentItemId"));
                }
            }
            case VERSIONS -> {
                showField("Маршрут", data.path("routeId"));
                showField("Номер версии", data.path("versionNumber"));
                showField("Создана", data.path("createdAt"));
                showField("Длина, м", data.path("distanceM"));
                showField("Набор высоты, м", data.path("ascentM"));
                showField("Точки пути", data.path("path"));
                showField("Контрольные точки", data.path("controlPoints"));
            }
            case HISTORY -> {
                showField("Сущность", data.path("className"));
                showField("Операция", data.path("methodName"));
                showField("Автор", data.path("actor"));
                showField("Время", data.path("createdDate"));
                showField("Результат", data.path("status"));
                out.println(data.path("object").toPrettyString());
            }
            case STAGES, ITEMS -> { }
        }
        if (section != Section.HISTORY && section != Section.VERSIONS) {
            for (Field field : fields(section)) {
                showField(field.title(), data.path(field.key()));
            }
        }
    }

    private void showField(String title, JsonNode value) {
        out.println(title + ": " + display(value));
    }

    private static String display(JsonNode value) {
        return value.isMissingNode() || value.isNull() ? "—" : value.isValueNode() ? value.asText() : value.toString();
    }

    private void report(Exception ex) {
        if (ex instanceof IOException && !(ex instanceof JsonProcessingException)) {
            LOGGER.warn("Ошибка хранилища при выполнении операции в меню", ex);
        }
        if (ex instanceof JsonProcessingException json && json.getCause() instanceof IllegalArgumentException cause) {
            error.println("Ошибка: " + cause.getMessage());
        } else {
            error.println("Ошибка: " + ex.getMessage());
        }
    }
}

