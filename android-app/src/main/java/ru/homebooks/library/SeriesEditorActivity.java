package ru.homebooks.library;

import android.app.*;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import java.util.*;

public final class SeriesEditorActivity extends ComponentActivity {
    private LibraryApp app;
    private long id=-1;
    private int kind;
    private boolean draftReady;
    private Bundle restoredDraft;
    private EditorOperation operation;
    private EditText name,total;
    private Button books,periodical,save;
    private ScrollView contentScroll;
    private BookSeries editing;
    private String draftName="",draftTotal="";
    private final List<Book> library=new ArrayList<>();
    private final Set<String> selectedBooks=new LinkedHashSet<>();
    private final Map<String,BookSeries.Member> originalMembers=new HashMap<>();

    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LibraryApp)getApplication();id=getIntent().getLongExtra("seriesId",-1);kind=getIntent().getIntExtra("kind",BookSeries.BOOKS);
        restoredDraft=state;
        if(state!=null&&state.getBoolean("seriesDraft"))kind=state.getInt("kind",kind);
        operation=new androidx.lifecycle.ViewModelProvider(this).get(EditorOperation.class);
        operation.state.observe(this,this::renderOperation);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){public void handleOnBackPressed(){leave();}});
        app.io.execute(()->{try{
            BookSeries item=id<0?null:app.store.bookSeries(id);List<Book> loaded=app.store.all();Collections.sort(loaded,BookSort.TITLE_ASC.comparator());
            runOnUiThread(()->{if(isDestroyed()||isFinishing())return;if(id>=0&&item==null){Toast.makeText(this,"Серия уже удалена",Toast.LENGTH_LONG).show();finish();return;}
                editing=item;library.clear();library.addAll(loaded);if(item!=null){kind=item.kind;draftName=item.name;draftTotal=item.totalParts==null?"":Integer.toString(item.totalParts);for(BookSeries.Member member:item.members){selectedBooks.add(member.bookId);originalMembers.put(member.bookId,member);}}
                if(restoredDraft!=null&&restoredDraft.getBoolean("seriesDraft")){
                    kind=restoredDraft.getInt("kind",kind);draftName=restoredDraft.getString("name","");draftTotal=restoredDraft.getString("total","");
                    selectedBooks.clear();ArrayList<String> selected=restoredDraft.getStringArrayList("members");if(selected!=null)selectedBooks.addAll(selected);
                }
                draftReady=true;render();});
        }catch(Exception e){runOnUiThread(()->{Toast.makeText(this,"Не удалось открыть редактор",Toast.LENGTH_LONG).show();finish();});}});
    }

    private void render(){
        int scrollY=contentScroll==null?(restoredDraft==null?0:restoredDraft.getInt("scrollY",0)):contentScroll.getScrollY();
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        LinearLayout toolbar=Ui.toolbar(this,editing==null?(kind==BookSeries.BOOKS?"Новая серия":"Новый журнал"):kind==BookSeries.BOOKS?"Редактировать серию":"Редактировать журнал",this::leave);
        root.addView(toolbar);
        contentScroll=new ScrollView(this);contentScroll.setFillViewport(true);root.addView(contentScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout body=Ui.column(this);body.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,24));contentScroll.addView(body);

        body.addView(Ui.eyebrow(this,"ВИД"));Ui.gap(body,8);LinearLayout tabs=new Ui.AdaptiveRow(this,false);books=kindButton("Книжная серия",BookSeries.BOOKS);periodical=kindButton("Журнал",BookSeries.PERIODICAL);tabs.addView(books,new LinearLayout.LayoutParams(0,Ui.dp(this,52),1));LinearLayout.LayoutParams periodicalLayout=new LinearLayout.LayoutParams(0,Ui.dp(this,52),1);periodicalLayout.setMarginStart(Ui.dp(this,8));tabs.addView(periodical,periodicalLayout);body.addView(tabs);if(editing!=null){books.setEnabled(false);periodical.setEnabled(false);}styleKinds();Ui.gap(body,22);
        body.addView(Ui.eyebrow(this,"НАЗВАНИЕ"));Ui.gap(body,8);name=Ui.input(this,"");name.setSingleLine(true);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});name.setText(draftName);body.addView(name);Ui.gap(body,22);
        if(kind==BookSeries.BOOKS){body.addView(Ui.eyebrow(this,"ВСЕГО ЧАСТЕЙ"));Ui.gap(body,8);total=Ui.input(this,"");total.setSingleLine(true);total.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);total.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});total.setText(draftTotal);body.addView(total);}else total=null;
        addMembers(body);

        LinearLayout footer=Ui.column(this);footer.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,8));save=Ui.primary(this,"Сохранить",this::save);save.setGravity(Gravity.CENTER);footer.addView(save,new LinearLayout.LayoutParams(-1,Ui.dp(this,52)));Ui.gap(footer,10);
        Button cancel=Ui.quietAction(this,"Отмена",this::leave);cancel.setGravity(Gravity.CENTER);footer.addView(cancel,new LinearLayout.LayoutParams(-1,Ui.dp(this,52)));
        if(editing!=null){Ui.gap(footer,10);Button delete=Ui.dangerAction(this,kind==BookSeries.BOOKS?"Удалить серию":"Удалить журнал",this::confirmDelete);delete.setGravity(Gravity.CENTER);footer.addView(delete,new LinearLayout.LayoutParams(-1,Ui.dp(this,52)));}root.addView(footer);Ui.comfortableButtons(root);if(scrollY>0)contentScroll.post(()->{if(!isDestroyed())contentScroll.scrollTo(0,scrollY);});renderOperation(operation.state.getValue());
    }

    private void addMembers(LinearLayout body){
        Ui.gap(body,22);LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);heading.addView(Ui.eyebrow(this,kind==BookSeries.BOOKS?"КНИГИ В СЕРИИ":"ВЫПУСКИ ЖУРНАЛА"),new LinearLayout.LayoutParams(0,-2,1));heading.addView(Ui.muted(this,memberCount(),13));body.addView(heading);Ui.gap(body,8);
        LinearLayout card=Ui.column(this);card.setBackground(Ui.surface(this,Color.WHITE,Ui.LINE,16));boolean added=false;
        for(Book book:library){if(!selectedBooks.contains(book.id))continue;if(added)Ui.divider(card);card.addView(memberRow(book));added=true;}
        if(added)Ui.divider(card);Button add=Ui.quietAction(this,kind==BookSeries.BOOKS?"\uff0b  Добавить книги":"\uff0b  Добавить выпуски",this::chooseBooks);add.setGravity(Gravity.CENTER);add.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22735081),Ui.round(Ui.TINT,this),null));card.addView(add,new LinearLayout.LayoutParams(-1,Ui.dp(this,54)));body.addView(card);
    }

    private View memberRow(Book book){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(Ui.dp(this,72));row.setPadding(Ui.dp(this,12),Ui.dp(this,9),Ui.dp(this,10),Ui.dp(this,9));
        ImageView cover=new ImageView(this);cover.setImageDrawable(new Ui.Symbol("book",Ui.GREEN));cover.setBackground(Ui.surface(this,Ui.TINT,Ui.LINE,4));Ui.pad(cover,7);row.addView(cover,new LinearLayout.LayoutParams(Ui.dp(this,38),Ui.dp(this,52)));
        LinearLayout words=Ui.column(this);words.setPadding(Ui.dp(this,12),0,0,0);TextView title=Ui.text(this,book.title,15);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);words.addView(title);Ui.gap(words,4);TextView detail=Ui.muted(this,memberDetail(book),13);detail.setMaxLines(1);detail.setEllipsize(TextUtils.TruncateAt.END);words.addView(detail);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton remove=Ui.iconButton(this,"close","Убрать «"+book.title+"»",()->{capture();selectedBooks.remove(book.id);render();});remove.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22735081),Ui.surface(this,Ui.TINT,Ui.LINE,12),null));LinearLayout.LayoutParams removeLayout=new LinearLayout.LayoutParams(Ui.dp(this,48),Ui.dp(this,48));removeLayout.setMarginStart(Ui.dp(this,8));row.addView(remove,removeLayout);return row;
    }

    private String memberDetail(Book book){
        BookSeries.Member member=originalMembers.get(book.id);String metadata="";
        if(member!=null){if(kind==BookSeries.BOOKS&&!member.position.isEmpty())metadata="Книга "+member.position;else if(kind==BookSeries.PERIODICAL&&editing!=null)metadata=BookSeries.memberLabel(editing,member);}
        String author=book.author;return metadata.isEmpty()?author:metadata+" · "+author;
    }

    private String memberCount(){int count=selectedBooks.size();String word;if(kind==BookSeries.PERIODICAL)word=count%10==1&&count%100!=11?"выпуск":count%10>=2&&count%10<=4&&(count%100<10||count%100>=20)?"выпуска":"выпусков";else word=count%10==1&&count%100!=11?"книга":count%10>=2&&count%10<=4&&(count%100<10||count%100>=20)?"книги":"книг";return count+" "+word;}

    private void chooseBooks(){
        if(library.isEmpty()){Toast.makeText(this,"Библиотека пока пуста",Toast.LENGTH_LONG).show();return;}
        List<SelectionList.Item> items=new ArrayList<>();for(Book book:library)items.add(new SelectionList.Item(book.id,book.title,book.author,book.isbn));SelectionList model=new SelectionList(items,selectedBooks);
        Dialog dialog=new Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);LinearLayout panel=Ui.column(this);panel.setPadding(Ui.dp(this,20),Ui.dp(this,16),Ui.dp(this,20),Ui.dp(this,20));panel.setBackground(Ui.surface(this,Color.WHITE,Color.WHITE,22));panel.addView(Ui.heading(this,kind==BookSeries.BOOKS?"Добавить книги":"Добавить выпуски"));Ui.gap(panel,12);
        EditText search=Ui.search(this,"Название, автор или ISBN");panel.addView(search);Ui.gap(panel,8);TextView count=Ui.muted(this,"",13);panel.addView(count);Ui.gap(panel,6);
        FrameLayout area=new FrameLayout(this);ListView list=new ListView(this);list.setDivider(new ColorDrawable(Ui.LINE));list.setDividerHeight(Ui.dp(this,1));list.setVerticalScrollBarEnabled(false);area.addView(list,new FrameLayout.LayoutParams(-1,-1));TextView empty=Ui.muted(this,"Ничего не найдено",14);empty.setGravity(Gravity.CENTER);area.addView(empty,new FrameLayout.LayoutParams(-1,-1));list.setEmptyView(empty);panel.addView(area,new LinearLayout.LayoutParams(-1,Math.min(Ui.dp(this,330),getResources().getDisplayMetrics().heightPixels/3)));
        BaseAdapter adapter=new BaseAdapter(){public int getCount(){return model.visible.size();}public Object getItem(int position){return model.visible.get(position);}public long getItemId(int position){return position;}public View getView(int position,View reuse,ViewGroup parent){SelectionList.Item item=model.visible.get(position);String label=item.title+"\n"+item.subtitle;CheckedTextView row=Ui.choice(SeriesEditorActivity.this,label,model.selected.contains(item.id));row.setTextSize(15);row.setPadding(0,Ui.dp(SeriesEditorActivity.this,11),0,Ui.dp(SeriesEditorActivity.this,11));SpannableString text=new SpannableString(label);int start=item.title.length()+1;text.setSpan(new android.text.style.RelativeSizeSpan(.85f),start,text.length(),0);text.setSpan(new android.text.style.ForegroundColorSpan(Ui.MUTED),start,text.length(),0);row.setText(text);return row;}};
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);Button cancel=Ui.quietAction(this,"Отмена",dialog::dismiss);cancel.setGravity(Gravity.CENTER);Button apply=Ui.primary(this,"Сохранить выбор",()->{selectedBooks.clear();selectedBooks.addAll(model.selected);dialog.dismiss();capture();render();});apply.setGravity(Gravity.CENTER);actions=Ui.actionPair(this,apply,cancel);Ui.gap(panel,12);panel.addView(actions);
        Runnable update=()->{count.setText("Выбрано: "+model.selected.size());apply.setText("Сохранить выбор · "+model.selected.size());adapter.notifyDataSetChanged();};list.setAdapter(adapter);list.setOnItemClickListener((parent,view,index,itemId)->{model.toggle(index);update.run();});search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int before,int count){}public void onTextChanged(CharSequence s,int start,int before,int count){model.filter(s.toString());update.run();}public void afterTextChanged(Editable value){}});update.run();
        Ui.comfortableButtons(panel);dialog.setContentView(panel);dialog.show();Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));WindowManager.LayoutParams params=window.getAttributes();params.gravity=Gravity.BOTTOM;params.width=-1;params.height=-2;params.dimAmount=.32f;window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);window.setAttributes(params);}
    }

    private Button kindButton(String title,int value){Button button=Ui.button(this,title,()->{if(kind==value)return;capture();kind=value;render();});button.setGravity(Gravity.CENTER);return button;}
    private void styleKinds(){styleKind(books,kind==BookSeries.BOOKS);styleKind(periodical,kind==BookSeries.PERIODICAL);}
    private void styleKind(Button button,boolean selected){button.setTextColor(selected?Color.WHITE:Ui.GREEN);button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22735081),Ui.surface(this,selected?Ui.GREEN:Color.WHITE,selected?Ui.GREEN:Ui.LINE,12),null));}
    private void capture(){if(name!=null)draftName=name.getText().toString();if(total!=null)draftTotal=total.getText().toString();}
    private Integer total(){if(kind==BookSeries.PERIODICAL||total==null||total.getText().toString().trim().isEmpty())return null;try{int value=Integer.parseInt(total.getText().toString());if(value<1||value>999)throw new NumberFormatException();return value;}catch(NumberFormatException e){total.setError("Введите число от 1 до 999");return -1;}}
    private void save(){
        if(operation.busy())return;
        String value=name.getText().toString().trim();if(value.isEmpty()){name.setError("Введите название");return;}Integer count=total();if(count!=null&&count<0)return;save.setEnabled(false);Set<String> members=new LinkedHashSet<>(selectedBooks);
        long target=id;int selectedKind=kind;
        operation.start(store->store.saveBookSeriesWithMembers(target,value,selectedKind,count,members));
    }
    @Override protected void onSaveInstanceState(Bundle state){
        if(draftReady){capture();state.putBoolean("seriesDraft",true);state.putString("name",draftName);state.putString("total",draftTotal);state.putInt("kind",kind);state.putStringArrayList("members",new ArrayList<>(selectedBooks));state.putInt("scrollY",contentScroll==null?0:contentScroll.getScrollY());}
        else if(restoredDraft!=null)state.putAll(restoredDraft);
        super.onSaveInstanceState(state);
    }
    private void leave(){if(!operation.busy())finish();}
    private void renderOperation(EditorOperation.State state){
        if(isFinishing()||isDestroyed())return;
        if(state.id!=null){setResult(RESULT_OK,new Intent().putExtra("seriesId",state.id.longValue()).putExtra("seriesKind",kind));finish();return;}
        if(!draftReady||save==null)return;
        EditorOperation.enable(findViewById(android.R.id.content),!state.busy);
        if(editing!=null){books.setEnabled(false);periodical.setEnabled(false);}
        if(state.error!=null)name.setError(state.error instanceof android.database.sqlite.SQLiteConstraintException?"Такое название уже используется":"Не удалось сохранить изменения. Повторите попытку.");
    }
    private void confirmDelete(){
        if(operation.busy())return;
        long target=id;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(kind==BookSeries.BOOKS?"Удалить серию?":"Удалить журнал?").setMessage("Книги останутся в библиотеке без этой связи.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->operation.start(store->{store.deleteBookSeries(target);return target;})).create();
        dialog.setOnShowListener(d->{styleDialogButton(dialog.getButton(AlertDialog.BUTTON_NEGATIVE),false);styleDialogButton(dialog.getButton(AlertDialog.BUTTON_POSITIVE),true);});dialog.show();
    }
    private void styleDialogButton(Button button,boolean danger){button.setAllCaps(false);button.setGravity(Gravity.CENTER);button.setTextColor(danger?0xFF984C52:Ui.GREEN);button.setBackground(new RippleDrawable(ColorStateList.valueOf(danger?0x18984C52:0x22735081),Ui.round(danger?0xFFF6EAEB:Ui.TINT,this),null));LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(0,-2,1);layout.setMargins(Ui.dp(this,6),Ui.dp(this,4),Ui.dp(this,6),Ui.dp(this,8));button.setLayoutParams(layout);Ui.comfortableButtons(button);}
}
