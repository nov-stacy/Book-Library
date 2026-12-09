package ru.homebooks.library;

import android.graphics.Bitmap;
import android.util.LruCache;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;

/** Small in-memory snapshots let returning screens keep useful content while SQLite refreshes. */
final class LibraryUiCache {
    private volatile List<Book> books=Collections.emptyList();
    private volatile List<BookCollection> collections=Collections.emptyList();
    private volatile List<BookType> types=Collections.emptyList();
    private volatile List<BookSeries> series=Collections.emptyList();
    private volatile Map<String,BookType> typeLabels=Collections.emptyMap();
    private volatile Map<Integer,Integer> challenges=Collections.emptyMap();
    private volatile Map<String,String> coverFiles=Collections.emptyMap();
    final LruCache<String,Bitmap> covers=new LruCache<String,Bitmap>(12*1024*1024){@Override protected int sizeOf(String key,Bitmap value){return value.getAllocationByteCount();}};
    private final ExecutorService thumbnails=Executors.newFixedThreadPool(2);
    private final Handler main=new Handler(Looper.getMainLooper());
    // Accessed on the main thread. One decode can serve multiple visible copies of a cover.
    private final Map<String,List<WeakReference<ImageView>>> pendingCovers=new HashMap<>();

    void bindCover(ImageView view,String id,File file,int size){
        String key=coverKey(id,file)+":"+size;
        view.setTag(key);view.setImageDrawable(new Ui.CoverPlaceholder(view.getContext()));
        Bitmap cached=covers.get(key);
        if(cached!=null){view.setPadding(0,0,0,0);view.setImageBitmap(cached);return;}
        if(!file.isFile())return;
        List<WeakReference<ImageView>> waiting=pendingCovers.get(key);
        if(waiting!=null){
            for(Iterator<WeakReference<ImageView>> it=waiting.iterator();it.hasNext();){ImageView previous=it.next().get();if(previous==view)return;if(previous==null)it.remove();}
            waiting.add(new WeakReference<>(view));return;
        }
        waiting=new ArrayList<>();waiting.add(new WeakReference<>(view));pendingCovers.put(key,waiting);
        thumbnails.execute(()->{
            Bitmap loaded=null;
            try{loaded=CoverImages.thumbnail(file,size);}
            catch(RuntimeException e){android.util.Log.w("LibraryUiCache","Could not load thumbnail",e);}
            Bitmap bitmap=loaded;
            main.post(()->{
                List<WeakReference<ImageView>> targets=pendingCovers.remove(key);
                if(bitmap==null)return;
                if(!key.equals(coverKey(id,file)+":"+size)){bitmap.recycle();return;}
                covers.put(key,bitmap);
                if(targets!=null)for(WeakReference<ImageView> reference:targets){
                    ImageView target=reference.get();
                    if(target!=null&&target.isAttachedToWindow()&&key.equals(target.getTag())){target.setPadding(0,0,0,0);target.setImageBitmap(bitmap);}
                }
            });
        });
    }

    List<Book> books(){return books;}
    List<BookCollection> collections(){return collections;}
    List<BookType> types(){return types;}
    List<BookSeries> series(){return series;}
    Map<String,BookType> typeLabels(){return typeLabels;}
    Map<Integer,Integer> challenges(){return challenges;}
    Set<String> coveredBooks(){return coverFiles.keySet();}
    long coversVersion(){return coverFiles.hashCode();}
    void coverFiles(Map<String,String> value){coverFiles=Collections.unmodifiableMap(new HashMap<>(value));}
    void books(List<Book> value){books=immutableList(value);}
    void collections(List<BookCollection> value){collections=immutableList(value);}
    void types(List<BookType> value){types=immutableList(value);}
    void series(List<BookSeries> value){series=immutableList(value);}
    void typeLabels(Map<String,BookType> value){typeLabels=Collections.unmodifiableMap(new HashMap<>(value));}
    void challenges(Map<Integer,Integer> value){challenges=Collections.unmodifiableMap(new LinkedHashMap<>(value));}
    private static <T> List<T> immutableList(List<T> value){return Collections.unmodifiableList(new ArrayList<>(value));}

    static long booksVersion(Collection<Book> items){long value=1;for(Book b:items)value=mix(value,b.id,b.isbn,b.issn,b.language.id,b.title,b.author,b.addedAt,b.status.id,b.location.id,b.readOn,b.kind.id);return value;}
    static long collectionsVersion(Collection<BookCollection> items){long value=1;for(BookCollection item:items){value=mix(value,item.id,item.name);for(String id:item.isbns)value=mix(value,id);}return value;}
    static long typesVersion(Collection<BookType> items){long value=1;for(BookType item:items){value=mix(value,item.id,item.name,item.icon,item.color);for(String id:item.bookIds)value=mix(value,id);}return value;}
    static long seriesVersion(Collection<BookSeries> items){long value=1;for(BookSeries item:items){value=mix(value,item.id,item.name,item.kind,item.totalParts==null?-1:item.totalParts);for(BookSeries.Member member:item.members)value=mix(value,member.bookId,member.position,member.issueNumber,member.issueDate);}return value;}
    static long typeLabelsVersion(Map<String,BookType> labels){long value=0;for(Map.Entry<String,BookType> entry:labels.entrySet())value+=mix(1,entry.getKey(),entry.getValue().id,entry.getValue().name,entry.getValue().icon,entry.getValue().color);return value;}
    static long challengesVersion(Map<Integer,Integer> values){long value=0;for(Map.Entry<Integer,Integer> entry:values.entrySet())value+=mix(1,entry.getKey(),entry.getValue());return value;}
    static String coverKey(String id,java.io.File file){return id+":"+file.lastModified()+":"+file.length();}
    private static long mix(long seed,Object... values){long result=seed;for(Object value:values)result=31*result+(value==null?0:value.hashCode());return result;}
}
