PRAGMA foreign_keys = ON;

-- Użytkownicy
INSERT OR IGNORE INTO uzytkownicy (login, haslo, uprawnienia) VALUES ('admin',     'pbkdf2_sha256$600000$aLDH46/Vnjt5zq92deAhaA==$fpT7wkbEHwKsWAPe68xOt4ghsN2pFIkGIl2Sw2xL6Vk=', 2);
INSERT OR IGNORE INTO uzytkownicy (login, haslo, uprawnienia) VALUES ('dominik',      'pbkdf2_sha256$600000$aLDH46/Vnjt5zq92deAhaA==$fpT7wkbEHwKsWAPe68xOt4ghsN2pFIkGIl2Sw2xL6Vk=', 1);
INSERT OR IGNORE INTO uzytkownicy (login, haslo, uprawnienia) VALUES ('mikolaj',     'pbkdf2_sha256$600000$aLDH46/Vnjt5zq92deAhaA==$fpT7wkbEHwKsWAPe68xOt4ghsN2pFIkGIl2Sw2xL6Vk=', 1);
INSERT OR IGNORE INTO uzytkownicy (login, haslo, uprawnienia) VALUES ('piotrek',     'pbkdf2_sha256$600000$aLDH46/Vnjt5zq92deAhaA==$fpT7wkbEHwKsWAPe68xOt4ghsN2pFIkGIl2Sw2xL6Vk=', 1);

-- Tagi
INSERT OR IGNORE INTO tagi (nazwa) VALUES ('java');
INSERT OR IGNORE INTO tagi (nazwa) VALUES ('sqlite');
INSERT OR IGNORE INTO tagi (nazwa) VALUES ('servlety');
INSERT OR IGNORE INTO tagi (nazwa) VALUES ('podroze');
INSERT OR IGNORE INTO tagi (nazwa) VALUES ('gotowanie');

-- Blogi
INSERT INTO blogi (autor_id, tytul, tresc, status)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'admin'), 'Pierwszy wpis',
       'Witaj na platformie blogowej. To przykładowy wpis.', 1
    WHERE NOT EXISTS (SELECT 1 FROM blogi WHERE tytul = 'Pierwszy wpis');

INSERT INTO blogi (autor_id, tytul, tresc, status)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'admin'), 'Szkic o SQLite',
       'Ten wpis jeszcze nie jest gotowy.', 0
    WHERE NOT EXISTS (SELECT 1 FROM blogi WHERE tytul = 'Szkic o SQLite');

INSERT INTO blogi (autor_id, tytul, tresc, status)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'dominik'), 'Tydzień w Lizbonie',
       'Tramwaj 28, pastéis de nata i zachody słońca nad Tagiem. Polecam każdemu.', 1
    WHERE NOT EXISTS (SELECT 1 FROM blogi WHERE tytul = 'Tydzień w Lizbonie');

INSERT INTO blogi (autor_id, tytul, tresc, status)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'dominik'), 'Pomysły na wpisy',
       'Lista rzeczy, o których chcę napisać. Na razie tylko notatki.', 0
    WHERE NOT EXISTS (SELECT 1 FROM blogi WHERE tytul = 'Pomysły na wpisy');

INSERT INTO blogi (autor_id, tytul, tresc, status)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'piotrek'), 'Domowy chleb na zakwasie',
       'Mąka, woda, sól i trochę cierpliwości. Zakwas musi odpocząć co najmniej dobę.', 1
    WHERE NOT EXISTS (SELECT 1 FROM blogi WHERE tytul = 'Domowy chleb na zakwasie');

INSERT INTO blogi (autor_id, tytul, tresc, status)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'piotrek'), 'Servlety bez frameworka',
       'Czy do prostej aplikacji naprawdę potrzebujemy Springa? Krótkie podsumowanie.', 1
    WHERE NOT EXISTS (SELECT 1 FROM blogi WHERE tytul = 'Servlety bez frameworka');

-- Tagi blogów
INSERT OR IGNORE INTO blogi_tagi (blog_id, tag_id)
SELECT b.id, t.id FROM blogi b, tagi t
WHERE b.tytul = 'Pierwszy wpis' AND t.nazwa IN ('java', 'servlety');

INSERT OR IGNORE INTO blogi_tagi (blog_id, tag_id)
SELECT b.id, t.id FROM blogi b, tagi t
WHERE b.tytul = 'Szkic o SQLite' AND t.nazwa = 'sqlite';

INSERT OR IGNORE INTO blogi_tagi (blog_id, tag_id)
SELECT b.id, t.id FROM blogi b, tagi t
WHERE b.tytul = 'Tydzień w Lizbonie' AND t.nazwa = 'podroze';

INSERT OR IGNORE INTO blogi_tagi (blog_id, tag_id)
SELECT b.id, t.id FROM blogi b, tagi t
WHERE b.tytul = 'Domowy chleb na zakwasie' AND t.nazwa = 'gotowanie';

INSERT OR IGNORE INTO blogi_tagi (blog_id, tag_id)
SELECT b.id, t.id FROM blogi b, tagi t
WHERE b.tytul = 'Servlety bez frameworka' AND t.nazwa IN ('java', 'servlety');

