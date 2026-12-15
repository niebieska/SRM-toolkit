# Akceptacja: Wpłaty, Listy i powiadomienia

Checklistę wykonuj na syntetycznych zgłoszeniach i osobno dla każdego
środowiska. Zapisany wynik dotyczy wyłącznie wskazanego commitu i środowiska.
Nie używaj prawdziwych danych ani niekontrolowanych adresów e-mail w TEST.

Oznaczenia: `[x]` potwierdzone, `[ ]` do wykonania, `[!]` znana rozbieżność
lub ryzyko do rozstrzygnięcia.

Powiązana dokumentacja: [Wpłaty](Manual-payments.md), [Listy turnusów](Turnus-list-presets.md),
[Eksporty list](Turnus-list-exports.md), [Powiadomienia e-mail](Email-notifications.md)
i [wdrożenie powiadomienia o zaliczce](Deposit-payment-notification-deployment-checklist.md).

## Stan na 2026-12-15

- [x] Lokalny Docker został zbudowany z `feature/deposit-payment-notification-dev`;
  kontenery zgłosiły `healthy`.
- [x] Operator potwierdził, że e-mail dociera.
- [ ] GCP TEST: przejść checklistę po wdrożeniu właściwego commitu.
- [ ] VPS/PROD: osobna decyzja wdrożeniowa i pełne testy przed użyciem prawdziwych danych.
- [ ] Testy MariaDB: wykonać na izolowanej bazie; wyników z innego commitu nie
  przepisywać jako aktualnych.

Lokalny Compose używa zewnętrznego SMTP. Zapisanie zaliczki może wysłać prawdziwą
wiadomość. Testuj wyłącznie na kontrolowanej skrzynce. Samo przyjęcie przez SMTP
nie dowodzi dostarczenia wiadomości do odbiorcy.

## 1. Wpłaty

### Rejestr, filtrowanie i sortowanie

- [ ] Otwórz Wpłaty jako OPERATOR. Sprawdź listę wszystkich aktywnych turnusów,
  domyślne sortowanie po nazwisku i zmianę kierunku sortowania po kliknięciu
  nagłówka.
- [!] Sprawdź uzgodnioną nazwę kolumny salda. Kod widoku Wpłat w tej gałęzi
  nadal definiuje nagłówek `Pozostało`, a uzgodniona nazwa to `Dopłata`.
  Potwierdź i popraw rozbieżność przed akceptacją UI.
- [ ] Posortuj po każdym nagłówku: kodzie zgłoszenia, typie, turnusie, nazwisku,
  rabacie, wpłaconej kwocie, dopłacie i statusie. Sprawdź sort tekstowy i liczbowy,
  wskaźnik strzałki oraz stabilne rozstrzygnięcie remisów.
- [ ] Wyszukaj osobę po pełnym kodzie zgłoszenia i po nazwisku; zmień turnus oraz
  filtr statusu, następnie wyczyść filtry.
- [ ] Otwórz Wpłaty przez link z nieaktywnego turnusu lub z nieaktualnym
  parametrem URL. Nieaktywny turnus nie powinien pozostać wybrany ani pokazywać
  jego pozycji.
- [ ] Po zmianie filtrów sprawdź, że stare wiersze nie są dostępne pod nowym
  filtrem, również gdy odświeżenie API kończy się błędem.

### Kwalifikacja i stan finansowy

- [ ] Sprawdź zaakceptowanego uczestnika z opłatą, kandydata na animatora z opłatą,
  bezpłatną rolę kadry oraz zgłoszenie niezaakceptowane bez historii wpłat.
  W rejestrze rozliczeń powinny pojawić się wyłącznie właściwe przypadki.
- [ ] Dla każdej pozycji porównaj opłatę i rabat z konfiguracją turnusu oraz
  historią finansową. Opłata kadry wynika z zapisanej roli; brak opłaty nie może
  zostać błędnie pokazany jako należność.
- [ ] Sprawdź statusy: **Brak wpłaty**, **Do dopłaty**, **Opłacono**,
  **Nadpłata**, **Pokryto rabatem**, **Rozliczenie wymagane** i
  **Rozliczenie zakończone**. Kwoty przy statusach muszą odpowiadać bieżącemu
  saldu; zerowa dopłata nie może wyglądać jak brak konfiguracji opłaty.
