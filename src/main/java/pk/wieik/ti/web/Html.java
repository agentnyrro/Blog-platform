package pk.wieik.ti.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class Html {
    private Html() {}

    public static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public static void send(HttpServletResponse response, String title, String body)
            throws IOException {
        response.setContentType("text/html; charset=UTF-8");
        response.getWriter().write("""
            <!doctype html><html lang="pl"><head><meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>%s</title><style>
            body{font:16px system-ui,sans-serif;max-width:960px;margin:3rem auto;
                 padding:0 1rem;line-height:1.5;color:#17212b}
            input,button,select{font:inherit;padding:.45rem;margin:.3rem 0}
            table{width:100%%;border-collapse:collapse}
            th,td{text-align:left;border:1px solid #aaa;padding:.55rem}
            th{background:#edf3f8}.error{color:#ae1a1a}
            .menu,.filters,.pager{display:flex;flex-wrap:wrap;gap:1rem;align-items:center}
            .menu .right{margin-left:auto}.inline{display:inline}
            .meta{color:#555;font-size:.9em}.tag{margin-right:.5rem}.tresc{white-space:pre-line}
            .comment{border-left:3px solid #ccd;padding-left:.7rem;margin:.6rem 0}
            </style></head><body>%s</body></html>
            """.formatted(escape(title), body));
    }

    public static String nav(HttpServletRequest request) {
        String path = escape(request.getContextPath());
        String account = Auth.isLoggedIn(request)
            ? "Zalogowano jako <strong>" + escape(Auth.login(request)) + "</strong> "
              + "<form class='inline' method='post' action='" + path + "/wyloguj'>"
              + "<button type='submit'>Wyloguj</button></form>"
            : "<a href='" + path + "/logowanie'>Logowanie</a> "
              + "<a href='" + path + "/rejestracja'>Rejestracja</a>";
        return "<nav class='menu'><a href='" + path + "/'>Strona główna</a>"
            + "<a href='" + path + "/blogi'>Blogi</a>"
            + "<a href='" + path + "/autorzy'>Autorzy</a>"
            + "<span class='right'>" + account + "</span></nav>";
    }

    public static String param(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        return value == null ? "" : escape(value.trim());
    }

    public static String selected(HttpServletRequest request, String name, String value) {
        return value.equals(request.getParameter(name)) ? " selected" : "";
    }

    public static String withParams(HttpServletRequest request, Map<String, String> changes) {
        StringBuilder query = new StringBuilder();
        for (var entry : request.getParameterMap().entrySet()) {
            if (changes.containsKey(entry.getKey())) continue;
            for (String value : entry.getValue()) {
                if (value.isBlank()) continue;
                appendParam(query, entry.getKey(), value);
            }
        }
        changes.forEach((name, value) -> appendParam(query, name, value));
        return "?" + query;
    }

    private static void appendParam(StringBuilder query, String name, String value) {
        if (!query.isEmpty()) query.append('&');
        query.append(URLEncoder.encode(name, StandardCharsets.UTF_8)).append('=')
             .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
    }

    public static String pager(HttpServletRequest request, int page, int size, int total) {
        int pages = Math.max(1, (total + size - 1) / size);
        StringBuilder html = new StringBuilder("<p class='pager'>");
        if (page > 1) {
            html.append("<a href='").append(escape(withParams(request, Map.of("strona", String.valueOf(page - 1)))))
                .append("'>« Poprzednia</a>");
        }
        html.append("<span>Strona ").append(page).append(" z ").append(pages).append("</span>");
        if (page < pages) {
            html.append("<a href='").append(escape(withParams(request, Map.of("strona", String.valueOf(page + 1)))))
                .append("'>Następna »</a>");
        }
        return html.append("</p>").toString();
    }
}
