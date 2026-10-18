package ru.homebooks.library;

import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.lang.reflect.*;
import org.junit.*;
import static org.junit.Assert.*;

/** Opt-in hardware smoke test; uses only the separate QA app's model file. */
public class LocalCoverModelPhoneTest {
    private android.app.Activity foreground;
    @Before public void keepTestOnScreen(){
        if(!"true".equals(InstrumentationRegistry.getArguments().getString("localModel")))return;
        android.app.Instrumentation instrumentation=InstrumentationRegistry.getInstrumentation();
        foreground=instrumentation.startActivitySync(new android.content.Intent(instrumentation.getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        instrumentation.runOnMainSync(()->foreground.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
    }
    @After public void closeTestScreen(){if(foreground!=null)InstrumentationRegistry.getInstrumentation().runOnMainSync(foreground::finish);}
    @Test public void checksPreviousMifSolutionWithRealNetwork()throws Exception{
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localModel")));
        assertEquals("ru.homebooks.library.testbed",InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName());
        Method download=BookLookup.class.getDeclaredMethod("download",String.class,int.class);download.setAccessible(true);
        BookLookup lookup=new BookLookup((url,limit)->{
            if(!url.contains("mann-ivanov-ferber.ru"))throw new IOException("Only MIF is enabled for this probe");
            try{byte[] result=(byte[])download.invoke(null,url,limit);android.util.Log.i("LocalCoverProbe","fetched "+url+" / "+result.length+" bytes");return result;}
            catch(InvocationTargetException e){throw new IOException(e.getCause());}catch(ReflectiveOperationException e){throw new IOException(e);}
        },bytes->{android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(bitmap==null)throw new IOException("Invalid image");bitmap.recycle();return bytes;});
        for(String[] sample:new String[][]{{"Прозрачные цветы акварелью. Рисуем в технике «рентген»","Ирина Толчина","9785001959694"},{"Как рисовать акрилом быстро, свободно и смело","Нельсон","9785001466673"}}){
            long start=System.currentTimeMillis();TitleBookSearch.Result result=lookup.findCoverCandidates(sample[0],sample[1],sample[2]);
            assertEquals(sample[0],1,result.candidates.size());TitleBookSearch.Candidate candidate=result.candidates.get(0);assertEquals(sample[2],candidate.isbn);
            assertNotNull(lookup.previewTitle(candidate).cover);android.util.Log.i("LocalCoverProbe","previous live: "+sample[0]+" / "+(System.currentTimeMillis()-start)+"ms / ISBN="+candidate.isbn);
        }
    }
    @Test public void localModelRunsOnConnectedPhone()throws Exception{
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localModel")));
        android.content.Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());
        long start=System.currentTimeMillis();
        try(LocalCoverModel model=new LocalCoverModel(new File(app.getFilesDir(),"cover-agent/model.litertlm"),new File(app.getCacheDir(),"cover-agent"))){
            String answer=model.infer("Return exactly this JSON and nothing else: {\"cover\":0}");
            android.util.Log.i("LocalCoverProbe","answer="+answer+" / "+(System.currentTimeMillis()-start)+"ms");
            assertTrue(answer,answer.contains("\"cover\""));assertTrue(answer,answer.contains("0"));
        }
    }
    @Test public void comparesLocalModelAndPublisherParserOnBothReportedBooks()throws Exception{
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localModel")));
        android.content.Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());
        String[][] books={{"mif-prozrachnye-cvety.html","Прозрачные цветы акварелью. Рисуем в технике «рентген»","Ирина Толчина","9785001959694","prozrachnye-cvety"},{"mif-acrylic.html","Как рисовать акрилом быстро, свободно и смело","Нельсон","9785001466673","kak-risovat-akrilom-bystro-svobodno-i-smelo"}};
        java.util.List<String> failures=new java.util.ArrayList<>();
        long load=System.currentTimeMillis();
        try(LocalCoverModel model=new LocalCoverModel(new File(app.getFilesDir(),"cover-agent/model.litertlm"),new File(app.getCacheDir(),"cover-agent"))){
            android.util.Log.i("LocalCoverProbe","model load="+(System.currentTimeMillis()-load)+"ms");
            for(String[] sample:books){
                String html;try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("local-agent/"+sample[0])){html=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
                long oldStart=System.currentTimeMillis();BookLookup.Metadata previous=PublisherPages.mif(html,sample[3]);assertNotNull(previous);
                android.util.Log.i("LocalCoverProbe","parser: "+sample[0]+" / "+(System.currentTimeMillis()-oldStart)+"ms / "+previous.cover);
                LocalCoverPage page=LocalCoverPage.read(html,"https://www.mann-ivanov-ferber.ru/catalog/product/"+sample[4]+"/",sample[1]);assertFalse(page.images.isEmpty());
                long newStart=System.currentTimeMillis();String answer=model.infer(page.prompt(sample[1],sample[2],sample[3]));
                TitleBookSearch.Candidate found=page.accept(answer,sample[1],sample[2],sample[3]);
                android.util.Log.i("LocalCoverProbe","model: "+sample[0]+" / "+(System.currentTimeMillis()-newStart)+"ms / "+answer+" / accepted="+(found!=null));
                android.util.Log.i("LocalCoverProbe","model PSS="+android.os.Debug.getPss()+"kB");
                if(found==null||!sample[3].equals(found.isbn)||!previous.cover.equals(found.book.cover))failures.add(sample[1]+": "+answer);
            }
        }
        assertTrue(failures.toString(),failures.isEmpty());
    }
    @Test public void localAgentSearchesAndLoadsBothRealCovers()throws Exception{
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localModel")));
        LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());
        Method download=BookLookup.class.getDeclaredMethod("download",String.class,int.class);download.setAccessible(true);
        BookLookup.Transport transport=(url,limit)->{try{return (byte[])download.invoke(null,url,limit);}catch(InvocationTargetException e){throw new IOException(e.getCause());}catch(ReflectiveOperationException e){throw new IOException(e);}};
        for(String[] sample:new String[][]{{"Прозрачные цветы акварелью. Рисуем в технике «рентген»","Ирина Толчина","9785001959694"},{"Как рисовать акрилом быстро, свободно и смело","Нельсон","9785001466673"}}){
            long start=System.currentTimeMillis();TitleBookSearch.Result result=new LocalCoverAgent(app,transport).find(sample[0],sample[1],sample[2]);
            android.util.Log.i("LocalCoverProbe","agent live: "+sample[0]+" / "+(System.currentTimeMillis()-start)+"ms / candidates="+result.candidates.size());
            assertEquals(sample[0],1,result.candidates.size());assertEquals(sample[2],result.candidates.get(0).isbn);
        }
    }

