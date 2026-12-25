package org.example;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.ConsoleAppender;
import org.apache.logging.log4j.core.appender.RollingFileAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HikingAppClientTest {
    /*
     проверем что логгер подключён к консоли и к файлу с ротацией
     assertInstanceOf сверяет тип каждого аппендера.
     */
    @Test
    void configuresConsoleAndFileLogging() {
        var context = (LoggerContext) LogManager.getContext(false);
        var appenders = context.getConfiguration().getRootLogger().getAppenders();

        assertInstanceOf(ConsoleAppender.class, appenders.get("CONSOLE"));
        assertInstanceOf(RollingFileAppender.class, appenders.get("FILE"));
    }
    /*
    запускаем приложение во временной папке и ищем HikingApp started в консольном выводе и в новом журнале
    временная папка исключает совпадение со старой записью
     */
    @Test
    void writesStartupMessageToConsoleAndFile(@TempDir Path tempDir)
            throws IOException, InterruptedException {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Path consoleFile = tempDir.resolve("console.txt");
        Path logFile = tempDir.resolve("logs").resolve("hikingapp.log");
        String expectedMessage = "HikingApp started";

        Process process = new ProcessBuilder(
                java, "-cp", System.getProperty("java.class.path"), HikingAppClient.class.getName()
        )
                .directory(tempDir.toFile())
                .redirectErrorStream(true)
                .redirectOutput(consoleFile.toFile())
                .start();

        try {
            assertTrue(process.waitFor(15, TimeUnit.SECONDS), "Приложение не завершилось за 15 секунд");

            String consoleOutput = Files.readString(consoleFile);
            assertEquals(0, process.exitValue(), consoleOutput);
            assertTrue(consoleOutput.contains(expectedMessage), "Сообщение отсутствует в консольном выводе");

            assertTrue(Files.isRegularFile(logFile), "Файл журнала не создан");
            assertTrue(Files.readString(logFile).contains(expectedMessage), "Сообщение отсутствует в журнале");
        } finally {
            process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid-uri", "mongodb://127.0.0.1:1/?serverSelectionTimeoutMS=200"})
    void handlesFailedHistoryDemoInProcess(String mongoUri, @TempDir Path tempDir)
            throws IOException, InterruptedException {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Path consoleFile = tempDir.resolve("console.txt");
        var builder = new ProcessBuilder(java, "-Dfile.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                "-cp", System.getProperty("java.class.path"), HikingAppClient.class.getName(), "--demo-history")
                .directory(tempDir.toFile())
                .redirectErrorStream(true)
                .redirectOutput(consoleFile.toFile());
        builder.environment().put(Constants.MONGO_URI_ENV, mongoUri);

        Process process = builder.start();
        try {
            assertTrue(process.waitFor(15, TimeUnit.SECONDS));
            String output = Files.readString(consoleFile);
            assertEquals(0, process.exitValue(), output);
            assertTrue(output.contains("MongoDB history demo"), output);
            assertFalse(output.contains("Exception in thread"), output);
        } finally {
            process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
        }
    }
}
