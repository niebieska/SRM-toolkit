# Powiadomienia e-mail dotyczące zgłoszeń

Dokument opisuje aktualne zachowanie powiadomień w aplikacji: potwierdzenia
nowych zgłoszeń, wiadomości wysyłane po decyzji o statusie oraz ich odbiorców.

## Statusy zgłoszenia

| Status | Znaczenie |
|---|---|
| `NEW` | Nowe zgłoszenie oczekujące na decyzję Biura. To status początkowy; przy zapisie wysyłane jest potwierdzenie otrzymania zgłoszenia. |
| `ACCEPTED` | Zgłoszenie zaakceptowane. W zależności od rodzaju i wariantu wiadomości może zawierać dane do zaliczki albo potwierdzenie po wpłacie. |
| `WAITLIST` | Zgłoszenie wpisane na listę rezerwową. Treść wiadomości zależy od tego, czy było to nowe zgłoszenie, czy wcześniej zaakceptowane zgłoszenie płatne przeniesione z powodu braku zaliczki. |
| `REJECTED` | Zgłoszenie odrzucone. Wiadomość zawiera powód, jeśli został podany. |

`NEW` jest statusem początkowym, a nie celem operacji zmiany statusu w Biurze.

## Potwierdzenie nowego zgłoszenia

Wiadomość jest wysyłana po zapisaniu zgłoszenia. Zawiera kod zgłoszenia i
informacje o wybranym turnusie; **nie oznacza akceptacji**.

| Typ zgłoszenia | Odbiorcy | Zawartość |
|---|---|---|
| Uczestnik pełnoletni | Uczestnik | Potwierdzenie, kod i dane turnusu. Informacja, że dane do zaliczki zostaną wysłane w kolejnej wiadomości. |
| Uczestnik niepełnoletni | Opiekun | Potwierdzenie zgłoszenia uczestnika, kod i dane turnusu. Wiadomość nie jest wysyłana uczestnikowi. |
| Kadra pełnoletnia | Członek kadry | Potwierdzenie, kod, dane turnusu oraz czytelna nazwa roli i podroli. Kandydat na animatora otrzymuje informację o danych do zaliczki w kolejnej wiadomości; bezpłatna rola — informację o dalszych krokach. |
| Kadra niepełnoletnia | Członek kadry i opiekun | Osobne wysyłki do członka kadry i opiekuna, z nazwą roli i podroli. Informacja o zaliczce jest dołączana dla kandydata na animatora. |

W przypadku kadry niepełnoletniej potwierdzenie jest wysyłane do obu adresów;
jeśli są takie same, obecna ścieżka potwierdzenia może wysłać dwie wiadomości na
ten sam adres.

Zgłoszenie kadry wprowadzone ręcznie przez Biuro jest tworzone od razu ze
statusem `ACCEPTED` i **nie wysyła automatycznego potwierdzenia e-mail**.

## Wiadomości po decyzji o statusie

Po żądaniu aktualizacji statusu Registration API wysyła powiadomienie z
aktualnym statusem.

| Zgłoszenie | Odbiorcy powiadomienia o statusie |
|---|---|
| Uczestnik pełnoletni | Uczestnik |
| Uczestnik niepełnoletni | Opiekun |
| Kadra pełnoletnia | Członek kadry |
| Kadra niepełnoletnia | Członek kadry i opiekun; jeśli adresy są takie same, wysyłana jest jedna wiadomość. |

### `ACCEPTED` — Zaakceptowane

| Rodzaj akceptacji | Treść |
|---|---|
| Pierwsza akceptacja uczestnika | Prośba o wpłatę zaliczki w ciągu 7 dni. Przy skonfigurowanych danych zawiera rachunek, kwotę i tytuł przelewu; w przeciwnym razie informuje, że dane zostaną przekazane osobno. |
| Pierwsza akceptacja płatnej kadry | Kandydat na animatora otrzymuje analogiczną prośbę o wpłatę zaliczki w ciągu 7 dni. |
| Akceptacja bezpłatnej kadry | Podziękowanie za gotowość do przyjazdu i prośba o informację, jeśli przyjazd nie będzie możliwy. |
| Akceptacja płatnego zgłoszenia z rezerwy — `ACCEPTED_AFTER_DEPOSIT` | Potwierdzenie akceptacji po wpłacie, bez ponownego podawania danych do przelewu. To wariant domyślnie zaznaczony w Biurze; operator może wybrać prośbę o zaliczkę, jeśli wpłaty jeszcze nie odnotowano. |

