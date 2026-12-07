# Connect IQ store listing

Texts for the public Station Pressure listing in the
[Connect IQ developer dashboard](https://apps.garmin.com/developer/). Images are in this folder.

| Field | Value |
| --- | --- |
| App type | Device App (watch app) |
| File | `kgw-pressure.iq` from the `kgw-pressure-watch-app` CI artifact (public id `84792553…`) |
| Title | Station Pressure |
| Category | Tools (or Outdoor Recreation) |
| Price | Free |
| Website | https://github.com/krzysztofgw-pl/ballistics-calculator |
| Support email | kgwlabs@interia.com |
| Privacy policy | https://krzysztofgw-pl.github.io/ballistics-calculator/privacy.html |
| Icon | `store-icon-24bit-128.png` (`store-icon-64color-128.png` where a 64-colour icon is asked for) |
| Cover image | `cover-500.png` |
| Hero image | `hero-1440x720.png` (Polish listing: `hero-pl-1440x720.png`) |
| Screenshots | `screen-en-1-pressure.png`, `screen-en-2-compass.png`, `screen-en-3-no-connection.png` (Polish listing: `screen-pl-*.png`), drawn by `tools/store-screenshots/watch.py` |

## Description (English)

Station Pressure sends your watch's barometer reading and compass heading to the Ballistics by KGW Labs app on your Android phone, so your ballistic solution uses the real air pressure where you stand and the real direction of fire.

PRESSURE
It sends station pressure: what the barometer measures at your position, not reduced to sea level. It does not depend on the watch's altitude calibration, and the phone needs no altitude to use it. Temperature is not sent, because a wrist sensor reads body heat. The watch shows the pressure in the unit the phone app uses (hPa, mmHg or inHg).

COMPASS
Phone compasses are easily thrown off by the rifle, a vehicle or poor calibration. The watch compass is steadier. Point the watch at the target: the orange arrow at the top of the dial is your line of fire, the big number is the heading in degrees with the direction (N, NE, E…) under it, and a red N on the bezel turns to show north. Press START to send the heading together with the pressure.

HOW TO USE IT
1. In Ballistics by KGW Labs, go to Settings → Data sources and set Pressure measurement to Garmin. For the azimuth, set Compass to Garmin as well. The Test button there checks the connection.
2. On the Conditions screen, tap Garmin under the station pressure (or Compass for the azimuth).
3. Confirm on the watch. The reading is sent and the app closes itself a few seconds later.
Press DOWN to switch from the pressure page to the compass page and UP to go back; the dots on the left edge show which page you are on. Press START to read and send again.

If the phone is out of reach, for example with Bluetooth off for stealth, the watch shows NO CONNECTION with a crossed-out phone instead of an error, and keeps showing the readings.

North reference: the heading follows the watch's own North Reference setting (True or Magnetic). For ballistics, True north is usually what you want.

Requires Ballistics by KGW Labs for Android and Garmin Connect on the same phone. The app runs only while it is open: no background service, no data field, no effect on battery life.

PERMISSIONS AND PRIVACY
- Communication & Data Transmission: used only to send the pressure and heading to Ballistics by KGW Labs on your own phone, through Garmin Connect. The app has no internet access of its own and talks to no server.
- Fitness & Sensor Data: used only to read the barometer (current pressure and the latest pressure history sample) and the compass heading. Heart rate, location, activities and other health data are not read.
No data is collected or shared: a pressure value and a heading go from your watch to your phone, only when you ask for them. The only thing the app keeps on the watch is your pressure unit. Privacy policy: https://krzysztofgw-pl.github.io/ballistics-calculator/privacy.html

Languages: English, Polish, German, French, Spanish, Italian.

## Description (Polish)

Station Pressure wysyła odczyt barometru i kierunek z kompasu zegarka do aplikacji Ballistics by KGW Labs na telefonie z Androidem, żeby rozwiązanie balistyczne korzystało z rzeczywistego ciśnienia w miejscu, w którym stoisz, i z rzeczywistego kierunku strzału.

CIŚNIENIE
Wysyłane jest ciśnienie stacyjne: to, co barometr mierzy w Twoim położeniu, bez redukcji do poziomu morza. Nie zależy od kalibracji wysokości w zegarku, a telefon nie potrzebuje wysokości, żeby go użyć. Temperatura nie jest wysyłana, bo czujnik na nadgarstku mierzy ciepło ciała. Zegarek pokazuje ciśnienie w jednostce używanej w aplikacji na telefonie (hPa, mmHg lub inHg).

KOMPAS
Kompas w telefonie łatwo zakłóca karabin, samochód albo słaba kalibracja. Kompas zegarka jest stabilniejszy. Skieruj zegarek na cel: pomarańczowa strzałka u góry tarczy to linia strzału, duża liczba to kierunek w stopniach, pod nią strona świata (N, NE, E…), a czerwone N na krawędzi obraca się i pokazuje północ. Naciśnij START, żeby wysłać kierunek razem z ciśnieniem.

JAK UŻYWAĆ
1. W Ballistics by KGW Labs otwórz Settings → Data sources i ustaw Pressure measurement na Garmin. Dla azymutu ustaw też Compass na Garmin. Przycisk Test sprawdza połączenie.
2. Na ekranie Conditions dotknij Garmin pod ciśnieniem stacyjnym (albo Compass przy azymucie).
3. Potwierdź na zegarku. Odczyt zostanie wysłany, a aplikacja zamknie się po kilku sekundach.
DOWN przełącza ze strony ciśnienia na stronę kompasu, UP wraca; kropki przy lewej krawędzi pokazują, na której stronie jesteś. START odczytuje i wysyła ponownie.

Gdy telefon jest poza zasięgiem, na przykład z wyłączonym Bluetooth w trybie stealth, zegarek zamiast błędu pokazuje BRAK POŁĄCZENIA z przekreślonym telefonem i dalej wyświetla odczyty.

Odniesienie północy: kierunek zależy od ustawienia Odniesienie północy w zegarku (Rzeczywiste lub Magnetyczne). Do balistyki zwykle potrzebna jest północ rzeczywista.

Wymaga aplikacji Ballistics by KGW Labs na Androida i Garmin Connect na tym samym telefonie. Aplikacja działa tylko wtedy, gdy jest otwarta: bez usługi w tle, bez pola danych, bez wpływu na baterię.

UPRAWNIENIA I PRYWATNOŚĆ
- Komunikacja i przesyłanie danych: tylko do wysłania ciśnienia i kierunku do Ballistics by KGW Labs na Twoim telefonie, przez Garmin Connect. Aplikacja nie ma własnego dostępu do internetu i nie łączy się z żadnym serwerem.
- Dane fitness i z czujników: tylko do odczytu barometru (bieżące ciśnienie i ostatnia próbka z historii ciśnienia) oraz kierunku z kompasu. Tętno, lokalizacja, aktywności ani inne dane zdrowotne nie są odczytywane.
Żadne dane nie są zbierane ani udostępniane: wartość ciśnienia i kierunek trafiają z zegarka na Twój telefon, tylko gdy o nie poprosisz. Jedyne, co aplikacja zapamiętuje na zegarku, to wybrana jednostka ciśnienia. Polityka prywatności: https://krzysztofgw-pl.github.io/ballistics-calculator/privacy.html

Języki: angielski, polski, niemiecki, francuski, hiszpański, włoski.

## What's new (1.1.0)

- New compass page: press DOWN for the heading in degrees, with an arrow for the line of fire and a turning north mark. START sends the heading with the pressure, for a more reliable azimuth than the phone's compass.
- "Station pressure" label now sits above the figure.
- Page dots on the left edge, like Garmin's own apps.
- When the phone is out of reach (e.g. Bluetooth off), the watch shows NO CONNECTION instead of an error.

Polish:

- Nowa strona kompasu: DOWN pokazuje kierunek w stopniach, ze strzałką linii strzału i obracającym się znacznikiem północy. START wysyła kierunek razem z ciśnieniem, co daje pewniejszy azymut niż kompas telefonu.
- Napis „Ciśnienie stacyjne” jest teraz nad wartością.
- Kropki stron przy lewej krawędzi, jak w aplikacjach Garmina.
- Gdy telefon jest poza zasięgiem (np. wyłączony Bluetooth), zegarek pokazuje BRAK POŁĄCZENIA zamiast błędu.
