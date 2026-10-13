package ru.homebooks.library;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.*;
import java.text.SimpleDateFormat;
import java.util.*;

public final class SettingsActivity extends ComponentActivity {
    private LibraryOperations operations;
    private TextView notice,autoBackupStatus,autoBackupFolderName;
    private Button autoBackupFolder;
    private Switch autoBackupToggle;
    private boolean renderingAutoBackup;
    private LinearLayout autoBackupFolderRow;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener backupListener=(prefs,key)->runOnUiThread(this::renderAutoBackup);
    private final ActivityResultLauncher<Uri> chooseBackupFolder=registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(),uri->{if(uri!=null)try{DailyBackup.choose((LibraryApp)getApplication(),uri);renderAutoBackup();}catch(Exception e){Toast.makeText(this,"Нет доступа к папке. Выберите другую папку.",Toast.LENGTH_LONG).show();}});
    private LinearLayout progressPanel;
    private ProgressBar progressBar;
    private TextView progressLabel,progressPercent;
    private LinearLayout progressRow;
    private Button backup,restore,csv,importCsv,retryCovers,cancelCovers;
    private AlertDialog confirmation;
    private final ActivityResultLauncher<String> createBackup=registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"),uri->{if(uri!=null)operations.export(uri,true);});
    private final ActivityResultLauncher<String> createCsv=registerForActivityResult(new ActivityResultContracts.CreateDocument("text/csv"),uri->{if(uri!=null)operations.export(uri,false);});
    private final ActivityResultLauncher<String[]> openBackup=registerForActivityResult(new ActivityResultContracts.OpenDocument(),uri->{if(uri!=null)operations.inspect(uri);});
    private final ActivityResultLauncher<String[]> openCsv=registerForActivityResult(new ActivityResultContracts.OpenDocument(),uri->{if(uri!=null)operations.inspectCsv(uri);});
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        operations=new ViewModelProvider(this).get(LibraryOperations.class);operations.app=(LibraryApp)getApplication();
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        root.addView(Ui.toolbar(this,"Настройки",this::leave));
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true){public void handleOnBackPressed(){leave();}});
        progressPanel=Ui.column(this);progressPanel.setPadding(Ui.dp(this,16),Ui.dp(this,12),Ui.dp(this,16),Ui.dp(this,16));
        progressPanel.setBackground(Ui.round(Ui.TINT,this));
        notice=Ui.text(this,"",14);notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);progressPanel.addView(notice);
        progressBar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.GREEN));
        progressBar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.GREEN));
        progressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.LINE));
        progressPercent=percentLabel();progressRow=progressRow(progressBar,progressPercent);
        LinearLayout.LayoutParams barLayout=new LinearLayout.LayoutParams(-1,-2);barLayout.topMargin=Ui.dp(this,12);progressPanel.addView(progressRow,barLayout);
        progressLabel=Ui.muted(this,"",12);progressLabel.setPadding(0,Ui.dp(this,8),0,0);progressPanel.addView(progressLabel);
        root.addView(progressPanel,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout body=Ui.column(this);body.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),Ui.dp(this,16));scroll.addView(body);
        LinearLayout copies=section(body,"Резервная копия");
        backup=Ui.withIcon(this,Ui.settingAction(this,"Создать копию ZIP",true,()->createBackup.launch(filename("zip"))),"archive",android.graphics.Color.WHITE);copies.addView(backup,new LinearLayout.LayoutParams(-1,-2));Ui.gap(copies,8);
        restore=Ui.withIcon(this,Ui.settingAction(this,"Восстановить из ZIP",false,()->openBackup.launch(new String[]{"application/zip","application/x-zip-compressed","application/octet-stream"})),"archive",Ui.GREEN);copies.addView(restore,new LinearLayout.LayoutParams(-1,-2));
        Ui.gap(body,16);
        autoBackupToggle=new Switch(this);autoBackupToggle.setShowText(false);autoBackupToggle.setThumbTextPadding(0);autoBackupToggle.setContentDescription("Ежедневная копия");autoBackupToggle.setMinimumHeight(Ui.dp(this,48));
        android.graphics.drawable.GradientDrawable thumb=Ui.round(android.graphics.Color.WHITE,this);thumb.setSize(Ui.dp(this,18),Ui.dp(this,18));autoBackupToggle.setThumbDrawable(new android.graphics.drawable.InsetDrawable(thumb,Ui.dp(this,3)));android.graphics.drawable.GradientDrawable track=Ui.round(Ui.GREEN,this);track.setSize(Ui.dp(this,40),Ui.dp(this,24));autoBackupToggle.setTrackDrawable(track);autoBackupToggle.setSwitchMinWidth(Ui.dp(this,40));autoBackupToggle.setSplitTrack(false);
        autoBackupToggle.setThumbTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE));autoBackupToggle.setTrackTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{Ui.GREEN,Ui.LINE}));
        LinearLayout automatic=section(body,"Ежедневная копия",autoBackupToggle);
        autoBackupStatus=Ui.muted(this,"",13);autoBackupStatus.setLineSpacing(Ui.dp(this,4),1);
        autoBackupFolder=Ui.settingAction(this,"Выбрать папку",false,()->chooseBackupFolder.launch(null));automatic.addView(autoBackupFolder,new LinearLayout.LayoutParams(-1,-2));
        autoBackupFolderRow=new LinearLayout(this);autoBackupFolderRow.setOrientation(LinearLayout.HORIZONTAL);autoBackupFolderRow.setBaselineAligned(false);autoBackupFolderRow.setGravity(Gravity.CENTER_VERTICAL);
        autoBackupFolderRow.setPadding(Ui.dp(this,14),0,Ui.dp(this,14),0);autoBackupFolderRow.setBackground(Ui.round(Ui.TINT,this));
        ImageView folderIcon=new ImageView(this);folderIcon.setImageDrawable(new Ui.Symbol("folder",Ui.GREEN));autoBackupFolderRow.addView(folderIcon,new LinearLayout.LayoutParams(Ui.dp(this,18),Ui.dp(this,18)));
        autoBackupFolderName=Ui.text(this,"",14);autoBackupFolderName.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);autoBackupFolderName.setMinimumHeight(Ui.dp(this,48));
        LinearLayout.LayoutParams folderNameLayout=new LinearLayout.LayoutParams(0,-2,1);folderNameLayout.setMarginStart(Ui.dp(this,9));folderNameLayout.setMarginEnd(Ui.dp(this,9));autoBackupFolderRow.addView(autoBackupFolderName,folderNameLayout);
        ImageButton editFolder=Ui.iconButton(this,"edit","Изменить папку",()->chooseBackupFolder.launch(null));autoBackupFolderRow.addView(editFolder,new LinearLayout.LayoutParams(Ui.dp(this,48),Ui.dp(this,48)));
        automatic.addView(autoBackupFolderRow,new LinearLayout.LayoutParams(-1,-2));Ui.gap(automatic,8);
        LinearLayout.LayoutParams statusLayout=new LinearLayout.LayoutParams(-1,-2);statusLayout.topMargin=Ui.dp(this,8);automatic.addView(autoBackupStatus,statusLayout);
        autoBackupToggle.setOnCheckedChangeListener((button,checked)->{if(renderingAutoBackup)return;if(checked)chooseBackupFolder.launch(null);else DailyBackup.disable(this);renderAutoBackup();});Ui.gap(body,16);renderAutoBackup();
        LinearLayout tables=section(body,"Перенос через CSV");
        importCsv=Ui.withIcon(this,Ui.settingAction(this,"Загрузить из CSV",false,()->openCsv.launch(new String[]{"text/*","application/csv","application/vnd.ms-excel","application/octet-stream"})),"export",Ui.GREEN);tables.addView(importCsv,new LinearLayout.LayoutParams(-1,-2));Ui.gap(tables,8);
        csv=Ui.withIcon(this,Ui.settingAction(this,"Выгрузить в CSV",false,()->createCsv.launch(filename("csv"))),"upload",Ui.GREEN);tables.addView(csv,new LinearLayout.LayoutParams(-1,-2));
        Ui.gap(body,16);
        LinearLayout covers=section(body,"Обложки");
        retryCovers=Ui.withIcon(this,Ui.settingAction(this,"Найти обложки",false,()->operations.retryCovers()),"images",Ui.GREEN);retryCovers.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x14735081),Ui.round(Ui.TINT,this),null));covers.addView(retryCovers,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout coverStatus=Ui.column(this);covers.addView(coverStatus,new LinearLayout.LayoutParams(-1,-2));Ui.gap(coverStatus,16);
        ProgressBar coverBar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);coverBar.setMax(100);
        coverBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.GREEN));coverBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.LINE));
        TextView coverPercent=percentLabel();coverStatus.addView(progressRow(coverBar,coverPercent),new LinearLayout.LayoutParams(-1,-2));Ui.gap(coverStatus,10);
        TextView coverProgress=Ui.muted(this,"",13);coverStatus.addView(coverProgress);
        Ui.gap(coverStatus,10);cancelCovers=Ui.quietAction(this,"Отменить поиск",()->operations.app.covers.cancel());coverStatus.addView(cancelCovers,new LinearLayout.LayoutParams(-1,-2));
        operations.app.covers.state.observe(this,value->{
            coverStatus.setVisibility(value.total==0?View.GONE:View.VISIBLE);coverBar.setProgress(value.percent());coverPercent.setText(value.percent()+"%");
            coverProgress.setText((value.running?"Проверено "+value.checked+" из "+value.total:value.cancelled?"Поиск отменён":"Поиск завершён")+"\nОбложек добавлено: "+value.saved+"\nНе найдено или недоступно: "+value.missing);
            render();
        });
        operations.changes.observe(this,value->render());
        body.removeAllViews();body.addView(automatic);Ui.gap(body,16);body.addView(covers);Ui.gap(body,16);body.addView(copies);Ui.gap(body,16);body.addView(tables);
    }
    private TextView percentLabel(){
        TextView label=Ui.text(this,"0%",13);label.setTextColor(Ui.GREEN);label.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        label.setSingleLine(true);label.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);label.setMinWidth(Ui.dp(this,44));return label;
    }
    private LinearLayout progressRow(ProgressBar bar,TextView percent){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(bar,new LinearLayout.LayoutParams(0,Ui.dp(this,8),1));
        LinearLayout.LayoutParams labelLayout=new LinearLayout.LayoutParams(-2,-2);labelLayout.setMarginStart(Ui.dp(this,12));row.addView(percent,labelLayout);return row;
    }
    private LinearLayout section(LinearLayout body,String title){
        return section(body,title,null);
    }
    private LinearLayout section(LinearLayout body,String title,View accessory){
        LinearLayout card=Ui.column(this);Ui.pad(card,16);card.setBackground(Ui.surface(this,android.graphics.Color.WHITE,Ui.LINE,14));body.addView(card,new LinearLayout.LayoutParams(-1,-2));
        TextView heading=Ui.heading(this,title);heading.setTextSize(19);if(accessory==null)card.addView(heading);else{LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.addView(heading,new LinearLayout.LayoutParams(0,-2,1));row.addView(accessory,new LinearLayout.LayoutParams(-2,-2));card.addView(row);}Ui.gap(card,20);return card;
    }
    private void renderAutoBackup(){if(autoBackupStatus==null)return;String status=DailyBackup.status(this);autoBackupStatus.setText(status);autoBackupStatus.setVisibility(status.isEmpty()?View.GONE:View.VISIBLE);boolean enabled=DailyBackup.enabled(this);autoBackupFolder.setVisibility(enabled?View.GONE:View.VISIBLE);autoBackupFolderRow.setVisibility(enabled?View.VISIBLE:View.GONE);autoBackupFolderName.setText(enabled?DailyBackup.folderName(this):"");renderingAutoBackup=true;autoBackupToggle.setChecked(enabled);renderingAutoBackup=false;}
    @Override protected void onResume(){super.onResume();DailyBackup.prefs(this).registerOnSharedPreferenceChangeListener(backupListener);renderAutoBackup();}
    @Override protected void onPause(){DailyBackup.prefs(this).unregisterOnSharedPreferenceChangeListener(backupListener);super.onPause();}
    private void leave(){if(operations.busy)Toast.makeText(this,"Дождитесь завершения операции",Toast.LENGTH_SHORT).show();else finish();}
    private String filename(String extension){return "library-"+new SimpleDateFormat("yyyy-MM-dd-HHmmss",Locale.ROOT).format(new Date())+"."+extension;}
    private void render(){
        boolean available=!operations.busy&&operations.pending==null&&operations.csvPending==null;
        backup.setEnabled(available);restore.setEnabled(available);csv.setEnabled(available);importCsv.setEnabled(available);notice.setText(operations.message);notice.setVisibility(operations.message.isEmpty()?View.GONE:View.VISIBLE);
        CoverLoader.State coverState=operations.app.covers.state.getValue();boolean searching=coverState!=null&&coverState.running;
        cancelCovers.setVisibility(searching?View.VISIBLE:View.GONE);retryCovers.setEnabled(available&&!searching);retryCovers.setText(searching?"Ищем обложки…":"Найти обложки");
        progressPanel.setVisibility(operations.busy||!operations.message.isEmpty()?View.VISIBLE:View.GONE);
        progressRow.setVisibility(operations.busy?View.VISIBLE:View.GONE);
        progressPercent.setVisibility(operations.progressTotal>0?View.VISIBLE:View.GONE);
        progressBar.setIndeterminate(operations.progressTotal<=0);
        int percent=operations.progressTotal<=0?0:(int)(100L*operations.progressDone/operations.progressTotal);
        if(operations.progressTotal>0)progressBar.setProgress(percent);
        progressLabel.setVisibility(View.GONE);
        progressLabel.setText(operations.progressStage);progressPercent.setText(percent+"%");
        if(operations.csvPending!=null&&!operations.busy&&confirmation==null){
            confirmation=new AlertDialog.Builder(this).setTitle("Загрузить книги из CSV?")
                .setMessage("Книг в файле: "+operations.csvPending.size()+"\nНовых: "+operations.newBooks+"\nСовпадений по ISBN: "+(operations.csvPending.size()-operations.newBooks))
                .setNegativeButton("Отмена",(d,w)->operations.cancel()).setPositiveButton("Загрузить",(d,w)->operations.importCsv()).setOnCancelListener(d->operations.cancel()).create();
            confirmation.setOnDismissListener(d->confirmation=null);confirmation.show();
        }
        if(operations.pending!=null&&!operations.busy&&confirmation==null){
            confirmation=new AlertDialog.Builder(this).setTitle("Восстановить библиотеку?")
                .setMessage("Книг в копии: "+operations.pending.books.size()+"\nНовых: "+operations.newBooks+"\nУже в библиотеке: "+(operations.pending.books.size()-operations.newBooks))
                .setNegativeButton("Отмена",(d,w)->operations.cancel())
                .setPositiveButton("Восстановить",(d,w)->operations.restore())
                .setOnCancelListener(d->operations.cancel()).create();
            confirmation.setOnDismissListener(d->confirmation=null);confirmation.show();
        }
    }
    @Override protected void onDestroy(){if(confirmation!=null){confirmation.setOnCancelListener(null);confirmation.setOnDismissListener(null);confirmation.dismiss();}super.onDestroy();}

}