- [ ] Sprawdź sumę kilku wpisów, rabat częściowy i pełny, nadpłatę oraz zwrot.
  Kwoty całkowite w typowym scenariuszu powinny dawać czytelne wartości w PLN;
  obliczenia nie mogą tworzyć błędów zaokrągleń.

### Dodawanie, korekty, zwroty i audyt

- [ ] Dodaj wpłatę 150 zł z datą, metodą i predefiniowanym opisem, a potem wpłatę
  200 zł z opisem własnym i notatką. Sprawdź wpisy, saldo i status po każdym zapisie.
- [ ] Sprawdź datę w polskim formacie: poprawną, pustą oraz nieistniejącą, np.
  31.02.2026. Błędna wartość widoczna w polu nie może zapisać poprzedniej daty
  z modelu formularza.
- [ ] Zmień istniejącą wpłatę z wymaganym uzasadnieniem. Historia powinna
  zachować poprzednią i nową wartość, operatora, czas oraz powód; nie może
  powstać drugi wpis płatności.
- [ ] Ponów identyczne żądanie z tym samym kluczem idempotencji po utracie
  odpowiedzi. Nie może powstać duplikat. Użycie tego samego klucza z innymi
  danymi powinno zostać odrzucone.
- [ ] Dodaj rabat z opisem, zmień go i sprawdź widok bieżącego rabatu oraz historię
  audytową. Pełny rabat bez wpłat ma status „Pokryto rabatem”, nie „Opłacono”.
- [ ] Dla zaakceptowanego zgłoszenia z nadpłatą dodaj zwrot mieszczący się w
  aktualnej nadpłacie; spróbuj również zwrócić kwotę wyższą. Nadmierny zwrot ma
  być blokowany przez API.
- [ ] Dla odrzuconego zgłoszenia z zapisaną wpłatą sprawdź, że historia pozostaje
  widoczna, a maksymalny zwrot odpowiada aktualnym środkom pozostałym po
  wcześniejszych zwrotach.
- [ ] Oznacz sprawę jako rozliczoną, a potem wprowadź dozwoloną korektę lub zwrot.
  Status rozliczenia i jego historia muszą jasno odzwierciedlać ponowne otwarcie.
- [ ] Zmień status zgłoszenia po zapisaniu wpłaty. Historia finansowa nie znika;
  możliwość dodania nowej wpłaty nadal odpowiada regule zaakceptowanego
  zgłoszenia.
- [ ] Jako VIEWER spróbuj odczytać i zmienić dane finansowe oraz wywołać API.
  Oczekiwane uprawnienia muszą być egzekwowane po stronie backendu.

## 2. Listy turnusów

- [ ] Otwórz listę danego turnusu jako OPERATOR i VIEWER. Widoczne są wyłącznie
  zaakceptowane osoby przypisanego turnusu; VIEWER widzi wszystkie osoby
  przypisanego turnusu, ale nie może wykonywać operacji zapisu.
- [ ] Przełącz presety: Ogólny, Ubezpieczenie, Rejestracja na miejscu,
  Podział na grupy i Własny. Sprawdź kolumny, kolejność i domyślne sortowanie.
- [ ] Wejdź na listę turnusu bez wcześniejszego wyboru widoku. Domyślnie ma się
  otworzyć „Lista na turnus”.
- [ ] Własny: zaznaczaj i odznaczaj kolumny, wyczyść wybór, odtwórz kolumny
  i sprawdź układ opcji w grupach. Kadrowe kolumny nie powinny pojawić się przy
  filtrowaniu wyłącznie uczestników; wspólne kolumny mają działać dla obu grup.
- [ ] Sprawdź filtry osób/typów i wyszukiwanie. Zmiana turnusu czyści poprzednie
  filtry i wybór kolumn, a ponowienie ładowania nie gubi bieżącego widoku.
- [ ] Sortuj kolumny tekstowe, daty, wiek i role w obu kierunkach. Brakujące dane
  pozostają na końcu; PESEL, telefon i daty nie są sortowane jako przypadkowe
  wartości tekstowe.
