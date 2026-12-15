# Wdrożenie powiadomienia o odnotowaniu zaliczki

Checklistę prowadź osobno dla każdego środowiska. Zaznaczenie punktu oznacza,
że wykonano go w tym środowisku; status lokalny nie potwierdza wdrożenia na GCP
ani VPS.

## Zakres zmiany

- `biuro-frontend` pokazuje informację, że dodanie wpłaty „Zaliczka” wyśle e-mail.
- `registration-api` publikuje zdarzenie po zatwierdzeniu nowego wpisu zaliczki
  i wysyła powiadomienie po zatwierdzeniu transakcji.
- `email-service` renderuje szablon `deposit-received.html` i wysyła wiadomość.
- Zmiana nie dodaje migracji Flyway. Nie usuwaj ani nie odtwarzaj wolumenu MariaDB.
- Korekta istniejącej wpłaty i ponowienie tego samego żądania idempotentnego nie
  powinny wysyłać kolejnego powiadomienia.
- Dla niepełnoletniego uczestnika odbiorcą jest opiekun. Dla niepełnoletniej
  kadry wiadomość jest wysyłana do kadry i opiekuna, jeśli adresy są różne.

## Lokalnie

- [x] Gałąź robocza: `feature/deposit-payment-notification-dev`.
- [x] Zmiany funkcji są zakomitowane; ostatni commit: `35a2805`.
- [x] Obrazy zostały zbudowane, a lokalny zestaw Compose uruchomiony; kontenery
  zgłosiły status `healthy`.
- [x] Operator potwierdził, że wiadomość dociera.
- [ ] Sprawdź treść konkretnego maila `Potwierdzenie odnotowania wpłaty zaliczki`
  i prawidłowe dane: kod zgłoszenia, datę oraz kwotę.
- [ ] Sprawdź właściwego odbiorcę dla pełnoletniego i niepełnoletniego
  uczestnika oraz niepełnoletniej kadry.
- [ ] Potwierdź, że korekta wpłaty i wpisanie innego rodzaju wpłaty nie wysyłają
  maila.

> Lokalny Compose korzysta z zewnętrznego SMTP skonfigurowanego w prywatnym
> `compose.env`. Używaj wyłącznie kontrolowanych adresów testowych. Zapis
> zaliczki może wysłać prawdziwy e-mail. MailHog nie jest serwerem SMTP dla tego
> wariantu Compose.

## Przed wdrożeniem na środowisko

- [ ] Wypchnij gałąź i uzgodnij commit przeznaczony do wdrożenia; nie wdrażaj
  nieopublikowanego lokalnego commitu.
- [ ] Zapisz SHA wdrażanego commitu i sprawdź, że zawiera zmianę szablonu,
  wywołanie powiadomienia oraz komunikat w widoku Wpłat.
- [ ] Potwierdź, że wybrane środowisko ma już tabele rejestru wpłat wymagane przez
  aktualną wersję aplikacji. Ta funkcja nie dodaje nowej migracji.
- [ ] Zachowaj istniejący wolumen i kontener MariaDB. Nie wykonuj `down -v`,
  `volume rm` ani poleceń czyszczących wolumeny.
- [ ] Zweryfikuj prywatną konfigurację SMTP bez wypisywania hasła do terminala
  lub logów: host, port, uwierzytelnianie, STARTTLS, nadawcę i dostępność
  kontrolowanej skrzynki testowej.
- [ ] Upewnij się, że TEST nie użyje prawdziwych danych uczestników ani
  niekontrolowanych adresów odbiorców.
- [ ] Zapisz stan usług i wersję aplikacji przed zmianą; miej pod ręką poprzednie
  obrazy/commit na wypadek rollbacku.

## Wdrożenie i weryfikacja komponentów

### `email-service`

- [ ] Zbuduj i uruchom nowy obraz z wdrażanego commitu.
- [ ] Potwierdź healthcheck usługi.
- [ ] W logach potwierdź wysyłkę szablonu `deposit-received` bez ujawniania
  hasła SMTP ani zbędnych danych osobowych.

