# SportsNow

_Keep this README up to date with the steps required to build and run the frontend and backend (including any scripts, config files, and environment variables). TAs will follow these instructions._

## Requirements

Install the following before the frontend or backend setup steps:

- [git](https://git-scm.com/install/)


--- 

## Frontend Setup

### Requirements

- [Android Studio](https://developer.android.com/studio) (latest version)
- [Java 17](https://adoptium.net/temurin/releases/?version=17)
- [Android SDK](https://developer.android.com/studio#command-tools) with API level 36+ (Android 16)

### Setup

1. **Open project**: Open the `frontend/` directory in Android Studio
2. **Sync Gradle**: Android Studio will automatically prompt you to sync the project. Click "Sync Now". You can also manually run `cd frontend && ./gradlew build` to trigger the sync and download the necessary dependencies.
3. **Configure Android SDK**: Ensure you have Android SDK 36 installed.
4. **Set up emulator/device**:
   - Create a new AVD (Android Virtual Device) by selecting Pixel 9 as the device and Android Baklava (API level 36) as the system image.
   - Alternatively, connect a physical Android device running Android 16 (API level 36).
5. **Setup app config**: the app's settings go in `frontend/local.properties`.
   - If the file already exists (Android Studio creates it with `sdk.dir` the first time you open `frontend/`), don't copy the example over it, since that would replace your `sdk.dir`. Open it and add the lines below `sdk.dir` from `frontend/local.properties.example`.
   - If it doesn't exist yet, copy the example:
     ```bash
     cp frontend/local.properties.example frontend/local.properties
     ```

   Set at least:
   - `sdk.dir`: path to your Android SDK. Android Studio usually writes this for you. If you copied the example, replace the placeholder with your SDK path, e.g. `sdk.dir=/Users/<username>/Library/Android/sdk` on Mac or `sdk.dir=C\:\\Users\\<username>\\AppData\\Local\\Android\\Sdk` on Windows.
   - `API_BASE_URL`: backend URL baked into the APK (rebuild the app after changing it).
     - **Local backend** (plain HTTP, no Caddy): `http://10.0.2.2:3000` for the emulator (`10.0.2.2` is the host machine). For a physical device on the same Wi-Fi, use `http://<your-lan-ip>:3000`.
     - **Server backend** (HTTPS through Caddy): `https://<SERVER_IP>.sslip.io`, e.g. `https://1.2.3.123.sslip.io`.
   - `GOOGLE_CLIENT_ID`: the **Web** OAuth client ID used for Google sign in. See [Google Sign In](#google-sign-in) for how to get it.
   - `MAPS_API_KEY`: Google Maps API key with **Maps SDK for Android** and **Places API (New)** enabled, for the maps and the location search. See [Google Maps API Key](#google-maps-api-key) for how to get it.
6. **Firebase config**: put `google-services.json` in `frontend/app/`. See [Firebase](#firebase), step 2, for how to get it. Without it the app still builds, but push notifications are disabled.


### Build and Run

- **Debug build**: Click the green play button in the toolbar, to compile the code, package a debug APK, and install it on the connected device or running emulator. Alternatively, from the project root, run `./scripts/run-frontend.sh`.
- **Release build**: Go to Build -> Generate Signed App Bundle or APK -> APK. Follow the on-screen instructions to create a key, and select the "release" build variant. You will then have to manually install the generated APK on your device or the running emulator.


### Backend Configuration

Ensure the backend server is running and update the base URL in the app configuration if needed.

---
## Backend Setup

The backend runs with Docker Compose (backend + MySQL, plus Caddy for HTTPS on the server). It uses the `backend/.env` and root `.env` files (see below).

### Environment configuration

From the project root:

```bash
cp backend/.env.example backend/.env
cp .env.example .env
```

**`backend/.env`** (the backend server's settings):
- `JWT_SECRET`: a long random string used to sign auth tokens.
- `GOOGLE_CLIENT_ID`: same **Web** OAuth client ID as the frontend, used to verify sign ins. See [Google Sign In](#google-sign-in), step 2.
- `GOOGLE_APPLICATION_CREDENTIALS=./firebase-service-account.json`: Firebase service account key for sending push notifications, saved as `backend/firebase-service-account.json` (it is a secret: never commit it). See [Firebase](#firebase), step 4, for how to get it. The file must exist **before** you run `docker compose up`: Docker Compose mounts it into the container, and if it is missing Docker creates an empty folder with that name instead and push notifications fail. If that happens, delete the folder, add the file, and start the backend again.
- `PORT` (optional): the HTTP API's port, defaults to `3000` if unset.
- `WS_PORT` (optional): the chat WebSocket's port, defaults to `8080` if unset. The app expects `8080` when it talks to a local backend.

**Root `.env`** (used by Docker Compose for the database and Caddy):
- `MYSQL_ROOT_PASSWORD`, `MYSQL_DATABASE`, `MYSQL_USER`, `MYSQL_PASSWORD`: the database credentials. The MySQL container is created with them, and the backend uses them to connect.
- `SERVER_IP`: public IP of the server (Caddy serves `https://<SERVER_IP>.sslip.io`). Locally it is unused but must still be set to any value.


### Run with Docker Compose

**Requirements:** 
- [Docker](https://docs.docker.com/desktop/setup/install) and [Docker Compose](https://docs.docker.com/desktop/setup/install) v2.24+
- [curl](https://curl.se/download.html)

**Local (no Caddy, plain HTTP)**, from the project root:

```bash
docker compose up --build -d backend
```

This starts the backend and MySQL only. The API is at `http://localhost:3000` (Postman) and `http://10.0.2.2:3000` (emulator), so use the HTTP `API_BASE_URL` in `local.properties`.

**Server (with Caddy, HTTPS)**, from the project root on the server:

```bash
./scripts/run-backend.sh
```

Or run Compose directly:

```bash
docker compose up --build -d
```

This also starts Caddy, which gets an HTTPS certificate for `https://<SERVER_IP>.sslip.io` automatically. Ports 80 and 443 must be open on the server, and the frontend uses the HTTPS `API_BASE_URL`.

**Stop**:

```bash
docker compose down
```

Don't add `-v` unless you mean to wipe data: it deletes the MySQL database and Caddy's certificates (Let's Encrypt only issues 5 certificates per domain per week).

**Update an existing database**: the scripts in `mysql/init` only run on an empty database. To add the chat, rating, friend chat, notification and badge tables to one made before them, run these once, before starting the new backend (they keep your data and are safe to repeat):

```bash
docker exec mysql_db sh -c 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < /docker-entrypoint-initdb.d/06-create-chats.sql'
docker exec mysql_db sh -c 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < /docker-entrypoint-initdb.d/08-create-ratings.sql'
docker exec mysql_db sh -c 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < /docker-entrypoint-initdb.d/09-add-friend-chats.sql'
docker exec mysql_db sh -c 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < /docker-entrypoint-initdb.d/10-create-notifications.sql'
docker exec mysql_db sh -c 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < /docker-entrypoint-initdb.d/11-add-start-reminders.sql'
docker exec mysql_db sh -c 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < /docker-entrypoint-initdb.d/12-create-user-badges.sql'
```

## Additional Setup

### Google Cloud project

Google sign in, the maps and Firebase all use one Google Cloud project, shared by the frontend and backend. Set it up once:

1. Open [Google Cloud Console](https://console.cloud.google.com/) and sign in with your Google account.
2. Click the project picker at the top of the page → **New project**, give it a name (e.g. `SportsNow`) and click **Create**.
3. Make sure the new project is selected in the project picker before following the sections below.

### Google Sign In

This gives `GOOGLE_CLIENT_ID` in `frontend/local.properties` and `backend/.env`.

1. **Set up the consent screen.** Go to **APIs & Services → OAuth consent screen** (shown as **Google Auth Platform** in newer consoles) and click **Get started**:
   - **App information:** an app name (e.g. `SportsNow`) and your email as the support email.
   - **Audience:** choose **External**.
   - **Contact information:** your email. Agree to the policy and click **Create**.
   - Under **Audience → Test users**, click **Add users** and add every Google account that will sign in to the app, including the second account used as User B in the front-end tests. While the app is in testing, only these accounts can sign in.
2. **Create the Web client.** Go to **APIs & Services → Credentials → Create credentials → OAuth client ID**:
   - **Application type:** Web application. Any name, no redirect URIs needed.
   - Click **Create** and copy the **Client ID** (it ends in `.apps.googleusercontent.com`). This is `GOOGLE_CLIENT_ID`, the same value in both `frontend/local.properties` and `backend/.env`.
3. **Get your debug key's SHA-1.** From the `frontend/` folder run:
   ```bash
   ./gradlew signingReport
   ```
   On Windows use `.\gradlew signingReport`. Under `Variant: debug`, copy the line `SHA1: AA:BB:...`. Each computer has its own debug key, so each developer needs their own SHA-1.
4. **Create the Android client.** **Create credentials → OAuth client ID** again:
   - **Application type:** Android.
   - **Package name:** `com.example.cpen321application`.
   - **SHA-1 certificate fingerprint:** the SHA-1 from step 3.
   - Click **Create**. Its client ID isn't used anywhere, but Google sign in fails without it. Add one Android client per SHA-1 (each developer's computer, and the release key if you build a signed APK).

### Google Maps API Key

This gives `MAPS_API_KEY` in `frontend/local.properties`, used for the maps and the place search.

1. **Turn on billing.** Google Maps Platform needs a billing account on the project, even within the free monthly credit: **Billing → Link a billing account**.
2. **Enable the two APIs.** Go to **APIs & Services → Library**, search for each of these and click **Enable**:
   - **Maps SDK for Android**, for the maps.
   - **Places API (New)**, for searching places by name. The app uses the new Places API, so the older "Places API" alone isn't enough.
3. **Create the key.** Go to **APIs & Services → Credentials → Create credentials → API key**, and copy the key. This is `MAPS_API_KEY`.
4. **Restrict the key** (recommended, since the key is built into the APK). Click the key's name:
   - **Application restrictions:** Android apps → **Add**, with package name `com.example.cpen321application` and the SHA-1 from [Google Sign In](#google-sign-in), step 3.
   - **API restrictions:** Restrict key → select **Maps SDK for Android** and **Places API (New)**.
   - Click **Save**. Changes can take a few minutes to apply.
5. Rebuild the app after setting `MAPS_API_KEY`. If the maps show grey tiles or the place search finds nothing, the key is missing, the APIs aren't enabled, or the restrictions don't match your SHA-1.

### Firebase

This gives `frontend/app/google-services.json` (the app's push notifications) and `backend/firebase-service-account.json` (`GOOGLE_APPLICATION_CREDENTIALS`, for the server to send them).

1. **Add Firebase to the project.** Open the [Firebase console](https://console.firebase.google.com/), click **Create a project** (or **Add project**), and choose your existing Google Cloud project from [Google Cloud project](#google-cloud-project) instead of making a new one, so sign in, maps and Firebase share it. Google Analytics isn't needed.
2. **Register the Android app.** On the project overview, click the **Android** icon (or **Project settings → General → Add app → Android**):
   - **Android package name:** `com.example.cpen321application`.
   - **Debug signing certificate SHA-1:** the SHA-1 from [Google Sign In](#google-sign-in), step 3 (optional for push notifications).
   - Click **Register app**, then **Download google-services.json**, and save it as `frontend/app/google-services.json`. Skip the rest of the wizard: the Gradle plugins are already set up. Sync Gradle again in Android Studio.
3. **Check Cloud Messaging.** In **Project settings → Cloud Messaging**, **Firebase Cloud Messaging API (V1)** should say **Enabled** (it is by default on new projects). If it says disabled, click the menu next to it and enable it.
4. **Create the service account key.** In **Project settings → Service accounts**, click **Generate new private key** → **Generate key**. A JSON file downloads:
   - Rename it to `firebase-service-account.json` and move it to `backend/firebase-service-account.json`.
   - Keep `GOOGLE_APPLICATION_CREDENTIALS=./firebase-service-account.json` in `backend/.env`.
   - It's a secret that can send notifications to every user: never commit it (`backend/.gitignore` already ignores it). On the server, copy it over separately, e.g. with `scp`.
   - It must exist **before** `docker compose up`, see [Environment configuration](#environment-configuration).

Without `google-services.json` the app still builds, and without the service account key the backend still runs, but no push notifications are sent.