-- Komentarze
INSERT INTO komentarze (blog_id, autor_id, tresc)
SELECT (SELECT id FROM blogi WHERE tytul = 'Pierwszy wpis'),
       (SELECT id FROM uzytkownicy WHERE login = 'dominik'), 'Pierwszy komentarz!'
    WHERE NOT EXISTS (SELECT 1 FROM komentarze WHERE tresc = 'Pierwszy komentarz!');

INSERT INTO komentarze (blog_id, autor_id, tresc)
SELECT (SELECT id FROM blogi WHERE tytul = 'Tydzień w Lizbonie'),
       (SELECT id FROM uzytkownicy WHERE login = 'piotrek'), 'Świetne zdjęcia, też chcę tam pojechać.'
    WHERE NOT EXISTS (SELECT 1 FROM komentarze WHERE tresc = 'Świetne zdjęcia, też chcę tam pojechać.');

INSERT INTO komentarze (blog_id, autor_id, tresc)
SELECT (SELECT id FROM blogi WHERE tytul = 'Domowy chleb na zakwasie'),
       (SELECT id FROM uzytkownicy WHERE login = 'dominik'), 'KUP TERAZ TANIE ZEGARKI -> spam.example'
    WHERE NOT EXISTS (SELECT 1 FROM komentarze WHERE tresc = 'KUP TERAZ TANIE ZEGARKI -> spam.example');

-- Komentarze
INSERT INTO komentarze (blog_id, autor_id, komentarz_nadrzedny_id, tresc)
SELECT k.blog_id, (SELECT id FROM uzytkownicy WHERE login = 'admin'), k.id, 'Odpowiedź na pierwszy komentarz.'
FROM komentarze k
WHERE k.tresc = 'Pierwszy komentarz!'
  AND NOT EXISTS (SELECT 1 FROM komentarze WHERE tresc = 'Odpowiedź na pierwszy komentarz.');

INSERT INTO komentarze (blog_id, autor_id, komentarz_nadrzedny_id, tresc)
SELECT k.blog_id, (SELECT id FROM uzytkownicy WHERE login = 'dominik'), k.id, 'Polecam, najlepiej wiosną!'
FROM komentarze k
WHERE k.tresc = 'Świetne zdjęcia, też chcę tam pojechać.'
  AND NOT EXISTS (SELECT 1 FROM komentarze WHERE tresc = 'Polecam, najlepiej wiosną!');

-- Zgłoszenia komentarzy
INSERT INTO zgloszenia (zglaszajacy_id, komentarz_id, powod, opis)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'piotrek'), k.id, 'Spam', 'Komentarz reklamowy, prośba o usunięcie.'
FROM komentarze k
WHERE k.tresc = 'KUP TERAZ TANIE ZEGARKI -> spam.example'
  AND NOT EXISTS (SELECT 1 FROM zgloszenia WHERE opis = 'Komentarz reklamowy, prośba o usunięcie.');

-- Zgłoszenia blogów
INSERT INTO zgloszenia (zglaszajacy_id, blog_id, powod, opis)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'dominik'), b.id, 'Nieprawdziwe informacje', 'Przykładowe zgłoszenie testowe bloga.'
FROM blogi b
WHERE b.tytul = 'Servlety bez frameworka'
  AND NOT EXISTS (SELECT 1 FROM zgloszenia WHERE opis = 'Przykładowe zgłoszenie testowe bloga.');

-- Profile użytkowników
UPDATE uzytkownicy SET email = 'admin@example.com', nazwa_wyswietlana = 'Administrator',
    opis = 'Konto administratora platformy.', data_rejestracji = '2026-10-01 09:00:00' WHERE login = 'admin';
UPDATE uzytkownicy SET email = 'dominik@example.com', nazwa_wyswietlana = 'Dominik Gucwa',
    opis = 'Piszę o podróżach.', data_rejestracji = '2026-10-15 12:30:00' WHERE login = 'dominik';
UPDATE uzytkownicy SET email = 'mikolaj@example.com', nazwa_wyswietlana = 'Mikołaj Karaman',
    opis = 'Góry i bazy danych.', data_rejestracji = '2026-10-20 18:00:00' WHERE login = 'mikolaj';
UPDATE uzytkownicy SET email = 'piotrek@example.com', nazwa_wyswietlana = 'Piotr Hajdus',
    opis = 'Java na co dzień, chleb w weekendy.', data_rejestracji = '2026-11-02 08:15:00' WHERE login = 'piotrek';

-- Konto z blokadą czasową
INSERT OR IGNORE INTO uzytkownicy (login, haslo, uprawnienia, email, nazwa_wyswietlana, data_rejestracji, blokada_do, powod_blokady)
VALUES ('spamer', 'pbkdf2_sha256$600000$aLDH46/Vnjt5zq92deAhaA==$fpT7wkbEHwKsWAPe68xOt4ghsN2pFIkGIl2Sw2xL6Vk=', 1,
        'spamer@example.com', 'Tanie Zegarki', '2026-12-01 20:00:00', '2027-01-31 23:59:59', 'Spam w komentarzach');

