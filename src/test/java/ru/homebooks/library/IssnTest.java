package ru.homebooks.library;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import static org.junit.Assert.*;

public class IssnTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    @Test public void validatesCheckDigitAndFormatsCompactOrLowercaseInput(){
        assertEquals("2049-3630",Issn.normalize(" 20493630 "));
        assertEquals("2434-561X",Issn.normalize("2434-561x"));
        assertEquals("1234-5679",Issn.normalize("1234-5679"));
        for(String invalid:new String[]{"1234-5678","9780306406157","1234567","X2345679","1234/5679","", "0000-0000"})
            assertNull(invalid,Issn.normalize(invalid));
    }
    private Book issue(String isbn,String issn){
        return new Book(Book.newLocalId(),isbn,"Выпуск","Автор",42,ReadingStatus.READ,BookLocation.PARENTS,"2026-12-01",BookKind.MAGAZINE,issn);
    }
    @Test public void csvAndZipKeepSharedIssnWithoutLosingIsbnOrStableIds()throws Exception{
        List<Book> books=Arrays.asList(issue("9780306406157","2049-3630"),issue("","2049-3630"),issue("","2434-561X"));
        StringWriter csv=new StringWriter();Csv.write(csv,books);
        check(books,Csv.read(new StringReader(csv.toString())));
        ByteArrayOutputStream zip=new ByteArrayOutputStream();LibraryBackup.write(zip,books,id->new File(temp.getRoot(),"absent"));
        try(LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(zip.toByteArray()),temp.getRoot())){check(books,archive.books);}
    }
    private void check(List<Book> expected,List<Book> actual){
        assertEquals(3,actual.size());
        for(int i=0;i<3;i++){Book a=expected.get(i),b=actual.get(i);assertEquals(a.issn,b.issn);assertEquals(a.isbn,b.isbn);assertEquals(a.id,b.id);assertEquals(a.kind,b.kind);assertEquals(a.readOn,b.readOn);}
    }
    @Test public void csvAcceptsIssnWithoutIsbnAndRejectsBadCheckDigit()throws Exception{
        Book book=Csv.read(new StringReader("title,ISSN\nЖурнал,2434561x\n")).get(0);
        assertEquals("2434-561X",book.issn);assertEquals("",book.isbn);assertTrue(Book.isLocalId(book.id));
        try{Csv.read(new StringReader("title,ISSN\nЖурнал,1234-5678\n"));fail("Bad ISSN accepted");}catch(IOException expected){assertTrue(expected.getMessage().contains("ISSN"));}
        assertEquals("",Csv.read(new StringReader("title\nКнига\n")).get(0).issn);
    }
    @Test public void searchFindsEveryIssueWithOrWithoutHyphen(){
        Book a=issue("","2049-3630"),b=issue("","2049-3630"),c=issue("","");
        BookListIndex index=new BookListIndex(Arrays.asList(a,b,c),Collections.emptyMap(),Collections.emptyMap(),Collections.emptyMap());
        for(String query:new String[]{"2049-3630","20493630"}){
            List<Book> found=index.filter(new BookListIndex.Query(query,null,null,false,false,false,Collections.emptySet(),Collections.emptySet()),null);
            assertEquals(Arrays.asList(a,b),found);
        }
    }
    @Test public void oldBackupsWithoutIssnStillRestoreAndBadNewValuesAreRejected()throws Exception{
        for(int version:new int[]{1,9}){
            try(LibraryBackup.Archive archive=readManifest(manifest(version,null))){assertEquals("",archive.books.get(0).issn);assertEquals("9780306406157",archive.books.get(0).isbn);}
        }
        try(LibraryBackup.Archive archive=readManifest(manifest(10,"2434-561X"))){assertEquals("2434-561X",archive.books.get(0).issn);}
        for(String invalid:new String[]{"1234-5678","9780306406157"}){
            int count=temp.getRoot().list().length;
            try(LibraryBackup.Archive ignored=readManifest(manifest(10,invalid))){fail("Bad backup ISSN accepted");}catch(IOException expected){assertTrue(expected.getMessage().contains("ISSN"));}
            assertEquals(count,temp.getRoot().list().length);
        }
    }
    private JSONObject manifest(int version,String issn)throws Exception{
        JSONObject row=new JSONObject().put("id","9780306406157").put("isbn","9780306406157").put("title","Книга").put("author","").put("addedAt",42).put("status",0).put("cover",false).put("publicationKind",0);
        if(issn!=null)row.put("issn",issn);
        return new JSONObject().put("format","home-library-backup").put("version",version).put("books",new JSONArray().put(row)).put("collections",new JSONArray()).put("bookTypes",new JSONArray()).put("readingChallenges",new JSONArray()).put("series",new JSONArray()).put("readingMaps",ReadingMapCatalog.empty().toJson());
    }
    private LibraryBackup.Archive readManifest(JSONObject manifest)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(bytes)){zip.putNextEntry(new ZipEntry("library.json"));zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
        return LibraryBackup.read(new ByteArrayInputStream(bytes.toByteArray()),temp.getRoot());
    }
}
