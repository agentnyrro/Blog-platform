# REST API platformy blogowej (backend Java)

Adres bazowy: `http://localhost:8080/<kontekst>/api`, np. `http://localhost:8080/ti_war_exploded/api`.
Frontend (Vite) przekazuje `/api/...` do Tomcata przez proxy, więc ciasteczko sesji `JSESSIONID` działa bez CORS.

## Zasady wspólne

- Odpowiedzi to JSON w UTF-8. Błąd ma postać `{"blad": "komunikat"}` (przy blokadzie także `blokadaDo` i `powodBlokady`).
- Żądania z treścią wymagają `Content-Type: application/json` (inaczej **415**), najwyżej 32 KiB (**413**).
  Nagłówek JSON jest też ochroną przed CSRF: zwykły formularz innej strony nie wyśle takiego żądania.
- Obiekty w treści żądań muszą mieć dokładnie wymienione pola; nadmiarowe lub brakujące dają **400**.
- Daty są w UTC w formacie `RRRR-MM-DD GG:MM:SS`.
- Listy z parametrami stronicowania zwracają nagłówek `X-Total-Count` (liczba wszystkich wyników).
- Uprawnienia i blokada są sprawdzane **w bazie przy każdym zapisie**: zmiana poziomu albo blokada działa od razu,
  bez ponownego logowania. Zablokowany użytkownik dostaje **403** i zostaje wylogowany.

| Poziom (`uprawnienia`) | Kto | Może |
|---|---|---|
| 0 | czytelnik | komentować, obserwować, zgłaszać treści |
| 1 | autor (domyślny dla nowych kont) | to co 0 + pisać i edytować własne blogi |
| 2 | administrator | to co 1 + panel administratora |

| Kod | Kiedy |
|---|---|
| 200 / 201 / 204 | sukces / utworzono (nagłówek `Location`) / sukces bez treści |
| 400 | niepoprawne dane, ID albo parametr |
| 401 | brak sesji albo zły login/hasło |
| 403 | za małe uprawnienia, cudza treść, konto zablokowane |
| 404 | nie ma takiego zasobu (szkice i ukryte treści też dają 404) |
| 405 | metoda nieobsługiwana pod tym adresem |
| 409 | konflikt: zajęty login, istniejący tag, sprawa już rozpatrzona |
| 413 / 415 | za duży JSON / brak `application/json` |
| 500 | błąd bazy danych |

## Sesja i konto

| Metoda i adres | Dostęp | Opis |
|---|---|---|
| `POST /api/sesja` | wszyscy | Logowanie `{"login","haslo"}` → 200 + dane jak w `/api/ja`; 401 zły login/hasło; 403 blokada |
| `DELETE /api/sesja` | wszyscy | Wylogowanie → 204 |
| `POST /api/uzytkownicy` | wszyscy | Rejestracja `{"login","haslo","nazwaWyswietlana"?}` → 201 i zalogowana sesja; 409 zajęty login |
| `GET /api/ja` | zalogowany | `{"id","login","nazwaWyswietlana","uprawnienia","obserwowani":[id],"obserwowaneTagi":[nazwa]}` |
| `PUT /api/ja/obserwowani/{id}` | zalogowany | Obserwuj autora → 204 (operacja idempotentna) |
| `DELETE /api/ja/obserwowani/{id}` | zalogowany | Przestań obserwować → 204 |
| `PUT /api/ja/tagi/{nazwa}` | zalogowany | Obserwuj tag (nazwa zakodowana w adresie) → 204 |
| `DELETE /api/ja/tagi/{nazwa}` | zalogowany | Przestań obserwować tag → 204 |

Login: 3–30 znaków `A–Z a–z 0–9 _ . -`. Hasło: co najmniej 12 znaków.

## Blogi

| Metoda i adres | Dostęp | Opis |
|---|---|---|
| `GET /api/blogi` | wszyscy | Opublikowane blogi; filtry: `fraza`, `tytul`, `tag`, `autor`, `dataOd`, `dataDo`; `sortuj` = `dataPublikacji`/`tytul`/`liczbaKomentarzy`/`autor`; `kolejnosc` = `rosnaco`/`malejaco`; `strona`, `liczba` (≤ 100) |
| `GET /api/blogi/{id}` | wszyscy | Jeden opublikowany blog |
| `POST /api/blogi` | poziom ≥ 1 | `{"tytul","wstep","tresc","status":0\|1,"tagi":[nazwy]}` → 201 |
| `PUT /api/blogi/{id}` | autor bloga | Te same pola → 200; 403 cudzy albo ukryty blog |
| `DELETE /api/blogi/{id}` | administrator | Ukrycie bloga (status 2) → 204; zamyka zgłoszenia bloga i jego komentarzy |

Pola bloga: `id, autorId, autor, autorNazwa, tytul, wstep, tresc, status, dataUtworzenia, dataPublikacji, dataAktualizacji, tagi, liczbaKomentarzy`.
Tytuł 1–200 znaków, wstęp 0–500, treść 1–10 000, najwyżej 10 istniejących tagów.

## Komentarze

| Metoda i adres | Dostęp | Opis |
|---|---|---|
| `GET /api/blogi/{id}/komentarze` | wszyscy | Widoczne komentarze bloga, od najstarszych |
| `POST /api/blogi/{id}/komentarze` | zalogowany | `{"tresc","komentarzNadrzednyId"?}` → 201; treść 1–2000 znaków |
| `GET /api/komentarze/{id}` | wszyscy | Jeden widoczny komentarz |
| `DELETE /api/komentarze/{id}` | autor komentarza lub administrator | Ukrycie komentarza → 204; zamyka jego zgłoszenia |

