package pk.wieik.ti.repository;

import pk.wieik.ti.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class AuthorRepository {
    /**
     * Profil autora. blokadaDo i powodBlokady są wypełnione tylko przy trwającej blokadzie;
     * API pokazuje je wyłącznie administratorowi (patrz {@link #withoutBan()}).
     */
    public record Author(int id, String login, String nazwaWyswietlana, String opis,
                         String dataRejestracji, int liczbaBlogow,
                         int liczbaObserwujacych, int liczbaObserwowanych,
                         int uprawnienia, String blokadaDo, String powodBlokady,
                         Long wersjaAwatara) {
        public Author withoutBan() {
            return new Author(id, login, nazwaWyswietlana, opis, dataRejestracji, liczbaBlogow,
                    liczbaObserwujacych, liczbaObserwowanych, uprawnienia, null, null, wersjaAwatara);
        }
    }

    public record AuthorFilter(String nazwa, Integer minBlogow, String sortuj, boolean malejaco,
                               int strona, int liczba) {}

    private static final Map<String, String> SORT_COLUMNS = Map.of(
        "nazwa", "nazwa_wyswietlana COLLATE NOCASE",
        "liczbaBlogow", "liczba_blogow",
        "liczbaObserwujacych", "liczba_obserwujacych",
        "dataRejestracji", "data_rejestracji"
    );

    private static final String SELECT_AUTHORS = """
        SELECT * FROM (
            SELECT u.id, u.login, COALESCE(u.nazwa_wyswietlana, u.login) AS nazwa_wyswietlana,
                   u.opis, u.data_rejestracji,
                   (SELECT COUNT(*) FROM blogi b
                     WHERE b.autor_id = u.id AND b.status = 1) AS liczba_blogow,
                   (SELECT COUNT(*) FROM obserwowani o
                     WHERE o.obserwowany_id = u.id) AS liczba_obserwujacych,
                   (SELECT COUNT(*) FROM obserwowani o
                     WHERE o.obserwujacy_id = u.id) AS liczba_obserwowanych,
                   u.uprawnienia,
                   CASE WHEN u.blokada_do > datetime('now') THEN u.blokada_do END AS blokada_do,
                   CASE WHEN u.blokada_do > datetime('now') THEN u.powod_blokady END AS powod_blokady,
                   (SELECT aw.wersja FROM awatary aw WHERE aw.uzytkownik_id = u.id) AS wersja_awatara
            FROM uzytkownicy u
        ) a
        """;

    public static boolean isSortColumn(String name) {
        return SORT_COLUMNS.containsKey(name);
    }

    private static Author map(ResultSet rs) throws SQLException {
        return new Author(
            rs.getInt("id"), rs.getString("login"), rs.getString("nazwa_wyswietlana"),
            rs.getString("opis"), rs.getString("data_rejestracji"),
            rs.getInt("liczba_blogow"), rs.getInt("liczba_obserwujacych"),
            rs.getInt("liczba_obserwowanych"),
            rs.getInt("uprawnienia"), rs.getString("blokada_do"), rs.getString("powod_blokady"),
            rs.getObject("wersja_awatara") == null ? null : rs.getLong("wersja_awatara")
        );
    }

    public Page<Author> find(AuthorFilter filter) throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (filter.nazwa() != null) {
            where.append(" AND (a.nazwa_wyswietlana LIKE ? ESCAPE '\\' OR a.login LIKE ? ESCAPE '\\')");
            String pattern = BlogApiRepository.like(filter.nazwa());
            params.add(pattern);
            params.add(pattern);
        }
        if (filter.minBlogow() != null) {
            where.append(" AND a.liczba_blogow >= ?");
            params.add(filter.minBlogow());
        }
        String direction = filter.malejaco() ? " DESC" : " ASC";
        String sql = SELECT_AUTHORS + where
            + " ORDER BY " + SORT_COLUMNS.get(filter.sortuj()) + direction + ", a.id" + direction
            + " LIMIT ? OFFSET ?";

        List<Author> result = new ArrayList<>();
        int total;
        try (Connection connection = Database.getConnection()) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT COUNT(*) FROM (" + SELECT_AUTHORS + where + ")")) {
                BlogApiRepository.bindAll(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getInt(1) : 0;
                }
            }
            params.add(filter.liczba());
            params.add((filter.strona() - 1) * filter.liczba());
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                BlogApiRepository.bindAll(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) result.add(map(rs));
                }
            }
        }
        return new Page<>(result, total);
    }

    public Optional<Author> findById(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_AUTHORS + " WHERE a.id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }
}
