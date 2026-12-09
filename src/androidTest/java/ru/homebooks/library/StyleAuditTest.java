package ru.homebooks.library;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

/** Visual audit in the separate testbed application; never touches the real library. */
public class StyleAuditTest {
    private final Instrumentation instrumentation=InstrumentationRegistry.getInstrumentation();
    private final List<Activity> opened=new ArrayList<>();
    private LibraryApp app;
    private File output;
    private android.content.res.Configuration originalConfiguration;
    private CoverLoader.State originalCoverState;
    private final List<String> issues=new ArrayList<>();
    private Activity open(Class<? extends Activity> type,String id) throws Exception {
        Intent intent=new Intent(app,type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        if(id!=null)intent.putExtra("isbn",id);
        return open(intent);
    }
    private Activity open(Intent intent)throws Exception{
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Activity activity=instrumentation.startActivitySync(intent);opened.add(activity);settle();return activity;
    }
    private void settle()throws Exception{app.io.submit(()->{}).get();instrumentation.runOnMainSync(()->{});SystemClock.sleep(250);instrumentation.runOnMainSync(()->{});}
    private View text(View root,String value){
        if(root instanceof TextView&&value.contentEquals(((TextView)root).getText()))return root;
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View found=text(((ViewGroup)root).getChildAt(i),value);if(found!=null)return found;}
        return null;
    }
    private View description(View root,String value){
        if(value.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View found=description(((ViewGroup)root).getChildAt(i),value);if(found!=null)return found;}
        return null;
    }
    private void click(Activity activity,String value)throws Exception{
        instrumentation.runOnMainSync(()->{View view=text(activity.getWindow().getDecorView(),value);assertNotNull(value,view);while(!view.isClickable()&&view.getParent() instanceof View)view=(View)view.getParent();assertTrue(view.performClick());});settle();
    }
    private void capture(View root,String name)throws Exception{capture(root,name,false);}
    private void capture(View root,String name,boolean small)throws Exception{
        Bitmap[] frame={null};
        instrumentation.runOnMainSync(()->{
            if(small)narrow(root);assertTrue(root.getWidth()>0);
            float scale=Math.min(1f,720f/root.getWidth());frame[0]=Bitmap.createBitmap(Math.round(root.getWidth()*scale),Math.round(root.getHeight()*scale),Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(frame[0]);canvas.scale(scale,scale);root.draw(canvas);audit(root,name);
        });
        try(FileOutputStream out=new FileOutputStream(new File(output,name+".jpg"))){assertTrue(frame[0].compress(Bitmap.CompressFormat.JPEG,92,out));}finally{frame[0].recycle();}
    }
    private void audit(View view,String name){
        if(view.getVisibility()!=View.VISIBLE)return;
        if(view instanceof Button||view instanceof ImageButton){
            if((view.isClickable()||view.isFocusable())&&view.getHeight()>0&&view.getHeight()<Ui.dp(app,48)-1)issues.add(name+": touch height "+view.getHeight()+" "+(view instanceof TextView?((TextView)view).getText():view.getContentDescription()));
            if(view instanceof Button){
                TextView label=(TextView)view;android.text.Layout layout=label.getLayout();
                if(layout!=null&&label.getHeight()>0){
                    String value=label.getText().toString();Rect glyphs=new Rect();
                    for(int line=0;line<layout.getLineCount();line++){
                        label.getPaint().getTextBounds(value,layout.getLineStart(line),layout.getLineEnd(line),glyphs);
                        int baseline=label.getBaseline()+layout.getLineBaseline(line)-layout.getLineBaseline(0);
                        if(baseline+glyphs.top<label.getCompoundPaddingTop()-2||baseline+glyphs.bottom>label.getHeight()-label.getCompoundPaddingBottom()+2)
                            issues.add(name+": clipped button "+label.getText()+" glyphs="+(baseline+glyphs.top)+".."+(baseline+glyphs.bottom)+" content="+label.getCompoundPaddingTop()+".."+(label.getHeight()-label.getCompoundPaddingBottom()));
                    }
                }
            }
        }
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)audit(((ViewGroup)view).getChildAt(i),name);
    }
    private void scrollBottom(View root){
        if(root instanceof ScrollView){((ScrollView)root).fullScroll(View.FOCUS_DOWN);return;}
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++)scrollBottom(((ViewGroup)root).getChildAt(i));
    }
    private void enlarge(View root){
        if(root instanceof TextView){TextView label=(TextView)root;label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,label.getTextSize()*1.3f);}
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++)enlarge(((ViewGroup)root).getChildAt(i));
    }
    private void narrow(View root){
        int width=Ui.dp(app,320),height=Ui.dp(app,700);root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);
    }
    @android.annotation.SuppressLint("NewApi")
    private View dialog() {List<View> windows=WindowInspector.getGlobalWindowViews();return windows.get(windows.size()-1);}
    private ListView choiceList(View root){
        if(root instanceof ListView)return (ListView)root;
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){ListView found=choiceList(((ViewGroup)root).getChildAt(i));if(found!=null)return found;}
        return null;
    }
    private void choose(String value){
        ListView list=choiceList(dialog());if(list==null){BookFilterTestUi.choose(value);return;}
        for(int i=0;i<list.getAdapter().getCount();i++)if(value.equals(list.getAdapter().getItem(i))){assertTrue(list.performItemClick(null,i,list.getAdapter().getItemId(i)));return;}
        fail("Choice not found: "+value);
    }
    @Test public void captureScreensAndCheckControls()throws Exception{
        org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT>=29);
        app=(LibraryApp)instrumentation.getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());
        originalConfiguration=new android.content.res.Configuration(app.getResources().getConfiguration());originalCoverState=app.covers.state.getValue();
        output=new File(app.getCacheDir(),"style-audit");output.mkdirs();
        List<String> ids=new ArrayList<>();long[] group={-1},series={-1},journal={-1};
        try{
            app.io.submit(()->{
                List<String> stale=new ArrayList<>();for(Book book:app.store.all())if(book.title.startsWith("Тихие истории и другие удивительные приключения ")&&book.author.equals("Анастасия Александрова"))stale.add(book.id);app.store.delete(stale);
                for(BookCollection collection:app.store.collections())if(collection.name.equals("Любимые книги и истории для долгих вечеров"))app.store.deleteCollection(collection.id);
                for(int i=0;i<8;i++){String id=Book.newLocalId();ids.add(id);app.store.save(new Book(id,"Тихие истории и другие удивительные приключения "+(i+1),"Анастасия Александрова",i,ReadingStatus.values()[i%4],BookLocation.PARENTS,"2025-04-12"));}group[0]=app.store.createCollection("Любимые книги и истории для долгих вечеров");app.store.setCollectionBooks(group[0],ids);}).get();
            Activity main=open(MainActivity.class,null);capture(main.getWindow().getDecorView(),"01-library");
            instrumentation.runOnMainSync(()->Navigation.show(main,false));settle();View drawer=dialog();capture(drawer,"02-drawer");
            instrumentation.runOnMainSync(()->enlarge(drawer));settle();capture(drawer,"03-drawer-large-text",true);
            Activity collections=open(CollectionsActivity.class,null);capture(collections.getWindow().getDecorView(),"04-collections");
            instrumentation.runOnMainSync(()->assertNull(description(collections.getWindow().getDecorView(),"Изменить коллекцию «Любимые книги и истории для долгих вечеров»")));
            Activity collectionCard=open(new Intent(app,MainActivity.class).putExtra("collectionId",group[0]));capture(collectionCard.getWindow().getDecorView(),"04-collection-card");
            instrumentation.runOnMainSync(()->{View edit=description(collectionCard.getWindow().getDecorView(),"Изменить коллекцию");assertNotNull(edit);assertTrue(edit.performClick());});settle();capture(dialog(),"05-edit-collection");
            Activity read=open(ReadActivity.class,null);capture(read.getWindow().getDecorView(),"06-read");
            Activity book=open(AddBookActivity.class,ids.get(3));capture(book.getWindow().getDecorView(),"07-book");instrumentation.runOnMainSync(()->CollectionUi.forBook(book,ids.get(3),()->{}));settle();capture(dialog(),"21-collection-choice");instrumentation.runOnMainSync(()->text(dialog(),"Отмена").performClick());settle();
            if("true".equals(InstrumentationRegistry.getArguments().getString("collectionsOnly"))){
                instrumentation.runOnMainSync(()->{android.content.res.Configuration config=new android.content.res.Configuration(book.getResources().getConfiguration());config.fontScale=1.3f;book.getResources().updateConfiguration(config,book.getResources().getDisplayMetrics());});
                Activity scaled=open(MainActivity.class,null);capture(scaled.findViewById(android.R.id.content),"22-collections-large-text",true);
                assertTrue(issues.toString(),issues.isEmpty());return;
            }
            click(book,"Редактировать");capture(book.getWindow().getDecorView(),"08-editor");checkCoverAlignment(book);
            instrumentation.runOnMainSync(()->scrollBottom(book.getWindow().getDecorView()));settle();capture(book.getWindow().getDecorView(),"09-editor-bottom");
            click(book,"Местонахождение");capture(dialog(),"16-location");instrumentation.runOnMainSync(()->text(dialog(),"Отмена").performClick());settle();
            click(book,"Дата прочтения");capture(dialog(),"17-date");instrumentation.runOnMainSync(()->dialog().findViewById(android.R.id.button2).performClick());settle();
            instrumentation.runOnMainSync(()->CollectionUi.members(book,group[0],()->{}));settle();capture(dialog(),"10-book-picker");
            Activity add=open(AddBookActivity.class,null);capture(add.getWindow().getDecorView(),"11-add");
            Activity settings=open(SettingsActivity.class,null);capture(settings.getWindow().getDecorView(),"12-settings");
            instrumentation.runOnMainSync(()->app.covers.state.setValue(new CoverLoader.State(true,37,100,23,14)));settle();
            instrumentation.runOnMainSync(()->scrollBottom(settings.getWindow().getDecorView()));settle();capture(settings.getWindow().getDecorView(),"13-settings-progress");
            instrumentation.runOnMainSync(()->enlarge(settings.getWindow().getDecorView()));settle();capture(settings.getWindow().getDecorView(),"14-settings-large-text");
            Activity small=open(MainActivity.class,null);
            // Rebuild with larger text at resource level so recycled list rows use the same scale.
            instrumentation.runOnMainSync(()->{
                android.content.res.Configuration config=new android.content.res.Configuration(small.getResources().getConfiguration());config.fontScale=1.3f;
                small.getResources().updateConfiguration(config,small.getResources().getDisplayMetrics());
            });
            Activity scaled=open(MainActivity.class,null);capture(scaled.findViewById(android.R.id.content),"15-library-narrow-large-text",true);
            click(scaled,"Фильтры");capture(dialog(),"18-filter");instrumentation.runOnMainSync(()->text(dialog(),"Отмена").performClick());settle();
            Activity filtered=open(MainActivity.class,null);click(filtered,"Фильтры");
            instrumentation.runOnMainSync(()->{choose("Читаю");choose("Прочитано");choose("Непрочитано");});BookFilterTestUi.apply(instrumentation,app);settle();
            instrumentation.runOnMainSync(()->assertNotNull("Status choice must filter the actual books",text(filtered.getWindow().getDecorView(),"2 из 8 книг")));
            capture(filtered.findViewById(android.R.id.content),"19-long-filter",true);
            Activity scan=open(ScanActivity.class,null);capture(scan.getWindow().getDecorView(),"20-camera-layout");
            instrumentation.runOnMainSync(()->app.getResources().updateConfiguration(originalConfiguration,app.getResources().getDisplayMetrics()));
            app.io.submit(()->{
                series[0]=app.store.createBookSeries("Приключения и тихие истории",BookSeries.BOOKS,3);
                journal[0]=app.store.createBookSeries("Журнал домашней библиотеки",BookSeries.PERIODICAL,null);
                app.store.setBookSeries(ids.get(0),series[0],"1","","");
                app.store.setBookSeries(ids.get(1),journal[0],"","7","2025-07");
                app.store.setBookType(ids.get(0),app.store.bookTypes().get(0).id);
            }).get();
            Activity typedBook=open(AddBookActivity.class,ids.get(0));capture(typedBook.getWindow().getDecorView(),"38-book-type-card");
            Long assignedType=app.io.submit(()->app.store.bookTypeIdForBook(ids.get(0))).get();
            instrumentation.runOnMainSync(()->BookTypeUi.choose(typedBook,assignedType,chosen->{},()->{}));settle();capture(dialog(),"39-book-type-choice");
            instrumentation.runOnMainSync(()->enlarge(dialog()));settle();capture(dialog(),"40-book-type-choice-narrow-large-text",true);
            instrumentation.runOnMainSync(()->text(dialog(),"Отмена").performClick());settle();
            Activity types=open(BookTypesActivity.class,null);capture(types.getWindow().getDecorView(),"23-book-types");
            Activity typeEditor=open(BookTypeEditorActivity.class,null);capture(typeEditor.getWindow().getDecorView(),"24-type-editor");
            Activity seriesList=open(SeriesActivity.class,null);capture(seriesList.getWindow().getDecorView(),"25-series");
            Activity seriesCard=open(new Intent(app,SeriesDetailActivity.class).putExtra("seriesId",series[0]));capture(seriesCard.getWindow().getDecorView(),"26-series-card");
            Activity seriesEditor=open(new Intent(app,SeriesEditorActivity.class).putExtra("seriesId",series[0]));capture(seriesEditor.getWindow().getDecorView(),"27-series-editor");
            Activity journalCard=open(new Intent(app,SeriesDetailActivity.class).putExtra("seriesId",journal[0]));capture(journalCard.getWindow().getDecorView(),"28-journal-card");
            Activity journalEditor=open(new Intent(app,SeriesEditorActivity.class).putExtra("seriesId",journal[0]));capture(journalEditor.getWindow().getDecorView(),"29-journal-editor");
            Activity selection=open(MainActivity.class,null);click(selection,"Фильтры");instrumentation.runOnMainSync(()->BookFilterTestUi.section("Тематики"));settle();capture(dialog(),"31-multi-type-filter");
            instrumentation.runOnMainSync(()->enlarge(dialog()));settle();capture(dialog(),"32-multi-type-filter-narrow-large-text",true);
            instrumentation.runOnMainSync(()->text(dialog(),"Отмена").performClick());settle();click(selection,"Выбрать");
            instrumentation.runOnMainSync(()->{ListView list=choiceList(selection.getWindow().getDecorView());assertNotNull(list);list.performItemClick(null,0,list.getAdapter().getItemId(0));});settle();click(selection,"Действия · 1");capture(dialog(),"33-bulk-actions");
            instrumentation.runOnMainSync(()->text(dialog(),"Отмена").performClick());settle();
            File coverSource=File.createTempFile("cover-audit-",".jpg",app.getCacheDir());Bitmap coverBitmap=Bitmap.createBitmap(120,180,Bitmap.Config.ARGB_8888);coverBitmap.eraseColor(Ui.GREEN);
            try(FileOutputStream out=new FileOutputStream(coverSource)){assertTrue(coverBitmap.compress(Bitmap.CompressFormat.JPEG,90,out));}finally{coverBitmap.recycle();}
            Activity coverEditor=open(new Intent(app,CoverEditActivity.class).putExtra("imagePath",coverSource.getAbsolutePath()).putExtra("bookId",ids.get(0)));capture(coverEditor.getWindow().getDecorView(),"34-cover-adjustments");
            instrumentation.runOnMainSync(()->enlarge(coverEditor.getWindow().getDecorView()));settle();capture(coverEditor.findViewById(android.R.id.content),"35-cover-adjustments-narrow-large-text",true);
            Activity collectionEditor=open(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",group[0]));capture(collectionEditor.getWindow().getDecorView(),"36-collection-editor");
            instrumentation.runOnMainSync(()->enlarge(collectionEditor.getWindow().getDecorView()));settle();capture(collectionEditor.findViewById(android.R.id.content),"37-collection-editor-narrow-large-text",true);
            Activity statistics=open(ReadingStatsActivity.class,null);
            instrumentation.runOnMainSync(()->{try{
                java.lang.reflect.Field year=ReadingStatsActivity.class.getDeclaredField("selectedYear");year.setAccessible(true);year.setInt(statistics,2025);
                java.lang.reflect.Method render=ReadingStatsActivity.class.getDeclaredMethod("render",boolean.class);render.setAccessible(true);render.invoke(statistics,false);
            }catch(Exception e){throw new AssertionError(e);}});settle();capture(statistics.getWindow().getDecorView(),"30-reading-stats");
            Activity narrowEditor=open(AddBookActivity.class,ids.get(3));click(narrowEditor,"Редактировать");instrumentation.runOnMainSync(()->enlarge(narrowEditor.getWindow().getDecorView()));settle();capture(narrowEditor.findViewById(android.R.id.content),"41-editor-narrow-large-text",true);checkCoverAlignment(narrowEditor);
            try(FileWriter out=new FileWriter(new File(output,"audit.txt"))){for(String issue:issues)out.write(issue+"\n");}
            assertTrue(issues.toString(),issues.isEmpty());
        }finally{
            instrumentation.runOnMainSync(()->{for(Activity activity:opened)if(!activity.isDestroyed())activity.finish();
                if(originalConfiguration!=null)app.getResources().updateConfiguration(originalConfiguration,app.getResources().getDisplayMetrics());
                app.covers.state.setValue(originalCoverState);
            });
            app.io.submit(()->{if(group[0]>=0)app.store.deleteCollection(group[0]);if(series[0]>=0)app.store.deleteBookSeries(series[0]);if(journal[0]>=0)app.store.deleteBookSeries(journal[0]);app.store.delete(ids);}).get();
        }
    }
    private void checkCoverAlignment(Activity activity){
        instrumentation.runOnMainSync(()->{
            View cover=description(activity.getWindow().getDecorView(),"Обложка книги");assertNotNull(cover);ViewGroup header=(ViewGroup)cover.getParent();EditText title=null;for(int i=0;i<header.getChildCount();i++)if(header.getChildAt(i) instanceof EditText)title=(EditText)header.getChildAt(i);assertNotNull(title);
            assertEquals("Cover and title field share the top edge",cover.getTop(),title.getTop());assertEquals("Cover and title field share the bottom edge",cover.getBottom(),title.getBottom());assertEquals(cover.getHeight(),title.getHeight());
            android.text.Layout layout=title.getLayout();assertNotNull(layout);assertTrue("Complete title fits without scrolling",layout.getHeight()<=title.getHeight()-title.getCompoundPaddingTop()-title.getCompoundPaddingBottom());
            assertNotNull(description(activity.getWindow().getDecorView(),"Изменить обложку"));assertNull(text(activity.getWindow().getDecorView(),"Загрузить обложку"));
        });
    }
}
