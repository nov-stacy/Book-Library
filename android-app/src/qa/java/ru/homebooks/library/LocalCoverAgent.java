package ru.homebooks.library;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** A bounded local model reads publisher or web pages and selects a real cover from their evidence. */
final class LocalCoverAgent {
    private final LibraryApp app;
    private final BookLookup.Transport transport;
    LocalCoverAgent(LibraryApp app,BookLookup.Transport transport){this.app=app;this.transport=transport;}

    TitleBookSearch.Result find(String title,String author,String isbn)throws IOException{
        BookLookup.LookupControl control=new BookLookup.LookupControl();control.deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);BookLookup.ACTIVE.set(control);
        List<TitleBookSearch.Candidate> found=new ArrayList<>();boolean incomplete=false;
        LocalCoverModel model=null;
        try{
            LinkedHashSet<String> links=new LinkedHashSet<>();
            String code=Isbn.normalize(isbn),main=title.split("[.:]",2)[0].trim();
            // The publisher search API is an index tool; the model reads the returned book pages.
            if(title.matches(".*[А-Яа-яЁё].*")||(code!=null&&BookSources.named("МИФ").prefixLength(code)>0)){
                LinkedHashSet<String> queries=new LinkedHashSet<>();if(code!=null)queries.add(code);queries.add(title.trim());if(main.length()>=4)queries.add(main);
                for(String query:queries){
                    try{JSONArray products=new JSONObject(text("https://www.mann-ivanov-ferber.ru/product/search?query="+q(query))).optJSONArray("products");
                        if(products!=null)for(int i=0;i<Math.min(3,products.length());i++){String url=products.getJSONObject(i).optString("url").replaceFirst("^http://","https://");if(url.matches("https://www\\.mann-ivanov-ferber\\.ru/catalog/product/[^/]+/"))links.add(url);}
                    }catch(IOException|JSONException e){incomplete=true;}
                    if(!links.isEmpty())break;
                }
            }
            boolean webTried=false;int visited=0;
            while(visited<3){
                if(links.isEmpty()){
                    if(webTried)break;webTried=true;
                    String query=code==null?"\""+main.replace('"',' ')+"\" "+author+" книга":"\""+code+"\" книга";
                    try{links.addAll(WebDiscovery.bingLinks(text("https://www.bing.com/search?format=rss&q="+q(query)),main,code));}catch(IOException e){incomplete=true;}
                    if(links.isEmpty())try{links.addAll(WebDiscovery.duckLinks(text("https://html.duckduckgo.com/html/?q="+q(query)),main,code));}catch(IOException e){incomplete=true;}
                    if(links.isEmpty())break;
                }
                String address=links.iterator().next();links.remove(address);visited++;control.check();
                try{
                    URL url=BookLookup.publicUrl(address);if(!url.getProtocol().equals("https"))continue;
                    String html=url.getHost().equals("www.mann-ivanov-ferber.ru")?PublisherPages.loadMifPage(address,transport):text(address);
                    LocalCoverPage page=LocalCoverPage.read(html,address,title);if(page.images.isEmpty())continue;
                    if(model==null)model=new LocalCoverModel(new File(app.getFilesDir(),"cover-agent/model.litertlm"),new File(app.getCacheDir(),"cover-agent"));
                    TitleBookSearch.Candidate candidate=page.accept(model.infer(page.prompt(title,author,isbn)),title,author,isbn);
                    if(candidate==null)continue;
                    byte[] image=transport.get(BookLookup.publicUrl(candidate.book.cover).toString(),5_000_000);control.check();
                    android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeByteArray(image,0,image.length);if(bitmap==null)continue;bitmap.recycle();
                    found.add(candidate);return new TitleBookSearch.Result(found,incomplete);
                }catch(JSONException e){incomplete=true;}
                catch(IOException e){control.check();incomplete=true;}
            }
            return new TitleBookSearch.Result(found,incomplete);
        }finally{if(model!=null)model.close();control.cancel();BookLookup.ACTIVE.remove();}
    }
    private String text(String url)throws IOException{BookLookup.ACTIVE.get().check();byte[] data=transport.get(url,3_000_000);BookLookup.ACTIVE.get().check();return new String(data,StandardCharsets.UTF_8);}
    private static String q(String value)throws UnsupportedEncodingException{return URLEncoder.encode(value,"UTF-8");}
}
