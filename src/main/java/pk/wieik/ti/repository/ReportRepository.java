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

/**
 * Zgłoszenia blogów i komentarzy. Status: 0 = nowe, 1 = odrzucone,
 * 2 = zamknięte, bo zgłoszona treść została usunięta (ukryta).
 */
public class ReportRepository {
    public static final int NEW = 0;
    public static final int REJECTED = 1;
    public static final int CONTENT_REMOVED = 2;

    /**
     * Zgłoszenie z danymi zgłoszonej treści, żeby panel administratora nie musiał ich doczytywać.
     * blogId jest wypełnione zawsze (dla komentarza: blog, pod którym go napisano).
     */
    public record Report(int id, int zglaszajacyId, String zglaszajacy,
                         int blogId, Integer komentarzId, String powod, String opis,
                         String dataUtworzenia, int status,
                         String blogTytul, String zgloszonaTresc,
                         int autorTresciId, String autorTresci, int autorTresciUprawnienia,
                         String autorTresciBlokadaDo, boolean trescUsunieta) {}

    private static final String SELECT_REPORTS = """
        SELECT z.id, z.zglaszajacy_id, COALESCE(uz.nazwa_wyswietlana, uz.login) AS zglaszajacy,
               b.id AS blog_id, z.komentarz_id, z.powod, z.opis, z.data_utworzenia, z.status,
               b.tytul AS blog_tytul,
               CASE WHEN z.komentarz_id IS NULL THEN b.wstep ELSE k.tresc END AS zgloszona_tresc,
               ua.id AS autor_tresci_id, COALESCE(ua.nazwa_wyswietlana, ua.login) AS autor_tresci,
               ua.uprawnienia AS autor_tresci_uprawnienia,
               CASE WHEN ua.blokada_do > datetime('now') THEN ua.blokada_do END AS autor_tresci_blokada_do,
               CASE WHEN z.komentarz_id IS NULL THEN b.status = 2
                    ELSE k.status = 0 OR b.status = 2 END AS tresc_usunieta
        FROM zgloszenia z
        JOIN uzytkownicy uz ON uz.id = z.zglaszajacy_id
        LEFT JOIN komentarze k ON k.id = z.komentarz_id
        JOIN blogi b ON b.id = COALESCE(z.blog_id, k.blog_id)
        JOIN uzytkownicy ua ON ua.id = CASE WHEN z.komentarz_id IS NULL THEN b.autor_id ELSE k.autor_id END
        """;

    private static Report map(ResultSet rs) throws SQLException {
        int commentId = rs.getInt("komentarz_id");
        Integer comment = rs.wasNull() ? null : commentId;
        return new Report(
            rs.getInt("id"), rs.getInt("zglaszajacy_id"), rs.getString("zglaszajacy"),
            rs.getInt("blog_id"), comment, rs.getString("powod"),
            rs.getString("opis") == null ? "" : rs.getString("opis"),
            rs.getString("data_utworzenia"), rs.getInt("status"),
            rs.getString("blog_tytul"), rs.getString("zgloszona_tresc"),
            rs.getInt("autor_tresci_id"), rs.getString("autor_tresci"),
            rs.getInt("autor_tresci_uprawnienia"), rs.getString("autor_tresci_blokada_do"),
            rs.getInt("tresc_usunieta") == 1
        );
    }

    /** Wszystkie zgłoszenia: najpierw nowe, w każdej grupie od najnowszych. */
    public List<Report> findAll(Integer status) throws SQLException {
        String sql = SELECT_REPORTS + (status == null ? "" : " WHERE z.status = ?")
            + " ORDER BY z.status <> 0, z.data_utworzenia DESC, z.id DESC";
        List<Report> result = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            if (status != null) ps.setInt(1, status);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) result.add(map(rs));
            }
        }
        return result;
    }

    public Optional<Report> findById(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_REPORTS + " WHERE z.id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    /** Czy ten użytkownik ma już otwarte zgłoszenie tej samej treści. */
    public boolean hasOpen(int reporterId, int blogId, Integer commentId) throws SQLException {
        String sql = commentId == null
            ? "SELECT 1 FROM zgloszenia WHERE zglaszajacy_id = ? AND status = 0 AND blog_id = ?"
            : "SELECT 1 FROM zgloszenia WHERE zglaszajacy_id = ? AND status = 0 AND komentarz_id = ?";
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, reporterId);
            ps.setInt(2, commentId == null ? blogId : commentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Zgłoszenie dotyczy bloga ALBO komentarza (tak wymaga CHECK w tabeli). */
    public int create(int reporterId, int blogId, Integer commentId, String powod, String opis)
            throws SQLException {
        String sql = "INSERT INTO zgloszenia (zglaszajacy_id, blog_id, komentarz_id, powod, opis) VALUES (?, ?, ?, ?, ?)";
        try (Connection connection = Database.getConnection()) {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setInt(1, reporterId);
                ps.setObject(2, commentId == null ? blogId : null);
                ps.setObject(3, commentId);
                ps.setString(4, powod);
                ps.setString(5, opis);
                ps.executeUpdate();
            }
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                if (!rs.next()) throw new SQLException("Brak identyfikatora nowego zgłoszenia");
                return rs.getInt(1);
            }
        }
    }

    /** Zmienia status tylko nowego zgłoszenia; false, jeśli nie było nowe. */
    public boolean close(int id, int status) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "UPDATE zgloszenia SET status = ? WHERE id = ? AND status = 0")) {
            ps.setInt(1, status);
            ps.setInt(2, id);
            return ps.executeUpdate() > 0;
        }
    }

    static void closeForComment(Connection connection, int commentId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE zgloszenia SET status = 2 WHERE status = 0 AND komentarz_id = ?")) {
            ps.setInt(1, commentId);
            ps.executeUpdate();
        }
    }

    /** Ukrycie bloga zamyka zgłoszenia bloga i wszystkich jego komentarzy. */
    static void closeForBlog(Connection connection, int blogId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("""
                UPDATE zgloszenia SET status = 2
                WHERE status = 0
                  AND (blog_id = ? OR komentarz_id IN (SELECT id FROM komentarze WHERE blog_id = ?))
                """)) {
            ps.setInt(1, blogId);
            ps.setInt(2, blogId);
            ps.executeUpdate();
        }
    }
}
