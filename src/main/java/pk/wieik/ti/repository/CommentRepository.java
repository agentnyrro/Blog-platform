package pk.wieik.ti.repository;

import pk.wieik.ti.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class CommentRepository {
    public record Comment(int id, int blogId, Integer komentarzNadrzednyId,
                          int autorId, String autor, String autorNazwa,
                          String tresc, String dataUtworzenia) {}

    /** Dane potrzebne do sprawdzenia uprawnień i moderacji; status 0 = ukryty, 1 = widoczny. */
    public record CommentInfo(int id, int blogId, int autorId, int status, int statusBloga) {}

    private static final String SELECT_COMMENTS = """
        SELECT k.id, k.blog_id, k.komentarz_nadrzedny_id, k.autor_id,
               u.login AS autor, COALESCE(u.nazwa_wyswietlana, u.login) AS autor_nazwa,
               k.tresc, k.data_utworzenia
        FROM komentarze k
        JOIN uzytkownicy u ON u.id = k.autor_id
        """;

    private static Comment map(ResultSet rs) throws SQLException {
        int parentId = rs.getInt("komentarz_nadrzedny_id");
        Integer parent = rs.wasNull() ? null : parentId;
        return new Comment(
            rs.getInt("id"), rs.getInt("blog_id"), parent,
            rs.getInt("autor_id"), rs.getString("autor"), rs.getString("autor_nazwa"),
            rs.getString("tresc"), rs.getString("data_utworzenia")
        );
    }

    /** Widoczne komentarze bloga, od najstarszych. */
    public List<Comment> findByBlog(int blogId) throws SQLException {
        List<Comment> result = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 SELECT_COMMENTS + " WHERE k.blog_id = ? AND k.status = 1 ORDER BY k.data_utworzenia, k.id")) {
            ps.setInt(1, blogId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) result.add(map(rs));
            }
        }
        return result;
    }

    public Optional<Comment> findVisible(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_COMMENTS + " WHERE k.id = ? AND k.status = 1")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public Optional<CommentInfo> findInfo(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement("""
                 SELECT k.id, k.blog_id, k.autor_id, k.status, b.status AS status_bloga
                 FROM komentarze k JOIN blogi b ON b.id = k.blog_id
                 WHERE k.id = ?
                 """)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new CommentInfo(rs.getInt("id"), rs.getInt("blog_id"),
                    rs.getInt("autor_id"), rs.getInt("status"), rs.getInt("status_bloga")));
            }
        }
    }

    /** Zwraca identyfikator nowego komentarza. */
    public int create(int blogId, int autorId, Integer parentId, String tresc) throws SQLException {
        String sql = "INSERT INTO komentarze (blog_id, autor_id, komentarz_nadrzedny_id, tresc) VALUES (?, ?, ?, ?)";
        try (Connection connection = Database.getConnection()) {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setInt(1, blogId);
                ps.setInt(2, autorId);
                ps.setObject(3, parentId);
                ps.setString(4, tresc);
                ps.executeUpdate();
            }
            // last_insert_rowid() działa tylko na tym samym połączeniu
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                if (!rs.next()) throw new SQLException("Brak identyfikatora nowego komentarza");
                return rs.getInt(1);
            }
        }
    }

    /**
     * Ukrywa komentarz (status 0) i zamyka dotyczące go zgłoszenia jako "treść usunięta".
     * Komentarza nie kasujemy, żeby historia zgłoszeń zachowała zgłoszoną treść.
     */
    public boolean hide(int id) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int changed;
                try (PreparedStatement ps = connection.prepareStatement(
                        "UPDATE komentarze SET status = 0 WHERE id = ?")) {
                    ps.setInt(1, id);
                    changed = ps.executeUpdate();
                }
                ReportRepository.closeForComment(connection, id);
                connection.commit();
                return changed > 0;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}
