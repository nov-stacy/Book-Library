package ru.homebooks.library;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

/** Owns a card save until whichever activity instance is visible consumes its result. */
public final class BookCardOperation extends AndroidViewModel {
    static final class State {
        final BookCardRequest request;
        final boolean busy, duplicate;
        final Book saved;
        final Exception error;

        State(BookCardRequest request, boolean busy, Book saved, boolean duplicate, Exception error) {
            this.request = request;
            this.busy = busy;
            this.saved = saved;
            this.duplicate = duplicate;
            this.error = error;
        }
    }

    final MutableLiveData<State> state = new MutableLiveData<>(idle());
    private final Handler main = new Handler(Looper.getMainLooper());

    public BookCardOperation(Application app) { super(app); }

    private static State idle() { return new State(null, false, null, false, null); }
    boolean pending() { return state.getValue().request != null; }

    void start(BookCardRequest request) {
        if (pending()) return;
        state.setValue(new State(request, true, null, false, null));
        LibraryApp app = getApplication();
        app.io.execute(() -> {
            State result;
            try {
                Book duplicate = request.duplicate(app.store);
                if (duplicate == null) request.save(app.store);
                result = new State(request, false, duplicate == null ? request.book : duplicate,
                    duplicate != null, null);
            } catch (Exception error) {
                android.util.Log.e("BookCardOperation", "Could not save book card", error);
                result = new State(request, false, null, false, error);
            }
            State ready = result;
            main.post(() -> {
                if (ready.error == null && !ready.duplicate && request.coverPath != null)
                    app.covers.changedCover.setValue(ready.saved.id);
                state.setValue(ready);
            });
        });
    }

    void consume() { state.setValue(idle()); }
}
