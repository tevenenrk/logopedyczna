# Śmieszne Miny

Aplikacja na Androida do ćwiczeń logopedycznych dla dzieci. Działa jak filtry na Instagramie:
dziecko widzi się w kamerze, a gdy zrobi właściwą minę, filtr się animuje.

| Ćwiczenie | Filtr | Nagroda za serię |
|---|---|---|
| Język na brodę | włosy, brwi i wąsy Einsteina | błyskawice, żarówki, E = mc² |
| Dziubek | wielkie czerwone usta | serduszka i całusy |
| Balonowe policzki | policzki rosną jeszcze bardziej | balony i konfetti |
| Szeroki uśmiech | okulary gwiazdy filmowej | flesze i deszcz gwiazdek |
| Język do nosa | żabie oczy i mucha | rój much i „Kum!” |
| Język do górnych zębów (otwarta buzia) | grzywa lwa | „Wrrr!” i łapki |
| Górna warga na dolną | królik | deszcz marchewek |
| Dolna warga na górną | buldog | deszcz kości |

Karta z boku pokazuje bieżące ćwiczenie, rysunkową buzię z miną do powtórzenia i gwiazdki.
Minę trzeba utrzymać ok. 0,6 s, a przed następnym powtórzeniem wrócić do zwykłej buzi.
Po serii (domyślnie 3 powtórzenia) leci nagroda i zaczyna się kolejne ćwiczenie.
W ustawieniach można odznaczyć miny, których dziecko na razie nie ćwiczy.

Gdy dziecko się postarało, a apka tego nie zauważyła, dorosły dotyka **„Udało się!”**. Powtórzenie się
liczy, a u osoby z profilem apka obniża próg tej miny do poziomu tej próby (o ile coś było widać).

Na początku aplikacja przez chwilę zapamiętuje **zwykłą buzię** i do niej porównuje miny. Robi to
ponownie, gdy twarz zniknie na ponad 3 sekundy, albo po wybraniu „Zwykła buzia od nowa”.

## Osoby i nauka min

W ustawieniach można dodać osobę i nauczyć apkę jej min. Najpierw są cztery podstawowe, potem dla
chętnych cztery trudniejsze. Dorosły dotyka „Zapamiętaj”, gdy mina wyjdzie, albo „Jeszcze nie umie”.

- **Nauczona mina:** próg jest dopasowany do tego, jak wyraźnie robi ją ta osoba.
- **Łatwy start:** miny, której dziecko jeszcze nie umie, wystarczy na początek 60% typowej.
  Po każdej nagrodzie próg rośnie o 10 punktów, aż do zwykłego poziomu.
- **Bez profilu:** zawsze łatwy start, próg nie rośnie.

Łagodna jest tylko siła miny, nie kierunek: język w górę nigdy nie powinien zaliczyć ćwiczenia „na brodę”.

## Kalibracja

Na samym dole ustawień jest „Kalibracja ze zdjęciami”. Dorosły wybiera osobę i jedną z 14 min
(także słabsze wersje, bo tak wyglądają pierwsze próby dziecka) i robi dowolnie dużo zdjęć, po 3 naraz.
Apka niczego przy tym nie ocenia. Dziecko nie bierze w tym udziału.

„Zapisz pakiet” tworzy zip w Pobrane/SmieszneMiny (Android 10+; na starszych od razu okno wysyłania).
Powyżej 20 MB dzieli go na samodzielne części. W środku jest katalog na osobę, a w nim `mina-numer.jpg`
i `.txt` z punktami twarzy, które widział telefon (format jak w `app/src/test/resources/twarze`).
Zdjęć prawdziwych osób nie dodajemy do repo. Detektor można na nich sprawdzić lokalnie, podając katalog
z rozpakowanymi osobami: `PAKIET=/ścieżka/miny ./gradlew testDebugUnitTest --tests '*RealFacesTest'`.
Bez tej zmiennej test jest pomijany.

## Budowanie

Android Studio: otwórz folder projektu i uruchom. Z konsoli (JDK 17+, Android SDK 36):

    ./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
    ./gradlew testDebugUnitTest    # testy; podglądy ekranu trafiają do app/build/podglad

Wymagany Android 7.0 lub nowszy. `app/debug.keystore` to zwykły klucz testowy, trzymany w repo po to,
by kolejne wersje instalowały się jako aktualizacja. Do Google Play potrzebny jest osobny, tajny klucz.

## Jak to działa

- `detect/FaceAnalyzer` – klatka z kamery → 478 punktów twarzy (MediaPipe Face Landmarker, na telefonie).
- `detect/MimicDetector` – ocena 0–1 dla każdej miny. MediaPipe dobrze rozpoznaje sam tylko dziubek
  i uśmiech. Język i wargi wykrywamy po kolorze wokół ust, a kierunek języka po tym, którą wargę zakrywa.
  Nadęte policzki model myli z dziubkiem, więc odróżniamy je po wargach: w dziubku są wysokie, tu płaskie.
- `Teaching`, `Settings` – nauka min i osobne ustawienia każdej osoby.
- `ExerciseSession` – utrzymanie miny, powtórzenia, nagroda, następne ćwiczenie.
- `calibration/` – zdjęcia min dorosłych i pakiet do wysłania.
- `ui/StageView` – obraz, zniekształcenia, filtry i nagrody.

Nowe ćwiczenie: wpis w `Exercise`, ocena w `MimicDetector.scores`, filtr w `StageView` (przebrania są w `Costumes`),
nagroda w `RewardAnimation` i mina w `PictogramView`.

## Prywatność

Obraz jest przetwarzany tylko w telefonie. Podczas ćwiczeń i nauki min nic nie jest nagrywane:
profil osoby to tylko imię i kilka liczb. Aplikacja nie ma uprawnienia do internetu.

Wyjątkiem jest kalibracja, którą włącza dorosły. Jej zdjęcia leżą w prywatnym katalogu aplikacji
i wychodzą z telefonu tylko wtedy, gdy ktoś sam wyśle pakiet. Można je usunąć przyciskiem „Usuń”,
ale pakiety zapisane w Pobranych trzeba skasować osobno.

## Licencje

Model `face_landmarker.task` i biblioteka MediaPipe: Google, Apache 2.0. Twarze w testach są
wygenerowane komputerowo, nie ma tu zdjęć prawdziwych osób.
