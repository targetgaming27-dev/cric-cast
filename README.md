# CRIC CAST — Android App (v1.1)

Cricket live-streaming app: camera preview, YouTube RTMP live (manual stream key),
CricHeroes match connect with auto-updating scoreboard (paste share link -> CONNECT MATCH, ~10s poll), Royal Purple Gold UI, portrait setup / landscape live, live-screen controls (END/GO LIVE/REPLAY highlight/BALL scoring/zoom/flash/mic/strip/design), optional YouTube Google sign-in (needs own OAuth Client ID), manual ball-by-ball scoring, TV-style score strip overlay burned into the stream,
4 premium templates (Premium Classic, Volt Graphite, Sapphire Ice, Imperial Gold),
sponsor ticker, premium watermark toggle, NEW BOWLER career card.

## Install / टेस्ट कैसे करें
1. `CricCast.apk` phone mein download karke install karein (unknown apps allow karna pad sakta hai).
2. App kholein, Camera + Mic permission dein. Phone landscape rakhein.
3. Team, batter, bowler ke naam aur total overs/target bharein.
4. YouTube Studio se stream key copy karke app mein daalein (key save nahi hoti).
5. Quality/FPS/bitrate chunein, template chunein, phir **GO LIVE** dabayein.
6. Match ke dauraan score buttons (0/1/2/3/4/6/W/WD/NB) se score update karein —
   score strip live video par dikhegi. STOP se stream band hoga.

## Updates
- Package: `com.askar.criccast`, versionCode 2, versionName 1.1.
- Har update mein versionCode badhayein aur **wahi release keystore** use karein,
  taaki users purane version ke upar install karke data bacha sakein.
- Keystore: `keystore/criccast-release.jks` (+ `keystore/keystore.properties`).
  **Iska backup zaroor rakhein — kho gaya to update install nahi hoga.**

## Limitations (v1)
- CricHeroes auto-score public summary page parse karke hota hai (official API nahi hai); phone par live match link se test zaroori hai. Parse fail ho to manual score chalega.
- YouTube Google sign-in ke liye apna Google Cloud OAuth Client ID chahiye (Android client: package com.askar.criccast + release SHA-1, YouTube Data API v3 ON). Bina iske manual stream key chalegi.
- REPLAY abhi highlight timestamp mark karta hai, instant replay video baad mein.
- Stream ke dauraan app foreground mein rakhein; screen on rehti hai.
- Ticker static text hai (scrolling baad mein).
- Asli phone + YouTube key par test zaroori hai (camera/RTMP yahan verify nahi ho paya).

## Build
- Gradle wrapper included (8.11.1), AGP 8.7.3, Kotlin 2.0.21 plugin (compiler 2.2 via build tools),
  compileSdk 35, minSdk 24, targetSdk 34.
- RootEncoder 2.8.2 (JitPack) RTMP streaming ke liye.
- Normal internet wale machine par: `./gradlew assembleRelease`
