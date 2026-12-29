# Śmieszne Miny

Aplikacja na Androida do ćwiczeń logopedycznych dla dzieci. Działa jak filtry na Instagramie:
dziecko widzi się w kamerze, a gdy zrobi właściwą minę, filtr się animuje.

| Ćwiczenie | Mina | Filtr | Nagroda za serię |
|---|---|---|---|
| Język na brodę | język wysunięty w dół | włosy, brwi i wąsy Einsteina | błyskawice, żarówki, E = mc² |
| Dziubek | usta jak do buziaka | wielkie czerwone usta | serduszka i całusy |
| Balonowe policzki | nadęte policzki | policzki rosną jeszcze bardziej | balony i konfetti |

Karta z boku pokazuje bieżące ćwiczenie, rysunkową buzię z miną do powtórzenia i gwiazdki.
Minę trzeba utrzymać ok. 0,6 s, a przed następnym powtórzeniem wrócić do zwykłej buzi.
Po serii (domyślnie 3 powtórzenia) leci nagroda i zaczyna się kolejne ćwiczenie.

Na początku aplikacja przez chwilę zapamiętuje **zwykłą buzię** i do niej porównuje miny. Robi to
ponownie, gdy twarz zniknie na ponad 3 sekundy, albo po wybraniu „Nowa osoba” w ustawieniach.

## Budowanie

Android Studio: otwórz folder projektu i uruchom. Z konsoli (JDK 17+, Android SDK 36):

    ./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
    ./gradlew testDebugUnitTest    # testy; podglądy ekranu trafiają do app/build/podglad

Wymagany Android 7.0 lub nowszy. `app/debug.keystore` to zwykły klucz testowy, trzymany w repo po to,
by kolejne wersje instalowały się jako aktualizacja. Do Google Play potrzebny jest osobny, tajny klucz.

## Jak to działa

- `detect/FaceAnalyzer` – klatka z kamery → 478 punktów twarzy (MediaPipe Face Landmarker, na telefonie).
- `detect/MimicDetector` – ocena 0–1 dla każdej miny. MediaPipe rozpoznaje sam tylko dziubek; język
  wykrywamy po kolorze pod wargą, a policzki po poszerzeniu dołu twarzy.
- `ExerciseSession` – utrzymanie miny, powtórzenia, nagroda, następne ćwiczenie.
- `ui/StageView` – obraz, zniekształcenia, filtry i nagrody.

Nowe ćwiczenie: wpis w `Exercise`, ocena w `MimicDetector.scores`, filtr w `StageView`,
nagroda w `RewardAnimation` i mina w `PictogramView`.

## Prywatność

Obraz jest przetwarzany tylko w telefonie. Nic nie jest zapisywane, a aplikacja nie ma uprawnienia
do internetu.

## Licencje

Model `face_landmarker.task` i biblioteka MediaPipe: Google, Apache 2.0. Twarze w testach są
wygenerowane komputerowo, nie ma tu zdjęć prawdziwych osób.
