package ru.homebooks.library;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Captures every approved v3 screen with the same book names and covers in the testbed only. */
public class MockupMatchingTest {
    private final Instrumentation runner=InstrumentationRegistry.getInstrumentation();
    private LibraryApp app;
    private final List<Activity> opened=new ArrayList<>();
    private final List<String> ids=new ArrayList<>();
    private final List<Long> types=new ArrayList<>(),createdTypes=new ArrayList<>();
    private long collection;
    private String wolf;
    private File output;
    private Configuration original;
    private android.content.SharedPreferences backupPrefs;
    private Map<String,?> backupValues;
    private Integer oldGoal;
    private void settle() throws Exception {app.io.submit(()->{}).get();runner.waitForIdleSync();SystemClock.sleep(500);runner.waitForIdleSync();}
    private Activity open(Class<? extends Activity> cls,String id) throws Exception {
        Intent intent=new Intent(app,cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        if(id!=null)intent.putExtra("isbn",id);
        return open(intent);
    }
    private Activity open(Intent intent) throws Exception {intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);Activity a=runner.startActivitySync(intent);opened.add(a);settle();return a;}
    private View find(View view,String text){
        if(view instanceof TextView&&text.contentEquals(((TextView)view).getText()))return view;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){View found=find(((ViewGroup)view).getChildAt(i),text);if(found!=null)return found;}return null;
    }
    private void click(Activity a,String text)throws Exception{runner.runOnMainSync(()->{View found=find(a.getWindow().getDecorView(),text);assertNotNull(text,found);while(!found.isClickable()&&found.getParent() instanceof View)found=(View)found.getParent();assertTrue(found.performClick());});settle();}
    private <T extends View> T first(View root,Class<T> type){if(type.isInstance(root))return type.cast(root);if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){T found=first(((ViewGroup)root).getChildAt(i),type);if(found!=null)return found;}return null;}
    private void shot(Activity a,String name)throws Exception{shot(a.getWindow().getDecorView(),name);}
    private void shot(View view,String name)throws Exception{
        Bitmap[] frame={null};runner.runOnMainSync(()->{assertTrue(view.getWidth()>0);frame[0]=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);view.draw(new Canvas(frame[0]));});
        try(FileOutputStream stream=new FileOutputStream(new File(output,name+".png"))){frame[0].compress(Bitmap.CompressFormat.PNG,100,stream);}finally{frame[0].recycle();}
    }
    private void shell(String command)throws Exception{try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(runner.getUiAutomation().executeShellCommand(command))){while(in.read()!=-1){}}}
    private void largeProfile()throws Exception{int width=Math.round(320*app.getResources().getDisplayMetrics().density),height=Math.round(1010*app.getResources().getDisplayMetrics().density);shell("wm size "+width+"x"+height);shell("settings put system font_scale 1.3");SystemClock.sleep(1500);runner.waitForIdleSync();}
    private void restoreBackup(){android.content.SharedPreferences.Editor edit=backupPrefs.edit().clear();for(Map.Entry<String,?> entry:backupValues.entrySet()){Object value=entry.getValue();String key=entry.getKey();if(value instanceof String)edit.putString(key,(String)value);else if(value instanceof Long)edit.putLong(key,(Long)value);else if(value instanceof Integer)edit.putInt(key,(Integer)value);else if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);}edit.commit();}
    private String book(String title,String author,String cover,long added,String date)throws Exception{
        String id=Book.newLocalId();ids.add(id);app.store.save(new Book(id,title,author,added,date.isEmpty()?ReadingStatus.NONE:ReadingStatus.READ,BookLocation.HOME,date));
        if(cover!=null)try(InputStream in=runner.getContext().getAssets().open("mockup-covers/"+cover+".jpg");OutputStream out=new FileOutputStream(app.store.cover(id))){byte[] block=new byte[8192];int size;while((size=in.read(block))>0)out.write(block,0,size);}
        return id;
    }
    private void geometry(Activity library,Activity editor,Activity card)throws Exception{
        runner.runOnMainSync(()->{
            LinearLayout toolbar=first(library.findViewById(android.R.id.content),LinearLayout.class);toolbar=(LinearLayout)toolbar.getChildAt(0);
            assertTrue("Toolbar is 68 dp, allowing independent pixel rounding of padding",Math.abs(Ui.dp(app,68)-toolbar.getHeight())<=2);
            EditText search=first(library.findViewById(android.R.id.content),EditText.class);assertEquals(Ui.dp(app,16),((View)search.getParent()).getPaddingLeft());
            Ui.CoverTitleRow row=first(editor.findViewById(android.R.id.content),Ui.CoverTitleRow.class);assertNotNull(row);
            ImageView cover=null;EditText title=null;for(int i=0;i<row.getChildCount();i++){View child=row.getChildAt(i);if(child instanceof EditText)title=(EditText)child;else if(child instanceof ImageView&&!(child instanceof ImageButton))cover=(ImageView)child;}
            assertNotNull(cover);assertNotNull(title);assertEquals(cover.getTop(),title.getTop());assertEquals(cover.getBottom(),title.getBottom());assertEquals(Ui.dp(app,96),cover.getWidth());assertEquals(Ui.dp(app,144),cover.getHeight());assertEquals(Ui.dp(app,14),title.getLeft()-cover.getRight());
            assertNotNull(find(editor.getWindow().getDecorView(),"Сохранить книгу"));
        });
    }
    @Test public void allElevenApprovedScreens()throws Exception{
        org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT>=29);org.junit.Assume.assumeTrue("ranchu".equals(Build.HARDWARE)||"goldfish".equals(Build.HARDWARE));app=(LibraryApp)runner.getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());
        output=new File(app.getCacheDir(),"mockup-matching");output.mkdirs();original=new Configuration(app.getResources().getConfiguration());backupPrefs=DailyBackup.prefs(app);backupValues=new HashMap<>(backupPrefs.getAll());oldGoal=app.io.submit(()->app.store.readingChallenge(2026)).get();
        try{
            app.io.submit(()->{try{
                String[] typeNames={"Художественная литература","Рисование","Энциклопедии","Артбуки"},icons={"book-open","pencil","library","images"};int[] colors={0xFF8572A5,0xFFBE956F,0xFF789299,0xFF718971};
                for(int i=0;i<4;i++){BookType existing=null;for(BookType candidate:app.store.bookTypes())if(candidate.name.equals(typeNames[i]))existing=candidate;if(existing!=null)types.add(existing.id);else{long id=app.store.createBookType(typeNames[i],icons[i],colors[i]);types.add(id);createdTypes.add(id);}}
                String[] titles={"Аватар. Легенда об Аанге. Север и Юг","Манга. Полный курс по рисованию. От чистого листа до готового комикса","Путешествие во времени. Эволюция человека","Аватар. Легенда об Аанге. Дым и тень"};String[] authors={"Ян Луэнь","Анна Николаева","Сюзан Шедлих, Михаэль Штанг, Беа Дэвис","Ян Люэнь"},covers={null,"manga","journey","avatar"};
                for(int i=0;i<4;i++){String id=book(titles[i],authors[i],covers[i],100-i,"");app.store.setBookType(id,types.get(i==1?1:i==2?2:0));}
                List<String> members=new ArrayList<>();String[] artTitles={"The Art of Spirited Away","The Art of The Secret World of Arrietty","The Art of Porco Rosso","The Art of Castle in the Sky"},artCovers={"spirited","arrietty","porco","castle"};
                for(int i=0;i<4;i++){String id=book(artTitles[i],i==1?"Хиромаса Ёнэбаяси":"Хаяо Миядзаки",artCovers[i],30-i,"");members.add(id);app.store.setBookType(id,types.get(3));}
                collection=app.store.createCollection("Артбуки. Аниме. Ghibli");app.store.setCollectionBooks(collection,members);
                wolf=book("Сила волчьей стаи. Реальные истории из жизни диких хищников","Элли Х. Рэдингер","wolf",1,"");Book b=app.store.find(wolf);app.store.saveEdited(new Book(b.id,"9785041214432",b.title,b.author,b.addedAt,b.status,b.location,b.readOn));
                book("Тайна заброшенной часовни","Антон Иванов, Анна Устинова","chapel",60,"2026-06-05");book("MISIDE | МиСайд: Манга","Виталий Терлецкий, Евгения Чащина",null,59,"2026-04-21");book("Дориан Грей. Графический роман","Оскар Уайльд, Corominas","dorian",58,"2026-03-25");book("Christmas. Artbook","",null,57,"2026-03-25");book("Fairy. Artbook","",null,56,"2026-03-25");for(int i=0;i<5;i++)book("Книга для проверки статистики "+i,"",null,20-i,"2026-03-01");book("Апрельская книга","",null,10,"2026-04-01");book("Февральская книга","",null,9,"2026-02-01");app.store.setReadingChallenge(2026,30);
                app.uiCache.books(app.store.all());app.uiCache.collections(app.store.collections());app.uiCache.types(app.store.bookTypes());app.uiCache.challenges(app.store.readingChallenges());
            }catch(Exception e){throw new RuntimeException(e);}}).get();
            int normalWidth=Math.round(393*app.getResources().getDisplayMetrics().density),normalHeight=Math.round(870*app.getResources().getDisplayMetrics().density);shell("wm size "+normalWidth+"x"+normalHeight);shell("settings put system font_scale 1.0");SystemClock.sleep(1500);runner.waitForIdleSync();Activity library=open(MainActivity.class,null);shot(library,"02-library");
            Activity collectionCard=open(new Intent(app,MainActivity.class).putExtra("collectionId",collection));shot(collectionCard,"03-collection");
            Activity card=open(AddBookActivity.class,wolf);shot(card,"04-book");click(card,"Редактировать");shot(card,"01-editor");geometry(library,card,card);
            backupPrefs.edit().putString("tree","content://com.android.externalstorage.documents/tree/primary%3ADocuments").putLong("last",System.currentTimeMillis()).putString("error","").commit();Activity settings=open(SettingsActivity.class,null);shot(settings,"05-settings");Activity statistics=open(ReadingStatsActivity.class,null);shot(statistics,"06-statistics");
            Activity order=open(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",collection));shot(order,"07-order");Activity history=open(new Intent(app,ReadActivity.class).putExtra("year",2026));shot(history,"11-history");
            largeProfile();Activity narrow=open(MainActivity.class,null);click(narrow,"Фильтры");runner.runOnMainSync(()->{BookFilterTestUi.choose("Читаю");BookFilterTestUi.choose("Хочу прочитать");BookFilterTestUi.choose("Непрочитано");});BookFilterTestUi.apply(runner,app);settle();shot(narrow,"08-library-large");runner.runOnMainSync(()->{BookFilterTestUi.open((MainActivity)narrow);BookFilterTestUi.section("Тематики");});settle();shot(WindowInspector.getGlobalWindowViews().get(WindowInspector.getGlobalWindowViews().size()-1),"09-filter-large");
            Activity narrowOrder=open(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",collection));shot(narrowOrder,"10-order-large");
        }finally{
            runner.runOnMainSync(()->{for(Activity a:opened)if(!a.isDestroyed())a.finish();app.getResources().updateConfiguration(original,app.getResources().getDisplayMetrics());});shell("wm size reset");shell("settings put system font_scale "+original.fontScale);restoreBackup();
            app.io.submit(()->{app.store.delete(ids);if(collection>0)app.store.deleteCollection(collection);for(long type:createdTypes)app.store.deleteBookType(type);if(oldGoal==null)app.store.deleteReadingChallenge(2026);else app.store.setReadingChallenge(2026,oldGoal);app.uiCache.books(app.store.all());app.uiCache.collections(app.store.collections());app.uiCache.types(app.store.bookTypes());app.uiCache.challenges(app.store.readingChallenges());}).get();
        }
    }
}
