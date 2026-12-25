package org.example.repository;

import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlText;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.CSVWriter;
import com.opencsv.RFC4180ParserBuilder;
import com.opencsv.exceptions.CsvValidationException;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;

public final class PlanningFileStore implements PlanningStore {
    public enum Format { CSV, XML }

    private static final String[] HEADER = {"entity", "snapshot"};
    private static final XmlMapper XML = new XmlMapper();
    private static final Object JVM_LOCK = new Object();
    private final Path file;
    private final Format format;

    public PlanningFileStore(Path file, Format format) {
        this.file = file.toAbsolutePath().normalize();
        this.format = java.util.Objects.requireNonNull(format, "format");
    }

    @Override
    public <T> T read(Work<T> work) throws IOException {
        return work.run(load());
    }

    @Override
    public <T> T write(Work<T> work) throws IOException {
        synchronized (JVM_LOCK) {
            try {
                Files.createDirectories(file.getParent());
                Path lockFile = file.resolveSibling(file.getFileName() + ".lock");
                try (var channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                     var lock = channel.lock()) {
                    PlanningRows rows = load();
                    T result = work.run(rows);
                    save(rows);
                    return result;
                }
            } catch (IOException ex) {
                throw new IOException("Ошибка записи хранилища " + file + ": " + ex.getMessage(), ex);
            }
        }
    }

    private PlanningRows load() throws IOException {
        try {
            var result = new PlanningRows();
            if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
                return result;
            }
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Ожидался обычный файл");
            }
            switch (format) {
                case CSV -> readCsv(result);
                case XML -> readXml(result);
            }
            return result;
        } catch (IOException ex) {
            throw new IOException("Ошибка чтения хранилища " + file + ": " + ex.getMessage(), ex);
        }
    }

    private void readCsv(PlanningRows rows) throws IOException {
        try (var reader = new CSVReaderBuilder(Files.newBufferedReader(file))
                .withCSVParser(new RFC4180ParserBuilder().build())
                .withKeepCarriageReturn(true)
                .build()) {
            if (!Arrays.equals(HEADER, reader.readNext())) {
                throw new IOException("Некорректный заголовок CSV");
            }
            String[] entry;
            while ((entry = reader.readNext()) != null) {
                if (entry.length != HEADER.length) {
                    throw new IOException("Некорректное количество столбцов CSV в строке " + reader.getLinesRead());
                }
                rows.load(new PlanningRows.Row(entry[0], entry[1]));
            }
        } catch (CsvValidationException ex) {
            throw new IOException("Некорректная запись CSV", ex);
        }
    }

    private void readXml(PlanningRows rows) throws IOException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try (var source = Files.newBufferedReader(file)) {
            var stream = factory.createXMLStreamReader(source);
            try {
                if (stream.nextTag() != XMLStreamConstants.START_ELEMENT
                        || !"hikingPlan".equals(stream.getLocalName())) {
                    throw new IOException("Некорректный корневой элемент XML");
                }
                Document document = XML.readValue(stream, Document.class);
                while (stream.hasNext()) {
                    if (stream.next() == XMLStreamConstants.START_ELEMENT) {
                        throw new IOException("Лишние данные после hikingPlan");
                    }
                }
                for (Entry entry : document.entries) {
                    rows.load(new PlanningRows.Row(entry.type, entry.payload));
                }
            } finally {
                stream.close();
            }
        } catch (XMLStreamException ex) {
            throw new IOException("Некорректный XML", ex);
        }
    }

    private void save(PlanningRows rows) throws IOException {
        Path temp = Files.createTempFile(file.getParent(), "hiking-plan-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(temp)) {
                switch (format) {
                    case CSV -> {
                        try (var csv = new CSVWriter(writer)) {
                            csv.writeNext(HEADER, true);
                            for (PlanningRows.Row row : rows.rows()) {
                                csv.writeNext(new String[]{row.type(), row.payload()}, true);
                            }
                            if (csv.checkError()) {
                                throw new IOException("Ошибка записи CSV", csv.getException());
                            }
                        }
                    }
                    case XML -> {
                        var document = new Document();
                        document.entries = rows.rows().stream()
                                .map(row -> new Entry(row.type(), row.payload())).toList();
                        XML.writeValue(writer, document);
                    }
                }
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    @JacksonXmlRootElement(localName = "hikingPlan")
    static final class Document {
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "entry")
        public List<Entry> entries = List.of();
    }

    static final class Entry {
        @JacksonXmlProperty(isAttribute = true, localName = "entity")
        public String type;
        @JacksonXmlText
        public String payload;

        Entry() {
        }

        Entry(String type, String payload) {
            this.type = type;
            this.payload = payload;
        }
    }
}

