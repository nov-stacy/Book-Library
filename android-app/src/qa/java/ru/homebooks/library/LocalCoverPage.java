package ru.homebooks.library;

import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import java.net.URI;
import java.util.*;
import java.io.IOException;

/** Evidence and real image choices for a local model; generated URLs are never accepted. */
final class LocalCoverPage {
    final String address,evidence;
    final List<String> images;
    private LocalCoverPage(String address,String evidence,List<String> images){this.address=address;this.evidence=evidence;this.images=images;}

    static LocalCoverPage read(String html,String address,String title)throws JSONException{
        Document doc=Jsoup.parse(html,address);LinkedHashSet<String> images=new LinkedHashSet<>();List<String> facts=new ArrayList<>();
        String mainTitle=title.split("[.:]",2)[0].trim();int[] remaining={5000};
        for(Element script:doc.select("script[type=application/ld+json], script#__NEXT_DATA__")){
            try{Object data=new JSONTokener(script.data()).nextValue();collect(data,null,mainTitle,address,facts,images,remaining);}catch(JSONException ignored){}
        }
        for(Element meta:doc.select("meta[property=og:image], meta[name=twitter:image]"))addImage(images,address,meta.attr("content"));
        for(Element image:doc.select("main img[src], article img[src]")){if(images.size()>=12)break;addImage(images,address,image.attr("src"));}
        String pageTitle=doc.selectFirst("h1")==null?doc.title():doc.selectFirst("h1").text();
        facts.add("Heading: "+pageTitle);
        Element main=doc.selectFirst("main, article");if(main!=null){Document visible=Jsoup.parse(main.outerHtml());visible.select("script, style, nav, aside, footer").remove();facts.add("Visible text: "+shorten(visible.text(),1800));}
        return new LocalCoverPage(address,shorten(String.join("\n",facts),5200),new ArrayList<>(images));
    }

    private static void collect(Object node,JSONObject parent,String title,String address,List<String> facts,Set<String> images,int[] remaining)throws JSONException{
        if(--remaining[0]<0||facts.size()>=3)return;
        if(node instanceof JSONObject){
            JSONObject object=(JSONObject)node;String name=object.optString("title",object.optString("name",""));
            if(!name.isEmpty()&&related(name,title)&&(object.has("cover")||object.has("image")||object.has("author")||object.has("authors"))){
                JSONObject details=new JSONObject();
                for(String key:new String[]{"title","name","subtitle","titleInList","isbn","ISBN"})if(object.has(key))details.put(key,object.get(key));
                for(String key:new String[]{"author","authors"})if(object.has(key))details.put(key,AuthorNames.json(object.get(key)));
                facts.add(shorten(details.toString(),2400));
                if(parent!=null)for(Iterator<String> keys=parent.keys();keys.hasNext();){String key=keys.next();Object value=parent.opt(key);if(value instanceof String&&((String)value).matches("(?is).*\\bISBN\\b.*"))for(Element line:Jsoup.parse((String)value).select("p"))if(line.text().matches("(?is).*\\bISBN\\b.*"))facts.add("Book details: "+shorten(line.text(),200));}
                for(String key:new String[]{"cover","image"})collectImages(object.opt(key),images,address);
                return;
            }
            for(Iterator<String> keys=object.keys();keys.hasNext();)collect(object.opt(keys.next()),object,title,address,facts,images,remaining);
        }else if(node instanceof JSONArray){JSONArray values=(JSONArray)node;for(int i=0;i<values.length();i++)collect(values.opt(i),parent,title,address,facts,images,remaining);}
    }
    private static boolean related(String actual,String wanted){return TitleBookSearch.relevant(new TitleBookSearch.Candidate(actual,"","","",""),wanted,"");}
    private static void collectImages(Object node,Set<String> images,String address){
        if(images.size()>=12)return;
        if(node instanceof String)addImage(images,address,(String)node);
        else if(node instanceof JSONObject){JSONObject object=(JSONObject)node;for(String key:new String[]{"large","url","src","contentUrl","small"})collectImages(object.opt(key),images,address);}
        else if(node instanceof JSONArray){JSONArray list=(JSONArray)node;for(int i=0;i<list.length();i++)collectImages(list.opt(i),images,address);}
    }
    private static void addImage(Set<String> images,String address,String value){
        if(value.isEmpty()||value.contains("%SIZE%")||images.size()>=12)return;
        try{URI uri=URI.create(address).resolve(value);if("https".equals(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null)images.add(uri.toString());}catch(IllegalArgumentException ignored){}
    }
    String prompt(String title,String author,String isbn)throws JSONException{
        JSONArray choices=new JSONArray(),indices=new JSONArray();for(int i=0;i<images.size();i++){choices.put(new JSONObject().put("index",i).put("filename",URI.create(images.get(i)).getPath()));indices.put(i);}
        return "Find the cover of this book: "+new JSONObject().put("title",title).put("author",author).put("isbn",isbn)+
            "\nReturn one JSON object with four keys: title, author, isbn, cover_index. Fill strings with ACTUAL SOURCE VALUES below, not placeholders. Combine title and titleInList (subtitle) into the full title. Choose the largest cover. cover_index MUST be one of "+indices+" (an option index, never an image size or a book ID). Ignore recommended books. If this is another book use cover_index -1.\nSOURCE:\n"+evidence+"\nIMAGE OPTIONS:\n"+choices+"\n/no_think";
    }
    TitleBookSearch.Candidate accept(String answer,String title,String author,String isbn)throws IOException{
        try{
            int start=answer.indexOf('{'),end=answer.lastIndexOf('}');if(start<0||end<start)return null;
            JSONObject result=new JSONObject(answer.substring(start,end+1));int index=result.optInt("cover_index",result.optInt("cover",-1));if(index<0||index>=images.size())return null;
            String name=result.optString("title"),writer=result.optString("author"),code=Isbn.normalize(result.optString("isbn"));if(code==null)code="";
            TitleBookSearch.Candidate candidate=new TitleBookSearch.Candidate(name,writer,images.get(index),URI.create(address).getHost(),code);
            if(!TitleBookSearch.relevant(candidate,title,author))return null;
            if(!code.isEmpty()&&!evidence.replaceAll("[^0-9]","").contains(code))return null;
            String wanted=Isbn.normalize(isbn);if(wanted!=null&&!code.isEmpty()&&!wanted.equals(code))return null;
            if(!writer.isEmpty()&&!evidence.contains(writer))return null;
            return candidate;
        }catch(JSONException|IllegalArgumentException e){throw new IOException("Локальная модель вернула неполный результат.",e);}
    }
    private static String shorten(String value,int limit){return value.length()>limit?value.substring(0,limit):value;}
}
