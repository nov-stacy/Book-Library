package ru.homebooks.library;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import java.util.*;

/** Directions → cover-only map → the existing book card. No catalogue or status writes. */
public final class ReadingMapsActivity extends ComponentActivity {
    static final String EXTRA_MAP="mapId";
    private LibraryApp app;
    private ReadingMapCatalog catalog;
    private String catalogJson;
    private LinearLayout root;
    private FrameLayout header,body;
    private ScrollView scroll;
    private ReadingMapView map;
    private LinearLayout searchPanel,directions;
    private EditText search;
    private String query="";
    private final Map<String,Integer> readCounts=new HashMap<>();
    private final Map<String,TextView> progressViews=new HashMap<>();
    private String routeId;
    private final Map<String,Integer> positions=new HashMap<>();
    private final Map<String,Book> current=new HashMap<>();
    private int request;
    private OnBackPressedCallback back;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LibraryApp)getApplication();routeId=state==null?getIntent().getStringExtra(EXTRA_MAP):state.getString(EXTRA_MAP);
        if(state!=null){query=state.getString("query","");Bundle saved=state.getBundle("mapPositions");if(saved!=null)for(String key:saved.keySet())positions.put(key,saved.getInt(key));}
        root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        root.setFocusableInTouchMode(true);root.requestFocus();
        header=new FrameLayout(this);root.addView(header,new LinearLayout.LayoutParams(-1,-2));
        searchPanel=Ui.column(this);searchPanel.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),Ui.dp(this,16));root.addView(searchPanel);
        search=Ui.search(this,"Найти карту");search.setContentDescription("Поиск карт");search.setText(query);searchPanel.addView(search);searchPanel.setVisibility(View.GONE);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void afterTextChanged(Editable s){}public void onTextChanged(CharSequence s,int a,int b,int c){query=s.toString();if(routeId==null&&catalog!=null){positions.put("directions",0);renderDirections();scroll.scrollTo(0,0);}}});
        body=new FrameLayout(this);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        back=new OnBackPressedCallback(routeId!=null){@Override public void handleOnBackPressed(){showDirections();}};getOnBackPressedDispatcher().addCallback(this,back);
        header.addView(Ui.toolbar(this,"Карта чтения","menu",()->Navigation.show(this,false)));
        app.covers.changedCover.observe(this,value->{if(map!=null)map.refreshCovers();});
    }
    @Override protected void onResume(){super.onResume();reload();}
    private void reload(){
        int token=++request;String selected=routeId;
        app.io.execute(()->{try{
            ReadingMapCatalog loaded=app.store.readingMaps();ReadingMapCatalog.Route route=loaded.find(selected);
            String json=loaded.toJson().toString();
            Map<String,Integer> counts=app.store.readingMapReadCounts();
            Map<String,Book> books=new HashMap<>();if(route!=null)for(String id:route.bookIds()){Book book=app.store.find(id);if(book!=null)books.put(id,book);}
            runOnUiThread(()->{if(isDestroyed()||token!=request||!Objects.equals(selected,routeId))return;
                boolean changed=!json.equals(catalogJson);remember();catalog=loaded;catalogJson=json;
                current.clear();current.putAll(books);
                readCounts.clear();readCounts.putAll(counts);
                if(changed)showScreen();else if(map!=null)map.updateBooks(current);else updateProgress();
            });
        }catch(Exception error){android.util.Log.e("ReadingMaps","Could not load reading maps",error);runOnUiThread(()->{
            if(isDestroyed()||token!=request)return;
            if(catalog==null){LinearLayout panel=Ui.column(this);Ui.pad(panel,16);panel.addView(Ui.muted(this,"Не удалось загрузить карты",15));Ui.gap(panel,12);panel.addView(Ui.quietAction(this,"Повторить",this::reload));body.removeAllViews();body.addView(panel);}
            else Toast.makeText(this,"Не удалось обновить книги на карте",Toast.LENGTH_LONG).show();
        });}});
    }
    private void remember(){if(scroll!=null)positions.put(routeId==null?"directions":routeId,scroll.getScrollY());}
    private void showDirections(){remember();routeId=null;request++;showScreen();}
    private void select(String id){remember();routeId=id;search.clearFocus();((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);showScreen();reload();}
    private void showScreen(){
        if(catalog==null)return;ReadingMapCatalog.Route route=catalog.find(routeId);if(route==null)routeId=null;
        map=null;directions=null;progressViews.clear();header.removeAllViews();body.removeAllViews();back.setEnabled(route!=null);searchPanel.setVisibility(route==null?View.VISIBLE:View.GONE);
        header.addView(route==null?Ui.toolbar(this,"Карта чтения","menu",()->Navigation.show(this,false)):Ui.toolbar(this,route.title,this::showDirections));
        scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setSaveEnabled(false);body.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        if(route==null){
            directions=Ui.column(this);directions.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),Ui.dp(this,24));scroll.addView(directions);renderDirections();
        }else{
            map=new ReadingMapView(this,app,catalog,route,id->startActivity(new Intent(this,AddBookActivity.class).putExtra("isbn",id)));
            map.updateBooks(current);scroll.setPadding(Ui.dp(this,8),0,Ui.dp(this,8),0);scroll.setClipToPadding(false);scroll.addView(map,new ScrollView.LayoutParams(-1,-2));
        }
        ScrollView target=scroll;String selected=routeId;Integer position=positions.get(routeId==null?"directions":routeId);int y=position==null?0:position;
        scroll.post(()->{if(scroll==target&&Objects.equals(selected,routeId))target.scrollTo(0,y);});
    }
    private static String normalized(String value){return value.toLowerCase(Locale.ROOT).replace('ё','е').trim();}
    private void renderDirections(){
        if(directions==null)return;directions.removeAllViews();progressViews.clear();
        String text=normalized(query);String[] terms=text.isEmpty()?new String[0]:text.split("\\s+");
        int shown=0;
        for(ReadingMapCatalog.Route route:catalog.routes){
            String name=normalized(route.title+" "+route.family);boolean matches=true;for(String term:terms)if(!name.contains(term)){matches=false;break;}
            if(matches){directions.addView(direction(route),new LinearLayout.LayoutParams(-1,-2));Ui.gap(directions,12);shown++;}
        }
        if(shown==0)directions.addView(Ui.muted(this,catalog.routes.isEmpty()?"Карты чтения пока не добавлены":"Карты не найдены",15));
    }
    private void bindProgress(ReadingMapCatalog.Route route,TextView count){
        Integer storedRead=readCounts.get(route.id);
        int read=storedRead==null?0:storedRead,total=route.bookIds().size();count.setText(read+"/"+total);
        ((View)count.getParent()).setContentDescription(route.title+". "+route.family+". Прочитано "+read+" из "+total);
    }
    private void updateProgress(){for(Map.Entry<String,TextView> entry:progressViews.entrySet()){ReadingMapCatalog.Route route=catalog.find(entry.getKey());if(route!=null)bindProgress(route,entry.getValue());}}
    private View direction(ReadingMapCatalog.Route route){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(Ui.dp(this,16),Ui.dp(this,16),Ui.dp(this,16),Ui.dp(this,16));row.setMinimumHeight(Ui.dp(this,72));
        int tint=route.family.equals("IT")?Ui.MAP_IT:route.family.equals("Рисование")?Ui.MAP_DRAWING:Color.WHITE;
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14735081),Ui.surface(this,tint,Ui.LINE,14),null));
        TextView name=Ui.text(this,route.title,16);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        TextView count=Ui.muted(this,"",13);count.setSingleLine(true);LinearLayout.LayoutParams number=new LinearLayout.LayoutParams(-2,-2);number.setMarginStart(Ui.dp(this,12));row.addView(count,number);progressViews.put(route.id,count);bindProgress(route,count);
        ImageView arrow=new ImageView(this);arrow.setImageDrawable(new Ui.Symbol("forward",Ui.MUTED));LinearLayout.LayoutParams icon=new LinearLayout.LayoutParams(Ui.dp(this,16),Ui.dp(this,16));icon.setMarginStart(Ui.dp(this,12));row.addView(arrow,icon);
        for(int i=0;i<row.getChildCount();i++)row.getChildAt(i).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setFocusable(true);row.setOnClickListener(v->select(route.id));return row;
    }
    @Override protected void onSaveInstanceState(Bundle state){remember();state.putString(EXTRA_MAP,routeId);state.putString("query",query);Bundle saved=new Bundle();for(Map.Entry<String,Integer> p:positions.entrySet())saved.putInt(p.getKey(),p.getValue());state.putBundle("mapPositions",saved);super.onSaveInstanceState(state);}
    @Override protected void onDestroy(){request++;super.onDestroy();}
}