-- Wstępy i daty blogów
UPDATE blogi SET wstep = 'Kilka słów na start platformy.', data_utworzenia = '2026-11-01 10:00:00' WHERE tytul = 'Pierwszy wpis';
UPDATE blogi SET wstep = 'Szkic, którego nie widać publicznie.', data_utworzenia = '2026-11-03 11:00:00' WHERE tytul = 'Szkic o SQLite';
UPDATE blogi SET wstep = 'Tramwaje, pastéis de nata i zachody słońca.', data_utworzenia = '2026-11-05 09:30:00' WHERE tytul = 'Tydzień w Lizbonie';
UPDATE blogi SET wstep = 'Notatki na później.', data_utworzenia = '2026-11-06 14:00:00' WHERE tytul = 'Pomysły na wpisy';
UPDATE blogi SET wstep = 'Przepis dla cierpliwych.', data_utworzenia = '2026-11-12 16:20:00' WHERE tytul = 'Domowy chleb na zakwasie';
UPDATE blogi SET wstep = 'Czy do prostej aplikacji potrzebujemy Springa?', data_utworzenia = '2026-11-20 19:00:00' WHERE tytul = 'Servlety bez frameworka';

-- Nowe tagi i blogi (status 2 = ukryty przez administratora)
INSERT OR IGNORE INTO tagi (nazwa) VALUES ('sport');
INSERT OR IGNORE INTO tagi (nazwa) VALUES ('ksiazki');

INSERT INTO blogi (autor_id, tytul, wstep, tresc, status, data_utworzenia)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'mikolaj'), 'Góry zimą',
       'Jak przygotować się do zimowego wyjścia w góry.',
       'Raki, czekan, ciepła herbata i sprawdzona prognoza lawinowa. Reszta to kondycja.', 1, '2026-11-08 07:45:00'
    WHERE NOT EXISTS (SELECT 1 FROM blogi WHERE tytul = 'Góry zimą');

INSERT INTO blogi (autor_id, tytul, wstep, tresc, status, data_utworzenia)
SELECT (SELECT id FROM uzytkownicy WHERE login = 'spamer'), 'Najtańsze zegarki',
       'Wpis ukryty przez administratora.', 'KUP TERAZ -> spam.example', 2, '2026-12-04 03:00:00'
    WHERE NOT EXISTS (SELECT 1 FROM blogi WHERE tytul = 'Najtańsze zegarki');

UPDATE blogi SET data_publikacji = data_utworzenia WHERE status <> 0 AND data_publikacji IS NULL;

INSERT OR IGNORE INTO blogi_tagi (blog_id, tag_id)
SELECT b.id, t.id FROM blogi b, tagi t
WHERE b.tytul = 'Góry zimą' AND t.nazwa IN ('podroze', 'sport');

INSERT INTO komentarze (blog_id, autor_id, tresc)
SELECT (SELECT id FROM blogi WHERE tytul = 'Góry zimą'),
       (SELECT id FROM uzytkownicy WHERE login = 'dominik'), 'Jaką trasę polecasz na początek?'
    WHERE NOT EXISTS (SELECT 1 FROM komentarze WHERE tresc = 'Jaką trasę polecasz na początek?');

INSERT INTO komentarze (blog_id, autor_id, komentarz_nadrzedny_id, tresc)
SELECT k.blog_id, (SELECT id FROM uzytkownicy WHERE login = 'mikolaj'), k.id, 'Na początek Gubałówka, potem Hala Gąsienicowa.'
FROM komentarze k
WHERE k.tresc = 'Jaką trasę polecasz na początek?'
  AND NOT EXISTS (SELECT 1 FROM komentarze WHERE tresc = 'Na początek Gubałówka, potem Hala Gąsienicowa.');

-- Obserwowani autorzy
INSERT OR IGNORE INTO obserwowani (obserwujacy_id, obserwowany_id)
SELECT a.id, b.id FROM uzytkownicy a, uzytkownicy b
WHERE (a.login = 'dominik' AND b.login IN ('piotrek', 'mikolaj'))
   OR (a.login IN ('piotrek', 'mikolaj') AND b.login = 'dominik');

-- Wnioski o zdjęcie blokady
INSERT INTO wnioski (uzytkownik_id, tresc)
SELECT u.id, 'To był mój pierwszy komentarz, więcej się nie powtórzy. Proszę o odblokowanie.'
FROM uzytkownicy u
WHERE u.login = 'spamer'
  AND NOT EXISTS (SELECT 1 FROM wnioski WHERE uzytkownik_id = u.id);

-- Obserwowane tagi
INSERT OR IGNORE INTO obserwowane_tagi (uzytkownik_id, tag_id)
SELECT u.id, t.id FROM uzytkownicy u, tagi t
WHERE (u.login = 'dominik' AND t.nazwa IN ('java', 'sport'))
   OR (u.login = 'piotrek' AND t.nazwa = 'podroze');
