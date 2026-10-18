package ru.homebooks.library;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;

public class LocalGoogleBookSearchTest {
    @Test public void givesModelSearchTextWithoutBookSiteParsing() throws Exception {
        String html = "<script>fake author</script><nav>Settings</nav><div id=search>"
                + "<h3>Прозрачные цветы акварелью. Рисуем в технике «рентген»</h3>"
                + "<p>ISBN 978-5-00195-969-4. Автор: Ирина Толчина. Купить книгу.</p></div>";
        String text = LocalGoogleBookSearch.visibleResults(html);
        assertTrue(text.contains("Ирина Толчина"));
        assertFalse(text.contains("fake author"));
        assertFalse(text.contains("Settings"));
        assertTrue(text.contains("ЗАГОЛОВОК РЕЗУЛЬТАТА: Прозрачные цветы"));
        assertTrue(LocalGoogleBookSearch.prompt("9785001959694", text).contains("ISBN 9785001959694"));
        BookLookup.Result result = LocalGoogleBookSearch.extract("{\"title\":\"Прозрачные цветы акварелью. Рисуем в технике «рентген»\",\"author\":\"Ирина Толчина\"}", text);
        assertEquals("Ирина Толчина", result.author);
        assertNull(result.cover);
    }

    @Test public void mobileGoogleHeadingsKeepTheirLabelsAndWordSpacing() throws Exception {
        String html = "<div id=main><div role=heading aria-level=3><span>Как рисовать акрилом быстро, свободно и смело</span></div>"
                + "<div><span>Автор:</span><span>Марк Нельсон</span></div><div>ISBN 9785001466673. Книга, 144 страницы.</div></div>";
        String text = LocalGoogleBookSearch.visibleResults(html);
        assertTrue(text.contains("ЗАГОЛОВОК РЕЗУЛЬТАТА: Как рисовать акрилом"));
        assertTrue(text.contains("Автор: Марк Нельсон"));
    }

    @Test(expected = IOException.class) public void doesNotParseGoogleVerificationAsBookData() throws Exception {
        LocalGoogleBookSearch.visibleResults("<form action='/sorry/index'><p>Verify that you are human.</p></form>");
    }

    @Test(expected = IOException.class) public void rejectsInventedAuthor() throws Exception {
        LocalGoogleBookSearch.extract("{\"title\":\"Прозрачные цветы акварелью\",\"author\":\"Другой автор\"}",
                "Прозрачные цветы акварелью. Ирина Толчина. ISBN 9785001959694");
    }

    @Test(expected = IOException.class) public void descriptionCannotBecomeTheBookTitle() throws Exception {
        LocalGoogleBookSearch.extract("{\"title\":\"Книга о ботанических иллюстрациях\",\"author\":\"Ирина Толчина\"}",
                "\nЗАГОЛОВОК РЕЗУЛЬТАТА: Прозрачные цветы акварелью\nОПИСАНИЕ: Книга о ботанических иллюстрациях. Автор Ирина Толчина.");
    }
}
