package pk.wieik.ti.web;

import jakarta.servlet.http.HttpServletRequest;
import pk.wieik.ti.repository.AuthorRepository;
import pk.wieik.ti.repository.AuthorRepository.AuthorFilter;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.BlogApiRepository.BlogFilter;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;

public final class Filters {
    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 100;

    private static final Set<String> BLOG_DESC_BY_DEFAULT = Set.of("dataPublikacji", "liczbaKomentarzy");
    private static final Set<String> AUTHOR_ASC_BY_DEFAULT = Set.of("nazwa");

    private Filters() {}

    public static BlogFilter blogs(HttpServletRequest request) {
        return blogs(request, null, null);
    }

    public static BlogFilter blogs(HttpServletRequest request, Integer tagId, Integer autorId) {
        String sortuj = text(request, "sortuj");
        if (sortuj == null) sortuj = "dataPublikacji";
        if (!BlogApiRepository.isSortColumn(sortuj)) {
            throw new IllegalArgumentException(
                "Parametr sortuj: dozwolone wartości to dataPublikacji, tytul, liczbaKomentarzy, autor");
        }
        String dataOd = date(request, "dataOd");
        String dataDo = date(request, "dataDo");
        if (dataOd != null && dataDo != null && dataOd.compareTo(dataDo) > 0) {
            throw new IllegalArgumentException("Parametr dataOd nie może być późniejszy niż dataDo");
        }
        return new BlogFilter(
            text(request, "fraza"), text(request, "tytul"), text(request, "tag"),
            tagId, autorId != null ? autorId : positive(request, "autor"),
            dataOd, dataDo, sortuj,
            descending(request, BLOG_DESC_BY_DEFAULT.contains(sortuj)),
            page(request), pageSize(request)
        );
    }

    public static AuthorFilter authors(HttpServletRequest request) {
        String sortuj = text(request, "sortuj");
        if (sortuj == null) sortuj = "nazwa";
        if (!AuthorRepository.isSortColumn(sortuj)) {
            throw new IllegalArgumentException(
                "Parametr sortuj: dozwolone wartości to nazwa, liczbaBlogow, liczbaObserwujacych, dataRejestracji");
        }
        String minBlogow = text(request, "minBlogow");
        Integer min = null;
        if (minBlogow != null) {
            if (!minBlogow.matches("[0-9]{1,6}")) {
                throw new IllegalArgumentException("Parametr minBlogow musi być liczbą nieujemną");
            }
            min = Integer.parseInt(minBlogow);
        }
        return new AuthorFilter(
            text(request, "nazwa"), min, sortuj,
            descending(request, !AUTHOR_ASC_BY_DEFAULT.contains(sortuj)),
            page(request), pageSize(request)
        );
    }

    private static String text(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        if (value == null || value.isBlank()) return null;
        value = value.trim();
        if (value.length() > 200) {
            throw new IllegalArgumentException("Parametr " + name + " może mieć najwyżej 200 znaków");
        }
        return value;
    }

    private static Integer positive(HttpServletRequest request, String name) {
        String value = text(request, name);
        if (value == null) return null;
        if (!value.matches("[1-9][0-9]{0,8}")) {
            throw new IllegalArgumentException("Parametr " + name + " musi być liczbą dodatnią");
        }
        return Integer.parseInt(value);
    }

    private static String date(HttpServletRequest request, String name) {
        String value = text(request, name);
        if (value == null) return null;
        try {
            return LocalDate.parse(value).toString();
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Parametr " + name + " musi mieć format RRRR-MM-DD");
        }
    }

    private static boolean descending(HttpServletRequest request, boolean byDefault) {
        String value = text(request, "kolejnosc");
        if (value == null) return byDefault;
        return switch (value) {
            case "rosnaco" -> false;
            case "malejaco" -> true;
            default -> throw new IllegalArgumentException("Parametr kolejnosc: rosnaco albo malejaco");
        };
    }

    private static int page(HttpServletRequest request) {
        Integer value = positive(request, "strona");
        return value == null ? 1 : value;
    }

    private static int pageSize(HttpServletRequest request) {
        Integer value = positive(request, "liczba");
        if (value == null) return DEFAULT_PAGE_SIZE;
        if (value > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Parametr liczba może wynosić najwyżej " + MAX_PAGE_SIZE);
        }
        return value;
    }
}
