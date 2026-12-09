package ru.homebooks.library;

/** Physical publication type, independent of the configurable subject catalogue (BookType). */
public enum BookKind {
    BOOK(0,"Книга","Книги","book-open"),
    MAGAZINE(1,"Журнал","Журналы","document"),
    ZINE(2,"Зин","Зины","copy"),
    COLORING_BOOK(3,"Раскраска","Раскраски","palette"),
    SKETCHBOOK(4,"Скетчбук","Скетчбуки","pencil");

    public final int id;
    public final String label, plural, icon;
    BookKind(int id,String label,String plural,String icon){
        this.id=id;this.label=label;this.plural=plural;this.icon=icon;
    }
    public static BookKind fromId(int id){
        for(BookKind kind:values())if(kind.id==id)return kind;
        throw new IllegalArgumentException("Неизвестный тип книги");
    }
    static BookKind fromLabel(String value){
        for(BookKind kind:values())if(kind.label.equalsIgnoreCase(value)||kind.name().equalsIgnoreCase(value))return kind;
        throw new IllegalArgumentException("Неизвестный тип книги");
    }
}
