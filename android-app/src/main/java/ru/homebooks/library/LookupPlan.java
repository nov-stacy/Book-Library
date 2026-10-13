package ru.homebooks.library;

import java.util.*;
import java.util.concurrent.TimeUnit;

/** Start preferred catalogs first; release web discovery before slow catalogs consume the budget. */
final class LookupPlan {
    private final Deque<String> ready=new ArrayDeque<>(),web=new ArrayDeque<>(),fallback=new ArrayDeque<>();
    private final long started=System.nanoTime(),webAt=started+TimeUnit.SECONDS.toNanos(1),expandAt=started+TimeUnit.SECONDS.toNanos(3);
    private final String preferred;

    LookupPlan(List<String> sources){
        Set<String> fast=new LinkedHashSet<>();
        preferred=sources.isEmpty()?"":sources.get(0);if(!preferred.isEmpty())fast.add(preferred);
        for(String source:sources){String adapter=BookSources.named(source).adapter;if(adapter.equals("openLibrary")||adapter.equals("google"))fast.add(source);}
        for(String source:sources)if(fast.contains(source))ready.addLast(source);
        for(String source:sources)if(!fast.contains(source)&&BookSources.named(source).adapter.equals("web"))web.addLast(source);
        for(String source:sources)if(!fast.contains(source)&&!BookSources.named(source).adapter.equals("web"))fallback.addLast(source);
    }
    void advance(int running){
        if(!web.isEmpty()&&((running==0&&ready.isEmpty())||System.nanoTime()>=webAt)){ready.addAll(web);web.clear();}
        if(!fallback.isEmpty()&&((running==0&&ready.isEmpty())||System.nanoTime()>=expandAt)){ready.addAll(fallback);fallback.clear();}
    }
    boolean empty(){return ready.isEmpty()&&web.isEmpty()&&fallback.isEmpty();}
    int budgetSeconds(String source){return preferred.equals(source)?7:5;}
    String next(){return ready.pollFirst();}
    void retry(String source){ready.addFirst(source);}
    long waitNanos(long deadline){long now=System.nanoTime(),release=!web.isEmpty()?webAt:!fallback.isEmpty()?expandAt:Long.MAX_VALUE;return Math.max(0,Math.min(deadline-now,release==Long.MAX_VALUE?Long.MAX_VALUE:release-now));}
}
