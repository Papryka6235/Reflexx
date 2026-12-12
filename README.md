# ReflexX ⚡

![ReflexX](assets/header.svg)

**Profesjonalny trener refleksu na Androida** — 9 trybów treningu szybkości reakcji,
celności, koordynacji wzrokowo-ruchowej, koncentracji, rozpoznawania bodźców,
uwagi przestrzennej i śledzenia poruszających się obiektów. Ciemny, neonowy
interfejs premium, statystyki osobno dla każdego trybu, poziomy XP, odznaki,
serie dni, własne customowe treningi i treningi Premium. Trening działa offline,
bez konta; internet jest używany tylko do reklam Premium.

## 📥 Jak pobrać aplikację

### 👉 [Pobierz ReflexX (plik APK)](https://github.com/Papryka6235/Reflexx/releases/latest/download/reflexx.apk)

Instalacja krok po kroku:

1. Kliknij link powyżej — pobierze się plik **`reflexx.apk`** (najnowsza wersja z zakładki Releases).
2. Otwórz pobrany plik na telefonie (powiadomienie o pobraniu albo folder „Pobrane”).
3. Jeśli Android zapyta o zgodę na instalowanie aplikacji z tego źródła — zezwól.
4. Dotknij **„Zainstaluj”**.
5. Gotowe — ikona **ReflexX** pojawi się na ekranie głównym. Przy kolejnych wersjach
   instaluj nowy APK jako aktualizację: wyniki i ustawienia zostaną zachowane.

Wymagania: Android 8.0 (API 26) lub nowszy.

## Podglądy ekranów

> Grafiki poniżej to podglądy wygenerowane programowo, zgodne z wyglądem aplikacji
> (nie są zrzutami z fizycznego telefonu).

| Start | Trening | Aim Trainer | Podsumowanie | Postępy |
|---|---|---|---|---|
| ![Start](assets/preview-home.svg) | ![Trening](assets/preview-training.svg) | ![Aim Trainer](assets/preview-aim.svg) | ![Podsumowanie](assets/preview-results.svg) | ![Postępy](assets/preview-progress.svg) |

## Tryby treningowe

| Tryb | Co mierzy |
|---|---|
| ⚡ **Reaction Time** | Czas reakcji na zielony sygnał (5/10 prób lub bez limitu, falstarty, średnia/mediana/min/max) |
| ◎ **Aim Trainer** | 30 celów: szybkość trafiania, pomyłki, celność %, trafienia na sekundę |
| ➤ **Flick Training** | Szybkie przenoszenie palca między odległymi celami różnej wielkości, tryb precyzyjny |
| ◉ **Tracking** | Utrzymywanie palca na poruszającej się kulce: % kontaktu, utracone kontakty, dokładność |
| ◆ **Choice Reaction** | Rozpoznawanie kolorów i kształtów wg konfigurowalnych reguł (kliknij / kliknij 2× / ignoruj) |
| ● **Go / No-Go** | Kontrola reakcji: klikaj tylko przy zielonym sygnale, falstarty i pominięte sygnały |
| ✦ **Peripheral Vision** | Wykrywanie krótkich sygnałów poza centrum ekranu (trening uwagi przestrzennej — nie badanie medyczne wzroku) |
| Aa **Color / Stroop Focus** | Wskaż kolor tekstu, a nie znaczenie słowa; limit czasu i serie poprawnych odpowiedzi |
| ♪ **Audio Reaction** | Reakcja na sygnał dźwiękowy (pomiar obejmuje opóźnienie toru audio urządzenia) |

Każdy tryb ma 3 poziomy trudności, pauzę, anulowanie i podsumowanie z porównaniem
do poprzedniej próby tego samego trybu. Wyników różnych trybów nie mieszamy w jeden
wskaźnik — każdy ma własne statystyki i rekordy.

## Funkcje

- **Start**: poziom i XP, ostatni i najlepszy wynik, dzisiejszy czas treningu,
  dzienny cel i szybki start ostatniego trybu. Pływający pasek nawigacji:
  Start / Trening / Testy / Postępy / Profil.
- **Trening (customowy)**: twórz własne plany ćwiczeń — wybierasz tryby, poziomy
  trudności, liczbę prób i kolejność; zapisujesz wiele planów, edytujesz je
  i uruchamiasz z podsumowaniem całego treningu. Bez gotowych planów.
  Sekcja „Utwórz trening" jest na górze zakładki, treningi Premium pod nią.
- **👑 Premium**: 6 treningów Pro (Reaction/Aim/Flick/Tracking/Stroop/Peripheral Pro),
  dodatkowe statystyki (spójność, trend 7 vs 30 dni, rozkład celności,
  skuteczność wg trudności, najdłuższa seria, aktywność wg dni tygodnia)
  oraz **🧠 inteligentna rekomendacja ćwiczenia** — na podstawie Twojej historii
  aplikacja podpowiada, który tryb warto robić częściej niż inne (najsłabsze
  wyniki względem własnej średniej, spadek formy, dawno nie ćwiczone tryby),
  z krótkim uzasadnieniem i przyciskiem startu. Premium odblokowujesz na
  12 godzin po obejrzeniu reklamy z nagrodą (Start.io).
  Wszystko, co było darmowe, zostaje darmowe.
- **Postępy**: historia sesji, wykresy czasu reakcji i celności, zakres 7/30 dni,
  porównanie tygodni, rekordy osobiste per tryb.
- **Motywacja**: punkty XP (nagradzają też celność, nie samą szybkość), poziomy,
  codzienne cele, serie dni, 12 odznak za osiągnięcia.
- **Profil i ustawienia**: dźwięki, wibracje, wielkość celów, dzienny cel,
  częstotliwość treningu, eksport wyników do **CSV**, reset danych.
- **Kalibracja urządzenia**: pomiar reakcji, opóźnienia obsługi dotyku i odświeżania
  ekranu — pomaga interpretować wyniki, bez deklaracji laboratoryjnej dokładności.
- **Tryb bez limitu** obok testowego z ustaloną liczbą prób.
- Dane zapisują się lokalnie (SQLite), bez konta. Internet jest używany wyłącznie
  do reklam Premium (Start.io, tylko rewarded po tapnięciu; zgoda prywatności
  zbierana w aplikacji, odmowa = reklamy niespersonalizowane).

## Uczciwe zastrzeżenia

- Czas mierzony jest zegarem monotonicznym o wysokiej rozdzielczości
  (`SystemClock.elapsedRealtimeNanos()`), ale opóźnienia ekranu dotykowego,
  odświeżania i urządzenia wpływają na wynik. Porównuj głównie własne wyniki
  na tym samym telefonie.
- Aplikacja pokazuje rzeczywiste zmiany wyników w poszczególnych ćwiczeniach
  i nie obiecuje poprawy refleksu w określonym czasie.
- Peripheral Vision to trening uwagi przestrzennej, a nie badanie medyczne wzroku.

## Budowanie ze źródeł

Projekt buduje się w Android Studio (Kotlin, natywne widoki + Canvas + SQLite
zamiast Compose/Room; jedyna zależność zewnętrzna to Start.io SDK 5.5.2
do reklam Premium, App ID w `AdsConfig.STARTIO_APP_ID`):

```bash
./gradlew assembleDebug
```

Pakiet: `pl.antoni.reflexx` • minSdk 26 • targetSdk 36.

## Licencja

[MIT](LICENSE)
