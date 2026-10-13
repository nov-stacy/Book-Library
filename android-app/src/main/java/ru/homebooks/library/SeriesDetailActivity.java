package ru.homebooks.library;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import java.util.*;

public final class SeriesDetailActivity extends ComponentActivity {
    private LibraryApp app;
    private long id;
    private LinearLayout body;
    private ScrollView scroll;
    private TextView toolbarTitle;
    private int request;
    private long dataVersion=Long.MIN_VALUE;
    private BookSeries current;
    private Map<String,Book> currentBooks=Collections.emptyMap();
    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LibraryApp)getApplication();id=getIntent().getLongExtra("seriesId",-1);
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        LinearLayout toolbar=Ui.toolbar(this,"Книжная серия",this::finish);toolbarTitle=(TextView)toolbar.getChildAt(1);
        toolbar.addView(Ui.editButton(this,"Редактировать серию или журнал",()->startActivity(new Intent(this,SeriesEditorActivity.class).putExtra("seriesId",id))));root.addView(toolbar);
        scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=Ui.column(this);body.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,28));scroll.addView(body);
        for(BookSeries item:app.uiCache.series())if(item.id==id){Map<String,Book> books=new HashMap<>();for(Book book:app.uiCache.books())books.put(book.id,book);dataVersion=version(item,books.values());render(item,books,false);break;}
        app.covers.changedCover.observe(this,bookId->{if(bookId!=null&&current!=null&&currentBooks.containsKey(bookId))render(current,currentBooks,true);});
    }
    @Override protected void onResume(){super.onResume();load();}
    private void load(){int token=++request;app.io.execute(()->{try{
        List<BookSeries> loadedSeries=app.store.bookSeries();BookSeries series=null;for(BookSeries item:loadedSeries)if(item.id==id)series=item;
        List<Book> loadedBooks=app.store.all();Map<String,Book> books=new HashMap<>();for(Book book:loadedBooks)books.put(book.id,book);
        app.uiCache.series(loadedSeries);app.uiCache.books(loadedBooks);long version=series==null?Long.MIN_VALUE:version(series,books.values());BookSeries ready=series;
        runOnUiThread(()->{if(isDestroyed()||token!=request)return;if(ready==null){finish();return;}if(version==dataVersion)return;dataVersion=version;render(ready,books,true);});
    }catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Не удалось открыть серию или журнал",Toast.LENGTH_LONG).show());}});}
    private long version(BookSeries series,Collection<Book> books){return 31*LibraryUiCache.seriesVersion(Collections.singletonList(series))+LibraryUiCache.booksVersion(books);}
    private void render(BookSeries series,Map<String,Book> books,boolean preserveScroll){
        int scrollY=preserveScroll?scroll.getScrollY():0;current=series;currentBooks=books;body.removeAllViews();toolbarTitle.setText(series.kindLabel());
        TextView title=Ui.heading(this,series.name);title.setTextSize(24);body.addView(title);Ui.gap(body,6);body.addView(Ui.muted(this,summary(series),14));
        if(series.kind==BookSeries.BOOKS&&series.totalParts!=null){String missing=missing(series);if(!missing.isEmpty()){Ui.gap(body,14);LinearLayout note=Ui.column(this);note.setPadding(Ui.dp(this,14),Ui.dp(this,12),Ui.dp(this,14),Ui.dp(this,12));note.setBackground(Ui.round(Ui.TINT,this));note.addView(Ui.text(this,"Не хватает: "+missing,14));body.addView(note);}}
        Ui.gap(body,16);
        List<BookSeries.Member> members=new ArrayList<>(series.members);Collections.sort(members,(a,b)->BookSeries.compareMemberNumbers(series,a,b,false));
        int shown=0;for(BookSeries.Member member:members){Book book=books.get(member.bookId);if(book==null)continue;shown++;body.addView(bookRow(series,member,book));Ui.divider(body);}
        if(shown==0){TextView empty=Ui.muted(this,series.members.isEmpty()?(series.kind==BookSeries.BOOKS?"Книг пока нет":"Выпусков пока нет"):"Ничего не найдено",15);empty.setGravity(Gravity.CENTER);body.addView(empty,new LinearLayout.LayoutParams(-1,Ui.dp(this,180)));}
        scroll.post(()->{if(!isDestroyed())scroll.scrollTo(0,scrollY);});
    }
    private View bookRow(BookSeries series,BookSeries.Member member,Book book){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,Ui.dp(this,10),0,Ui.dp(this,10));row.setMinimumHeight(Ui.dp(this,72));
        row.setOnClickListener(v->startActivity(new Intent(this,AddBookActivity.class).putExtra("isbn",book.id)));row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x14735081),Ui.round(Color.TRANSPARENT,this),null));
        ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setImageDrawable(new Ui.Symbol("book",Ui.GREEN));cover.setBackground(Ui.surface(this,Ui.TINT,Ui.LINE,4));cover.setClipToOutline(true);Ui.pad(cover,4);row.addView(cover,new LinearLayout.LayoutParams(Ui.dp(this,44),Ui.dp(this,62)));app.uiCache.bindCover(cover,book.id,app.store.cover(book.id),Ui.dp(this,120));
        LinearLayout words=Ui.column(this);words.setPadding(Ui.dp(this,12),0,Ui.dp(this,8),0);TextView title=Ui.text(this,book.title,15);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);words.addView(title);
        String number=series.kind==BookSeries.PERIODICAL?member.issueNumber:member.position;String detail=number.isEmpty()?(series.kind==BookSeries.PERIODICAL?"Номер выпуска не указан":"Номер книги не указан"):(series.kind==BookSeries.PERIODICAL?"Выпуск "+BookSeries.memberLabel(series,member):"Книга "+number);words.addView(Ui.muted(this,detail,13));row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        Button edit=Ui.editButton(this,"Изменить номер «"+book.title+"»",()->editNumber(series,member));edit.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x14735081),Ui.surface(this,Color.WHITE,Ui.LINE,12),null));row.addView(edit,new LinearLayout.LayoutParams(Ui.dp(this,48),Ui.dp(this,48)));return row;
    }
    private void editNumber(BookSeries series,BookSeries.Member member){
        EditText input=Ui.input(this,series.kind==BookSeries.PERIODICAL?"Номер выпуска":"Номер книги");input.setSingleLine(true);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});input.setText(series.kind==BookSeries.PERIODICAL?member.issueNumber:member.position);input.setSelection(input.length());
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(series.kind==BookSeries.PERIODICAL?"Номер выпуска":"Номер книги").setView(Ui.dialogField(this,input)).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String value=input.getText().toString().trim();input.setEnabled(false);dialog.getButton(-1).setEnabled(false);dialog.getButton(-2).setEnabled(false);dialog.setCancelable(false);
            app.io.execute(()->{try{if(!Objects.equals(app.store.bookSeriesIdForBook(member.bookId),series.id))throw new IllegalStateException("Книга перенесена в другую серию");app.store.setBookSeries(member.bookId,series.id,series.kind==BookSeries.BOOKS?value:member.position,series.kind==BookSeries.PERIODICAL?value:member.issueNumber,member.issueDate);runOnUiThread(()->{if(isDestroyed())return;dialog.dismiss();load();});}
            catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;input.setEnabled(true);dialog.getButton(-1).setEnabled(true);dialog.getButton(-2).setEnabled(true);dialog.setCancelable(true);input.setError("Не удалось сохранить номер");});}});
        }));dialog.show();
    }
    private String summary(BookSeries series){if(series.kind==BookSeries.PERIODICAL)return series.members.size()+" "+word(series.members.size(),"выпуск","выпуска","выпусков");return series.totalParts==null?series.members.size()+" "+word(series.members.size(),"книга","книги","книг"):series.members.size()+" из "+series.totalParts+" книг";}
    private String word(int n,String one,String few,String many){int a=n%100,b=a%10;return a>10&&a<20?many:b==1?one:b>=2&&b<=4?few:many;}
    private String missing(BookSeries series){Set<Integer> have=new HashSet<>();for(BookSeries.Member m:series.members)try{have.add(Integer.parseInt(m.position));}catch(Exception ignored){}List<String> values=new ArrayList<>();int total=0;for(int i=1;i<=series.totalParts;i++)if(!have.contains(i)){total++;if(values.size()<20)values.add(Integer.toString(i));}String result=join(values);return total>values.size()?result+" и ещё "+(total-values.size()):result;}
    private String join(List<String> values){if(values.isEmpty())return "";if(values.size()==1)return values.get(0);String result="";for(int i=0;i<values.size()-1;i++)result+=(i==0?"":", ")+values.get(i);return result+" и "+values.get(values.size()-1);}
}
