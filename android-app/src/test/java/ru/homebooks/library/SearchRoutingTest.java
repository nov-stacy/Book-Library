package ru.homebooks.library;

import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class SearchRoutingTest {
    private static final String ISBN="9785041729820",WEB="https://203.0.113.10/";
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static String page(String cover){return "<h1>Книга</h1><script type='application/ld+json'>{\"@type\":\"Book\",\"name\":\"Книга\",\"author\":{\"name\":\"Автор\"},\"isbn\":\""+ISBN+"\",\"image\":\""+cover+"\"}</script>";}
    private static String feed(String...paths){StringBuilder xml=new StringBuilder("<rss><channel>");for(String path:paths)xml.append("<item><title>Книга ").append(ISBN).append("</title><link>").append(WEB).append(path).append("</link></item>");return xml.append("</channel></rss>").toString();}
    private static String publisherPage(String cover){return "<h1 class='book-page__card-title'>Книга</h1><a class='book-page__card-author-link'>Автор</a><div class='book-page__copy-isbn'><span class='copy__val'>"+ISBN+"</span></div><meta property='og:image' content='"+cover+"'>";}

    @Test public void titleMetadataReturnsBeforeImagesAndUnrelatedCatalogs()throws Exception{
        CountDownLatch openLibrary=new CountDownLatch(1),cancelled=new CountDownLatch(1);AtomicInteger other=new AtomicInteger(),images=new AtomicInteger();
        BookLookup lookup=new BookLookup((url,limit)->{
            if(url.contains("openlibrary.org")){openLibrary.countDown();try{new CountDownLatch(1).await(5,TimeUnit.SECONDS);throw new IOException("slow");}catch(InterruptedException e){cancelled.countDown();throw new InterruptedIOException();}}
            if(url.contains("eksmo.ru/search")){try{assertTrue(openLibrary.await(2,TimeUnit.SECONDS));}catch(InterruptedException e){throw new InterruptedIOException();}return bytes("<a class='book__content' href='/book/fast/'>Книга</a>");}
            if(url.endsWith("/book/fast/"))return bytes(publisherPage("https://cdn.eksmo.ru/slow.jpg"));
            if(url.endsWith("slow.jpg")){images.incrementAndGet();throw new AssertionError("Metadata must not wait for an image");}
            other.incrementAndGet();throw new IOException("Unrelated source");
        },b->b);
        long start=System.nanoTime();TitleBookSearch.Result result=lookup.findByTitle("Книга","Автор",ISBN);
        assertEquals(1,result.candidates.size());assertEquals(ISBN,result.candidates.get(0).isbn);
        assertEquals(0,images.get());assertEquals(0,other.get());assertTrue(cancelled.await(2,TimeUnit.SECONDS));
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<2500);
    }
    @Test public void isbnWebSearchStartsWhilePreferredCatalogsAreStillBlocked()throws Exception{
        CountDownLatch preferred=new CountDownLatch(2);AtomicInteger interrupted=new AtomicInteger();
        BookLookup lookup=new BookLookup((url,limit)->{
            if(url.contains("bing.com")){assertEquals(0,preferred.getCount());return bytes(feed("exact"));}
            if(url.equals(WEB+"exact"))return bytes(page(""));
            if(url.contains("eksmo.ru")||url.contains("openlibrary.org"))preferred.countDown();
            try{new CountDownLatch(1).await(5,TimeUnit.SECONDS);throw new IOException("slow");}catch(InterruptedException e){interrupted.incrementAndGet();throw new InterruptedIOException();}
        },b->b);
        long start=System.nanoTime();BookLookup.Result result=lookup.findMetadata(ISBN);
        assertEquals("Книга",result.title);assertEquals("Автор",result.author);assertNull(result.cover);
        assertTrue("Web discovery must not wait five seconds for the catalogs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<3000);
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);while(interrupted.get()<2&&System.nanoTime()<until)Thread.yield();assertTrue(interrupted.get()>=2);
    }
    @Test public void unverifiedCoverLinkCannotSuppressExactWebEdition(){
        AtomicInteger images=new AtomicInteger(),web=new AtomicInteger();
        BookLookup lookup=new BookLookup((url,limit)->{
            if(url.contains("openlibrary.org/search"))return bytes("{\"docs\":[{\"title\":\"Книга сборник\",\"cover_i\":42}]}");
            if(url.contains("bing.com")){web.incrementAndGet();return bytes(feed("exact"));}
            if(url.equals(WEB+"exact"))return bytes(page(""));
            if(url.contains("covers.openlibrary")){images.incrementAndGet();throw new AssertionError("Metadata search must not download images");}
            if(url.contains("mann-ivanov"))return bytes("{\"products\":[]}");return bytes("<main></main>");
        },b->b);
        TitleBookSearch.Result result=lookup.findByTitle("Книга","",ISBN);
        assertTrue(web.get()>0);assertFalse(result.candidates.isEmpty());assertEquals(ISBN,result.candidates.get(0).isbn);assertEquals(0,images.get());
    }
    @Test public void coverSearchContinuesAfterBrokenCatalogAndWebImages(){
        AtomicInteger badCatalog=new AtomicInteger(),badWeb=new AtomicInteger(),good=new AtomicInteger();
        BookLookup lookup=new BookLookup((url,limit)->{
            if(url.contains("eksmo.ru/search"))return bytes("<a class='book__content' href='/book/broken/'>Книга</a>");
            if(url.endsWith("/book/broken/"))return bytes(publisherPage("https://cdn.eksmo.ru/broken.jpg"));
            if(url.endsWith("broken.jpg")){badCatalog.incrementAndGet();throw new IOException("HTTP 404");}
            if(url.contains("openlibrary.org"))return bytes("{\"docs\":[]}");
            if(url.contains("bing.com"))return bytes(feed("bad","good"));
            if(url.equals(WEB+"bad"))return bytes(page(WEB+"bad.jpg"));
            if(url.equals(WEB+"good"))return bytes(page(WEB+"good.jpg"));
            if(url.equals(WEB+"bad.jpg")){badWeb.incrementAndGet();throw new IOException("HTTP 404");}
            if(url.equals(WEB+"good.jpg")){good.incrementAndGet();return bytes("valid image");}
            if(url.contains("mann-ivanov"))return bytes("{\"products\":[]}");return bytes("<main></main>");
        },b->b);
        TitleBookSearch.Result result=lookup.findCoverCandidates("Книга","Автор",ISBN);
        assertEquals(1,result.candidates.size());assertEquals(WEB+"good.jpg",result.candidates.get(0).book.cover);assertEquals(ISBN,result.candidates.get(0).isbn);
        assertEquals(1,badCatalog.get());assertEquals(1,badWeb.get());assertEquals(1,good.get());
    }
    @Test public void titleWebSearchStartsWhilePreferredCatalogsAreBlocked()throws Exception{
        CountDownLatch preferred=new CountDownLatch(2);
        TitleBookSearch search=new TitleBookSearch((url,limit)->{
            if(url.contains("bing.com")){assertEquals(0,preferred.getCount());return bytes(feed("exact"));}
            if(url.equals(WEB+"exact"))return bytes(page(""));
            if(url.contains("eksmo.ru")||url.contains("openlibrary.org"))preferred.countDown();
            try{new CountDownLatch(1).await(5,TimeUnit.SECONDS);throw new IOException("slow");}catch(InterruptedException e){throw new InterruptedIOException();}
        },"");
        long start=System.nanoTime();TitleBookSearch.Result result=search.find("Книга","Автор",ISBN);
        assertEquals(1,result.candidates.size());assertEquals(ISBN,result.candidates.get(0).isbn);assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<3000);
    }
    private static String piterPage(){return "<link rel='canonical' href='https://www.piter.com/collection/all/product/exact'><h1>Книга</h1><p class='author'>Автор</p><li><span>ISBN:</span><div class='grid-7'>9785496004749</div></li>";}
    @Test public void knownIsbnAvoidsLongPublisherTitleQuery(){
        AtomicInteger publisher=new AtomicInteger();
        TitleBookSearch.Result result=new TitleBookSearch((url,limit)->{
            if(url.contains("piter.com")){publisher.incrementAndGet();assertEquals("https://www.piter.com/collection/all?q=9785496004749",url);return bytes(piterPage());}
            if(url.contains("openlibrary"))return bytes("{\"docs\":[]}");throw new IOException("Unrelated source");
        },"").find("Книга","Автор","9785496004749");
        assertEquals(1,result.candidates.size());assertEquals("9785496004749",result.candidates.get(0).isbn);assertEquals(1,publisher.get());
    }
    @Test public void preferredCatalogCanFinishItsOwnCardAfterFiveSeconds()throws Exception{
        BookLookup lookup=new BookLookup((url,limit)->{
            if(url.contains("piter.com")){try{new CountDownLatch(1).await(5200,TimeUnit.MILLISECONDS);}catch(InterruptedException e){throw new InterruptedIOException();}return bytes(piterPage());}
            if(url.contains("openlibrary"))return bytes("{}");if(url.contains("bing.com"))return bytes("<rss><channel/></rss>");if(url.contains("duckduckgo"))return bytes("<div class='results'></div>");return bytes("<main></main>");
        },b->b);
        long start=System.nanoTime();BookLookup.Result result=lookup.findMetadata("9785496004749");
        assertEquals("Книга",result.title);assertEquals("Автор",result.author);assertNull(result.cover);assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<8500);
    }
}
