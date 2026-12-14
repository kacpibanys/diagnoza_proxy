# Diagnoza błędów w `VisitService`

*Disclaimer: Tylko szablon `.md` do zadania wygenerowany przez LLM, treść własna.*

## 1. Zapis pacjenta znika (`POST /visits/{id}/booking`)

### Objaw

* **Wywołanie:** `POST /visits/1/booking?patient=...`

  ```
  curl -i -X POST "http://localhost:8080/visits/1/booking?patient=Anna%20Nowak"
  
  ```

* **Response (pacjentka widoczna):**

  ```
  HTTP/1.1 200
  Content-Type: application/json
  Content-Length: 107
  
  {"doctorName":"Anna Wrzos","free":false,"id":1,"patientName":"Anna Nowak","startsAt":"2030-03-04T09:00:00"}
  
  ```

* **Lista terminów (`GET /visits`):**

  ```
  [
    {"doctorName":"Anna Wrzos","free":true,"id":1,"patientName":null,"startsAt":"2030-03-04T09:00:00"},
    {"doctorName":"Anna Wrzos","free":false,"id":2,"patientName":"Marta Lis","startsAt":"2030-03-04T09:30:00"},
    {"doctorName":"Tomasz Buk","free":true,"id":3,"patientName":null,"startsAt":"2030-03-04T10:00:00"}
  ]
  
  ```

* **Logi transakcji i SQL:**

### Przyczyna

* **Gdzie w kodzie:** `VisitService.bookIfFree()`.

* **Wyjaśnienie:** Wywołanie wewnętrzne omija proxy Springa. `VisitController` woła `bookIfFree()` przez proxy CGLIB, ale ta metoda nie ma `@Transactional`, więc proxy nie otwiera transakcji. Następnie `bookIfFree()` wywołuje `this.book(...)` bezpośrednio na „gołym” obiekcie `VisitService`, przez co adnotacja `@Transactional` nad `book()` zostaje zignorowana. Każde `visitRepository.findById(id)` otwiera i od razu zamyka własną transakcję tylko do odczytu (`spring.jpa.open-in-view=false`), więc zwrócony obiekt `Visit` jest odłączony (*detached*). Wywołanie `visit.book(patientName)` zmienia pole tylko w pamięci Javy (dlatego widać pacjentkę w JSON), ale Hibernate nie śledzi zmian i nie wysyła `UPDATE` do bazy.

* **Ścieżka wywołania:**

  ```
  VisitController
  -> VisitService (proxy CGLIB) :: bookIfFree() [brak @Transactional -> brak nowej transakcji]
  -> VisitService (target, this) :: bookIfFree()
  -> this.book() [omija proxy! @Transactional nie działa]
  -> VisitRepository :: findById() [krótka transakcja readOnly -> encja odłączona]
  -> visit.book(patientName) [zmiana tylko w pamięci, brak UPDATE]
  
  ```

### Naprawa

* **Zmiana w kodzie:** Dodanie `@Transactional` bezpośrednio nad metodą `bookIfFree(...)` w `VisitService` (bez wstrzykiwania klasy do samej siebie). Dzięki temu proxy otwiera jedną wspólną transakcję już na wejściu z kontrolera — sprawdzenie `isFree()` i zapis `visit.book(patientName)` dzieją się w tej samej sesji Hibernate, encja jest zarządzana (*managed*) i przy commicie leci `UPDATE`.

* **Weryfikacja:**

  * `GET /visits` po pierwszym zapisie: termin nr 1 ma `"free":false` i `"patientName":"Anna Nowak"`, a w logach widać `Hibernate: update visits set ...` oraz `Committing JPA transaction`.

  * Ponowny `POST /visits/1/booking?patient=Jan%20Kowalski`: zwraca `HTTP 409 Conflict` (`visit 1 is booked`).

## 2. Przesunięta wizyta wraca na starą godzinę (`POST /visits/{id}/reschedule`)

### Objaw

* **Wywołanie:** `POST /visits/3/reschedule?startsAt=2030-03-04T11:00:00`

  ```
  curl -i -X POST "http://localhost:8080/visits/3/reschedule?startsAt=2030-03-04T11:00:00"
  
  ```

* **Response (pokazuje 11:00):**

  ```
  HTTP/1.1 200
  Content-Type: application/json
  Content-Length: 98
  
  {"doctorName":"Tomasz Buk","free":true,"id":3,"patientName":null,"startsAt":"2030-03-04T11:00:00"}
  
  ```