    @Test public void googleIsbnTextGoesDirectlyToLocalModel() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localModel")));
        android.content.Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("ru.homebooks.library.testbed", app.getPackageName());
        java.util.List<String> failures = new java.util.ArrayList<>();
        try (LocalCoverModel model = new LocalCoverModel(new File(app.getFilesDir(), "cover-agent/model.litertlm"), new File(app.getCacheDir(), "cover-agent"))) {
            LocalGoogleBrowser browser = new LocalGoogleBrowser(foreground);
            LocalGoogleBookSearch lookup = new LocalGoogleBookSearch(address -> {
                String html = browser.read(address);
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(app.getFilesDir(), "google-rendered.html"))) { out.write(html.getBytes(StandardCharsets.UTF_8)); }
                return html;
            }, model);
            for (String[] sample : new String[][] {
                    {"9785001959694", "Прозрачные цветы акварелью", "Толчина"},
                    {"9785001466673", "Как рисовать акрилом быстро", "Нельсон"}}) {
                try {
                    long start = System.currentTimeMillis();
                    String evidence = lookup.searchText(sample[0]);
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(app.getFilesDir(), "google-" + sample[0] + ".txt"))) {
                        out.write(evidence.getBytes(StandardCharsets.UTF_8));
                    }
                    android.util.Log.i("LocalCoverProbe", "Google ISBN=" + sample[0] + " / " + evidence.length() + " chars / " + (System.currentTimeMillis() - start) + "ms");
                    String answer = model.infer(LocalGoogleBookSearch.prompt(sample[0], evidence));
                    android.util.Log.i("LocalCoverProbe", "Google model ISBN=" + sample[0] + " / " + (System.currentTimeMillis() - start) + "ms / " + answer);
                    BookLookup.Result result = LocalGoogleBookSearch.extract(answer, evidence);
                    if (!result.title.contains(sample[1]) || !result.author.contains(sample[2])) failures.add(sample[0] + ": " + answer);
                } catch (IOException e) {
                    android.util.Log.i("LocalCoverProbe", "Google ISBN=" + sample[0] + " / failed=" + e);
                    failures.add(sample[0] + ": " + e.getMessage());
                }
            }
        }
        assertTrue(failures.toString(), failures.isEmpty());
    }

    @Test public void localModelChoosesGoogleImagesByIsbn() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localModel")));
        android.content.Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("ru.homebooks.library.testbed", app.getPackageName());
        Method download = BookLookup.class.getDeclaredMethod("download", String.class, int.class);
        download.setAccessible(true);
        LocalGoogleBrowser browser = new LocalGoogleBrowser(foreground);
        java.util.List<String> failures = new java.util.ArrayList<>();
        try (LocalCoverModel model = new LocalCoverModel(new File(app.getFilesDir(), "cover-agent/model.litertlm"), new File(app.getCacheDir(), "cover-agent"))) {
            for (String[] book : new String[][] {{"9785001959694", "Прозрачные цветы акварелью. Рисуем в технике «рентген»", "Ирина Толчина"}, {"9785001466673", "Как рисовать акрилом быстро, свободно и смело", "Марк Нельсон"}}) {
                String isbn = book[0];
                try {
                    long start = System.currentTimeMillis();
                    String html = browser.read(LocalGoogleImages.searchAddress(isbn));
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(app.getFilesDir(), "google-images-" + isbn + ".html"))) { out.write(html.getBytes(StandardCharsets.UTF_8)); }
                    LocalGoogleImages images = LocalGoogleImages.read(html);
                    String prompt = images.prompt(isbn, book[1], book[2]);
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(app.getFilesDir(), "google-images-" + isbn + "-prompt.txt"))) { out.write(prompt.getBytes(StandardCharsets.UTF_8)); }
                    String answer = model.infer(prompt);
                    android.util.Log.i("LocalCoverProbe", "Google Images ISBN=" + isbn + " / " + images.images.size() + " options / " + (System.currentTimeMillis() - start) + "ms / " + answer);
                    LocalGoogleImages.Image image = images.accept(answer);
                    if (image == null) throw new IOException("Модель не выбрала обложку.");
                    byte[] bytes;
                    if (image.address.startsWith("data:image/")) bytes = android.util.Base64.decode(image.address.substring(image.address.indexOf(',') + 1), android.util.Base64.DEFAULT);
                    else {
                        BookLookup.publicUrl(image.address);
                        try { bytes = (byte[]) download.invoke(null, image.address, 5_000_000); }
                        catch (ReflectiveOperationException e) { throw new IOException(e); }
                    }
                    android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bitmap == null) throw new IOException("Результат не является изображением.");
                    android.util.Log.i("LocalCoverProbe", "Google Images ISBN=" + isbn + " / chosen=" + image.description + " / " + bitmap.getWidth() + "x" + bitmap.getHeight());
                    bitmap.recycle();
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(app.getFilesDir(), "google-cover-" + isbn + ".img"))) { out.write(bytes); }
                } catch (IOException e) {
                    android.util.Log.i("LocalCoverProbe", "Google Images ISBN=" + isbn + " / failed=" + e);
                    failures.add(isbn + ": " + e.getMessage());
                }
            }
        }
        assertTrue(failures.toString(), failures.isEmpty());
    }
}
