package ru.homebooks.library;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.text.Editable;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import java.util.*;

public final class CollectionEditorActivity extends ComponentActivity {
    private LibraryApp app;
    private long collectionId;
    private final List<String> order=new ArrayList<>(),original=new ArrayList<>();
    private final Map<String,Book> books=new HashMap<>();
    private BaseAdapter adapter;
    private ListView list;
    private Button save,cancel,remove;
    private EditText name;
    private String originalName="";
    private boolean deletingCollection,orderChanged;
    private Exception shownError;
    private View back;
    private boolean ready,saving;
    private EditorOperation operation;
    private String draggedBook;
    private String selectedBook;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);app=(LibraryApp)getApplication();collectionId=getIntent().getLongExtra("collectionId",-1);
        ArrayList<String> restored=state==null?null:state.getStringArrayList("order");
        String restoredName=state==null?null:state.getString("name");deletingCollection=state!=null&&state.getBoolean("deletingCollection");orderChanged=state!=null&&state.getBoolean("orderChanged");
        selectedBook=state==null?null:state.getString("selectedBook");
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        LinearLayout toolbar=Ui.toolbar(this,"Коллекция",this::leave);back=toolbar.getChildAt(0);root.addView(toolbar);
        LinearLayout body=Ui.column(this);body.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),0);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        body.addView(Ui.text(this,"Название",13));Ui.gap(body,6);name=Ui.input(this,"Название коллекции");name.setSingleLine(false);name.setMinLines(2);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});name.setEnabled(false);body.addView(name,new LinearLayout.LayoutParams(-1,-2));Ui.gap(body,34);body.addView(Ui.text(this,"Порядок книг",19));Ui.gap(body,8);
        list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.LINE));list.setDividerHeight(Ui.dp(this,1));list.setVerticalScrollBarEnabled(false);body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        TextView empty=Ui.muted(this,"В коллекции пока нет книг",15);empty.setGravity(Gravity.CENTER);body.addView(empty,new LinearLayout.LayoutParams(-1,0,1));list.setEmptyView(empty);
        adapter=new BaseAdapter(){public int getCount(){return order.size();}public Object getItem(int index){return order.get(index);}public long getItemId(int index){return index;}public View getView(int index,View reuse,ViewGroup parent){return bookRow(index);}};list.setAdapter(adapter);list.setOnDragListener(this::drag);
        LinearLayout footer=Ui.column(this);footer.setPadding(Ui.dp(this,16),Ui.dp(this,28),Ui.dp(this,16),Ui.dp(this,8));
        save=Ui.primary(this,"Сохранить",this::save);footer.addView(save,new LinearLayout.LayoutParams(-1,-2));Ui.gap(footer,8);cancel=Ui.quietAction(this,"Отмена",this::leave);cancel.setGravity(Gravity.CENTER);footer.addView(cancel,new LinearLayout.LayoutParams(-1,-2));Ui.gap(footer,8);remove=Ui.dangerAction(this,"Удалить коллекцию",this::confirmDelete);footer.addView(remove,new LinearLayout.LayoutParams(-1,-2));root.addView(footer);save.setEnabled(false);remove.setEnabled(false);
        name.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence text,int start,int count,int after){}public void onTextChanged(CharSequence text,int start,int before,int count){if(operation!=null)save.setEnabled(ready&&!saving&&!text.toString().trim().isEmpty());}public void afterTextChanged(Editable text){}});
        operation=new androidx.lifecycle.ViewModelProvider(this).get(EditorOperation.class);operation.state.observe(this,this::renderOperation);
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true){public void handleOnBackPressed(){leave();}});
        app.io.execute(()->{try{
            BookCollection collection=app.store.collection(collectionId);List<String> ids=app.store.orderedCollectionBookIds(collectionId);List<Book> library=app.store.collectionBooks(collectionId);
            runOnUiThread(()->{if(isDestroyed()||isFinishing())return;if(collection==null){finish();return;}for(Book book:library)books.put(book.id,book);for(String id:ids)if(books.containsKey(id))original.add(id);
                originalName=collection.name;name.setText(restoredName==null?originalName:restoredName);name.setSelection(name.length());name.clearFocus();
                order.addAll(original);if(restored!=null){order.clear();for(String id:new LinkedHashSet<>(restored))if(original.contains(id))order.add(id);for(String id:original)if(!order.contains(id))order.add(id);}if(selectedBook==null&&!order.isEmpty())selectedBook=order.get(0);ready=true;adapter.notifyDataSetChanged();renderOperation(operation.state.getValue());
            });
        }catch(Exception e){runOnUiThread(()->{if(!isDestroyed())Toast.makeText(this,"Не удалось загрузить коллекцию",Toast.LENGTH_LONG).show();});}});
    }
    @Override protected void onSaveInstanceState(Bundle state){if(ready){state.putStringArrayList("order",new ArrayList<>(order));state.putString("name",name.getText().toString());}state.putString("selectedBook",selectedBook);state.putBoolean("deletingCollection",deletingCollection);state.putBoolean("orderChanged",orderChanged);super.onSaveInstanceState(state);}
    private View bookRow(int index){
        String id=order.get(index);Book book=books.get(id);boolean selected=id.equals(selectedBook);LinearLayout panel=Ui.column(this);panel.setPadding(selected?Ui.dp(this,12):0,Ui.dp(this,12),selected?Ui.dp(this,12):0,Ui.dp(this,12));if(selected)panel.setBackground(Ui.round(Ui.TINT,this));LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.TOP);panel.addView(row);
        ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setBackground(Ui.surface(this,Ui.TINT,Ui.LINE,4));row.addView(cover,new LinearLayout.LayoutParams(Ui.dp(this,42),Ui.dp(this,60)));app.uiCache.bindCover(cover,id,app.store.cover(id),Ui.dp(this,120));
        TextView title=Ui.text(this,book.title,15);title.setPadding(Ui.dp(this,12),0,Ui.dp(this,8),0);row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button handle=Ui.quietAction(this,"",()->{if(!saving){selectedBook=id.equals(selectedBook)?null:id;adapter.notifyDataSetChanged();}});Ui.Symbol grip=new Ui.Symbol("grip",Ui.GREEN);grip.setBounds(0,0,Ui.dp(this,22),Ui.dp(this,22));handle.setCompoundDrawablesRelative(grip,null,null,null);handle.setContentDescription("Перетащить «"+book.title+"»");handle.setGravity(Gravity.CENTER);handle.setPadding(Ui.dp(this,13),Ui.dp(this,13),Ui.dp(this,13),Ui.dp(this,13));handle.setEnabled(!saving);row.addView(handle,new LinearLayout.LayoutParams(Ui.dp(this,48),Ui.dp(this,48)));
        handle.setOnLongClickListener(v->{if(saving)return false;draggedBook=id;ClipData clip=ClipData.newPlainText("collectionBook",id);boolean started=Build.VERSION.SDK_INT>=24?v.startDragAndDrop(clip,new View.DragShadowBuilder(row),id,0):v.startDrag(clip,new View.DragShadowBuilder(row),id,0);if(!started)draggedBook=null;return started;});
        if(selected){Ui.gap(panel,12);LinearLayout arrows=new Ui.AdaptiveRow(this,false);Button up=Ui.outlinedAction(this,"↑ Выше",()->move(order.indexOf(id),order.indexOf(id)-1));up.setContentDescription("Поднять «"+book.title+"»");up.setEnabled(!saving&&index>0);up.setTextSize(14);arrows.addView(up);
            Button down=Ui.outlinedAction(this,"↓ Ниже",()->move(order.indexOf(id),order.indexOf(id)+1));down.setContentDescription("Опустить «"+book.title+"»");down.setEnabled(!saving&&index<order.size()-1);down.setTextSize(14);arrows.addView(down);panel.addView(arrows);}
        return panel;
    }
    private boolean drag(View view,DragEvent event){
        if(saving)return false;
        switch(event.getAction()){
            case DragEvent.ACTION_DRAG_STARTED:return draggedBook!=null&&Objects.equals(event.getLocalState(),draggedBook);
            case DragEvent.ACTION_DRAG_LOCATION:if(event.getY()<Ui.dp(this,64))list.smoothScrollBy(-Ui.dp(this,48),100);else if(event.getY()>list.getHeight()-Ui.dp(this,64))list.smoothScrollBy(Ui.dp(this,48),100);return true;
            case DragEvent.ACTION_DROP:int target=list.pointToPosition((int)event.getX(),(int)event.getY());if(target==AdapterView.INVALID_POSITION)target=event.getY()<list.getHeight()/2?list.getFirstVisiblePosition():list.getLastVisiblePosition();move(order.indexOf(draggedBook),target);return true;
            case DragEvent.ACTION_DRAG_ENDED:draggedBook=null;return true;
            default:return true;
        }
    }
    private void move(int from,int to){if(saving||from<0||to<0||from>=order.size()||to>=order.size()||from==to)return;int first=list.getFirstVisiblePosition();View top=list.getChildAt(0);int offset=top==null?0:top.getTop();String id=order.remove(from);order.add(to,id);adapter.notifyDataSetChanged();list.setSelectionFromTop(first,offset);}
    private void save(){
        if(!ready||saving)return;String title=name.getText().toString().trim();if(title.isEmpty()){name.setError("Введите название");return;}
        List<String> snapshot=new ArrayList<>(order);long id=collectionId;LibraryApp application=app;deletingCollection=false;orderChanged=!snapshot.equals(original);
        operation.start(store->{store.saveCollection(id,title,snapshot);application.uiCache.collections(store.collections());return id;});
    }
    private void renderOperation(EditorOperation.State state){
        if(state==null)return;saving=state.busy;save.setEnabled(ready&&!saving&&!name.getText().toString().trim().isEmpty());cancel.setEnabled(!saving);remove.setEnabled(ready&&!saving);back.setEnabled(!saving);name.setEnabled(ready&&!saving);list.setEnabled(!saving);adapter.notifyDataSetChanged();
        if(state.id!=null){setResult(RESULT_OK,new Intent().putExtra("deleted",deletingCollection).putExtra("orderChanged",!deletingCollection&&orderChanged));finish();return;}
        if(state.error!=null&&shownError!=state.error){shownError=state.error;
            if(!deletingCollection&&state.error instanceof android.database.sqlite.SQLiteConstraintException)name.setError("Коллекция с таким названием уже есть");
            else Toast.makeText(this,deletingCollection?"Не удалось удалить коллекцию. Попробуйте ещё раз.":"Не удалось сохранить коллекцию. Попробуйте ещё раз.",Toast.LENGTH_LONG).show();
        }
    }
    private void confirmDelete(){
        if(!ready||saving)return;AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Удалить коллекцию?").setMessage("«"+originalName+"» будет удалена. Книги останутся в библиотеке.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{dialog.dismiss();long id=collectionId;LibraryApp application=app;deletingCollection=true;operation.start(store->{store.deleteCollection(id);application.uiCache.collections(store.collections());return id;});}));dialog.show();
    }
    private void leave(){if(saving)return;if(!ready||order.equals(original)&&name.getText().toString().trim().equals(originalName)){finish();return;}
        LinearLayout frame=Ui.column(this);frame.setPadding(Ui.dp(this,24),Ui.dp(this,16),Ui.dp(this,24),Ui.dp(this,16));AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Сохранить изменения коллекции?").setView(frame).create();
        frame.addView(Ui.primary(this,"Сохранить",()->{dialog.dismiss();save();}),new LinearLayout.LayoutParams(-1,-2));Ui.gap(frame,8);
        Button discard=Ui.quietAction(this,"Не сохранять",()->{dialog.dismiss();finish();});discard.setGravity(Gravity.CENTER);frame.addView(discard,new LinearLayout.LayoutParams(-1,-2));Ui.gap(frame,8);
        Button stay=Ui.quietAction(this,"Продолжить редактирование",dialog::dismiss);stay.setGravity(Gravity.CENTER);frame.addView(stay,new LinearLayout.LayoutParams(-1,-2));dialog.show();
    }
}