Wiadomości akceptacyjne informują o późniejszym rozesłaniu szczegółów
organizacyjnych. W odpowiednich przypadkach zawierają też link do karty
uczestnictwa.

Płatna rola kadry jest obecnie rozpoznawana w kodzie jako kandydat na animatora.

### `WAITLIST` — Lista rezerwowa

| Sytuacja | Wariant wiadomości |
|---|---|
| Nowe zgłoszenie wpisane na rezerwę | Standardowa wiadomość: zgłoszenie wpisano na listę rezerwową i Biuro skontaktuje się, jeśli zwolni się miejsce. W oknie Biura wariant jest opisany jako „lista rezerwowa — brak miejsc”. |
| Wcześniej zaakceptowane zgłoszenie płatne przeniesione na rezerwę | Wariant `WAITLIST_NO_DEPOSIT`: wyjaśnia brak zaliczki w wymaganym terminie, prosi o wcześniejszy kontakt z Biurem i opisuje dalszy proces. Jest wybierany automatycznie; alternatywa nie jest pokazywana. |
| Bezpłatna kadra wpisana na rezerwę | Standardowa wiadomość o liście rezerwowej. |

Standardowa treść e-maila nie stwierdza wprost „brak miejsc”; informuje o wpisaniu
na rezerwę i kontakcie, gdy zwolni się miejsce. Opis widoczny w oknie Biura
wyjaśnia operatorowi, jaki wariant jest wysyłany.

Wariant `WAITLIST_NO_DEPOSIT` jest dozwolony wyłącznie przy przeniesieniu
**zaakceptowanego zgłoszenia wymagającego zaliczki** na listę rezerwową.

### `REJECTED` — Odrzucone

Wiadomość informuje o odrzuceniu. Jeśli operator podał powód, jest on dołączany
do treści. Powód odrzucenia trafia również do historii statusu.

### Potwierdzenie odnotowania zaliczki

Po dodaniu nowej wpłaty z opisem `Zaliczka` Registration API wysyła po
zatwierdzeniu transakcji wiadomość z potwierdzeniem odnotowania daty i kwoty.
Wysłanie nie zmienia statusu zgłoszenia.

| Zgłoszenie | Odbiorcy |
|---|---|
| Uczestnik pełnoletni | Uczestnik |
| Uczestnik niepełnoletni | Opiekun |
| Kadra pełnoletnia | Członek kadry |
| Kadra niepełnoletnia | Członek kadry i opiekun; jeśli adresy są takie same, jedna wiadomość. |

Korekta istniejącej wpłaty, inny opis wpłaty ani ponowienie tego samego
żądania idempotentnego nie powinny wysyłać kolejnego potwierdzenia. Błąd
powiadomienia nie cofa zapisanego wpisu finansowego; wysyłka nie jest
automatycznie ponawiana.

## Ważne ograniczenia

- Powód wpisania na listę rezerwową nie jest zapisywany jako osobne pole ani w
  historii statusów. Wariant wiadomości jest wyznaczany przy zmianie statusu.
- Przy akceptacji płatnego zgłoszenia z rezerwy operator wybiera wariant
  e-maila. Aplikacja nie weryfikuje w tej operacji, czy wpłata rzeczywiście jest
  odnotowana; niezależne potwierdzenie odnotowania nowej zaliczki opisano wyżej.
- Powiadomienie jest wysyłane po każdym poprawnym żądaniu aktualizacji statusu,
  także gdy żądany status jest już bieżącym statusem. Historia statusów zapisuje
  tylko faktyczną zmianę; ponowne żądanie może więc wysłać kolejny e-mail.
- Wysłanie jest najlepszą próbą po zapisaniu zgłoszenia lub statusu; błąd
  e-maila nie cofa zapisu.
- Przyjęcie wiadomości przez skonfigurowany serwer SMTP nie potwierdza jej
  dostarczenia do skrzynki odbiorcy. Audyt zwrotek i kontrolowana ponowna
  wysyłka nie są częścią obecnego rozwiązania.
- Stopka nie zawiera numeru telefonu Biura; pozostałe dane kontaktowe i
  odnośniki pozostają.
