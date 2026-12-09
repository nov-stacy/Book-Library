package ru.homebooks.library;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

public class BookKindTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    @Test public void everyKindSurvivesCsvAndBackupAlongsideOtherBookProperties()throws Exception{
        List<Book> books=new ArrayList<>();
        for(BookKind kind:BookKind.values())books.add(new Book(Book.newLocalId(),"",kind.label,"Автор",42,
            ReadingStatus.READ,BookLocation.PARENTS,"2026-10-30",kind));
        StringWriter csv=new StringWriter();Csv.write(csv,books);
        assertBooks(books,Csv.read(new StringReader(csv.toString())));
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        LibraryBackup.write(bytes,books,id->new File(temp.getRoot(),"missing"));
        try(LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(bytes.toByteArray()),temp.getRoot())){
            assertBooks(books,archive.books);
        }
    }
    private void assertBooks(List<Book> expected,List<Book> actual){
        assertEquals(expected.size(),actual.size());
        for(int i=0;i<expected.size();i++){
            Book a=expected.get(i),b=actual.get(i);
            assertEquals(a.kind,b.kind);assertEquals(a.id,b.id);assertEquals(a.title,b.title);
            assertEquals(a.status,b.status);assertEquals(a.location,b.location);assertEquals(a.readOn,b.readOn);
        }
    }
    @Test public void legacyCsvAndBackupDefaultToBook()throws Exception{
        assertEquals(BookKind.BOOK,Csv.read(new StringReader("Название,Автор\nКнига,Автор\n")).get(0).kind);
        JSONObject row=new JSONObject().put("isbn","9780306406157").put("title","Старая книга").put("author","")
            .put("addedAt",42).put("status",0).put("cover",false);
        JSONObject manifest=new JSONObject().put("format","home-library-backup").put("version",1).put("books",new JSONArray().put(row));
        try(LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(zip(manifest)),temp.getRoot())){
            assertEquals(BookKind.BOOK,archive.books.get(0).kind);
        }
    }
    @Test public void unknownCsvKindIsRejectedWithItsRowNumber()throws Exception{
        try{Csv.read(new StringReader("Название,Тип\nКнига,Неизвестный\n"));fail("Invalid kind must not silently become a book");}
        catch(IOException expected){assertTrue(expected.getMessage().contains("Строка 2"));}
    }
    @Test public void malformedBackupKindIsRejectedAndStagingIsRemoved()throws Exception{
        for(Object invalid:new Object[]{99,JSONObject.NULL}){
            JSONObject row=new JSONObject().put("id","9780306406157").put("isbn","9780306406157").put("title","Книга").put("author","")
                .put("addedAt",42).put("status",0).put("cover",false).put("publicationKind",invalid);
            JSONObject manifest=new JSONObject().put("format","home-library-backup").put("version",8).put("books",new JSONArray().put(row))
                .put("collections",new JSONArray()).put("bookTypes",new JSONArray()).put("readingChallenges",new JSONArray()).put("series",new JSONArray());
            int files=temp.getRoot().list().length;
            try(LibraryBackup.Archive ignored=LibraryBackup.read(new ByteArrayInputStream(zip(manifest)),temp.getRoot())){fail("Invalid kind must be rejected");}
            catch(IOException expected){}
            assertEquals(files,temp.getRoot().list().length);
        }
    }
    private byte[] zip(JSONObject manifest)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream out=new ZipOutputStream(bytes)){
            out.putNextEntry(new ZipEntry("library.json"));out.write(manifest.toString().getBytes(StandardCharsets.UTF_8));out.closeEntry();
        }
        return bytes.toByteArray();
    }
}
