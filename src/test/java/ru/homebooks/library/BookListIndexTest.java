package ru.homebooks.library;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class BookListIndexTest {
    private final Book first = new Book(Book.newLocalId(), "9780306406157", "Альфа", "Первый автор", 1,
        ReadingStatus.READ, BookLocation.HOME, "2025-01-01");
    private final Book second = new Book(Book.newLocalId(), "", "Бета", "Второй автор", 2,
        ReadingStatus.READING, BookLocation.HOME, "");
    private final Book third = new Book(Book.newLocalId(), "", "Гамма", "", 3,
        ReadingStatus.NONE, BookLocation.HOME, "");
    private final BookType type = new BookType(42, "Тип", "tag", 1, Collections.singletonList(first.id));

    private BookListIndex index() {
        BookSeries series = new BookSeries(5, "Серия", BookSeries.BOOKS, 3, Collections.emptyList());
        return new BookListIndex(Arrays.asList(third, first, second), Collections.singletonMap(first.id, type),
            Collections.singletonMap(first.id, series),
            Collections.singletonMap(first.id, new BookSeries.Member(first.id, "2", "", "")));
    }
    private BookListIndex.Query query(String text, ReadingStatus status, Long type, boolean noCover,
                                      boolean noCollection, boolean noType) {
        return new BookListIndex.Query(text, status, type == null ? Collections.emptySet() : Collections.singleton(type), noCover, noCollection, noType,
            Collections.singleton(second.id), Collections.singleton(third.id));
    }

    @Test public void searchesTitleAuthorIsbnAndSeriesWithoutChangingOrdering() {
        BookListIndex index = index();
        assertEquals(Collections.singletonList(first), index.filter(query("АЛЬФА", null, null, false, false, false), BookSort.NEWEST));
        assertEquals(Collections.singletonList(first), index.filter(query("9780306406157", null, null, false, false, false), BookSort.NEWEST));
        assertEquals(Collections.singletonList(second), index.filter(query("второй автор", null, null, false, false, false), BookSort.NEWEST));
        assertEquals(Collections.singletonList(first), index.filter(query("серия · книга 2", null, null, false, false, false), BookSort.TITLE_ASC));
    }

    @Test public void combinesIndependentFiltersAndKeepsUnknownAuthorsLast() {
        BookListIndex index = index();
        assertEquals(Collections.singletonList(first), index.filter(query("", ReadingStatus.READ, 42L, true, true, false), BookSort.TITLE_ASC));
        assertEquals(Collections.singletonList(second), index.filter(query("", null, null, false, true, true), BookSort.NEWEST));
        assertTrue(index.filter(query("", ReadingStatus.READ, null, false, false, true), BookSort.NEWEST).isEmpty());
        assertEquals(Arrays.asList(first, second, third), index.filter(query("", null, null, false, false, false), BookSort.AUTHOR_DESC));
    }

    @Test public void coverChangesUseTheNewQueryEvenWhenMetadataIsUnchanged() {
        BookListIndex index = index();
        Set<String> covers = new HashSet<>();
        BookListIndex.Query before = new BookListIndex.Query("", null, null, true, false, false, covers, Collections.emptySet());
        covers.add(first.id);
        assertEquals(3, index.filter(before, BookSort.TITLE_ASC).size());
        BookListIndex.Query after = new BookListIndex.Query("", null, null, true, false, false, covers, Collections.emptySet());
        assertEquals(Arrays.asList(second, third), index.filter(after, BookSort.TITLE_ASC));
    }

    @Test public void repeatedQueriesDoNotMutatePreviousResults() {
        BookListIndex index = index();
        List<Book> all = index.filter(query("", null, null, false, false, false), BookSort.TITLE_ASC);
        assertEquals(Collections.singletonList(second), index.filter(query("Бета", null, null, false, false, false), BookSort.TITLE_ASC));
        assertEquals(Arrays.asList(first, second, third), all);
        assertEquals(Arrays.asList(third, second, first), index.filter(query("", null, null, false, false, false), BookSort.NEWEST));
    }

    @Test public void multipleTypesAreCombinedWithOrAndCanIncludeUntypedBooks() {
        BookType otherType = new BookType(7, "Другой", "tag", 2, Collections.singletonList(second.id));
        Map<String, BookType> types = new HashMap<>();
        types.put(first.id, type); types.put(second.id, otherType);
        BookListIndex index = new BookListIndex(Arrays.asList(third, first, second), types,
            Collections.emptyMap(), Collections.emptyMap());
        Set<Long> selectedTypes = new HashSet<>(Arrays.asList(42L, 7L));
        BookListIndex.Query typed = new BookListIndex.Query("", null, selectedTypes, false, false, false,
            Collections.emptySet(), Collections.emptySet());
        assertEquals(Arrays.asList(first, second), index.filter(typed, BookSort.TITLE_ASC));
        selectedTypes.clear();
        assertEquals(Arrays.asList(first, second), index.filter(typed, BookSort.TITLE_ASC));
        BookListIndex.Query withUntyped = new BookListIndex.Query("", null, Collections.singleton(42L),
            false, false, true, Collections.emptySet(), Collections.emptySet());
        assertEquals(Arrays.asList(first, third), index.filter(withUntyped, BookSort.TITLE_ASC));
        BookListIndex.Query onlyUntyped = new BookListIndex.Query("", null, Collections.emptySet(),
            false, false, true, Collections.emptySet(), Collections.emptySet());
        assertEquals(Collections.singletonList(third), index.filter(onlyUntyped, BookSort.TITLE_ASC));
        BookListIndex.Query all = new BookListIndex.Query("", null, Collections.emptySet(),
            false, false, false, Collections.emptySet(), Collections.emptySet());
        assertEquals(Arrays.asList(first, second, third), index.filter(all, BookSort.TITLE_ASC));
    }

    @Test public void selectedLanguagesIncludeUnspecifiedBooksAndCombineWithStatus() {
        Book russian = new Book(first.id, first.isbn, first.title, first.author, first.addedAt,
            ReadingStatus.READ, BookLocation.HOME, "", BookKind.BOOK, "", BookLanguage.RUSSIAN);
        Book english = new Book(second.id, second.isbn, second.title, second.author, second.addedAt,
            ReadingStatus.READING, BookLocation.HOME, "", BookKind.BOOK, "", BookLanguage.ENGLISH);
        BookListIndex index = new BookListIndex(Arrays.asList(russian, english, third), Collections.emptyMap(),
            Collections.emptyMap(), Collections.emptyMap());
        Set<BookLanguage> selected = EnumSet.of(BookLanguage.RUSSIAN, BookLanguage.UNSPECIFIED);
        BookListIndex.Query query = BookListIndex.Query.withStatuses("", EnumSet.allOf(ReadingStatus.class),
            Collections.emptySet(), false, false, false, Collections.emptySet(), Collections.emptySet(), null, selected);
        selected.clear();
        assertEquals(Arrays.asList(russian, third), index.filter(query, null));

        BookListIndex.Query withStatus = BookListIndex.Query.withStatuses("", EnumSet.of(ReadingStatus.NONE),
            Collections.emptySet(), false, false, false, Collections.emptySet(), Collections.emptySet(), null,
            EnumSet.of(BookLanguage.RUSSIAN, BookLanguage.UNSPECIFIED));
        assertEquals(Collections.singletonList(third), index.filter(withStatus, null));
    }

    @Test public void manualCollectionOrderSurvivesFilteringAndOtherSorts() {
        BookListIndex index = index();
        BookListIndex.Query all = query("", null, null, false, false, false);
        assertEquals(Arrays.asList(third, first, second), index.filter(all, null));
        assertEquals(Arrays.asList(first, second, third), index.filter(all, BookSort.TITLE_ASC));
        assertEquals(Collections.singletonList(second), index.filter(query("Бета", null, null,
            false, false, false), null));
        assertEquals(Arrays.asList(third, first, second), index.filter(all, null));
    }

    @Test public void cancelledQueryCannotReturnAPartialList() {
        BookListIndex index = index();
        Thread.currentThread().interrupt();
        try { assertNull(index.filter(query("", null, null, false, false, false), BookSort.NEWEST)); }
        finally { Thread.interrupted(); }
        assertEquals(3, index.filter(query("", null, null, false, false, false), BookSort.NEWEST).size());
    }
    @Test public void selectedStatusesUseOrAndCombineWithTopicsAndOtherFilters() {
        Set<ReadingStatus> statuses=EnumSet.of(ReadingStatus.READING,ReadingStatus.NONE);
        BookListIndex.Query multiple=BookListIndex.Query.withStatuses("",statuses,Collections.emptySet(),
            false,false,false,Collections.emptySet(),Collections.emptySet(),null);
        statuses.clear();
        assertEquals(Arrays.asList(second,third),index().filter(multiple,BookSort.TITLE_ASC));
        BookListIndex.Query withTopic=BookListIndex.Query.withStatuses("",EnumSet.of(ReadingStatus.READ,ReadingStatus.NONE),
            Collections.singleton(type.id),false,false,false,Collections.emptySet(),Collections.emptySet(),null);
        assertEquals(Collections.singletonList(first),index().filter(withTopic,BookSort.TITLE_ASC));
        BookListIndex.Query withUntyped=BookListIndex.Query.withStatuses("ГАММА",EnumSet.of(ReadingStatus.READ,ReadingStatus.NONE),
            Collections.singleton(type.id),true,true,true,Collections.emptySet(),Collections.emptySet(),null);
        assertEquals(Collections.singletonList(third),index().filter(withUntyped,BookSort.TITLE_ASC));
        BookListIndex.Query all=BookListIndex.Query.withStatuses("",EnumSet.allOf(ReadingStatus.class),Collections.emptySet(),
            false,false,false,Collections.emptySet(),Collections.emptySet(),null);
        assertFalse(all.hasStatusFilter());assertEquals(3,index().filter(all,null).size());
        BookListIndex.Query none=BookListIndex.Query.withStatuses("",EnumSet.noneOf(ReadingStatus.class),Collections.emptySet(),
            false,false,false,Collections.emptySet(),Collections.emptySet(),null);
        assertTrue(none.hasStatusFilter());assertTrue(index().filter(none,null).isEmpty());
    }
    @Test public void publicationKindCombinesWithSubjectStatusAndSearch(){
        Book magazine=new Book(Book.newLocalId(),"","Журнал об искусстве","Автор",4,ReadingStatus.READ,BookLocation.HOME,"",BookKind.MAGAZINE);
        Book zine=new Book(Book.newLocalId(),"","Зин об искусстве","Автор",5,ReadingStatus.READ,BookLocation.HOME,"",BookKind.ZINE);
        Map<String,BookType> subjects=new HashMap<>();subjects.put(magazine.id,type);subjects.put(zine.id,type);
        BookListIndex index=new BookListIndex(Arrays.asList(first,magazine,zine),subjects,Collections.emptyMap(),Collections.emptyMap());
        BookListIndex.Query magazines=new BookListIndex.Query("искусстве",ReadingStatus.READ,Collections.singleton(type.id),false,false,false,Collections.emptySet(),Collections.emptySet(),BookKind.MAGAZINE);
        assertEquals(Collections.singletonList(magazine),index.filter(magazines,BookSort.TITLE_ASC));
        BookListIndex.Query zines=new BookListIndex.Query("",null,Collections.emptySet(),false,false,false,Collections.emptySet(),Collections.emptySet(),BookKind.ZINE);
        assertEquals(Collections.singletonList(zine),index.filter(zines,BookSort.NEWEST));
        BookListIndex.Query missing=new BookListIndex.Query("",null,Collections.emptySet(),false,false,false,Collections.emptySet(),Collections.emptySet(),BookKind.SKETCHBOOK);
        assertTrue(index.filter(missing,BookSort.NEWEST).isEmpty());
        assertEquals(3,index.filter(query("",null,null,false,false,false),BookSort.NEWEST).size());
    }
}
