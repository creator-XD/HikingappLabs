package org.example.repository;

import org.example.model.Expedition;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.nio.file.NoSuchFileException;
//общая реализация CRUD для файловых хранилищ
public abstract class AbstractExpeditionFileRepository implements ExpeditionFileRepository {

    private static final Object FILE_LOCK = new Object();
    private final Path file;

    protected AbstractExpeditionFileRepository(Path file) {
        this.file = Objects.requireNonNull(file, "file")
                .toAbsolutePath().normalize();
    }

    //чтение и запись зависят от формата файла
    protected abstract List<Expedition> readFile(Path source) throws IOException;

    protected abstract void writeFile(Path target, Collection<Expedition> expeditions)
            throws IOException;

    //создаём файл если он ещё не существует
    @Override
    public final void initDataSource() throws IOException {
        synchronized (FILE_LOCK) {
            try {
                if (Files.exists(file)) {
                    if (!Files.isRegularFile(file)) {
                        throw new ExpeditionFileException(
                                file, "Путь к хранилищу не является обычным файлом");
                    }
                    return;
                }

                Files.createDirectories(file.getParent());
                writeAll(List.of());
            } catch (ExpeditionFileException ex) {
                throw ex;
            } catch (IOException ex) {
                throw new ExpeditionFileException(
                        file, "Ошибка инициализации хранилища походов", ex);
            }
        }
    }

    //добавляем поход и проверяем что UUID ещё не используется
    @Override
    public final void create(Expedition expedition) throws IOException {
        Objects.requireNonNull(expedition, "expedition");

        synchronized (FILE_LOCK) {
            Map<UUID, Expedition> expeditions = readAll();

            if (expeditions.putIfAbsent(expedition.getId(), expedition) != null) {
                throw new IllegalStateException("Поход с таким UUID уже существует");
            }

            writeAll(expeditions.values());
        }
    }

    //возвращаем поход по UUID
    @Override
    public final Optional<Expedition> findById(UUID id) throws IOException {
        Objects.requireNonNull(id, "id");
        return Optional.ofNullable(readAll().get(id));
    }

    //возвращаем список всех походов
    @Override
    public final List<Expedition> findAll() throws IOException {
        return List.copyOf(readAll().values());
    }
    //загружаем походы и проверяем ожидаемое количество записей
    @Override
    public final List<Expedition> loadFile(int expectedCount) throws IOException {
        if (expectedCount < 0) {
            throw new IllegalArgumentException(
                    "Ожидаемое количество походов не может быть отрицательным");
        }

        List<Expedition> expeditions = findAll();

        if (expeditions.size() != expectedCount) {
            throw new ExpeditionFileException(
                    file, "Некорректное количество походов: ожидалось "
                    + expectedCount + ", получено " + expeditions.size());
        }

        return expeditions;
    }

    //заменяем поход с указанным UUID
    @Override
    public final boolean update(Expedition expedition) throws IOException {
        Objects.requireNonNull(expedition, "expedition");

        synchronized (FILE_LOCK) {
            Map<UUID, Expedition> expeditions = readAll();

            if (expeditions.replace(expedition.getId(), expedition) == null) {
                return false;
            }

            writeAll(expeditions.values());
            return true;
        }
    }

    //удаляем поход по UUID
    @Override
    public final boolean deleteById(UUID id) throws IOException {
        Objects.requireNonNull(id, "id");

        synchronized (FILE_LOCK) {
            Map<UUID, Expedition> expeditions = readAll();

            if (expeditions.remove(id) == null) {
                return false;
            }

            writeAll(expeditions.values());
            return true;
        }
    }

    //читаем походы и формируем карту по UUID
    private Map<UUID, Expedition> readAll() throws IOException {
        synchronized (FILE_LOCK) {
            Map<UUID, Expedition> expeditions = new LinkedHashMap<>();

            try {
                for (Expedition expedition : readFile(file)) {
                    if (expeditions.putIfAbsent(expedition.getId(), expedition) != null) {
                        throw new ExpeditionFileException(
                                file, "Повторяющийся UUID похода в файле");
                    }
                }

                return expeditions;
            } catch (ExpeditionFileException ex) {
                throw ex;
            } catch (NoSuchFileException ex) {
                throw new ExpeditionFileException(file, "Файл походов не найден", ex);
            } catch (IOException ex) {
                throw new ExpeditionFileException(
                        file, "Ошибка чтения файла походов: " + ex.getMessage(), ex);
            }
        }
    }

    //сохраняем записи во временный файл и заменяем основной
    private void writeAll(Collection<Expedition> expeditions) throws IOException {
        Path tempFile = null;
        Throwable failure = null;

        try {
            tempFile = Files.createTempFile(file.getParent(), "expeditions-", ".tmp");
            writeFile(tempFile, expeditions);

            try {
                Files.move(tempFile, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tempFile, file, StandardCopyOption.REPLACE_EXISTING);
            }

            //после перемещения временного файла больше нет
            tempFile = null;
        } catch (IOException ex) {
            ExpeditionFileException error = new ExpeditionFileException(
                    file, "Ошибка записи файла походов", ex);
            failure = error;
            throw error;
        } catch (RuntimeException | Error ex) {
            failure = ex;
            throw ex;
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ex) {
                    if (failure != null) {
                        //сохраняем дополнительную ошибку, чтобы не потерять основную
                        failure.addSuppressed(ex);
                    } else {
                        throw new ExpeditionFileException(
                                file, "Ошибка удаления временного файла", ex);
                    }
                }
            }
        }
    }
}