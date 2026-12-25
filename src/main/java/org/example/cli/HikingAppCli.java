package org.example.cli;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mongodb.MongoException;
import com.mongodb.client.MongoClients;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.bson.codecs.configuration.CodecConfigurationException;
import org.example.Constants;
import org.example.config.DatabaseConfig;
import org.example.config.DatabasePlatform;
import org.example.config.DatabaseSettings;
import org.example.model.HistoryContent;
import org.example.model.Point;
import org.example.repository.EntityType;
import org.example.repository.JdbcConnectionFactory;
import org.example.repository.JdbcPlanningStore;
import org.example.repository.MongoHistoryRepository;
import org.example.repository.PlanningFileStore;
import org.example.repository.PlanningJson;
import org.example.repository.PlanningStore;
import org.example.service.PlanningService;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

import static org.example.repository.EntityType.*;

public final class HikingAppCli {
    private static final Logger LOGGER = LogManager.getLogger(HikingAppCli.class);
    private static final String HELP = """
            Использование: java -jar target/HikingappLabs-1.0-SNAPSHOT-cli.jar [настройки] [команда]

            Запуск без команды открывает интерактивное меню.

            Настройки хранилища:
              --db FILE           SQLite (по умолчанию data/hikingapp.db)
              --configured-db    JDBC из database.properties / hikingapp.database.config
              --csv FILE         Хранилище проекта в CSV
              --xml FILE         Хранилище проекта в XML
              --actor NAME       Имя автора для журнала изменений

            Команды:
              menu
              init
              expedition draft EMAIL TITLE START_ISO END_ISO
              ENTITY list
              ENTITY get ID
              ENTITY create JSON
              ENTITY update ID JSON
              ENTITY delete ID
              member list EXPEDITION_ID
              member get EXPEDITION_ID EMAIL
              member create EXPEDITION_ID EMAIL JSON
              member update EXPEDITION_ID EMAIL JSON
              member delete EXPEDITION_ID EMAIL
              route-version create ROUTE_ID JSON
              route-version update VERSION_ID JSON
              history list | get ID | mongo DATABASE

            ENTITY: user, expedition, route, route-version, daily-stage, equipment-item,
                    expedition-equipment, preparation-task. Для user ключом служит email.
            JSON: объект или @файл.json. update принимает только изменяемые поля.
            Для версии передайте path и при необходимости controlPoints.
            Точка: {"longitude":60.6,"latitude":56.8,"elevationM":250}
            """;

    public record VersionInput(List<Point> path, List<Point> controlPoints) {
    }

    private HikingAppCli() {
    }

    public static void main(String[] args) {
        int status = run(args, System.out, System.err);
        if (status != 0) {
            System.exit(status);
        }
    }

    public static int run(String[] args, PrintStream out, PrintStream error) {
        var console = System.console();
        Reader input = console != null && console.isTerminal()
                ? console.reader() : new InputStreamReader(System.in, StandardCharsets.UTF_8);
        return run(args, input, out, error);
    }

    static int run(String[] args, Reader input, PrintStream out, PrintStream error) {
        if (args.length == 1 && List.of("help", "--help", "-h").contains(args[0])) {
            out.print(HELP);
            return 0;
        }
        try {
            var arguments = new ArrayDeque<>(Arrays.asList(args));
            Options options = readOptions(arguments);
            String entity = arguments.isEmpty() ? "menu" : next(arguments, "команду");
            if (entity.equals("menu")) {
                end(arguments);
                var service = new PlanningService(openStore(options), options.actor());
                try {
                    new HikingMenu(service, input, out, error).run();
                } catch (IOException ex) {
                    error.println("Ошибка ввода: " + ex.getMessage());
                    LOGGER.warn("Ошибка чтения ввода CLI", ex);
                    return 1;
                }
                return 0;
            }
            if (entity.equals("init")) {
                end(arguments);
                openStore(options).write(session -> null);
                out.println("{\"status\":\"ok\"}");
                return 0;
            }

            String operation = next(arguments, "операцию");
            Command command = parse(entity, operation, arguments);
            end(arguments);
            var service = new PlanningService(openStore(options), options.actor());
            Object result = execute(service, entity, operation, command);
            out.println(PlanningJson.write(result));
            return 0;
        } catch (JsonProcessingException ex) {
            error.println("Некорректный JSON: " + ex.getOriginalMessage());
            return 2;
        } catch (IllegalArgumentException | IllegalStateException | NoSuchElementException | DateTimeException ex) {
            error.println("Ошибка: " + ex.getMessage());
            return 2;
        } catch (IOException | MongoException | CodecConfigurationException ex) {
            error.println("Ошибка хранилища: " + ex.getMessage());
            LOGGER.warn("Ошибка хранилища при выполнении команды", ex);
            return 1;
        } catch (RuntimeException ex) {
            error.println("Внутренняя ошибка CLI. Подробности в logs/hikingapp.log.");
            LOGGER.error("Непредвиденная ошибка CLI", ex);
            return 1;
        }
    }

