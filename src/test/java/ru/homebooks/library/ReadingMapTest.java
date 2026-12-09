package ru.homebooks.library;

import org.json.*;
import org.junit.Test;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class ReadingMapTest {
    private static String source()throws Exception{return Files.readString(Path.of("src/main/assets/reading-maps.json"));}
    @Test public void suppliedCatalogUsesStableIdsAndIncludesExpandedLearningRoutes()throws Exception{
        ReadingMapCatalog catalog=new ReadingMapCatalog(source());assertEquals(72,catalog.routes.size());
        assertEquals(17,catalog.routes.stream().filter(r->r.family.equals("IT")).count());
        assertEquals(55,catalog.routes.stream().filter(r->r.family.equals("Рисование")).count());
        assertEquals(673,catalog.books.size());assertNotNull(catalog.find("drawing-animation"));assertNotNull(catalog.find("it-narrative"));
        assertNull(catalog.find("tech-games"));assertNotNull(catalog.find("it-10"));
        assertEquals("Java",catalog.books.get("9785699545742").title.contains("Java")?"Java":"");
        for(ReadingMapCatalog.Route route:catalog.routes){
            Map<String,Integer> levels=route.levels();
            for(ReadingMapCatalog.Edge edge:route.edges)assertTrue(route.id,levels.get(edge.from)<levels.get(edge.to));
            for(String id:route.bookIds())assertTrue(id,Book.validId(id));
        }
    }
    @Test public void allMapsFitPhoneWidthsAndConnectionsAvoidCovers()throws Exception{
        ReadingMapCatalog catalog=new ReadingMapCatalog(source());List<String> issues=new ArrayList<>();
        for(float width:new float[]{280,304,344,374,424,600})for(ReadingMapCatalog.Route route:catalog.routes){
            ReadingMapLayout layout=ReadingMapLayout.create(route,width);String label=route.id+" @ "+width;
            int expected=route.nodes.stream().mapToInt(n->n.books.size()).sum();assertEquals(label,expected,layout.books.size());
            for(int i=0;i<layout.books.size();i++){
                ReadingMapLayout.Box a=layout.books.get(i);assertTrue(label,a.x>=0&&a.right()<=width&&a.y>=0&&a.bottom()<=layout.height);
                assertTrue("Small target "+label,a.w>=48&&a.h>=48);
                for(int j=i+1;j<layout.books.size();j++){ReadingMapLayout.Box b=layout.books.get(j);assertFalse("Overlapping covers "+label,a.x<b.right()&&a.right()>b.x&&a.y<b.bottom()&&a.bottom()>b.y);}
            }
            for(ReadingMapLayout.Line line:layout.lines){
                float[] p=line.points;
                for(int i=2;i<p.length;i+=2){
                    float ax=p[i-2],ay=p[i-1],bx=p[i],by=p[i+1];
                    assertTrue(label,Math.abs(ax-bx)<.01||Math.abs(ay-by)<.01);
                    for(ReadingMapLayout.Box book:layout.books){
                        boolean crosses=Math.abs(ax-bx)<.01?ax>book.x-2&&ax<book.right()+2&&Math.max(ay,by)>book.y-2&&Math.min(ay,by)<book.bottom()+2:ay>book.y-2&&ay<book.bottom()+2&&Math.max(ax,bx)>book.x-2&&Math.min(ax,bx)<book.right()+2;
                        if(crosses)issues.add(label+" edge "+Arrays.toString(p)+" crosses "+book.bookId);
                    }
                }
                if(line.arrow){float x=p[p.length-2],y=p[p.length-1];boolean target=false;
                    for(ReadingMapLayout.Box book:layout.books)if(Math.abs(book.cx()-x)<.1&&Math.abs(book.y-y-14)<.1)target=true;
                    assertTrue("Arrow does not point to a cover: "+label,target);
                }
            }
        }
        assertTrue(String.join("\n",issues.subList(0,Math.min(20,issues.size()))),issues.isEmpty());
    }
    @Test public void invalidGraphsFailBeforeLayout()throws Exception{
        JSONObject source=new JSONObject(source());JSONObject route=source.getJSONArray("maps").getJSONObject(0);
        JSONArray edges=route.getJSONArray("edges");String start=route.getJSONArray("nodes").getJSONObject(0).getString("id");
        edges.put(new JSONObject().put("from",start).put("to",start).put("kind","next"));
        try{new ReadingMapCatalog(source.toString());fail("Cycle accepted");}catch(JSONException expected){assertTrue(expected.getMessage().contains("Cyclic"));}
        source=new JSONObject(source());source.getJSONArray("maps").getJSONObject(0).getJSONArray("edges").getJSONObject(0).put("to","missing");
        try{new ReadingMapCatalog(source.toString());fail("Dangling edge accepted");}catch(JSONException expected){assertTrue(expected.getMessage().contains("Invalid edge"));}
    }
}
