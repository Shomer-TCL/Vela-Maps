> **Vela Maps Debug — separate keypad UX trial.** This branch builds the optimized, non-debuggable package `com.shomer.maps.debug` (regular Maps remains `com.shomer.maps`). It has its own app storage and launcher name and is intended to be installed beside the normal app. Choose **Settings → Appearance → Screen layout → Compact keypad** (or Automatic on a small keypad handset); Touch layout preserves the complete feature-rich interface. No normal app data is migrated into this test package. This branch is not the regular release.

# Shomer Maps

The maps and navigation app of the Shomer ROM for the TCL Flip 2 (4058G, Android 11, keypad, no
touch screen). It is [Vela Maps](https://github.com/PimpinPumpkin/Vela) by PimpinPumpkin and
contributors, built under the Shomer package name. The app runs fully by D-pad
([docs/dpad.md](docs/dpad.md)).

- **Package name (application id):** `com.shomer.maps`
- **Source namespace:** `app.vela` (unchanged, so class names, intent actions and upstream changes
  still line up; start it with `adb shell am start -n com.shomer.maps/app.vela.MainActivity`)
- **Changes from upstream:** the default application id, in `app/build.gradle.kts` and in the
  test and debugging scripts that name the package, and the in-app self-updater is removed: Shomer
  updates come from the phone's own updater. The in-app name, links and data sources (map and
  data downloads included) are upstream's (see below).

The basemap is OpenStreetMap vector tiles. The places drawn on it come from Overture Maps and
AllThePlaces data baked by the upstream project. Search, place details and driving routes ask
Google's public web endpoints anonymously, from the phone, with no account and no API key.
**Settings → Privacy → Use Vela without Google** turns that off, and a downloaded region works
with no network.

### Network services the app uses as built

The addresses are compiled into `core/src/main/java/app/vela/core/config/VelaLinks.kt` and point at
the upstream project: the downloadable regions and data packs and the signed
`calibration.json` (which can change the Google request recipes and these addresses without an app
update) all come from `github.com/PimpinPumpkin/Vela` and `velamaps.org`. The About screen has no
buttons that open a browser; the one-time donate prompt (`Onboarding.DONATE_URL`) still opens
upstream's page.

## What reaches Google, by default

**It is not a Google Maps wrapper.** Vela is a native Android app drawing open vector tiles
(Jetpack Compose and MapLibre). There is no Google SDK in it, no Play Services, no API key and
nothing to sign in to. It looks like Google Maps on purpose.

| What you do | What reaches Google |
| --- | --- |
| Pan, zoom, browse the map | **Nothing.** Tiles from OpenFreeMap, streets and labels from OpenStreetMap |
| The places drawn on the map | **Nothing, where Vela has place data.** Open data baked in this repo: Overture Maps and AllThePlaces, positioned with OpenStreetMap. Where Vela has none for the area on screen, Google's places are drawn and Google is sent that area |
| Drop a pin, tap a house number | **Nothing.** OpenStreetMap's Nominatim names the spot |
| Read a departure board | **Nothing, for the stops Vela draws from open transit data:** the board comes from Transitous. Where Transitous has no coverage, Vela falls back to the stop's Google page |
| Ask for directions | **Where the trip starts and ends, anonymously.** A driving route is Google's own, so it knows about traffic and closed roads. The turn-by-turn instructions are put on it from OpenStreetMap, by the open OSRM and Valhalla routers, which are sent the same trip. While you drive, Google is asked again when you leave the route and every couple of minutes for traffic; Settings → Navigation turns the second off. Walking and cycling routes come from the open routers (for a walk Google is asked once, and its route used only when it is much shorter). Offline, the route is computed on the phone |
| Type a search | **Your text, anonymously**, like a logged-out browser. Typing sends Google's own autocomplete each time you pause; submitting sends a Google search. Text that starts with a house number also goes to the open Photon geocoder |
| Tap a place | **An anonymous lookup of that place**, with no account and no app key, for its hours, reviews and photos. Settings → Places can stop the lookup for places tapped on the map |
| Everything you save | **Nothing, ever.** No account, no Vela backend, no Vela telemetry; saved places, history and settings stay on the phone |

