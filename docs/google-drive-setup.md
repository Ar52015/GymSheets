# Google Drive sync setup

Google Drive sync is optional. Without it, workouts are saved only on the phone.

## 1. Host it
Upload this folder to GitHub Pages or Netlify. You need an https link, for example `https://yourname.github.io/gymsheet/`.

## 2. Get a Google client ID (only needed for Drive sync)
1. Go to https://console.cloud.google.com and create a project, for example "GymSheets".
2. Go to **APIs & Services → Library**, search for **Google Drive API**, and click **Enable**.
3. Go to **APIs & Services → OAuth consent screen** (or **Google Auth Platform**). Choose **External** and fill in the app name and your email. Under **Audience → Test users**, add your own Gmail address.
4. Go to **Credentials → Create credentials → OAuth client ID → Web application**.
   Under **Authorised JavaScript origins**, add your site's origin only, for example `https://yourname.github.io`, with no path and no trailing slash.
5. Copy the client ID. It ends in `.apps.googleusercontent.com`.

## 3. Connect
Open the app, go to **History → Google Drive sync**, paste the client ID and tap **Connect Google Drive**.
Google will say the app isn't verified, because it's your own private app. Tap **Continue**.

The app can only see the file it creates, **Gymsheet data.json**. It can't see anything else in your Drive.

## How syncing works
- Saving a set always writes to the phone first. If you're online, it uploads to Drive about 3 seconds later.
- Offline, the header shows "Offline · saved", and it syncs when you're back online.
- Google's sign-in lasts about an hour. After that, tap the **Sync** button at the top to refresh it. Usually there's nothing to type.
- With two phones, each workout day keeps its most recent version. A deleted day stays deleted.
