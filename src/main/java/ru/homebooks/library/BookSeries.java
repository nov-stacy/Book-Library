package ru.homebooks.library;

import java.util.*;

final class BookSeries {
    static final int BOOKS=0, PERIODICAL=1;
    final long id;
    final String name;
    final int kind;
    final Integer totalParts;
    final List<Member> members;

    BookSeries(long id,String name,int kind,Integer totalParts,List<Member> members){
        if(kind!=BOOKS&&kind!=PERIODICAL)throw new IllegalArgumentException("Invalid series kind");
        this.id=id;this.name=name;this.kind=kind;this.totalParts=totalParts;this.members=new ArrayList<>(members);
    }
    String kindLabel(){return kind==PERIODICAL?"Журнал":"Книжная серия";}
    String icon(){return kind==PERIODICAL?"document":"library";}
    static final class Member {
        final String bookId,position,issueNumber,issueDate;
        Member(String bookId,String position,String issueNumber,String issueDate){this.bookId=bookId;this.position=position;this.issueNumber=issueNumber;this.issueDate=issueDate;}
    }
    static String memberLabel(BookSeries series,Member member){
        if(series==null||member==null)return "";
        if(series.kind==PERIODICAL){String number=member.issueNumber.isEmpty()?"":member.issueNumber.startsWith("№")?member.issueNumber:"№ "+member.issueNumber;return number;}
        return member.position.isEmpty()?series.name:series.name+" · книга "+member.position;
    }
    static int compareMemberNumbers(BookSeries series,Member a,Member b,boolean descending){
        String left=series.kind==PERIODICAL?a.issueNumber:a.position,right=series.kind==PERIODICAL?b.issueNumber:b.position;
        if(left.isEmpty()||right.isEmpty())return left.isEmpty()?(right.isEmpty()?a.bookId.compareTo(b.bookId):1):-1;
        int result=compareNumbers(left,right);if(result==0)result=a.bookId.compareTo(b.bookId);return descending?-result:result;
    }
    static int compareNumbers(String left,String right){
        left=left.replaceFirst("^№\\s*","").toLowerCase(Locale.ROOT);right=right.replaceFirst("^№\\s*","").toLowerCase(Locale.ROOT);
        int a=0,b=0;while(a<left.length()&&b<right.length()){
            char ac=left.charAt(a),bc=right.charAt(b);boolean ad=ac>='0'&&ac<='9',bd=bc>='0'&&bc<='9';
            if(ad&&bd){int ae=a,be=b;while(ae<left.length()&&left.charAt(ae)>='0'&&left.charAt(ae)<='9')ae++;while(be<right.length()&&right.charAt(be)>='0'&&right.charAt(be)<='9')be++;
                int compared=new java.math.BigInteger(left.substring(a,ae)).compareTo(new java.math.BigInteger(right.substring(b,be)));if(compared!=0)return compared;a=ae;b=be;
            }else{int compared=Character.compare(ac,bc);if(compared!=0)return compared;a++;b++;}
        }int remaining=Integer.compare(left.length()-a,right.length()-b);return remaining!=0?remaining:left.compareTo(right);
    }
}
