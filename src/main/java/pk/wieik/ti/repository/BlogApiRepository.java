package pk.wieik.ti.repository;

import com.google.gson.Gson;
import pk.wieik.ti.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Operacje bazy danych używane przez REST API blogów. */
public class BlogApiRepository {
    public record Blog(int id, int autorId, String autor, String autorNazwa,
                       String tytul, String wstep, String tresc, int status,
                       String dataUtworzenia, String dataPublikacji, String dataAktualizacji,
                       List<String> tagi, int liczbaKomentarzy, Long wersjaOkladki) {}

    public record BlogInput(String tytul, String wstep, String tresc, int status, List<String> tagi) {}

    public record BlogFilter(String fraza, String tytul, String tag, Integer tagId, Integer autorId,
                             String dataOd, String dataDo, String sortuj, boolean malejaco,
                             int strona, int liczba) {}

    private static final Gson GSON = new Gson();

    private static final Map<String, String> SORT_COLUMNS = Map.of(
        "dataPublikacji", "b.data_publikacji",
        "tytul", "b.tytul COLLATE NOCASE",
        "liczbaKomentarzy", "liczba_komentarzy",
        "autor", "autor_nazwa COLLATE NOCASE"
    );

    private static final String SELECT_BLOGS = """
        SELECT b.id, b.autor_id, u.login AS autor,
               COALESCE(u.nazwa_wyswietlana, u.login) AS autor_nazwa,
               b.tytul, b.wstep, b.tresc, b.status,
               b.data_utworzenia, b.data_publikacji, b.data_aktualizacji,
               (SELECT json_group_array(t.nazwa ORDER BY t.nazwa)
                  FROM blogi_tagi bt JOIN tagi t ON t.id = bt.tag_id
                 WHERE bt.blog_id = b.id) AS tagi,
               (SELECT COUNT(*) FROM komentarze k
                 WHERE k.blog_id = b.id AND k.status = 1) AS liczba_komentarzy,
               (SELECT o.wersja FROM okladki o WHERE o.blog_id = b.id) AS wersja_okladki
        FROM blogi b
        JOIN uzytkownicy u ON u.id = b.autor_id
        """;

    public static boolean isSortColumn(String name) {
        return SORT_COLUMNS.containsKey(name);
    }

    private static Blog map(ResultSet rs) throws SQLException {
        return new Blog(
            rs.getInt("id"), rs.getInt("autor_id"),
            rs.getString("autor"), rs.getString("autor_nazwa"),
            rs.getString("tytul"), rs.getString("wstep"), rs.getString("tresc"),
            rs.getInt("status"),
            rs.getString("data_utworzenia"), rs.getString("data_publikacji"),
            rs.getString("data_aktualizacji"),
            List.of(GSON.fromJson(rs.getString("tagi"), String[].class)),
            rs.getInt("liczba_komentarzy"),
            rs.getObject("wersja_okladki") == null ? null : rs.getLong("wersja_okladki")
        );
    }

    static String like(String text) {
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static String where(BlogFilter filter, List<Object> params) {
        StringBuilder sql = new StringBuilder(" WHERE b.status = 1");
        if (filter.fraza() != null) {
            sql.append(" AND (b.tytul LIKE ? ESCAPE '\\' OR b.wstep LIKE ? ESCAPE '\\'")
               .append(" OR b.tresc LIKE ? ESCAPE '\\')");
            String pattern = like(filter.fraza());
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        if (filter.tytul() != null) {
            sql.append(" AND b.tytul LIKE ? ESCAPE '\\'");
            params.add(like(filter.tytul()));
        }
        if (filter.tag() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM blogi_tagi bt JOIN tagi t ON t.id = bt.tag_id")
               .append(" WHERE bt.blog_id = b.id AND t.nazwa = ?)");
            params.add(filter.tag());
        }
        if (filter.tagId() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM blogi_tagi bt WHERE bt.blog_id = b.id AND bt.tag_id = ?)");
            params.add(filter.tagId());
        }
        if (filter.autorId() != null) {
            sql.append(" AND b.autor_id = ?");
            params.add(filter.autorId());
        }
        if (filter.dataOd() != null) {
            sql.append(" AND date(b.data_publikacji) >= ?");
            params.add(filter.dataOd());
        }
        if (filter.dataDo() != null) {
            sql.append(" AND date(b.data_publikacji) <= ?");
            params.add(filter.dataDo());
        }
        return sql.toString();
    }

    static void bindAll(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            ps.setObject(i + 1, params.get(i));
        }
    }

