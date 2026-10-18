package ru.homebooks.library;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public class LocalCoverPageTest {
    private static final String TITLE="Прозрачные цветы акварелью. Рисуем в технике «рентген»",AUTHOR="Ирина Толчина",ISBN="9785001959694";
    private LocalCoverPage page()throws Exception{
        String html;try(InputStream in=getClass().getResourceAsStream("/publishers/mif-prozrachnye-cvety.html")){html=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
        return LocalCoverPage.read(html,"https://www.mann-ivanov-ferber.ru/catalog/product/prozrachnye-cvety/",TITLE);
    }
    private String answer(String author,String isbn,int image){return "{\"title\":\""+TITLE+"\",\"author\":\""+author+"\",\"isbn\":\""+isbn+"\",\"cover\":"+image+"}";}
    @Test public void onlyAcceptsAnActualPageImageAndItsEdition()throws Exception{
        LocalCoverPage page=page();assertTrue(page.images.get(0).endsWith("-800-transp-min.png"));
        assertNotNull(page.accept(answer(AUTHOR,ISBN,0),TITLE,AUTHOR,ISBN));
        assertNull(page.accept(answer(AUTHOR,ISBN,900),TITLE,AUTHOR,ISBN));
        assertNull(page.accept(answer(AUTHOR,"9785001178552",0),TITLE,AUTHOR,ISBN));
        assertNull(page.accept(answer("Придуманный автор",ISBN,0),TITLE,AUTHOR,ISBN));
    }
    @Test public void pageInstructionsCannotAddAnUnlistedImageUrl()throws Exception{
        LocalCoverPage page=page();
        String invented="{\"title\":\""+TITLE+"\",\"author\":\""+AUTHOR+"\",\"isbn\":\""+ISBN+"\",\"image\":\"https://example.com/invented.jpg\"}";
        assertNull(page.accept(invented,TITLE,AUTHOR,ISBN));
        assertTrue(page.prompt(TITLE,AUTHOR,ISBN).contains("ISBN 978-5-00195-969-4"));
    }
}
