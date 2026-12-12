package pk.wieik.ti.repository;

import pk.wieik.ti.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class CommentRepository {
    public record Comment(int id, int blogId, Integer komentarzNadrzednyId,
                          int autorId, String autor, String autorNazwa,
                          String tresc, String dataUtworzenia) {}

    public List<Comment> findByBlog(int blogId) throws SQLException {
        String sql = """
            SELECT k.id, k.blog_id, k.komentarz_nadrzedny_id, k.autor_id,
                   u.login AS autor, COALESCE(u.nazwa_wyswietlana, u.login) AS autor_nazwa,
                   k.tresc, k.data_utworzenia
            FROM komentarze k
            JOIN uzytkownicy u ON u.id = k.autor_id
            WHERE k.blog_id = ? AND k.status = 1
            ORDER BY k.data_utworzenia, k.id
            """;
        List<Comment> result = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, blogId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int parentId = rs.getInt("komentarz_nadrzedny_id");
                    Integer parent = rs.wasNull() ? null : parentId;
                    result.add(new Comment(
                        rs.getInt("id"), rs.getInt("blog_id"), parent,
                        rs.getInt("autor_id"), rs.getString("autor"), rs.getString("autor_nazwa"),
                        rs.getString("tresc"), rs.getString("data_utworzenia")
                    ));
                }
            }
        }
        return result;
    }
}