    public Page<Blog> findPublished(BlogFilter filter) throws SQLException {
        List<Object> params = new ArrayList<>();
        String where = where(filter, params);
        String direction = filter.malejaco() ? " DESC" : " ASC";
        String sql = SELECT_BLOGS + where
            + " ORDER BY " + SORT_COLUMNS.get(filter.sortuj()) + direction + ", b.id" + direction
            + " LIMIT ? OFFSET ?";

        List<Blog> result = new ArrayList<>();
        int total;
        try (Connection connection = Database.getConnection()) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT COUNT(*) FROM blogi b JOIN uzytkownicy u ON u.id = b.autor_id" + where)) {
                bindAll(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getInt(1) : 0;
                }
            }
            params.add(filter.liczba());
            params.add((filter.strona() - 1) * filter.liczba());
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                bindAll(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) result.add(map(rs));
                }
            }
        }
        return new Page<>(result, total);
    }

    public Optional<Blog> findById(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_BLOGS + " WHERE b.id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    private static List<Integer> tagIds(Connection connection, List<String> names) throws SQLException {
        List<Integer> ids = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("SELECT id FROM tagi WHERE nazwa = ?")) {
            for (String name : names) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("Nieznany tag: " + name);
                    if (!ids.contains(rs.getInt(1))) ids.add(rs.getInt(1));
                }
            }
        }
        return ids;
    }

    private static void saveTags(Connection connection, int blogId, List<Integer> tagIds)
            throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement("DELETE FROM blogi_tagi WHERE blog_id = ?")) {
            delete.setInt(1, blogId);
            delete.executeUpdate();
        }
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO blogi_tagi (blog_id, tag_id) VALUES (?, ?)")) {
            for (int tagId : tagIds) {
                insert.setInt(1, blogId);
                insert.setInt(2, tagId);
                insert.executeUpdate();
            }
        }
    }

    public int create(int autorId, BlogInput blog) throws SQLException {
        String sql = """
            INSERT INTO blogi (autor_id, tytul, wstep, tresc, status, data_publikacji)
            VALUES (?, ?, ?, ?, ?, CASE WHEN ? = 1 THEN CURRENT_TIMESTAMP END)
            """;
        try (Connection connection = Database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                List<Integer> tags = tagIds(connection, blog.tagi());
                int id;
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    ps.setInt(1, autorId);
                    ps.setString(2, blog.tytul());
                    ps.setString(3, blog.wstep());
                    ps.setString(4, blog.tresc());
                    ps.setInt(5, blog.status());
                    ps.setInt(6, blog.status());
                    ps.executeUpdate();
                }
                // Funkcja last_insert_rowid() musi być wywołana na TYM SAMYM połączeniu.
                try (Statement st = connection.createStatement();
                     ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                    if (!rs.next()) throw new SQLException("Brak identyfikatora nowego bloga");
                    id = rs.getInt(1);
                }
                saveTags(connection, id, tags);
                connection.commit();
                return id;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    /**
     * Moderacja: ukrywa blog (status 2) i zamyka zgłoszenia bloga oraz jego komentarzy.
     * Bloga nie kasujemy, żeby historia zgłoszeń zachowała zgłoszoną treść.
     */
    public boolean hide(int id) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int changed;
                try (PreparedStatement ps = connection.prepareStatement("UPDATE blogi SET status = 2 WHERE id = ?")) {
                    ps.setInt(1, id);
                    changed = ps.executeUpdate();
                }
                ReportRepository.closeForBlog(connection, id);
                connection.commit();
                return changed > 0;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public boolean update(int id, BlogInput blog) throws SQLException {
        String sql = """
            UPDATE blogi
            SET tytul = ?, wstep = ?, tresc = ?, status = ?,
                data_publikacji = COALESCE(data_publikacji, CASE WHEN ? = 1 THEN CURRENT_TIMESTAMP END),
                data_aktualizacji = CURRENT_TIMESTAMP
            WHERE id = ?
            """;
        try (Connection connection = Database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                List<Integer> tags = tagIds(connection, blog.tagi());
                int changed;
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    ps.setString(1, blog.tytul());
                    ps.setString(2, blog.wstep());
                    ps.setString(3, blog.tresc());
                    ps.setInt(4, blog.status());
                    ps.setInt(5, blog.status());
                    ps.setInt(6, id);
                    changed = ps.executeUpdate();
                }
                if (changed > 0) saveTags(connection, id, tags);
                connection.commit();
                return changed > 0;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}
