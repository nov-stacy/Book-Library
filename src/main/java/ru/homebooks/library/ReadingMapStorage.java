package ru.homebooks.library;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** SQLite representation of the route graph. Call mutations inside a transaction. */
final class ReadingMapStorage {
    static void createAndSeed(SQLiteDatabase db,Context context){
        db.execSQL("CREATE TABLE reading_maps (id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, family TEXT NOT NULL, sort_order INTEGER NOT NULL UNIQUE CHECK(sort_order>=0))");
        // These are fallback identities, deliberately independent of books: a missing/deleted book stays on its map.
        db.execSQL("CREATE TABLE reading_map_books (book_id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, author TEXT NOT NULL)");
        db.execSQL("CREATE TABLE reading_map_nodes (map_id TEXT NOT NULL REFERENCES reading_maps(id) ON DELETE CASCADE, id TEXT NOT NULL, selection TEXT NOT NULL, sort_order INTEGER NOT NULL CHECK(sort_order>=0), PRIMARY KEY(map_id,id), UNIQUE(map_id,sort_order))");
        db.execSQL("CREATE TABLE reading_map_node_books (map_id TEXT NOT NULL, node_id TEXT NOT NULL, book_id TEXT NOT NULL REFERENCES reading_map_books(book_id), sort_order INTEGER NOT NULL CHECK(sort_order>=0), PRIMARY KEY(map_id,node_id,book_id), UNIQUE(map_id,node_id,sort_order), FOREIGN KEY(map_id,node_id) REFERENCES reading_map_nodes(map_id,id) ON DELETE CASCADE)");
        db.execSQL("CREATE TABLE reading_map_edges (map_id TEXT NOT NULL, from_node TEXT NOT NULL, to_node TEXT NOT NULL, kind TEXT NOT NULL CHECK(kind IN ('next','branch','support')), sort_order INTEGER NOT NULL CHECK(sort_order>=0), PRIMARY KEY(map_id,from_node,to_node), UNIQUE(map_id,sort_order), FOREIGN KEY(map_id,from_node) REFERENCES reading_map_nodes(map_id,id) ON DELETE CASCADE, FOREIGN KEY(map_id,to_node) REFERENCES reading_map_nodes(map_id,id) ON DELETE CASCADE)");
        try(Reader reader=new InputStreamReader(context.getAssets().open(ReadingMapCatalog.SEED_ASSET),StandardCharsets.UTF_8)){
            StringBuilder json=new StringBuilder();char[] buffer=new char[8192];int count;
            while((count=reader.read(buffer))!=-1)json.append(buffer,0,count);
            replace(db,new ReadingMapCatalog(json.toString()));
        }catch(IOException|JSONException error){throw new SQLiteException("Could not migrate reading maps",error);}
    }

    static ReadingMapCatalog read(SQLiteDatabase db){
        try{
            JSONObject books=new JSONObject();
            try(Cursor c=db.rawQuery("SELECT book_id,title,author FROM reading_map_books ORDER BY book_id",null)){
                while(c.moveToNext())books.put(c.getString(0),new JSONObject().put("title",c.getString(1)).put("author",c.getString(2)));
            }
            Map<String,JSONObject> maps=new LinkedHashMap<>();Map<String,Map<String,JSONObject>> nodes=new HashMap<>();
            try(Cursor c=db.rawQuery("SELECT id,title,family FROM reading_maps ORDER BY sort_order",null)){
                while(c.moveToNext()){
                    String id=c.getString(0);nodes.put(id,new HashMap<>());
                    maps.put(id,new JSONObject().put("id",id).put("title",c.getString(1)).put("family",c.getString(2)).put("nodes",new JSONArray()).put("edges",new JSONArray()));
                }
            }
            try(Cursor c=db.rawQuery("SELECT map_id,id,selection FROM reading_map_nodes ORDER BY map_id,sort_order",null)){
                while(c.moveToNext()){
                    JSONObject node=new JSONObject().put("id",c.getString(1)).put("selection",c.getString(2)).put("books",new JSONArray());
                    nodes.get(c.getString(0)).put(c.getString(1),node);maps.get(c.getString(0)).getJSONArray("nodes").put(node);
                }
            }
            try(Cursor c=db.rawQuery("SELECT map_id,node_id,book_id FROM reading_map_node_books ORDER BY map_id,node_id,sort_order",null)){
                while(c.moveToNext())nodes.get(c.getString(0)).get(c.getString(1)).getJSONArray("books").put(c.getString(2));
            }
            try(Cursor c=db.rawQuery("SELECT map_id,from_node,to_node,kind FROM reading_map_edges ORDER BY map_id,sort_order",null)){
                while(c.moveToNext())maps.get(c.getString(0)).getJSONArray("edges").put(new JSONObject().put("from",c.getString(1)).put("to",c.getString(2)).put("kind",c.getString(3)));
            }
            return new ReadingMapCatalog(new JSONObject().put("version",1).put("books",books).put("maps",new JSONArray(maps.values())));
        }catch(JSONException error){throw new SQLiteException("Invalid stored reading maps",error);}
    }

    static void replace(SQLiteDatabase db,ReadingMapCatalog catalog){
        Objects.requireNonNull(catalog);
        db.delete("reading_maps",null,null);db.delete("reading_map_books",null,null);
        for(Map.Entry<String,ReadingMapCatalog.BookInfo> entry:catalog.books.entrySet())insertBook(db,entry.getKey(),entry.getValue());
        merge(db,catalog);
    }

    private static void insertBook(SQLiteDatabase db,String id,ReadingMapCatalog.BookInfo info){
        ContentValues book=new ContentValues();book.put("book_id",id);book.put("title",info.title);book.put("author",info.author);
        db.insertWithOnConflict("reading_map_books",null,book,SQLiteDatabase.CONFLICT_IGNORE);
    }

    /** Restore missing routes, keeping the installed versions of existing routes. */
    static void merge(SQLiteDatabase db,ReadingMapCatalog catalog){
        Set<String> existing=new HashSet<>();long position=0;
        try(Cursor c=db.rawQuery("SELECT id,sort_order FROM reading_maps",null)){
            while(c.moveToNext()){existing.add(c.getString(0));position=Math.max(position,c.getLong(1)+1);}
        }
        for(ReadingMapCatalog.Route route:catalog.routes){
            if(existing.contains(route.id))continue;
            for(String id:route.bookIds())insertBook(db,id,catalog.books.get(id));
            ContentValues map=new ContentValues();map.put("id",route.id);map.put("title",route.title);map.put("family",route.family);map.put("sort_order",position++);
            db.insertOrThrow("reading_maps",null,map);
            for(int i=0;i<route.nodes.size();i++){
                ReadingMapCatalog.Node node=route.nodes.get(i);ContentValues values=new ContentValues();
                values.put("map_id",route.id);values.put("id",node.id);values.put("selection",node.selection);values.put("sort_order",i);
                db.insertOrThrow("reading_map_nodes",null,values);
                for(int j=0;j<node.books.size();j++){
                    ContentValues book=new ContentValues();book.put("map_id",route.id);book.put("node_id",node.id);book.put("book_id",node.books.get(j));book.put("sort_order",j);
                    db.insertOrThrow("reading_map_node_books",null,book);
                }
            }
            for(int i=0;i<route.edges.size();i++){
                ReadingMapCatalog.Edge edge=route.edges.get(i);ContentValues values=new ContentValues();
                values.put("map_id",route.id);values.put("from_node",edge.from);values.put("to_node",edge.to);values.put("kind",edge.kind);values.put("sort_order",i);
                db.insertOrThrow("reading_map_edges",null,values);
            }
        }
    }
}
