package ru.homebooks.library;

import org.json.*;
import java.util.*;

/** Offline route definitions. Book identities are stable LibraryStore keys, never editable ISBNs. */
final class ReadingMapCatalog {
    // Bootstrap data only; the installed application's catalogue lives in SQLite.
    static final String SEED_ASSET="reading-maps.json";
    static final class BookInfo {
        final String title,author;
        BookInfo(JSONObject value)throws JSONException{title=value.getString("title");author=value.optString("author","");}
    }
    static final class Node {
        final String id,selection;
        final List<String> books;
        Node(JSONObject value)throws JSONException{
            id=value.getString("id");selection=value.optString("selection","single");books=strings(value.getJSONArray("books"));
            if(books.isEmpty()||new HashSet<>(books).size()!=books.size())throw new JSONException("Invalid choice group: "+id);
        }
    }
    static final class Edge {
        final String from,to,kind;
        Edge(JSONObject value)throws JSONException{
            from=value.getString("from");to=value.getString("to");kind=value.getString("kind");
            if(!Arrays.asList("next","branch","support").contains(kind))throw new JSONException("Unknown relation: "+kind);
        }
        boolean support(){return kind.equals("support");}
    }
    static final class Route {
        final String id,title,family;
        final List<Node> nodes;
        final List<Edge> edges;
        final Map<String,Node> byId;
        Route(JSONObject value)throws JSONException{
            id=value.getString("id");title=value.getString("title");family=value.getString("family");
            LinkedHashMap<String,Node> index=new LinkedHashMap<>();
            JSONArray raw=value.getJSONArray("nodes");
            for(int i=0;i<raw.length();i++){Node n=new Node(raw.getJSONObject(i));if(index.put(n.id,n)!=null)throw new JSONException("Duplicate node: "+n.id);}
            if(index.isEmpty())throw new JSONException("Empty map: "+id);
            byId=Collections.unmodifiableMap(index);nodes=Collections.unmodifiableList(new ArrayList<>(index.values()));
            List<Edge> links=new ArrayList<>();Set<String> seen=new HashSet<>();raw=value.getJSONArray("edges");
            for(int i=0;i<raw.length();i++){
                Edge e=new Edge(raw.getJSONObject(i));
                if(!index.containsKey(e.from)||!index.containsKey(e.to)||!seen.add(e.from+"\n"+e.to))throw new JSONException("Invalid edge in "+id);
                links.add(e);
            }
            edges=Collections.unmodifiableList(links);
            // Validate the DAG before any view tries to calculate its levels.
            levels();
        }
        Map<String,Integer> levels()throws JSONException{
            Map<String,Integer> ranks=new LinkedHashMap<>(),incoming=new HashMap<>();
            for(Node node:nodes){ranks.put(node.id,0);incoming.put(node.id,0);}
            for(Edge e:edges)incoming.put(e.to,incoming.get(e.to)+1);
            ArrayDeque<String> ready=new ArrayDeque<>();for(Node n:nodes)if(incoming.get(n.id)==0)ready.add(n.id);
            int visited=0;while(!ready.isEmpty()){
                String id=ready.remove();visited++;
                for(Edge e:edges)if(e.from.equals(id)){ranks.put(e.to,Math.max(ranks.get(e.to),ranks.get(id)+1));int left=incoming.get(e.to)-1;incoming.put(e.to,left);if(left==0)ready.add(e.to);}
            }
            if(visited!=nodes.size())throw new JSONException("Cyclic map: "+id);
            return ranks;
        }
        Set<String> bookIds(){Set<String> ids=new LinkedHashSet<>();for(Node n:nodes)ids.addAll(n.books);return ids;}
    }
    final List<Route> routes;
    final Map<String,BookInfo> books;
    private final Map<String,Route> byId;
    ReadingMapCatalog(String json)throws JSONException{this(new JSONObject(json));}
    ReadingMapCatalog(JSONObject source)throws JSONException{
        if(source.getInt("version")!=1)throw new JSONException("Unsupported map catalogue");
        Map<String,BookInfo> info=new LinkedHashMap<>();JSONObject raw=source.getJSONObject("books");
        for(Iterator<String> it=raw.keys();it.hasNext();){String id=it.next();if(!Book.validId(id))throw new JSONException("Invalid stable book ID: "+id);info.put(id,new BookInfo(raw.getJSONObject(id)));}
        books=Collections.unmodifiableMap(info);
        Map<String,Route> maps=new LinkedHashMap<>();JSONArray list=source.getJSONArray("maps");
        for(int i=0;i<list.length();i++){Route route=new Route(list.getJSONObject(i));if(maps.put(route.id,route)!=null)throw new JSONException("Duplicate map: "+route.id);for(String id:route.bookIds())if(!books.containsKey(id))throw new JSONException("Unknown book: "+id);}
        byId=Collections.unmodifiableMap(maps);routes=Collections.unmodifiableList(new ArrayList<>(maps.values()));
    }
    Route find(String id){return byId.get(id);}
    static ReadingMapCatalog empty(){
        try{return new ReadingMapCatalog(new JSONObject().put("version",1).put("books",new JSONObject()).put("maps",new JSONArray()));}
        catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
    JSONObject toJson()throws JSONException{
        JSONObject metadata=new JSONObject();
        for(Map.Entry<String,BookInfo> entry:books.entrySet())metadata.put(entry.getKey(),new JSONObject().put("title",entry.getValue().title).put("author",entry.getValue().author));
        JSONArray maps=new JSONArray();
        for(Route route:routes){
            JSONArray nodes=new JSONArray(),edges=new JSONArray();
            for(Node node:route.nodes)nodes.put(new JSONObject().put("id",node.id).put("selection",node.selection).put("books",new JSONArray(node.books)));
            for(Edge edge:route.edges)edges.put(new JSONObject().put("from",edge.from).put("to",edge.to).put("kind",edge.kind));
            maps.put(new JSONObject().put("id",route.id).put("title",route.title).put("family",route.family).put("nodes",nodes).put("edges",edges));
        }
        return new JSONObject().put("version",1).put("books",metadata).put("maps",maps);
    }
    private static List<String> strings(JSONArray source)throws JSONException{List<String> out=new ArrayList<>();for(int i=0;i<source.length();i++)out.add(source.getString(i));return Collections.unmodifiableList(out);}
}
