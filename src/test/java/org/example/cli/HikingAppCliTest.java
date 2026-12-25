package org.example.cli;

import org.example.model.DailyStage;
import org.example.model.Route;
import org.example.model.RouteVersion;
import org.example.repository.PlanningJson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class HikingAppCliTest {
    @TempDir
    Path temp;

    private record Result(int status, String output, String errors) {
    }

    @Test
    void createsAndReadsAPlanThroughSeparateCliInvocations() throws IOException {
        var user = temp.resolve("пользователь с пробелами.json");
        Files.writeString(user, "\uFEFF{\"email\":\"anna@example.test\",\"displayName\":\"Анна\"}");
        assertEquals("Анна", PlanningJson.object(success("user", "create", "@" + user)).get("displayName").asText());
        String trip = PlanningJson.object(success("expedition", "draft", "anna@example.test",
                "Таганай", "2027-06-01", "2027-06-02")).get("id").asText();
        assertTrue(success("expedition", "list").contains("Таганай"));
        assertTrue(success("member", "list", trip).contains("LEADER"));

        Route route = PlanningJson.read(success("route", "create",
                "{\"expeditionId\":\"" + trip + "\",\"name\":\"Тропа\"}"), Route.class);
        var version = PlanningJson.read(success("route-version", "create", route.id().toString(), """
                {"path":[{"longitude":60.6,"latitude":56.8},{"longitude":60.62,"latitude":56.82}]}
                """), RouteVersion.class);
        var stage = PlanningJson.read(success("daily-stage", "create", """
                {"routeVersionId":"%s","dayNumber":1,"startOffsetM":0,"endOffsetM":600}
                """.formatted(version.id())), DailyStage.class);
        assertTrue(success("daily-stage", "update", stage.id().toString(), "{\"campsiteName\":\"Приют\"}")
                .contains("Приют"));

        success("daily-stage", "delete", stage.id().toString());
        assertEquals("[]", success("daily-stage", "list").strip());
        assertTrue(success("history", "list").contains("DailyStage"));
        var result = command("daily-stage", "get", stage.id().toString());
        assertEquals(2, result.status);
        assertTrue(result.errors.contains("Запись не найдена"));
    }

    @Test
    void reportsValidationAndStorageErrorsWithoutStackTrace() throws IOException {
        var malformed = command("user", "create", "{bad");
        assertEquals(2, malformed.status);
        assertTrue(malformed.errors.contains("Некорректный JSON"));

        var invalid = command("equipment-item", "create",
                "{\"name\":\"Палатка\",\"category\":\"Палатки\",\"weightGrams\":-10}");
        assertEquals(2, invalid.status);
        assertTrue(invalid.errors.contains("weightGrams"));
        assertFalse(invalid.errors.contains("at org.example"));
        assertEquals("", invalid.output);

        var missingField = command("expedition", "create",
                "{\"title\":\"Без статуса\",\"startDate\":\"2027-06-01\",\"endDate\":\"2027-06-02\",\"status\":null}");
        assertEquals(2, missingField.status);
        assertTrue(missingField.errors.contains("status"));
        assertTrue(command("user", "create").errors.contains("JSON"));

        var corrupt = temp.resolve("broken.xml");
        Files.writeString(corrupt, "<wrongRoot/>");
        var storage = run("--xml", corrupt.toString(), "user", "list");
        assertEquals(1, storage.status);
        assertTrue(storage.errors.contains("Ошибка хранилища"));
        assertEquals("", storage.output);
        assertEquals("<wrongRoot/>", Files.readString(corrupt));
    }

    @Test
    void validatesExclusiveBackendOptionsAndShowsHelpWithoutOpeningStorage() {
        var help = run("--help");
        assertEquals(0, help.status);
        assertTrue(help.output.contains("route-version create"));
        assertEquals(2, run("--csv", "x", "--xml", "y", "init").status);
        assertFalse(Files.exists(temp.resolve("cli.db")));
    }

    @Test
    void initializesCsvAndReadsSavedRecordOnNextInvocation() throws IOException {
        var file = temp.resolve("plan.csv");
        Result initialized = run("--csv", file.toString(), "init");
        assertEquals(0, initialized.status, initialized.errors);
        assertTrue(Files.isRegularFile(file));

        Result created = run("--csv", file.toString(), "user", "create",
                "{\"email\":\"anna@example.test\",\"displayName\":\"Анна\"}");
        assertEquals(0, created.status, created.errors);
        Result fetched = run("--csv", file.toString(), "user", "get", "anna@example.test");
        assertEquals(0, fetched.status, fetched.errors);
        assertEquals("Анна", PlanningJson.object(fetched.output).path("displayName").asText());
    }

    @Test
    void rejectsChangingMembersThroughExpeditionPatchAndCreatingAnEmptyRevision() throws IOException {
        success("user", "create", "{\"email\":\"anna@example.test\",\"displayName\":\"Анна\"}");
        String trip = PlanningJson.object(success("expedition", "draft", "anna@example.test",
                "Таганай", "2027-06-01", "2027-06-02")).get("id").asText();
        Result update = command("expedition", "update", trip, "{\"members\":[]}");
        assertEquals(2, update.status);
        assertTrue(update.errors.contains("используйте команды member"));
        assertTrue(success("member", "list", trip).contains("LEADER"));

        Result revision = command("route-version", "update", UUID.randomUUID().toString(), "{}");
        assertEquals(2, revision.status);
        assertTrue(revision.errors.contains("укажите path или controlPoints"));
    }

    @Test
    void menuRunsCrudAndReturnsToTheSameSectionAfterValidationError() throws IOException {
        Result result = menu(
                "99", "1",
                "3", "anna@example.test", "Анна",
                "2", "1",
                "4", "1", "2", "Анна Петрова", "1",
                "5", "1", "0",
                "0", "2",
                "3", "1", "Ошибочный поход", "2027-06-02", "2027-06-01",
                "3", "1", "Таганай", "не дата", "2027-06-01", "2027-06-02",
                "0", "9",
                "3", "1", "Проверить аптечку", "1",
                "2", "1",
                "4", "1", "3", "2", "1",
                "5", "1", "1",
                "1", "0", "10", "1", "2", "1", "0", "0");

        assertEquals(0, result.status);
        assertTrue(result.errors.contains("Введите номер из списка."));
        assertTrue(result.errors.contains("Дата окончания раньше даты начала"));
        assertTrue(result.errors.contains("Некорректный формат поля"));
        assertTrue(result.output.contains("Имя: Анна Петрова"));
        assertTrue(result.output.contains("Готовность: READY"));
        assertTrue(result.output.contains("Запись удалена."));
        assertTrue(result.output.contains("Записей пока нет."));
        assertTrue(result.output.contains("PreparationTask · delete"));
        assertTrue(result.output.contains("Операция: delete"));
        assertTrue(result.output.contains("Работа завершена."));
        assertFalse(result.errors.contains("at org.example"));

        assertEquals("Анна Петрова", PlanningJson.object(success("user", "get", "anna@example.test"))
                .path("displayName").asText());
        assertTrue(success("expedition", "list").contains("Таганай"));
        assertFalse(success("expedition", "list").contains("Ошибочный поход"));
        assertEquals("[]", success("preparation-task", "list").strip());
    }

    @Test
    void menuEditsRouteByCreatingANewVersionAndKeepingExistingStage() throws IOException {
        success("user", "create", "{\"email\":\"anna@example.test\",\"displayName\":\"Анна\"}");
        success("expedition", "draft", "anna@example.test", "Таганай", "2027-06-01", "2027-06-02");

        Result result = menu(
                "4", "3", "1", "Тропа", "0",
                "5", "3", "1", "60.6 91", "ошибка 56.8", "60.6 56.8 250", "",
                "60.62 56.82", "", "",
                "0", "6", "3", "1", "1", "0", "600", "1",
                "0", "5", "4", "1", "60.6 56.8 250", "60.63 56.83 350", "", "-",
                "0", "0");

        assertEquals(0, result.status, result.errors);
        assertTrue(result.errors.contains("Широта должна быть в диапазоне"));
        assertTrue(result.errors.contains("Координаты вводятся числами с точкой"));
        assertTrue(result.errors.contains("Нужно ввести хотя бы две точки"));
        assertTrue(result.output.contains("День 1 · версия №1"));
        assertTrue(result.output.contains("Создана новая версия маршрута."));
        var routes = PlanningJson.read(success("route", "list"), Route[].class);
        assertEquals(1, routes.length);
        Route current = routes[0];
        var currentVersion = PlanningJson.read(success("route-version", "get", current.currentVersionId().toString()),
                RouteVersion.class);
        var stages = PlanningJson.read(success("daily-stage", "list"), DailyStage[].class);
        assertEquals(2, currentVersion.versionNumber());
        assertEquals(1, stages.length);
        assertNotEquals(currentVersion.id(), stages[0].routeVersionId());
        var first = PlanningJson.read(success("route-version", "get", stages[0].routeVersionId().toString()),
                RouteVersion.class);
        assertEquals(0, first.ascentM().signum());
    }

    @Test
    void menuAssignsEquipmentToAMemberAndProtectsTheRelationship() throws IOException {
        success("user", "create", "{\"email\":\"anna@example.test\",\"displayName\":\"Анна\"}");
        success("user", "create", "{\"email\":\"boris@example.test\",\"displayName\":\"Борис\"}");
        String trip = PlanningJson.object(success("expedition", "draft", "anna@example.test",
                "Таганай", "2027-06-01", "2027-06-02")).get("id").asText();

        Result result = menu(
                "7", "3", "", "Палатка", "Палатки", "не число", "2200", "0",
                "3", "1", "3", "2", "2", "0",
                "8", "3", "1", "1", "2", "2",
                "4", "1", "3", "2", "1", "0",
                "3", "1", "5", "2", "1", "0",
                "8", "5", "1", "1", "0",
                "3", "1", "5", "2", "1", "0", "0");

        assertEquals(0, result.status);
        assertTrue(result.output.contains("Переносчик: boris@example.test"));
        assertTrue(result.output.contains("Доступность: AVAILABLE"));
        assertTrue(result.errors.contains("Заполните обязательное поле"));
        assertTrue(result.errors.contains("Некорректный формат поля"));
        assertTrue(result.errors.contains("Сначала переназначьте снаряжение и задачи участника"));
        assertFalse(success("member", "list", trip).contains("boris@example.test"));
        assertEquals("[]", success("expedition-equipment", "list").strip());
    }

    @Test
    void menuUpdatesMemberAndClearsAnOptionalWeightLimit() throws IOException {
        success("user", "create", "{\"email\":\"anna@example.test\",\"displayName\":\"Анна\"}");
        String trip = PlanningJson.object(success("expedition", "draft", "anna@example.test",
                "Таганай", "2027-06-01", "2027-06-02")).get("id").asText();

        Result result = menu("3", "1", "4", "1", "3", "1", "4", "8500", "1",
                "4", "1", "4", "-", "1", "0", "0");

        assertEquals(0, result.status, result.errors);
        assertEquals("", result.errors);
        assertTrue(result.output.contains("Максимальный вес, г: 8500"));
        var member = PlanningJson.object(success("member", "get", trip, "anna@example.test"));
        assertEquals("INVITED", member.path("status").asText());
        assertEquals("LEADER", member.path("role").asText());
        assertTrue(member.path("maxLoadGrams").isNull());
    }

    @Test
    void cancellingInputOrClosingTerminalDoesNotSaveAPartialRecord() {
        Result result = menu("1", "3", "anna@example.test", ":назад", "3", "second@example.test");
        assertEquals(0, result.status);
        assertEquals("", result.errors);
        assertTrue(result.output.contains("Работа завершена."));
        assertEquals("[]", success("user", "list").strip());
    }

    @Test
    void menuStillAcceptsInputWhenStorageReadFails() throws IOException {
        var file = temp.resolve("damaged.xml");
        Files.writeString(file, "<wrongRoot/>");

        Result result = run(new StringReader("1\n1\n0\n0\n"), "--xml", file.toString());

        assertEquals(0, result.status, result.errors);
        assertTrue(result.errors.contains("Ошибка чтения хранилища"));
        assertTrue(result.output.contains("Работа завершена."));
        assertEquals("<wrongRoot/>", Files.readString(file));
    }

    @Test
    void reportsBrokenInputStreamSeparatelyFromStorageFailure() {
        Reader input = new Reader() {
            @Override
            public int read(char[] buffer, int offset, int length) throws IOException {
                throw new IOException("Поток ввода закрыт");
            }

            @Override
            public void close() {
            }
        };

        Result result = run(input, "--db", temp.resolve("cli.db").toString());

        assertEquals(1, result.status);
        assertEquals("Ошибка ввода: Поток ввода закрыт", result.errors.strip());
    }

    @Test
    void acceptsCyrillicFromRedirectedUtf8Input() throws IOException, InterruptedException {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var terminal = temp.resolve("terminal.txt");
        var process = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                HikingAppCli.class.getName(), "--db", temp.resolve("cli.db").toString())
                .redirectErrorStream(true)
                .redirectOutput(terminal.toFile())
                .start();
        try {
            try (var input = process.getOutputStream()) {
                input.write("1\n3\nanna@example.test\nАнна\n0\n0\n".getBytes(StandardCharsets.UTF_8));
            }
            assertTrue(process.waitFor(15, TimeUnit.SECONDS));
            assertEquals(0, process.exitValue());
            assertEquals("Анна", PlanningJson.object(success("user", "get", "anna@example.test"))
                    .path("displayName").asText());
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    private Result menu(String... lines) {
        return run(new StringReader(String.join("\n", lines)),
                "--db", temp.resolve("cli.db").toString(), "--actor", "Анна");
    }

    private String success(String... args) {
        Result result = command(args);
        assertEquals(0, result.status, result.errors);
        return result.output;
    }

    private Result command(String... args) {
        var arguments = new ArrayList<>(List.of("--db", temp.resolve("cli.db").toString(), "--actor", "Анна"));
        arguments.addAll(List.of(args));
        return run(arguments.toArray(String[]::new));
    }

    private static Result run(String... args) {
        return run(new StringReader(""), args);
    }

    private static Result run(Reader input, String... args) {
        var output = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        try (var stdout = new PrintStream(output, true, StandardCharsets.UTF_8);
             var stderr = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            int code = HikingAppCli.run(args, input, stdout, stderr);
            return new Result(code, output.toString(StandardCharsets.UTF_8), errors.toString(StandardCharsets.UTF_8));
        }
    }
}