* **Lista terminów (`GET /visits` — nadal pokazuje 10:00):**

  ```
  [
    {"doctorName":"Anna Wrzos","free":false,"id":1,"patientName":"Anna Nowak","startsAt":"2030-03-04T09:00:00"},
    {"doctorName":"Anna Wrzos","free":false,"id":2,"patientName":"Marta Lis","startsAt":"2030-03-04T09:30:00"},
    {"doctorName":"Tomasz Buk","free":true,"id":3,"patientName":null,"startsAt":"2030-03-04T10:00:00"}
  ]
  
  ```

* **Ostrzeżenie przy starcie aplikacji:** `NIE`

### Przyczyna

Adnotacja `@Transactional` znajduje się na metodzie `private void applyReschedule(...)`. Proxy CGLIB w Springu tworzy podklasę `VisitService` i nadpisuje metody, by owinąć je w transakcję. Metod `private` nie da się nadpisać, więc adnotacja nad nią jest ignorowana. Dodatkowo `reschedule` wywołuje `applyReschedule` wewnętrznie, a encja `Visit` pobrana wcześniej przez `getVisit(id)` zdążyła już przejść w stan *detached* po zamknięciu transakcji. Czyli `visit.moveTo(startsAt)` zmienia pole tylko w pamięci obiektu zwracanego w JSON, bez zapisu do bazy.

### Naprawa

* **Zmiana w kodzie (jedna zmiana):** Przeniesienie adnotacji `@Transactional` z prywatnej `applyReschedule` na publiczną metodę `reschedule` w `VisitService`.

* **Weryfikacja:** Po restarcie i ponownym wywołaniu `POST /visits/3/reschedule?startsAt=2030-03-04T11:00:00` w logach widać `Hibernate: update visits set ...`, a `GET /visits` zwraca nową godzinę `2030-03-04T11:00:00`.

## 3. Podgląd terminu zawsze kończy się błędem (`GET /visits/{id}`)

* **Spodziewany wyjątek:** `NullPointerException`. `findById` ma modyfikator `final`, więc proxy CGLIB nie może jej nadpisać i wywołanie wykona się bezpośrednio na obiekcie proxy zamiast na prawdziwym beanie ze wstrzykniętymi zależnościami.

* **Pole, na którym poleci:** `visitRepository` w `VisitService`.

* **Konfrontacja z logiem:** Przewidywanie w pełni zgodne z logiem — przy starcie Spring wypisał `WARN` z `CglibAopProxy` o metodzie `final`, a przy requeście poleciał `NullPointerException` dokładnie na polu `this.visitRepository`.

### Objaw

* **Ostrzeżenie przy starcie aplikacji:**

  ```
  2026-12-12T20:34:08.362+01:00 WARN 37623 --- [diagnoza-proxy] [ main] o.s.aop.framework.CglibAopProxy : Public final method [public final com.github.kacpibanys.diagnozaproxy.Visit com.github.kacpibanys.diagnozaproxy.VisitService.findById(java.lang.Long)] cannot get proxied via CGLIB, consider removing the final marker or using interface-based JDK proxies.
  
  ```

* **Wyjątek przy requeście `GET /visits/1` (`HTTP 500 Internal Server Error`):**

  ```
  java.lang.NullPointerException: Cannot invoke "com.github.kacpibanys.diagnozaproxy.VisitRepository.findById(Object)" because "this.visitRepository" is null
      at com.github.kacpibanys.diagnozaproxy.VisitService.getVisit(VisitService.java:56)
      at com.github.kacpibanys.diagnozaproxy.VisitService.findById(VisitService.java:25)
  
  ```

* **Puste pole:** `visitRepository` (w obiekcie proxy `VisitService`).

### Przyczyna

Spring tworzy dla `VisitService` proxy CGLIB jako wygenerowaną podklasę `VisitService`. Sama instancja proxy powstaje bez wywoływania konstruktora, więc jej własne odziedziczone pole `visitRepository` pozostaje `null`. Ponieważ `findById` było oznaczone jako `final`, CGLIB nie mógł tej metody nadpisać (o czym ostrzegał przy starcie). Wywołanie `visitService.findById(id)` z kontrolera uruchomiło się bezpośrednio na instancji proxy zamiast na targecie, a próba odwołania się do `this.visitRepository` w `getVisit(id)` rzuciła `NullPointerException`.

### Naprawa

* **Zmiana w kodzie:** Usunięcie modyfikatora `final` z metody `findById(Long id)` w klasie `VisitService`.

* **Weryfikacja:**

  * Start aplikacji: ostrzeżenie `CglibAopProxy` zniknęło z logów startowych.

  * `GET /visits/1`: zwraca `HTTP/1.1 200` i JSON terminu nr 1:

    ```
    {"doctorName":"Anna Wrzos","free":true,"id":1,"patientName":null,"startsAt":"2030-03-04T09:00:00"}
    
    ```