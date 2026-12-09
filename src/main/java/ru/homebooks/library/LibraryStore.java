package ru.homebooks.library;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;

public final class LibraryStore extends SQLiteOpenHelper {
    private final File covers;
    private final CoverJournal coverJournal;
    private final Context context;
    public LibraryStore(Context context) { this(context, "library.db"); }
    LibraryStore(Context context, String databaseName) {
        super(context, databaseName, null, 18);
        this.context=context.getApplicationContext();
        covers = new File(context.getFilesDir(), "covers");
        coverJournal = new CoverJournal(new File(context.getFilesDir(), "cover-journal/" + databaseName));
    }
    @Override public void onConfigure(SQLiteDatabase db){db.setForeignKeyConstraintsEnabled(true);}
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE books (isbn TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, author TEXT NOT NULL, added_at INTEGER NOT NULL, reading_status INTEGER NOT NULL DEFAULT 0, location INTEGER NOT NULL DEFAULT 0, read_on TEXT NOT NULL DEFAULT '', isbn_value TEXT NOT NULL DEFAULT '', publication_kind INTEGER NOT NULL DEFAULT 0 CHECK(publication_kind BETWEEN 0 AND 4), issn TEXT NOT NULL DEFAULT '', book_language INTEGER NOT NULL DEFAULT 0 CHECK(book_language BETWEEN 0 AND 3))");
        createCollections(db);
        migrateSingleCollection(db);
        createBookTypes(db);
        createReadingChallenges(db);
        createBookSeries(db);
        protectIsbn(db);
        CoverJournal.createTable(db);
        addCollectionOrder(db);
        ReadingMapStorage.createAndSeed(db,context);
    }
    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        if(from<2)db.execSQL("ALTER TABLE books ADD COLUMN reading_status INTEGER NOT NULL DEFAULT 0");
        if(from<3)createCollections(db);
        if(from<4)db.execSQL("ALTER TABLE books ADD COLUMN location INTEGER NOT NULL DEFAULT 0");
        if(from<5)db.execSQL("ALTER TABLE books ADD COLUMN read_on TEXT NOT NULL DEFAULT ''");
        if(from<6){db.execSQL("ALTER TABLE books ADD COLUMN isbn_value TEXT NOT NULL DEFAULT ''");db.execSQL("UPDATE books SET isbn_value=isbn WHERE isbn NOT LIKE 'local-%'");}
        if(from<7)migrateSingleCollection(db);
        if(from<8)createBookTypes(db);
        if(from<9)createReadingChallenges(db);
        if(from<10)createBookSeries(db);
        if(from<11)protectIsbn(db);
        if(from<12)CoverJournal.createTable(db);
        if(from<13){addCollectionOrder(db);clearPlaceholderAuthors(db);}
        if(from<14)db.execSQL("ALTER TABLE books ADD COLUMN publication_kind INTEGER NOT NULL DEFAULT 0 CHECK(publication_kind BETWEEN 0 AND 4)");
        if(from<15)ReadingMapStorage.createAndSeed(db,context);
        if(from<16)db.execSQL("ALTER TABLE books ADD COLUMN issn TEXT NOT NULL DEFAULT ''");
        if(from<18){
            // Preserve book IDs and their links while replacing the narrower v17 language column.
            db.execSQL("ALTER TABLE books ADD COLUMN book_language INTEGER NOT NULL DEFAULT 0 CHECK(book_language BETWEEN 0 AND 3)");
            if(from==17)db.execSQL("UPDATE books SET book_language=language");
        }
        if(to>18)throw new IllegalStateException("Migration required: " + from + " → " + to);
    }
    @Override public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        recoverCovers(db);
    }
    ReadingMapCatalog readingMaps(){
        SQLiteDatabase db=getReadableDatabase();db.beginTransaction();
        try{ReadingMapCatalog catalog=ReadingMapStorage.read(db);db.setTransactionSuccessful();return catalog;}
        finally{db.endTransaction();}
    }
    Map<String,Integer> readingMapReadCounts(){
        Map<String,Integer> result=new HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT n.map_id,COUNT(DISTINCT n.book_id) FROM reading_map_node_books n JOIN books b ON b.isbn=n.book_id WHERE b.reading_status=? GROUP BY n.map_id",new String[]{Integer.toString(ReadingStatus.READ.id)})){
            while(c.moveToNext())result.put(c.getString(0),c.getInt(1));
        }
        return result;
    }
    void replaceReadingMaps(ReadingMapCatalog catalog){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{ReadingMapStorage.replace(db,catalog);db.setTransactionSuccessful();}
        finally{db.endTransaction();}
    }
    private void protectIsbn(SQLiteDatabase db){
        // Triggers preserve legacy duplicates while preventing any new conflicting ISBN assignment.
        db.execSQL("CREATE INDEX IF NOT EXISTS books_isbn_value ON books(isbn_value)");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS books_isbn_insert BEFORE INSERT ON books WHEN NEW.isbn_value<>'' AND EXISTS(SELECT 1 FROM books WHERE isbn_value=NEW.isbn_value) BEGIN SELECT RAISE(ABORT,'ISBN already belongs to another book'); END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS books_isbn_update BEFORE UPDATE OF isbn_value,isbn ON books WHEN NEW.isbn_value<>'' AND (NEW.isbn_value<>OLD.isbn_value OR NEW.isbn<>OLD.isbn) AND EXISTS(SELECT 1 FROM books WHERE isbn_value=NEW.isbn_value AND isbn<>OLD.isbn) BEGIN SELECT RAISE(ABORT,'ISBN already belongs to another book'); END");
    }
    private void requireAvailableIsbn(Book book){
        if(book.isbn.isEmpty())return;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT 1 FROM books WHERE isbn_value=? AND isbn<>? LIMIT 1",new String[]{book.isbn,book.id})){
            if(c.moveToFirst())throw new IllegalStateException("ISBN already belongs to another book");
        }
    }
    private void createCollections(SQLiteDatabase db){
        db.execSQL("CREATE TABLE collections (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, name_key TEXT NOT NULL UNIQUE)");
        db.execSQL("CREATE TABLE collection_books (collection_id INTEGER NOT NULL REFERENCES collections(id) ON DELETE CASCADE, isbn TEXT NOT NULL REFERENCES books(isbn) ON DELETE CASCADE, PRIMARY KEY(collection_id,isbn))");
        db.execSQL("CREATE INDEX collection_books_isbn ON collection_books(isbn)");
    }
    private void migrateSingleCollection(SQLiteDatabase db){
        // Preserve every ambiguous old link until the owner explicitly picks one collection.
        db.execSQL("CREATE TABLE collection_choices (collection_id INTEGER NOT NULL REFERENCES collections(id) ON DELETE CASCADE, isbn TEXT NOT NULL REFERENCES books(isbn) ON DELETE CASCADE, PRIMARY KEY(collection_id,isbn))");
        db.execSQL("INSERT INTO collection_choices SELECT collection_id,isbn FROM collection_books WHERE isbn IN (SELECT isbn FROM collection_books GROUP BY isbn HAVING COUNT(*)>1)");
        db.execSQL("DELETE FROM collection_books WHERE isbn IN (SELECT isbn FROM collection_choices)");
        db.execSQL("CREATE UNIQUE INDEX one_collection_per_book ON collection_books(isbn)");
    }
    private static String withoutPlaceholderAuthor(String author){String value=author.trim();return value.equalsIgnoreCase("Не определено")||value.equalsIgnoreCase("Не определёно")?"":value;}
    private void clearPlaceholderAuthors(SQLiteDatabase db){
        try(Cursor c=db.rawQuery("SELECT isbn,author FROM books WHERE author<>''",null)){
            while(c.moveToNext())if(withoutPlaceholderAuthor(c.getString(1)).isEmpty()){ContentValues values=new ContentValues();values.put("author","");db.update("books",values,"isbn=?",new String[]{c.getString(0)});}
        }
    }
    private void addCollectionOrder(SQLiteDatabase db){
        for(String table:new String[]{"collection_books","collection_choices"}){
            db.execSQL("ALTER TABLE "+table+" ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0");
            try(Cursor c=db.rawQuery("SELECT l.collection_id,l.isbn FROM "+table+" l JOIN books b ON b.isbn=l.isbn ORDER BY l.collection_id,b.added_at DESC,b.isbn",null)){
                long group=Long.MIN_VALUE;int position=0;
                while(c.moveToNext()){if(group!=c.getLong(0)){group=c.getLong(0);position=0;}ContentValues values=new ContentValues();values.put("sort_order",position++);db.update(table,values,"collection_id=? AND isbn=?",new String[]{Long.toString(group),c.getString(1)});}
            }
        }
    }
    private long nextCollectionPosition(SQLiteDatabase db,long id){
        try(Cursor c=db.rawQuery("SELECT COALESCE(MAX(sort_order),-1)+1 FROM (SELECT sort_order FROM collection_books WHERE collection_id=? UNION ALL SELECT sort_order FROM collection_choices WHERE collection_id=?)",new String[]{Long.toString(id),Long.toString(id)})){c.moveToFirst();return c.getLong(0);}
    }
    public List<String> orderedCollectionBookIds(long id){
        List<String> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn FROM (SELECT isbn,sort_order FROM collection_books WHERE collection_id=? UNION SELECT isbn,sort_order FROM collection_choices WHERE collection_id=?) ORDER BY sort_order,isbn",new String[]{Long.toString(id),Long.toString(id)})){while(c.moveToNext())result.add(c.getString(0));}
        return result;
    }
    public void setCollectionBookOrder(long id,List<String> ids){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{
            if(collection(id)==null)throw new IllegalStateException("Коллекция удалена");
            List<String> current=orderedCollectionBookIds(id);
            if(ids.size()!=new HashSet<>(ids).size()||!new HashSet<>(current).equals(new HashSet<>(ids)))throw new IllegalStateException("Список книг изменился. Откройте порядок книг заново.");
            for(int i=0;i<ids.size();i++){ContentValues values=new ContentValues();values.put("sort_order",i);String[] args={Long.toString(id),ids.get(i)};db.update("collection_books",values,"collection_id=? AND isbn=?",args);db.update("collection_choices",values,"collection_id=? AND isbn=?",args);}
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private void createBookTypes(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS book_types (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, name_key TEXT NOT NULL UNIQUE, icon TEXT NOT NULL, color INTEGER NOT NULL UNIQUE)");
        db.execSQL("CREATE TABLE IF NOT EXISTS book_type_books (type_id INTEGER NOT NULL REFERENCES book_types(id) ON DELETE CASCADE, isbn TEXT NOT NULL UNIQUE REFERENCES books(isbn) ON DELETE CASCADE, PRIMARY KEY(type_id,isbn))");
        for(int i=0;i<BookType.DEFAULTS.length;i++){
            ContentValues values=new ContentValues();values.put("name",BookType.DEFAULTS[i][0]);values.put("name_key",BookType.DEFAULTS[i][0].toLowerCase(Locale.ROOT));values.put("icon",BookType.DEFAULTS[i][1]);values.put("color",BookType.PALETTE[i]);db.insertWithOnConflict("book_types",null,values,SQLiteDatabase.CONFLICT_IGNORE);
        }
    }
    private void createReadingChallenges(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS reading_challenges (year INTEGER PRIMARY KEY NOT NULL, goal INTEGER NOT NULL CHECK(goal BETWEEN 1 AND 999))");
    }
    private void createBookSeries(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS book_series (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, name_key TEXT NOT NULL UNIQUE, kind INTEGER NOT NULL CHECK(kind IN (0,1)), total_parts INTEGER CHECK(total_parts BETWEEN 1 AND 999))");
        db.execSQL("CREATE TABLE IF NOT EXISTS book_series_books (series_id INTEGER NOT NULL REFERENCES book_series(id) ON DELETE CASCADE, isbn TEXT NOT NULL UNIQUE REFERENCES books(isbn) ON DELETE CASCADE, position TEXT NOT NULL DEFAULT '', issue_number TEXT NOT NULL DEFAULT '', issue_date TEXT NOT NULL DEFAULT '', PRIMARY KEY(series_id,isbn))");
        db.execSQL("CREATE INDEX IF NOT EXISTS book_series_books_series ON book_series_books(series_id)");
    }
    public Map<Integer,Integer> readingChallenges(){
        Map<Integer,Integer> result=new LinkedHashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT year,goal FROM reading_challenges ORDER BY year DESC",null)){while(c.moveToNext())result.put(c.getInt(0),c.getInt(1));}
        return result;
    }
    public Integer readingChallenge(int year){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT goal FROM reading_challenges WHERE year=?",new String[]{Integer.toString(year)})){return c.moveToFirst()?c.getInt(0):null;}
    }
    public void setReadingChallenge(int year,int goal){
        if(year<1||year>9999||goal<1||goal>999)throw new IllegalArgumentException("Цель должна быть от 1 до 999 книг");
        ContentValues values=new ContentValues();values.put("year",year);values.put("goal",goal);
        getWritableDatabase().insertWithOnConflict("reading_challenges",null,values,SQLiteDatabase.CONFLICT_REPLACE);
    }
    public void deleteReadingChallenge(int year){getWritableDatabase().delete("reading_challenges","year=?",new String[]{Integer.toString(year)});}
    private String validSeriesName(String name){String value=name.trim();if(value.isEmpty()||value.length()>200)throw new IllegalArgumentException("Название должно содержать от 1 до 200 символов");return value;}
    public long createBookSeries(String name,int kind,Integer totalParts){
        name=validSeriesName(name);if(kind!=BookSeries.BOOKS&&kind!=BookSeries.PERIODICAL)throw new IllegalArgumentException("Неизвестный вид серии");if(kind==BookSeries.PERIODICAL)totalParts=null;if(totalParts!=null&&(totalParts<1||totalParts>999))throw new IllegalArgumentException("Количество частей должно быть от 1 до 999");
        ContentValues values=new ContentValues();values.put("name",name);values.put("name_key",name.toLowerCase(Locale.ROOT));values.put("kind",kind);if(totalParts==null)values.putNull("total_parts");else values.put("total_parts",totalParts);return getWritableDatabase().insertOrThrow("book_series",null,values);
    }
    public void updateBookSeries(long id,String name,Integer totalParts){
        BookSeries current=bookSeries(id);if(current==null)throw new IllegalStateException("Серия удалена");name=validSeriesName(name);if(current.kind==BookSeries.PERIODICAL)totalParts=null;if(totalParts!=null&&(totalParts<1||totalParts>999))throw new IllegalArgumentException("Количество частей должно быть от 1 до 999");
        ContentValues values=new ContentValues();values.put("name",name);values.put("name_key",name.toLowerCase(Locale.ROOT));if(totalParts==null)values.putNull("total_parts");else values.put("total_parts",totalParts);if(getWritableDatabase().update("book_series",values,"id=?",new String[]{Long.toString(id)})!=1)throw new IllegalStateException("Серия удалена");
    }
    public long saveBookSeriesWithMembers(long id,String name,int kind,Integer totalParts,Collection<String> bookIds){
        name=validSeriesName(name);if(kind!=BookSeries.BOOKS&&kind!=BookSeries.PERIODICAL)throw new IllegalArgumentException("Неизвестный вид серии");if(kind==BookSeries.PERIODICAL)totalParts=null;if(totalParts!=null&&(totalParts<1||totalParts>999))throw new IllegalArgumentException("Количество частей должно быть от 1 до 999");
        Set<String> target=new LinkedHashSet<>();if(bookIds!=null)for(String bookId:bookIds){if(!Book.validId(bookId))throw new IllegalArgumentException("Некорректная книга");target.add(bookId);}
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{
            if(id<0){ContentValues values=new ContentValues();values.put("name",name);values.put("name_key",name.toLowerCase(Locale.ROOT));values.put("kind",kind);if(totalParts==null)values.putNull("total_parts");else values.put("total_parts",totalParts);id=db.insertOrThrow("book_series",null,values);}
            else{try(Cursor c=db.rawQuery("SELECT kind FROM book_series WHERE id=?",new String[]{Long.toString(id)})){if(!c.moveToFirst())throw new IllegalStateException("Серия удалена");if(c.getInt(0)!=kind)throw new IllegalArgumentException("Нельзя изменить вид серии");}ContentValues values=new ContentValues();values.put("name",name);values.put("name_key",name.toLowerCase(Locale.ROOT));if(totalParts==null)values.putNull("total_parts");else values.put("total_parts",totalParts);if(db.update("book_series",values,"id=?",new String[]{Long.toString(id)})!=1)throw new IllegalStateException("Серия удалена");}
            Set<String> current=new LinkedHashSet<>();try(Cursor c=db.rawQuery("SELECT isbn FROM book_series_books WHERE series_id=?",new String[]{Long.toString(id)})){while(c.moveToNext())current.add(c.getString(0));}
            for(String bookId:current)if(!target.contains(bookId))db.delete("book_series_books","series_id=? AND isbn=?",new String[]{Long.toString(id),bookId});
            for(String bookId:target){if(current.contains(bookId))continue;try(Cursor c=db.rawQuery("SELECT 1 FROM books WHERE isbn=?",new String[]{bookId})){if(!c.moveToFirst())throw new IllegalStateException("Книга удалена");}db.delete("book_series_books","isbn=?",new String[]{bookId});ContentValues link=new ContentValues();link.put("series_id",id);link.put("isbn",bookId);link.put("position","");link.put("issue_number","");link.put("issue_date","");db.insertOrThrow("book_series_books",null,link);}
            db.setTransactionSuccessful();return id;
        }finally{db.endTransaction();}
    }
    public void deleteBookSeries(long id){getWritableDatabase().delete("book_series","id=?",new String[]{Long.toString(id)});}
    public List<BookSeries> bookSeries(){
        Map<Long,BookSeries> result=new LinkedHashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT s.id,s.name,s.kind,s.total_parts,m.isbn,m.position,m.issue_number,m.issue_date FROM book_series s LEFT JOIN book_series_books m ON m.series_id=s.id ORDER BY s.name_key,m.isbn",null)){
            while(c.moveToNext()){long id=c.getLong(0);BookSeries series=result.get(id);if(series==null){series=new BookSeries(id,c.getString(1),c.getInt(2),c.isNull(3)?null:c.getInt(3),Collections.emptyList());result.put(id,series);}if(!c.isNull(4))series.members.add(new BookSeries.Member(c.getString(4),c.getString(5),c.getString(6),c.getString(7)));}
        }return new ArrayList<>(result.values());
    }
    public BookSeries bookSeries(long id){for(BookSeries series:bookSeries())if(series.id==id)return series;return null;}
    public Map<String,BookSeries> bookSeriesLabels(){Map<String,BookSeries> result=new HashMap<>();for(BookSeries series:bookSeries())for(BookSeries.Member member:series.members)result.put(member.bookId,series);return result;}
    public BookSeries.Member bookSeriesMembership(String isbn){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn,position,issue_number,issue_date FROM book_series_books WHERE isbn=?",new String[]{isbn})){return c.moveToFirst()?new BookSeries.Member(c.getString(0),c.getString(1),c.getString(2),c.getString(3)):null;}
    }
    public Map<String,BookSeries.Member> bookSeriesMemberships(){Map<String,BookSeries.Member> result=new HashMap<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn,position,issue_number,issue_date FROM book_series_books",null)){while(c.moveToNext())result.put(c.getString(0),new BookSeries.Member(c.getString(0),c.getString(1),c.getString(2),c.getString(3)));}return result;}
    public Long bookSeriesIdForBook(String isbn){try(Cursor c=getReadableDatabase().rawQuery("SELECT series_id FROM book_series_books WHERE isbn=?",new String[]{isbn})){return c.moveToFirst()?c.getLong(0):null;}}
    public Set<String> seriesBookIds(){Set<String> result=new HashSet<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn FROM book_series_books",null)){while(c.moveToNext())result.add(c.getString(0));}return result;}
    public void setBookSeries(String isbn,Long seriesId,String position,String issueNumber,String issueDate){
        position=position==null?"":position.trim();issueNumber=issueNumber==null?"":issueNumber.trim();issueDate=issueDate==null?"":issueDate.trim();if(position.length()>40||issueNumber.length()>40||!ReadingDate.valid(issueDate))throw new IllegalArgumentException("Некорректные данные серии");
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{if(find(isbn)==null)throw new IllegalStateException("Книга удалена");db.delete("book_series_books","isbn=?",new String[]{isbn});if(seriesId!=null){BookSeries series=bookSeries(seriesId);if(series==null)throw new IllegalStateException("Серия удалена");ContentValues values=new ContentValues();values.put("series_id",seriesId);values.put("isbn",isbn);values.put("position",series.kind==BookSeries.BOOKS?position:"");values.put("issue_number",series.kind==BookSeries.PERIODICAL?issueNumber:"");values.put("issue_date",series.kind==BookSeries.PERIODICAL?issueDate:"");db.insertOrThrow("book_series_books",null,values);}db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    public Map<String,String> collectionLabels(){
        Map<String,String> labels=new HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT links.isbn,c.name FROM (SELECT * FROM collection_books UNION SELECT * FROM collection_choices) links JOIN collections c ON c.id=links.collection_id ORDER BY c.name_key",null)){
            while(c.moveToNext()){String key=c.getString(0);labels.put(key,labels.containsKey(key)?"Выбрать коллекцию":c.getString(1));}
        }return labels;
    }
    public Set<String> pendingCollectionBooks(){
        Set<String> ids=new LinkedHashSet<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn FROM collection_choices GROUP BY isbn HAVING COUNT(*)>1 ORDER BY isbn",null)){while(c.moveToNext())ids.add(c.getString(0));}return ids;
    }
    private String validCollectionName(String name){
        String value=name.trim();if(value.isEmpty()||value.length()>200)throw new IllegalArgumentException("Название должно содержать от 1 до 200 символов");return value;
    }
    public long createCollection(String name){
        name=validCollectionName(name);ContentValues v=new ContentValues();v.put("name",name);v.put("name_key",name.toLowerCase(Locale.ROOT));return getWritableDatabase().insertOrThrow("collections",null,v);
    }
    public void renameCollection(long id,String name){
        name=validCollectionName(name);ContentValues v=new ContentValues();v.put("name",name);v.put("name_key",name.toLowerCase(Locale.ROOT));
        if(getWritableDatabase().update("collections",v,"id=?",new String[]{Long.toString(id)})!=1)throw new IllegalStateException("Коллекция удалена");
    }
    public void deleteCollection(long id){getWritableDatabase().delete("collections","id=?",new String[]{Long.toString(id)});}
    public List<BookCollection> collections(){
        Map<Long,BookCollection> result=new LinkedHashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT c.id,c.name,links.isbn FROM collections c LEFT JOIN (SELECT collection_id,isbn,sort_order FROM collection_books UNION SELECT collection_id,isbn,sort_order FROM collection_choices) links ON links.collection_id=c.id ORDER BY c.name_key,links.sort_order,links.isbn",null)){
            while(c.moveToNext()){long id=c.getLong(0);BookCollection group=result.get(id);if(group==null){group=new BookCollection(id,c.getString(1),Collections.emptyList());result.put(id,group);}if(!c.isNull(2))group.isbns.add(c.getString(2));}
        }return new ArrayList<>(result.values());
    }
    public Set<String> collectedBookIds(){
        Set<String> ids=new HashSet<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn FROM collection_books UNION SELECT isbn FROM collection_choices",null)){while(c.moveToNext())ids.add(c.getString(0));}
        return ids;
    }
    public void saveWithCollections(Book book,Collection<Long> ids){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{saveEdited(book);setBookCollections(book.id,ids);db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    public List<String> collectionIsbns(long id){
        return orderedCollectionBookIds(id);
    }
    public BookCollection collection(long id){
        BookCollection group=null;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT c.id,c.name,l.isbn FROM collections c LEFT JOIN (SELECT collection_id,isbn,sort_order FROM collection_books WHERE collection_id=? UNION SELECT collection_id,isbn,sort_order FROM collection_choices WHERE collection_id=?) l ON l.collection_id=c.id WHERE c.id=? ORDER BY l.sort_order,l.isbn",new String[]{Long.toString(id),Long.toString(id),Long.toString(id)})){
            while(c.moveToNext()){if(group==null)group=new BookCollection(c.getLong(0),c.getString(1),Collections.emptyList());if(!c.isNull(2))group.isbns.add(c.getString(2));}
        }return group;
    }
    // Keep reads for a collection bounded by its membership; never publish these as full UI snapshots.
    private static final String COLLECTION_MEMBERS="SELECT isbn FROM collection_books WHERE collection_id=? UNION SELECT isbn FROM collection_choices WHERE collection_id=?";
    private static String[] collectionArgs(long id){return new String[]{Long.toString(id),Long.toString(id)};}
    public List<Book> collectionBooks(long id){
        List<Book> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn,title,author,added_at,reading_status,location,read_on,isbn_value,publication_kind,issn,book_language FROM books WHERE isbn IN ("+COLLECTION_MEMBERS+") ORDER BY added_at DESC,isbn",collectionArgs(id))){while(c.moveToNext())result.add(read(c));}
        return result;
    }
    public Map<String,String> collectionLabelsForCollection(long id){
        Map<String,String> result=new HashMap<>();String selected=" WHERE isbn IN ("+COLLECTION_MEMBERS+")";
        String value=Long.toString(id);
        try(Cursor c=getReadableDatabase().rawQuery("SELECT l.isbn,c.name FROM (SELECT collection_id,isbn,sort_order FROM collection_books"+selected+" UNION SELECT collection_id,isbn,sort_order FROM collection_choices"+selected+") l JOIN collections c ON c.id=l.collection_id ORDER BY c.name_key",new String[]{value,value,value,value})){
            while(c.moveToNext()){String book=c.getString(0);result.put(book,result.containsKey(book)?"Выбрать коллекцию":c.getString(1));}
        }return result;
    }
    public List<BookType> bookTypesForCollection(long id){
        Map<Long,BookType> result=new LinkedHashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT t.id,t.name,t.icon,t.color,b.isbn FROM book_types t LEFT JOIN book_type_books b ON b.type_id=t.id AND b.isbn IN ("+COLLECTION_MEMBERS+") ORDER BY t.name_key,b.isbn",collectionArgs(id))){
            while(c.moveToNext()){long key=c.getLong(0);BookType type=result.get(key);if(type==null){type=new BookType(key,c.getString(1),c.getString(2),c.getInt(3),Collections.emptyList());result.put(key,type);}if(!c.isNull(4))type.bookIds.add(c.getString(4));}
        }return new ArrayList<>(result.values());
    }
    public List<BookSeries> bookSeriesForCollection(long id){
        Map<Long,BookSeries> result=new LinkedHashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT s.id,s.name,s.kind,s.total_parts,m.isbn,m.position,m.issue_number,m.issue_date FROM book_series_books m JOIN book_series s ON s.id=m.series_id WHERE m.isbn IN ("+COLLECTION_MEMBERS+") ORDER BY s.name_key,m.isbn",collectionArgs(id))){
            while(c.moveToNext()){long key=c.getLong(0);BookSeries series=result.get(key);if(series==null){series=new BookSeries(key,c.getString(1),c.getInt(2),c.isNull(3)?null:c.getInt(3),Collections.emptyList());result.put(key,series);}series.members.add(new BookSeries.Member(c.getString(4),c.getString(5),c.getString(6),c.getString(7)));}
        }return new ArrayList<>(result.values());
    }
    public void saveCollection(long id,String name,List<String> ids){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{renameCollection(id,name);setCollectionBookOrder(id,ids);db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    public void setCollectionBooks(long id,Collection<String> isbns){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            if(collection(id)==null)throw new IllegalStateException("Коллекция удалена");
            Set<String> targets=new LinkedHashSet<>(isbns);
            for(String isbn:orderedCollectionBookIds(id))if(!targets.contains(isbn)){db.delete("collection_books","collection_id=? AND isbn=?",new String[]{Long.toString(id),isbn});db.delete("collection_choices","collection_id=? AND isbn=?",new String[]{Long.toString(id),isbn});}
            for(String isbn:targets)setBookCollections(isbn,Collections.singletonList(id));
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public void setBookCollections(String isbn,Collection<Long> collectionIds){
        if(new HashSet<>(collectionIds).size()>1)throw new IllegalArgumentException("Выберите одну коллекцию");
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            if(find(isbn)==null)throw new IllegalStateException("Книга удалена");
            Long previousId=null,previousPosition=null;
            try(Cursor c=db.rawQuery("SELECT collection_id,sort_order FROM collection_books WHERE isbn=?",new String[]{isbn})){if(c.moveToFirst()){previousId=c.getLong(0);previousPosition=c.getLong(1);}}
            db.delete("collection_books","isbn=?",new String[]{isbn});
            db.delete("collection_choices","isbn=?",new String[]{isbn});
            for(long id:new LinkedHashSet<>(collectionIds)){ContentValues values=new ContentValues();values.put("isbn",isbn);values.put("collection_id",id);values.put("sort_order",previousId!=null&&previousId==id?previousPosition:nextCollectionPosition(db,id));db.insertOrThrow("collection_books",null,values);}
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public void removeFromCollection(long id,Collection<String> isbns){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{for(String isbn:isbns){db.delete("collection_books","collection_id=? AND isbn=?",new String[]{Long.toString(id),isbn});db.delete("collection_choices","collection_id=? AND isbn=?",new String[]{Long.toString(id),isbn});}db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    private String validBookTypeName(String name){
        String value=name.trim();if(value.isEmpty()||value.length()>80)throw new IllegalArgumentException("Название должно содержать от 1 до 80 символов");return value;
    }
    public long createBookType(String name,String icon,int color){
        name=validBookTypeName(name);if(!BookType.validIcon(icon))throw new IllegalArgumentException("Неизвестная иконка");
        ContentValues values=new ContentValues();values.put("name",name);values.put("name_key",name.toLowerCase(Locale.ROOT));values.put("icon",icon);values.put("color",BookType.opaque(color));
        return getWritableDatabase().insertOrThrow("book_types",null,values);
    }
    public void updateBookType(long id,String name,String icon,int color){
        name=validBookTypeName(name);if(!BookType.validIcon(icon))throw new IllegalArgumentException("Неизвестная иконка");
        ContentValues values=new ContentValues();values.put("name",name);values.put("name_key",name.toLowerCase(Locale.ROOT));values.put("icon",icon);values.put("color",BookType.opaque(color));
        if(getWritableDatabase().update("book_types",values,"id=?",new String[]{Long.toString(id)})!=1)throw new IllegalStateException("Тематика удалена");
    }
    public void deleteBookType(long id){getWritableDatabase().delete("book_types","id=?",new String[]{Long.toString(id)});}
    public List<BookType> bookTypes(){
        Map<Long,BookType> result=new LinkedHashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT t.id,t.name,t.icon,t.color,b.isbn FROM book_types t LEFT JOIN book_type_books b ON b.type_id=t.id ORDER BY t.name_key,b.isbn",null)){
            while(c.moveToNext()){long id=c.getLong(0);BookType type=result.get(id);if(type==null){type=new BookType(id,c.getString(1),c.getString(2),c.getInt(3),Collections.emptyList());result.put(id,type);}if(!c.isNull(4))type.bookIds.add(c.getString(4));}
        }return new ArrayList<>(result.values());
    }
    public BookType bookType(long id){for(BookType type:bookTypes())if(type.id==id)return type;return null;}
    public List<String> bookTypeBookIds(long id){
        List<String> result=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn FROM book_type_books WHERE type_id=? ORDER BY isbn",new String[]{Long.toString(id)})){while(c.moveToNext())result.add(c.getString(0));}return result;
    }
    public Map<String,BookType> bookTypeLabels(){
        Map<String,BookType> result=new HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT links.isbn,t.id,t.name,t.icon,t.color FROM book_type_books links JOIN book_types t ON t.id=links.type_id",null)){
            while(c.moveToNext())result.put(c.getString(0),new BookType(c.getLong(1),c.getString(2),c.getString(3),c.getInt(4),Collections.emptyList()));
        }return result;
    }
    public Long bookTypeIdForBook(String isbn){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT type_id FROM book_type_books WHERE isbn=?",new String[]{isbn})){return c.moveToFirst()?c.getLong(0):null;}
    }
    public Set<String> typedBookIds(){
        Set<String> result=new HashSet<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn FROM book_type_books",null)){while(c.moveToNext())result.add(c.getString(0));}return result;
    }
    public void setBookType(String isbn,Long typeId){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{
            if(find(isbn)==null)throw new IllegalStateException("Книга удалена");
            db.delete("book_type_books","isbn=?",new String[]{isbn});
            if(typeId!=null){ContentValues values=new ContentValues();values.put("type_id",typeId);values.put("isbn",isbn);db.insertOrThrow("book_type_books",null,values);}
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public void setBookTypeBooks(long typeId,Collection<String> bookIds){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{
            if(bookType(typeId)==null)throw new IllegalStateException("Тематика удалена");
            db.delete("book_type_books","type_id=?",new String[]{Long.toString(typeId)});
            for(String isbn:new LinkedHashSet<>(bookIds)){db.delete("book_type_books","isbn=?",new String[]{isbn});ContentValues values=new ContentValues();values.put("type_id",typeId);values.put("isbn",isbn);db.insertOrThrow("book_type_books",null,values);}
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public void saveWithCollectionsAndType(Book book,Collection<Long> collectionIds,Long typeId){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{saveEdited(book);setBookCollections(book.id,collectionIds);setBookType(book.id,typeId);db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    public void saveWithCollectionsTypeAndSeries(Book book,Collection<Long> collectionIds,Long typeId,Long seriesId,String position,String issueNumber,String issueDate){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{saveEdited(book);setBookCollections(book.id,collectionIds);setBookType(book.id,typeId);setBookSeries(book.id,seriesId,position,issueNumber,issueDate);db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    private void mergeCollections(List<BookCollection> groups,Set<String> preserve){
        for(BookCollection group:groups){
            long id=-1;for(BookCollection current:collections())if(current.name.toLowerCase(Locale.ROOT).equals(group.name.toLowerCase(Locale.ROOT))){id=current.id;break;}
            if(id<0)id=createCollection(group.name);
            long position=nextCollectionPosition(getWritableDatabase(),id);
            for(String code:group.isbns){
                if(preserve.contains(code))continue;
                SQLiteDatabase db=getWritableDatabase();
                ContentValues values=new ContentValues();values.put("collection_id",id);values.put("isbn",code);values.put("sort_order",position++);
                db.insertWithOnConflict("collection_choices",null,values,SQLiteDatabase.CONFLICT_IGNORE);
            }
        }
    }
    private void mergeBookTypes(List<BookType> incoming,Set<String> preserve){
        for(BookType item:incoming){
            BookType target=null;for(BookType current:bookTypes())if(current.name.equalsIgnoreCase(item.name)){target=current;break;}
            if(target==null){int color=item.color;Set<Integer> used=new HashSet<>();for(BookType current:bookTypes())used.add(current.color);if(used.contains(color)){int[] suggestions=BookType.suggestions(bookTypes(),1);if(suggestions.length==0)continue;color=suggestions[0];}long id=createBookType(item.name,BookType.validIcon(item.icon)?item.icon:"tag",color);target=bookType(id);}
            for(String isbn:item.bookIds)if(!preserve.contains(isbn)&&find(isbn)!=null)setBookType(isbn,target.id);
        }
    }
    private void mergeBookSeries(BookSeries incoming,Set<String> preserve){BookSeries target=null;for(BookSeries current:bookSeries())if(current.name.equalsIgnoreCase(incoming.name)){target=current;break;}if(target==null){long id=createBookSeries(incoming.name,incoming.kind,incoming.totalParts);target=bookSeries(id);}if(target==null||target.kind!=incoming.kind)return;for(BookSeries.Member member:incoming.members)if(!preserve.contains(member.bookId)&&find(member.bookId)!=null)setBookSeries(member.bookId,target.id,member.position,member.issueNumber,member.issueDate);}
    public List<Book> all() {
        List<Book> books = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT isbn,title,author,added_at,reading_status,location,read_on,isbn_value,publication_kind,issn,book_language FROM books ORDER BY added_at DESC, isbn", null)) {
            while (c.moveToNext()) books.add(read(c));
        }
        return books;
    }
    public Map<BookKind,Integer> bookKindCounts(){
        Map<BookKind,Integer> counts=new EnumMap<>(BookKind.class);
        for(BookKind kind:BookKind.values())counts.put(kind,0);
        try(Cursor c=getReadableDatabase().rawQuery("SELECT publication_kind,COUNT(*) FROM books GROUP BY publication_kind",null)){
            while(c.moveToNext())counts.put(BookKind.fromId(c.getInt(0)),c.getInt(1));
        }
        return counts;
    }
    public Book find(String isbn) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT isbn,title,author,added_at,reading_status,location,read_on,isbn_value,publication_kind,issn,book_language FROM books WHERE isbn=?", new String[]{isbn})) {
            return c.moveToFirst() ? read(c) : null;
        }
    }
    // The legacy SQLite column "isbn" stores the stable key: ISBN or local UUID.
    private Book read(Cursor c) { return new Book(c.getString(0),c.getString(7), c.getString(1), c.getString(2), c.getLong(3), ReadingStatus.fromId(c.getInt(4)),BookLocation.fromId(c.getInt(5)),c.getString(6),BookKind.fromId(c.getInt(8)),c.getString(9),BookLanguage.fromId(c.getInt(10))); }
    public Book findByIsbn(String isbn){
        if(Isbn.normalize(isbn)==null)return null;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT isbn,title,author,added_at,reading_status,location,read_on,isbn_value,publication_kind,issn,book_language FROM books WHERE isbn_value=? ORDER BY added_at LIMIT 1",new String[]{Isbn.normalize(isbn)})){return c.moveToFirst()?read(c):null;}
    }
    public File cover(String isbn) {
        if (!Book.validId(isbn)) throw new IllegalArgumentException("Invalid ISBN");
        return new File(covers, isbn + ".jpg");
    }
    public void save(Book book) { save(book,false); }
    public void saveEdited(Book book) { save(book,true); }
    private void save(Book book,boolean editing) {
        if (!Book.validId(book.id) || (!book.isbn.isEmpty()&&!book.isbn.equals(Isbn.normalize(book.isbn))) || book.title.trim().isEmpty()) throw new IllegalArgumentException("Invalid book");
        ContentValues values = new ContentValues();
        if(editing){values.put("book_language",book.language.id);values.put("issn",book.issn);values.put("publication_kind",book.kind.id);values.put("read_on",book.readOn);values.put("location",book.location.id);values.put("isbn_value",book.isbn);}
        values.put("title", book.title.trim()); values.put("author", withoutPlaceholderAuthor(book.author));
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Book previous=find(book.id);
            if(previous==null||(editing&&!previous.isbn.equals(book.isbn)))requireAvailableIsbn(book);
            if (db.update("books", values, "isbn=?", new String[]{book.id}) == 0) {
                values.put("book_language",book.language.id);values.put("issn",book.issn);values.put("publication_kind",book.kind.id);values.put("isbn_value",book.isbn);values.put("read_on",book.readOn);values.put("isbn", book.id); values.put("added_at", book.addedAt);values.put("reading_status",book.status.id);values.put("location",book.location.id);
                db.insertOrThrow("books", null, values);
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    public void setLocation(String isbn,BookLocation location){
        ContentValues values=new ContentValues();values.put("location",location.id);
        if(getWritableDatabase().update("books",values,"isbn=?",new String[]{isbn})!=1)throw new IllegalStateException("Book no longer exists");
    }
    public void setStatus(String isbn, ReadingStatus status) {
        ContentValues values=new ContentValues();values.put("reading_status",status.id);
        if(getWritableDatabase().update("books",values,"isbn=?",new String[]{isbn})!=1)throw new IllegalStateException("Book no longer exists");
    }
    public void setReading(String isbn,ReadingStatus status,String readOn){
        if(!ReadingDate.valid(readOn))throw new IllegalArgumentException("Invalid reading date");
        ContentValues values=new ContentValues();values.put("reading_status",status.id);values.put("read_on",readOn);
        if(getWritableDatabase().update("books",values,"isbn=?",new String[]{isbn})!=1)throw new IllegalStateException("Book no longer exists");
    }
    /** Deletes exactly the selected ISBNs in one transaction, then removes their covers. */
    public int delete(Collection<String> selected) {
        recoverCovers(getWritableDatabase());
        Set<String> isbns = new LinkedHashSet<>(selected);
        for (String isbn : isbns) {
            if (!Book.validId(isbn)) throw new IllegalArgumentException("Invalid ISBN");
        }
        SQLiteDatabase db = getWritableDatabase();
        int removed = 0;
        db.beginTransaction();
        try {
            for (String isbn : isbns) removed += db.delete("books", "isbn=?", new String[]{isbn});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        for (String isbn : isbns) new AtomicFile(cover(isbn)).delete();
        return removed;
    }
    /** Merge only missing ISBNs; existing books and covers remain intact. */
    interface RestoreProgress { void update(int done,int total,String stage); }
    public int restoreMissing(LibraryBackup.Archive archive) throws IOException {
        return restoreMissing(archive,(done,total,stage)->{});
    }
    public int restoreMissing(LibraryBackup.Archive archive,RestoreProgress progress) throws IOException {
        SQLiteDatabase db=getWritableDatabase();List<File> written=new ArrayList<>();int added=0;boolean committed=false,successful=false;
        int done=0,total=archive.books.size()+archive.collections.size()+archive.bookTypes.size()+archive.series.size()+archive.readingChallenges.size()+(archive.readingMaps.routes.isEmpty()?0:1)+1;
        progress.update(0,total,"Книги: 0 из "+archive.books.size());
        db.beginTransaction();
        try {
            for(Book book:archive.books){
                Book existing=find(book.id);
                if(existing!=null&&existing.isbn.isEmpty()&&!book.isbn.isEmpty()){
                    requireAvailableIsbn(book);
                    ContentValues extra=new ContentValues();extra.put("isbn_value",book.isbn);db.update("books",extra,"isbn=?",new String[]{book.id});
                }
                fillMissingBookDetails(book,existing);
                if(existing==null){
                File source=archive.cover(book.id),target=cover(book.id);
                if(source.isFile()&&!target.exists()){
                    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                    try(InputStream in=new FileInputStream(source)){byte[] buffer=new byte[16384];int n;while((n=in.read(buffer))!=-1)bytes.write(buffer,0,n);}
                    saveCover(book.id,bytes.toByteArray());written.add(target);
                }
                save(book);added++;
                }
                done++;progress.update(done,total,"Книги: "+done+" из "+archive.books.size());
            }
            Set<String> preserve=collectedBookIds(),preserveTypes=typedBookIds(),preserveSeries=seriesBookIds();
            int groupsDone=0;
            for(BookCollection group:archive.collections){
                mergeCollections(Collections.singletonList(group),preserve);groupsDone++;
                progress.update(++done,total,"Коллекции: "+groupsDone+" из "+archive.collections.size());
            }
            int typesDone=0;
            for(BookType type:archive.bookTypes){mergeBookTypes(Collections.singletonList(type),preserveTypes);typesDone++;progress.update(++done,total,"Тематики: "+typesDone+" из "+archive.bookTypes.size());}
            int seriesDone=0;
            for(BookSeries item:archive.series){mergeBookSeries(item,preserveSeries);seriesDone++;progress.update(++done,total,"Серии: "+seriesDone+" из "+archive.series.size());}
            int goalsDone=0;
            for(Map.Entry<Integer,Integer> challenge:archive.readingChallenges.entrySet()){if(readingChallenge(challenge.getKey())==null)setReadingChallenge(challenge.getKey(),challenge.getValue());goalsDone++;progress.update(++done,total,"Цели чтения: "+goalsDone+" из "+archive.readingChallenges.size());}
            if(!archive.readingMaps.routes.isEmpty()){
                ReadingMapStorage.merge(db,archive.readingMaps);
                progress.update(++done,total,"Карты чтения восстановлены");
            }
            db.execSQL("INSERT OR IGNORE INTO collection_books (collection_id,isbn,sort_order) SELECT collection_id,isbn,sort_order FROM collection_choices WHERE isbn IN (SELECT isbn FROM collection_choices GROUP BY isbn HAVING COUNT(*)=1)");
            db.execSQL("DELETE FROM collection_choices WHERE isbn IN (SELECT isbn FROM collection_books)");
            progress.update(done,total,"Завершаем сохранение…");
            db.setTransactionSuccessful();successful=true;
        } finally {
            try{db.endTransaction();committed=successful;}
            finally{if(!committed)for(File file:written)new AtomicFile(file).delete();}
        }
        progress.update(total,total,"Библиотека восстановлена");
        return added;
    }
    public int importMissing(List<Book> books) {
        SQLiteDatabase db=getWritableDatabase();int added=0;db.beginTransaction();
        try{for(Book book:books){Book existing=find(book.id);if(existing==null){save(book);added++;}else fillMissingBookDetails(book,existing);}db.setTransactionSuccessful();}
        finally{db.endTransaction();}return added;
    }
    private void fillMissingBookDetails(Book incoming, Book existing) {
        if (existing == null) return;
        ContentValues values = new ContentValues();
        if (existing.issn.isEmpty() && !incoming.issn.isEmpty()) values.put("issn", incoming.issn);
        if (existing.language == BookLanguage.UNSPECIFIED && incoming.language != BookLanguage.UNSPECIFIED) {
            values.put("book_language", incoming.language.id);
        }
        if (values.size() > 0) getWritableDatabase().update("books", values, "isbn=?", new String[]{existing.id});
    }
    /** A durable file journal also covers process death between JPEG replacement and SQLite commit. */
    void saveCard(String id, File pendingCover, Runnable saveMetadata) throws IOException {
        SQLiteDatabase db = getWritableDatabase();
        if (db.inTransaction()) throw new IllegalStateException("Card save must own its transaction");
        recoverCovers(db);
        CoverJournal.Entry journal = pendingCover == null ? null
            : coverJournal.prepare(id, new AtomicFile(cover(id)));
        try {
            db.beginTransaction();
            try {
                if (pendingCover != null) {
                    try (InputStream in = new FileInputStream(pendingCover)) { saveCover(id, in); }
                }
                saveMetadata.run();
                if (journal != null) journal.commit(db);
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        } catch (IOException | RuntimeException failure) {
            if (journal != null) {
                try { coverJournal.finish(db, journal, this::saveCover, covers); }
                catch (IOException | RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                    android.util.Log.e("LibraryStore", "Cover recovery retained for next startup", rollback);
                }
            }
            throw failure;
        }
        if (journal != null) {
            try { coverJournal.finish(db, journal, this::saveCover, covers); }
            catch (IOException | RuntimeException cleanup) {
                android.util.Log.w("LibraryStore", "Committed cover journal retained for next startup", cleanup);
            }
        }
    }

    public void saveCover(String isbn, byte[] bytes) throws IOException {
        recoverCovers(getWritableDatabase());
        try (InputStream in = new ByteArrayInputStream(bytes)) { saveCover(isbn, in); }
    }

    private void recoverCovers(SQLiteDatabase db) {
        try { coverJournal.recover(db, this::saveCover, covers); }
        catch (IOException error) { throw new SQLiteException("Could not recover a pending cover save", error); }
    }

    private void saveCover(String isbn, InputStream in) throws IOException {
        if (!covers.isDirectory() && !covers.mkdirs()) throw new IOException("Cannot create cover directory");
        AtomicFile file = new AtomicFile(cover(isbn));
        FileOutputStream stream = null;
        try { stream = file.startWrite(); copyCover(in, stream); file.finishWrite(stream); }
        catch (IOException | RuntimeException e) { if (stream != null) file.failWrite(stream); throw e; }
    }

    private static void copyCover(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16384];
        int n;
        while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
    }
}
