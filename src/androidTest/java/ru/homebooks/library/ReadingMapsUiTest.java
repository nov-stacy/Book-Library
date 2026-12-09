package ru.homebooks.library;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

public class ReadingMapsUiTest {
    private final Instrumentation runner=InstrumentationRegistry.getInstrumentation();
    private LibraryApp app(){LibraryApp app=(LibraryApp)runner.getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;}
    private void settle(LibraryApp app)throws Exception{for(int i=0;i<3;i++){app.io.submit(()->{}).get();runner.waitForIdleSync();}}
    private static <T extends View>T find(View view,Class<T> type){if(type.isInstance(view))return type.cast(view);if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){T child=find(((ViewGroup)view).getChildAt(i),type);if(child!=null)return child;}return null;}
    private static View named(View root,String name){if(root.getContentDescription()!=null&&root.getContentDescription().toString().startsWith(name))return root;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View child=named(((ViewGroup)root).getChildAt(i),name);if(child!=null)return child;}return null;}
    private ReadingMapCatalog catalog(LibraryApp app)throws Exception{return app.io.submit(()->app.store.readingMaps()).get();}
    @Test public void searchAndProgressSurviveMapNavigationRecreationAndReadingChange()throws Exception{
        try(Fixture fixture=new Fixture("it-01");ActivityScenario<ReadingMapsActivity> screen=ActivityScenario.launch(new Intent(fixture.app,ReadingMapsActivity.class))){
            LibraryApp app=fixture.app;String title=fixture.route.title,total=Integer.toString(fixture.route.bookIds().size());settle(app);
            screen.onActivity(a->{EditText input=find(a.getWindow().getDecorView(),EditText.class);assertNotNull(input);input.setText("ЯЗЫКИ");View row=named(a.getWindow().getDecorView(),title);assertNotNull(row);assertNotNull(label(row,"1/"+total));assertNull(named(a.getWindow().getDecorView(),"Unity и C#"));});
            screen.recreate();settle(app);
            screen.onActivity(a->{assertEquals("ЯЗЫКИ",find(a.getWindow().getDecorView(),EditText.class).getText().toString());assertTrue(named(a.getWindow().getDecorView(),title).performClick());});settle(app);
            app.io.submit(()->app.store.setStatus(fixture.route.nodes.get(0).books.get(0),ReadingStatus.NONE)).get();
            screen.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);screen.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);settle(app);
            screen.onActivity(a->{a.getOnBackPressedDispatcher().onBackPressed();assertEquals("ЯЗЫКИ",find(a.getWindow().getDecorView(),EditText.class).getText().toString());View row=named(a.getWindow().getDecorView(),title);assertNotNull(label(row,"0/"+total));
                EditText input=find(a.getWindow().getDecorView(),EditText.class);input.setText("нет такой карты");assertNotNull(label(a.getWindow().getDecorView(),"Карты не найдены"));input.setText("");assertNotNull(named(a.getWindow().getDecorView(),"Unity и C#"));capture(a,"search-progress.png",true);});
        }
    }
    @Test public void databaseChangesRefreshDirectionsAndRemovedRouteReturnsToList()throws Exception{
        LibraryApp app=app();ReadingMapCatalog original=catalog(app);
        try(ActivityScenario<ReadingMapsActivity> screen=ActivityScenario.launch(new Intent(app,ReadingMapsActivity.class).putExtra(ReadingMapsActivity.EXTRA_MAP,"it-01"))){
            settle(app);screen.onActivity(a->assertNotNull(find(a.getWindow().getDecorView(),ReadingMapView.class)));
            org.json.JSONObject json=original.toJson();org.json.JSONObject route=json.getJSONArray("maps").getJSONObject(1);
            route.put("title","Маршрут из базы");json.put("maps",new org.json.JSONArray().put(route));
            ReadingMapCatalog changed=new ReadingMapCatalog(json);app.io.submit(()->app.store.replaceReadingMaps(changed)).get();
            screen.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);screen.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);settle(app);
            screen.onActivity(a->{assertNull(find(a.getWindow().getDecorView(),ReadingMapView.class));assertNotNull(named(a.getWindow().getDecorView(),"Маршрут из базы"));assertTrue(named(a.getWindow().getDecorView(),"Маршрут из базы").performClick());});settle(app);
            screen.onActivity(a->assertNotNull(find(a.getWindow().getDecorView(),ReadingMapView.class)));
            app.io.submit(()->app.store.replaceReadingMaps(ReadingMapCatalog.empty())).get();
            screen.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);screen.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);settle(app);
            screen.onActivity(a->{assertNull(find(a.getWindow().getDecorView(),ReadingMapView.class));assertNotNull(label(a.getWindow().getDecorView(),"Карты чтения пока не добавлены"));});
        }finally{app.io.submit(()->app.store.replaceReadingMaps(original)).get();}
    }
    private final class Fixture implements AutoCloseable {
        final LibraryApp app;final ReadingMapCatalog catalog;final ReadingMapCatalog.Route route;
        final Map<String,Book> previous=new HashMap<>();final Map<String,byte[]> previousCovers=new HashMap<>();
        Fixture(String mapId)throws Exception{app=app();catalog=catalog(app);route=catalog.find(mapId);assertNotNull(route);
            app.io.submit(()->{boolean first=true;for(String id:route.bookIds()){
                previous.put(id,app.store.find(id));File file=app.store.cover(id);if(file.exists())try(InputStream in=new FileInputStream(file)){previousCovers.put(id,in.readAllBytes());}catch(IOException e){throw new RuntimeException(e);}
                ReadingMapCatalog.BookInfo meta=catalog.books.get(id);app.store.saveEdited(new Book(id,"",meta.title,meta.author,1,first?ReadingStatus.READ:ReadingStatus.NONE,BookLocation.HOME,""));app.store.setStatus(id,first?ReadingStatus.READ:ReadingStatus.NONE);first=false;
                file.getParentFile().mkdirs();try(InputStream in=runner.getContext().getAssets().open("reading-maps/"+id+".webp");OutputStream out=new FileOutputStream(file)){in.transferTo(out);}
                catch(FileNotFoundException missing){Bitmap bitmap=Bitmap.createBitmap(80,110,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.rgb(110,80,140));try(OutputStream out=new FileOutputStream(file)){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}catch(IOException e){throw new RuntimeException(e);}finally{bitmap.recycle();}}
                catch(IOException e){throw new RuntimeException(e);}
            }}).get();
        }
        public void close()throws Exception{app.io.submit(()->{for(String id:route.bookIds()){
            Book book=previous.get(id);if(book==null)app.store.delete(Collections.singleton(id));else {app.store.saveEdited(book);app.store.setStatus(id,book.status);}
            File file=app.store.cover(id);byte[] bytes=previousCovers.get(id);if(bytes==null)file.delete();else try(OutputStream out=new FileOutputStream(file)){out.write(bytes);}catch(IOException e){throw new RuntimeException(e);}
        }}).get();}
    }
    @Test public void realBookCardReturnStatusAndScrollSurviveRecreation()throws Exception{
        try(Fixture fixture=new Fixture("it-01")){
            LibraryApp app=fixture.app;String id=fixture.route.nodes.get(0).books.get(0);String title=fixture.catalog.books.get(id).title;
            Instrumentation.ActivityMonitor monitor=runner.addMonitor(AddBookActivity.class.getName(),null,false);Activity card=null;
            try(ActivityScenario<ReadingMapsActivity> screen=ActivityScenario.launch(new Intent(app,ReadingMapsActivity.class).putExtra(ReadingMapsActivity.EXTRA_MAP,fixture.route.id))){
                settle(app);screen.onActivity(a->{View book=named(a.getWindow().getDecorView(),title);assertNotNull(book);assertTrue(book.getContentDescription().toString().contains("Прочитано"));assertTrue(book.performClick());});
                card=runner.waitForMonitorWithTimeout(monitor,5000);assertNotNull(card);assertEquals(id,card.getIntent().getStringExtra("isbn"));
                Activity opened=card;runner.runOnMainSync(opened::finish);settle(app);
                screen.onActivity(a->{ScrollView scroll=find(a.getWindow().getDecorView(),ScrollView.class);scroll.scrollTo(0,260);assertEquals("Fixture must scroll before recreation",260,scroll.getScrollY());});
                runner.waitForIdleSync();screen.recreate();settle(app);
                screen.onActivity(a->{assertNotNull(find(a.getWindow().getDecorView(),ReadingMapView.class));assertEquals(260,find(a.getWindow().getDecorView(),ScrollView.class).getScrollY());});
                app.io.submit(()->{app.store.saveEdited(new Book(id,"",title,"Обновлённый автор",2,ReadingStatus.NONE,BookLocation.HOME,""));app.store.setStatus(id,ReadingStatus.NONE);}).get();
                screen.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);screen.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);settle(app);
                screen.onActivity(a->{View book=named(a.getWindow().getDecorView(),title);assertTrue(book.getContentDescription().toString().contains("Обновлённый автор"));assertFalse(book.getContentDescription().toString().contains("Прочитано"));assertEquals(260,find(a.getWindow().getDecorView(),ScrollView.class).getScrollY());capture(a,"it-map.png",false);});
                app.io.submit(()->app.store.delete(Collections.singleton(id))).get();
                screen.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);screen.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);settle(app);
                screen.onActivity(a->{View missing=named(a.getWindow().getDecorView(),title);assertTrue(missing.getContentDescription().toString().contains("Недоступна"));missing.performClick();});
                assertNull(runner.waitForMonitorWithTimeout(monitor,400));
            }finally{runner.removeMonitor(monitor);Activity target=card;if(target!=null)runner.runOnMainSync(target::finish);}
        }
    }
    @Test public void drawingAlternativesUseCurrentCoversAndFitNarrowScreen()throws Exception{
        try(Fixture fixture=new Fixture("drawing-drawing-basics");ActivityScenario<ReadingMapsActivity> screen=ActivityScenario.launch(new Intent(fixture.app,ReadingMapsActivity.class).putExtra(ReadingMapsActivity.EXTRA_MAP,fixture.route.id))){
            settle(fixture.app);SystemClock.sleep(500);runner.waitForIdleSync();
            int bookCount=fixture.route.nodes.stream().mapToInt(n->n.books.size()).sum();
            screen.onActivity(a->{ReadingMapView map=find(a.getWindow().getDecorView(),ReadingMapView.class);assertNotNull(map);assertEquals(bookCount,map.getChildCount());
                int loaded=0;for(int i=0;i<map.getChildCount();i++){View control=map.getChildAt(i);assertTrue(control.isClickable());ImageView cover=find(control,ImageView.class);if(cover.getDrawable() instanceof BitmapDrawable)loaded++;}
                assertEquals(bookCount,loaded);capture(a,"drawing-map.png",false);capture(a,"drawing-map-narrow.png",true);
                a.getOnBackPressedDispatcher().onBackPressed();assertNull(find(a.getWindow().getDecorView(),ReadingMapView.class));
                View direction=named(a.getWindow().getDecorView(),"Основы рисунка. Рисование.");assertNotNull(direction);assertTrue(direction.performClick());
            });settle(fixture.app);
        }
    }
    @Test public void directionsAndDrawerUseExistingNavigation()throws Exception{
        LibraryApp app=app();Instrumentation.ActivityMonitor monitor=runner.addMonitor(ReadingMapsActivity.class.getName(),null,false);Activity opened=null;
        try(ActivityScenario<MainActivity> main=ActivityScenario.launch(new Intent(app,MainActivity.class))){
            settle(app);main.onActivity(a->{View menu=named(a.getWindow().getDecorView(),"Открыть меню");assertNotNull(menu);assertTrue(menu.performClick());
                java.util.List<View> windows=android.view.inspector.WindowInspector.getGlobalWindowViews();View drawer=windows.get(windows.size()-1);View maps=label(drawer,"Карта чтения");assertNotNull(maps);assertTrue(maps.performClick());});
            opened=runner.waitForMonitorWithTimeout(monitor,5000);assertNotNull(opened);settle(app);Activity screen=opened;
            runner.runOnMainSync(()->{View content=screen.findViewById(android.R.id.content);assertNotNull(named(content,"Unity и C#. IT."));assertNotNull(named(content,"Основы рисунка. Рисование."));enlarge(content);capture(screen,"directions-large-narrow.png",true);});
        }finally{runner.removeMonitor(monitor);Activity screen=opened;if(screen!=null)runner.runOnMainSync(screen::finish);}
    }
    private static View label(View root,String value){if(root instanceof TextView&&value.contentEquals(((TextView)root).getText()))return root;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View found=label(((ViewGroup)root).getChildAt(i),value);if(found!=null)return found;}return null;}
    private static void enlarge(View root){if(root instanceof TextView){TextView text=(TextView)root;text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,text.getTextSize()*1.3f);}if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++)enlarge(((ViewGroup)root).getChildAt(i));}
    private void capture(Activity activity,String filename,boolean narrow){
        View root=activity.findViewById(android.R.id.content);if(narrow){int w=Ui.dp(activity,320),h=Ui.dp(activity,760);root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);}
        float scale=Math.min(1f,720f/root.getWidth());Bitmap bitmap=Bitmap.createBitmap(Math.round(root.getWidth()*scale),Math.round(root.getHeight()*scale),Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.scale(scale,scale);root.draw(canvas);
        File folder=new File(activity.getCacheDir(),"reading-map-audit");assertTrue(folder.isDirectory()||folder.mkdirs());try(OutputStream out=new FileOutputStream(new File(folder,filename))){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));}catch(IOException e){throw new AssertionError(e);}finally{bitmap.recycle();}
    }
}
