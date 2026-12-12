package pk.wieik.ti.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.Page;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ApiSupport {
    public static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

    private ApiSupport() {}

    public static void json(HttpServletResponse response, int code, Object value)
            throws IOException {
        response.setStatus(code);
        response.setContentType("application/json; charset=UTF-8");
        response.getWriter().write(GSON.toJson(value));
    }

    public static void error(HttpServletResponse response, int code, String message)
            throws IOException {
        json(response, code, Map.of("blad", message));
    }

    public static void page(HttpServletResponse response, Page<?> page) throws IOException {
        response.setHeader("X-Total-Count", String.valueOf(page.lacznie()));
        json(response, 200, page.dane());
    }

    public static List<String> path(HttpServletRequest request) {
        List<String> parts = new ArrayList<>();
        String path = request.getPathInfo();
        if (path == null) return parts;
        for (String part : path.split("/")) {
            if (!part.isEmpty()) parts.add(part);
        }
        return parts;
    }

    public static int id(String segment) {
        if (!segment.matches("[1-9][0-9]*")) {
            throw new IllegalArgumentException("Identyfikator w adresie musi być liczbą dodatnią");
        }
        try {
            return Integer.parseInt(segment);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Identyfikator jest za duży");
        }
    }
}
