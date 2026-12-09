package ru.homebooks.library;

import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

public class ReadingMapBackupTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private ReadingMapCatalog source()throws Exception{return new ReadingMapCatalog(Files.readString(Path.of("src/main/assets/reading-maps.json")));}
    private byte[] zip(JSONObject manifest)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(ZipOutputStream zip=new ZipOutputStream(bytes)){zip.putNextEntry(new ZipEntry("library.json"));zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();}return bytes.toByteArray();
    }
    private JSONObject manifest(int version)throws JSONException{
        return new JSONObject().put("format","home-library-backup").put("version",version).put("books",new JSONArray()).put("collections",new JSONArray()).put("bookTypes",new JSONArray()).put("readingChallenges",new JSONArray()).put("series",new JSONArray());
    }
    @Test public void allMapsRoundTripIncludingBooksMissingFromLibrary()throws Exception{
        ReadingMapCatalog source=source();ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        LibraryBackup.write(bytes,Collections.emptyList(),id->new File(temp.getRoot(),"absent"),Collections.emptyList(),Collections.emptyList(),Collections.emptyMap(),Collections.emptyList(),source);
        try(LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(bytes.toByteArray()),temp.getRoot())){
            assertTrue(archive.books.isEmpty());assertEquals(source.toJson().toString(),archive.readingMaps.toJson().toString());
        }
    }
    @Test public void oldArchivesHaveNoMapsToMerge()throws Exception{
        for(int version:new int[]{1,8})try(LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(zip(manifest(version))),temp.getRoot())){assertTrue(archive.readingMaps.routes.isEmpty());}
    }
    @Test public void corruptMapGraphAndMissingMapSectionAreRejectedBeforeRestore()throws Exception{
        JSONObject catalog=source().toJson(),route=catalog.getJSONArray("maps").getJSONObject(0);String node=route.getJSONArray("nodes").getJSONObject(0).getString("id");
        route.getJSONArray("edges").put(new JSONObject().put("from",node).put("to",node).put("kind","next"));
        for(JSONObject manifest:new JSONObject[]{manifest(9),manifest(9).put("readingMaps",catalog)}){
            int count=temp.getRoot().list().length;
            try(LibraryBackup.Archive ignored=LibraryBackup.read(new ByteArrayInputStream(zip(manifest)),temp.getRoot())){fail("Invalid map archive accepted");}catch(IOException expected){}
            assertEquals(count,temp.getRoot().list().length);
        }
    }
}
