package ru.homebooks.library;

import org.junit.Test;
import static org.junit.Assert.*;

public class LocalGoogleImagesTest {
    @Test public void choiceIsRestrictedToActualGoogleImagesResults() throws Exception {
        String html = "<div id=search><a href='/imgres?imgurl=https%3A%2F%2Fexample.com%2Fcover.jpg'>"
                + "<img src='https://encrypted-tbn0.gstatic.com/thumbnail' alt='Прозрачные цветы акварелью'>"
                + "Прозрачные цветы акварелью. Рисуем в технике рентген. Ирина Толчина. ISBN 9785001959694</a></div>";
        LocalGoogleImages images = LocalGoogleImages.read(html);
        assertEquals(1, images.images.size());
        assertEquals("https://example.com/cover.jpg", images.accept("{\"cover_index\":0}").address);
        assertNull(images.accept("{\"cover_index\":999}"));
        assertNull(images.accept("{\"url\":\"https://example.com/invented.jpg\"}"));
    }
}