### `registration-api`

- [ ] Zbuduj i uruchom nowy obraz z wdrażanego commitu.
- [ ] Potwierdź healthcheck oraz poprawne połączenie z MariaDB i
  `email-service`.
- [ ] Potwierdź, że wpis zaliczki jest zatwierdzany przed wysyłką powiadomienia.
- [ ] Potwierdź, że błąd powiadomienia nie zmienia biznesowego statusu zgłoszenia
  ani nie usuwa zapisanego wpisu wpłaty.

### `biuro-frontend`

- [ ] Zbuduj i uruchom nowy obraz.
- [ ] Otwórz Wpłaty, wybierz testowe zgłoszenie i sprawdź komunikat przy dodawaniu
  wpłaty z opisem „Zaliczka”.
- [ ] Sprawdź, że komunikat nie pojawia się przy korekcie wpłaty, zwrocie ani
  innym opisie wpłaty.

### Baza i pozostałe usługi

- [ ] MariaDB pozostała uruchomiona na dotychczasowym wolumenie; rekordy zgłoszeń
  i wpłat są zachowane.
- [ ] Nie wykonano nieplanowanej migracji schematu.
- [ ] Frontendy, API, `email-service` i baza mają oczekiwany stan po wdrożeniu.

## Test akceptacyjny po wdrożeniu

- [ ] Użyj kontrolowanego testowego zgłoszenia z dostępnym adresem e-mail.
- [ ] Dodaj nową wpłatę oznaczoną „Zaliczka” i sprawdź, że pojawił się dokładnie
  jeden wpis w rejestrze wpłat.
- [ ] Sprawdź, że e-mail dotarł do oczekiwanego odbiorcy i zawiera prawidłowy kod
  zgłoszenia, datę wpłaty i kwotę.
- [ ] Dla niepełnoletniej kadry sprawdź wysyłkę do obu różnych adresów; gdy adresy
  są identyczne, powinna przyjść jedna wiadomość.
- [ ] Dodaj wpłatę o innym opisie i sprawdź, że nie wywołała maila zaliczkowego.
- [ ] Skoryguj istniejącą wpłatę i sprawdź, że korekta nie wywołała nowego maila.
- [ ] Sprawdź logi pod kątem błędów aplikacji i SMTP. Sukces SMTP oznacza
  przyjęcie przez skonfigurowany serwer, nie gwarantuje dostarczenia do skrzynki.
- [ ] Zapisz wynik, środowisko, SHA commitu, datę oraz użyty typ testowego
  zgłoszenia. Nie zapisuj adresu ani danych osobowych w raporcie.

## Ograniczenia i rollback

- Wysyłka następuje po zatwierdzeniu wpisu wpłaty. Błąd wysyłki jest logowany,
  ale system nie ponawia automatycznie wiadomości. Brak trwałego audytu wysyłki
  oznacza, że operator musi zweryfikować logi i skrzynkę.
- Jeśli wdrożenie nie przejdzie healthchecków lub testu akceptacyjnego, przywróć
  poprzednie obrazy/commit dla zmienionych usług: `registration-api`,
  `email-service` i `biuro-frontend`. Nie cofaj ani nie kasuj danych MariaDB.
- Po rollbacku sprawdź healthchecki, dostęp do Biura i zachowanie istniejących
  wpisów wpłat. Zapisz przyczynę i SHA przywróconej wersji.

## Wynik wdrożenia

| Środowisko | Commit/SHA | Data | Wynik | Uwagi |
|---|---|---|---|---|
| Lokalny Docker | `feature/deposit-payment-notification-dev` | 2026-12-15 | Obrazy zbudowane, kontenery healthy; operator potwierdził dostarczenie maila | Szczegóły testu odbiorców i treści do potwierdzenia |
| GCP TEST | — | — | [ ] Oczekuje | — |
| VPS / produkcja | — | — | [ ] Oczekuje osobnej decyzji | Nie wdrażać na podstawie samego testu lokalnego |
