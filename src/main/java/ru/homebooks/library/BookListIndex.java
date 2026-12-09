package ru.homebooks.library;

import java.util.*;

/** Search text and sorted orders belong to a data snapshot, not to each keystroke. */
final class BookListIndex {
    static final class Query {
        final String text;
        final Set<ReadingStatus> statuses;
        final BookKind kind;
        final Set<Long> typeIds;
        final Set<BookLanguage> languages;
        final boolean withoutCover, withoutCollection, withoutType;
        final Set<String> covered, collected;

        Query(String text, ReadingStatus status, Set<Long> typeIds, boolean withoutCover,
              boolean withoutCollection, boolean withoutType, Set<String> covered, Set<String> collected) {
            this(text,status,typeIds,withoutCover,withoutCollection,withoutType,covered,collected,null);
        }
        Query(String text, ReadingStatus status, Set<Long> typeIds, boolean withoutCover,
              boolean withoutCollection, boolean withoutType, Set<String> covered, Set<String> collected, BookKind kind) {
            this(text, typeIds, withoutCover, withoutCollection, withoutType, covered, collected, kind,
                status == null ? EnumSet.allOf(ReadingStatus.class) : EnumSet.of(status), Collections.emptySet());
        }
        static Query withStatuses(String text, Set<ReadingStatus> statuses, Set<Long> typeIds,
                                  boolean withoutCover, boolean withoutCollection, boolean withoutType,
                                  Set<String> covered, Set<String> collected, BookKind kind) {
            return withStatuses(text, statuses, typeIds, withoutCover, withoutCollection, withoutType,
                covered, collected, kind, Collections.emptySet());
        }
        static Query withStatuses(String text, Set<ReadingStatus> statuses, Set<Long> typeIds,
                                  boolean withoutCover, boolean withoutCollection, boolean withoutType,
                                  Set<String> covered, Set<String> collected, BookKind kind, Set<BookLanguage> languages) {
            return new Query(text, typeIds, withoutCover, withoutCollection, withoutType, covered, collected,
                kind, statuses, languages);
        }
        private Query(String text, Set<Long> typeIds, boolean withoutCover, boolean withoutCollection,
                      boolean withoutType, Set<String> covered, Set<String> collected, BookKind kind,
                      Set<ReadingStatus> statuses, Set<BookLanguage> languages) {
            this.kind=kind;
            this.text = text.trim().toLowerCase(Locale.ROOT);
            this.statuses = Collections.unmodifiableSet(new HashSet<>(statuses));
            this.typeIds = typeIds == null ? Collections.emptySet() : new HashSet<>(typeIds);
            this.languages = Collections.unmodifiableSet(new HashSet<>(languages));
            this.withoutCover = withoutCover;
            this.withoutCollection = withoutCollection;
            this.withoutType = withoutType;
            this.covered = withoutCover ? new HashSet<>(covered) : Collections.emptySet();
            this.collected = withoutCollection ? new HashSet<>(collected) : Collections.emptySet();
        }
        boolean hasStatusFilter() { return statuses.size() != ReadingStatus.values().length; }
    }

    private final List<Book> books;
    private final Map<String, BookType> types;
    private final Map<String, String> text = new HashMap<>();
    private final EnumMap<BookSort, List<Book>> orders = new EnumMap<>(BookSort.class);

    BookListIndex(List<Book> books, Map<String, BookType> types, Map<String, BookSeries> series,
                  Map<String, BookSeries.Member> memberships) {
        this.books = new ArrayList<>(books);
        this.types = types;
        for (Book book : books) {
            BookSeries group = series.get(book.id);
            String seriesText = group == null ? "" : group.name + " "
                + BookSeries.memberLabel(group, memberships.get(book.id));
            text.put(book.id, (book.title + " " + book.author + " " + book.isbn + " " + book.issn + " " + book.issn.replace("-", "") + " " + seriesText)
                .toLowerCase(Locale.ROOT));
        }
    }

    List<Book> filter(Query query, BookSort sort) {
        // A null sort keeps the stored collection order, including after filtering.
        List<Book> ordered = sort == null ? books : orders.get(sort);
        if (ordered == null) {
            ordered = new ArrayList<>(books);
            Collections.sort(ordered, sort.comparator());
            orders.put(sort, ordered);
        }
        List<Book> result = new ArrayList<>();
        for (Book book : ordered) {
            if (Thread.currentThread().isInterrupted()) return null;
            BookType type = types.get(book.id);
            if ((query.kind == null || book.kind == query.kind)
                && (!query.withoutCover || !query.covered.contains(book.id))
                && (!query.withoutCollection || !query.collected.contains(book.id))
                && (query.typeIds.isEmpty() && !query.withoutType
                    || type == null && query.withoutType
                    || type != null && query.typeIds.contains(type.id))
                && (query.languages.isEmpty() || query.languages.contains(book.language))
                && query.statuses.contains(book.status)
                && text.get(book.id).contains(query.text)) result.add(book);
        }
        return result;
    }
}
