package ru.homebooks.desktop;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class AndroidDeviceBridge {
    private static final String PACKAGE = "ru.homebooks.library";
    record Device(String serial, String name) {}
    record LibrarySnapshot(List<BookRecord> books, List<String> collections) {}

    private AndroidDeviceBridge() {}

    static Device detect() {
        Path adb = findAdb();
        if (adb == null) return null;
        try {
            Process process = new ProcessBuilder(adb.toString(), "devices", "-l")
                .redirectErrorStream(true)
                .start();
            if (!process.waitFor(Duration.ofSeconds(6).toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return null;
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            for (String line : output.split("\\R")) {
                if (!line.contains(" device ") && !line.endsWith("\tdevice")) continue;
                String serial = line.trim().split("\\s+", 2)[0];
                String model = valueAfter(line, "model:");
                return new Device(serial, model.isBlank() ? serial : model.replace('_', ' '));
            }
        } catch (IOException | InterruptedException ignored) {
            if (ignored instanceof InterruptedException) Thread.currentThread().interrupt();
        }
        return null;
    }

    static LibrarySnapshot loadLibrary(Device device) throws IOException {
        Path adb = findAdb();
        if (adb == null) throw new IOException("ADB не найден");
        Path sqlite = findExecutable("sqlite3");
        if (sqlite == null) throw new IOException("На компьютере не найден sqlite3");
        Path directory = Files.createTempDirectory("homebooks-readonly-");
        Path database = directory.resolve("library.db");
        try {
            Process copy = new ProcessBuilder(adb.toString(), "-s", device.serial(), "exec-out",
                "run-as", PACKAGE, "cat", "databases/library.db")
                .redirectOutput(database.toFile())
                .redirectErrorStream(false)
                .start();
            if (!copy.waitFor(Duration.ofSeconds(25).toMillis(), TimeUnit.MILLISECONDS)) {
                copy.destroyForcibly();
                throw new IOException("Телефон слишком долго отвечает");
            }
            String copyError = new String(copy.getErrorStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (copy.exitValue() != 0 || !Files.isRegularFile(database) || Files.size(database) < 512) {
                throw new IOException(copyError.isEmpty()
                    ? "Приложение на телефоне не разрешило чтение библиотеки"
                    : copyError);
            }
            String integrity = sqlite(sqlite, database, "PRAGMA quick_check;").trim();
            if (!"ok".equalsIgnoreCase(integrity)) throw new IOException("Копия базы не прошла проверку целостности");

            Set<String> covers = coverIds(adb, device);
            List<BookRecord> books = readBooks(sqlite(sqlite, database, bookQuery()), covers);
            List<String> collections = readSingleHexColumn(sqlite(sqlite, database,
                "SELECT hex(name) FROM collections ORDER BY name_key;"));
            return new LibrarySnapshot(Collections.unmodifiableList(books), Collections.unmodifiableList(collections));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Загрузка прервана", interrupted);
        } finally {
            Files.deleteIfExists(database);
            Files.deleteIfExists(directory);
        }
    }

    private static String bookQuery() {
        return "WITH links AS ("
            + "SELECT collection_id,isbn FROM collection_books UNION ALL "
            + "SELECT collection_id,isbn FROM collection_choices) "
            + "SELECT hex(b.isbn),hex(b.title),hex(b.author),hex(b.isbn_value),"
            + "hex(CASE WHEN COUNT(DISTINCT c.id)>1 THEN 'Выбрать коллекцию' ELSE COALESCE(MAX(c.name),'') END),"
            + "b.reading_status,hex(COALESCE(MAX(t.name),'')),b.location "
            + "FROM books b LEFT JOIN links l ON l.isbn=b.isbn "
            + "LEFT JOIN collections c ON c.id=l.collection_id "
            + "LEFT JOIN book_type_books tb ON tb.isbn=b.isbn "
            + "LEFT JOIN book_types t ON t.id=tb.type_id "
            + "GROUP BY b.isbn,b.title,b.author,b.isbn_value,b.reading_status,b.location "
            + "ORDER BY b.title COLLATE NOCASE;";
    }

    private static List<BookRecord> readBooks(String output, Set<String> covers) throws IOException {
        List<BookRecord> books = new ArrayList<>();
        for (String line : output.split("\\R")) {
            if (line.isBlank()) continue;
            String[] values = line.split("\\t", -1);
            if (values.length != 8) throw new IOException("Неожиданный формат строки библиотеки");
            String id = unhex(values[0]);
            books.add(new BookRecord(
                id,
                unhex(values[1]),
                unhex(values[2]),
                unhex(values[3]),
                unhex(values[4]),
                status(Integer.parseInt(values[5])),
                unhex(values[6]),
                location(Integer.parseInt(values[7])),
                covers.contains(id)
            ));
        }
        return books;
    }

    private static List<String> readSingleHexColumn(String output) throws IOException {
        List<String> values = new ArrayList<>();
        for (String line : output.split("\\R")) if (!line.isBlank()) values.add(unhex(line.trim()));
        return values;
    }

    private static Set<String> coverIds(Path adb, Device device) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(adb.toString(), "-s", device.serial(), "shell", "run-as", PACKAGE,
            "ls", "-1", "files/covers").redirectErrorStream(true).start();
        if (!process.waitFor(Duration.ofSeconds(10).toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            return Collections.emptySet();
        }
        if (process.exitValue() != 0) return Collections.emptySet();
        Set<String> ids = new HashSet<>();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        for (String line : output.split("\\R")) {
            String name = line.trim();
            if (name.endsWith(".jpg")) ids.add(name.substring(0, name.length() - 4));
        }
        return ids;
    }

    private static String sqlite(Path sqlite, Path database, String query) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(sqlite.toString(), "-readonly", "-separator", "\t",
            database.toString(), query).redirectErrorStream(true).start();
        CompletableFuture<byte[]> outputBytes = CompletableFuture.supplyAsync(() -> {
            try {
                return process.getInputStream().readAllBytes();
            } catch (IOException failure) {
                throw new RuntimeException(failure);
            }
        });
        if (!process.waitFor(Duration.ofSeconds(20).toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            throw new IOException("SQLite слишком долго читает библиотеку");
        }
        byte[] bytes;
        try {
            bytes = outputBytes.join();
        } catch (RuntimeException failure) {
            throw new IOException("Не удалось прочитать ответ SQLite", failure);
        }
        String output = new String(bytes, StandardCharsets.UTF_8);
        if (process.exitValue() != 0) throw new IOException(output.trim());
        return output;
    }

    private static String unhex(String value) throws IOException {
        if ((value.length() & 1) != 0) throw new IOException("Повреждённая строка в библиотеке");
        byte[] bytes = new byte[value.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            int high = Character.digit(value.charAt(index * 2), 16);
            int low = Character.digit(value.charAt(index * 2 + 1), 16);
            if (high < 0 || low < 0) throw new IOException("Повреждённая строка в библиотеке");
            bytes[index] = (byte) ((high << 4) | low);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static String status(int value) {
        return switch (value) {
            case 1 -> "Хочу прочитать";
            case 2 -> "Читаю";
            case 3 -> "Прочитано";
            default -> "";
        };
    }

    private static String location(int value) {
        return switch (value) {
            case 1 -> "У меня";
            case 2 -> "У родителей";
            default -> "";
        };
    }

    private static Path findAdb() {
        List<Path> candidates = new ArrayList<>();
        addFromEnvironment(candidates, "ANDROID_HOME");
        addFromEnvironment(candidates, "ANDROID_SDK_ROOT");
        String executable = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "adb.exe" : "adb";
        candidates.add(Path.of(System.getProperty("user.home"), "Library", "Android", "sdk", "platform-tools", executable));
        candidates.add(Path.of(System.getProperty("user.home"), "Android", "Sdk", "platform-tools", executable));
        for (Path candidate : candidates) if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) return candidate;
        return findOnPath(executable);
    }

    private static void addFromEnvironment(List<Path> candidates, String variable) {
        String root = System.getenv(variable);
        if (root != null && !root.isBlank()) candidates.add(Path.of(root, "platform-tools", platformExecutable()));
    }

    private static Path findOnPath(String executable) {
        String value = System.getenv("PATH");
        if (value == null) return null;
        for (String item : value.split(java.io.File.pathSeparator)) {
            Path candidate = Path.of(item, executable);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) return candidate;
        }
        return null;
    }

    private static Path findExecutable(String executable) {
        Path onPath = findOnPath(executable);
        if (onPath != null) return onPath;
        Path system = Path.of("/usr/bin", executable);
        return Files.isRegularFile(system) && Files.isExecutable(system) ? system : null;
    }

    private static String platformExecutable() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "adb.exe" : "adb";
    }

    private static String valueAfter(String line, String marker) {
        int start = line.indexOf(marker);
        if (start < 0) return "";
        String tail = line.substring(start + marker.length());
        int end = tail.indexOf(' ');
        return end < 0 ? tail.trim() : tail.substring(0, end).trim();
    }
}
