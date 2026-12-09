package ru.homebooks.library;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Real cover controls on top of the map's non-interactive connection layer. */
final class ReadingMapView extends ViewGroup {
    private final LibraryApp app;
    private final ReadingMapCatalog catalog;
    private final ReadingMapCatalog.Route route;
    interface OpenBook { void open(String id); }
    private final OpenBook open;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<ImageView> covers=new ArrayList<>();
    private final List<FrameLayout> controls=new ArrayList<>();
    private final List<String> bookIds=new ArrayList<>();
    private final Map<String,Book> current=new HashMap<>();
    private final Map<ImageView,String> signatures=new IdentityHashMap<>();
    private ReadingMapLayout geometry;
    private float lastWidth=-1;
    private final float density;

    ReadingMapView(Context context,LibraryApp app,ReadingMapCatalog catalog,ReadingMapCatalog.Route route,OpenBook open){
        super(context);this.app=app;this.catalog=catalog;this.route=route;this.open=open;density=getResources().getDisplayMetrics().density;
        setWillNotDraw(false);setClipChildren(false);setClipToPadding(false);
        setContentDescription(route.title+". Карта чтения");
        // Build in the exact order returned by the geometry; only positions change on resize.
        updateGeometry(Math.max(280,getResources().getDisplayMetrics().widthPixels/density-16));
    }
    private void updateGeometry(float width){
        geometry=ReadingMapLayout.create(route,width);lastWidth=width;
        if(covers.isEmpty())for(ReadingMapLayout.Box box:geometry.books){
            FrameLayout control=new FrameLayout(getContext());control.setClickable(true);control.setFocusable(true);control.setSaveEnabled(false);
            ImageView cover=new ImageView(getContext());cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams image=new FrameLayout.LayoutParams(-1,-1);image.setMargins(dp(6),dp(6),dp(6),dp(6));control.addView(cover,image);
            String id=box.bookId;control.setOnClickListener(v->{if(current.containsKey(id))open.open(id);else Toast.makeText(getContext(),"Книга недоступна в библиотеке",Toast.LENGTH_SHORT).show();});
            covers.add(cover);controls.add(control);bookIds.add(id);addView(control);bind(cover,id,true);
        }
    }
    void updateBooks(Map<String,Book> books){current.clear();current.putAll(books);for(int i=0;i<covers.size();i++)bind(covers.get(i),bookIds.get(i),false);}
    void refreshCovers(){for(int i=0;i<covers.size();i++)bind(covers.get(i),bookIds.get(i),true);}
    private void bind(ImageView cover,String id,boolean force){
        Book book=current.get(id);ReadingMapCatalog.BookInfo fallback=catalog.books.get(id);
        boolean read=book!=null&&book.status==ReadingStatus.READ;
        String title=book==null?fallback.title:book.title,author=book==null?fallback.author:book.author;
        String key=id+":"+(book==null?"missing":book.status.id+":"+book.title+":"+book.author)+":"+LibraryUiCache.coverKey(id,app.store.cover(id));
        String previous=signatures.get(cover);if(!force&&key.equals(previous))return;signatures.put(cover,key);
        FrameLayout control=(FrameLayout)cover.getParent();
        GradientDrawable border=new GradientDrawable();border.setColor(Color.TRANSPARENT);border.setCornerRadius(dp(5));if(read)border.setStroke(dp(2),0xFF53305F);
        control.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22735081),border,null));
        control.setAlpha(book==null?.45f:1f);control.setContentDescription(title+(author.isEmpty()?"":". "+author)+(book==null?". Недоступна в библиотеке":read?". Прочитано":". "+book.status.label)+". Открыть карточку книги");
        if(book==null){cover.setImageDrawable(new Ui.CoverPlaceholder(getContext()));cover.setTag(null);}
        else app.uiCache.bindCover(cover,id,app.store.cover(id),dp(160));
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec);float available=Math.max(280,width/density);
        if(Math.abs(available-lastWidth)>.1)updateGeometry(available);
        for(int i=0;i<covers.size();i++){ReadingMapLayout.Box box=geometry.books.get(i);controls.get(i).measure(MeasureSpec.makeMeasureSpec(Math.round(box.w*density),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.round(box.h*density),MeasureSpec.EXACTLY));}
        setMeasuredDimension(width,Math.round(geometry.height*density));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        for(int i=0;i<covers.size();i++){ReadingMapLayout.Box box=geometry.books.get(i);int x=Math.round(box.x*density),y=Math.round(box.y*density);View child=controls.get(i);child.layout(x,y,x+child.getMeasuredWidth(),y+child.getMeasuredHeight());}
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);canvas.save();canvas.scale(density,density);paint.setColor(Ui.GREEN);paint.setStrokeWidth(1.7f);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        for(ReadingMapLayout.Line line:geometry.lines){
            paint.setPathEffect(line.support?new DashPathEffect(new float[]{4,4},0):null);canvas.drawPath(rounded(line.points),paint);
            if(line.arrow){paint.setPathEffect(null);float[] p=line.points;int n=p.length;float angle=(float)Math.atan2(p[n-1]-p[n-3],p[n-2]-p[n-4]);float x=p[n-2],y=p[n-1];Path arrow=new Path();
                arrow.moveTo(x-6*(float)Math.cos(angle-.58),y-6*(float)Math.sin(angle-.58));arrow.lineTo(x,y);arrow.lineTo(x-6*(float)Math.cos(angle+.58),y-6*(float)Math.sin(angle+.58));canvas.drawPath(arrow,paint);
            }
        }canvas.restore();
    }
    private static Path rounded(float[] p){
        Path path=new Path();path.moveTo(p[0],p[1]);
        for(int i=2;i<p.length-2;i+=2){float ax=p[i-2],ay=p[i-1],x=p[i],y=p[i+1],cx=p[i+2],cy=p[i+3];float ab=(float)Math.hypot(x-ax,y-ay),bc=(float)Math.hypot(cx-x,cy-y),r=Math.min(7,Math.min(ab/2,bc/2));
            if(ab==0||bc==0)continue;path.lineTo(x+(ax-x)*r/ab,y+(ay-y)*r/ab);path.quadTo(x,y,x+(cx-x)*r/bc,y+(cy-y)*r/bc);
        }path.lineTo(p[p.length-2],p[p.length-1]);return path;
    }
    private int dp(int value){return Ui.dp(getContext(),value);}
    ReadingMapLayout geometry(){return geometry;}
}
