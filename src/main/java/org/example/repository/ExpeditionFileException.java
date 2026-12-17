package org.example.repository;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;


//исключение при работе с файловыми хранилищами походов
public final class ExpeditionFileException extends IOException {

    private final Path filePath;

    //создаём исключение при обнаружении ошибки в данных
    public ExpeditionFileException(Path filePath, String message) {
        this(filePath, message, null);
    }

    //создаём исключение и сохраняем исходную причину ошибки
    public ExpeditionFileException(Path filePath, String message, Throwable cause) {
        super(message + " (" + filePath + ")", cause);
        this.filePath = Objects.requireNonNull(filePath, "filePath");
    }

    public Path getFilePath() {
        return filePath;
    }
}