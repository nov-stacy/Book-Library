package ru.homebooks.desktop;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

final class LibraryRepository {
    private final List<String> collections = new ArrayList<>(Arrays.asList(
        "Любимые", "Творческая полка", "Рабочая полка", "Программирование",
        "Дизайн и искусство", "Warcraft", "Средиземье", "Домашний уют",
        "Рукоделие", "Рисование", "Фотография", "Кулинария", "Путешествия",
        "История", "Наука", "Фантастика", "Фэнтези", "Классика",
        "Современная проза", "Детективы", "Комиксы", "Манга", "Артбуки",
        "Настольные игры", "Игровые миры", "Учебные", "Справочники",
        "Подарочные издания", "Редкие книги", "На даче", "У родителей"
    ));
    private final List<BookRecord> books = new ArrayList<>();
    private final Map<String, BookRecord> syncedBooks = new HashMap<>();
    private final Deque<List<BookRecord>> undoHistory = new ArrayDeque<>();

    LibraryRepository() {
        books.add(new BookRecord("1", "Перспектива без ошибок", "Ким Дон Хо", "9785042296574", "", "Читаю", "Рисование", "У меня", true));
        books.add(new BookRecord("2", "Искусство цвета", "Иоханнес Иттен", "", "", "Хочу прочитать", "Искусство", "У меня", true));
        books.add(new BookRecord("3", "Дюна", "Фрэнк Герберт", "9785171121556", "Любимые", "Прочитано", "Художественная", "У меня", true));
        books.add(new BookRecord("4", "Чистый код", "Роберт Мартин", "9785446109609", "", "Читаю", "Программирование", "У меня", false));
        books.add(new BookRecord("5", "Хоббит", "Дж. Р. Р. Толкин", "", "Средиземье", "Прочитано", "Художественная", "У родителей", true));
        books.add(new BookRecord("6", "Кради как художник", "Остин Клеон", "9785000577134", "Творческая полка", "Прочитано", "Искусство", "У меня", true));
        books.add(new BookRecord("7", "Маленькие женщины", "", "", "", "Хочу прочитать", "Художественная", "У меня", true));
        books.add(new BookRecord("8", "Дизайн привычных вещей", "Дональд Норман", "9785001001775", "Рабочая полка", "", "", "У меня", false));
        books.add(new BookRecord("9", "World of Warcraft. Хроники", "Крис Метцен", "9785040893324", "", "", "Артбуки", "У меня", true));
        books.add(new BookRecord("10", "Цветы из ткани", "Елена Шилкова", "", "Рукоделие", "", "Рукоделие", "", true));
        books.add(new BookRecord("11", "Анатомия для художников", "Сара Симблет", "9785907120808", "", "Хочу прочитать", "Рисование", "У меня", true));
        books.add(new BookRecord("12", "Скетчинг маркерами", "Анна Расторгуева", "9785001173670", "", "Читаю", "", "У меня", true));
        markSynced();
    }

    List<BookRecord> books() {
        return Collections.unmodifiableList(books);
    }

    List<String> collections() {
        return Collections.unmodifiableList(collections);
    }

    void replaceFromPhone(List<BookRecord> loadedBooks, List<String> loadedCollections) {
        books.clear();
        for (BookRecord book : loadedBooks) books.add(book.copy());
        collections.clear();
        collections.addAll(loadedCollections);
        markSynced();
    }

    void assignCollection(List<BookRecord> selected, String collection) {
        if (collection == null || collection.trim().isEmpty()) {
            throw new IllegalArgumentException("Выберите коллекцию");
        }
        boolean changesAnything = selected.stream().anyMatch(book -> !collection.equals(book.collection));
        if (!changesAnything) return;
        checkpoint();
        for (BookRecord book : selected) book.collection = collection;
    }

    void updateBook(BookRecord target, String title, String author, String isbn, String collection,
                    String status, String type, String location, boolean hasCover) {
        BookRecord edited = new BookRecord(target.id, title, author, isbn, collection, status, type, location, hasCover);
        if (target.sameData(edited)) return;
        checkpoint();
        target.title = title;
        target.author = author;
        target.isbn = isbn;
        target.collection = collection;
        target.status = status;
        target.type = type;
        target.location = location;
        target.hasCover = hasCover;
    }

    int pendingCount() {
        int count = 0;
        for (BookRecord book : books) {
            if (!book.sameData(syncedBooks.get(book.id))) count++;
        }
        return count;
    }

    List<BookRecord> changedBooks() {
        List<BookRecord> changed = new ArrayList<>();
        for (BookRecord book : books) {
            if (!book.sameData(syncedBooks.get(book.id))) changed.add(book);
        }
        return changed;
    }

    boolean canUndo() {
        return !undoHistory.isEmpty();
    }

    void undo() {
        if (undoHistory.isEmpty()) return;
        restore(undoHistory.pop());
    }

    void discardChanges() {
        restore(new ArrayList<>(syncedBooks.values()));
        undoHistory.clear();
    }

    void markSynced() {
        syncedBooks.clear();
        for (BookRecord book : books) syncedBooks.put(book.id, book.copy());
        undoHistory.clear();
    }

    private void checkpoint() {
        List<BookRecord> snapshot = new ArrayList<>();
        for (BookRecord book : books) snapshot.add(book.copy());
        undoHistory.push(snapshot);
    }

    private void restore(List<BookRecord> snapshot) {
        Map<String, BookRecord> values = new HashMap<>();
        for (BookRecord book : snapshot) values.put(book.id, book);
        for (BookRecord target : books) {
            BookRecord source = values.get(target.id);
            if (source == null) continue;
            target.title = source.title;
            target.author = source.author;
            target.isbn = source.isbn;
            target.collection = source.collection;
            target.status = source.status;
            target.type = source.type;
            target.location = source.location;
            target.hasCover = source.hasCover;
        }
    }

    long unassignedCount() {
        return books.stream().filter(book -> book.collection == null || book.collection.isBlank()).count();
    }

    long incompleteCount() {
        return books.stream().filter(book -> !book.missingFields().isEmpty()).count();
    }
}
