package ru.homebooks.library;

import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.*;
import java.net.URLDecoder;
import static org.junit.Assert.*;

public class TitleBookSearchTest {
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    @Test public void titleResultsAllowMissingIsbnButPrioritizeExactEdition(){
        TitleBookSearch search=new TitleBookSearch((url,limit)->{
            if(url.contains("googleapis.com")){
                assertTrue(url.contains("q=%22Art%22"));assertTrue(url.contains("inauthor%3A%22Author%22"));
                return bytes("{\"items\":[{\"volumeInfo\":{\"title\":\"Art unknown edition\"}},{\"volumeInfo\":{\"title\":\"Art exact edition\",\"industryIdentifiers\":[{\"type\":\"ISBN_13\",\"identifier\":\"9785001178552\"}]}}]}");
            }
            if(url.contains("openlibrary"))return bytes("{\"docs\":[{\"title\":\"Art collected editions\",\"isbn\":[\"9785001178552\"],\"cover_i\":42}]}");
            if(url.contains("mann-ivanov"))return bytes("{\"products\":[]}");
            return bytes("<main></main>");
        },"test-key");
        TitleBookSearch.Result result=search.find("Art","Author","9785001178552");
        assertFalse(result.incomplete);assertFalse(result.candidates.isEmpty());
        assertEquals("Art exact edition",result.candidates.get(0).book.title);
        assertEquals("ISBN совпадает",result.candidates.get(0).editionNote("978-5-00117-855-2"));
        for(TitleBookSearch.Candidate c:result.candidates)if(c.book.source.equals("Open Library"))assertEquals("",c.isbn);
    }
    @Test public void unavailableCatalogDoesNotHideOtherResults(){
        TitleBookSearch.Result result=new TitleBookSearch((url,limit)->{
            if(url.contains("openlibrary"))return bytes("{\"docs\":[{\"title\":\"Book: a guide\",\"author_name\":[\"Writer\"]}]}");
            throw new IOException("offline");
        },"").find("Book","","");
        assertTrue(result.incomplete);assertEquals(1,result.candidates.size());assertEquals("Writer",result.candidates.get(0).book.author);
    }
    @Test public void emptyTitleDoesNotContactSources(){
        AtomicInteger calls=new AtomicInteger();
        assertTrue(new TitleBookSearch((url,limit)->{calls.incrementAndGet();return bytes("");},"").find("  ","","").candidates.isEmpty());assertEquals(0,calls.get());
    }
    @Test public void differentIsbnIsExplicit(){
        TitleBookSearch.Candidate candidate=new TitleBookSearch.Candidate("Book","","","Publisher","9785041729820");
        assertTrue(candidate.editionNote("9785001178552").contains("другое издание"));
        assertEquals("ISBN у источника не указан",new TitleBookSearch.Candidate("Book","","","Publisher","").editionNote("9785001178552"));
    }
    @Test public void publisherTitleSearchReadsEditionAndCover()throws Exception{
        TitleBookSearch.Result result=new TitleBookSearch((url,limit)->{
            if(url.contains("product/search"))return bytes("{\"products\":[{\"url\":\"https://www.mann-ivanov-ferber.ru/catalog/product/art/\"}]}");
            if(url.endsWith("/catalog/product/art/"))return bytes("<script id='__NEXT_DATA__'>{\"props\":{\"pageProps\":{\"storeSnapshot\":{\"productCardStore\":{\"product\":{\"releaseParameters\":\"<p>ISBN 978-5-00117-855-2</p>\",\"baseData\":{\"title\":\"Art\",\"authors\":[{\"name\":\"Artist\"}],\"cover\":{\"large\":\"/assets/art.jpg\"}}}}}}}}</script>");
            if(url.contains("openlibrary"))return bytes("{\"docs\":[]}");
            return bytes("<main></main>");
        },"").find("Art","","9785001178552");
        assertEquals(1,result.candidates.size());TitleBookSearch.Candidate c=result.candidates.get(0);
        assertEquals("9785001178552",c.isbn);assertEquals("Artist",c.book.author);assertEquals("https://www.mann-ivanov-ferber.ru/assets/art.jpg",c.book.cover);
    }
    @Test public void mifFindsFullTitleWhenPublisherSearchOnlyIndexesMainTitle()throws Exception{
        String title="Прозрачные цветы акварелью. Рисуем в технике «рентген»";
        for(String isbn:new String[]{"9785001959694",""}){
            List<String> queries=Collections.synchronizedList(new ArrayList<>());
            TitleBookSearch.Result result=mifSearch(queries).find(title,"Ирина Толчина",isbn,c->!c.book.cover.isEmpty(),true);
            assertEquals(1,result.candidates.size());TitleBookSearch.Candidate candidate=result.candidates.get(0);
            assertEquals(title,candidate.book.title);assertEquals("Ирина Толчина",candidate.book.author);
            assertEquals("9785001959694",candidate.isbn);assertTrue(candidate.book.cover.endsWith("Prozrachnye_cvety-cover3D-800-transp-min.png"));
            assertTrue(queries.contains(title));assertTrue(queries.contains("Прозрачные цветы акварелью"));
        }
    }
    @Test public void mifShorterQueryStillRejectsWrongAuthorOrSubtitle()throws Exception{
        for(String[] query:new String[][]{{"Прозрачные цветы акварелью. Рисуем в технике «рентген»","Другой автор"},{"Прозрачные цветы акварелью. Совершенно другая техника","Ирина Толчина"}}){
            assertTrue(mifSearch(new ArrayList<>()).find(query[0],query[1],"9785001959694",c->true,true).candidates.isEmpty());
        }
    }
    @Test public void mifLoadsAcrylicCoverWhenProductPageIsStillBeingGenerated()throws Exception{
        String title="Как рисовать акрилом быстро, свободно и смело",url="https://www.mann-ivanov-ferber.ru/catalog/product/kak-risovat-akrilom-bystro-svobodno-i-smelo/";
        String html;try(InputStream in=getClass().getResourceAsStream("/publishers/mif-acrylic.html")){html=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
        String next=org.jsoup.Jsoup.parse(html).selectFirst("script#__NEXT_DATA__").data();
        org.json.JSONObject loaded=new org.json.JSONObject(next).getJSONObject("props");
        AtomicInteger dataRequests=new AtomicInteger();
        TitleBookSearch.Result result=new TitleBookSearch((request,limit)->{
            if(request.contains("/product/search?query="))return bytes("{\"products\":[{\"url\":\""+url+"\"}]}");
            if(request.equals(url))return bytes("<script id='__NEXT_DATA__'>{\"props\":{\"pageProps\":{}},\"isFallback\":true,\"buildId\":\"fixture-build\",\"locale\":\"ru\"}</script>");
            if(request.equals("https://www.mann-ivanov-ferber.ru/_next/data/fixture-build/ru/catalog/product/kak-risovat-akrilom-bystro-svobodno-i-smelo.json")){dataRequests.incrementAndGet();return bytes(loaded.toString());}
            throw new IOException("Offline catalog fixture");
        },"").find(title,"Нельсон","9785001466673",c->!c.book.cover.isEmpty(),true);
        assertEquals(1,dataRequests.get());assertEquals(1,result.candidates.size());TitleBookSearch.Candidate candidate=result.candidates.get(0);
        assertEquals("9785001466673",candidate.isbn);assertEquals("Марк Нельсон",candidate.book.author);
        assertEquals(title+". 50 эффектных картин, которые несложно повторить",candidate.book.title);assertTrue(candidate.book.cover.endsWith("-big.png"));
    }
    private TitleBookSearch mifSearch(List<String> queries)throws Exception{
        String html;try(InputStream in=getClass().getResourceAsStream("/publishers/mif-prozrachnye-cvety.html")){html=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
        return new TitleBookSearch((url,limit)->{
            if(url.contains("mann-ivanov-ferber.ru/product/search?query=")){
                String query=URLDecoder.decode(url.substring(url.indexOf("query=")+6),"UTF-8");queries.add(query);
                return bytes(query.equals("Прозрачные цветы акварелью")?"{\"products\":[{\"url\":\"http://www.mann-ivanov-ferber.ru/catalog/product/prozrachnye-cvety/\"}]}":"{\"products\":[]}");
            }
            if(url.endsWith("/catalog/product/prozrachnye-cvety/"))return bytes(html);
            if(url.contains("openlibrary"))return bytes("{\"docs\":[]}");
            throw new IOException("Offline catalog fixture");
        },"");
    }
    @Test public void rejectsUnrelatedTitlesAndAllowsSubtitleAndTypography(){
        assertFalse(TitleBookSearch.relevant(new TitleBookSearch.Candidate("Искусство кино","","","", ""),"Непонятное искусство",""));
        assertFalse(TitleBookSearch.relevant(new TitleBookSearch.Candidate("Непонятное искусствоведение","","","", ""),"Непонятное искусство",""));
        assertTrue(TitleBookSearch.relevant(new TitleBookSearch.Candidate("Непонятное искусство. От Моне до Бэнкси","Уилл Гомперц","","", ""),"«НЕПОНЯТНОЕ искусство»","Гомперц"));
        assertTrue(TitleBookSearch.relevant(new TitleBookSearch.Candidate("Всё об искусстве","","","", ""),"Все об искусстве",""));
        assertFalse(TitleBookSearch.relevant(new TitleBookSearch.Candidate("Непонятное искусство","Другой автор","","", ""),"Непонятное искусство","Гомперц"));
    }
    @Test public void googleUsesOnePlainPhraseAndRejectsIrrelevantResults(){
        AtomicInteger googleCalls=new AtomicInteger();
        TitleBookSearch.Result result=new TitleBookSearch((url,limit)->{
            if(url.contains("googleapis")){
                googleCalls.incrementAndGet();
                assertFalse(url.contains("q=intitle"));
                return bytes("{\"items\":[{\"volumeInfo\":{\"title\":\"Непонятное искусство. От Моне до Бэнкси\",\"authors\":[\"Уилл Гомперц\"],\"imageLinks\":{\"thumbnail\":\"https://books.google.com/cover.jpg\"}}},{\"volumeInfo\":{\"title\":\"Искусство\"}}]}");
            }
            if(url.contains("openlibrary"))return bytes("{\"docs\":[{\"title\":\"Искусство кино\"}]}");
            if(url.contains("mann-ivanov"))return bytes("{\"products\":[]}");
            return bytes("<main></main>");
        },"test-key").find("Непонятное искусство","","");
        assertEquals(1,googleCalls.get());assertEquals(1,result.candidates.size());
        assertEquals("Уилл Гомперц",result.candidates.get(0).book.author);assertFalse(result.candidates.get(0).book.cover.isEmpty());
    }
    @Test public void sindbadReadsOnlyOwnEditionAndAuthor(){
        TitleBookSearch.Candidate c=TitleBookSearch.parseSindbad("<div id='content'><h1>Непонятное искусство</h1><div class='product-info'><div class='description'><span>Автор:</span> Уилл Гомперц<br><span>Переводчик:</span> Другой человек</div><div class='image'><a href='https://sindbadbooks.ru/image/cover.png'>Cover</a></div></div><div id='tab-attribute'><table><tr><td>5 - ISBN</td><td>978-5-905891-62-5</td></tr></table></div><div>Рекомендации ISBN 9785906837424</div></div>");
        assertNotNull(c);assertEquals("Уилл Гомперц",c.book.author);assertEquals("9785905891625",c.isbn);
        assertTrue(c.editionNote("9785906837424").contains("другое издание"));assertEquals("https://sindbadbooks.ru/image/cover.png",c.book.cover);
    }
}
