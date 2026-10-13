package ru.homebooks.library;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class BookSeriesNumberTest {
    @Test public void periodicalsSortByNumericNumberRegardlessOfDateAndKeepMissingNumbersLast(){
        BookSeries.Member ten=new BookSeries.Member("ten","","10","2001-01"),two=new BookSeries.Member("two","","2","2026-10"),missing=new BookSeries.Member("missing","","","2030-01");
        BookSeries series=new BookSeries(1,"Журнал",BookSeries.PERIODICAL,null,Arrays.asList(ten,missing,two));
        List<BookSeries.Member> sorted=new ArrayList<>(series.members);sorted.sort((a,b)->BookSeries.compareMemberNumbers(series,a,b,false));assertEquals(Arrays.asList(two,ten,missing),sorted);
        sorted.sort((a,b)->BookSeries.compareMemberNumbers(series,a,b,true));assertEquals(Arrays.asList(ten,two,missing),sorted);
        assertEquals("№ 10",BookSeries.memberLabel(series,ten));assertEquals("",BookSeries.memberLabel(series,missing));
    }
    @Test public void multipartNumbersAndSuffixesUseNaturalOrderingWithoutIntegerOverflow(){
        assertTrue(BookSeries.compareNumbers("2–3","2–10")<0);assertTrue(BookSeries.compareNumbers("12а","12б")<0);
        assertTrue(BookSeries.compareNumbers("9999999999999999999999999","10000000000000000000000000")<0);
        assertEquals(0,BookSeries.compareNumbers("№ 2","2"));
    }
    @Test public void bookSeriesUsesBookPosition(){
        BookSeries.Member two=new BookSeries.Member("two","2","10",""),ten=new BookSeries.Member("ten","10","2","");
        BookSeries series=new BookSeries(1,"Серия",BookSeries.BOOKS,null,Arrays.asList(ten,two));
        assertTrue(BookSeries.compareMemberNumbers(series,two,ten,false)<0);assertTrue(BookSeries.compareMemberNumbers(series,two,ten,true)>0);
    }
}
