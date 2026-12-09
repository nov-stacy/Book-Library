package ru.homebooks.library;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/** A draft is private to this sheet until the user applies it. */
final class BookFilterSheet {
    interface Applied { void accept(Selection selection); }
    static final class Selection {
        final Set<ReadingStatus> statuses = EnumSet.noneOf(ReadingStatus.class);
        final Set<Long> typeIds = new LinkedHashSet<>();
        final Set<BookLanguage> languages = EnumSet.noneOf(BookLanguage.class);
        boolean withoutType, withoutCover, withoutCollection;
        Selection copy() {
            Selection value = new Selection();value.statuses.addAll(statuses);value.typeIds.addAll(typeIds);
            value.languages.addAll(languages);
            value.withoutType=withoutType;value.withoutCover=withoutCover;value.withoutCollection=withoutCollection;
            return value;
        }
    }

    private static final ReadingStatus[] STATUS_ORDER = {
        ReadingStatus.READING, ReadingStatus.WANT, ReadingStatus.READ, ReadingStatus.NONE
    };
    private final Activity activity;
    private final Dialog dialog;
    private final Selection pending;
    private final List<BookType> types;
    private final boolean showTypes;
    private final ExecutorService executor;
    private final Applied applied;
    private final List<Book> books;
    private final Map<String,BookType> assignments;
    private final Map<String,BookSeries> series;
    private final Map<String,BookSeries.Member> memberships;
    private final Set<String> covered, collected;
    private final BookKind kind;
    private final Long fixedType;
    private final String search;
    private final LinearLayout statusBody, typeBody, languageBody;
    private final GroupHeader statusHeader, typeHeader, languageHeader;
    private final Button apply;
    private final TextView statusSelectionCount, typeSelectionCount, languageSelectionCount;
    private final Map<ReadingStatus,CheckBox> statusChecks = new EnumMap<>(ReadingStatus.class);
    private final Map<Long,CheckBox> typeChecks = new LinkedHashMap<>();
    private final Map<BookLanguage, CheckBox> languageChecks = new EnumMap<>(BookLanguage.class);
    private final CheckBox noType, noCover, noCollection;
    private boolean updating, dismissed;
    private int countRequest;
    private Future<?> countTask;
    private BookListIndex index;

