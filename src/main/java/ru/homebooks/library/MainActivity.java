package ru.homebooks.library;

import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class MainActivity extends ComponentActivity {
    private LibraryApp app;
    private long collectionId=-1;
    private BookCollection currentCollection;
    private TextView screenHeading;
    private TextView count, sortLabel;
    private EditText search;
    private BookAdapter adapter;
    private LinearLayout empty;
    private TextView emptyTitle, emptyNote;
    private volatile int request;
    private boolean refreshScheduled;
    private long dataVersion=Long.MIN_VALUE;
    private BookSort sortOrder;
    private ReadingStatus statusFilter;
    private Long typeFilterId;
    private boolean typePage;
    private final Set<Long> typeFilterIds = new LinkedHashSet<>();
    private boolean manualCollectionOrder;
    private List<String> collectionOrderIds = new ArrayList<>();
    private boolean withoutCollection, withoutCover,withoutType;
    private Set<String> booksWithCovers=new HashSet<>();
    private Set<String> collectedBooks=new HashSet<>();
    private Map<String,String> collectionLabels=new HashMap<>();
    private Map<String,BookType> bookTypeLabels=new HashMap<>();
    private Map<String,BookSeries> seriesLabels=new HashMap<>();
    private Map<String,BookSeries.Member> seriesMemberships=new HashMap<>();
    private List<BookType> bookTypes=new ArrayList<>();
    private boolean offeredCollectionResolution;
    private Button filterButton,typeFilterButton;
    private LinearLayout receipt;
    private final Set<String> selected = new LinkedHashSet<>();
    private boolean selecting, deleting;
    private Button selectButton, primaryAction;
    private OnBackPressedCallback selectionBack;
    private final ActivityResultLauncher<Intent> add = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        receipt.removeAllViews();
        Intent data = result.getData();
        if (result.getResultCode() == RESULT_OK && data != null && data.getBooleanExtra("bookAdded", false) && data.hasExtra("savedTitle")) {
            receipt.removeAllViews();
            receipt.addView(new BookNotice(this, data.getStringExtra("savedIsbn"), data.getStringExtra("savedTitle"), data.getBooleanExtra("alreadySaved", false), false));
            View shown=receipt.getChildAt(0);
            int duration=5000;
            if(android.os.Build.VERSION.SDK_INT>=29){
                android.view.accessibility.AccessibilityManager accessibility=(android.view.accessibility.AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);
                duration=accessibility.getRecommendedTimeoutMillis(duration,android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT);
            }
            receipt.postDelayed(()->{if(!isDestroyed()&&receipt.getChildCount()>0&&receipt.getChildAt(0)==shown)receipt.removeAllViews();},duration);
        }
    });
    private final ActivityResultLauncher<Intent> editCollection = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        if (result.getResultCode() == RESULT_OK) {
            if(result.getData()!=null&&result.getData().getBooleanExtra("deleted",false)){returnToCollections();return;}
            if(result.getData()!=null&&result.getData().getBooleanExtra("orderChanged",false)){manualCollectionOrder = true; updateSortLabel(); if(adapter!=null)adapter.filter(search.getText().toString());} refresh();
        }
    });
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);withoutCover=state!=null&&state.getBoolean("withoutCover");withoutCollection=state!=null&&state.getBoolean("withoutCollection");withoutType=state!=null&&state.getBoolean("withoutType");app=(LibraryApp)getApplication();collectionId=getIntent().getLongExtra("collectionId",-1);typePage=getIntent().hasExtra("bookTypeId");if(state!=null&&state.containsKey("typeFilterId"))typeFilterId=state.getLong("typeFilterId");else if(typePage)typeFilterId=getIntent().getLongExtra("bookTypeId",-1);
        if (state != null) {
            long[] restoredTypes = state.getLongArray("typeFilterIds");
            if (restoredTypes != null) for (long id : restoredTypes) typeFilterIds.add(id);
            else if (!typePage && typeFilterId != null) typeFilterIds.add(typeFilterId);
        }
        if (!typePage) typeFilterId = null;
        manualCollectionOrder = collectionId >= 0 && (state == null || state.getBoolean("manualCollectionOrder", true));
        sortOrder=BookSort.restore(collectionId >= 0 && state != null ? state.getString("collectionSort")
            : getSharedPreferences("library_preferences",MODE_PRIVATE).getString("sort_order",null));
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        LinearLayout top=typePage?Ui.toolbar(this,"Тип",this::finish):collectionId>=0
            ?Ui.toolbar(this,"Коллекция",this::returnToCollections)
            :Ui.toolbar(this,"Библиотека","menu",()->Navigation.show(this,false));
        screenHeading=(TextView)top.getChildAt(1);root.addView(top);
        if (typePage) {
            Button edit = Ui.editButton(this, "Изменить тип", () -> {
                if (!deleting && typeFilterId != null) startActivity(new Intent(this, BookTypeEditorActivity.class).putExtra("typeId", typeFilterId.longValue()));
            });
            LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-2, -2);
            layout.setMarginStart(Ui.dp(this, 12)); top.addView(edit, layout);
        }
        if(collectionId>=0){
            Button edit=Ui.editButton(this,"Изменить коллекцию",()->{if(!deleting&&currentCollection!=null)editCollection.launch(new Intent(this,CollectionEditorActivity.class).putExtra("collectionId",collectionId));});
            LinearLayout.LayoutParams editLayout=new LinearLayout.LayoutParams(-2,-2);editLayout.setMarginStart(Ui.dp(this,12));top.addView(edit,editLayout);
        }
        LinearLayout body=Ui.column(this);body.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),0);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        search=Ui.search(this,collectionId>=0?"Поиск в коллекции":"Поиск книг");search.setContentDescription("Поиск по названию, автору, серии или ISBN");body.addView(search);
        if (collectionId >= 0) {
            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override public void handleOnBackPressed() { if (!deleting) returnToCollections(); }
            });
        }
        if(state!=null && state.containsKey("statusFilter")) statusFilter=ReadingStatus.fromId(state.getInt("statusFilter"));
        LinearLayout filters=new Ui.AdaptiveRow(this,false);filters.setGravity(Gravity.CENTER_VERTICAL);
        filterButton=Ui.button(this,"",this::chooseFilter);filterButton.setTextSize(14);
        filterButton.setSingleLine(true);filterButton.setEllipsize(TextUtils.TruncateAt.END);
        filterButton.setBackground(new android.graphics.drawable.InsetDrawable(filterButton.getBackground(),0,Ui.dp(this,8),0,Ui.dp(this,8)));
        filterButton.setPadding(Ui.dp(this,12),0,Ui.dp(this,12),0);
        filterButton.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        Ui.Symbol dropdown=new Ui.Symbol("down",Color.WHITE);dropdown.setBounds(0,0,Ui.dp(this,14),Ui.dp(this,14));
        filterButton.setCompoundDrawablesRelative(null,null,dropdown,null);filterButton.setCompoundDrawablePadding(Ui.dp(this,8));
        filters.addView(filterButton,new LinearLayout.LayoutParams(0,Ui.dp(this,48),1));
        typeFilterButton=Ui.button(this,"",this::chooseTypeFilter);typeFilterButton.setTextSize(14);typeFilterButton.setSingleLine(true);typeFilterButton.setEllipsize(TextUtils.TruncateAt.END);typeFilterButton.setBackground(new android.graphics.drawable.InsetDrawable(typeFilterButton.getBackground(),0,Ui.dp(this,8),0,Ui.dp(this,8)));typeFilterButton.setPadding(Ui.dp(this,12),0,Ui.dp(this,12),0);typeFilterButton.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);Ui.Symbol typeDropdown=new Ui.Symbol("down",Color.WHITE);typeDropdown.setBounds(0,0,Ui.dp(this,14),Ui.dp(this,14));typeFilterButton.setCompoundDrawablesRelative(null,null,typeDropdown,null);typeFilterButton.setCompoundDrawablePadding(Ui.dp(this,8));if(!typePage){LinearLayout.LayoutParams typeFilterLayout=new LinearLayout.LayoutParams(0,Ui.dp(this,48),1);typeFilterLayout.setMarginStart(Ui.dp(this,8));filters.addView(typeFilterButton,typeFilterLayout);}LinearLayout.LayoutParams filtersLayout=new LinearLayout.LayoutParams(-1,-2);filtersLayout.topMargin=Ui.dp(this,10);body.addView(filters,filtersLayout);filterButton.setSingleLine(false);filterButton.setEllipsize(null);filterButton.setPadding(Ui.dp(this,12),Ui.dp(this,8),Ui.dp(this,12),Ui.dp(this,8));typeFilterButton.setSingleLine(false);typeFilterButton.setEllipsize(null);typeFilterButton.setPadding(Ui.dp(this,12),Ui.dp(this,8),Ui.dp(this,12),Ui.dp(this,8));updateFilters();updateTypeFilter();
        LinearLayout label=new LinearLayout(this);label.setGravity(Gravity.CENTER_VERTICAL);
        count=Ui.muted(this,"Загрузка…",13);count.setSingleLine(true);count.setEllipsize(TextUtils.TruncateAt.END);
        label.addView(count,new LinearLayout.LayoutParams(0,-2,1));
        selectButton=Ui.compactAction(this,"Выбрать",()->{if(!deleting){selecting=!selecting;selected.clear();updateSelection();}});
        LinearLayout.LayoutParams selectLayout=new LinearLayout.LayoutParams(-2,-2);selectLayout.setMarginStart(Ui.dp(this,4));
        label.addView(selectButton,selectLayout);LinearLayout.LayoutParams captionLayout=new LinearLayout.LayoutParams(-1,-2);captionLayout.topMargin=Ui.dp(this,12);captionLayout.bottomMargin=Ui.dp(this,4);body.addView(label,captionLayout);
        FrameLayout area=new FrameLayout(this);ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.LINE));list.setDividerHeight(Ui.dp(this,1));list.setVerticalScrollBarEnabled(false);area.addView(list,new FrameLayout.LayoutParams(-1,-1));
        ScrollView emptyScroll=new ScrollView(this);emptyScroll.setFillViewport(true);empty=Ui.column(this);empty.setGravity(Gravity.CENTER);emptyScroll.addView(empty);
        empty.addView(new Ui.ShelfArt(this),new LinearLayout.LayoutParams(-1,Ui.dp(this,170)));Ui.gap(empty,18);
        emptyTitle=Ui.text(this,"Здесь начинается ваша полка",21);emptyTitle.setTypeface(Typeface.create("serif",Typeface.NORMAL));emptyTitle.setGravity(Gravity.CENTER);empty.addView(emptyTitle);Ui.gap(empty,10);
        emptyNote=Ui.muted(this,"",15);emptyNote.setVisibility(View.GONE);
        area.addView(emptyScroll,new FrameLayout.LayoutParams(-1,-1));list.setEmptyView(emptyScroll);body.addView(area,new LinearLayout.LayoutParams(-1,0,1));
        receipt=Ui.column(this);
        FrameLayout.LayoutParams receiptLayout=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);receiptLayout.setMargins(Ui.dp(this,2),0,Ui.dp(this,2),Ui.dp(this,8));area.addView(receipt,receiptLayout);
        LinearLayout footer=new Ui.AdaptiveRow(this,true);((Ui.AdaptiveRow)footer).contentSizedPrimary=true;footer.setGravity(Gravity.CENTER_VERTICAL);footer.setPadding(Ui.dp(this,16),Ui.dp(this,28),Ui.dp(this,16),Ui.dp(this,8));
        Button sortButton=Ui.outlinedAction(this,"",this::chooseSort);
        sortButton.setTextSize(13);sortButton.setMinHeight(Ui.dp(this,48));sortButton.setMinimumHeight(Ui.dp(this,48));
        sortButton.setMinimumWidth(0);sortButton.setMinWidth(0);sortButton.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        sortButton.setPadding(Ui.dp(this,12),Ui.dp(this,8),Ui.dp(this,12),Ui.dp(this,8));sortButton.setTextColor(Ui.GREEN);
        sortLabel=sortButton;updateSortLabel();footer.addView(sortLabel,new LinearLayout.LayoutParams(0,-2,1));
        primaryAction=Ui.primary(this,"Книга",()->{if(selecting)chooseSelectionAction();else if(typePage&&typeFilterId!=null)BookTypeUi.members(this,typeFilterId,this::refresh);else if(collectionId>=0)CollectionUi.members(this,collectionId,this::refresh);else add.launch(new Intent(this,AddBookActivity.class));});
        Ui.withIcon(this,primaryAction,"plus",Color.WHITE);primaryAction.setTag(Boolean.TRUE);
        primaryAction.setTextSize(15);primaryAction.setMinHeight(Ui.dp(this,48));primaryAction.setMinimumHeight(Ui.dp(this,48));primaryAction.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,8));
        footer.addView(primaryAction,new LinearLayout.LayoutParams(-2,-2));if(collectionId>=0){footer.setOrientation(LinearLayout.VERTICAL);((Ui.AdaptiveRow)footer).forceStack=true;}root.addView(footer);
        adapter=new BookAdapter();list.setAdapter(adapter);list.setOnItemClickListener((p,v,pos,id)->{String code=adapter.items.get(pos).id;if(selecting)toggle(code);else add.launch(new Intent(this,AddBookActivity.class).putExtra("isbn",code));});
        list.setOnItemLongClickListener((p,v,pos,id)->{if(deleting)return true;selecting=true;toggle(adapter.items.get(pos).id);return true;});
        selectionBack=new OnBackPressedCallback(false){public void handleOnBackPressed(){if(!deleting){selecting=false;selected.clear();updateSelection();}}};
        getOnBackPressedDispatcher().addCallback(this,selectionBack);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void afterTextChanged(Editable s){}public void onTextChanged(CharSequence s,int a,int b,int c){adapter.filter(s.toString());}});
        if(state!=null){search.setText(state.getString("query",""));selecting=state.getBoolean("selecting");ArrayList<String> saved=state.getStringArrayList("selected");if(saved!=null)selected.addAll(saved);}updateSelection();
        app.covers.changedCover.observe(this,id->{if(id==null||adapter==null)return;booksWithCovers.add(id);if(withoutCover)adapter.filter(search.getText().toString());else adapter.notifyDataSetChanged();});
        showCached();
    }
    private void showCached(){
        if(collectionId>=0){showCachedCollection();return;}
        List<Book> cachedBooks=app.uiCache.books();List<BookCollection> cachedCollections=app.uiCache.collections();List<BookType> cachedTypes=app.uiCache.types();List<BookSeries> cachedSeries=app.uiCache.series();if(cachedBooks.isEmpty()&&cachedCollections.isEmpty()&&cachedTypes.isEmpty()&&cachedSeries.isEmpty())return;
        Map<String,String> labels=new HashMap<>();BookCollection group=null;for(BookCollection collection:cachedCollections){if(collection.id==collectionId)group=collection;for(String bookId:collection.isbns)labels.put(bookId,labels.containsKey(bookId)?"Выбрать коллекцию":collection.name);}if(collectionId>=0&&group==null)return;
        Map<String,BookType> types=new HashMap<>();for(BookType type:cachedTypes)for(String bookId:type.bookIds)types.put(bookId,type);Map<String,BookSeries> series=new HashMap<>();Map<String,BookSeries.Member> memberships=new HashMap<>();for(BookSeries item:cachedSeries)for(BookSeries.Member member:item.members){series.put(member.bookId,item);memberships.put(member.bookId,member);}List<Book> visible=new ArrayList<>(cachedBooks);if(group!=null){Set<String> ids=new HashSet<>(group.isbns);for(Iterator<Book> it=visible.iterator();it.hasNext();)if(!ids.contains(it.next().id))it.remove();}
        booksWithCovers=new HashSet<>(app.uiCache.coveredBooks());currentCollection=group;screenHeading.setText(group==null?"Библиотека":group.name);bookTypeLabels=types;seriesLabels=series;seriesMemberships=memberships;bookTypes=new ArrayList<>(cachedTypes);if(typePage&&typeFilterId!=null){BookType current=null;for(BookType type:cachedTypes)if(type.id==typeFilterId)current=type;if(current!=null&&collectionId<0)screenHeading.setText(current.name);}collectionLabels=labels;collectedBooks=new HashSet<>(labels.keySet());collectionOrderIds=group==null?new ArrayList<>():new ArrayList<>(group.isbns);updateTypeFilter();adapter.all=orderCollectionBooks(visible,collectionOrderIds);adapter.filter(search.getText().toString());dataVersion=31*(31*(31*(31*LibraryUiCache.booksVersion(cachedBooks)+LibraryUiCache.collectionsVersion(cachedCollections))+LibraryUiCache.typesVersion(cachedTypes))+LibraryUiCache.seriesVersion(cachedSeries))+app.uiCache.coversVersion();
    }
    private void showCachedCollection(){
        BookCollection group=null;
        for(BookCollection cached:app.uiCache.collections())if(cached.id==collectionId){group=cached;break;}
        if(group==null)return;
        Set<String> members=new HashSet<>(group.isbns);
        List<Book> visible=new ArrayList<>();
        for(Book book:app.uiCache.books())if(members.contains(book.id))visible.add(book);
        Map<String,String> labels=new HashMap<>();
        for(BookCollection cached:app.uiCache.collections())for(String id:cached.isbns)
            if(members.contains(id))labels.put(id,labels.containsKey(id)?"Выбрать коллекцию":cached.name);
        Map<String,BookType> types=new HashMap<>();
        List<BookType> cachedTypes=app.uiCache.types();
        for(BookType type:cachedTypes)for(String id:type.bookIds)if(members.contains(id))types.put(id,type);
        Map<String,BookSeries> series=new HashMap<>();Map<String,BookSeries.Member> memberships=new HashMap<>();
        for(BookSeries cached:app.uiCache.series())for(BookSeries.Member member:cached.members)
            if(members.contains(member.bookId)){series.put(member.bookId,cached);memberships.put(member.bookId,member);}
        booksWithCovers=new HashSet<>();for(String id:members)if(app.uiCache.coveredBooks().contains(id))booksWithCovers.add(id);
        currentCollection=group;screenHeading.setText(group.name);bookTypeLabels=types;bookTypes=new ArrayList<>(cachedTypes);
        seriesLabels=series;seriesMemberships=memberships;collectionLabels=labels;collectedBooks=new HashSet<>(labels.keySet());
        collectionOrderIds=new ArrayList<>(group.isbns);updateTypeFilter();adapter.all=orderCollectionBooks(visible,collectionOrderIds);
        adapter.filter(search.getText().toString());dataVersion=Long.MIN_VALUE;
    }
    @Override protected void onResume(){super.onResume();if(adapter!=null)refresh();}
    @Override protected void onSaveInstanceState(Bundle state){
        state.putBoolean("withoutCover",withoutCover);state.putBoolean("withoutCollection",withoutCollection);
        state.putBoolean("withoutType",withoutType);if(typeFilterId!=null)state.putLong("typeFilterId",typeFilterId);
        long[] types = new long[typeFilterIds.size()]; int at = 0; for (long id : typeFilterIds) types[at++] = id;
        state.putLongArray("typeFilterIds",types);state.putBoolean("manualCollectionOrder",manualCollectionOrder);
        state.putString("collectionSort",sortOrder.name());
        if(statusFilter!=null)state.putInt("statusFilter",statusFilter.id);state.putString("query",search.getText().toString());
        state.putBoolean("selecting",selecting);state.putStringArrayList("selected",new ArrayList<>(selected));super.onSaveInstanceState(state);
    }
    private void returnToCollections() {
        if (deleting) return;
        startActivity(new Intent(this, CollectionsActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
    private List<Book> orderCollectionBooks(List<Book> books, List<String> ids) {
        if (collectionId < 0) return books;
        Map<String, Book> remaining = new LinkedHashMap<>(); for (Book book : books) remaining.put(book.id, book);
        List<Book> ordered = new ArrayList<>();
        for (String id : ids) { Book book = remaining.remove(id); if (book != null) ordered.add(book); }
        ordered.addAll(remaining.values()); return ordered;
    }
    private void refresh() {
        request++;
        if(!refreshScheduled)scheduleRefresh();
    }
    private void scheduleRefresh() {
        refreshScheduled=true;
        app.io.execute(() -> {
            int token=request;
            try {
                if(isDestroyed())return;
                BookCollection selectedGroup=collectionId>=0?app.store.collection(collectionId):null;
                List<BookCollection> loadedCollections = collectionId>=0
                    ? selectedGroup==null?Collections.emptyList():Collections.singletonList(selectedGroup)
                    : app.store.collections();
                if(token!=request||isDestroyed())return;
                Map<String,String> labels = new HashMap<>();
                BookCollection group = null;
                for (BookCollection collection : loadedCollections) {
                    if (collection.id == collectionId) group = collection;
                    for (String id : collection.isbns)
                        labels.put(id, labels.containsKey(id) ? "Выбрать коллекцию" : collection.name);
                }
                if(collectionId>=0)labels=app.store.collectionLabelsForCollection(collectionId);
                final Map<String,String> readyLabels=labels;
                List<BookType> loadedTypes = collectionId>=0?app.store.bookTypesForCollection(collectionId):app.store.bookTypes();
                Map<String,BookType> typeLabels = new HashMap<>();
                for (BookType type : loadedTypes) for (String id : type.bookIds) typeLabels.put(id, type);
                List<BookSeries> loadedSeries = collectionId>=0?app.store.bookSeriesForCollection(collectionId):app.store.bookSeries();
                Map<String,BookSeries> loadedSeriesLabels = new HashMap<>();
                Map<String,BookSeries.Member> loadedMemberships = new HashMap<>();
                for (BookSeries series : loadedSeries) for (BookSeries.Member member : series.members) {
                    loadedSeriesLabels.put(member.bookId, series);
                    loadedMemberships.put(member.bookId, member);
                }
                if(token!=request||isDestroyed())return;
                List<Book> books = collectionId>=0?app.store.collectionBooks(collectionId):app.store.all();
                Map<String,String> covers = new HashMap<>();
                for (Book book : books) {
                    File file = app.store.cover(book.id);
                    if (file.isFile() && file.length() > 0)
                        covers.put(book.id, LibraryUiCache.coverKey(book.id, file));
                }
                if(token!=request||isDestroyed())return;
                if(collectionId<0){
                    app.uiCache.collections(loadedCollections);
                    app.uiCache.types(loadedTypes);
                    app.uiCache.series(loadedSeries);
                    app.uiCache.books(books);
                    app.uiCache.typeLabels(typeLabels);
                    app.uiCache.coverFiles(covers);
                }
                long snapshotVersion = 31 * (31 * (31 * (31 * LibraryUiCache.booksVersion(books)
                    + LibraryUiCache.collectionsVersion(loadedCollections))
                    + LibraryUiCache.typesVersion(loadedTypes)) + LibraryUiCache.seriesVersion(loadedSeries))
                    + covers.hashCode();
                if(collectionId>=0)snapshotVersion=31*snapshotVersion+readyLabels.hashCode();
                BookCollection readyGroup = group;
                List<String> readyOrder = collectionId >= 0 && group != null
                    ? new ArrayList<>(group.isbns) : Collections.emptyList();
                final long readyVersion = snapshotVersion;
                runOnUiThread(() -> {
                    if (isDestroyed() || token != request) return;
                    boolean coversChanged = !booksWithCovers.equals(covers.keySet());
                    booksWithCovers = new HashSet<>(covers.keySet());
                    if (readyVersion == dataVersion) {
                        if (coversChanged && withoutCover) adapter.filter(search.getText().toString());
                        return;
                    }
                    dataVersion = readyVersion;
                    if (collectionId >= 0 && readyGroup == null) {
                        toast("Коллекция удалена"); returnToCollections(); return;
                    }
                    currentCollection = readyGroup;
                    screenHeading.setText(readyGroup == null ? "Библиотека" : readyGroup.name);
                    bookTypeLabels = typeLabels;
                    seriesLabels = loadedSeriesLabels;
                    seriesMemberships = loadedMemberships;
                    bookTypes = loadedTypes;
                    Set<Long> availableTypes = new HashSet<>(); for (BookType type : loadedTypes) availableTypes.add(type.id);
                    typeFilterIds.retainAll(availableTypes);
                    if (typePage && typeFilterId != null) {
                        BookType current = null;
                        for (BookType type : loadedTypes) if (type.id == typeFilterId) current = type;
                        if (current == null) { toast("Тип удалён"); finish(); return; }
                        else if (collectionId < 0) screenHeading.setText(current.name);
                    }
                    collectionLabels = readyLabels;
                    collectedBooks = new HashSet<>(readyLabels.keySet());
                    updateTypeFilter();
                    collectionOrderIds = new ArrayList<>(readyOrder);
                    adapter.all = orderCollectionBooks(books, collectionOrderIds);
                    Set<String> present = new HashSet<>();
                    for (Book book : books) present.add(book.id);
                    selected.retainAll(present);
                    updateSelection();
                    adapter.filter(search.getText().toString());
                    if (!offeredCollectionResolution && collectionId < 0 && !typePage) {
                        offeredCollectionResolution = true;
                        CollectionUi.resolvePending(this, this::refresh);
                    }
                });
            } catch (Exception error) {
                android.util.Log.e("MainActivity", "Could not refresh library", error);
                runOnUiThread(() -> {if(!isDestroyed()&&token==request)toast("Не удалось прочитать библиотеку");});
            }finally{
                runOnUiThread(()->{refreshScheduled=false;if(!isDestroyed()&&token!=request)scheduleRefresh();});
            }
        });
    }
    private void updateFilters(){
        String label=withoutCover?"Без обложки":withoutCollection?"Без коллекции":statusFilter==null?"Все книги":statusFilter.label;
        filterButton.setText(label);filterButton.setContentDescription("Фильтр: "+label+". Выбрать фильтр");Ui.filterStyle(filterButton,withoutCover||withoutCollection||statusFilter!=null);
    }
    private void updateTypeFilter(){
        int chosen = typeFilterIds.size() + (withoutType ? 1 : 0);
        String label = chosen == 0 ? "Все типы" : chosen > 1 ? "Типы · " + chosen : "Без типа";
        if (chosen == 1 && !withoutType) for (BookType type : bookTypes) if (typeFilterIds.contains(type.id)) { label = type.name; break; }
        typeFilterButton.setText(label);typeFilterButton.setContentDescription("Типы: "+label+". Выбрать фильтр");Ui.filterStyle(typeFilterButton,chosen>0);
    }
    private void chooseFilter(){
        ReadingStatus[] choices={null,ReadingStatus.READING,ReadingStatus.WANT,ReadingStatus.READ};
        String[] labels=collectionId<0?new String[]{"Все книги","Читаю","Хочу прочитать","Прочитано","Без обложки","Без коллекции"}:new String[]{"Все книги","Читаю","Хочу прочитать","Прочитано","Без обложки"};int selectedIndex=0;
        for(int i=0;i<choices.length;i++)if(choices[i]==statusFilter)selectedIndex=i;
        if(withoutCollection)selectedIndex=5;
        if(withoutCover)selectedIndex=4;
        new android.app.AlertDialog.Builder(this).setTitle("Показать книги")
            .setSingleChoiceItems(Ui.choices(this,labels,selectedIndex),selectedIndex,(dialog,index)->{withoutCover=index==4;withoutCollection=collectionId<0&&index==5;statusFilter=index<choices.length?choices[index]:null;updateFilters();adapter.filter(search.getText().toString());dialog.dismiss();})
            .setNegativeButton("Закрыть",null).show();
    }
    private LinearLayout sheetPanel(android.app.Dialog dialog, String title) {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = Ui.column(this);
        panel.setPadding(Ui.dp(this,16),Ui.dp(this,20),Ui.dp(this,16),Ui.dp(this,24));
        panel.setBackground(Ui.surface(this,Ui.PAPER,Ui.PAPER,22));
        panel.addView(Ui.heading(this,title));Ui.gap(panel,12);
        dialog.setContentView(panel);dialog.setCanceledOnTouchOutside(true);return panel;
    }
    private void showSheet(android.app.Dialog dialog) {
        dialog.show();Window window=dialog.getWindow();if(window==null)return;
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams params=window.getAttributes();params.gravity=Gravity.BOTTOM;
        params.width=-1;params.height=-2;params.dimAmount=.32f;window.setAttributes(params);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void chooseSelectionAction() {
        if(deleting||selected.isEmpty())return;
        android.app.Dialog dialog=new android.app.Dialog(this);
        LinearLayout panel=sheetPanel(dialog,"Выбрано книг: "+selected.size());
        Button collection=Ui.quietAction(this,"В коллекцию",()->{dialog.dismiss();chooseBulkProperty(true);});collection.setGravity(Gravity.CENTER);panel.addView(collection,new LinearLayout.LayoutParams(-1,-2));Ui.gap(panel,8);
        Button type=Ui.quietAction(this,"Изменить тип",()->{dialog.dismiss();chooseBulkProperty(false);});type.setGravity(Gravity.CENTER);panel.addView(type,new LinearLayout.LayoutParams(-1,-2));Ui.gap(panel,8);
        Button remove=Ui.dangerAction(this,collectionId>=0?"Убрать из коллекции":"Удалить книги",()->{dialog.dismiss();confirmDelete();});remove.setGravity(Gravity.CENTER);panel.addView(remove,new LinearLayout.LayoutParams(-1,-2));Ui.gap(panel,8);
        Button cancel=Ui.quietAction(this,"Отмена",dialog::dismiss);cancel.setGravity(Gravity.CENTER);panel.addView(cancel,new LinearLayout.LayoutParams(-1,-2));showSheet(dialog);
    }
    private void chooseBulkProperty(boolean collection) {
        if(deleting||selected.isEmpty())return;Set<String> targets=new LinkedHashSet<>(selected);
        app.io.execute(()->{try{
            List<SelectionList.Item> choices=new ArrayList<>();Map<String,Set<Long>> previous=new HashMap<>();Map<String,BookType> choiceTypes=new HashMap<>();
            if(collection){
                for(BookCollection group:app.store.collections()){
                    choices.add(new SelectionList.Item(Long.toString(group.id),group.name,"Книг: "+group.isbns.size(),""));
                    for(String id:group.isbns){
                        Set<Long> memberships=previous.get(id);
                        if(memberships==null){memberships=new HashSet<>();previous.put(id,memberships);}
                        memberships.add(group.id);
                    }
                }
            }else{
                choices.add(new SelectionList.Item("","Без типа","",""));
                for(BookType type:app.store.bookTypes()){String key=Long.toString(type.id);choices.add(new SelectionList.Item(key,type.name,"Книг: "+type.bookIds.size(),""));choiceTypes.put(key,type);}
            }
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing()||!selecting||!selected.equals(targets))return;
                if(collection&&choices.isEmpty()){toast("Сначала создайте коллекцию");return;}
                showBulkProperty(collection,targets,choices,previous,choiceTypes);
            });
        }catch(Exception e){runOnUiThread(()->toast("Не удалось загрузить варианты"));}});
    }
    private void showBulkProperty(boolean collection,Set<String> targets,List<SelectionList.Item> choices,Map<String,Set<Long>> previous,Map<String,BookType> choiceTypes) {
        android.app.Dialog dialog=new android.app.Dialog(this);
        LinearLayout panel=sheetPanel(dialog,collection?"В коллекцию":"Изменить тип");
        EditText find=Ui.search(this,collection?"Найти коллекцию":"Найти тип");panel.addView(find);Ui.gap(panel,8);
        SelectionList model=new SelectionList(choices,Collections.emptySet());
        ListView list=new ListView(this);list.setDividerHeight(0);Button[] save={null};
        TextView warning=Ui.muted(this,"",13);warning.setVisibility(View.GONE);
        BaseAdapter choicesAdapter=new BaseAdapter(){
            public int getCount(){return model.visible.size();}public Object getItem(int p){return model.visible.get(p);}public long getItemId(int p){return p;}
            public View getView(int p,View reuse,ViewGroup parent){SelectionList.Item item=model.visible.get(p);return collection?Ui.choice(MainActivity.this,item.title,model.selected.contains(item.id)):BookTypeUi.choice(MainActivity.this,item.title,model.selected.contains(item.id),choiceTypes.get(item.id));}
        };
        Runnable update=()->{
            choicesAdapter.notifyDataSetChanged();if(save[0]!=null)save[0].setEnabled(model.selected.size()==1);
            int replaced=0;
            if(collection&&!model.selected.isEmpty()){
                long id=Long.parseLong(model.selected.iterator().next());
                for(String target:targets){Set<Long> old=previous.get(target);if(old!=null&&(old.size()>1||!old.contains(id)))replaced++;}
            }
            warning.setText("Для "+replaced+" книг коллекция изменится");warning.setVisibility(replaced>0?View.VISIBLE:View.GONE);
        };
        list.setAdapter(choicesAdapter);list.setOnItemClickListener((parent,view,index,id)->{model.selected.clear();model.selected.add(model.visible.get(index).id);update.run();});
        panel.addView(list,new LinearLayout.LayoutParams(-1,Math.min(Ui.dp(this,300),getResources().getDisplayMetrics().heightPixels/3)));
        Ui.gap(panel,8);panel.addView(warning);Ui.gap(panel,8);
        LinearLayout actions=new LinearLayout(this);Button cancel=Ui.quietAction(this,"Отмена",dialog::dismiss);cancel.setGravity(Gravity.CENTER);
        save[0]=Ui.primary(this,"Сохранить",()->{
            if(deleting||model.selected.size()!=1)return;
            String id=model.selected.iterator().next();Long property=id.isEmpty()?null:Long.valueOf(id);
            deleting=true;updateSelection();save[0].setText("Сохраняем…");save[0].setEnabled(false);cancel.setEnabled(false);list.setEnabled(false);find.setEnabled(false);dialog.setCancelable(false);
            app.io.execute(()->{
                try{
                    android.database.sqlite.SQLiteDatabase database=app.store.getWritableDatabase();
                    database.beginTransaction();
                    try{
                        if(collection&&app.store.collection(property)==null)throw new IllegalStateException("Коллекция удалена");
                        if(!collection&&property!=null&&app.store.bookType(property)==null)throw new IllegalStateException("Тип удалён");
                        for(String target:targets){if(collection)app.store.setBookCollections(target,Collections.singletonList(property));else app.store.setBookType(target,property);}
                        database.setTransactionSuccessful();
                    }finally{database.endTransaction();}
                    runOnUiThread(()->{if(isDestroyed())return;dialog.dismiss();deleting=false;selecting=false;selected.clear();updateSelection();refresh();});
                }catch(Exception e){runOnUiThread(()->{
                    if(isDestroyed())return;deleting=false;updateSelection();save[0].setText("Сохранить");save[0].setEnabled(true);cancel.setEnabled(true);list.setEnabled(true);find.setEnabled(true);dialog.setCancelable(true);toast("Не удалось сохранить выбор. Попробуйте ещё раз.");
                });}
            });
        });
        actions.addView(cancel,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(0,-2,1);layout.setMarginStart(Ui.dp(this,8));actions.addView(save[0],layout);panel.addView(actions);
        find.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void afterTextChanged(Editable s){}public void onTextChanged(CharSequence s,int start,int before,int count){model.filter(s.toString());choicesAdapter.notifyDataSetChanged();}});
        update.run();showSheet(dialog);
    }
    private void chooseTypeFilter(){
        List<BookType> choices = new ArrayList<>(bookTypes);
        Set<Long> pending = new LinkedHashSet<>(typeFilterIds); boolean[] noType = {withoutType};
        android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = sheetPanel(dialog, "Типы книг");
        ListView list = new ListView(this); list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.LINE));list.setDividerHeight(Ui.dp(this,1));
        BaseAdapter choicesAdapter = new BaseAdapter() {
            public int getCount() { return choices.size() + 2; }
            public Object getItem(int p) { return p < 2 ? p == 0 ? "Все типы" : "Без типа" : choices.get(p - 2); }
            public long getItemId(int p) { return p; }
            public View getView(int p, View reuse, ViewGroup parent) {
                String label = p == 0 ? "Все типы" : p == 1 ? "Без типа" : choices.get(p - 2).name;
                boolean checked = p == 0 ? pending.isEmpty() && !noType[0] : p == 1 ? noType[0] : pending.contains(choices.get(p - 2).id);
                CheckedTextView row=Ui.choice(MainActivity.this,label,checked);row.setTextSize(15);row.setPadding(Ui.dp(MainActivity.this,4),Ui.dp(MainActivity.this,12),Ui.dp(MainActivity.this,4),Ui.dp(MainActivity.this,12));row.setTextColor(Ui.INK);row.setMinimumHeight(Ui.dp(MainActivity.this,58));row.setBackgroundColor(Ui.PAPER);
                {
                    android.util.TypedValue indicator = new android.util.TypedValue();
                    getTheme().resolveAttribute(android.R.attr.listChoiceIndicatorMultiple,indicator,true);
                    if(indicator.resourceId!=0)row.setCheckMarkDrawable(indicator.resourceId);
                    row.setCheckMarkTintList(android.content.res.ColorStateList.valueOf(Ui.GREEN));
                }
                return row;
            }
        };
        list.setAdapter(choicesAdapter);
        list.setOnItemClickListener((parent,view,index,id)->{
            if (index == 0) { pending.clear(); noType[0] = false; }
            else if (index == 1) noType[0] = !noType[0];
            else { long typeId = choices.get(index - 2).id; if (!pending.add(typeId)) pending.remove(typeId); }
            choicesAdapter.notifyDataSetChanged();
        });
        panel.addView(list,new LinearLayout.LayoutParams(-1,Math.min(Ui.dp(this,360),getResources().getDisplayMetrics().heightPixels/2)));
        Ui.gap(panel,12);
        Button cancel = Ui.quietAction(this,"Отмена",dialog::dismiss); cancel.setGravity(Gravity.CENTER);
        Button apply = Ui.primary(this,"Применить",()->{typeFilterIds.clear();typeFilterIds.addAll(pending);withoutType=noType[0];updateTypeFilter();adapter.filter(search.getText().toString());dialog.dismiss();});
        panel.addView(Ui.actionPair(this,apply,cancel));
        showSheet(dialog);
    }
    private void chooseSort(){
        BookSort[] choices=BookSort.values();int offset=collectionId>=0?1:0;String[] labels=new String[choices.length+offset];
        if(offset==1)labels[0]="Порядок в коллекции";
        for(int i=0;i<choices.length;i++)labels[i+offset]=choices[i].option;
        int selectedIndex=manualCollectionOrder?0:sortOrder.ordinal()+offset;
        new android.app.AlertDialog.Builder(this).setTitle("Сортировка книг")
            .setSingleChoiceItems(Ui.choices(this,labels,selectedIndex),selectedIndex,(dialog,index)->{
                manualCollectionOrder=offset==1&&index==0;
                if(!manualCollectionOrder)sortOrder=choices[index-offset];
                if(collectionId<0)getSharedPreferences("library_preferences",MODE_PRIVATE).edit().putString("sort_order",sortOrder.name()).apply();
                updateSortLabel();adapter.filter(search.getText().toString());dialog.dismiss();
            }).setNegativeButton("Закрыть",null).show();
    }
    private void updateSortLabel(){
        String label=manualCollectionOrder?"Порядок в коллекции":sortOrder.label;
        sortLabel.setText(label);Ui.withIcon(this,(Button)sortLabel,"sort",Ui.GREEN);
        sortLabel.setContentDescription("Сортировка: "+label+". Изменить порядок книг");
    }
    private void toggle(String isbn){if(deleting)return;if(!selected.add(isbn))selected.remove(isbn);updateSelection();}
    private void updateSelection(){
        selectButton.setText(selecting?"Отмена":"Выбрать");selectButton.setEnabled(!deleting);
        primaryAction.setText(deleting?"Сохраняем…":selecting?"Действия · "+selected.size():collectionId>=0?"Книги":"Книга");
        sortLabel.setVisibility(selecting?View.GONE:View.VISIBLE);
        primaryAction.setLayoutParams(new LinearLayout.LayoutParams(selecting?-1:-2,-2));
        primaryAction.setEnabled(!deleting&&(!selecting||!selected.isEmpty()));
        selectionBack.setEnabled(selecting);
        receipt.setVisibility(selecting?View.GONE:View.VISIBLE);
        adapter.notifyDataSetChanged();
    }
    private void confirmDelete(){
        if(deleting||selected.isEmpty())return;
        ArrayList<String> targets=new ArrayList<>(selected);
        new android.app.AlertDialog.Builder(this).setTitle(collectionId>=0?"Убрать книги из коллекции?":"Удалить выбранные книги?")
            .setMessage(collectionId>=0?"Выбрано книг: "+targets.size()+". Они останутся в библиотеке.":"Будет удалено книг: "+targets.size()+". Их обложки тоже будут удалены. Это действие нельзя отменить.")
            .setNegativeButton("Отмена",null).setPositiveButton(collectionId>=0?"Убрать":"Удалить",(dialog,which)->{
                if(deleting)return;deleting=true;updateSelection();
                app.io.execute(()->{try{if(collectionId>=0)app.store.removeFromCollection(collectionId,targets);else app.store.delete(targets);runOnUiThread(()->{if(isDestroyed())return;deleting=false;selecting=false;selected.clear();receipt.removeAllViews();updateSelection();refresh();});}
                catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;deleting=false;updateSelection();toast("Не удалось удалить книги. Попробуйте ещё раз.");});}});
            }).show();
    }
    private void toast(String s){if(!isDestroyed())Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){request++;if(adapter!=null&&adapter.filterTask!=null)adapter.filterTask.cancel(true);super.onDestroy();}
    private final class BookAdapter extends BaseAdapter{
        List<Book> all=new ArrayList<>();final List<Book> items=new ArrayList<>();
        private int filterRequest;
        private java.util.concurrent.Future<?> filterTask;
        private BookListIndex index;
        private List<Book> indexedBooks;
        private Map<String,BookType> indexedTypes;
        private Map<String,BookSeries> indexedSeries;
        private Map<String,BookSeries.Member> indexedMemberships;

        void filter(String query) {
            int token = ++filterRequest;
            if (filterTask != null) filterTask.cancel(true);
            BookListIndex.Query criteria = new BookListIndex.Query(query, statusFilter, typePage && typeFilterId != null ? Collections.singleton(typeFilterId) : typeFilterIds,
                withoutCover, withoutCollection, withoutType, booksWithCovers, collectedBooks);
            BookSort order = manualCollectionOrder ? null : sortOrder;
            List<Book> source = all;
            Map<String,BookType> types = bookTypeLabels;
            Map<String,BookSeries> series = seriesLabels;
            Map<String,BookSeries.Member> memberships = seriesMemberships;
            filterTask = app.filtering.submit(() -> {
                if (index == null || source != indexedBooks || types != indexedTypes
                    || series != indexedSeries || memberships != indexedMemberships) {
                    index = new BookListIndex(source, types, series, memberships);
                    indexedBooks = source; indexedTypes = types;
                    indexedSeries = series; indexedMemberships = memberships;
                }
                List<Book> result = index.filter(criteria, order);
                if (result == null) return;
                runOnUiThread(() -> {
                    if (isDestroyed() || token != filterRequest) return;
                    items.clear(); items.addAll(result);
                    renderFilter(criteria);
                });
            });
        }
        private void renderFilter(BookListIndex.Query query) {
            count.setText(!query.withoutCover && !query.withoutCollection && !query.withoutType
                && query.typeIds.isEmpty() && query.status == null && query.text.isEmpty()
                ? Ui.booksLabel(all.size()) : items.size() + " из " + Ui.booksLabel(all.size()));
            count.setContentDescription("Показано книг: " + items.size() + " из " + all.size());
            emptyTitle.setText(collectionId >= 0 && query.text.isEmpty() && query.status == null
                ? "В коллекции пока нет книг" : query.status != null ? "На этой полке пока пусто"
                : query.text.isEmpty() ? "Библиотека пока пуста" : "Ничего не найдено");
            if (query.withoutCollection) emptyTitle.setText(query.text.isEmpty()
                ? "Все книги распределены" : "Ничего не найдено");
            if (query.withoutCover) emptyTitle.setText(query.text.isEmpty() && !all.isEmpty()
                ? "У всех книг есть обложки" : "Ничего не найдено");
            notifyDataSetChanged();
        }
        public int getCount(){return items.size();}public Object getItem(int p){return items.get(p);}public long getItemId(int p){return p;}
        private final class BookRow {
            final LinearLayout row,words,titleLine;
            final ImageView cover;
            final TextView title,author,type,series,collection,badge,date;
            final CheckBox check;
            BookRow(){
                row=new LinearLayout(MainActivity.this);row.setMinimumHeight(Ui.dp(MainActivity.this,80));row.setGravity(Gravity.TOP);
                cover=new ImageView(MainActivity.this);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setBackground(Ui.surface(MainActivity.this,Ui.TINT,Ui.LINE,4));cover.setClipToOutline(true);cover.setContentDescription("Обложка книги");
                LinearLayout.LayoutParams coverLayout=new LinearLayout.LayoutParams(Ui.dp(MainActivity.this,48),Ui.dp(MainActivity.this,70));coverLayout.topMargin=Ui.dp(MainActivity.this,15);coverLayout.bottomMargin=Ui.dp(MainActivity.this,15);row.addView(cover,coverLayout);
                words=Ui.column(MainActivity.this);words.setPadding(Ui.dp(MainActivity.this,12),Ui.dp(MainActivity.this,15),0,Ui.dp(MainActivity.this,15));row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                titleLine=new LinearLayout(MainActivity.this);titleLine.setGravity(Gravity.TOP);words.addView(titleLine);
                title=Ui.text(MainActivity.this,"",15);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));title.setLineSpacing(0,1.35f);titleLine.addView(title);
                badge=Ui.text(MainActivity.this,"",11);badge.setSingleLine(true);badge.setPadding(Ui.dp(MainActivity.this,7),Ui.dp(MainActivity.this,3),Ui.dp(MainActivity.this,7),Ui.dp(MainActivity.this,3));titleLine.addView(badge);
                author=Ui.muted(MainActivity.this,"",13);author.setLineSpacing(0,1.4f);words.addView(author);date=Ui.muted(MainActivity.this,"",12);words.addView(date);
                type=Ui.muted(MainActivity.this,"",12);type.setCompoundDrawablePadding(Ui.dp(MainActivity.this,5));words.addView(type);
                series=Ui.muted(MainActivity.this,"",12);series.setCompoundDrawablePadding(Ui.dp(MainActivity.this,5));words.addView(series);
                collection=Ui.text(MainActivity.this,"",13);Ui.Symbol folder=new Ui.Symbol("folder",Ui.GREEN);folder.setBounds(0,0,Ui.dp(MainActivity.this,14),Ui.dp(MainActivity.this,14));collection.setCompoundDrawablesRelative(folder,null,null,null);collection.setCompoundDrawablePadding(Ui.dp(MainActivity.this,5));words.addView(collection);
                for(TextView text:new TextView[]{author,type,series,collection,date}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=Ui.dp(MainActivity.this,text==type||text==series||text==collection?7:5);text.setLayoutParams(lp);}
                check=new CheckBox(MainActivity.this);check.setClickable(false);check.setFocusable(false);check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(check);row.setTag(this);
            }
        }
        public View getView(int pos,View reuse,ViewGroup parent){
            BookRow views=reuse!=null&&reuse.getTag() instanceof BookRow?(BookRow)reuse.getTag():new BookRow();Book b=items.get(pos);
            BookType bookType=bookTypeLabels.get(b.id);BookSeries bookSeries=seriesLabels.get(b.id);BookSeries.Member membership=seriesMemberships.get(b.id);
            boolean narrow=getResources().getConfiguration().screenWidthDp<=360||getResources().getConfiguration().fontScale>=1.2f;
            if(views.badge.getParent()!=null)((ViewGroup)views.badge.getParent()).removeView(views.badge);if(narrow)views.words.addView(views.badge,views.words.indexOfChild(views.author)+1);else views.titleLine.addView(views.badge);views.titleLine.setOrientation(narrow?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
            views.title.setLayoutParams(new LinearLayout.LayoutParams(narrow?-1:0,-2,narrow?0:1));
            LinearLayout.LayoutParams badgeLayout=new LinearLayout.LayoutParams(-2,-2);if(narrow)badgeLayout.topMargin=Ui.dp(MainActivity.this,8);else badgeLayout.setMarginStart(Ui.dp(MainActivity.this,8));views.badge.setLayoutParams(badgeLayout);
            int coverWidth=narrow?42:48,coverHeight=narrow?60:70,vertical=narrow?18:15;LinearLayout.LayoutParams coverLayout=(LinearLayout.LayoutParams)views.cover.getLayoutParams();coverLayout.width=Ui.dp(MainActivity.this,coverWidth);coverLayout.height=Ui.dp(MainActivity.this,coverHeight);coverLayout.topMargin=coverLayout.bottomMargin=Ui.dp(MainActivity.this,vertical);views.cover.setLayoutParams(coverLayout);views.words.setPadding(Ui.dp(MainActivity.this,narrow?10:12),Ui.dp(MainActivity.this,vertical),0,Ui.dp(MainActivity.this,vertical));views.date.setText(ReadingDate.label(b.readOn));views.date.setVisibility(narrow&&b.status==ReadingStatus.READ&&!b.readOn.isEmpty()?View.VISIBLE:View.GONE);views.title.setText(b.title);views.badge.setVisibility(b.status==ReadingStatus.NONE?View.GONE:View.VISIBLE);views.badge.setText(b.status.label);views.badge.setTextColor(b.status.foreground);views.badge.setBackground(Ui.round(b.status.background,MainActivity.this));if(narrow){Ui.Symbol checkIcon=new Ui.Symbol(b.status==ReadingStatus.READ?"check":"bookmark",b.status.foreground);checkIcon.setBounds(0,0,Ui.dp(MainActivity.this,13),Ui.dp(MainActivity.this,13));views.badge.setCompoundDrawablesRelative(checkIcon,null,null,null);views.badge.setCompoundDrawablePadding(Ui.dp(MainActivity.this,5));}else views.badge.setCompoundDrawablesRelative(null,null,null,null);
            views.author.setText(b.author);views.author.setVisibility(b.author.isEmpty()?View.GONE:View.VISIBLE);
            views.type.setVisibility(bookType==null?View.GONE:View.VISIBLE);views.type.setText(bookType==null?"":bookType.name);
            if(bookType!=null){Ui.Symbol icon=new Ui.Symbol(bookType.icon,bookType.color);icon.setBounds(0,0,Ui.dp(MainActivity.this,16),Ui.dp(MainActivity.this,16));views.type.setCompoundDrawablesRelative(icon,null,null,null);views.type.setTextColor(bookType.color);}
            views.series.setVisibility(bookSeries==null?View.GONE:View.VISIBLE);views.series.setText(bookSeries==null?"":bookSeries.kind==BookSeries.PERIODICAL?bookSeries.name+(BookSeries.memberLabel(bookSeries,membership).isEmpty()?"":" · "+BookSeries.memberLabel(bookSeries,membership)):BookSeries.memberLabel(bookSeries,membership));
            if(bookSeries!=null){Ui.Symbol icon=new Ui.Symbol(bookSeries.icon(),Ui.GREEN);icon.setBounds(0,0,Ui.dp(MainActivity.this,14),Ui.dp(MainActivity.this,14));views.series.setCompoundDrawablesRelative(icon,null,null,null);}
            String collection=collectionLabels.get(b.id);boolean showCollection=collection!=null&&(collectionId<0||collection.equals("Выбрать коллекцию"));views.collection.setVisibility(showCollection?View.VISIBLE:View.GONE);views.collection.setText(collection);views.collection.setTextColor(Ui.GREEN);
            views.check.setVisibility(selecting?View.VISIBLE:View.GONE);views.check.setChecked(selected.contains(b.id));views.row.setBackground(Ui.round(selecting&&selected.contains(b.id)?Ui.TINT:Ui.PAPER,MainActivity.this));
            views.row.setContentDescription(b.title+(bookType==null?"":", тип "+bookType.name)+(bookSeries==null?"":", "+bookSeries.kindLabel()+" "+bookSeries.name)+(showCollection?", "+collection:"")+(b.status==ReadingStatus.NONE?"":", "+b.status.label)+(selecting?(selected.contains(b.id)?", выбрана":", не выбрана"):""));
            app.uiCache.bindCover(views.cover,b.id,app.store.cover(b.id),Ui.dp(MainActivity.this,120));return views.row;
        }
    }
}
