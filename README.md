# PawsMap
Community stray animal map: Android app (`app/`) and Flask server (`server/`, schema in `schema.sql`).

## Server
    cd server
    pip install -r requirements.txt
    python app.py
Listing page: http://localhost:5000  API: GET/POST /api/reports

## App
1. In Google Cloud, enable "Maps SDK for Android" and create an API key.
2. Open this folder in Android Studio.
3. Add to `local.properties` (never commit it):

       MAPS_API_KEY=your_key
       SERVER_URL=http://10.0.2.2:5000

   `10.0.2.2` is for the emulator. On a real phone use your laptop's IP, on the same Wi-Fi.
4. Run, or Build > Build APK(s).
