# Powiadomienia e-mail dotyczące zgłoszeń

Dokument opisuje bieżące zachowanie powiadomień w aplikacji. Rozróżnia
potwierdzenie otrzymania zgłoszenia od późniejszej wiadomości o jego statusie.

## Potwierdzenie złożenia zgłoszenia

Wiadomość jest wysyłana po zapisaniu zgłoszenia ze statusem `NEW`. Zawiera kod
zgłoszenia i informacje o wybranym turnusie. Nie oznacza zaakceptowania zgłoszenia.

| Typ zgłoszenia | Odbiorcy | Zawartość |
|---|---|---|
| Uczestnik pełnoletni | Uczestnik | Potwierdzenie otrzymania zgłoszenia, kod zgłoszenia i dane turnusu; informacja, że dane do zaliczki przyjdą w kolejnej wiadomości. |
| Uczestnik niepełnoletni | Opiekun | Potwierdzenie zgłoszenia uczestnika, kod zgłoszenia, dane turnusu i informacja o kolejnej wiadomości z danymi do zaliczki. Wiadomość nie jest kierowana do uczestnika. |
| Kadra pełnoletnia | Członek kadry | Potwierdzenie otrzymania zgłoszenia, kod zgłoszenia, dane turnusu oraz czytelna nazwa roli i podroli. Informacja o kolejnej wiadomości z danymi do zaliczki jest dodawana tylko dla kandydata na animatora. |
| Kadra niepełnoletnia | Członek kadry i opiekun — osobna wiadomość do każdego adresu | To samo potwierdzenie, z nazwą roli i podroli; informacja o zaliczce tylko dla kandydata na animatora. |

Wybór odbiorcy zależy od zapisanego oznaczenia pełnoletności zgłoszenia. W
publicznym formularzu jest ono obliczane w chwili składania zgłoszenia.

## Wiadomość po decyzji o statusie

Po ustawieniu statusu `ACCEPTED`, `WAITLIST` lub `REJECTED` Registration API
wysyła wiadomość z aktualnym statusem. Odbiorca jest wyznaczany tak samo dla
uczestnika i kadry:

| Zgłoszenie | Odbiorca wiadomości o statusie |
|---|---|
| Osoba pełnoletnia | Osoba wskazana w zgłoszeniu |
| Osoba niepełnoletnia | Opiekun wskazany w zgłoszeniu |

W przypadku niepełnoletniej kadry potwierdzenie złożenia zgłoszenia trafia do
członka kadry i opiekuna, natomiast wiadomość o późniejszej zmianie statusu
trafia do opiekuna.

### Zawartość zależna od statusu

| Status | Informacja w wiadomości |
|---|---|
| `NEW` — Nowe | Status początkowy. Przy zapisie wysyłane jest potwierdzenie złożenia zgłoszenia opisane wyżej; nie jest to wiadomość o decyzji. |
| `ACCEPTED` — Zaakceptowane | Przy pierwszej akceptacji uczestnik i płatny kandydat na animatora otrzymują dane do wpłaty zaliczki z terminem 7 dni, jeśli dane są skonfigurowane; w przeciwnym razie wiadomość informuje, że dane zostaną przekazane osobno. Akceptacja z listy rezerwowej dla osoby objętej opłatą wysyła wariant po wpłacie: bez ponowienia danych do przelewu. Oba warianty informują o późniejszym rozesłaniu informacji organizacyjnych. Pozostała kadra otrzymuje podziękowanie za gotowość do przyjazdu. W odpowiednich przypadkach wiadomość zawiera też link do karty uczestnictwa. |
| `WAITLIST` — Lista rezerwowa | Operator wybiera powód. Przy braku miejsc wysyłana jest dotychczasowa informacja o rezerwie. Przy braku zaliczki wiadomość wyjaśnia podstawę wpisania na listę i prosi o wcześniejszy kontakt z biurem. |
| `REJECTED` — Odrzucone | Informacja o odrzuceniu. Powód odrzucenia jest dołączany, jeśli został podany. |

`NEW` nie jest dozwolonym celem operacji zmiany statusu. Jest uwzględnione w
tabeli, ponieważ jest statusem początkowym zgłoszenia.

Wariant wiadomości po wpłacie jest wybierany przez operatora akcją akceptacji
zgłoszenia z listy rezerwowej. Aplikacja nie weryfikuje przy tym wpłaty w
rejestrze Wpłat. Nie wprowadzono nowego statusu ani zmian w schemacie bazy.
Stopka e-maila nie zawiera numeru telefonu Biura; pozostałe dane kontaktowe i
odnośniki pozostają.

## Ważne ograniczenia

- Wysłanie odbywa się jako najlepsza próba po zapisaniu zgłoszenia lub statusu;
  błąd e-maila nie cofa zapisu.
- Backend próbuje wysłać powiadomienie po każdym poprawnym żądaniu aktualizacji
  statusu — również wtedy, gdy żądany status jest już bieżącym statusem. Historia
  statusów zapisuje tylko faktyczną zmianę. Powtórne żądanie może więc ponowić
  e-mail, ale nie jest to kontrolowana ani audytowana funkcja ponownej wysyłki.
- Przyjęcie wiadomości przez skonfigurowany serwer SMTP nie potwierdza jej
  dostarczenia do skrzynki odbiorcy. Osobny audyt wiadomości i ręczna ponowna
  wysyłka nie są częścią obecnego rozwiązania.

