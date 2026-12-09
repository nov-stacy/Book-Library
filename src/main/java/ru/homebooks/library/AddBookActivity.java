package ru.homebooks.library;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult;
import androidx.activity.result.contract.ActivityResultContracts;

public final class AddBookActivity extends ComponentActivity {
    private LibraryApp app;
    private BookCardOperation saveOperation;
    private final java.util.Set<String> draftCollections=new java.util.LinkedHashSet<>();
    private final java.util.Set<String> originalCollections=new java.util.LinkedHashSet<>();
    private LinearLayout body;
    private LinearLayout footerActions;
    private EditText title,author,isbnInput;
    private String isbn, draftTitle="",draftAuthor="",notice="",lastIsbn="",lastTitle="";
    private long addedAt;
    private String scanCoverBook, pendingScanUri;
    private boolean pendingCoverPhoto;
    private String readOn="",originalReadOn="",knownIsbn="",originalKnownIsbn="";
    private String knownIssn="",originalKnownIssn="",pendingIssnInput;
    private EditText issnEditor;
    private android.app.Dialog issnDialog;
    private boolean issnDialogOpen;
    private Long draftTypeId,originalTypeId;
    private Long draftSeriesId,originalSeriesId;
    private int draftSeriesKind=-1,originalSeriesKind=-1;
    private String seriesPosition="",issueNumber="",issueDate="",originalSeriesPosition="",originalIssueNumber="",originalIssueDate="";
    private boolean busy, continuous, lookupEntry, editing, lastDuplicate;
    private int request;
    private java.util.concurrent.Future<?> networkTask;
    private boolean manualEntry, coverSearch;
    private int isbnScanMode,coverSearchScroll;
    private String pendingIsbnInput;
    private String manualIsbn="";
    private boolean editMode, confirming, confirmationFlow, offerCover;
    private String draftCoverPath;
    private BookLocation location=BookLocation.HOME,originalLocation=BookLocation.HOME;
    private BookKind kind=BookKind.BOOK,originalKind=BookKind.BOOK;
    private BookLanguage language = BookLanguage.UNSPECIFIED, originalLanguage = BookLanguage.UNSPECIFIED;
    private ReadingStatus readingStatus=ReadingStatus.NONE;
    private ReadingStatus originalReadingStatus=ReadingStatus.NONE;
    private String originalTitle="", originalAuthor="";
    private boolean reopenTypePicker;
    private ScrollView contentScroll;
    private boolean editorRendered;
    private LinearLayout propertyPanel;
    private final ActivityResultLauncher<String> pickCover=registerForActivityResult(new ActivityResultContracts.GetContent(), uri->{if(uri!=null)previewCover(uri,true);});
    private final ActivityResultLauncher<Intent> typeEditor=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{if(result.getResultCode()==RESULT_OK&&result.getData()!=null&&result.getData().hasExtra("typeId"))draftTypeId=result.getData().getLongExtra("typeId",-1);if(reopenTypePicker){reopenTypePicker=false;chooseType();}else refreshProperties();});
    private final ActivityResultLauncher<Intent> seriesEditor=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{if(result.getResultCode()==RESULT_OK&&result.getData()!=null&&result.getData().hasExtra("seriesId")){draftSeriesId=result.getData().getLongExtra("seriesId",-1);draftSeriesKind=result.getData().getIntExtra("seriesKind",BookSeries.BOOKS);}refreshProperties();});
    private final ActivityResultLauncher<Intent> editCover=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{
        if(result.getResultCode()!=RESULT_OK||result.getData()==null)return;
        String path=result.getData().getStringExtra("coverPath"),target=result.getData().getStringExtra("bookId");
        if(path==null)return;
        java.io.File file=new java.io.File(path);
        try{if(!file.getCanonicalPath().startsWith(getCacheDir().getCanonicalPath()+java.io.File.separator))return;}catch(java.io.IOException e){return;}
        if(target==null||!target.equals(isbn)||busy){deleteDraftFile(path);return;}
        useDraftCover(path);notice="";editor();
    });
    private final ActivityResultLauncher<IntentSenderRequest> scanCover=registerForActivityResult(
        new ActivityResultContracts.StartIntentSenderForResult(),result->{
            String target=scanCoverBook;scanCoverBook=null;
            if(result.getResultCode()!=RESULT_OK)return;
            if(target==null||!target.equals(isbn)||busy)return;
            GmsDocumentScanningResult scanned=GmsDocumentScanningResult.fromActivityResultIntent(result.getData());
            if(scanned==null||scanned.getPages()==null||scanned.getPages().size()!=1){toast("Не удалось получить снимок. Попробуйте ещё раз.");return;}
            previewScannedCover(scanned.getPages().get(0).getImageUri());
        });
    private final ActivityResultLauncher<Intent> isbnOnlyScan=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{
        int mode=isbnScanMode;isbnScanMode=0;
        if(result.getResultCode()==RESULT_OK&&result.getData()!=null){
            if(mode==1){openScannedPublication(result.getData(),false,false);return;}
            String code=Isbn.normalize(result.getData().getStringExtra("isbn"));
            if(code!=null&&mode==2)pendingIsbnInput=code;
        }
        if(mode==2)editIsbn();
    });
    private final ActivityResultLauncher<Intent> issnOnlyScan=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{
        if(result.getResultCode()==RESULT_OK&&result.getData()!=null){
            String serial=Issn.normalize(result.getData().getStringExtra("issn"));
            if(serial!=null)pendingIssnInput=serial;
        }
        editIssn();
    });
    private final ActivityResultLauncher<Intent> scan=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{
        if(result.getResultCode()==RESULT_OK && result.getData()!=null)openScannedPublication(result.getData(),true,true);
        else returnToSelection();
    });
    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LibraryApp)getApplication();resetKind();
        saveOperation=new androidx.lifecycle.ViewModelProvider(this).get(BookCardOperation.class);
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true){public void handleOnBackPressed(){leave();}});
        if(state!=null){issnDialogOpen=state.getBoolean("issnDialogOpen");pendingIssnInput=state.getString("pendingIssnInput");kind=BookKind.fromId(state.getInt("publicationKind",0));originalKind=BookKind.fromId(state.getInt("originalPublicationKind",kind.id));isbnScanMode=state.getInt("isbnScanMode");pendingIsbnInput=state.getString("pendingIsbnInput");offerCover=state.getBoolean("offerCover");confirming=state.getBoolean("confirming");confirmationFlow=state.getBoolean("confirmationFlow");continuous=state.getBoolean("continuous");lookupEntry=state.getBoolean("lookupEntry");lastIsbn=state.getString("lastIsbn","");lastTitle=state.getString("lastTitle","");lastDuplicate=state.getBoolean("lastDuplicate");draftCoverPath=state.getString("draftCoverPath");scanCoverBook=state.getString("scanCoverBook");pendingScanUri=state.getString("pendingScanUri");pendingCoverPhoto=state.getBoolean("pendingCoverPhoto");java.util.ArrayList<String> groups=state.getStringArrayList("draftCollections");if(groups!=null)draftCollections.addAll(groups);java.util.ArrayList<String> originalGroups=state.getStringArrayList("originalCollections");if(originalGroups!=null)originalCollections.addAll(originalGroups);if(state.containsKey("draftTypeId"))draftTypeId=state.getLong("draftTypeId");if(state.containsKey("originalTypeId"))originalTypeId=state.getLong("originalTypeId");if(state.containsKey("draftSeriesId"))draftSeriesId=state.getLong("draftSeriesId");if(state.containsKey("originalSeriesId"))originalSeriesId=state.getLong("originalSeriesId");draftSeriesKind=state.getInt("draftSeriesKind",-1);originalSeriesKind=state.getInt("originalSeriesKind",-1);seriesPosition=state.getString("seriesPosition","");issueNumber=state.getString("issueNumber","");issueDate=state.getString("issueDate","");originalSeriesPosition=state.getString("originalSeriesPosition",seriesPosition);originalIssueNumber=state.getString("originalIssueNumber",issueNumber);originalIssueDate=state.getString("originalIssueDate",issueDate);knownIssn=state.getString("knownIssn","");originalKnownIssn=state.getString("originalKnownIssn",knownIssn);knownIsbn=state.getString("knownIsbn","");readOn=state.getString("readOn","");originalReadOn=state.getString("originalReadOn",readOn);location=BookLocation.fromId(state.getInt("location",0));originalLocation=BookLocation.fromId(state.getInt("originalLocation",location.id));isbn=state.getString("isbn");if(!state.containsKey("knownIsbn")&&isbn!=null&&!Book.isLocalId(isbn))knownIsbn=isbn;originalKnownIsbn=state.getString("originalKnownIsbn",knownIsbn);draftTitle=state.getString("title","");draftAuthor=state.getString("author","");addedAt=state.getLong("date");notice=state.getString("notice","");readingStatus=ReadingStatus.fromId(state.getInt("readingStatus",0));originalReadingStatus=ReadingStatus.fromId(state.getInt("originalReadingStatus",readingStatus.id));editing=state.getBoolean("editing");editMode=state.getBoolean("editMode");originalTitle=state.getString("originalTitle",draftTitle);originalAuthor=state.getString("originalAuthor",draftAuthor);
            language = BookLanguage.fromId(state.getInt("language"));
            originalLanguage = BookLanguage.fromId(state.getInt("originalLanguage", language.id));
            confirming=false;confirmationFlow=false;
            busy=saveOperation.pending();
            if(state.getBoolean("busy")&&!busy)notice=state.getBoolean("saving")?"Сохранение прервано. Проверьте карточку и повторите.":"Поиск прерван. Нажмите «Повторить поиск» или заполните карточку.";
            if(isbn==null){manualIsbn=state.getString("manualIsbn","");if(state.getBoolean("manualEntry"))manualIsbnScreen();else selection();}else{editor();if(pendingScanUri!=null&&!busy)previewCover(Uri.parse(pendingScanUri),pendingCoverPhoto);}
            if(issnDialogOpen&&!busy)editIssn();
            saveOperation.state.observe(this,this::renderSave);return;}
        String existing=getIntent().getStringExtra("isbn");
        if(existing!=null){lookupEntry=false;openIsbn(existing);}else selection();
        if(Intent.ACTION_SEND.equals(getIntent().getAction()))sharePage(getIntent().getStringExtra(Intent.EXTRA_TEXT));
        saveOperation.state.observe(this,this::renderSave);
    }
    @Override protected void onSaveInstanceState(Bundle state){
        state.putInt("language", language.id);
        state.putInt("originalLanguage", originalLanguage.id);
        saveIssnDialogState(state);state.putInt("publicationKind",kind.id);state.putInt("originalPublicationKind",originalKind.id);state.putInt("isbnScanMode",isbnScanMode);state.putString("pendingIsbnInput",pendingIsbnInput);state.putBoolean("saving",saveOperation.pending());capture();state.putBoolean("manualEntry",manualEntry);state.putString("manualIsbn",manualEntry&&isbnInput!=null?isbnInput.getText().toString():manualIsbn);state.putBoolean("offerCover",offerCover);state.putBoolean("confirming",confirming);state.putBoolean("confirmationFlow",confirmationFlow);state.putBoolean("continuous",continuous);state.putBoolean("lookupEntry",lookupEntry);state.putString("lastIsbn",lastIsbn);state.putString("lastTitle",lastTitle);state.putBoolean("lastDuplicate",lastDuplicate);state.putString("draftCoverPath",draftCoverPath);state.putString("scanCoverBook",scanCoverBook);state.putString("pendingScanUri",pendingScanUri);state.putBoolean("pendingCoverPhoto",pendingCoverPhoto);state.putStringArrayList("draftCollections",new java.util.ArrayList<>(draftCollections));state.putStringArrayList("originalCollections",new java.util.ArrayList<>(originalCollections));if(draftTypeId!=null)state.putLong("draftTypeId",draftTypeId);if(originalTypeId!=null)state.putLong("originalTypeId",originalTypeId);if(draftSeriesId!=null)state.putLong("draftSeriesId",draftSeriesId);if(originalSeriesId!=null)state.putLong("originalSeriesId",originalSeriesId);state.putInt("draftSeriesKind",draftSeriesKind);state.putInt("originalSeriesKind",originalSeriesKind);state.putString("seriesPosition",seriesPosition);state.putString("issueNumber",issueNumber);state.putString("issueDate",issueDate);state.putString("originalSeriesPosition",originalSeriesPosition);state.putString("originalIssueNumber",originalIssueNumber);state.putString("originalIssueDate",originalIssueDate);state.putString("knownIssn",knownIssn);state.putString("originalKnownIssn",originalKnownIssn);state.putString("knownIsbn",knownIsbn);state.putString("originalKnownIsbn",originalKnownIsbn);state.putString("readOn",readOn);state.putString("originalReadOn",originalReadOn);state.putInt("location",location.id);state.putInt("originalLocation",originalLocation.id);state.putString("isbn",isbn);state.putString("title",draftTitle);state.putString("author",draftAuthor);state.putLong("date",addedAt);state.putString("notice",notice);state.putBoolean("busy",busy);state.putInt("readingStatus",readingStatus.id);state.putInt("originalReadingStatus",originalReadingStatus.id);state.putBoolean("editing",editing);state.putBoolean("editMode",editMode);state.putString("originalTitle",originalTitle);state.putString("originalAuthor",originalAuthor);super.onSaveInstanceState(state);}
    private void capture(){if(title!=null){draftTitle=title.getText().toString();String entered=author.getText().toString();draftAuthor=entered.trim().equalsIgnoreCase("Не определено")||entered.trim().equalsIgnoreCase("Не определёно")?"":entered;}}
    private void shell(String eyebrow,String heading){
        title=null;author=null;propertyPanel=null;editorRendered=false;
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        LinearLayout toolbar=Ui.toolbar(this,heading,editMode||coverSearch?"close":"back",this::leave);root.addView(toolbar);
        contentScroll=new ScrollView(this);contentScroll.setFillViewport(true);root.addView(contentScroll,new LinearLayout.LayoutParams(-1,0,1));body=Ui.column(this);body.setPadding(Ui.dp(this,16),0,Ui.dp(this,16),Ui.dp(this,24));contentScroll.addView(body);
        footerActions=Ui.column(this);footerActions.setPadding(Ui.dp(this,16),Ui.dp(this,28),Ui.dp(this,16),Ui.dp(this,8));footerActions.setVisibility(View.GONE);root.addView(footerActions,new LinearLayout.LayoutParams(-1,-2));
        if(!busy&&isbn!=null&&(editMode||!editing)){footerActions.setVisibility(View.VISIBLE);footerActions.addView(Ui.primary(this,continuous?"Сохранить и сканировать дальше":"Сохранить книгу",this::save),new LinearLayout.LayoutParams(-1,-2));}
    }
    private void selection(){
        manualEntry=false;isbnInput=null;
        busy=false;editing=false;editMode=false;confirming=false;confirmationFlow=false;isbn=null;shell("ПОПОЛНИТЬ КОЛЛЕКЦИЮ","Новая книга");
        LinearLayout card=Ui.column(this);Ui.pad(card,16);card.setGravity(Gravity.CENTER);card.setBackground(Ui.surface(this,Color.WHITE,Ui.LINE,16));
        ImageView icon=new ImageView(this);icon.setImageDrawable(new Ui.Symbol("scan",Ui.GREEN));card.addView(icon,new LinearLayout.LayoutParams(Ui.dp(this,56),Ui.dp(this,56)));Ui.gap(card,24);
        TextView title=Ui.text(this,"Сканируйте всю полку",22);title.setTypeface(Typeface.create("serif",Typeface.NORMAL));title.setGravity(Gravity.CENTER);card.addView(title);Ui.gap(card,24);
        card.addView(Ui.primary(this,"Начать сканирование",this::startScan),new LinearLayout.LayoutParams(-1,-2));body.addView(card);Ui.gap(body,24);
        body.addView(Ui.action(this,"Сканировать ISBN или ISSN без поиска","scan",()->{isbnScanMode=1;isbnOnlyScan.launch(new Intent(this,ScanActivity.class));}));Ui.gap(body,12);
        body.addView(Ui.action(this,"Ввести ISBN вручную",this::manualIsbnScreen),new LinearLayout.LayoutParams(-1,-2));
        Ui.gap(body,12);body.addView(Ui.action(this,"Добавить без ISBN",()->newManualBook("")),new LinearLayout.LayoutParams(-1,-2));Ui.comfortableButtons(body);
    }
    private void cancelAddOperation(){
        ++request;
        if(networkTask!=null){networkTask.cancel(true);networkTask=null;}
        busy=false;
    }
    private void returnToSelection(){
        cancelAddOperation();clearDraftCover();
        continuous=false;lookupEntry=false;coverSearch=false;offerCover=false;
        scanCoverBook=null;pendingScanUri=null;pendingCoverPhoto=false;pendingIsbnInput=null;isbnScanMode=0;
        language = originalLanguage = BookLanguage.UNSPECIFIED;
        manualIsbn="";notice="";draftTitle="";draftAuthor="";originalTitle="";originalAuthor="";
        knownIsbn="";originalKnownIsbn="";readOn="";originalReadOn="";
        location=BookLocation.HOME;originalLocation=BookLocation.HOME;
        readingStatus=ReadingStatus.NONE;originalReadingStatus=ReadingStatus.NONE;
        draftCollections.clear();originalCollections.clear();draftTypeId=null;originalTypeId=null;clearSeriesDraft();resetKind();knownIssn="";originalKnownIssn="";
        selection();
    }
    private void newManualBook(String code){
        newManualBook(code,"",false);
    }
    private void newManualBook(String code,String serial,boolean scanNext){
        language = originalLanguage = BookLanguage.UNSPECIFIED;
        clearDraftCover();draftCollections.clear();originalCollections.clear();draftTypeId=null;originalTypeId=null;clearSeriesDraft();resetKind();knownIssn=serial;originalKnownIssn=serial;knownIsbn=code;originalKnownIsbn=code;readOn="";originalReadOn="";isbn=Book.newLocalId();draftTitle="";draftAuthor="";addedAt=System.currentTimeMillis();readingStatus=ReadingStatus.NONE;originalReadingStatus=ReadingStatus.NONE;location=BookLocation.HOME;
        busy=false;editing=false;editMode=true;continuous=scanNext;lookupEntry=false;notice="";editor();
    }
    private void openScannedPublication(Intent result,boolean search,boolean scanNext){
        if(result.hasExtra("issn")){
            String serial=Issn.normalize(result.getStringExtra("issn"));
            if(serial!=null){newManualBook("",serial,scanNext);return;}
        }else{
            String code=Isbn.normalize(result.getStringExtra("isbn"));
            if(code!=null){
                if(search){continuous=scanNext;lookupEntry=true;openIsbn(code);}
                else newManualBook(code);
                return;
            }
        }
        returnToSelection();toast("Не удалось прочитать ISBN или ISSN");
    }
    private void manualIsbnScreen(){
        manualEntry=true;shell("ДОБАВЛЕНИЕ КНИГИ","Ввести ISBN");
        body.addView(Ui.muted(this,"Можно вводить с пробелами и дефисами.",14));Ui.gap(body,24);
        body.addView(Ui.eyebrow(this,"ISBN"));Ui.gap(body,8);
        isbnInput=Ui.input(this,"ISBN-13 или ISBN-10");isbnInput.setSingleLine(true);
        isbnInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        isbnInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        isbnInput.setText(manualIsbn);isbnInput.setSelection(isbnInput.length());body.addView(isbnInput);Ui.gap(body,20);
        body.addView(Ui.primary(this,"Найти книгу",this::submitManualIsbn),new LinearLayout.LayoutParams(-1,-2));Ui.comfortableButtons(body);
        isbnInput.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){submitManualIsbn();return true;}return false;});
        isbnInput.requestFocus();
    }
    private void hideManualKeyboard(){
        if(isbnInput!=null){android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);if(keyboard!=null)keyboard.hideSoftInputFromWindow(isbnInput.getWindowToken(),0);}
    }
    private void submitManualIsbn(){
        if(busy||!manualEntry)return;
        manualIsbn=isbnInput.getText().toString();String code=Isbn.normalize(manualIsbn);
        if(code==null){isbnInput.setError("Проверьте цифры ISBN");return;}
        hideManualKeyboard();manualEntry=false;continuous=false;lookupEntry=true;openIsbn(code);
    }
    private void startScan(){scan.launch(new Intent(this,ScanActivity.class).putExtra("skipIsbn",lastIsbn).putExtra("savedTitle",lastTitle).putExtra("alreadySaved",lastDuplicate));}
    private void openIsbn(String raw){
        clearDraftCover();confirming=false;confirmationFlow=false;draftCollections.clear();
        String code=Book.isLocalId(raw)?raw:Isbn.normalize(raw);if(code==null){toast("Некорректный ISBN");return;}
        language = originalLanguage = BookLanguage.UNSPECIFIED;
        knownIsbn=Book.isLocalId(code)?"":code;originalKnownIsbn=knownIsbn;readOn="";originalReadOn="";isbn=code;location=BookLocation.HOME;readingStatus=ReadingStatus.NONE;originalReadingStatus=ReadingStatus.NONE;draftTypeId=null;originalTypeId=null;clearSeriesDraft();resetKind();knownIssn="";originalKnownIssn="";draftTitle="";draftAuthor="";addedAt=System.currentTimeMillis();busy=true;editing=false;editMode=false;notice="Проверяем вашу библиотеку…";editor();int token=++request;
        boolean searchByIsbn=lookupEntry&&!Book.isLocalId(code);
        app.io.execute(()->{try{Book byId=app.store.find(code);Book found=searchByIsbn?app.store.findByIsbn(code):byId;if(found==null&&!searchByIsbn)found=app.store.findByIsbn(code);String newId=byId==null?code:Book.newLocalId();Book saved=found;java.util.Set<String> savedGroups=new java.util.LinkedHashSet<>();Long savedType=null,savedSeries=null;BookSeries.Member savedMembership=null;int savedSeriesKind=-1;if(saved!=null){for(BookCollection group:app.store.collections())if(group.isbns.contains(saved.id))savedGroups.add(Long.toString(group.id));savedType=app.store.bookTypeIdForBook(saved.id);savedSeries=app.store.bookSeriesIdForBook(saved.id);savedMembership=app.store.bookSeriesMembership(saved.id);if(savedSeries!=null){BookSeries item=app.store.bookSeries(savedSeries);if(item!=null)savedSeriesKind=item.kind;}}Long readyType=savedType,readySeries=savedSeries;BookSeries.Member readyMembership=savedMembership;int readySeriesKind=savedSeriesKind;runOnUiThread(()->{if(!active(token))return;
            if(saved!=null){isbn=saved.id;knownIssn=saved.issn;originalKnownIssn=knownIssn;knownIsbn=saved.isbn;originalKnownIsbn=knownIsbn;if(lookupEntry){lastIsbn=code;lastTitle=saved.title;lastDuplicate=true;busy=false;continueAfterDuplicate();return;}
                language = originalLanguage = saved.language;
                draftCollections.clear();draftCollections.addAll(savedGroups);originalCollections.clear();originalCollections.addAll(savedGroups);draftTypeId=readyType;originalTypeId=readyType;draftSeriesId=readySeries;originalSeriesId=readySeries;draftSeriesKind=readySeriesKind;originalSeriesKind=readySeriesKind;seriesPosition=readyMembership==null?"":readyMembership.position;issueNumber=readyMembership==null?"":readyMembership.issueNumber;issueDate=readyMembership==null?"":readyMembership.issueDate;originalSeriesPosition=seriesPosition;originalIssueNumber=issueNumber;originalIssueDate=issueDate;busy=false;editing=true;editMode=false;kind=saved.kind;originalKind=kind;readOn=saved.readOn;originalReadOn=readOn;readingStatus=saved.status;originalReadingStatus=readingStatus;location=saved.location;originalLocation=location;draftTitle=saved.title;draftAuthor=saved.author;originalTitle=saved.title;originalAuthor=saved.author;addedAt=saved.addedAt;notice="Сохранено на телефоне";editor();
            }else if(Book.isLocalId(code)){busy=false;notice="Книга не найдена";toast(notice);finish();}else{isbn=newId;lookup(null);}
        });}catch(Exception e){runOnUiThread(()->{if(active(token)){busy=false;notice="Не удалось прочитать библиотеку. Попробуйте ещё раз.";editor();}});}});
    }
    private void clearSeriesDraft(){draftSeriesId=null;originalSeriesId=null;draftSeriesKind=-1;originalSeriesKind=-1;seriesPosition="";issueNumber="";issueDate="";originalSeriesPosition="";originalIssueNumber="";originalIssueDate="";}
    private void continueAfterDuplicate(){
        if(continuous)startScan();else{setResult(RESULT_OK,new Intent().putExtra("savedIsbn",isbn).putExtra("savedTitle",lastTitle).putExtra("alreadySaved",true));finish();}
    }
    private void lookup(String page){
        capture();confirming=false;busy=true;notice=page==null?"Ищем название и автора…":"Читаем данные на странице…";editor();int token=++request;String code=knownIsbn;boolean existing=false;
        runNetwork(()->{
            BookLookup.Result result=page==null?new BookLookup().findMetadata(code):new BookLookup().fromPage(page,code);
            String coverPath=null;
            if(result.cover!=null)try{coverPath=writeCover(code,result.cover,existing);}catch(Exception ignored){}
            String readyCover=coverPath;
            runOnUiThread(()->{if(!active(token)){if(!existing)deleteDraftFile(readyCover);return;}if(!existing&&readyCover!=null)useDraftCover(readyCover);showLookupResult(result);});
        });
    }
    void showLookupResult(BookLookup.Result result){
        busy=false;notice=result.notice;
        if(!result.title.isEmpty()){draftTitle=result.title;draftAuthor=result.author;}
        confirming=false;confirmationFlow=false;offerCover=false;
        if(!result.title.isEmpty())notice="Данные найдены";else notice="Книга не найдена. Введите название и автора.";
        editor();
    }
    private void titleSearchButton(){
        if(editing)return;
        Button find=Ui.quietAction(this,"Найти по названию","search",this::lookupTitle);
        find.setEnabled(!title.getText().toString().trim().isEmpty());
        title.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){find.setEnabled(!s.toString().trim().isEmpty());}
            public void afterTextChanged(android.text.Editable s){}
        });
        body.addView(find,new LinearLayout.LayoutParams(-1,-2));Ui.gap(body,20);
    }
    private void lookupTitle(){
        capture();if(busy||draftTitle.trim().isEmpty())return;
        String name=draftTitle.trim(),writer=draftAuthor.trim(),code=knownIsbn;
        busy=true;notice="Ищем по названию…";editor();int token=++request;
        runNetwork(()->{
            TitleBookSearch.Result result=new BookLookup().findByTitle(name,writer,code);
            runOnUiThread(()->{if(!active(token))return;busy=false;
                notice=result.candidates.isEmpty()?(result.incomplete?"Не удалось проверить все источники. Попробуйте ещё раз или заполните карточку вручную.":"По этому названию ничего не найдено. Уточните название или добавьте обложку самостоятельно."):"Выберите книгу и проверьте обложку.";
                editor();if(!result.candidates.isEmpty())showTitleCandidates(result);
            });
        });
    }
    private void lookupMissingCover(){
        if(busy||(editing&&!editMode))return;
        capture();String name=draftTitle.trim(),writer=draftAuthor.trim(),code=knownIsbn;
        if(name.isEmpty())return;
        coverSearchScroll=contentScroll==null?0:contentScroll.getScrollY();coverSearch=true;busy=true;notice="Ищем обложку по названию и сверяем ISBN…";editor();int token=++request;
        runNetwork(()->{
            try{
                TitleBookSearch.Result found=new BookLookup().findCoverCandidates(name,writer,code);
                java.util.List<TitleBookSearch.Candidate> covers=new java.util.ArrayList<>();
                for(TitleBookSearch.Candidate candidate:found.candidates)if(!candidate.book.cover.isEmpty())covers.add(candidate);
                TitleBookSearch.Result result=new TitleBookSearch.Result(covers,found.incomplete);
                runOnUiThread(()->{if(!active(token))return;if(covers.size()==1){previewTitleCandidate(covers.get(0),result,true);return;}coverSearch=false;busy=false;editor();if(covers.isEmpty())missingCoverResult(found.incomplete);else showTitleCandidates(result,true);});
            }catch(Exception e){runOnUiThread(()->{if(active(token)){coverSearch=false;busy=false;editor();missingCoverResult(true);}});}
        });
    }
    private void missingCoverResult(boolean incomplete){
        LinearLayout content=Ui.column(this);Ui.pad(content,24);
        content.setBackground(Ui.surface(this,Ui.PAPER,Ui.LINE,22));
        TextView heading=Ui.text(this,incomplete?"Обложку получить не удалось":"Обложка не найдена",21);
        heading.setGravity(Gravity.CENTER);content.addView(heading);Ui.gap(content,12);
        Ui.gap(content,24);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).create();
        content.addView(Ui.primary(this,"Вернуться",dialog::dismiss),new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(this);scroll.addView(content);dialog.setView(scroll,0,0,0,0);dialog.show();
        if(dialog.getWindow()!=null)dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
    }
    private void showTitleCandidates(TitleBookSearch.Result result){showTitleCandidates(result,false);}
    private void showTitleCandidates(TitleBookSearch.Result result,boolean coverOnly){
        if(result.candidates.size()==1){previewTitleCandidate(result.candidates.get(0),result,coverOnly);return;}
        LinearLayout list=Ui.column(this);Ui.pad(list,16);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Результаты поиска").setNegativeButton("Вернуться к карточке",null).create();
        for(TitleBookSearch.Candidate candidate:result.candidates){
            Button row=Ui.action(this,candidate.book.title+"\n"+(candidate.book.author.isEmpty()?"":candidate.book.author+" · ")+candidate.book.source+"\n"+candidate.editionNote(knownIsbn),()->{dialog.dismiss();previewTitleCandidate(candidate,result,coverOnly);});
            row.setSingleLine(false);row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);list.addView(row,new LinearLayout.LayoutParams(-1,-2));Ui.gap(list,8);
        }
        ScrollView scroll=new ScrollView(this);scroll.addView(list);dialog.setView(scroll);dialog.show();
    }
    private void previewTitleCandidate(TitleBookSearch.Candidate candidate,TitleBookSearch.Result candidates,boolean coverOnly){
        capture();
        if(coverOnly){if(!coverSearch)coverSearchScroll=contentScroll==null?0:contentScroll.getScrollY();coverSearch=true;}
        busy=true;notice="Загружаем обложку для проверки…";editor();int token=++request;
        runNetwork(()->{
            BookLookup.Result result=new BookLookup().previewTitle(candidate);
            Bitmap bitmap=result.cover==null?null:BitmapFactory.decodeByteArray(result.cover,0,result.cover.length);
            runOnUiThread(()->{
                if(!active(token)){if(bitmap!=null)bitmap.recycle();return;}
                coverSearch=false;busy=false;notice="";editor();
                if(coverOnly&&bitmap==null){missingCoverResult(true);return;}
                showTitleCandidatePreview(candidate,candidates,coverOnly,result,bitmap);
            });
        });
    }
    private void showTitleCandidatePreview(TitleBookSearch.Candidate candidate,TitleBookSearch.Result candidates,boolean coverOnly,BookLookup.Result result,Bitmap bitmap){
        LinearLayout content=Ui.column(this);Ui.pad(content,20);
        ImageView image=new ImageView(this);image.setContentDescription("Обложка найденной книги");image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if(bitmap!=null){image.setImageBitmap(bitmap);content.addView(image,new LinearLayout.LayoutParams(-1,Ui.dp(this,180)));Ui.gap(content,16);}
        content.addView(Ui.text(this,result.title,18));Ui.gap(content,8);
        if(!result.author.isEmpty()){content.addView(Ui.muted(this,result.author,15));Ui.gap(content,8);}
        content.addView(Ui.muted(this,candidate.book.source+"\n"+candidate.editionNote(knownIsbn),14));
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle(coverOnly?"Найденная обложка":"Это ваша книга?").setView(scroll)
            .setPositiveButton(coverOnly?"Использовать обложку":"Да, использовать",(d,w)->{if(coverOnly)saveScannedCover(isbn,result.cover);else applyTitleCandidate(result);})
            .setNegativeButton("Назад",(d,w)->{if(candidates.candidates.size()>1)showTitleCandidates(candidates,coverOnly);}).create();
        dialog.setOnDismissListener(d->{image.setImageDrawable(null);if(bitmap!=null)bitmap.recycle();});dialog.show();
    }
    private void applyTitleCandidate(BookLookup.Result result){
        if(busy)return;
        String target=isbn;boolean needsCover=draftCoverPath==null&&result.cover!=null;
        busy=true;notice="Подставляем данные…";editor();int token=++request;
        app.io.execute(()->{
            String path=null;if(needsCover)try{path=writeCover(target,result.cover,false);}catch(java.io.IOException ignored){}
            String ready=path;
            runOnUiThread(()->{if(!active(token)){deleteDraftFile(ready);return;}
                if(ready!=null)useDraftCover(ready);draftTitle=result.title;if(!result.author.isEmpty())draftAuthor=result.author;
                busy=false;confirming=false;notice="Данные выбраны. Проверьте карточку перед сохранением.";editor();
            });
        });
    }
    private void skipFoundBook(boolean rescan){
        if(busy)return;String skipped=knownIsbn;clearDraftCover();++request;confirming=false;confirmationFlow=false;
        isbn=null;draftTitle="";draftAuthor="";draftCollections.clear();lastIsbn=rescan?"":skipped;lastTitle="";lastDuplicate=false;
        if(continuous||rescan){continuous=true;startScan();}else selection();
    }
    private String writeCover(String code,byte[] image,boolean existing)throws java.io.IOException{
        if(existing){app.store.saveCover(code,image);return null;}
        java.io.File file=java.io.File.createTempFile("book-cover-draft-",".jpg",getCacheDir());
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){out.write(image);}catch(java.io.IOException e){file.delete();throw e;}
        return file.getAbsolutePath();
    }
    private void useDraftCover(String path){clearDraftCover();draftCoverPath=path;}
    private void clearDraftCover(){String path=draftCoverPath;draftCoverPath=null;deleteDraftFile(path);}
    private void deleteDraftFile(String path){if(path!=null)app.io.execute(()->new java.io.File(path).delete());}
    private ImageButton copyTitleButton(){
        ImageButton button=Ui.iconButton(this,"copy","Копировать название",()->{
            String name=title==null?draftTitle:title.getText().toString();
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText("Название книги",name));toast("Название скопировано");}
        });button.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x14735081),Ui.surface(this,Color.WHITE,Ui.LINE,12),null));return button;
    }
    private void addTitleInput(){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.surface(this,Color.WHITE,Ui.LINE,12));title.setBackgroundColor(Color.TRANSPARENT);
        title.setOnFocusChangeListener((v,focused)->row.setBackground(Ui.surface(this,Color.WHITE,focused?Ui.GREEN:Ui.LINE,12)));
        row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(copyTitleButton(),new LinearLayout.LayoutParams(Ui.dp(this,48),Ui.dp(this,48)));
        body.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private void addTitleHeading(){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.TOP);
        TextView name=Ui.heading(this,draftTitle);name.setTextSize(20);
        row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(copyTitleButton(),new LinearLayout.LayoutParams(Ui.dp(this,48),Ui.dp(this,48)));
        body.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private TextView cardDetail(LinearLayout details,String icon,String label,String value){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(Ui.dp(this,64));row.setPadding(Ui.dp(this,14),Ui.dp(this,12),Ui.dp(this,14),Ui.dp(this,12));
        ImageView image=new ImageView(this);image.setImageDrawable(new Ui.Symbol(icon,Ui.GREEN));image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(image,new LinearLayout.LayoutParams(Ui.dp(this,19),Ui.dp(this,19)));
        LinearLayout words=Ui.column(this);words.setPadding(Ui.dp(this,12),0,0,0);words.addView(Ui.muted(this,label,12));Ui.gap(words,2);TextView text=Ui.text(this,value,15);words.addView(text);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        if(details.getChildCount()>0)Ui.divider(details);details.addView(row);return text;
    }
    private void cardLink(TextView value,String description,Runnable open){
        LinearLayout row=(LinearLayout)value.getParent().getParent();
        value.setTextColor(Ui.GREEN);row.setContentDescription(description);row.setFocusable(true);
        row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x14735081),null,new android.graphics.drawable.ColorDrawable(Color.WHITE)));
        ImageView arrow=new ImageView(this);arrow.setImageDrawable(new Ui.Symbol("forward",Ui.GREEN));arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow,new LinearLayout.LayoutParams(Ui.dp(this,20),Ui.dp(this,20)));row.setOnClickListener(v->open.run());
    }
    private void beginBookEdit(){
        originalLanguage = language;
        originalKnownIssn=knownIssn;originalKind=kind;originalLocation=location;originalReadOn=readOn;originalKnownIsbn=knownIsbn;originalTitle=draftTitle;originalAuthor=draftAuthor;originalCollections.clear();originalCollections.addAll(draftCollections);originalTypeId=draftTypeId;originalSeriesId=draftSeriesId;originalSeriesKind=draftSeriesKind;originalSeriesPosition=seriesPosition;originalIssueNumber=issueNumber;originalIssueDate=issueDate;originalReadingStatus=readingStatus;editMode=true;editor();
    }
    private void bookCard(ImageView cover,String codeValue){
        LinearLayout hero=new LinearLayout(this);hero.setGravity(Gravity.TOP);hero.addView(cover,new LinearLayout.LayoutParams(Ui.dp(this,104),Ui.dp(this,157)));
        LinearLayout summary=Ui.column(this);summary.setPadding(Ui.dp(this,16),0,0,0);TextView name=Ui.heading(this,draftTitle);name.setTextSize(20);name.setLineSpacing(0,1.3f);name.setOnLongClickListener(v->{copyTitleButton().performClick();return true;});summary.addView(name);Ui.gap(summary,8);
        TextView byline=Ui.muted(this,draftAuthor,14);byline.setVisibility(draftAuthor.isEmpty()?View.GONE:View.VISIBLE);summary.addView(byline);Ui.gap(summary,10);
        Button status=Ui.button(this,readingStatus.label,this::chooseStatus);status.setTextSize(13);status.setTextColor(readingStatus.foreground);
        android.graphics.drawable.Drawable statusFill=new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x14735081),Ui.round(readingStatus.background,this),null);
        status.setBackground(new android.graphics.drawable.InsetDrawable(statusFill,0,Ui.dp(this,2),0,Ui.dp(this,2)));
        status.setMinHeight(Ui.dp(this,48));status.setMinimumHeight(Ui.dp(this,48));status.setMinWidth(0);status.setMinimumWidth(0);status.setGravity(Gravity.CENTER);status.setPadding(Ui.dp(this,10),Ui.dp(this,10),Ui.dp(this,10),Ui.dp(this,10));Ui.Symbol down=new Ui.Symbol("down",readingStatus.foreground);down.setBounds(0,0,Ui.dp(this,13),Ui.dp(this,13));status.setCompoundDrawablesRelative(null,null,down,null);status.setCompoundDrawablePadding(Ui.dp(this,6));summary.addView(status,new LinearLayout.LayoutParams(-2,-2));hero.addView(summary,new LinearLayout.LayoutParams(0,-2,1));Ui.gap(body,4);body.addView(hero);Ui.gap(body,20);

        LinearLayout details=Ui.column(this);details.setBackground(Ui.surface(this,Color.WHITE,Ui.LINE,14));
        if(readingStatus==ReadingStatus.READ||!readOn.isEmpty())cardDetail(details,"history","Дата прочтения",ReadingDate.label(readOn));
        cardDetail(details,kind.icon,"Тип",kind.label);
        cardDetail(details, "globe", "Язык книги", language.label);
        TextView typeName=cardDetail(details,"tag","Тематика книги","Без тематики");
        TextView collectionName=cardDetail(details,"folder","Коллекция","Без коллекции");
        TextView seriesName=cardDetail(details,"library",draftSeriesKind==BookSeries.PERIODICAL?"Журнал":"Серия","Вне серии");
        if(draftSeriesId!=null){String number=draftSeriesKind==BookSeries.PERIODICAL?issueNumber:seriesPosition;if(!number.isEmpty())cardDetail(details,"library",draftSeriesKind==BookSeries.PERIODICAL?"Номер выпуска":"Номер книги",number);}
        cardDetail(details,"map-pin","Местонахождение",location.label);
        cardDetail(details,"barcode","ISBN",knownIsbn.isEmpty()?"Не указан":knownIsbn);
        if(!knownIssn.isEmpty())cardDetail(details,"barcode","ISSN",knownIssn);body.addView(details);Ui.gap(body,12);

        Long selectedCollection=draftCollections.size()==1?Long.valueOf(draftCollections.iterator().next()):null;
        app.io.execute(()->{String label=BookCollection.label(app.store.collectionLabels(),codeValue);BookCollection collection=selectedCollection==null?null:app.store.collection(selectedCollection);runOnUiThread(()->{if(!isDestroyed()&&collectionName.isAttachedToWindow()){
            collectionName.setText(label);
            if(collection!=null)cardLink(collectionName,"Открыть коллекцию «"+collection.name+"»",()->startActivity(new Intent(this,MainActivity.class).putExtra("collectionId",collection.id).putExtra("fromBookCard",true)));
        }});});
        Long selectedType=draftTypeId;
        app.io.execute(()->{BookType type=selectedType==null?null:app.store.bookType(selectedType);runOnUiThread(()->{if(!isDestroyed()&&typeName.isAttachedToWindow()){
            typeName.setText(type==null?"Без тематики":type.name);
            ImageView typeIcon=(ImageView)((ViewGroup)typeName.getParent().getParent()).getChildAt(0);
            typeIcon.setImageDrawable(new Ui.Symbol(type==null?"tag":type.icon,type==null?Ui.MUTED:Ui.GREEN));
        }});});
        if(draftSeriesId!=null){Long selected=draftSeriesId;app.io.execute(()->{BookSeries series=app.store.bookSeries(selected);String label=series==null?"Вне серии":series.name;runOnUiThread(()->{if(!isDestroyed()&&seriesName.isAttachedToWindow()){
            seriesName.setText(label);
            if(series!=null)cardLink(seriesName,"Открыть "+(series.kind==BookSeries.PERIODICAL?"журнал":"серию")+" «"+series.name+"»",()->startActivity(new Intent(this,SeriesDetailActivity.class).putExtra("seriesId",series.id)));
        }});});}

        footerActions.setVisibility(View.VISIBLE);Button edit=Ui.withIcon(this,Ui.primary(this,"Редактировать",this::beginBookEdit),"edit",Color.WHITE);edit.setGravity(Gravity.CENTER);footerActions.addView(edit,new LinearLayout.LayoutParams(-1,-2));Ui.gap(footerActions,8);
        Button delete=Ui.dangerAction(this,"Удалить книгу",this::confirmDelete);delete.setGravity(Gravity.CENTER);footerActions.addView(delete,new LinearLayout.LayoutParams(-1,-2));
    }
    private void editor(){
        int restoreScroll=editMode&&editorRendered&&contentScroll!=null?contentScroll.getScrollY():0;
        shell(editing?"ВАША КОЛЛЕКЦИЯ":"ДОБАВЛЕНИЕ КНИГИ",busy?"Подождите немного":!editing?"Добавить книгу":editMode?"Редактирование":editing?"О книге":"Карточка книги");
        editorRendered=true;ScrollView readyScroll=contentScroll;if(restoreScroll>0)readyScroll.post(()->readyScroll.scrollTo(0,restoreScroll));
        TextView code=Ui.muted(this,knownIsbn.isEmpty()?"ISBN не указан":"ISBN "+knownIsbn,13);code.setGravity(Gravity.CENTER);if(editing&&busy){body.addView(code);Ui.gap(body,16);}
        if(busy){
            LinearLayout progress=Ui.column(this);progress.setGravity(Gravity.CENTER);Ui.pad(progress,28);progress.setBackground(Ui.round(Ui.TINT,this));
            progress.addView(new Ui.ShelfArt(this),new LinearLayout.LayoutParams(-1,Ui.dp(this,150)));Ui.gap(progress,20);progress.addView(new ProgressBar(this),new LinearLayout.LayoutParams(Ui.dp(this,32),Ui.dp(this,32)));Ui.gap(progress,20);
            body.addView(progress);return;
        }
        if(!editing){simpleEditor();return;}
        ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setContentDescription("Обложка книги");cover.setImageDrawable(new Ui.Symbol("book",Ui.GREEN));
        cover.setBackground(Ui.surface(this,Ui.TINT,Ui.LINE,4));cover.setClipToOutline(true);

        String codeValue=isbn;String coverPath=draftCoverPath!=null?draftCoverPath:editing?app.store.cover(codeValue).getAbsolutePath():null;
        if(coverPath!=null)app.uiCache.bindCover(cover,codeValue,new java.io.File(coverPath),Ui.dp(this,320));
        if(!editMode){bookCard(cover,codeValue);return;}
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);title=Ui.input(this,"Название книги");title.setText(draftTitle);body.addView(new Ui.CoverTitleRow(this,cover,title,this::coverActions),new LinearLayout.LayoutParams(-1,-2));
        if(notice.startsWith("Не удалось")){TextView note=Ui.muted(this,notice,14);body.addView(note);Ui.gap(body,20);}
        TextView authorLabel=Ui.text(this,"Автор",13);authorLabel.setTextColor(Ui.GREEN);body.addView(authorLabel);Ui.gap(body,6);author=Ui.input(this,"Имя автора");author.setText(draftAuthor);body.addView(author);Ui.gap(body,20);
        propertyPanel=Ui.column(this);propertyPanel.setBackground(Ui.surface(this,Color.WHITE,Ui.LINE,14));populateProperties();body.addView(propertyPanel);Ui.gap(body,20);
        if(editing){Ui.gap(footerActions,8);Button cancel=Ui.quietAction(this,"Отмена",this::cancelEdit);cancel.setGravity(Gravity.CENTER);footerActions.addView(cancel,new LinearLayout.LayoutParams(-1,-2));return;}
        if(Book.isLocalId(isbn))return;
        body.addView(Ui.quietAction(this,"Повторить поиск","refresh",()->{lookupEntry=false;lookup(null);}));Ui.gap(body,12);
        body.addView(Ui.quietAction(this,"Найти в интернете","globe",()->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(isbn+" книга"))));}
            catch(ActivityNotFoundException e){toast("На телефоне не найден браузер");}
        }));Ui.gap(body,12);
        body.addView(Ui.quietAction(this,"Заполнить по ссылке на страницу","link",this::pageDialog),new LinearLayout.LayoutParams(-1,-2));
    }
    private void simpleEditor(){
        TextView code=Ui.muted(this,knownIsbn.isEmpty()?"ISBN не указан":"ISBN "+knownIsbn,13);body.addView(code);Ui.gap(body,20);
        if(notice.contains("не найден")||notice.startsWith("Не удалось")){body.addView(Ui.muted(this,notice,14));Ui.gap(body,16);}
        body.addView(Ui.eyebrow(this,"НАЗВАНИЕ"));Ui.gap(body,8);title=Ui.input(this,"Название книги");title.setText(draftTitle);addTitleInput();Ui.gap(body,16);
        if(draftTitle.trim().isEmpty())titleSearchButton();
        body.addView(Ui.eyebrow(this,"АВТОР"));Ui.gap(body,8);author=Ui.input(this,"Имя автора");author.setText(draftAuthor);body.addView(author);Ui.gap(body,20);
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView cover=new ImageView(this);cover.setContentDescription("Обложка книги");cover.setImageDrawable(new Ui.Symbol("book",Ui.GREEN));cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setBackground(Ui.surface(this,Ui.TINT,Ui.LINE,6));
        row.addView(cover,new LinearLayout.LayoutParams(Ui.dp(this,66),Ui.dp(this,91)));
        LinearLayout words=Ui.column(this);words.setPadding(Ui.dp(this,16),0,0,0);words.addView(Ui.text(this,"Обложка",16));row.addView(words,new LinearLayout.LayoutParams(0,-2,1));body.addView(row);Ui.gap(body,18);
        if(draftCoverPath!=null){app.uiCache.bindCover(cover,isbn,new java.io.File(draftCoverPath),Ui.dp(this,320));
            body.addView(Ui.quietAction(this,"Изменить обложку","edit",this::coverActions));
        }else coverButtons();
        Ui.gap(body,18);propertyPanel=Ui.column(this);propertyPanel.setBackground(Ui.surface(this,Color.WHITE,Ui.LINE,14));populateProperties();
        body.addView(propertyPanel);Ui.gap(body,8);
        if(continuous)body.addView(Ui.textButton(this,"Пропустить книгу",()->skipFoundBook(false)));
        Ui.comfortableButtons(body);Ui.comfortableButtons(footerActions);
    }
    private void coverButtons(){
        Button find=Ui.quietAction(this,"Найти в интернете","search",this::lookupMissingCover);find.setEnabled(!draftTitle.trim().isEmpty());body.addView(find);Ui.gap(body,10);
        title.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){find.setEnabled(!s.toString().trim().isEmpty());}public void afterTextChanged(android.text.Editable e){}});
        body.addView(Ui.quietAction(this,"Сканировать обложку","document-scan",this::startCoverScan));Ui.gap(body,10);
        body.addView(Ui.quietAction(this,"Выбрать фото","image",()->{capture();pickCover.launch("image/*");}));
    }
    private void coverActions(){
        capture();android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);LinearLayout panel=Ui.column(this);panel.setPadding(Ui.dp(this,20),Ui.dp(this,18),Ui.dp(this,20),Ui.dp(this,24));panel.setBackground(Ui.surface(this,Color.WHITE,Color.WHITE,22));panel.addView(Ui.heading(this,"Обложка"));Ui.gap(panel,12);
        panel.addView(Ui.quietAction(this,"Сканировать обложку","document-scan",()->{dialog.dismiss();startCoverScan();}));Ui.gap(panel,8);
        panel.addView(Ui.quietAction(this,"Загрузить обложку","image",()->{dialog.dismiss();pickCover.launch("image/*");}));Ui.gap(panel,8);
        Button format=Ui.quietAction(this,"Обработать обложку","crop",()->{dialog.dismiss();formatCurrentCover();});String path=draftCoverPath!=null?draftCoverPath:editing?app.store.cover(isbn).getAbsolutePath():null;format.setEnabled(path!=null&&new java.io.File(path).isFile());panel.addView(format);Ui.gap(panel,8);
        panel.addView(Ui.quietAction(this,"Найти в интернете","search",()->{dialog.dismiss();lookupMissingCover();}));Ui.gap(panel,8);Button cancel=Ui.outlinedAction(this,"Отмена",dialog::dismiss);panel.addView(cancel);
        dialog.setContentView(panel);dialog.show();Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));WindowManager.LayoutParams params=window.getAttributes();params.gravity=Gravity.BOTTOM;params.width=-1;params.height=-2;params.dimAmount=.32f;window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setAttributes(params);}
    }
    private void formatCurrentCover(){String path=draftCoverPath!=null?draftCoverPath:editing?app.store.cover(isbn).getAbsolutePath():null;if(path!=null&&new java.io.File(path).isFile())previewCover(Uri.fromFile(new java.io.File(path)),true);else toast("Сначала выберите фотографию");}
    private void pageDialog(){EditText input=Ui.input(this,"https://…");input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        new android.app.AlertDialog.Builder(this).setTitle("Ссылка на книгу").setView(Ui.dialogField(this,input)).setNegativeButton("Отмена",null).setPositiveButton("Заполнить",(d,w)->{lookupEntry=false;lookup(input.getText().toString().trim());}).show();}
    private void sharePage(String text){
        if(text==null)return;java.util.regex.Matcher m=java.util.regex.Pattern.compile("https://[^\\s]+").matcher(text);if(!m.find())return;String page=m.group();
        EditText code=Ui.input(this,"ISBN книги");
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("ISBN для проверки страницы").setView(Ui.dialogField(this,code)).setNegativeButton("Отмена",null).setPositiveButton("Добавить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String normalized=Isbn.normalize(code.getText().toString());if(normalized==null){code.setError("Проверьте ISBN");return;}dialog.dismiss();isbn=Book.newLocalId();knownIsbn=normalized;addedAt=System.currentTimeMillis();lookupEntry=true;continuous=false;lookup(page);}));dialog.show();
    }
    private void save() {
        save(false);
    }

    private void save(boolean exitAfterSave) {
        if (busy || saveOperation.pending()) return;
        capture();
        if (draftTitle.trim().isEmpty()) {
            if (title != null) {
                title.setError("Укажите название");
                title.requestFocus();
            }
            return;
        }
        Book book = new Book(isbn, knownIsbn, draftTitle, draftAuthor, addedAt, readingStatus, location, readOn, kind, knownIssn, language);
        java.util.List<Long> groups = new java.util.ArrayList<>();
        for (String id : draftCollections) groups.add(Long.parseLong(id));
        boolean seriesChanged = !java.util.Objects.equals(draftSeriesId, originalSeriesId)
            || !seriesPosition.equals(originalSeriesPosition) || !issueNumber.equals(originalIssueNumber)
            || !issueDate.equals(originalIssueDate);
        BookCardRequest pending = new BookCardRequest(book, draftCoverPath, groups, draftTypeId, draftSeriesId,
            seriesPosition, issueNumber, issueDate, !editing, !draftCollections.equals(originalCollections),
            !java.util.Objects.equals(draftTypeId, originalTypeId), seriesChanged,
            readingStatus != originalReadingStatus, exitAfterSave);
        busy = true;
        notice = "Сохраняем на вашу полку…";
        ++request;
        editor();
        saveOperation.start(pending);
    }

    private void renderSave(BookCardOperation.State state) {
        if (state.request == null || isDestroyed() || isFinishing()) return;
        if (state.busy) {
            if (!busy) { busy = true; editor(); }
            return;
        }
        saveOperation.consume();
        busy = false;
        if (state.error != null) {
            lookupEntry = false;
            notice = "Не удалось сохранить книгу. Изменения остались в карточке. Попробуйте ещё раз.";
            editor();
            toast(notice);
            return;
        }
        BookCardRequest saved = state.request;
        Book book = state.saved;
        clearDraftCover();
        confirming = false;
        confirmationFlow = false;
        setResult(RESULT_OK, new Intent().putExtra("savedIsbn", book.id).putExtra("savedTitle", book.title)
            .putExtra("alreadySaved", state.duplicate).putExtra("bookAdded",saved.isNew&&!state.duplicate));
        lastIsbn = saved.book.isbn.isEmpty() ? book.id : saved.book.isbn;
        lastTitle = book.title;
        lastDuplicate = state.duplicate || !saved.isNew;
        if (saved.exitAfterSave) finish();
        else if (state.duplicate) {
            if (continuous) { isbn = null; startScan(); }
            else finish();
        } else if (!saved.isNew) {
            rememberSavedCard();
            editMode = false;
            notice = "Изменения сохранены";
            editor();
        } else if (continuous) { isbn = null; startScan(); }
        else finish();
    }

    private void rememberSavedCard() {
        originalCollections.clear();
        originalCollections.addAll(draftCollections);
        originalTypeId = draftTypeId;
        originalSeriesId = draftSeriesId;
        originalSeriesKind = draftSeriesKind;
        originalSeriesPosition = seriesPosition;
        originalIssueNumber = issueNumber;
        originalIssueDate = issueDate;
        originalReadingStatus = readingStatus;
        originalKind = kind;
        originalLanguage = language;
        originalLocation = location;
        originalReadOn = readOn;
        originalKnownIssn = knownIssn;
        originalKnownIsbn = knownIsbn;
        originalTitle = draftTitle;
        originalAuthor = draftAuthor;
    }

    private boolean hasUnsavedChanges() {
        return !draftTitle.equals(originalTitle) || !draftAuthor.equals(originalAuthor)
            || !knownIssn.equals(originalKnownIssn) || !knownIsbn.equals(originalKnownIsbn)
            || !readOn.equals(originalReadOn) || location != originalLocation
            || kind != originalKind || language != originalLanguage || readingStatus != originalReadingStatus
            || !java.util.Objects.equals(draftTypeId, originalTypeId)
            || !java.util.Objects.equals(draftSeriesId, originalSeriesId)
            || !seriesPosition.equals(originalSeriesPosition)
            || !issueNumber.equals(originalIssueNumber) || !issueDate.equals(originalIssueDate)
            || !draftCollections.equals(originalCollections) || draftCoverPath != null;
    }

    private void showExitDialog() {
        LinearLayout actions = Ui.column(this);
        actions.setPadding(Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20));
        TextView heading = Ui.heading(this, "Сохранить изменения?");
        heading.setGravity(Gravity.CENTER);
        actions.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(actions, 18);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(actions);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this).setView(scroll).create();
        boolean returnToCard = editing && editMode;
        boolean returnToMethods = !editing;
        Button saveButton = Ui.primary(this, returnToCard ? "Сохранить" : "Сохранить и выйти", () -> {
            dialog.dismiss();
            save(!returnToCard);
        });
        saveButton.setGravity(Gravity.CENTER);
        actions.addView(saveButton, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(actions, 8);
        Button discardButton = Ui.quietAction(this, returnToCard || returnToMethods ? "Не сохранять" : "Выйти без сохранения", () -> {
            dialog.dismiss();
            if (returnToCard) cancelEdit();
            else if (returnToMethods) returnToSelection();
            else { clearDraftCover(); finish(); }
        });
        discardButton.setGravity(Gravity.CENTER);
        actions.addView(discardButton, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(actions, 8);
        Button continueButton = Ui.quietAction(this, "Продолжить редактирование", dialog::dismiss);
        continueButton.setGravity(Gravity.CENTER);
        actions.addView(continueButton, new LinearLayout.LayoutParams(-1, -2));
        dialog.show();
    }

    private void leave() {
        if(coverSearch){coverSearch=false;++request;if(networkTask!=null){networkTask.cancel(true);networkTask=null;}busy=false;notice="";editor();ScrollView restored=contentScroll;restored.post(()->restored.scrollTo(0,coverSearchScroll));return;}
        if (manualEntry) { hideManualKeyboard(); returnToSelection(); return; }
        if (!editing && isbn != null && !saveOperation.pending()) {
            capture();
            if(busy){cancelAddOperation();editor();}
            if(hasUnsavedChanges())showExitDialog();
            else returnToSelection();
            return;
        }
        if (!busy && confirming) { clearDraftCover(); ++request; finish(); return; }
        if (busy) {
            new android.app.AlertDialog.Builder(this)
                .setMessage("Вернуться в библиотеку? Текущая операция может ещё выполняться.")
                .setNegativeButton("Остаться", null)
                .setPositiveButton("Вернуться", (d, w) -> { ++request; finish(); }).show();
            return;
        }
        capture();
        if (editing && editMode) {
            if (hasUnsavedChanges()) showExitDialog();
            else cancelEdit();
            return;
        }
        if (isbn != null && !draftTitle.isEmpty() && !editing) showExitDialog();
        else finish();
    }
    private void populateProperties(){
        if(propertyPanel==null)return;
        propertyPanel.removeAllViews();
        propertyPanel.addView(Ui.property(this,"Статус",readingStatus.label,Ui.INK,this::chooseStatus));Ui.divider(propertyPanel);
        Ui.PropertyRow kindRow=Ui.property(this,"Тип",kind.label,Ui.INK,this::chooseKind);kindRow.setIcon(kind.icon,Ui.GREEN);propertyPanel.addView(kindRow);Ui.divider(propertyPanel);
        Ui.PropertyRow languageRow = Ui.property(this, "Язык книги", language.label, Ui.INK, this::chooseLanguage);
        languageRow.setIcon("globe", Ui.GREEN);
        languageRow.setTag("book-language");
        propertyPanel.addView(languageRow);
        Ui.divider(propertyPanel);
        Ui.PropertyRow typeRow=Ui.property(this,"Тематика книги","Без тематики",Ui.INK,this::chooseType);propertyPanel.addView(typeRow);updateTypeRow(typeRow);Ui.divider(propertyPanel);
        Ui.PropertyRow collectionRow=Ui.property(this,"Коллекция",draftCollections.isEmpty()?"Без коллекции":"Загрузка…",Ui.INK,()->{
            capture();CollectionUi.forDraft(this,new java.util.LinkedHashSet<>(draftCollections),values->{draftCollections.clear();draftCollections.addAll(values);},this::refreshProperties);
        });propertyPanel.addView(collectionRow);Ui.divider(propertyPanel);
        java.util.Set<String> selectedCollections=new java.util.LinkedHashSet<>(draftCollections);
        app.io.execute(()->{java.util.List<String> labels=new java.util.ArrayList<>();for(BookCollection group:app.store.collections())if(selectedCollections.contains(Long.toString(group.id)))labels.add(group.name);runOnUiThread(()->{if(!isDestroyed()&&collectionRow.isAttachedToWindow())collectionRow.setValue(labels.isEmpty()?"Без коллекции":String.join(", ",labels));});});
        addSeriesProperties(propertyPanel);
        propertyPanel.addView(Ui.property(this,"Местонахождение",location.label,Ui.INK,this::chooseLocation));
        if(readingStatus==ReadingStatus.READ||!readOn.isEmpty()){Ui.divider(propertyPanel);propertyPanel.addView(Ui.property(this,"Дата прочтения",ReadingDate.label(readOn),Ui.INK,this::chooseReadDate));}
        if(editing){Ui.divider(propertyPanel);propertyPanel.addView(Ui.property(this,"ISBN",knownIsbn.isEmpty()?"Не указан":knownIsbn,Ui.INK,this::editIsbn));}
        Ui.divider(propertyPanel);propertyPanel.addView(Ui.property(this,"ISSN",knownIssn.isEmpty()?"Не указан":knownIssn,Ui.INK,this::editIssn));
    }
    private void refreshProperties(){
        if(propertyPanel!=null&&propertyPanel.isAttachedToWindow())populateProperties();
        else editor();
    }
    private void updateTypeRow(Ui.PropertyRow row){Long selected=draftTypeId;if(selected==null){row.setValue("Без тематики");row.setIcon("tag",Ui.GREEN);return;}app.io.execute(()->{BookType type=app.store.bookType(selected);runOnUiThread(()->{if(!isDestroyed()&&row.isAttachedToWindow()){row.setValue(type==null?"Без тематики":type.name);row.setIcon(type==null?"tag":type.icon,type==null?Ui.MUTED:Ui.GREEN);}});});}
    private void chooseType(){capture();BookTypeUi.choose(this,draftTypeId,id->{draftTypeId=id;refreshProperties();},()->{reopenTypePicker=true;typeEditor.launch(new Intent(this,BookTypeEditorActivity.class));});}
    private void addSeriesProperties(LinearLayout properties){
        String label=draftSeriesKind==BookSeries.PERIODICAL?"Журнал":"Серия";Ui.PropertyRow row=Ui.property(this,label,draftSeriesId==null?"Вне серии":"Загрузка…",Ui.INK,this::chooseSeries);row.setIcon(draftSeriesKind==BookSeries.PERIODICAL?"document":"library",Ui.GREEN);properties.addView(row);Ui.divider(properties);
        if(draftSeriesId!=null){Long selected=draftSeriesId;app.io.execute(()->{BookSeries series=app.store.bookSeries(selected);runOnUiThread(()->{if(!isDestroyed()&&row.isAttachedToWindow()){row.setValue(series==null?"Без серии":series.name);if(series!=null)row.setIcon(series.icon(),Ui.GREEN);}});});
            if(draftSeriesKind==BookSeries.PERIODICAL){properties.addView(Ui.property(this,"Номер выпуска",issueNumber.isEmpty()?"Не указан":issueNumber,Ui.INK,()->editTextValue("Номер выпуска","",issueNumber,value->{issueNumber=value;refreshProperties();})));Ui.divider(properties);}
            else{properties.addView(Ui.property(this,"Номер книги",seriesPosition.isEmpty()?"Не указан":seriesPosition,Ui.INK,()->editTextValue("Номер книги","",seriesPosition,value->{seriesPosition=value;refreshProperties();})));Ui.divider(properties);}
        }
    }
    private void chooseSeries(){capture();BookSeriesUi.choose(this,draftSeriesId,series->{draftSeriesId=series==null?null:series.id;draftSeriesKind=series==null?-1:series.kind;if(series==null){seriesPosition="";issueNumber="";issueDate="";}else if(series.kind==BookSeries.BOOKS){issueNumber="";issueDate="";}else seriesPosition="";refreshProperties();},()->seriesEditor.launch(new Intent(this,SeriesEditorActivity.class).putExtra("kind",draftSeriesKind==BookSeries.PERIODICAL?BookSeries.PERIODICAL:BookSeries.BOOKS)));}
    private interface TextChanged {void apply(String value);}
    private void editTextValue(String heading,String hint,String current,TextChanged changed){capture();android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);LinearLayout panel=Ui.column(this);panel.setPadding(Ui.dp(this,20),Ui.dp(this,18),Ui.dp(this,20),Ui.dp(this,24));panel.setBackground(Ui.surface(this,Color.WHITE,Color.WHITE,22));panel.addView(Ui.heading(this,heading));Ui.gap(panel,12);EditText input=Ui.input(this,hint);input.setSingleLine(true);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});input.setText(current);input.setSelection(input.length());panel.addView(input);Ui.gap(panel,14);Button save=Ui.primary(this,"Готово",()->{changed.apply(input.getText().toString().trim());dialog.dismiss();});panel.addView(save);Ui.gap(panel,8);panel.addView(Ui.quietAction(this,"Отмена",dialog::dismiss));dialog.setContentView(panel);dialog.show();android.view.Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));android.view.WindowManager.LayoutParams params=window.getAttributes();params.gravity=Gravity.BOTTOM;params.width=-1;params.height=-2;params.dimAmount=.32f;window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setAttributes(params);}input.requestFocus();}
    private void saveIssnDialogState(Bundle state){
        state.putBoolean("issnDialogOpen",issnDialogOpen);
        state.putString("pendingIssnInput",issnEditor==null?pendingIssnInput:issnEditor.getText().toString());
    }
    private void editIssn(){
        capture();
        android.app.Dialog dialog=new android.app.Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=Ui.column(this);
        panel.setPadding(Ui.dp(this,24),Ui.dp(this,18),Ui.dp(this,24),Ui.dp(this,24));
        panel.setBackground(Ui.surface(this,Color.WHITE,Color.WHITE,22));
        panel.addView(Ui.heading(this,"ISSN"));Ui.gap(panel,12);
        EditText input=Ui.input(this,"1234-5679");
        input.setContentDescription("ISSN");input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        input.setText(pendingIssnInput==null?knownIssn:pendingIssnInput);input.setSelection(input.length());panel.addView(input);Ui.gap(panel,14);
        issnEditor=input;issnDialog=dialog;issnDialogOpen=true;
        dialog.setOnDismissListener(d->{issnEditor=null;issnDialog=null;issnDialogOpen=false;pendingIssnInput=null;});
        panel.addView(Ui.quietAction(this,"Сканировать ISSN","scan",()->{
            String draft=input.getText().toString();
            dialog.setOnDismissListener(null);dialog.dismiss();
            issnEditor=null;issnDialog=null;issnDialogOpen=false;pendingIssnInput=draft;
            issnOnlyScan.launch(new Intent(this,ScanActivity.class).putExtra("identifierType","issn"));
        }));Ui.gap(panel,14);
        Button save=Ui.primary(this,"Сохранить",()->{
            String raw=input.getText().toString().trim();
            String normalized=raw.isEmpty()?"":Issn.normalize(raw);
            if(normalized==null){input.setError("Проверьте ISSN: 8 знаков и контрольная цифра");return;}
            knownIssn=normalized;dialog.dismiss();refreshProperties();
        });
        panel.addView(Ui.actionPair(this,save,Ui.quietAction(this,"Отмена",dialog::dismiss)));
        dialog.setContentView(panel);dialog.setCanceledOnTouchOutside(true);dialog.show();
        Window window=dialog.getWindow();
        if(window!=null){
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params=window.getAttributes();
            params.gravity=Gravity.BOTTOM;params.width=-1;params.height=-2;params.dimAmount=.32f;window.setAttributes(params);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        input.requestFocus();
    }
    private void editIsbn(){
        capture();android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);LinearLayout panel=Ui.column(this);panel.setPadding(Ui.dp(this,20),Ui.dp(this,18),Ui.dp(this,20),Ui.dp(this,24));panel.setBackground(Ui.surface(this,Color.WHITE,Color.WHITE,22));panel.addView(Ui.heading(this,"ISBN"));Ui.gap(panel,12);
        EditText input=Ui.input(this,"ISBN");input.setSingleLine(true);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});input.setText(pendingIsbnInput==null?knownIsbn:pendingIsbnInput);pendingIsbnInput=null;input.setSelection(input.length());panel.addView(input);Ui.gap(panel,14);
        panel.addView(Ui.quietAction(this,"Сканировать ISBN","scan",()->{pendingIsbnInput=input.getText().toString();isbnScanMode=2;dialog.dismiss();isbnOnlyScan.launch(new Intent(this,ScanActivity.class).putExtra("identifierType","isbn"));}));Ui.gap(panel,14);
        LinearLayout actions=new LinearLayout(this);Button cancel=Ui.quietAction(this,"Отмена",dialog::dismiss);cancel.setGravity(Gravity.CENTER);Button[] save={null};save[0]=Ui.primary(this,"Сохранить",()->{
            String raw=input.getText().toString().trim();if(raw.isEmpty()){knownIsbn="";dialog.dismiss();refreshProperties();return;}String normalized=Isbn.normalize(raw);if(normalized==null){input.setError("Проверьте ISBN");return;}
            input.setEnabled(false);save[0].setEnabled(false);cancel.setEnabled(false);String cardId=isbn;app.io.execute(()->{try{Book duplicate=app.store.findByIsbn(normalized);runOnUiThread(()->{if(isDestroyed())return;if(duplicate!=null&&!duplicate.id.equals(cardId)){input.setEnabled(true);save[0].setEnabled(true);cancel.setEnabled(true);input.setError("Этот ISBN уже у другой книги");return;}knownIsbn=normalized;dialog.dismiss();refreshProperties();});}catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;input.setEnabled(true);save[0].setEnabled(true);cancel.setEnabled(true);input.setError("Не удалось проверить ISBN");});}});
        });save[0].setGravity(Gravity.CENTER);actions.addView(cancel,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams saveLayout=new LinearLayout.LayoutParams(0,-2,1);saveLayout.setMarginStart(Ui.dp(this,8));actions.addView(save[0],saveLayout);panel.addView(actions);
        dialog.setContentView(panel);dialog.setCanceledOnTouchOutside(true);dialog.show();Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams params=window.getAttributes();params.gravity=Gravity.BOTTOM;params.width=-1;params.height=-2;params.dimAmount=.32f;window.setAttributes(params);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}input.requestFocus();
    }
    private void chooseIssueDate(){capture();java.util.Calendar now=java.util.Calendar.getInstance();int year=now.get(java.util.Calendar.YEAR),month=now.get(java.util.Calendar.MONTH);if(issueDate.length()>=7){year=Integer.parseInt(issueDate.substring(0,4));month=Integer.parseInt(issueDate.substring(5,7))-1;}final int startYear=year,startMonth=month;LinearLayout frame=new LinearLayout(this);frame.setPadding(Ui.dp(this,24),Ui.dp(this,8),Ui.dp(this,24),0);NumberPicker months=new NumberPicker(this);months.setMinValue(1);months.setMaxValue(12);months.setDisplayedValues(new String[]{"Январь","Февраль","Март","Апрель","Май","Июнь","Июль","Август","Сентябрь","Октябрь","Ноябрь","Декабрь"});months.setValue(startMonth+1);NumberPicker years=new NumberPicker(this);years.setMinValue(1900);years.setMaxValue(now.get(java.util.Calendar.YEAR)+1);years.setValue(startYear);frame.addView(months,new LinearLayout.LayoutParams(0,-2,1));frame.addView(years,new LinearLayout.LayoutParams(0,-2,1));new android.app.AlertDialog.Builder(this).setTitle("Дата выпуска").setView(frame).setNeutralButton("Убрать",(d,w)->{issueDate="";refreshProperties();}).setNegativeButton("Отмена",null).setPositiveButton("Готово",(d,w)->{issueDate=String.format(java.util.Locale.ROOT,"%04d-%02d",years.getValue(),months.getValue());refreshProperties();}).show();}
    private String issueLabel(){String number=issueNumber.isEmpty()?"":issueNumber.startsWith("№")?issueNumber:"№ "+issueNumber;String date=issueDate.isEmpty()?"":ReadingDate.label(issueDate);return number.isEmpty()?date:date.isEmpty()?number:number+" · "+date;}
    private void chooseReadDate(){
        capture();java.util.Calendar c=java.util.Calendar.getInstance();
        if(!readOn.isEmpty())c.set(Integer.parseInt(readOn.substring(0,4)),readOn.length()>=7?Integer.parseInt(readOn.substring(5,7))-1:0,readOn.length()==10?Integer.parseInt(readOn.substring(8)):1);
        android.app.DatePickerDialog dialog=new android.app.DatePickerDialog(this,R.style.LibraryDialog,(picker,y,m,d)->{
            readOn=String.format(java.util.Locale.ROOT,"%04d-%02d-%02d",y,m+1,d);readingStatus=ReadingSelection.statusAfterDateChange(readOn,readingStatus);refreshProperties();
        },c.get(java.util.Calendar.YEAR),c.get(java.util.Calendar.MONTH),c.get(java.util.Calendar.DAY_OF_MONTH));
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.setButton(android.content.DialogInterface.BUTTON_NEUTRAL,"Убрать дату",(d,w)->{readOn="";refreshProperties();});dialog.show();dialog.getButton(-2).setText("Отмена");
    }
    private BookKind initialKind(){
        try{return BookKind.fromId(getIntent().getIntExtra("bookKindId",BookKind.BOOK.id));}
        catch(IllegalArgumentException invalid){return BookKind.BOOK;}
    }
    private void resetKind(){kind=initialKind();originalKind=kind;}
    private void chooseKind(){
        capture();BookKind[] choices=BookKind.values();String[] labels=new String[choices.length];
        for(int i=0;i<choices.length;i++)labels[i]=choices[i].label;
        chooseOption("Тип",labels,kind.ordinal(),index->{kind=choices[index];refreshProperties();});
    }
    private void chooseLanguage() {
        BookLanguage[] choices = BookLanguage.values();
        String[] labels = new String[choices.length];
        for (int i = 0; i < choices.length; i++) labels[i] = choices[i].label;
        chooseOption("Язык книги", labels, language.ordinal(), index -> {
            language = choices[index];
            refreshProperties();
        });
    }
    private void chooseLocation(){
        capture();BookLocation[] choices={BookLocation.HOME,BookLocation.PARENTS};String[] labels={"У меня","У родителей"};int selected=location==BookLocation.PARENTS?1:0;
        chooseOption("Местонахождение",labels,selected,index->{location=choices[index];refreshProperties();});
    }
    private void chooseStatus(){
        capture();
        ReadingStatus[] choices=ReadingStatus.values();String[] labels=new String[choices.length];
        for(int i=0;i<choices.length;i++)labels[i]=choices[i].label;
        chooseOption("Статус чтения",labels,readingStatus.ordinal(),index->{
            if(busy)return;ReadingStatus chosen=choices[index];if(chosen==readingStatus)return;
            java.util.Calendar now=java.util.Calendar.getInstance();String today=String.format(java.util.Locale.ROOT,"%04d-%02d-%02d",now.get(java.util.Calendar.YEAR),now.get(java.util.Calendar.MONTH)+1,now.get(java.util.Calendar.DAY_OF_MONTH));
            String nextReadOn=ReadingSelection.dateAfterStatusChange(readingStatus,chosen,readOn,today);
            if(!editing||editMode){readingStatus=chosen;readOn=nextReadOn;refreshProperties();return;}
            busy=true;notice="Сохраняем статус…";editor();String code=isbn;int token=++request;
            app.io.execute(()->{try{app.store.setReading(code,chosen,nextReadOn);runOnUiThread(()->{if(active(token)){readingStatus=chosen;readOn=nextReadOn;busy=false;setResult(RESULT_OK);editor();}});}
            catch(Exception e){runOnUiThread(()->{if(active(token)){busy=false;editor();toast("Не удалось сохранить статус");}});}});
        });
    }
    private interface OptionChosen{void apply(int index);}
    private void chooseOption(String heading,String[] labels,int selected,OptionChosen chosen){
        android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=Ui.column(this);panel.setPadding(Ui.dp(this,20),Ui.dp(this,16),Ui.dp(this,20),Ui.dp(this,24));panel.setBackground(Ui.surface(this,Color.WHITE,Color.WHITE,22));
        panel.addView(Ui.heading(this,heading));Ui.gap(panel,12);final int[] pending={selected};
        ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.LINE));list.setDividerHeight(Ui.dp(this,1));
        BaseAdapter adapter=new BaseAdapter(){public int getCount(){return labels.length;}public Object getItem(int p){return labels[p];}public long getItemId(int p){return p;}public View getView(int p,View reuse,ViewGroup parent){CheckedTextView row=Ui.choice(AddBookActivity.this,labels[p],p==pending[0]);row.setTextSize(17);row.setMinimumHeight(Ui.dp(AddBookActivity.this,60));return row;}};
        list.setAdapter(adapter);list.setOnItemClickListener((parent,view,index,id)->{pending[0]=index;adapter.notifyDataSetChanged();});
        panel.addView(list,new LinearLayout.LayoutParams(-1,Math.min(Ui.dp(this,labels.length*61),getResources().getDisplayMetrics().heightPixels/2)));
        Ui.gap(panel,14);LinearLayout actions=new LinearLayout(this);Button cancel=Ui.quietAction(this,"Отмена",dialog::dismiss);cancel.setGravity(Gravity.CENTER);Button save=Ui.primary(this,"Сохранить",()->{dialog.dismiss();chosen.apply(pending[0]);});save.setGravity(Gravity.CENTER);actions.addView(cancel,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams saveLayout=new LinearLayout.LayoutParams(0,-2,1);saveLayout.setMarginStart(Ui.dp(this,8));actions.addView(save,saveLayout);panel.addView(actions);
        dialog.setContentView(panel);dialog.setCanceledOnTouchOutside(true);dialog.show();Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams params=window.getAttributes();params.gravity=Gravity.BOTTOM;params.width=-1;params.height=-2;params.dimAmount=.32f;window.setAttributes(params);}
    }
    private void confirmDelete(){
        new android.app.AlertDialog.Builder(this).setTitle("Удалить книгу?")
            .setMessage("«"+draftTitle+"» будет удалена из библиотеки вместе с обложкой. Это действие нельзя отменить.")
            .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(dialog,which)->{
                if(busy)return;
                busy=true;notice="Удаляем книгу…";editor();int token=++request;String code=isbn;
                app.io.execute(()->{try{app.store.delete(java.util.Collections.singleton(code));runOnUiThread(()->{if(active(token)){setResult(RESULT_OK,new Intent().putExtra("deleted",true));finish();}});}
                catch(Exception e){runOnUiThread(()->{if(active(token)){busy=false;editor();toast("Не удалось удалить книгу. Попробуйте ещё раз.");}});}});
            }).show();
    }
    private void cancelEdit(){
        language = originalLanguage;
        clearDraftCover();draftCollections.clear();draftCollections.addAll(originalCollections);draftTypeId=originalTypeId;draftSeriesId=originalSeriesId;draftSeriesKind=originalSeriesKind;seriesPosition=originalSeriesPosition;issueNumber=originalIssueNumber;issueDate=originalIssueDate;kind=originalKind;readingStatus=originalReadingStatus;location=originalLocation;readOn=originalReadOn;knownIssn=originalKnownIssn;knownIsbn=originalKnownIsbn;draftTitle=originalTitle;draftAuthor=originalAuthor;editMode=false;editor();}
    private void startCoverScan(){
        if(isbn==null||busy)return;
        capture();scanCoverBook=isbn;pendingScanUri=null;
        busy=true;notice="Готовим сканер обложки…";editor();int token=++request;
        // BASE offers cropping and rotation without document-cleaning filters changing cover artwork.
        GmsDocumentScannerOptions options=new GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(false).setPageLimit(1)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE).build();
        GmsDocumentScanning.getClient(options).getStartScanIntent(this)
            .addOnSuccessListener(this,sender->{
                if(!active(token))return;
                busy=false;notice="Наведите камеру на обложку и проверьте её границы.";editor();
                try{scanCover.launch(new IntentSenderRequest.Builder(sender).build());}
                catch(Exception e){coverScanUnavailable();}
            }).addOnFailureListener(this,error->{if(active(token))coverScanUnavailable();});
    }
    private void coverScanUnavailable(){
        scanCoverBook=null;busy=false;notice="Не удалось открыть сканер. Можно загрузить готовое фото.";editor();
        new android.app.AlertDialog.Builder(this).setTitle("Сканер пока недоступен")
            .setMessage("Для первого запуска подключитесь к интернету и проверьте обновления сервисов Google Play. Можно повторить попытку или выбрать готовое фото.")
            .setNegativeButton("Закрыть",null).setPositiveButton("Выбрать фото",(d,w)->pickCover.launch("image/*")).show();
    }
    private void previewScannedCover(Uri uri){previewCover(uri,false);}
    private void previewCover(Uri uri,boolean photo){
        if(isbn==null||busy||uri==null)return;
        capture();String target=isbn;busy=true;notice="Готовим фотографию…";editor();int token=++request;
        app.io.execute(()->{
            String path=null;
            try{path=writeCover(target,CoverImages.read(getContentResolver(),uri),false);String input=path;
                runOnUiThread(()->{if(!active(token)){deleteDraftFile(input);return;}busy=false;notice="";editor();
                    editCover.launch(new Intent(this,CoverEditActivity.class).putExtra("imagePath",input).putExtra("bookId",target));});
            }catch(Exception e){deleteDraftFile(path);runOnUiThread(()->{if(active(token)){busy=false;notice="Не удалось открыть фотографию. Выберите другое фото.";editor();}});}
        });
    }
    private void saveScannedCover(String target,byte[] image){
        if(busy||!target.equals(isbn))return;
        capture();busy=true;notice="Готовим обложку…";editor();int token=++request;
        app.io.execute(()->{try{String path=writeCover(target,image,false);runOnUiThread(()->{if(!active(token)){deleteDraftFile(path);return;}useDraftCover(path);busy=false;notice="";editor();});}
            catch(Exception e){runOnUiThread(()->{if(active(token)){busy=false;notice="Не удалось подготовить обложку.";editor();}});}});
    }
    private void importCover(Uri uri){previewCover(uri,true);}
    private void runNetwork(Runnable work){
        if(networkTask!=null)networkTask.cancel(true);
        int token=request;
        networkTask=app.network.submit(()->{
            try{work.run();}
            catch(Exception e){
                android.util.Log.e("AddBookActivity","Lookup failed",e);
                runOnUiThread(()->{if(active(token)){coverSearch=false;busy=false;notice="Не удалось выполнить поиск. Повторите попытку или заполните карточку вручную.";editor();}});
            }
        });
    }
    @Override protected void onDestroy(){if(issnDialog!=null)issnDialog.dismiss();if(networkTask!=null)networkTask.cancel(true);if(isFinishing())clearDraftCover();super.onDestroy();}
    private boolean active(int token){return !isDestroyed()&&!isFinishing()&&token==request;}
    private void toast(String text){if(!isDestroyed())Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
}
