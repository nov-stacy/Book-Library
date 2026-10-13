package ru.homebooks.library;

import android.content.Intent;
import android.graphics.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import java.util.*;

public final class ReadActivity extends ComponentActivity {
    static final String EXTRA_YEAR="year";
    private LibraryApp app;
    private EditText search;
    private TextView count,empty;
    private Button yearButton;
    private final List<Book> books=new ArrayList<>();
    private List<ReadingHistory.Row> rows=new ArrayList<>();
    private HistoryAdapter adapter;
    private int request,currentYear;
    private long dataVersion=Long.MIN_VALUE;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LibraryApp)getApplication();currentYear=state==null?getIntent().getIntExtra(EXTRA_YEAR,Calendar.getInstance().get(Calendar.YEAR)):state.getInt(EXTRA_YEAR,Calendar.getInstance().get(Calendar.YEAR));
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        root.addView(Ui.toolbar(this,"Прочитанное","menu",()->Navigation.show(this,false)));
        LinearLayout body=Ui.column(this);body.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),0);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        search=Ui.search(this,"Поиск книг");search.setContentDescription("Поиск прочитанных книг по названию, автору или ISBN");body.addView(search);
        LinearLayout caption=new LinearLayout(this);caption.setGravity(Gravity.CENTER_VERTICAL);caption.setPadding(0,Ui.dp(this,12),0,Ui.dp(this,4));yearButton=Ui.quietAction(this,Integer.toString(currentYear),this::chooseYear);yearButton.setGravity(Gravity.CENTER);Ui.Symbol down=new Ui.Symbol("down",Ui.GREEN);down.setBounds(0,0,Ui.dp(this,18),Ui.dp(this,18));yearButton.setCompoundDrawablesRelative(null,null,down,null);yearButton.setCompoundDrawablePadding(Ui.dp(this,8));caption.addView(yearButton);count=Ui.muted(this,"",13);count.setGravity(Gravity.END);caption.addView(count,new LinearLayout.LayoutParams(0,-2,1));body.addView(caption);
        FrameLayout area=new FrameLayout(this);body.addView(area,new LinearLayout.LayoutParams(-1,0,1));
        ListView list=new ListView(this);list.setDivider(null);list.setVerticalScrollBarEnabled(false);area.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=Ui.muted(this,"",15);empty.setGravity(Gravity.CENTER);Ui.pad(empty,24);area.addView(empty,new FrameLayout.LayoutParams(-1,-1));list.setEmptyView(empty);
        adapter=new HistoryAdapter();list.setAdapter(adapter);
        list.setOnItemClickListener((parent,view,position,id)->{Book book=rows.get(position).book;if(book!=null)startActivity(new Intent(this,AddBookActivity.class).putExtra("isbn",book.id));});
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void afterTextChanged(Editable s){}public void onTextChanged(CharSequence s,int a,int b,int c){render();}});
        if(state!=null)search.setText(state.getString("query",""));
        app.covers.changedCover.observe(this,value->adapter.notifyDataSetChanged());
        List<Book> cached=app.uiCache.books();if(!cached.isEmpty()){books.addAll(cached);dataVersion=LibraryUiCache.booksVersion(cached);render();}
    }
    @Override protected void onResume(){super.onResume();int token=++request;app.io.execute(()->{try{List<Book> loaded=app.store.all();long version=LibraryUiCache.booksVersion(loaded);app.uiCache.books(loaded);runOnUiThread(()->{if(isDestroyed()||token!=request||version==dataVersion)return;dataVersion=version;books.clear();books.addAll(loaded);render();});}catch(Exception e){runOnUiThread(()->{if(!isDestroyed())Toast.makeText(this,"Не удалось загрузить прочитанные книги",Toast.LENGTH_LONG).show();});}});}
    @Override protected void onSaveInstanceState(Bundle state){state.putString("query",search.getText().toString());state.putInt(EXTRA_YEAR,currentYear);super.onSaveInstanceState(state);}
    private void render(){rows=new ArrayList<>();int total=0;for(ReadingHistory.Row row:ReadingHistory.rows(books,search.getText().toString(),currentYear)){if(row.book==null&&row.heading.endsWith(" год"))continue;rows.add(row);if(row.book!=null)total++;}count.setText(Ui.booksLabel(total));yearButton.setText(Integer.toString(currentYear));empty.setText(search.length()==0?"В "+currentYear+" году пока нет прочитанных книг":"Ничего не найдено");adapter.notifyDataSetChanged();}
    private void chooseYear(){Set<Integer> years=new TreeSet<>(Collections.reverseOrder());years.add(currentYear);years.add(Calendar.getInstance().get(Calendar.YEAR));for(Book book:books)if(book.status==ReadingStatus.READ&&book.readOn.length()>=4)try{years.add(Integer.parseInt(book.readOn.substring(0,4)));}catch(NumberFormatException ignored){}List<Integer> values=new ArrayList<>(years);String[] labels=new String[values.size()];for(int i=0;i<labels.length;i++)labels[i]=values.get(i).toString();new android.app.AlertDialog.Builder(this).setTitle("Выберите год").setSingleChoiceItems(Ui.choices(this,labels,values.indexOf(currentYear)),values.indexOf(currentYear),(dialog,index)->{currentYear=values.get(index);render();dialog.dismiss();}).setNegativeButton("Отмена",null).show();}
    private final class HistoryAdapter extends BaseAdapter {
        public int getCount(){return rows.size();}public Object getItem(int p){return rows.get(p);}public long getItemId(int p){return p;}
        public int getViewTypeCount(){return 2;}public int getItemViewType(int p){return rows.get(p).book==null?0:1;}
        public boolean areAllItemsEnabled(){return false;}public boolean isEnabled(int p){return rows.get(p).book!=null;}
        public View getView(int position,View reuse,ViewGroup parent){
            ReadingHistory.Row item=rows.get(position);
            if(item.book==null){String heading=item.heading.endsWith(" "+currentYear)?item.heading.substring(0,item.heading.length()-5):item.heading;TextView label=Ui.text(ReadActivity.this,heading,16);label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));label.setTextColor(Ui.GREEN);label.setPadding(0,Ui.dp(ReadActivity.this,20),0,0);androidx.core.view.ViewCompat.setAccessibilityHeading(label,true);return label;}
            Book book=item.book;
            LinearLayout row;
            if(reuse instanceof LinearLayout)row=(LinearLayout)reuse;
            else{
                row=new LinearLayout(ReadActivity.this);row.setGravity(Gravity.TOP);row.setPadding(0,Ui.dp(ReadActivity.this,15),0,Ui.dp(ReadActivity.this,15));
                ImageView image=new ImageView(ReadActivity.this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackground(Ui.surface(ReadActivity.this,Ui.TINT,Ui.LINE,4));image.setClipToOutline(true);image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(image,new LinearLayout.LayoutParams(Ui.dp(ReadActivity.this,48),Ui.dp(ReadActivity.this,70)));
                LinearLayout words=Ui.column(ReadActivity.this);words.setPadding(Ui.dp(ReadActivity.this,12),0,0,0);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                TextView title=Ui.text(ReadActivity.this,"",15);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));words.addView(title);
                TextView author=Ui.muted(ReadActivity.this,"",13);LinearLayout.LayoutParams authorLayout=new LinearLayout.LayoutParams(-1,-2);authorLayout.topMargin=Ui.dp(ReadActivity.this,5);words.addView(author,authorLayout);
                TextView date=Ui.muted(ReadActivity.this,"",12);LinearLayout.LayoutParams dateLayout=new LinearLayout.LayoutParams(-1,-2);dateLayout.topMargin=Ui.dp(ReadActivity.this,5);words.addView(date,dateLayout);
            }
            LinearLayout words=(LinearLayout)row.getChildAt(1);
            ((TextView)words.getChildAt(0)).setText(book.title);
            TextView author=(TextView)words.getChildAt(1);author.setText(book.author);author.setVisibility(book.author.isEmpty()?View.GONE:View.VISIBLE);
            TextView date=(TextView)words.getChildAt(2);date.setVisibility(book.readOn.length()==10?View.VISIBLE:View.GONE);date.setText(book.readOn.length()==10?ReadingDate.label(book.readOn):"");
            app.uiCache.bindCover((ImageView)row.getChildAt(0),book.id,app.store.cover(book.id),Ui.dp(ReadActivity.this,120));
            return row;
        }
    }
}
