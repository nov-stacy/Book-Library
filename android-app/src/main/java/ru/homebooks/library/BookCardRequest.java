package ru.homebooks.library;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A complete, immutable save captured before leaving the UI thread. */
final class BookCardRequest {
    final Book book;
    final String coverPath;
    final List<Long> collections;
    final Long typeId, seriesId;
    final String position, issueNumber, issueDate;
    final boolean isNew, collectionsChanged, typeChanged, seriesChanged, statusChanged, exitAfterSave;

    BookCardRequest(Book book, String coverPath, List<Long> collections, Long typeId, Long seriesId,
                    String position, String issueNumber, String issueDate, boolean isNew,
                    boolean collectionsChanged, boolean typeChanged, boolean seriesChanged,
                    boolean statusChanged, boolean exitAfterSave) {
        this.book = book;
        this.coverPath = coverPath;
        this.collections = Collections.unmodifiableList(new ArrayList<>(collections));
        this.typeId = typeId;
        this.seriesId = seriesId;
        this.position = position;
        this.issueNumber = issueNumber;
        this.issueDate = issueDate;
        this.isNew = isNew;
        this.collectionsChanged = collectionsChanged;
        this.typeChanged = typeChanged;
        this.seriesChanged = seriesChanged;
        this.statusChanged = statusChanged;
        this.exitAfterSave = exitAfterSave;
    }

    Book duplicate(LibraryStore store) {
        if (!isNew) return null;
        Book found = store.find(book.id);
        return found == null && !book.isbn.isEmpty() ? store.findByIsbn(book.isbn) : found;
    }

    void save(LibraryStore store) throws IOException {
        store.saveCard(book.id, coverPath == null ? null : new File(coverPath), () -> {
            if (isNew) {
                store.saveWithCollectionsTypeAndSeries(book, collections, typeId, seriesId,
                    position, issueNumber, issueDate);
            } else {
                store.saveEdited(book);
                if (collectionsChanged) store.setBookCollections(book.id, collections);
                if (typeChanged) store.setBookType(book.id, typeId);
                if (seriesChanged) store.setBookSeries(book.id, seriesId, position, issueNumber, issueDate);
                if (statusChanged) store.setStatus(book.id, book.status);
            }
        });
    }
}
