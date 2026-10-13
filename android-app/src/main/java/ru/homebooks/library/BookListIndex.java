package ru.homebooks.library;

import java.util.*;

/** Search text and sorted orders belong to a data snapshot, not to each keystroke. */
final class BookListIndex {
    static final class Query {
        final String text;
        final ReadingStatus status;
        final Set<Long> typeIds;
        final boolean withoutCover, withoutCollection, withoutType;
        final Set<String> covered, collected;

        Query(String text, ReadingStatus status, Set<Long> typeIds, boolean withoutCover,
              boolean withoutCollection, boolean withoutType, Set<String> covered, Set<String> collected) {
            this.text = text.trim().toLowerCase(Locale.ROOT);
            this.status = status;
            this.typeIds = typeIds == null ? Collections.emptySet() : new HashSet<>(typeIds);
            this.withoutCover = withoutCover;
            this.withoutCollection = withoutCollection;
            this.withoutType = withoutType;
            this.covered = withoutCover ? new HashSet<>(covered) : Collections.emptySet();
            this.collected = withoutCollection ? new HashSet<>(collected) : Collections.emptySet();
        }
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
            text.put(book.id, (book.title + " " + book.author + " " + book.isbn + " " + seriesText)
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
            if ((!query.withoutCover || !query.covered.contains(book.id))
                && (!query.withoutCollection || !query.collected.contains(book.id))
                && (query.typeIds.isEmpty() && !query.withoutType
                    || type == null && query.withoutType
                    || type != null && query.typeIds.contains(type.id))
                && (query.status == null || book.status == query.status)
                && text.get(book.id).contains(query.text)) result.add(book);
        }
        return result;
    }
}