You can run Vela without Google Play Services and still use online Google-powered features. To
stop those requests, choose **Use Vela without Google** on first run or in **Settings → Privacy**.
For no Google requests even when opening shared links, also turn off **Open shared Google Maps
links**. No-Google mode can still use online open-data services; for no-signal travel, download
the regions you need first. See the [offline setup checklist](docs/FAQ.md#how-do-i-prepare-for-a-trip-with-no-signal).
A few things Google only serves to a real browser, a place's reviews among them,
are read from a Google page in an offscreen WebView, anonymously; the list is in
[PRIVACY.md](PRIVACY.md#the-hidden-pages).

**[The full comparison against the Google Maps app and Google Maps web is below](#privacy)**, and
the per-request detail is in [PRIVACY.md](PRIVACY.md).

## What you get

- **Routes and traffic from Google.** A driving route is the one Google would give
  you, with live traffic and closed roads accounted for. Each option shows its
  time in green, amber or red and says light, moderate or heavy traffic in words.
  Turn-by-turn navigation runs on top: lane diagrams, exit shields, a speedometer
  with the posted limit, and a faster-route offer when a jam builds ahead.
- **The places on the map are open data, and Google fills in the details.** Every
  pin, dot and label you pan past is **Vela data**: Overture Maps and AllThePlaces,
  positioned with OpenStreetMap, baked into map tiles in this repo, streamed from
  its releases and carried offline with a downloaded region. Browsing sends Google
  nothing. Tapping a place asks Google for what open data lacks: hours with
  holidays, reviews you can search, photos, busy times, phone and website, and a
  warning if the place will be closed when you arrive. **Settings → Places →
  "Place icons on the map"** switches the map between Vela data (the default),
  Both, or Google, and a separate switch stops a tapped place from being looked
  up. The [FAQ](docs/FAQ.md) says what each feature uses.
- **No Google software on your phone.** No Play Services, no account, no app key, no ads.
  Google never sees your map browsing or your saved places, and your GPS trail
  stays on the phone. A position reaches Google only in specific requests: a
  route from where you are, a search that ranks nearby places first, and the
  reroute and traffic checks while you navigate. [Privacy](#privacy) has the
  breakdown.
- **Flock cameras on the map.** Mapped license plate cameras (the community
  DeFlock project's OpenStreetMap data) are drawn out of the box. **Avoid
  surveillance cameras**, in Settings → Navigation or the route picker, counts
  the cameras pointed along each route and picks a lower-camera one when the
  detour is small. Two more switches give a card or a spoken "License plate
  camera ahead" as you approach one. The dataset lives on the phone and updates
  weekly.
- **Vela Voice.** Spoken directions from a neural voice that runs on the phone,
  and a mic that transcribes your search on the phone too. Nothing you say goes
  to a speech service.

  🔊 **Hear it**, the in-app voice at its default pace:

  https://github.com/user-attachments/assets/17f246e4-51c8-4d01-998b-dcd7f29dc15f

- **Offline maps and routing.** Download a region for its map, places, addresses
  and turn-by-turn routing where those files are available. For a smaller trip,
  save the map area on screen and add its available routing/search data.
- **Public transit.** Departure boards and the stop list of every run come from
  the open timetables transit agencies publish (served by the community
  Transitous project). Transit directions come from Google, with the open
  planner as the fallback. Rail lines draw in their own colors, and a trip draws
  along its real track.
- **Gas prices.** Search for gas and each station's price is on its marker, in
  the list and on its page.
- **Street View** in the app: look around, walk the street, go back to older
  captures, half screen over the map or full screen.
- **Satellite imagery** from Esri.
- **Lists and saved routes.** Keep places in lists with a note each, save a route
  you like, pin a trip to the home screen, and back all of it up to a file.
  Paste a shared Google Maps list or a My Maps link into the search bar to
  import it.
- **Parking.** Tap **P** when you park, tap the pin later for the walk back.
- **Say it or type it.** "Take me home", "navigate to the station", "Davis to San
  Francisco", "nearest pharmacy", "what's my ETA": the search box treats those as
  actions, spoken or typed, in every language the app speaks.
- **It repairs itself when Google moves things.** The request recipes live in a
  signed file the app checks at launch. When Google shifts a field, a fix reaches
  every install in minutes with no app update. [`SPEC.md`](SPEC.md) sections 3
  and 11 describe it.
- **The rest.** 21 languages, light and dark themes, optional wallpaper colors,
  right-to-left layout for Hebrew and Persian, full operation by D-pad on keypad phones, and Android Auto screens (a car accepts a
  sideloaded app only in some setups; see [docs/ANDROID-AUTO.md](docs/ANDROID-AUTO.md)).

The whole list is in [FEATURES.md](FEATURES.md).

## Why Vela talks to Google at all

A phone without Google Play Services cannot run Google Maps, and the open map
datasets fall well short on search, reviews, hours and live traffic. So for those,
Vela is a client of Google's public web endpoints. It asks them the way a
logged-out browser does, from each user's own phone, with no account, no shared
API key and no server in the middle. NewPipe does the same for YouTube. There are
no ads, and your search history, saved places and settings stay on the phone.

The map, the streets, the labels and the house numbers come from OpenStreetMap
(in much of the US the house numbers come from OpenAddresses). The businesses on
the map come from Overture and AllThePlaces. Google is used for search, place
details, driving routes and traffic, plus things you open yourself such as Street
View and transit directions. So street names and house numbers can differ from
what Google Maps shows, and how much you see offline depends on how well
OpenStreetMap covers your area. I'm thinking of ways to improve OSM and fill the
gaps in the data. Stay tuned.

## Privacy

There is **no Vela backend, no account and no Vela telemetry**. Vela fetches from
Google directly from your phone like a logged-out browser. Google sees your IP,
your query and the map area, but **not a Google account or any app key**, much
like `google.com/maps` in an incognito window. Google does keep its own
logged-out session cookie; Vela starts a new one every week by default
(**Settings → Privacy → Google session**: weekly, daily, or every launch, plus a
button to start one now). Your saved places, history and settings never leave the
device. **[What each service receives is in `PRIVACY.md`](PRIVACY.md).**

In short, Google goes from knowing who you are and everywhere you go to answering
anonymous questions now and then. With the default place source your map browsing
never reaches Google, and your GPS trace is never uploaded anywhere. While you
navigate, Vela asks Google for fresh traffic from your current position every
couple of minutes, which is what powers the faster-route offers and the live
arrival time. **Settings → Navigation → "Live traffic re-checks while
navigating"** turns that off. Reroutes when you leave the route stay, because
turn-by-turn cannot work without them.

| What Google gets | Google Maps app | Google Maps web | Vela |
| --- | --- | --- | --- |
| Tied to your Google account | Yes, always signed in | Yes unless incognito | Never. There is no login |
| A persistent device identifier | Yes (device and ad IDs via Play Services) | Browser cookies | No account, no app key. A logged-out Google session cookie that Vela replaces weekly by default, and an IP like any website visitor |
| Your precise GPS position | Continuously while open, plus Location History if enabled | While the tab is open | Never while browsing. Searches send the map area you are looking at and, to rank nearby places first, can ask about a small area around you. A route from your location sends that point as the start. While navigating, reroutes and the optional traffic re-check send your current position |
| Every pan and zoom of the map | Yes, their servers render the map | Yes | No, by default. Map tiles come from OpenFreeMap and the places on them from Vela's own data |
| Your searches | Yes, saved to your account history | Yes | The text reaches Google anonymously, as you type (autocomplete) and when you search |
| Place pages you open | Yes | Yes | The place lookup reaches Google anonymously, under that logged-out session cookie |
| Turn-by-turn routes | Yes, full trip telemetry | Yes | Google is asked anonymously for the route between two points, and again during the drive for reroutes and the optional traffic re-check. The open OSRM and Valhalla routers get the same trip, to supply the turn instructions. Your GPS trail as a whole never leaves the phone |
| Saved places, home, work | Stored on their servers | Stored on their servers | Stored only on your phone |
| Ad profile building | Feeds your ads profile | Feeds your ads profile | Nothing to attach it to |
| Works with no Google contact at all | No | No | Yes. One switch (Settings → Privacy → Use Vela without Google), and downloaded regions show the map, search, route and navigate offline |

## ROM prerequisites

The normal package is `com.shomer.maps`. Vela runs as a regular sideloaded app on Android
8.0 (API 26) and newer. Do not add a `privapp-permissions` XML entry, grant platform
permissions, or use the ROM platform key. There is no Shomer service, overlay, or Google
Play Services requirement for the map app. Android handles the normal runtime permissions:
location for positioning/navigation, notifications for turn cues on Android 13+, microphone
for voice input, and contacts only if you enable contact integration. Offline routing and
maps require previously downloaded region data. Android Auto additionally needs a
compatible projection host; see [Android Auto notes](docs/ANDROID-AUTO.md).

What the Flip 2 ROM (Android 11, 32-bit ARMv7) should still provide:

- **32-bit APK.** Install the `armv7` split APK (or the all-in-one); the arm64 one does not run there.
  In a 32-bit process Vela switches itself to its low-memory mode (smaller image cache, no speech
  warm-up), because the limit is the 32-bit address space whatever the RAM. The manifest asks for
  `largeHeap`, so keep the device's `dalvik.vm.heapsize` at its normal value rather than lowering it.
- **A system text-to-speech engine.** Vela's own neural voice runs only in a 64-bit process, so on
  the Flip 2 spoken directions come from Android's TextToSpeech. Without an installed engine,
  navigation shows "No voice installed for spoken directions" and the directions stay silent.
  Ship a TTS engine in the image (for example eSpeak NG or RHVoice as a prebuilt
  `android_app_import`) and make it the default, for example from an init `.rc` once the phone has booted:

  ```
  on property:sys.boot_completed=1
      exec - system system -- /system/bin/settings put secure tts_default_synth <engine package>
  ```

  Vela also lists every installed engine in its voice settings, so the user can pick another one.
- **A network location provider (optional).** Vela uses Android's own `LocationManager` (no Google
  Play Services), asking the `gps` and `network` providers at once. An Android 11 image without a
  network provider gives GPS only: the first fix is slow and indoors may never come. To add one,
  install a network location provider app as a system app. With Android 11's default
  (`config_enableNetworkLocationOverlay` = true) any system app that offers the network location
  service is used. To pin one package, set this in a framework overlay:

  ```xml
  <bool name="config_enableNetworkLocationOverlay" translatable="false">false</bool>
  <string name="config_networkLocationProviderPackageName" translatable="false"><provider package></string>
  ```

  Without one, Vela still works on GPS alone.

Launch activity: `app.vela.MainActivity`. Keep package ID and signing identity compatible
when updating an installed APK. A debug APK is for a separate test device or emulator,
not an update for a production-signed install.

## Build and verify

JDK 17, the committed Gradle 9.8.0 wrapper, AGP 9.4.1 and Android SDK 37. The app targets
API 35. Fetch the six exact runtime files before building; the setup script checks each
download's digest and fails if the Cronet version changes without a new pin.

~~~bash
bash scripts/fetch-e2e-runtimes.sh
./gradlew :app:assembleDebug -PabiSplits
./gradlew :core:test
~~~

[GitHub Actions](https://github.com/Shomer-TCL/Vela-Maps/actions/workflows/android-e2e.yml) runs the same debug build and
installs the x86_64 APK on a clean Android 9 emulator. It completes first-run setup
without Google, opens Privacy settings and checks that the preference persists after a
full process restart. The emulator is offline: this does not validate search, live map
providers, downloaded-region routing, Android Auto, or physical Flip 2 controls.
Run `python3 scripts/android-e2e.py` only on a fresh emulator dedicated to this test.

## Manual releases and data

No Actions workflow signs or publishes releases, modifies F-Droid/GitHub Pages,
refreshes map assets or feeds, or merges translations in this fork. Existing
releases, data and scripts are not removed. Maintain any required offline map/routing
catalogs, overlays, feeds, dependency builds, and F-Droid/Pages updates separately.
See the history and [build guide](docs/BUILDING.md) for upstream mechanisms.

For an intentional release, use your verified release key in your own environment
(`VELA_KEYSTORE_PATH`, `VELA_KEYSTORE_PASSWORD`, `VELA_KEY_ALIAS`). Build
`./gradlew :app:assembleRelease` and verify the resulting APK signature before
distributing it. Without the variables, the local release variant falls back to a debug
key; do not distribute that APK as an update.

## Documentation

| File | What's in it |
|---|---|
| [`SPEC.md`](SPEC.md) | Every technical rule, contract and constant |
| [`docs/book/`](docs/book/README.md) | Each subsystem explained |
| [`FEATURES.md`](FEATURES.md) | What the app does, one line each |
| [`PRIVACY.md`](PRIVACY.md) | What each service receives |
| [`docs/BUILDING.md`](docs/BUILDING.md) | Building from source, test coverage and manual release responsibilities |
| [`docs/dpad.md`](docs/dpad.md) | Operation without a touchscreen |
| [`docs/ANDROID-AUTO.md`](docs/ANDROID-AUTO.md) | Android Auto |
| [`CLAUDE.md`](CLAUDE.md) | Rules and traps for anyone changing the code |

## Map data

The map is [OpenStreetMap](https://www.openstreetmap.org/copyright) data, ©
OpenStreetMap contributors, under the Open Database License, served as vector tiles
by [OpenFreeMap](https://openfreemap.org). Offline routing regions, place packs,
house-number and building overlays are built from OpenStreetMap, OpenAddresses and
Microsoft Building Footprints extracts and carry their licenses in the release
notes of the hosting release. The places on the map are Overture Maps
(CDLA-Permissive 2.0) and AllThePlaces data, positioned with OpenStreetMap. Closed
places are weeded out with Foursquare OS Places (Apache 2.0), OpenStreetMap and
Wikidata. Transit boards come from Transitous and the agencies' own GTFS feeds. UK fuel
prices come from the UK government's Fuel Finder, through
[matthewgall/fuelfinder-archive](https://github.com/matthewgall/fuelfinder-archive), and
contain public sector information licensed under the Open Government Licence v3.0.
Highway 407 ETR's toll rates come from its published rate chart, the A-25 and A-30 bridges' from
their operators' published rate grids, and the roads' lines from OpenStreetMap. Satellite imagery
is Esri World Imagery, with Google imagery where Esri has none at close zoom.


## Credits

- [Vela Maps](https://github.com/PimpinPumpkin/Vela) by PimpinPumpkin and contributors: the whole app.
- [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors: the map data (ODbL).
- [OsmAnd](https://github.com/osmandapp/OsmAnd): the offline router and obf reader (GPL-3.0).
- [OpenFreeMap](https://openfreemap.org): the vector tiles and the Liberty map style.
- The other bundled libraries, data and fonts and their licenses are listed in [NOTICE](NOTICE).

## License

GNU General Public License version 3; the full text is in [LICENSE](LICENSE). This is a modified
version of Vela Maps (see [NOTICE](NOTICE)).

The app bundles Google Sans Flex, copyright The Google Sans Flex Authors, and Vazirmatn, copyright
The Vazirmatn Project Authors, under the SIL Open Font License 1.1
([Google Sans Flex](app/src/main/assets/licenses/GoogleSansFlex-OFL.txt),
[Vazirmatn](app/src/main/assets/licenses/OFL-Vazirmatn.txt)). Google Sans Flex is a trademark of
Google LLC.

Not affiliated with or endorsed by PimpinPumpkin, Google or OpenStreetMap.