    @FunctionalInterface
    private interface Command {
        Object run(PlanningService service) throws IOException;
    }

    static Object execute(PlanningService service, String entity, String operation, String... params)
            throws IOException {
        var arguments = new ArrayDeque<>(List.of(params));
        Command command = parse(entity, operation, arguments);
        end(arguments);
        return execute(service, entity, operation, command);
    }

    private static Object execute(PlanningService service, String entity, String operation, Command command)
            throws IOException {
        Object result = command.run(service);
        LOGGER.info("Команда выполнена: {} {}", entity, operation);
        return result;
    }

    private static Command parse(String entity, String operation, Deque<String> args) throws IOException {
        if ("member".equals(entity)) {
            return member(operation, args);
        }
        EntityType<?> type = EntityType.named(entity);
        if (type.equals(EXPEDITION) && operation.equals("draft")) {
            String email = next(args, "email автора");
            String title = next(args, "название похода");
            LocalDate start = LocalDate.parse(next(args, "дата начала"));
            LocalDate end = LocalDate.parse(next(args, "дата окончания"));
            return service -> service.createDraft(email, title, start, end);
        }
        if (type.equals(VERSION) && (operation.equals("create") || operation.equals("update"))) {
            UUID id = UUID.fromString(type.checkedKey(next(args, "UUID")));
            var input = payload(args, VersionInput.class);
            if (operation.equals("create")) {
                return service -> service.createVersion(id, input.path(), input.controlPoints());
            }
            if (input.path() == null && input.controlPoints() == null) {
                throw new IllegalArgumentException("Для новой версии укажите path или controlPoints");
            }
            return service -> service.reviseVersion(id, input.path(), input.controlPoints());
        }
        if (type.equals(HISTORY)) {
            return switch (operation) {
                case "list" -> service -> service.list(HISTORY);
                case "get" -> read(type, args);
                case "mongo" -> {
                    String database = next(args, "база MongoDB");
                    yield service -> java.util.Map.of("published", publishHistory(database, service.list(HISTORY)));
                }
                default -> throw new IllegalArgumentException("Для истории доступны list, get и mongo");
            };
        }
        return crud(type, operation, args);
    }

    private static <T> Command crud(EntityType<T> type, String operation, Deque<String> args) throws IOException {
        return switch (operation) {
            case "list" -> service -> service.list(type);
            case "get" -> read(type, args);
            case "delete" -> {
                String key = type.checkedKey(next(args, "идентификатор"));
                yield service -> service.delete(type, key);
            }
            case "create" -> {
                ObjectNode json = payload(args, ObjectNode.class);
                if (!type.equals(USER) && !json.hasNonNull("id")) {
                    json.put("id", UUID.randomUUID().toString());
                }
                if (type.equals(EXPEDITION)) {
                    requireNoMembers(json);
                    if (!json.has("status")) {
                        json.put("status", "DRAFT");
                    }
                    if (!json.has("approvalStatus")) {
                        json.put("approvalStatus", "NOT_APPROVED");
                    }
                    json.putArray("members");
                }
                T value = type.decode(json.toString());
                yield service -> service.create(type, value);
            }
            case "update" -> {
                String key = type.checkedKey(next(args, "идентификатор"));
                ObjectNode patch = payload(args, ObjectNode.class);
                if (type.equals(EXPEDITION)) {
                    requireNoMembers(patch);
                }
                yield service -> service.update(type, key, previous -> {
                    ObjectNode data = PlanningJson.object(PlanningJson.write(previous));
                    data.setAll(patch);
                    return type.decode(data.toString());
                });
            }
            default -> throw new IllegalArgumentException("Неизвестная операция: " + operation);
        };
    }

    private static <T> Command read(EntityType<T> type, Deque<String> args) {
        String key = type.checkedKey(next(args, "идентификатор"));
        return service -> service.get(type, key);
    }

