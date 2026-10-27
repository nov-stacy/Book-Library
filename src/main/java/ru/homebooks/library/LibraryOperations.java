package ru.homebooks.library;

import android.net.Uri;
import android.os.*;
import androidx.lifecycle.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Keeps imports and exports across rotation, with file work separated from SQLite writes. */
public final class LibraryOperations extends ViewModel {
    LibraryApp app;
    final MutableLiveData<Integer> changes=new MutableLiveData<>(0);
    final Handler main=new Handler(Looper.getMainLooper());
    boolean busy,cleared;
    String message="";
    LibraryBackup.Archive pending;
    List<Book> csvPending;
    int newBooks,progressDone,progressTotal;
    String progressStage="";
    long lastProgress;
    void progress(int done,int total,String stage){
        long now=SystemClock.elapsedRealtime();
        if(done!=0&&done!=total&&!stage.equals("Завершаем сохранение…")&&now-lastProgress<100)return;
        lastProgress=now;
        main.post(()->{progressDone=done;progressTotal=total;progressStage=stage;update();});
    }
    void update(){changes.setValue(changes.getValue()+1);}
    void start(String text){busy=true;message="";progressDone=0;progressTotal=0;progressStage="";lastProgress=0;update();}
    void complete(String text){main.post(()->{busy=false;message=text;update();});}
    void export(Uri uri,boolean full){
        if(busy)return;start(full?"Создаём резервную копию…":"Выгружаем CSV…");
        app.files.execute(()->{
            try(LibraryExport snapshot=LibraryExport.capture(app,full)){
                try(OutputStream out=app.getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException();
                    snapshot.write(out,full);
                }
                complete(full?BackupRetention.manualSaved(app,uri):"");
            }catch(Exception e){complete("Не удалось сохранить файл. Он может быть неполным. Проверьте свободное место и повторите выгрузку.");}
        });
    }
    void inspectCsv(Uri uri){
        if(busy)return;start("Проверяем CSV…");
        app.files.execute(()->{
            try{
                List<Book> books;
                try(InputStream in=app.getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException("Не удалось открыть файл");
                    java.nio.charset.CharsetDecoder decoder=StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT);
                    books=Csv.read(new InputStreamReader(in,decoder));
                }
                int count=LibraryExport.await(app.io.submit(()->countMissing(books)));main.post(()->{busy=false;if(cleared)return;csvPending=books;newBooks=count;message="";update();});
            }catch(IOException e){complete("CSV не загружен. "+(e instanceof java.nio.charset.CharacterCodingException?"Сохраните файл в кодировке UTF-8.":e.getMessage())+" Библиотека не изменена.");}
            catch(Exception e){complete("Не удалось проверить CSV. Библиотека не изменена.");}
        });
    }
    void importCsv(){
        if(busy||csvPending==null)return;List<Book> books=csvPending;csvPending=null;start("Добавляем книги…");
        app.io.execute(()->{
            try{
                app.store.importMissing(books);
                queueCovers(books);
                complete("");
            }catch(Exception e){complete("Не удалось завершить импорт. Проверьте свободное место и повторите загрузку.");}
        });
    }
    private int countMissing(List<Book> books){
        Set<String> existing=new HashSet<>();
        for(Book book:app.store.all())existing.add(book.id);
        int missing=0;
        for(Book book:books)if(existing.add(book.id))missing++;
        return missing;
    }
    private int queueCovers(List<Book> books){
        Map<String,Book> current=new HashMap<>();
        for(Book book:app.store.all())current.put(book.id,book);
        Set<String> ids=new LinkedHashSet<>();
        for(Book imported:books){
            Book stored=current.get(imported.id);
            if(stored!=null&&!stored.isbn.isEmpty()&&!app.store.cover(stored.id).isFile())ids.add(stored.id);
        }
        if(!ids.isEmpty())app.covers.enqueue(ids);
        return ids.size();
    }
    void retryCovers(){
        if(busy)return;start("Проверяем книги без обложек…");
        app.io.execute(()->{try{
            int count=queueCovers(app.store.all());
            complete(count==0?"Нет книг с ISBN, которым нужна обложка.":"");
        }catch(Exception e){complete("Не удалось начать поиск обложек. Попробуйте ещё раз.");}});
    }
    void inspect(Uri uri){
        if(busy)return;start("Проверяем резервную копию…");
        app.files.execute(()->{
            LibraryBackup.Archive archive=null;
            try{
                try(InputStream in=app.getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException();archive=LibraryBackup.read(in,app.getCacheDir());
                }
                LibraryBackup.Archive ready=archive;
                int count=LibraryExport.await(app.io.submit(()->countMissing(ready.books)));
                main.post(()->{busy=false;if(cleared){app.files.execute(ready::close);return;}pending=ready;newBooks=count;message="";update();});
            }catch(Exception e){if(archive!=null)archive.close();complete("Не удалось прочитать копию. Выберите ZIP, созданный приложением. Библиотека не изменена.");}
        });
    }
    void cancel(){csvPending=null;LibraryBackup.Archive archive=pending;pending=null;if(archive!=null)app.files.execute(archive::close);message="";update();}
    void restore(){
        if(busy||pending==null)return;LibraryBackup.Archive archive=pending;pending=null;start("Восстанавливаем книги…");
        app.io.execute(()->{
            try{app.store.restoreMissing(archive,this::progress);queueCovers(archive.books);complete("");}
            catch(Exception e){complete("Не удалось восстановить копию. Проверьте свободное место и повторите. Существующие книги не изменены.");}
            finally{app.files.execute(archive::close);}
        });
    }
    @Override protected void onCleared(){cleared=true;if(pending!=null){LibraryBackup.Archive archive=pending;pending=null;app.files.execute(archive::close);}}
}
