package ru.homebooks.library;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/** A local model selects a real Google Images result; it cannot supply an invented URL. */
final class LocalGoogleImages {
    static final class Image {
        final String address, description;
        Image(String address, String description) { this.address = address; this.description = description; }
    }
    final List<Image> images = new ArrayList<>();

    static String searchAddress(String rawIsbn) throws IOException {
        String isbn = Isbn.normalize(rawIsbn);
        if (isbn == null) throw new IllegalArgumentException("Invalid ISBN");
        return "https://www.google.com/search?hl=ru&udm=2&q=" + URLEncoder.encode(isbn, "UTF-8");
    }

    static LocalGoogleImages read(String html) throws IOException {
        LocalGoogleBookSearch.visibleResults(html);
        Document doc = Jsoup.parse(html, "https://www.google.com");
        LocalGoogleImages result = new LocalGoogleImages();
        Set<String> seen = new HashSet<>();
        Element root = doc.selectFirst("#search, #main");
        if (root == null) root = doc.body();
        for (Element element : root.select("img")) {
            String address = element.attr("src");
            if (address.isEmpty()) address = element.attr("data-src");
            if (address.startsWith("/")) address = URI.create("https://www.google.com").resolve(address).toString();
            Element card = element;
            for (int level = 0; level < 6 && card.parent() != null; level++) {
                if (!card.text().trim().isEmpty()) break;
                card = card.parent();
            }
            String description = (element.attr("alt") + " " + card.text()).trim();
            Element link = element.closest("a[href]");
            if (link != null) {
                String href = link.absUrl("href");
                int start = href.indexOf("imgurl=");
                if (start >= 0) {
                    String original = URLDecoder.decode(href.substring(start + 7).split("&", 2)[0], "UTF-8");
                    if (original.startsWith("https://")) address = original;
                }
            }
            if (description.isEmpty() || address.contains("/images/branding/") || !seen.add(address)) continue;
            if (!address.startsWith("https://") && !address.matches("(?s)data:image/(jpeg|png|webp);base64,.*")) continue;
            result.images.add(new Image(address, description.length() > 300 ? description.substring(0, 300) : description));
            if (result.images.size() == 8) break;
        }
        if (result.images.isEmpty()) throw new IOException("Google Картинки не вернул изображения обложек.");
        return result;
    }

    String prompt(String isbn, String title, String author) throws JSONException {
        JSONArray options = new JSONArray();
        for (int i = 0; i < images.size(); i++) options.put(new JSONObject().put("index", i).put("text", images.get(i).description));
        String book = title.isEmpty() ? "" : " Название: «" + title + "», автор: " + author + ".";
        return "Поиск Google Картинки по ISBN " + isbn + ". Нужна обложка книги с этим ISBN." + book + "\n"
                + "Google уже выполнил запрос по ISBN. В подписях изображений искать ISBN не нужно. "
                + "Выбери результат, в тексте которого совпадает название нужной книги. Если совпадений несколько, выбери первое. "
                + "Верни только JSON с целочисленным полем cover_index: это номер index выбранного результата. "
                + "Только если название не совпало ни с одним результатом, верни -1.\n"
                + "РЕЗУЛЬТАТЫ:\n" + options + "\n/no_think";
    }

    Image accept(String answer) throws IOException {
        try {
            int start = answer.indexOf('{'), end = answer.lastIndexOf('}');
            if (start < 0 || end < start) throw new IOException("Модель не выбрала изображение.");
            int index = new JSONObject(answer.substring(start, end + 1)).optInt("cover_index", -1);
            return index < 0 || index >= images.size() ? null : images.get(index);
        } catch (JSONException e) { throw new IOException("Модель вернула некорректный номер изображения.", e); }
    }
}
