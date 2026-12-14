// Repozytorium odczytu i zapisu blogów, bez kodu HTTP.
const { db } = require('./database');
const SELECT_BLOGS = `
  SELECT b.id, b.autor_id AS autorId,
         u.login AS autor,
         COALESCE(u.nazwa_wyswietlana, u.login) AS autorNazwa,
         b.tytul, b.wstep, b.tresc, b.status,
         b.data_utworzenia AS dataUtworzenia,
         b.data_publikacji AS dataPublikacji,
         b.data_aktualizacji AS dataAktualizacji,
         (SELECT json_group_array(t.nazwa ORDER BY t.nazwa)
            FROM blogi_tagi bt JOIN tagi t ON t.id = bt.tag_id
           WHERE bt.blog_id = b.id) AS tagi,
         (SELECT COUNT(*) FROM komentarze k
          WHERE k.blog_id = b.id AND k.status = 1) AS liczbaKomentarzy,
         (SELECT o.wersja FROM okladki o WHERE o.blog_id = b.id) AS wersjaOkladki
  FROM blogi b
  JOIN uzytkownicy u ON u.id = b.autor_id
`;

function toBlog(row) {
  return row ? { ...row, tagi: JSON.parse(row.tagi) } : undefined;
}

function findAll() {
  return db.prepare(SELECT_BLOGS + `
    WHERE b.status = 1 ORDER BY b.data_publikacji DESC, b.id DESC
  `).all().map(toBlog);
}
function findById(id) {
  return toBlog(db.prepare(SELECT_BLOGS + ' WHERE b.id = ?').get(id));
}
function findMissingTag(names) {
  const find = db.prepare('SELECT id FROM tagi WHERE nazwa = ?');
  return names.find(name => !find.get(name));
}
function saveTags(id, names) {
  db.prepare('DELETE FROM blogi_tagi WHERE blog_id = ?').run(id);
  const insert = db.prepare(`
    INSERT OR IGNORE INTO blogi_tagi (blog_id, tag_id)
    SELECT ?, id FROM tagi WHERE nazwa = ?
  `);
  for (const name of names) insert.run(id, name);
}
function inTransaction(work) {
  db.exec('BEGIN');
  try {
    const result = work();
    db.exec('COMMIT');
    return result;
  } catch (err) {
    db.exec('ROLLBACK');
    throw err;
  }
}
function createBlog(autorId, blog) {
  return inTransaction(() => {
    const result = db.prepare(`
      INSERT INTO blogi (autor_id, tytul, wstep, tresc, status, data_publikacji)
      VALUES (?, ?, ?, ?, ?, CASE WHEN ? = 1 THEN CURRENT_TIMESTAMP END)
    `).run(autorId, blog.tytul, blog.wstep, blog.tresc, blog.status, blog.status);
    const id = Number(result.lastInsertRowid);
    saveTags(id, blog.tagi);
    return id;
  });
}
function updateBlog(id, blog) {
  return inTransaction(() => {
    const result = db.prepare(`
      UPDATE blogi
         SET tytul = ?, wstep = ?, tresc = ?, status = ?,
             data_publikacji = COALESCE(data_publikacji, CASE WHEN ? = 1 THEN CURRENT_TIMESTAMP END),
             data_aktualizacji = CURRENT_TIMESTAMP
       WHERE id = ?
    `).run(blog.tytul, blog.wstep, blog.tresc, blog.status, blog.status, id);
    if (result.changes > 0) saveTags(id, blog.tagi);
    return result.changes > 0;
  });
}
module.exports = { findAll, findById, findMissingTag, createBlog, updateBlog };
