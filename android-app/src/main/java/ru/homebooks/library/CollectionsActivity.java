package ru.homebooks.library;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import java.util.*;

public final class CollectionsActivity extends ComponentActivity {
    private LibraryApp app;
    private ListView list;
    private TextView empty;
    private CollectionAdapter adapter;
    private volatile int loadRequest;
    private boolean refreshScheduled;
    private long dataVersion=Long.MIN_VALUE;
    private EditText search;
    private Button sortButton;
    private int sort;
    private List<BookCollection> all=new ArrayList<>();
    private static final String[] SORTS={"По названию А–Я","По названию Я–А","Сначала больше книг","Сначала меньше книг","Сначала новые","Сначала старые"};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LibraryApp)getApplication();
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        root.addView(Ui.toolbar(this,"Коллекции","menu",()->Navigation.show(this,true)));
        sort=getSharedPreferences("library_preferences",MODE_PRIVATE).getInt("collection_sort",0);if(sort<0||sort>=SORTS.length)sort=0;
        LinearLayout controls=Ui.column(this);controls.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),0);root.addView(controls);
        search=Ui.search(this,"Найти коллекцию");controls.addView(search);
        sortButton=Ui.textButton(this,SORTS[sort]+"  ▾",this::chooseSort);sortButton.setTextSize(14);sortButton.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);sortButton.setTextColor(Ui.GREEN);controls.addView(sortButton);
        FrameLayout area=new FrameLayout(this);root.addView(area,new LinearLayout.LayoutParams(-1,0,1));
        list=new ListView(this);list.setDivider(null);list.setVerticalScrollBarEnabled(false);list.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),Ui.dp(this,8));list.setClipToPadding(false);area.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=Ui.muted(this,"Коллекций пока нет",14);empty.setGravity(Gravity.CENTER);area.addView(empty,new FrameLayout.LayoutParams(-1,Ui.dp(this,180)));list.setEmptyView(empty);
        adapter=new CollectionAdapter();list.setAdapter(adapter);list.setOnItemClickListener((parent,view,index,id)->open(adapter.items.get(index)));
        LinearLayout footer=Ui.column(this);footer.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,8));footer.addView(Ui.primary(this,"＋ Новая коллекция",()->CollectionUi.name(this,null,this::refresh)),new LinearLayout.LayoutParams(-1,-2));root.addView(footer);Ui.comfortableButtons(root);
        if(state!=null)search.setText(state.getString("query",""));
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void afterTextChanged(android.text.Editable s){}public void onTextChanged(CharSequence s,int a,int b,int c){render(false);}});
        List<BookCollection> cached=app.uiCache.collections();if(!cached.isEmpty()){all=new ArrayList<>(cached);dataVersion=LibraryUiCache.collectionsVersion(all);render(false);}
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putString("query",search.getText().toString());super.onSaveInstanceState(state);}
    private void chooseSort(){new AlertDialog.Builder(this).setTitle("Сортировка коллекций").setSingleChoiceItems(Ui.choices(this,SORTS,sort),sort,(d,index)->{sort=index;getSharedPreferences("library_preferences",MODE_PRIVATE).edit().putInt("collection_sort",sort).apply();sortButton.setText(SORTS[sort]+"  ▾");d.dismiss();render(false);}).setNegativeButton("Отмена",null).show();}
    @Override protected void onResume(){super.onResume();refresh();}
    private void refresh(){loadRequest++;if(!refreshScheduled)scheduleRefresh();}
    private void scheduleRefresh(){
        refreshScheduled=true;
        app.io.execute(()->{
            int token=loadRequest;
            try{
                if(isDestroyed())return;
                List<BookCollection> groups=app.store.collections();long version=LibraryUiCache.collectionsVersion(groups);
                if(token!=loadRequest||isDestroyed())return;
                app.uiCache.collections(groups);
                runOnUiThread(()->{if(isDestroyed()||token!=loadRequest||version==dataVersion)return;all=new ArrayList<>(groups);dataVersion=version;render(true);});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&token==loadRequest)Toast.makeText(this,"Не удалось загрузить коллекции",Toast.LENGTH_LONG).show();});}
            finally{runOnUiThread(()->{refreshScheduled=false;if(!isDestroyed()&&token!=loadRequest)scheduleRefresh();});}
        });
    }
    private void render(boolean preserveScroll){
        int first=preserveScroll?list.getFirstVisiblePosition():0;View top=list.getChildAt(0);int offset=preserveScroll&&top!=null?top.getTop()-list.getPaddingTop():0;
        List<BookCollection> groups=new ArrayList<>();String query=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        for(BookCollection group:all)if(group.name.toLowerCase(Locale.ROOT).contains(query))groups.add(group);
        java.text.Collator collator=java.text.Collator.getInstance(new Locale("ru"));
        Collections.sort(groups,(a,b)->{
            int comparison;
            if(sort==4)return Long.compare(b.id,a.id);
            if(sort==5)return Long.compare(a.id,b.id);
            if(sort==2||sort==3){comparison=Integer.compare(a.isbns.size(),b.isbns.size());if(comparison!=0)return sort==2?-comparison:comparison;}
            comparison=collator.compare(a.name,b.name);return sort==1?-comparison:comparison;
        });
        empty.setText(query.isEmpty()?"Коллекций пока нет":"Коллекции не найдены");
        adapter.items=groups;adapter.notifyDataSetChanged();list.setSelectionFromTop(first,offset);
    }
    private void open(BookCollection group){startActivity(new Intent(this,MainActivity.class).putExtra("collectionId",group.id));}
    private final class CollectionAdapter extends BaseAdapter {
        private List<BookCollection> items=new ArrayList<>();
        public int getCount(){return items.size();}public Object getItem(int p){return items.get(p);}public long getItemId(int p){return items.get(p).id;}public boolean hasStableIds(){return true;}
        public View getView(int position,View reuse,ViewGroup parent){
            CollectionRow holder;
            if(reuse==null){holder=new CollectionRow();reuse=holder.frame;reuse.setTag(holder);}else holder=(CollectionRow)reuse.getTag();
            BookCollection group=items.get(position);holder.name.setText(group.name);holder.count.setText("Книг: "+group.isbns.size());holder.row.setOnClickListener(v->open(group));holder.previews.setOnClickListener(v->open(group));
            int shown=Math.min(4,group.isbns.size());holder.previews.setVisibility(shown==0?View.GONE:View.VISIBLE);holder.previewGap.setVisibility(shown==0?View.GONE:View.VISIBLE);
            for(int i=0;i<holder.covers.length;i++){
                ImageView cover=holder.covers[i];cover.setVisibility(i<shown?View.VISIBLE:View.GONE);
                if(i<shown){Ui.pad(cover,5);String id=group.isbns.get(i);app.uiCache.bindCover(cover,id,app.store.cover(id),Ui.dp(CollectionsActivity.this,46));}
                else{cover.setTag(null);cover.setImageDrawable(null);}
            }
            holder.extra.setVisibility(group.isbns.size()>shown?View.VISIBLE:View.GONE);holder.extra.setText("+"+(group.isbns.size()-shown));return reuse;
        }
    }
    private final class CollectionRow {
        final LinearLayout frame=Ui.column(CollectionsActivity.this),card=Ui.column(CollectionsActivity.this),row=new LinearLayout(CollectionsActivity.this),previews=new LinearLayout(CollectionsActivity.this);
        final TextView name=Ui.text(CollectionsActivity.this,"",16),count=Ui.muted(CollectionsActivity.this,"",13),extra=Ui.muted(CollectionsActivity.this,"",12);
        final ImageView[] covers=new ImageView[4];final View previewGap;
        CollectionRow(){
            frame.setPadding(0,0,0,Ui.dp(CollectionsActivity.this,12));Ui.pad(card,16);card.setBackground(Ui.surface(CollectionsActivity.this,android.graphics.Color.WHITE,Ui.LINE,16));frame.addView(card,new LinearLayout.LayoutParams(-1,-2));
            row.setGravity(Gravity.CENTER_VERTICAL);row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x14735081),Ui.round(android.graphics.Color.TRANSPARENT,CollectionsActivity.this),null));
            LinearLayout words=Ui.column(CollectionsActivity.this);words.setPadding(0,Ui.dp(CollectionsActivity.this,8),0,Ui.dp(CollectionsActivity.this,8));name.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(name);Ui.gap(words,4);words.addView(count);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));card.addView(row,new LinearLayout.LayoutParams(-1,-2));
            Ui.gap(card,8);previewGap=card.getChildAt(card.getChildCount()-1);previews.setGravity(Gravity.CENTER_VERTICAL);previews.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            for(int i=0;i<covers.length;i++){
                ImageView cover=new ImageView(CollectionsActivity.this);covers[i]=cover;cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setBackground(Ui.surface(CollectionsActivity.this,Ui.TINT,Ui.LINE,4));cover.setClipToOutline(true);Ui.pad(cover,5);
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(Ui.dp(CollectionsActivity.this,32),Ui.dp(CollectionsActivity.this,46));cp.setMarginEnd(Ui.dp(CollectionsActivity.this,6));previews.addView(cover,cp);
            }
            extra.setGravity(Gravity.CENTER);previews.addView(extra,new LinearLayout.LayoutParams(-2,Ui.dp(CollectionsActivity.this,46)));card.addView(previews);
        }
    }
    @Override protected void onDestroy(){loadRequest++;super.onDestroy();}
}
