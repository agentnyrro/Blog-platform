const express = require('express');
const session = require('express-session');
const { initializeDatabase, DB_FILE } = require('./database');
const { createInitialAdmin, findUser } = require('./users');
const { verifyPassword } = require('./passwords');
const blogs = require('./blogs');

const FIELDS = ['tytul', 'wstep', 'tresc', 'status', 'tagi'];
const PORT = Number(process.env.PORT || 3000);

function positiveId(value) {
  if (typeof value !== 'string' || !/^[1-9][0-9]*$/.test(value)) {
    return null;
  }
  const n = Number(value);
  return Number.isSafeInteger(n) ? n : null;
}
function validInput(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) {
    return { error: 'Treść musi być obiektem JSON' };
  }
  const keys = Object.keys(body);
  if (keys.length !== FIELDS.length ||
      !FIELDS.every(name => Object.hasOwn(body, name))) {
    return { error: 'Wymagane pola: ' + FIELDS.join(', ') };
  }
  if (typeof body.tytul !== 'string' ||
      body.tytul.trim().length < 1 || body.tytul.trim().length > 200) {
    return { error: 'Pole tytul musi mieć 1-200 znaków' };
  }
  if (typeof body.wstep !== 'string' || body.wstep.trim().length > 500) {
    return { error: 'Pole wstep musi mieć 0-500 znaków' };
  }
  if (typeof body.tresc !== 'string' ||
      body.tresc.trim().length < 1 || body.tresc.trim().length > 10000) {
    return { error: 'Pole tresc musi mieć 1-10000 znaków' };
  }
  if (body.status !== 0 && body.status !== 1) {
    return { error: 'Pole status musi mieć wartość 0 (szkic) albo 1 (opublikowany)' };
  }
  if (!Array.isArray(body.tagi) ||
      !body.tagi.every(tag => typeof tag === 'string' && tag.trim().length > 0)) {
    return { error: 'Pole tagi musi być tablicą niepustych nazw tagów' };
  }
  const tagi = [];
  for (const tag of body.tagi.map(t => t.trim())) {
    if (!tagi.some(t => t.toLowerCase() === tag.toLowerCase())) tagi.push(tag);
  }
  if (tagi.length > 10) {
    return { error: 'Blog może mieć najwyżej 10 tagów' };
  }
  const missing = blogs.findMissingTag(tagi);
  if (missing) {
    return { error: 'Nieznany tag: ' + missing };
  }
  return { value: {
    tytul: body.tytul.trim(),
    wstep: body.wstep.trim(),
    tresc: body.tresc.trim(),
    status: body.status,
    tagi
  }};
}

function requireWrite(req, res, next) {
  const user = req.session.user;
  if (!user) return res.status(401).json({ blad: 'Najpierw się zaloguj' });
  if (user.uprawnienia < 1) {
    return res.status(403).json({ blad: 'Brak uprawnień do zapisu' });
  }
  next();
}
function requireJson(req, res, next) {
  if (!req.is('application/json')) {
    return res.status(415).json({ blad: 'Użyj Content-Type: application/json' });
  }
  next();
}