    private static Command member(String operation, Deque<String> args) throws IOException {
        UUID expedition = UUID.fromString(EXPEDITION.checkedKey(next(args, "UUID похода")));
        if (operation.equals("list")) {
            return service -> service.members(expedition);
        }
        String email = USER.checkedKey(next(args, "email участника"));
        return switch (operation) {
            case "get" -> service -> service.member(expedition, email);
            case "create" -> {
                var value = payload(args, PlanningService.MemberInput.class);
                yield service -> service.createMember(expedition, email, value);
            }
            case "update" -> {
                var patch = payload(args, ObjectNode.class);
                yield service -> service.updateMember(expedition, email, previous -> {
                    ObjectNode data = PlanningJson.object(PlanningJson.write(previous));
                    data.setAll(patch);
                    return PlanningJson.read(data.toString(), PlanningService.MemberInput.class);
                });
            }
            case "delete" -> service -> service.deleteMember(expedition, email);
            default -> throw new IllegalArgumentException("Неизвестная операция: " + operation);
        };
    }

    private static void requireNoMembers(ObjectNode json) {
        if (json.has("members")) {
            throw new IllegalArgumentException("Для изменения списка участников используйте команды member");
        }
    }

    private static <T> T payload(Deque<String> args, Class<T> type) throws IOException {
        String json = next(args, "JSON или @файл");
        if (json.startsWith("@")) {
            json = Files.readString(Path.of(json.substring(1)));
            if (json.startsWith("\uFEFF")) {
                json = json.substring(1);
            }
        }
        T value = PlanningJson.read(json, type);
        if (value == null) {
            throw new IllegalArgumentException("Ожидался JSON-объект");
        }
        return value;
    }

    private enum Backend { SQLITE, CONFIG, CSV, XML }

    private record Options(Backend backend, Path path, String actor) {
    }

    private static Options readOptions(Deque<String> args) {
        Backend backend = null;
        Path path = Path.of("data", "hikingapp.db");
        String actor = null;
        while (!args.isEmpty() && args.peek().startsWith("--")) {
            String option = args.removeFirst();
            if (option.equals("--actor")) {
                actor = next(args, "имя автора");
                continue;
            }
            if (backend != null) {
                throw new IllegalArgumentException("Выберите одно хранилище");
            }
            backend = switch (option) {
                case "--db" -> Backend.SQLITE;
                case "--configured-db" -> Backend.CONFIG;
                case "--csv" -> Backend.CSV;
                case "--xml" -> Backend.XML;
                default -> throw new IllegalArgumentException("Неизвестная настройка: " + option);
            };
            if (backend != Backend.CONFIG) {
                path = Path.of(next(args, "путь к хранилищу"));
            }
        }
        return new Options(backend == null ? Backend.SQLITE : backend, path, actor);
    }

    private static PlanningStore openStore(Options options) throws IOException {
        return switch (options.backend()) {
            case CSV -> new PlanningFileStore(options.path(), PlanningFileStore.Format.CSV);
            case XML -> new PlanningFileStore(options.path(), PlanningFileStore.Format.XML);
            case CONFIG -> new JdbcPlanningStore(new JdbcConnectionFactory(DatabaseConfig.load()));
            case SQLITE -> {
                Path database = options.path().toAbsolutePath().normalize();
                Files.createDirectories(database.getParent());
                var settings = new DatabaseSettings(DatabasePlatform.SQLITE, "jdbc:sqlite:" + database, "", "");
                yield new JdbcPlanningStore(new JdbcConnectionFactory(settings));
            }
        };
    }

    private static int publishHistory(String database, List<HistoryContent> history) {
        String url = System.getenv().getOrDefault(Constants.MONGO_URI_ENV, Constants.DEFAULT_MONGO_URI);
        try (var client = MongoClients.create(url)) {
            var target = new MongoHistoryRepository(client.getDatabase(database));
            for (HistoryContent change : history) {
                target.publish(change);
            }
            return history.size();
        }
    }

    private static String next(Deque<String> args, String name) {
        String arg = args.pollFirst();
        if (arg == null || arg.isBlank()) {
            throw new IllegalArgumentException("Укажите " + name);
        }
        return arg;
    }

    private static void end(Deque<String> args) {
        if (!args.isEmpty()) {
            throw new IllegalArgumentException("Слишком много аргументов");
        }
    }
}

