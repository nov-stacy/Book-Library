package ru.homebooks.library;

public enum BookLanguage {
    RUSSIAN(1, "Русский"),
    ENGLISH(2, "Английский"),
    FRENCH(3, "Французский"),
    UNSPECIFIED(0, "Не указан");

    public final int id;
    public final String label;

    BookLanguage(int id, String label) {
        this.id = id;
        this.label = label;
    }

    static BookLanguage fromId(int id) {
        for (BookLanguage language : values()) if (language.id == id) return language;
        throw new IllegalArgumentException("Неизвестный язык книги");
    }

    static BookLanguage fromLabel(String value) {
        String label = value.trim();
        if (label.isEmpty()) return UNSPECIFIED;
        for (BookLanguage language : values()) {
            if (language.label.equalsIgnoreCase(label) || language.name().equalsIgnoreCase(label)) return language;
        }
        throw new IllegalArgumentException("Неизвестный язык книги");
    }
}
