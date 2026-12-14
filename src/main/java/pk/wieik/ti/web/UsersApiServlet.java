package pk.wieik.ti.web;

import com.google.gson.JsonObject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.AuthorRepository;
import pk.wieik.ti.repository.AuthorRepository.Author;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.ImageRepository;
import pk.wieik.ti.repository.Page;
import pk.wieik.ti.repository.UserRepository;
import pk.wieik.ti.repository.UserRepository.Account;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;

import static pk.wieik.ti.web.ApiSupport.badRequest;
import static pk.wieik.ti.web.ApiSupport.conflict;
import static pk.wieik.ti.web.ApiSupport.forbidden;
import static pk.wieik.ti.web.ApiSupport.notFound;

/**
 * GET /api/uzytkownicy, GET /api/uzytkownicy/{id}, GET /api/uzytkownicy/{id}/blogi,
 * POST /api/uzytkownicy (rejestracja), PUT/DELETE /api/uzytkownicy/{id}/blokada (administrator).
 */
@WebServlet("/api/uzytkownicy/*")
public class UsersApiServlet extends ApiServlet {
    private final AuthorRepository authors = new AuthorRepository();
    private final BlogApiRepository blogs = new BlogApiRepository();
    private final UserRepository users = new UserRepository();
    private final ImageRepository images = new ImageRepository();

    /** Data i powód blokady widzi tylko administrator. */
    private static boolean isAdmin(HttpServletRequest request) throws SQLException {
        return ApiSupport.currentUser(request).map(Account::admin).orElse(false);
    }

    private static Author visible(Author author, boolean admin) {
        return admin ? author : author.withoutBan();
    }

    @Override
    protected void get(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        boolean admin = isAdmin(request);
        if (path.isEmpty()) {
            Page<Author> page = authors.find(Filters.authors(request));
            ApiSupport.page(response, new Page<>(
                page.dane().stream().map(a -> visible(a, admin)).toList(), page.lacznie()));
            return;
        }
        if (path.size() > 2 || (path.size() == 2 && !Set.of("blogi", "awatar").contains(path.get(1)))) {
            throw noSuchPath();
        }
        int id = ApiSupport.id(path.get(0));
        Author author = authors.findById(id).orElseThrow(() -> notFound("Nie znaleziono użytkownika"));
        if (path.size() == 1) ApiSupport.json(response, 200, visible(author, admin));
        else if (path.get(1).equals("blogi")) ApiSupport.page(response, blogs.findPublished(Filters.blogs(request, null, id)));
        else ApiSupport.image(request, response,
        images.avatar(id).orElseThrow(() -> notFound("Ten użytkownik nie ma awatara")));
    }

    /** Rejestracja: {"login","haslo","nazwaWyswietlana"?} → 201 i od razu zalogowana sesja. */
    @Override
    protected void post(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (!path.isEmpty()) throw noSuchPath();
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("login", "haslo"), Set.of("nazwaWyswietlana"));
        String login = ApiSupport.text(body, "login", 1, 64);
        if (!body.get("haslo").isJsonPrimitive() || !body.get("haslo").getAsJsonPrimitive().isString()) {
            throw badRequest("Pole 'haslo' musi być tekstem");
        }
        String password = body.get("haslo").getAsString();
        String name = ApiSupport.optionalText(body, "nazwaWyswietlana", 100);

        int id;
        try {
            id = users.createUser(login, password, UserRepository.NEW_ACCOUNT_LEVEL, name);
        } catch (SQLException ex) {
            if (ex.getMessage() != null && ex.getMessage().contains("UNIQUE")) {
                throw conflict("Taki login jest już zajęty");
            }
            throw ex;
        }
        Account account = users.findAccount(id).orElseThrow(() -> new SQLException("Brak nowego konta"));
        Auth.startSession(request, account);
        response.setHeader("Location", request.getContextPath() + "/api/uzytkownicy/" + id);
        ApiSupport.json(response, 201, SessionApiServlet.me(account));
    }

    /** Nałożenie blokady: {"do":"RRRR-MM-DD","powod":"..."}; blokada trwa do początku tego dnia (UTC). */
    @Override
    protected void put(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        Account admin = ApiSupport.requireUser(request, UserRepository.ADMIN);
        Author target = banTarget(path);
        if (target.id() == admin.id() || target.uprawnienia() >= UserRepository.ADMIN) {
            throw forbidden("Nie można zablokować administratora");
        }
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("do", "powod"), Set.of());
        LocalDate until;
        try {
            until = LocalDate.parse(ApiSupport.text(body, "do", 10, 10));
        } catch (DateTimeParseException ex) {
            throw badRequest("Pole 'do' musi mieć format RRRR-MM-DD");
        }
        if (!until.isAfter(LocalDate.now(ZoneOffset.UTC))) {
            throw badRequest("Data końca blokady musi być późniejsza niż dzisiaj");
        }
        String reason = ApiSupport.text(body, "powod", 1, 200);
        users.ban(target.id(), until + " 00:00:00", reason);
        ApiSupport.json(response, 200, authors.findById(target.id()).orElseThrow());
    }

    /** Zdjęcie blokady albo (moderacja) usunięcie awatara przez administratora. */
    @Override
    protected void delete(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (path.size() == 2 && path.get(1).equals("awatar")) {
            int id = ApiSupport.id(path.get(0));
            if (authors.findById(id).isEmpty()) throw notFound("Nie znaleziono użytkownika");
            images.deleteAvatar(id);
            ApiSupport.noContent(response);
            return;
        }
        Author target = banTarget(path);
        users.unban(target.id());
        ApiSupport.json(response, 200, authors.findById(target.id()).orElseThrow());
    }

    private Author banTarget(List<String> path) throws SQLException {
        if (path.size() != 2 || !path.get(1).equals("blokada")) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        return authors.findById(id).orElseThrow(() -> notFound("Nie znaleziono użytkownika"));
    }
}