- [ ] Zweryfikuj dane uczestnika i kadry: kontakt ICE/opiekun, zdrowie i dieta,
  szczególne potrzeby/dodatkowe informacje, kwalifikacje, zgoda na wizerunek,
  imię matki/ojca, nazwisko rodowe i rok urodzenia. Braki pokazują się jako brak
  danych, a nie jako wywnioskowana odpowiedź „Nie”.
- [ ] Sprawdź liczbę osób oraz statystykę uczestników (kobiety/mężczyźni) w
  nagłówku Biura i PDF. Statystyka ma pozostać przy nagłówku turnusu, nie
  rozjeżdżać się do osobnego panelu i nie obejmować kadry.
- [ ] Włącz/wyłącz numerowanie osób i zweryfikuj, że numeracja nie zaburza
  sortowania ani eksportowanych danych.
- [ ] Pobierz XLSX, CSV i PDF dla filtra i widoku Własny. Każdy eksport ma
  odpowiadać aktualnym filtrom, sortowaniu i kolumnom; sprawdź polskie znaki,
  kolejność Imię/Nazwisko, szerokość kolumn, brak dzielenia wyrazów i brak
  niezamierzonych danych osobowych.
- [ ] Sprawdź PDF na krótkiej i szerokiej liście oraz na kilku stronach: nagłówek,
  liczba osób/statystyka, powtarzane nagłówki tabel, numery stron i komunikat dla
  zbyt szerokiego wyboru. Nie może po cichu pomijać kolumn.
- [ ] Otwórz pustą listę i nieaktywny/nieznany turnus. Błąd API nie może zostać
  przedstawiony jako poprawna, pusta lista.

## 3. Powiadomienia e-mail

Używaj osobnych skrzynek testowych dla uczestnika, opiekuna i członka kadry.
Sprawdź zarówno treść odebranej wiadomości, jak i logi usług. Nie traktuj
przyjęcia przez SMTP jako dowodu dostarczenia.

### Potwierdzenia zgłoszenia

- [ ] Uczestnik pełnoletni: potwierdzenie trafia do uczestnika; kod, turnus,
  termin i informacja o kolejnej wiadomości są poprawne.
- [ ] Uczestnik niepełnoletni: potwierdzenie trafia do opiekuna, a brak
  opcjonalnego e-maila dziecka nie blokuje zgłoszenia.
- [ ] Kadra pełnoletnia: odbiorca, rola/podrola i treść są poprawne; kandydat na
  animatora otrzymuje właściwą informację o zaliczce.
- [ ] Kadra niepełnoletnia: wiadomość trafia do osoby i opiekuna; nie ma
  nieuzasadnionego duplikatu przy tym samym adresie.
- [ ] Ręczne dodanie kadry przez Biuro nie wywołuje automatycznego potwierdzenia.

### Wiadomości przy zmianie statusu

- [ ] Pierwsza akceptacja uczestnika i płatnego kandydata na animatora wysyła
  wariant z instrukcją zaliczki i terminem 7 dni; bezpłatna kadra otrzymuje
  wiadomość kadrową bez instrukcji płatniczych.
- [ ] Nowe zgłoszenie wpisane na rezerwę wysyła standardowy wariant „brak miejsc”.
- [ ] Wcześniej zaakceptowane, płatne zgłoszenie przeniesione na rezerwę wysyła
  wariant `WAITLIST_NO_DEPOSIT`; UI pokazuje operatorowi, że właśnie ten wariant
  zostanie wysłany.
- [ ] Akceptacja płatnego zgłoszenia z rezerwy domyślnie wybiera wariant po
  wpłacie (`ACCEPTED_AFTER_DEPOSIT`). Sprawdź także dostępny wariant z prośbą
  o zaliczkę, jeśli operator nie odnotował wpłaty. System nie weryfikuje przy
  tej decyzji, czy wpłata rzeczywiście znajduje się w rejestrze.
- [ ] Sprawdź zwykłą akceptację, rezerwę, odrzucenie i powód odrzucenia dla
  uczestnika, bezpłatnej kadry oraz kandydata na animatora.
- [ ] Ponów żądanie ustawienia tego samego statusu. Obecna implementacja może
  wysłać kolejne powiadomienie mimo braku nowej zmiany statusu; potwierdź, że
  zachowanie jest znane operatorowi i nie zaskakuje go duplikatem.
