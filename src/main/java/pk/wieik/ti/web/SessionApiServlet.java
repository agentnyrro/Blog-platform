package pk.wieik.ti.web;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.image.ImageProcessor;
import pk.wieik.ti.repository.AuthorRepository;
import pk.wieik.ti.repository.FollowRepository;
import pk.wieik.ti.repository.ImageRepository;
import pk.wieik.ti.repository.TagRepository;
import pk.wieik.ti.repository.UserRepository;
import pk.wieik.ti.repository.UserRepository.Account;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import static pk.wieik.ti.web.ApiSupport.badRequest;
import static pk.wieik.ti.web.ApiSupport.notFound;

/**
 * GET /api/ja — zalogowany użytkownik z listami obserwowanych (401, gdy nikt nie jest zalogowany).
 * PUT/DELETE /api/ja/obserwowani/{id} — obserwowanie autora.
 * PUT/DELETE /api/ja/tagi/{nazwa} — obserwowanie tagu.
 * PUT/DELETE /api/ja/awatar — własny awatar (PUT: obrazek w treści żądania, Content-Type: image/...).
 */
@WebServlet({"/api/ja", "/api/ja/*"})
public class SessionApiServlet extends ApiServlet {
    private static final FollowRepository FOLLOWS = new FollowRepository();
    private static final ImageRepository IMAGES = new ImageRepository();
    private final AuthorRepository authors = new AuthorRepository();
    private final TagRepository tags = new TagRepository();

    public record Me(int id, String login, String nazwaWyswietlana, int uprawnienia,
                     List<Integer> obserwowani, List<String> obserwowaneTagi, Long wersjaAwatara) {}

    static Me me(Account account) throws SQLException {
        return new Me(account.id(), account.login(), account.nazwaWyswietlana(), account.uprawnienia(),
                FOLLOWS.followedUsers(account.id()), FOLLOWS.followedTags(account.id()),
                IMAGES.avatarVersion(account.id()));
    }

    @Override
    protected void get(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (!path.isEmpty()) throw noSuchPath();
        Account account = ApiSupport.requireUser(request, UserRepository.READER);
        ApiSupport.json(response, 200, me(account));
    }

    @Override
    protected void put(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (path.equals(List.of("awatar"))) {
            Account account = ApiSupport.requireUser(request, UserRepository.READER);
            IMAGES.saveAvatar(account.id(), ImageProcessor.avatar(ApiSupport.readImage(request)));
            ApiSupport.json(response, 200, me(account));
            return;
        }
        change(request, response, path, true);
    }

    @Override
    protected void delete(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (path.equals(List.of("awatar"))) {
            Account account = ApiSupport.requireUser(request, UserRepository.READER);
            IMAGES.deleteAvatar(account.id());
            ApiSupport.noContent(response);
            return;
        }
        change(request, response, path, false);
    }

    /** PUT dodaje obserwację, DELETE ją usuwa; obie operacje są idempotentne i zwracają 204. */
    private void change(HttpServletRequest request, HttpServletResponse response,
                        List<String> path, boolean add) throws SQLException {
        if (path.size() != 2) throw noSuchPath();
        Account account = ApiSupport.requireUser(request, UserRepository.READER);
        switch (path.get(0)) {
            case "obserwowani" -> {
                int target = ApiSupport.id(path.get(1));
                if (target == account.id()) throw badRequest("Nie możesz obserwować samego siebie");
                if (authors.findById(target).isEmpty()) throw notFound("Nie znaleziono użytkownika");
                if (add) FOLLOWS.follow(account.id(), target);
                else FOLLOWS.unfollow(account.id(), target);
            }
            case "tagi" -> {
                int tagId = tags.findByName(path.get(1))
                        .orElseThrow(() -> notFound("Nie znaleziono tagu"))
                        .id();
                if (add) FOLLOWS.followTag(account.id(), tagId);
                else FOLLOWS.unfollowTag(account.id(), tagId);
            }
            default -> throw noSuchPath();
        }
        ApiSupport.noContent(response);
    }
}