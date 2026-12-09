package ru.homebooks.library;

import java.util.*;

/** Device-independent geometry in dp: at most two lanes and no sideways scrolling. */
final class ReadingMapLayout {
    static final class Box {
        final String nodeId,bookId;
        final float x,y,w,h;
        Box(String nodeId,String bookId,float x,float y,float w,float h){this.nodeId=nodeId;this.bookId=bookId;this.x=x;this.y=y;this.w=w;this.h=h;}
        float right(){return x+w;}float bottom(){return y+h;}float cx(){return x+w/2;}
    }
    static final class Line {
        final float[] points;
        final boolean arrow,support;
        Line(boolean arrow,boolean support,float... points){this.arrow=arrow;this.support=support;this.points=points;}
    }
    static final class Stage {
        final ReadingMapCatalog.Node node;
        final List<Box> books=new ArrayList<>();
        float x,y,w,h,exitY;
        Stage(ReadingMapCatalog.Node node){this.node=node;}
        float cx(){return x+w/2;}float bottom(){return y+h;}
        float input(){return y-(books.size()>1?36:14);}
        float output(){return bottom()+(books.size()>1?26:12);}
    }
    final List<Box> books=new ArrayList<>();
    final List<Line> lines=new ArrayList<>();
    final Map<String,Stage> stages=new LinkedHashMap<>();
    final float width;
    float height;
    private ReadingMapLayout(float width){this.width=width;}
    static ReadingMapLayout create(ReadingMapCatalog.Route route,float width){
        if(width<280)throw new IllegalArgumentException("Map width must be at least 280 dp");
        ReadingMapLayout result=new ReadingMapLayout(width);
        result.layered(route);
        for(Stage stage:result.stages.values())result.fan(stage,route);
        for(Box book:result.books)result.height=Math.max(result.height,book.bottom());
        result.height+=32;
        return result;
    }
    private Stage place(ReadingMapCatalog.Node node,float cx,float y,float area){
        Stage stage=new Stage(node);int columns=node.books.size();float gap=12;
        float tile=columns==1?88:Math.max(48,Math.min(76,(area-40-(columns-1)*gap)/columns));
        stage.w=columns*tile+(columns-1)*gap;stage.x=cx-stage.w/2;stage.y=y;
        float h=columns==1?122:(tile-12)*110/76+12;
        for(int i=0;i<node.books.size();i++){
            Box book=new Box(node.id,node.books.get(i),stage.x+i*(tile+gap),y,tile,h);
            stage.books.add(book);books.add(book);
        }
        stage.h=h;
        stages.put(node.id,stage);return stage;
    }
    private void layered(ReadingMapCatalog.Route route){
        Map<String,Integer> levels;
        try{levels=route.levels();}catch(org.json.JSONException e){throw new IllegalArgumentException(e);}
        Map<Integer,List<ReadingMapCatalog.Node>> ranks=new TreeMap<>();
        for(ReadingMapCatalog.Node node:route.nodes){int level=levels.get(node.id);List<ReadingMapCatalog.Node> rank=ranks.get(level);if(rank==null){rank=new ArrayList<>();ranks.put(level,rank);}rank.add(node);}
        float y=48;
        for(List<ReadingMapCatalog.Node> rank:ranks.values()){
            for(int i=0;i<rank.size();){
                int count=rank.get(i).books.size()>2?1:i+1<rank.size()&&rank.get(i+1).books.size()<=2?2:1;
                List<Stage> row=new ArrayList<>();float end=y;
                for(int j=0;j<count;j++){
                    Stage stage=place(rank.get(i+j),count==1?width/2:j==0?width/4:width*3/4,y,count==1?width-32:width/2);
                    row.add(stage);end=Math.max(end,stage.bottom());
                }
                for(Stage stage:row)stage.exitY=end+36;
                y=end+112;i+=count;
            }
        }
        // Short links stay in the gap between ranks; longer branches use a side gutter.
        Map<String,Float> rails=new LinkedHashMap<>();int leftRails=0,rightRails=0;
        for(ReadingMapCatalog.Edge edge:route.edges){
            Stage a=stages.get(edge.from),b=stages.get(edge.to);
            float sy=a.output(),ey=b.input(),mid=(a.exitY+b.y-52)/2;
            float[] direct={a.cx(),sy,a.cx(),mid,b.cx(),mid,b.cx(),ey};
            if(mid>=sy&&clear(direct))line(b.books.size()==1,edge.support(),direct);
            else{
                float[] central={a.cx(),sy,a.cx(),a.exitY,width/2,a.exitY,width/2,b.y-52,b.cx(),b.y-52,b.cx(),ey};
                if(clear(central))line(b.books.size()==1,edge.support(),central);
                else{
                    // Incoming paths to the same destination can share a rail; unrelated paths stay separate.
                    Float rail=rails.get(b.node.id);
                    // A narrow screen has only three safe gutter tracks; reuse them before reaching covers.
                    if(rail==null){boolean left=b.cx()<width/2||(b.cx()==width/2&&a.cx()<width/2);rail=left?6f+Math.min(leftRails++,2)*3:width-6-Math.min(rightRails++,2)*3;rails.put(b.node.id,rail);}
                    line(b.books.size()==1,edge.support(),a.cx(),sy,a.cx(),a.exitY,rail,a.exitY,rail,b.y-52,b.cx(),b.y-52,b.cx(),ey);
                }
            }
        }
    }
    private void fan(Stage stage,ReadingMapCatalog.Route route){
        if(stage.books.size()<2)return;
        boolean incoming=false,outgoing=false,support=true;
        for(ReadingMapCatalog.Edge e:route.edges){if(e.to.equals(stage.node.id)){incoming=true;support&=e.support();}if(e.from.equals(stage.node.id))outgoing=true;}
        for(Box book:stage.books){
            if(incoming)line(true,support,stage.cx(),stage.input(),book.cx(),stage.input(),book.cx(),book.y-14);
            if(outgoing)line(false,false,book.cx(),book.bottom()+12,book.cx(),stage.output(),stage.cx(),stage.output());
        }
    }
    private void line(boolean arrow,boolean support,float... p){
        List<Float> unique=new ArrayList<>();
        for(int i=0;i<p.length;i+=2)if(unique.isEmpty()||p[i]!=unique.get(unique.size()-2)||p[i+1]!=unique.get(unique.size()-1)){unique.add(p[i]);unique.add(p[i+1]);}
        if(unique.size()<4)return;float[] out=new float[unique.size()];for(int i=0;i<out.length;i++)out[i]=unique.get(i);lines.add(new Line(arrow,support,out));
    }
    private boolean clear(float[] points){
        for(int i=2;i<points.length;i+=2){float ax=points[i-2],ay=points[i-1],bx=points[i],by=points[i+1];
            for(Box book:books){float l=book.x-3,r=book.right()+3,t=book.y-3,b=book.bottom()+3;
                if(Math.abs(ax-bx)<.01&&ax>l&&ax<r&&Math.max(ay,by)>t&&Math.min(ay,by)<b)return false;
                if(Math.abs(ay-by)<.01&&ay>t&&ay<b&&Math.max(ax,bx)>l&&Math.min(ax,bx)<r)return false;
            }
        }return true;
    }
}