Pola komentarza: `id, blogId, komentarzNadrzednyId, autorId, autor, autorNazwa, tresc, dataUtworzenia`.

## Tagi

| Metoda i adres | Dostęp | Opis |
|---|---|---|
| `GET /api/tagi` | wszyscy | `[{"id","nazwa","liczbaBlogow"}]` |
| `GET /api/tagi/{id}`, `GET /api/tagi/{id}/blogi` | wszyscy | Tag / opublikowane blogi z tagiem (filtry jak w `/api/blogi`) |
| `POST /api/tagi` | administrator | `{"nazwa"}` → 201; 409 gdy taki tag już jest (bez rozróżniania wielkości liter) |
| `PUT /api/tagi/{id}` | administrator | Zmiana nazwy `{"nazwa"}` → 200 |
| `DELETE /api/tagi/{id}` | administrator | → 204; usuwa tag z blogów i z obserwowanych |

Nazwa tagu: 1–30 znaków, bez `/` i `\`.

## Użytkownicy i blokady

| Metoda i adres | Dostęp | Opis |
|---|---|---|
| `GET /api/uzytkownicy` | wszyscy | Autorzy; filtry `nazwa`, `minBlogow`; `sortuj` = `nazwa`/`liczbaBlogow`/`liczbaObserwujacych`/`dataRejestracji` |
| `GET /api/uzytkownicy/{id}`, `.../{id}/blogi` | wszyscy | Profil / opublikowane blogi autora |
| `PUT /api/uzytkownicy/{id}/blokada` | administrator | `{"do":"RRRR-MM-DD","powod"}` → 200 profil; blokada trwa do początku podanego dnia (UTC); administratora nie można zablokować |
| `DELETE /api/uzytkownicy/{id}/blokada` | administrator | Zdjęcie blokady → 200 profil |

Pola profilu: `id, login, nazwaWyswietlana, opis, dataRejestracji, liczbaBlogow, liczbaObserwujacych, liczbaObserwowanych, uprawnienia, blokadaDo, powodBlokady`.
`blokadaDo` i `powodBlokady` są wypełnione tylko dla administratora i tylko przy trwającej blokadzie.

## Zgłoszenia

Status: **0** nowe, **1** odrzucone, **2** zamknięte, bo treść została usunięta (ustawiane automatycznie).

| Metoda i adres | Dostęp | Opis |
|---|---|---|
| `POST /api/zgloszenia` | zalogowany | `{"blogId","komentarzId"?,"powod","opis"?}` → 201 `{"id","status"}`; nie można zgłosić własnej treści; 409 gdy to samo zgłoszenie już czeka |
| `GET /api/zgloszenia[?status=0\|1\|2]` | administrator | Najpierw nowe, potem od najnowszych |
| `GET /api/zgloszenia/{id}` | administrator | Jedno zgłoszenie |
| `PUT /api/zgloszenia/{id}` | administrator | Odrzucenie `{"status":1}` → 200; 409 gdy już rozpatrzone |

Pola zgłoszenia: `id, zglaszajacyId, zglaszajacy, blogId, komentarzId, powod, opis, dataUtworzenia, status, blogTytul, zgloszonaTresc, autorTresciId, autorTresci, autorTresciUprawnienia, autorTresciBlokadaDo, trescUsunieta`.

## Wnioski o zdjęcie blokady

Status: **0** nowy, **1** przyjęty (blokada zdjęta), **2** odrzucony.

| Metoda i adres | Dostęp | Opis |
|---|---|---|
| `POST /api/wnioski` | wszyscy | `{"login","haslo","tresc"}` → 201; zablokowany użytkownik nie ma sesji, więc potwierdza konto hasłem; treść 20–2000 znaków; 400 gdy konto nie jest zablokowane; 409 gdy wniosek już czeka |
| `GET /api/wnioski[?status=0\|1\|2]` | administrator | Wnioski z blokadą i historią konta |
| `GET /api/wnioski/{id}` | administrator | Jeden wniosek |
| `PUT /api/wnioski/{id}` | administrator | `{"status":1}` przyjęcie (zdejmuje blokadę w tej samej transakcji) albo `{"status":2}` odrzucenie |

Pola wniosku: `id, uzytkownikId, login, uzytkownik, tresc, dataUtworzenia, status, blokadaDo, powodBlokady, dataRejestracji, liczbaBlogow, liczbaKomentarzy, liczbaZgloszenTresci, liczbaWnioskow`.

## Uruchomienie razem z frontendem

1. Tomcat z aplikacją Java (np. kontekst `/ti_war_exploded`). Przy starcie dodawane są brakujące tabele (`obserwowane_tagi`); istniejąca baza zostaje.
2. Dane testowe: `sql/dane-testowe.sql` (IntelliJ) albo `npm run seed` w `express-api`.
3. Konto administratora: `UPDATE uzytkownicy SET uprawnienia = 2 WHERE login = 'twoj_login';` (działa od razu, bez ponownego logowania).
4. Frontend: `npm install`, `npm run dev`. Adres backendu i kontekst ustawia się w `vite.config.ts` (`BACKEND`, `CONTEXT`).
