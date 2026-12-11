# Założenia MFA dla Biura

## Zakres i reguły

- MFA TOTP jest opcjonalne i domyślnie wyłączone dla wszystkich kont.
- SYS_ADMIN może włączyć lub wyłączyć MFA dla dowolnego konta, także własnego.
- Zmiana stanu MFA kończy aktywne sesje konta. Włączenie wymaga enrolmentu podczas następnego logowania.
- Po poprawnym enrolmencie użytkownik otrzymuje jednorazowy kod odzyskiwania, wyświetlany tylko raz. W implementacji wewnętrznej kod jest nazywany PUK; serwer przechowuje jego hash.
- Użycie kodu odzyskiwania unieważnia go, resetuje dotychczasowy authenticator i zaufane przeglądarki oraz wymaga ponownego enrolmentu. Enrolment wydaje nowy kod.
- Przeglądarka po poprawnym TOTP jest zaufana przez 7 dni. Zaufanie jest niezależne od 2-godzinnej sesji Biura.
- Zwykłe wylogowanie kończy sesję, ale nie usuwa zaufania przeglądarki.
- Wyłączenie lub reset MFA usuwa sekret TOTP, kod odzyskiwania i wszystkie zaufane przeglądarki.
- Zmiana lub reset hasła unieważnia zaufane przeglądarki; aktywna, poprawnie uwierzytelniona sesja po zmianie własnego hasła pozostaje zalogowana.
- Zaufanie przeglądarki jest przechowywane jako losowy token w cookie `HttpOnly`, `SameSite=Strict` oraz `Secure` w HTTPS; baza przechowuje hash tokenu i daty.
- W audycie zaufania zapisujemy skróconą, orientacyjną etykietę przeglądarki i systemu z nagłówka `User-Agent`, bez pełnego nagłówka i bez tokenu. Etykieta nie jest wiarygodnym odciskiem urządzenia.
- Sekret TOTP jest szyfrowany kluczem konfiguracyjnym spoza bazy i repozytorium. Kody, sekrety, kody odzyskiwania i tokeny nie trafiają do logów.
- Enrolment pokazuje kod QR generowany lokalnie w przeglądarce. Ręczny klucz Base32 jest dostępny jako awaryjna metoda konfiguracji; sekret nie jest wysyłany do zewnętrznego generatora QR.

## Przepływ logowania

1. Hasło jest weryfikowane.
2. Przy wyłączonym MFA API wydaje zwykłą sesję.
3. Przy włączonym MFA bez enrolmentu API zwraca krótkotrwałe wyzwanie enrolmentu, bez pełnej sesji.
4. Przy aktywnym MFA API akceptuje ważne zaufane cookie albo wymaga kodu TOTP.
5. Pełna sesja powstaje dopiero po ukończeniu wymaganego MFA.
6. Użycie kodu odzyskiwania wymaga ponownego enrolmentu przed wydaniem pełnej sesji.

## Odzyskiwanie

SYS_ADMIN może zresetować MFA konta. Reset unieważnia sesje i zaufane przeglądarki; jeżeli MFA pozostaje włączone, użytkownik konfiguruje je ponownie przy następnym logowaniu. Produkcyjne użycie MFA wymaga co najmniej dwóch aktywnych kont SYS_ADMIN albo odrębnej, zatwierdzonej procedury odzyskania jedynego konta administratora.

Klucz `BIURO_MFA_ENCRYPTION_KEY` należy wygenerować raz (`openssl rand -base64 32`), umieścić w prywatnej konfiguracji środowiska i objąć kopią zapasową niezależną od bazy. Utrata lub zmiana klucza uniemożliwi odczyt istniejących sekretów TOTP.

## Audyt

Rejestrowane są: zmiana wymagania MFA, rozpoczęcie i ukończenie enrolmentu, poprawne i niepoprawne MFA, użycie kodu odzyskiwania, reset MFA oraz utworzenie/unieważnienie zaufanej przeglądarki. Audyt nie zawiera wartości sekretów ani kodów. Samo użycie zaufanej przeglądarki aktualizuje `last_used_at`, bez wpisu przy każdym logowaniu.

## Poza zakresem

- Wymuszanie MFA na istniejących kontach po wdrożeniu.
- E-mail/SMS jako drugi składnik.
- Zmiana długości sesji Biura.
- Panel listy urządzeń z możliwością indywidualnego odwołania; w MVP SYS_ADMIN może unieważnić wszystkie zaufane przeglądarki przez reset lub wyłączenie MFA.
- Automatyczne wyłączanie MFA po czasie. Odznaczenie checkboxa pozostaje skuteczne do ręcznego ponownego włączenia.
