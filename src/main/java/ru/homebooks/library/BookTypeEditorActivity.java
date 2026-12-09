package ru.homebooks.library;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import java.util.*;

public final class BookTypeEditorActivity extends ComponentActivity {
    private LibraryApp app;
    private long typeId=-1;
    private List<BookType> types=new ArrayList<>();
    private EditText name;
    private Button iconButton,save;
    private String selectedIcon="tag";
    private int selectedColor=BookType.PALETTE[0];
    private boolean draftReady;
    private Bundle restoredDraft;
    private EditorOperation operation;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LibraryApp)getApplication();typeId=getIntent().getLongExtra("typeId",-1);
        restoredDraft=state;
        operation=new androidx.lifecycle.ViewModelProvider(this).get(EditorOperation.class);
        operation.state.observe(this,this::renderOperation);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){public void handleOnBackPressed(){leave();}});
        boolean editingRequested=typeId>=0;
        app.io.execute(()->{try{List<BookType> loaded=app.store.bookTypes();BookType editing=null;for(BookType type:loaded)if(type.id==typeId)editing=type;BookType ready=editing;runOnUiThread(()->{if(isDestroyed()||isFinishing())return;if(editingRequested&&ready==null){Toast.makeText(this,"Тематика книги уже удалена",Toast.LENGTH_LONG).show();finish();return;}types=loaded;if(ready!=null){selectedIcon=ready.icon;selectedColor=ready.color;}else{int[] suggestions=BookType.suggestions(types,1);if(suggestions.length>0)selectedColor=suggestions[0];}if(restoredDraft!=null&&restoredDraft.getBoolean("typeDraft")){selectedIcon=restoredDraft.getString("icon","tag");selectedColor=restoredDraft.getInt("color",selectedColor);}render(ready);});}
            catch(Exception e){runOnUiThread(()->{Toast.makeText(this,"Не удалось открыть тематику книги",Toast.LENGTH_LONG).show();finish();});}});
    }

    private void render(BookType editing){
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);root.addView(Ui.toolbar(this,editing==null?"Новая тематика":"Редактировать тематику",this::leave));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));LinearLayout body=Ui.column(this);body.setPadding(Ui.dp(this,16),Ui.dp(this,4),Ui.dp(this,16),Ui.dp(this,24));scroll.addView(body);
        body.addView(Ui.eyebrow(this,"НАЗВАНИЕ"));Ui.gap(body,8);name=Ui.input(this,"");name.setSingleLine(true);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});if(editing!=null)name.setText(editing.name);body.addView(name);Ui.gap(body,22);
        body.addView(Ui.eyebrow(this,"ИКОНКА"));Ui.gap(body,8);iconButton=Ui.collectionButton(this,BookType.iconLabel(selectedIcon),this::chooseIcon);updateIconButton();body.addView(iconButton);Ui.gap(body,22);
        LinearLayout preview=Ui.column(this);Ui.pad(preview,14);preview.setBackground(Ui.surface(this,Color.WHITE,Ui.LINE,12));LinearLayout previewRow=new LinearLayout(this);previewRow.setGravity(Gravity.CENTER_VERTICAL);ImageView previewIcon=new ImageView(this);previewIcon.setTag("preview-icon");previewRow.addView(previewIcon,new LinearLayout.LayoutParams(Ui.dp(this,36),Ui.dp(this,36)));TextView previewName=Ui.text(this,editing==null?"Название тематики":editing.name,16);previewName.setTag("preview-name");previewName.setPadding(Ui.dp(this,12),0,0,0);previewRow.addView(previewName);preview.addView(previewRow);body.addView(preview);
        LinearLayout footer=Ui.column(this);footer.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,8));save=Ui.primary(this,"Сохранить",this::save);footer.addView(save,new LinearLayout.LayoutParams(-1,-2));Ui.gap(footer,10);Button cancel=Ui.quietAction(this,"Отмена",this::leave);cancel.setGravity(Gravity.CENTER);footer.addView(cancel,new LinearLayout.LayoutParams(-1,-2));
        if(editing!=null){Ui.gap(footer,10);footer.addView(Ui.dangerAction(this,"Удалить тематику",this::confirmDelete),new LinearLayout.LayoutParams(-1,-2));}root.addView(footer);Ui.comfortableButtons(root);
        name.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(Editable e){}public void onTextChanged(CharSequence s,int a,int b,int c){updatePreview();}});
        updatePreview();
        if(restoredDraft!=null&&restoredDraft.getBoolean("typeDraft")){
            name.setText(restoredDraft.getString("name",""));
        }
        draftReady=true;renderOperation(operation.state.getValue());
    }

    @Override protected void onSaveInstanceState(Bundle state){
        if(draftReady){state.putBoolean("typeDraft",true);state.putString("name",name.getText().toString());state.putString("icon",selectedIcon);state.putInt("color",selectedColor);}
        else if(restoredDraft!=null)state.putAll(restoredDraft);
        super.onSaveInstanceState(state);
    }
    private void leave(){if(!operation.busy())finish();}
    private void renderOperation(EditorOperation.State state){
        if(isFinishing()||isDestroyed())return;
        if(state.id!=null){setResult(RESULT_OK,new Intent().putExtra("typeId",state.id.longValue()));finish();return;}
        if(!draftReady)return;
        EditorOperation.enable(findViewById(android.R.id.content),!state.busy);
        if(!state.busy){
            save.setEnabled(true);
            if(state.error!=null)name.setError(state.error instanceof android.database.sqlite.SQLiteConstraintException?"Название уже используется":"Не удалось сохранить изменения. Повторите попытку.");
        }
    }

    private void updateIconButton(){if(iconButton==null)return;iconButton.setText(BookType.iconLabel(selectedIcon));Ui.Symbol icon=new Ui.Symbol(selectedIcon,Ui.GREEN);icon.setBounds(0,0,Ui.dp(this,20),Ui.dp(this,20));Ui.Symbol arrow=new Ui.Symbol("forward",Ui.GREEN);arrow.setBounds(0,0,Ui.dp(this,16),Ui.dp(this,16));iconButton.setCompoundDrawablesRelative(icon,null,arrow,null);}
    private void updatePreview(){
        if(name==null)return;View root=name.getRootView();ImageView previewIcon=root.findViewWithTag("preview-icon");TextView previewName=root.findViewWithTag("preview-name");if(previewIcon!=null)previewIcon.setImageDrawable(new Ui.Symbol(selectedIcon,Ui.GREEN));if(previewName!=null)previewName.setText(name.getText().toString().trim().isEmpty()?"Название тематики":name.getText().toString().trim());
    }

    private void chooseIcon(){
        LinearLayout frame=Ui.column(this);frame.setPadding(Ui.dp(this,24),Ui.dp(this,8),Ui.dp(this,24),0);EditText search=Ui.search(this,"Поиск");frame.addView(search);Ui.gap(frame,10);
        GridView grid=new GridView(this);grid.setNumColumns(4);grid.setHorizontalSpacing(Ui.dp(this,8));grid.setVerticalSpacing(Ui.dp(this,8));grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);List<Integer> visible=new ArrayList<>();for(int i=0;i<BookType.ICONS.length;i++)visible.add(i);
        BaseAdapter adapter=new BaseAdapter(){public int getCount(){return visible.size();}public Object getItem(int p){return visible.get(p);}public long getItemId(int p){return visible.get(p);}public View getView(int p,View reuse,ViewGroup parent){int index=visible.get(p);ImageButton button=new ImageButton(BookTypeEditorActivity.this);button.setContentDescription(BookType.ICON_LABELS[index]);button.setImageDrawable(new Ui.Symbol(BookType.ICONS[index],BookType.ICONS[index].equals(selectedIcon)?Ui.GREEN:Ui.INK,Ui.dp(BookTypeEditorActivity.this,32)));button.setScaleType(ImageView.ScaleType.CENTER);button.setBackground(Ui.surface(BookTypeEditorActivity.this,BookType.ICONS[index].equals(selectedIcon)?Ui.TINT:Color.WHITE,BookType.ICONS[index].equals(selectedIcon)?Ui.GREEN:Ui.LINE,12));Ui.pad(button,14);button.setMinimumHeight(Ui.dp(BookTypeEditorActivity.this,64));return button;}};
        grid.setAdapter(adapter);frame.addView(grid,new LinearLayout.LayoutParams(-1,Math.min(Ui.dp(this,320),getResources().getDisplayMetrics().heightPixels/3)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Выберите иконку").setView(frame).setNegativeButton("Закрыть",null).create();grid.setOnItemClickListener((parent,view,position,id)->{selectedIcon=BookType.ICONS[visible.get(position)];dialog.dismiss();updateIconButton();updatePreview();});
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(Editable e){}public void onTextChanged(CharSequence s,int a,int b,int c){String q=s.toString().trim().toLowerCase(Locale.ROOT);visible.clear();for(int i=0;i<BookType.ICONS.length;i++)if((BookType.ICON_LABELS[i]+" "+BookType.ICONS[i]).toLowerCase(Locale.ROOT).contains(q))visible.add(i);adapter.notifyDataSetChanged();}});dialog.show();
    }

    private void save(){
        if(operation.busy())return;
        String value=name.getText().toString().trim();
        if(value.isEmpty()){name.setError("Введите название");return;}
        for(BookType type:types){
            if(type.id!=typeId&&type.name.equalsIgnoreCase(value)){name.setError("Тематика с таким названием уже есть");return;}
        }
        long target=typeId;String icon=selectedIcon;int color=selectedColor;
        operation.start(store->{if(target<0)return store.createBookType(value,icon,BookType.suggestions(store.bookTypes(),1)[0]);store.updateBookType(target,value,icon,color);return target;});
    }
    private void confirmDelete(){
        if(operation.busy())return;
        long target=typeId;
        new AlertDialog.Builder(this).setTitle("Удалить тематику?").setMessage("Книги останутся в библиотеке без тематики.")
            .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->operation.start(store->{store.deleteBookType(target);return target;})).show();
    }
}