- [ ] Dla kandydata na animatora uruchom akcję z tabeli i ze szczegółów
  zgłoszenia. Rola/podrola z podsumowania i zagnieżdżonego `payload.staff` muszą
  wybierać ten sam płatny wariant.
- [ ] Sprawdź odbiorców: dorosły uczestnik/kadra, nieletni uczestnik/opiekun,
  nieletnia kadra/osoba i opiekun; ten sam adres nie powinien dostać duplikatu
  w powiadomieniu o statusie.

### Potwierdzenie odnotowania zaliczki

- [ ] Dodaj nową wpłatę z etykietą „Zaliczka”. Wpis zostaje zapisany, a po
  zatwierdzeniu transakcji wysyłany jest jeden e-mail `deposit-received`.
- [ ] Sprawdź kod zgłoszenia, imię i nazwisko, datę, kwotę, stopkę i dane
  kontaktowe w wiadomości.
- [ ] Sprawdź odbiorców: osoba pełnoletnia, opiekun niepełnoletniego uczestnika,
  osoba i opiekun niepełnoletniej kadry; identyczne adresy kadry są scalane do
  jednej wysyłki.
- [ ] Dodaj wpłatę inną niż „Zaliczka”, skoryguj istniejącą zaliczkę i ponów
  żądanie z tym samym kluczem idempotencji. Żaden z tych przypadków nie może
  wysłać dodatkowego potwierdzenia zaliczki.
- [ ] Zasymuluj błąd `email-service`/SMTP po zapisie wpłaty. Wpis finansowy i
  status zgłoszenia pozostają poprawne; błąd jest logowany, lecz wiadomość nie
  jest automatycznie ponawiana.

## 4. Regresje przekrojowe

- [ ] Po dodaniu/korekcie wpłaty wróć do Zgłoszeń, szczegółów i list. Status
  biznesowy, dane zgłoszenia i historia statusów nie zmieniły się bez działania
  operatora.
- [ ] Po zmianie statusu sprawdź Wpłaty: zapisane pozycje i audyt pozostają,
  a reguły dodawania nowej wpłaty/zwrotu zależą od aktualnego statusu i salda.
- [ ] Po odświeżeniu strony bezpośrednio na trasie Wpłaty/Listy działa routing,
  nie ma starych wyników ani błędnego stanu wybranego turnusu.
- [ ] Sprawdź role OPERATOR/VIEWER i przypisania turnusów dla rejestrów,
  szczegółów, list oraz eksportów.
- [ ] Sprawdź konsolę przeglądarki, logi Biuro API, Registration API i
  email-service. Nie loguj haseł, tokenów, treści formularzy ani niepotrzebnych
  danych zdrowotnych.

## 5. Automatyczna weryfikacja

- [ ] Uruchom testy Biuro frontend: rejestr Wpłat, sortowanie, filtry, listy,
  eksporty, wybór wariantów powiadomień i scenariusze resetu formularzy.
- [ ] Uruchom testy `biuro-api`, `registration-api` i `email-service`, w tym
  testy warstwy usług, kontrolerów, odbiorców, szablonów i połączeń między API.
- [ ] Uruchom testy wymagające MariaDB na odizolowanej bazie, wraz z migracjami
  i testami integralności. Nie kieruj testów na bazę lokalnego środowiska pracy
  ani na GCP/PROD.
- [ ] Zbuduj oba frontendy i obrazy usług z tego samego SHA, który będzie
  wdrażany.
- [ ] Zapisz polecenia, wynik, liczbę testów, pominięte testy i SHA commitu.

## Rejestr wyników

| Obszar / ID | Środowisko | Commit/SHA | Data | PASS/FAIL/BLOCKED | Uwagi lub link do błędu |
|---|---|---|---|---|---|
|  |  |  |  |  |  |
|  |  |  |  |  |  |
|  |  |  |  |  |  |

Nie oznaczaj całego obszaru jako zaliczonego, jeśli choć jeden scenariusz
krytyczny jest `FAIL` lub `BLOCKED`. Zapisz wyjątki i decyzję osoby akceptującej.