    BookFilterSheet(Activity activity, Selection selection, List<BookType> types,
                    boolean showTypes, boolean showWithoutCollection,
                    List<Book> books, Map<String,BookType> assignments, Map<String,BookSeries> series,
                    Map<String,BookSeries.Member> memberships, Set<String> covered,
                    Set<String> collected, BookKind kind, Long fixedType, String search,
                    ExecutorService executor, Applied applied) {
        this.activity=activity;this.pending=selection.copy();this.types=new ArrayList<>(types);
        this.showTypes=showTypes;this.books=new ArrayList<>(books);this.assignments=new HashMap<>(assignments);
        this.series=new HashMap<>(series);this.memberships=new HashMap<>(memberships);
        this.covered=new HashSet<>(covered);this.collected=new HashSet<>(collected);
        this.kind=kind;this.fixedType=fixedType;this.search=search;this.executor=executor;this.applied=applied;
        dialog=new Dialog(activity);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=new LinearLayout(activity) {
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                int maximum=(int)(getResources().getDisplayMetrics().heightPixels*.9f);
                int allowed=MeasureSpec.getMode(heightSpec)==MeasureSpec.UNSPECIFIED?maximum
                    :Math.min(maximum,MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(allowed,MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(activity,16),Ui.dp(activity,9),Ui.dp(activity,16),Ui.dp(activity,20));
        panel.setBackground(Ui.surface(activity,Ui.PAPER,Ui.PAPER,22));
        View handle=new View(activity);handle.setBackground(Ui.round(Ui.LINE,activity));
        LinearLayout.LayoutParams handleLayout=new LinearLayout.LayoutParams(Ui.dp(activity,36),Ui.dp(activity,4));
        handleLayout.gravity=Gravity.CENTER_HORIZONTAL;handleLayout.bottomMargin=Ui.dp(activity,17);panel.addView(handle,handleLayout);
        LinearLayout heading=new LinearLayout(activity);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=Ui.heading(activity,"Фильтры книг");title.setTextSize(21);title.setLineSpacing(0,1.3f);
        heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton close=Ui.iconButton(activity,"close","Закрыть фильтры",dialog::dismiss);
        close.setBackground(Ui.surface(activity,Color.WHITE,Ui.LINE,12));
        close.setPadding(Ui.dp(activity,10),Ui.dp(activity,10),Ui.dp(activity,10),Ui.dp(activity,10));
        close.setMinimumWidth(0);close.setMinimumHeight(0);
        heading.addView(close,new LinearLayout.LayoutParams(Ui.dp(activity,40),Ui.dp(activity,40)));
        panel.addView(heading);Ui.gap(panel,18);

        ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content=Ui.column(activity);scroll.addView(content);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
        statusHeader=new GroupHeader("Статус чтения","statuses");content.addView(statusHeader);
        statusBody=Ui.column(activity);statusBody.setPadding(0,Ui.dp(activity,9),0,0);content.addView(statusBody);
        statusSelectionCount=Ui.muted(activity,"",13);
        Button allStatuses=smallAction("Все статусы",()->{
            pending.statuses.addAll(EnumSet.allOf(ReadingStatus.class));update();
        });statusBody.addView(selectionRow(statusSelectionCount,allStatuses));Ui.gap(statusBody,4);
        for(ReadingStatus status:STATUS_ORDER) {
            CheckBox check=check(status.label);statusChecks.put(status,check);
            check.setOnCheckedChangeListener((button,checked)->{
                if(updating)return;if(checked)pending.statuses.add(status);else pending.statuses.remove(status);update();
            });
            addChoice(statusBody,check,status.label,status,booksForStatus(status));
        }
        groupSeparator(content);
        typeHeader=new GroupHeader("Тематики","topics");typeBody=Ui.column(activity);typeBody.setPadding(0,Ui.dp(activity,9),0,0);
        typeSelectionCount=Ui.muted(activity,"",13);
        noType=check("Без тематики");
        if(showTypes) {
            content.addView(typeHeader);content.addView(typeBody);
            Button allTypes=smallAction("Все тематики",()->{pending.typeIds.clear();pending.withoutType=false;update();});
            typeBody.addView(selectionRow(typeSelectionCount,allTypes));Ui.gap(typeBody,4);
            for(BookType type:this.types) {
                CheckBox check=check(type.name);typeChecks.put(type.id,check);
                check.setOnCheckedChangeListener((button,checked)->{
                    if(updating)return;if(checked)pending.typeIds.add(type.id);else pending.typeIds.remove(type.id);update();
                });
                addChoice(typeBody,check,type.name,null,booksForType(type.id));
            }
            noType.setOnCheckedChangeListener((button,checked)->{if(!updating){pending.withoutType=checked;update();}});
            addChoice(typeBody,noType,"Без тематики",null,booksForType(null));groupSeparator(content);
        }
        languageHeader = new GroupHeader("Язык книги", "languages");
        content.addView(languageHeader);
        languageBody = Ui.column(activity);
        languageBody.setPadding(0, Ui.dp(activity, 9), 0, 0);
        content.addView(languageBody);
        languageSelectionCount = Ui.muted(activity, "", 13);
        Button allLanguages = smallAction("Все языки", () -> {
            pending.languages.clear();
            update();
        });
        languageBody.addView(selectionRow(languageSelectionCount, allLanguages));
        Ui.gap(languageBody, 4);
        BookLanguage[] languages = BookLanguage.values();
        int[] languageCounts = new int[languages.length];
        for (Book book : this.books) {
            if (inScope(book)) languageCounts[book.language.ordinal()]++;
        }
        for (BookLanguage language : languages) {
            String label = languageFilterLabel(language);
            CheckBox check = check(label);
            languageChecks.put(language, check);
            check.setOnCheckedChangeListener((button, checked) -> {
                if (updating) return;
                if (checked) pending.languages.add(language);
                else pending.languages.remove(language);
                update();
            });
            addChoice(languageBody, check, label, null, languageCounts[language.ordinal()]);
        }
        groupSeparator(content);
        Ui.gap(content,3);content.addView(Ui.muted(activity,"Дополнительно",13));Ui.gap(content,4);
        noCover=check("Без обложки");addChoice(content,noCover,"Без обложки",null,-1);
        noCover.setOnCheckedChangeListener((button,checked)->{if(!updating){pending.withoutCover=checked;update();}});
        noCollection=check("Без коллекции");
        if(showWithoutCollection) {
            addChoice(content,noCollection,"Без коллекции",null,-1);
            noCollection.setOnCheckedChangeListener((button,checked)->{if(!updating){pending.withoutCollection=checked;update();}});
        }
        Ui.gap(panel,18);
        apply=Ui.primary(activity,"Показать книги",()->{
            if(pending.statuses.isEmpty())return;
            Selection result=pending.copy();
            if(showTypes&&result.withoutType&&result.typeIds.size()==this.types.size()){
                result.typeIds.clear();result.withoutType=false;
            }
            if (result.languages.size() == BookLanguage.values().length) result.languages.clear();
            applied.accept(result);dialog.dismiss();
        });
        apply.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{Ui.MUTED,Color.WHITE}));
        android.graphics.drawable.StateListDrawable primaryFill=new android.graphics.drawable.StateListDrawable();
        primaryFill.addState(new int[]{-android.R.attr.state_enabled},Ui.round(Ui.LINE,activity));primaryFill.addState(new int[]{},Ui.round(Ui.INK,activity));
        apply.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33735081),primaryFill,null));
        apply.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));
        panel.addView(apply,new LinearLayout.LayoutParams(-1,-2));Ui.gap(panel,8);
        Button reset=secondary("Сбросить",()->{
            pending.statuses.addAll(EnumSet.allOf(ReadingStatus.class));pending.typeIds.clear();
            pending.languages.clear();
            pending.withoutType=false;pending.withoutCover=false;pending.withoutCollection=false;update();
        });
        Button cancel=secondary("Отмена",dialog::dismiss);
        LinearLayout actions=new Ui.AdaptiveRow(activity,false);actions.addView(reset);actions.addView(cancel);
        panel.addView(actions);
        statusHeader.setOnClickListener(v->expand(statusBody.getVisibility()!=View.VISIBLE?statusBody:null));
        typeHeader.setOnClickListener(v->expand(typeBody.getVisibility()!=View.VISIBLE?typeBody:null));
        languageHeader.setOnClickListener(v -> expand(languageBody.getVisibility() != View.VISIBLE ? languageBody : null));
        expand(statusBody);
        dialog.setContentView(panel);dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(ignored->{dismissed=true;countRequest++;if(countTask!=null)countTask.cancel(true);});
        update();
    }

    private Button secondary(String label,Runnable action) {
        Button button=Ui.outlinedAction(activity,label,action);button.setGravity(Gravity.CENTER);
        button.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));button.setTextColor(Ui.INK);return button;
    }
    private final class GroupHeader extends LinearLayout {
        final TextView title,summary;final ImageView arrow;
        GroupHeader(String label,String key) {
            super(BookFilterSheet.this.activity);setTag("filter-group-"+key);setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(activity,66));setPadding(Ui.dp(activity,12),Ui.dp(activity,11),Ui.dp(activity,12),Ui.dp(activity,11));
            LinearLayout words=Ui.column(activity);title=Ui.text(activity,label,16);summary=Ui.muted(activity,"",13);
            title.setLineSpacing(0,1.4f);summary.setLineSpacing(0,1.4f);
            words.addView(title);Ui.gap(words,4);words.addView(summary);addView(words,new LinearLayout.LayoutParams(0,-2,1));
            arrow=new ImageView(activity);LinearLayout.LayoutParams iconLayout=new LinearLayout.LayoutParams(Ui.dp(activity,18),Ui.dp(activity,18));
            iconLayout.setMarginStart(Ui.dp(activity,10));addView(arrow,iconLayout);setFocusable(true);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            androidx.core.view.ViewCompat.setAccessibilityHeading(this,true);
        }
        void bind(String value,boolean expanded) {
            summary.setText(value);setContentDescription(title.getText()+". "+value+(expanded?". Свернуть":". Развернуть"));
            setBackground(new RippleDrawable(ColorStateList.valueOf(0x14735081),Ui.surface(activity,expanded?Ui.TINT:Color.WHITE,Ui.LINE,12),null));
            arrow.setImageDrawable(new Ui.Symbol("down",Ui.INK));arrow.setRotation(expanded?180:0);
        }
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);info.setClassName(Button.class.getName());
        }
    }
    private Button smallAction(String label,Runnable action) {
        Button button=secondary(label,action);button.setTextSize(13);button.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));
        button.setTextColor(Ui.INK);button.setMinWidth(0);button.setMinimumWidth(0);
        button.setBackground(new android.graphics.drawable.InsetDrawable(button.getBackground(),0,Ui.dp(activity,6),0,Ui.dp(activity,6)));
        button.setPadding(Ui.dp(activity,12),Ui.dp(activity,12),Ui.dp(activity,12),Ui.dp(activity,12));return button;
    }
    private LinearLayout selectionRow(TextView count,Button all) {
        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(count,new LinearLayout.LayoutParams(0,-2,1));row.addView(all,new LinearLayout.LayoutParams(-2,-2));return row;
    }
    private void groupSeparator(LinearLayout parent) {
        if(parent.getChildCount()>0&&parent.getChildAt(parent.getChildCount()-1) instanceof LinearLayout){
            LinearLayout body=(LinearLayout)parent.getChildAt(parent.getChildCount()-1);
            if(body.getChildCount()>0&&"filter-choice-divider".equals(body.getChildAt(body.getChildCount()-1).getTag()))body.removeViewAt(body.getChildCount()-1);
        }
        Ui.gap(parent,12);Ui.divider(parent);Ui.gap(parent,12);
    }
    private CheckBox check(String label) {
        CheckBox check=new CheckBox(activity);check.setContentDescription(label);check.setTextColor(Ui.INK);
        check.setButtonTintList(ColorStateList.valueOf(Ui.GREEN));check.setMinHeight(0);check.setMinimumHeight(0);
        check.setMinWidth(0);check.setMinimumWidth(0);check.setPadding(0,0,0,0);
        return check;
    }
    private void addChoice(LinearLayout body,CheckBox check,String label,ReadingStatus status,int count) {
        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(Ui.dp(activity,48));
        row.setPadding(Ui.dp(activity,4),Ui.dp(activity,8),Ui.dp(activity,4),Ui.dp(activity,8));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14735081),new ColorDrawable(Color.TRANSPARENT),null));
        row.addView(check,new LinearLayout.LayoutParams(Ui.dp(activity,24),Ui.dp(activity,32)));
        LinearLayout words=new LinearLayout(activity);words.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams wordsLayout=new LinearLayout.LayoutParams(0,-2,1);wordsLayout.setMarginStart(Ui.dp(activity,12));row.addView(words,wordsLayout);
        TextView name=Ui.text(activity,label,status==null?15:12);name.setLineSpacing(0,1.4f);words.addView(name,new LinearLayout.LayoutParams(-2,-2));
        if(status!=null){name.setTextColor(status.foreground);name.setBackground(Ui.surface(activity,status.background,status.background,7));name.setPadding(Ui.dp(activity,8),Ui.dp(activity,3),Ui.dp(activity,8),Ui.dp(activity,3));}
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if(count>=0){TextView quantity=Ui.muted(activity,Integer.toString(count),13);quantity.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(quantity);}
        row.setOnClickListener(v->check.toggle());row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        body.addView(row,new LinearLayout.LayoutParams(-1,-2));Ui.divider(body);body.getChildAt(body.getChildCount()-1).setTag("filter-choice-divider");
    }
    private boolean inScope(Book book) {
        BookType type=assignments.get(book.id);
        return (kind==null||book.kind==kind)&&(fixedType==null||type!=null&&type.id==fixedType);
    }
    private int booksForStatus(ReadingStatus status) {int count=0;for(Book book:books)if(inScope(book)&&book.status==status)count++;return count;}
    private int booksForType(Long id) {int count=0;for(Book book:books)if(inScope(book)){BookType type=assignments.get(book.id);if(id==null?type==null:type!=null&&type.id==id)count++;}return count;}
    private static String languageFilterLabel(BookLanguage language) {
        return language == BookLanguage.UNSPECIFIED ? "Язык не указан" : language.label;
    }
    private void expand(View body) {
        statusBody.setVisibility(body==statusBody?View.VISIBLE:View.GONE);
        typeBody.setVisibility(showTypes&&body==typeBody?View.VISIBLE:View.GONE);
        languageBody.setVisibility(body == languageBody ? View.VISIBLE : View.GONE);
        updateHeaders();
    }
    private void updateHeaders() {
        List<String> labels=new ArrayList<>();for(ReadingStatus status:STATUS_ORDER)if(pending.statuses.contains(status))labels.add(status.label);
        String statusSummary=pending.statuses.size()==ReadingStatus.values().length?"Все статусы":labels.isEmpty()?"Выберите статус":android.text.TextUtils.join(", ",labels);
        statusHeader.bind(statusSummary,statusBody.getVisibility()==View.VISIBLE);
        statusSelectionCount.setText("Выбрано: "+pending.statuses.size()+" из 4");
        labels.clear();for(BookType type:types)if(pending.typeIds.contains(type.id))labels.add(type.name);if(pending.withoutType)labels.add("Без тематики");
        typeHeader.bind(labels.isEmpty()?"Все тематики":android.text.TextUtils.join(", ",labels),typeBody.getVisibility()==View.VISIBLE);
        typeSelectionCount.setText(labels.isEmpty()?"Без ограничений":"Выбрано: "+labels.size());
        labels.clear();
        for (BookLanguage language : pending.languages) labels.add(languageFilterLabel(language));
        languageHeader.bind(labels.isEmpty() ? "Все языки" : android.text.TextUtils.join(", ", labels),
            languageBody.getVisibility() == View.VISIBLE);
        languageSelectionCount.setText(labels.isEmpty() ? "Без ограничений" : "Выбрано: " + labels.size());
    }
    private void update() {
        updating=true;
        for(Map.Entry<ReadingStatus,CheckBox> entry:statusChecks.entrySet())entry.getValue().setChecked(pending.statuses.contains(entry.getKey()));
        for(Map.Entry<Long,CheckBox> entry:typeChecks.entrySet())entry.getValue().setChecked(pending.typeIds.contains(entry.getKey()));
        for (Map.Entry<BookLanguage, CheckBox> entry : languageChecks.entrySet()) {
            entry.getValue().setChecked(pending.languages.contains(entry.getKey()));
        }
        noType.setChecked(pending.withoutType);noCover.setChecked(pending.withoutCover);noCollection.setChecked(pending.withoutCollection);
        updating=false;updateHeaders();
        int token=++countRequest;if(countTask!=null)countTask.cancel(true);
        apply.setEnabled(false);apply.setText(pending.statuses.isEmpty()?"Выберите статус":"Показать книги…");
        if(pending.statuses.isEmpty())return;
        BookListIndex.Query query=BookListIndex.Query.withStatuses(search,pending.statuses,
            fixedType==null?pending.typeIds:Collections.singleton(fixedType),pending.withoutCover,pending.withoutCollection,
            fixedType==null&&pending.withoutType,covered,collected,kind,pending.languages);
        countTask=executor.submit(()->{
            if(index==null)index=new BookListIndex(books,assignments,series,memberships);
            List<Book> result=index.filter(query,null);if(result==null)return;
            activity.runOnUiThread(()->{if(dismissed||token!=countRequest)return;apply.setText("Показать книги · "+result.size());apply.setEnabled(true);});
        });
    }
    void show() {
        dialog.show();Window window=dialog.getWindow();if(window==null)return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams params=window.getAttributes();params.gravity=Gravity.BOTTOM;params.width=-1;params.height=-2;params.dimAmount=.32f;window.setAttributes(params);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    void dismiss() { dialog.dismiss(); }
}
