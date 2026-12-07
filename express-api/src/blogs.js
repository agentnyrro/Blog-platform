// Repozytorium odczytu i zapisu blogów, bez kodu HTTP.
const { db } = require('./database');
const SELECT_BLOGS = `
  SELECT b.id, b.autor_id AS autorId,
         u.login AS autor,
         b.tytul, b.tresc, b.status,
         b.data_utworzenia AS dataUtworzenia,
         b.data_aktualizacji AS dataAktualizacji,
         (SELECT json_group_array(t.nazwa)
            FROM blogi_tagi bt JOIN tagi t ON t.id = bt.tag_id
           WHERE bt.blog_id = b.id) AS tagi,
         (SELECT COUNT(*) FROM komentarze k
           WHERE k.blog_id = b.id AND k.status = 1) AS liczbaKomentarzy
  FROM blogi b
  JOIN uzytkownicy u ON u.id = b.autor_id
`;

function toBlog(row) {
  return row ? { ...row, tagi: JSON.parse(row.tagi) } : undefined;
}

function findAll() {
  return db.prepare(SELECT_BLOGS + ' WHERE b.status = 1 ORDER BY b.id').all().map(toBlog);
}
function findById(id) {
  return toBlog(db.prepare(SELECT_BLOGS + ' WHERE b.id = ?').get(id));
}
function createBlog(autorId, blog) {
  const result = db.prepare(`
    INSERT INTO blogi (autor_id, tytul, tresc, status)
    VALUES (?, ?, ?, ?)
  `).run(autorId, blog.tytul, blog.tresc, blog.status);
  return Number(result.lastInsertRowid);
}
function updateBlog(id, blog) {
  const result = db.prepare(`
    UPDATE blogi
       SET tytul = ?, tresc = ?, status = ?,
           data_aktualizacji = CURRENT_TIMESTAMP
     WHERE id = ?
  `).run(blog.tytul, blog.tresc, blog.status, id);
  return result.changes > 0;
}
module.exports = { findAll, findById, createBlog, updateBlog };
