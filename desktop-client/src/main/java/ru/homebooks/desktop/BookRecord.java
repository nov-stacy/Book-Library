package ru.homebooks.desktop;

import java.util.ArrayList;
import java.util.List;

final class BookRecord {
    final String id;
    String title;
    String author;
    String isbn;
    String collection;
    String status;
    String type;
    String location;
    boolean hasCover;

    BookRecord(String id, String title, String author, String isbn, String collection,
               String status, String type, String location, boolean hasCover) {
        this.id = id;
        this.title = title;
        this.author = author;
        this.isbn = isbn;
        this.collection = collection;
        this.status = status;
        this.type = type;
        this.location = location;
        this.hasCover = hasCover;
    }

    BookRecord copy() {
        return new BookRecord(id, title, author, isbn, collection, status, type, location, hasCover);
    }

    boolean sameData(BookRecord other) {
        return other != null
            && equal(title, other.title)
            && equal(author, other.author)
            && equal(isbn, other.isbn)
            && equal(collection, other.collection)
            && equal(status, other.status)
            && equal(type, other.type)
            && equal(location, other.location)
            && hasCover == other.hasCover;
    }

    List<String> missingFields() {
        List<String> missing = new ArrayList<>();
        if (blank(title)) missing.add("Название");
        if (blank(author)) missing.add("Автор");
        if (blank(collection)) missing.add("Коллекция");
        if (blank(status)) missing.add("Статус");
        if (blank(type)) missing.add("Тип");
        if (blank(location)) missing.add("Местонахождение");
        if (!hasCover) missing.add("Обложка");
        return missing;
    }

    int completeness() {
        return Math.round((7 - missingFields().size()) * 100f / 7f);
    }

    boolean matches(String query) {
        String value = query == null ? "" : query.trim().toLowerCase();
        if (value.isEmpty()) return true;
        return (title + " " + author + " " + isbn).toLowerCase().contains(value);
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static boolean equal(String left, String right) {
        return left == null ? right == null : left.equals(right);
    }
}
