package ru.homebooks.library;

import android.graphics.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.lang.reflect.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.*;
import static org.junit.Assert.*;

/** Explicit, read-only live probe using public control books and no Google API key. */
public class SearchPerformanceDeviceTest {
    @Test public void measureMetadataTitleAndCoverSearch()throws Exception{
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("liveSearch")));
        android.content.Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",context.getPackageName());
        Method download=BookLookup.class.getDeclaredMethod("download",String.class,int.class);download.setAccessible(true);JSONArray rows=new JSONArray();
        String[][] samples={{"9785496004749","Раз, два, три, четыре, пять — я умею рисовать"},{"9785001417163","Рисуем мангу акварельными карандашами"}};
        String onlyIsbn=InstrumentationRegistry.getArguments().getString("searchIsbn","");
        for(String[] sample:samples)if(onlyIsbn.isEmpty()||onlyIsbn.equals(sample[0]))for(String mode:new String[]{"isbnMetadata","titleMetadata","cover"}){
            Map<String,Integer> hosts=new TreeMap<>();
            JSONArray requests=new JSONArray();java.util.concurrent.atomic.AtomicInteger sequence=new java.util.concurrent.atomic.AtomicInteger();
            BookLookup.Transport network=(url,limit)->{
                String host=URI.create(url).getHost();assertFalse("Google must not be requested",host.contains("googleapis"));synchronized(hosts){hosts.put(host,hosts.getOrDefault(host,0)+1);}
                long requestStart=System.nanoTime();JSONObject request=new JSONObject();
                try{
                    request.put("url",url);byte[] data=(byte[])download.invoke(null,url,limit);request.put("bytes",data.length);
                    if(host.equals("www.piter.com")){String file="search-probe-"+mode+"-"+sequence.incrementAndGet()+".html";try(OutputStream out=new FileOutputStream(new File(context.getCacheDir(),file))){out.write(data);}request.put("capture",file);}
                    return data;
                }catch(InvocationTargetException e){Throwable cause=e.getCause();try{request.put("error",cause.toString());}catch(JSONException ignored){}throw cause instanceof IOException?(IOException)cause:new IOException(cause);}catch(ReflectiveOperationException|JSONException e){throw new IOException(e);}
                finally{try{request.put("elapsedMs",(System.nanoTime()-requestStart)/1000000d);}catch(JSONException ignored){}synchronized(requests){requests.put(request);}}
            };
            BookLookup lookup=new BookLookup(new CatalogRequestCache(network),bytes->{Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(bitmap==null)throw new IOException("Invalid image");bitmap.recycle();return bytes;},"");
            JSONObject row=new JSONObject();long start=System.nanoTime();int count=0;boolean exact=false;String name="";
            if(mode.equals("isbnMetadata")){BookLookup.Result result=lookup.findMetadata(sample[0]);name=result.title;count=name.isEmpty()?0:1;exact=count>0;assertNull(result.cover);}
            else{
                TitleBookSearch.Result result=mode.equals("cover")?lookup.findCoverCandidates(sample[1],"",sample[0]):lookup.findByTitle(sample[1],"",sample[0]);count=result.candidates.size();
                for(TitleBookSearch.Candidate candidate:result.candidates)if(sample[0].equals(candidate.isbn)){exact=true;name=candidate.book.title;break;}
                row.put("incomplete",result.incomplete);
            }
            row.put("isbn",sample[0]);row.put("mode",mode);row.put("elapsedMs",(System.nanoTime()-start)/1000000d);row.put("results",count);row.put("exactEdition",exact);row.put("title",name);
            synchronized(hosts){row.put("requestsByHost",new JSONObject(hosts));}rows.put(row);android.util.Log.i("SearchPerformance",row.toString());
            synchronized(requests){row.put("requests",requests);}
        }
        JSONObject report=new JSONObject();report.put("environment","QA Android emulator; live network; no Google key; cold per-search response cache");report.put("results",rows);
        try(OutputStream output=new FileOutputStream(new File(context.getCacheDir(),"search-performance.json"))){output.write(report.toString(2).getBytes(StandardCharsets.UTF_8));}
    }
}