async function main() {
  const secret = process.env.SESSION_SECRET;
  if (!secret || secret.length < 32) {
    throw new Error('W IntelliJ ustaw SESSION_SECRET (minimum 32 znaki)');
  }
  initializeDatabase();
  await createInitialAdmin();
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json({ limit: '32kb', strict: true }));
  app.use(express.urlencoded({ extended: false, limit: '8kb' }));
  app.use(session({
    name: 'blog.sid', secret, resave: false, saveUninitialized: false,
    cookie: {
      httpOnly: true, sameSite: 'lax', secure: false,
      maxAge: 20 * 60 * 1000
    }
  }));

  app.get('/', (_req, res) => res.json({
    aplikacja: 'Node.js + Express.js',
    sciezka: '/api/blogi'
  }));

  app.post('/logowanie', async (req, res, next) => {
    try {
      const login = req.body?.login;
      const password = req.body?.haslo;
      if (typeof login !== 'string' || typeof password !== 'string') {
        return res.status(400).json({ blad: 'Podaj login i haslo' });
      }
      const user = findUser(login.trim());
      if (!user || !(await verifyPassword(password, user.haslo))) {
        return res.status(401).json({ blad: 'Niepoprawny login lub hasło' });
      }
      if (user.blokadaDo) {
        return res.status(403).json({
          blad: `Konto jest zablokowane do ${user.blokadaDo.slice(0, 10)}. Powód: ${user.powodBlokady}`,
          blokadaDo: user.blokadaDo,
          powodBlokady: user.powodBlokady
        });
      }
      req.session.regenerate(err => {
        if (err) return next(err);
        req.session.user = {
          id: user.id, login: user.login, uprawnienia: user.uprawnienia
        };
        req.session.save(err => err ? next(err) : res.json({
          komunikat: 'Zalogowano',
          login: user.login,
          uprawnienia: user.uprawnienia
        }));
      });
    } catch (err) { next(err); }
  });

  app.post('/wyloguj', (req, res, next) => {
    req.session.destroy(err => {
      if (err) return next(err);
      res.clearCookie('blog.sid', { path: '/' });
      res.json({ komunikat: 'Wylogowano' });
    });
  });

  app.get('/api/blogi', (_req, res) => res.json(blogs.findAll()));
  app.get('/api/blogi/:id', (req, res) => {
    const id = positiveId(req.params.id);
    if (id === null) return res.status(400).json({ blad: 'Niepoprawne ID' });
    const blog = blogs.findById(id);
    return blog && blog.status === 1 ? res.json(blog)
                : res.status(404).json({ blad: 'Nie znaleziono bloga' });
  });

  app.post('/api/blogi', requireWrite, requireJson, (req, res) => {
    const input = validInput(req.body);
    if (input.error) return res.status(400).json({ blad: input.error });
    const id = blogs.createBlog(req.session.user.id, input.value);
    return res.status(201).location(`/api/blogi/${id}`)
              .json(blogs.findById(id));
  });

  app.put('/api/blogi/:id', requireWrite, requireJson, (req, res) => {
    const id = positiveId(req.params.id);
    if (id === null) return res.status(400).json({ blad: 'Niepoprawne ID' });
    const input = validInput(req.body);
    if (input.error) return res.status(400).json({ blad: input.error });
    const blog = blogs.findById(id);
    if (!blog) return res.status(404).json({ blad: 'Nie znaleziono bloga' });
    if (blog.autorId !== req.session.user.id) {
      return res.status(403).json({ blad: 'Możesz edytować tylko własne blogi' });
    }
    if (blog.status === 2) {
      return res.status(403).json({ blad: 'Blog został ukryty przez administratora' });
    }
    if (!blogs.updateBlog(id, input.value)) {
      return res.status(404).json({ blad: 'Nie znaleziono bloga' });
    }
    return res.json(blogs.findById(id));
  });

  app.post('/api/blogi/:id', requireWrite, (_req, res) =>
    res.status(400).json({ blad: 'POST wykonujemy bez ID' }));
  app.put('/api/blogi', requireWrite, (_req, res) =>
    res.status(400).json({ blad: 'PUT wymaga ID' }));

  app.use((err, _req, res, _next) => {
    if (err.type === 'entity.too.large') {
      return res.status(413).json({ blad: 'Żądanie za duże' });
    }
    if (err.type === 'entity.parse.failed') {
      return res.status(400).json({ blad: 'Niepoprawny JSON' });
    }
    if (err.errcode === 19 || /constraint failed/i.test(err.message)) {
      return res.status(400).json({ blad: 'Dane naruszają ograniczenia bazy danych' });
    }
    console.error('Błąd serwera:', err);
    return res.status(500).json({ blad: 'Błąd serwera' });
  });

  app.listen(PORT, '127.0.0.1', () => {
    console.log(`Express: http://localhost:${PORT}/api/blogi`);
    console.log('SQLite:', DB_FILE);
  });
}
main().catch(err => { console.error(err); process.exitCode = 1; });
